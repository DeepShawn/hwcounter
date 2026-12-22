package com.deepshawn.hwcounter.data

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.deepshawn.hwcounter.prefs.HomeworkPresetStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class AppViewModel(app: Application) : AndroidViewModel(app) {

    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = false
            coerceInputValues = true
        }
    }

    private val file = File(app.filesDir, "hwcounter.json")
    private val mainSnapshot = LocalSnapshotFile(file)
    private var displayJob: Job? = null
    private var previewJob: Job? = null

    /** 本机自动备份（最多 50 份），见 [LocalBackups] */
    val backups = LocalBackups(File(app.filesDir, "backups"))
    private val backupPrefs = app.getSharedPreferences("local_backup", android.content.Context.MODE_PRIVATE)
    /** 自动备份开关（只存本机，默认开启） */
    val autoBackup = MutableStateFlow(backupPrefs.getBoolean("enabled", true))
    /** 备份列表变化时 +1，界面据此刷新 */
    val backupTick = MutableStateFlow(0)
    private val backupLock = Any()

    /** 云端同步（Supabase）：本地每次改动后防抖上传；回到前台时检查云端 */
    // 登录/退出时同步切换数据（必须在首次同步开始前完成，避免把预览数据当成本机数据上传）
    val sync: com.deepshawn.hwcounter.cloud.SyncManager = com.deepshawn.hwcounter.cloud.SyncManager(app, viewModelScope, json, { _data.value }, { d: AppData -> safetyBackup(LocalBackups.Reason.BEFORE_CLOUD); update { d } }) { loggedIn: Boolean ->
        if (loggedIn && !sync.isMember) enterEditMode() else enterPreviewMode()
    }

    private val _readOnly: MutableStateFlow<Boolean> = MutableStateFlow(!sync.loggedIn || sync.isMember)
    /** 未登录 = 预览模式（只读）；凭邀请码注册的普通用户也只读；老师登录后才能修改 */
    val readOnly: StateFlow<Boolean> = _readOnly.asStateFlow()

    private val _data: MutableStateFlow<AppData> = MutableStateFlow(if (sync.loggedIn && !sync.isMember) load() else loadPreview())
    val data: StateFlow<AppData> = _data.asStateFlow()

    /** 给界面的提示（如“预览模式：登录后才能修改”） */
    val notices = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)

    private val undoStack = ArrayDeque<AppData>()
    private var saveJob: Job? = null

    init {
        // Activity.onResume 会启动预览刷新。老师打开 App 时检查是否需要备份。
        if (!_readOnly.value) viewModelScope.launch(Dispatchers.IO) { delay(800); backup(LocalBackups.Reason.LAUNCH, force = false, ignoreInterval = true) }
        // 定时上传草稿：每 15 秒检查一次（App 在后台但进程还在时也会执行；进程被杀则下次打开立即补传）
        viewModelScope.launch {
            delay(1500)
            applyAutoResets()
            while (true) { uploadDueDrafts(); applyAutoResets(); delay(15_000) }
        }
    }

    // ---------- 草稿：只保存在本机（drafts.json），不进云端快照 ----------
    private val draftFile = File(app.filesDir, "drafts.json")
    private val draftSnapshot = LocalSnapshotFile(draftFile)
    private var draftSaveJob: Job? = null
    private val _drafts: MutableStateFlow<List<Draft>> = MutableStateFlow(
        runCatching { json.decodeFromString<List<Draft>>(draftFile.readText()) }.getOrDefault(emptyList())
    )
    val drafts: StateFlow<List<Draft>> = _drafts.asStateFlow()

    private fun setDrafts(list: List<Draft>) {
        _drafts.value = list
        draftSaveJob?.cancel()
        draftSaveJob = viewModelScope.launch(Dispatchers.IO) {
            if (!draftSnapshot.save { json.encodeToString(list) }) notices.tryEmit("草稿未能保存，请检查存储空间后重试")
        }
    }

    fun addDraft(d: Draft) = setDrafts(listOf(d) + _drafts.value)
    fun addDrafts(ds: List<Draft>) = setDrafts(ds + _drafts.value)
    fun editDraft(id: String, f: (Draft) -> Draft) = setDrafts(_drafts.value.map { if (it.id == id) f(it).copy(updatedAt = System.currentTimeMillis()) else it })
    fun deleteDraft(id: String) = setDrafts(_drafts.value.filterNot { it.id == id })

    /** 草稿里改状态 */
    fun setDraftStatus(id: String, studentIds: Collection<String>, status: HwStatus) = editDraft(id) { d ->
        val m = d.statuses.toMutableMap()
        studentIds.forEach { if (status == HwStatus.NONE) m.remove(it) else m[it] = status }
        d.copy(statuses = m)
    }

    fun setDraftComment(id: String, studentId: String, text: String) = editDraft(id) { d ->
        val m = d.comments.toMutableMap()
        if (text.isBlank()) m.remove(studentId) else m[studentId] = text
        d.copy(comments = m)
    }

    /** 上传草稿：写进作业 → 立即同步到云端。返回成功上传的份数 */
    fun uploadDrafts(ids: Collection<String>, why: String = ""): Int {
        if (!sync.loggedIn || _readOnly.value) { notices.tryEmit("请先在“设置”里登录，才能上传到云端"); return 0 }
        val list = _drafts.value.filter { it.id in ids }
        var d = _data.value
        val done = ArrayList<String>(); val errs = ArrayList<String>()
        for (dr in list) runCatching { d = com.deepshawn.hwcounter.recog.StatTable.applyDraft(d, dr); done += dr.id }.onFailure { errs += "${dr.title.ifBlank { "草稿" }}：${it.message}" }
        if (done.isNotEmpty()) {
            val next = d
            update { next }
            setDrafts(_drafts.value.filterNot { it.id in done })
            viewModelScope.launch { runCatching { sync.syncNow() } }
            notices.tryEmit("${why}已上传 ${done.size} 份草稿" + if (errs.isNotEmpty()) "；" + errs.joinToString("；") else "")
        } else if (errs.isNotEmpty()) notices.tryEmit(errs.joinToString("；"))
        return done.size
    }

    private fun uploadDueDrafts() {
        if (!sync.loggedIn || _readOnly.value) return
        val now = System.currentTimeMillis()
        val due = _drafts.value.filter { (it.scheduledAt ?: Long.MAX_VALUE) <= now }.map { it.id }
        if (due.isNotEmpty()) uploadDrafts(due, "定时上传：")
    }

    private fun previewFile(): File? = previewCacheFile(file.parentFile!!, sync.accountId, sync.member?.takeIf { it.active }?.adminId)

    private fun readPreview(cache: File?): AppData? =
        cache?.let { runCatching { json.decodeFromString<AppData>(it.readText()) }.getOrNull() }

    private fun loadPreview(): AppData {
        val local = load()
        val cached = readPreview(previewFile())
        // 积分规则、科目、理由用老师的（缓存里有就用缓存）；主题等显示设置用本机的
        return (cached ?: AppData()).let { it.copy(settings = (if (cached != null) it.settings else local.settings).withLocalDisplay(local.settings)) }
    }

    private fun previewing() = !sync.loggedIn || sync.isMember

    private fun showPreview(remote: AppData) {
        val cur = _data.value
        _data.value = remote.copy(
            // 计分按老师的规则算（普通用户看到的积分和老师一致）；只保留本机的显示设置
            settings = remote.settings.withLocalDisplay(cur.settings),
            currentClassId = cur.currentClassId?.takeIf { id -> remote.classes.any { it.id == id } } ?: remote.currentClassId,
        )
    }

    /** 登录只等待身份确认；班级预览的网络请求属于 ViewModel，离开登录页后仍会完成。 */
    private fun startPreviewRefresh(readCache: Boolean = false): Job? {
        if (!previewing()) return null
        previewJob?.takeIf { it.isActive }?.let { return it }
        val account = sync.accountId
        val member = sync.isMember
        fun sameAccount() = previewing() && sync.accountId == account && sync.isMember == member
        return viewModelScope.launch {
            if (readCache) {
                val source = previewFile()
                val cached = withContext(Dispatchers.IO) { readPreview(source) }
                if (!sameAccount()) return@launch
                if (cached != null && previewFile() == source) showPreview(cached)
            }
            val remote = try {
                if (member) sync.pullMemberData() else sync.pullPublic()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { return@launch }
            if (remote == null || !sameAccount()) return@launch
            val cache = previewFile() ?: return@launch
            showPreview(remote)
            withContext(Dispatchers.IO) { runCatching { cache.writeText(json.encodeToString(remote)) } }
        }.also { previewJob = it }
    }

    suspend fun refreshPreview() { startPreviewRefresh()?.join() }

    private suspend fun enterEditMode() {
        previewJob?.cancel()
        val d = withContext(Dispatchers.IO) { load() }
        undoStack.clear()
        _data.value = d
        _readOnly.value = false
        applyAutoResets()
    }

    private fun enterPreviewMode() {
        previewJob?.cancel()
        undoStack.clear()
        _readOnly.value = true
        _data.value = AppData(settings = Settings().withLocalDisplay(_data.value.settings))
        startPreviewRefresh(readCache = true)
    }

    fun onResume() {
        if (sync.loggedIn && !sync.isMember) sync.onResume() else startPreviewRefresh()
        uploadDueDrafts()
        applyAutoResets()
    }

    private fun load(): AppData {
        return try {
            if (file.exists()) json.decodeFromString<AppData>(file.readText()) else AppData()
        } catch (e: Exception) {
            val bak = File(file.parentFile, "hwcounter.broken.json")
            runCatching { file.copyTo(bak, overwrite = true) }
            AppData()
        }
    }

    private fun persist() {
        val snapshot = _data.value
        saveJob?.cancel()
        saveJob = viewModelScope.launch(Dispatchers.IO) {
            delay(250)
            if (!mainSnapshot.save { json.encodeToString(snapshot) }) {
                notices.tryEmit("本机保存失败，请检查存储空间并及时导出备份")
                return@launch
            }
            // 自动备份：有改动且距上次备份超过 10 分钟
            if (autoBackup.value && !_readOnly.value) backup(LocalBackups.Reason.AUTO, force = false)
        }
    }

    /** 备份文本：完整数据，不含 AI API Key */
    private fun backupText(d: AppData): String = json.encodeToString(d.copy(settings = d.settings.copy(ai = d.settings.ai.copy(apiKey = ""))))

    /**
     * 写一份本机备份（在 IO 线程调用）。[force] 为 false 时，数据和上次备份一样就不写；
     * 自动备份还要求距上次超过 10 分钟（[ignoreInterval] 为 true 时不看间隔）。只备份老师自己的数据，预览 / 普通用户不备份。
     */
    private fun backup(reason: LocalBackups.Reason, force: Boolean, ignoreInterval: Boolean = false, d: AppData = _data.value): LocalBackups.Entry? = synchronized(backupLock) {
        if (_readOnly.value || d.classes.isEmpty()) return null
        val text = try { backupText(d) } catch (_: IllegalArgumentException) {
            notices.tryEmit("备份失败，请检查积分和成绩中的异常数值")
            return null
        }
        val h = text.hashCode()
        val last = if (backupPrefs.contains("hash")) backupPrefs.getInt("hash", 0) else null
        if (!force) {
            if (h == last) return null
            if (!ignoreInterval && !backups.due(h, last)) return null
        }
        val e = backups.save(text, d, reason) ?: return null
        backupPrefs.edit().putInt("hash", h).apply()
        backupTick.value++
        e
    }

    /** 危险操作（从云端覆盖、恢复、清空）前先把当前数据存一份 */
    private fun safetyBackup(reason: LocalBackups.Reason) {
        val d = _data.value
        if (_readOnly.value || d.classes.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) { backup(reason, force = false, ignoreInterval = true, d = d) }
    }

    /** 立即备份（设置里的按钮）；返回 null 表示没有可备份的数据 */
    suspend fun backupNow(): LocalBackups.Entry? = withContext(Dispatchers.IO) { backup(LocalBackups.Reason.MANUAL, force = true) }

    fun setAutoBackup(on: Boolean) {
        autoBackup.value = on
        backupPrefs.edit().putBoolean("enabled", on).apply()
    }

    /** 从本机备份恢复（恢复前会先备份当前数据，恢复本身也可以撤销） */
    suspend fun restoreLocalBackup(e: LocalBackups.Entry): Boolean {
        val text = withContext(Dispatchers.IO) { runCatching { backups.read(e) }.getOrNull() } ?: return false
        return restoreBackup(text)
    }

    fun deleteLocalBackup(e: LocalBackups.Entry) { backups.delete(e); backupTick.value++ }

    fun update(undoable: Boolean = true, f: (AppData) -> AppData) {
        val old = _data.value
        val new = f(old)
        if (new == old) return
        if (_readOnly.value) {
            // 预览模式 / 普通用户：班级数据和老师的规则只读；只允许切换班级、改主题等本机显示设置
            if (new.classes != old.classes) {
                notices.tryEmit(if (sync.isMember) "普通用户只能查看，不能修改" else "预览模式：登录后才能修改")
                return
            }
            if (teacherOwned(new.settings) != teacherOwned(old.settings)) {
                notices.tryEmit(if (sync.isMember) "积分规则由老师设置，普通用户不能修改" else "预览模式：登录后才能修改积分规则")
                return
            }
            _data.value = new
            if (new.settings != old.settings) {
                displayJob?.cancel()
                displayJob = viewModelScope.launch(Dispatchers.IO) {
                    val saved = mainSnapshot.save {
                        // 在同一个写锁内读取，避免显示设置覆盖老师新保存的班级。读不到旧文件时不覆盖。
                        val main = if (file.exists()) json.decodeFromString<AppData>(file.readText()) else AppData()
                        json.encodeToString(main.copy(settings = main.settings.withLocalDisplay(new.settings)))
                    }
                    if (!saved) notices.tryEmit("显示设置未能保存，请检查本机存储")
                }
            }
            return
        }
        if (undoable) {
            undoStack.addLast(old)
            while (undoStack.size > 30) undoStack.removeFirst()
        }
        _data.value = new
        persist()
        sync.onLocalChange()
    }

    val canUndo: Boolean get() = undoStack.isNotEmpty()

    fun undo(): Boolean {
        if (_readOnly.value) return false
        val prev = undoStack.removeLastOrNull() ?: return false
        _data.value = prev
        persist()
        sync.onLocalChange()
        return true
    }

    fun currentClass(d: AppData = _data.value): SchoolClass? =
        d.classes.firstOrNull { it.id == d.currentClassId } ?: d.classes.firstOrNull()

    fun updateClass(classId: String? = null, undoable: Boolean = true, f: (SchoolClass) -> SchoolClass) = update(undoable) { d ->
        val id = classId ?: currentClass(d)?.id ?: return@update d
        d.copy(classes = d.classes.map { if (it.id == id) f(it) else it })
    }

    fun updateSettings(f: (Settings) -> Settings) = update(false) { it.copy(settings = f(it.settings)) }

    private val homeworkPresetStore = HomeworkPresetStore(app, json)
    internal val homeworkPresets = homeworkPresetStore.state

    internal fun saveHomeworkPreset(level: HomeworkIntensity, name: String) {
        if (_readOnly.value) return
        val preset = HomeworkPreset(name.trim().take(24).ifBlank { level.label }, HomeworkScoring(_data.value.settings.rules))
        homeworkPresetStore.update { it.copy(slots = it.slots + (level to preset)) }
    }

    internal fun moveHomeworkPreset(from: HomeworkIntensity, to: HomeworkIntensity) {
        if (!_readOnly.value) homeworkPresetStore.update { it.move(from, to) }
    }

    /** 返回规则是否变化。当前账号不能应用或档位为空时返回 null。 */
    internal fun applyHomeworkPreset(level: HomeworkIntensity): Boolean? {
        if (_readOnly.value) return null
        val preset = homeworkPresets.value.slots[level] ?: return null
        val changed = HomeworkScoring(_data.value.settings.rules) != preset.scoring
        if (changed) update { data ->
            data.copy(settings = data.settings.copy(rules = preset.scoring.applyTo(data.settings.rules)))
        }
        homeworkPresetStore.update { it.copy(lastApplied = level) }
        return changed
    }

    // ---------- 班级 ----------
    fun switchClass(id: String) = update(false) { it.copy(currentClassId = id) }

    fun addClass(name: String, emoji: String) = update { d ->
        val c = SchoolClass(name = name, emoji = emoji)
        d.copy(classes = d.classes + c, currentClassId = c.id)
    }

    fun renameClass(id: String, name: String, emoji: String) = updateClass(id) { it.copy(name = name, emoji = emoji) }

    fun deleteClass(id: String) = update { d ->
        val rest = d.classes.filterNot { it.id == id }
        d.copy(classes = rest, currentClassId = if (d.currentClassId == id) rest.firstOrNull()?.id else d.currentClassId)
    }

    // ---------- 作业 ----------
    fun createAssignment(title: String, subject: String, graded: Boolean = false): String {
        val a0 = Assignment(title = title, subject = subject, graded = graded)
        var id = a0.id
        updateClass { c ->
            val leaves = c.students.filter { it.longLeave }.associate { it.id to HwStatus.LEAVE }
            val a = a0.copy(statuses = leaves)
            id = a.id
            c.copy(assignments = c.assignments + a)
        }
        return id
    }

    fun editAssignment(id: String, f: (Assignment) -> Assignment) = updateClass { c ->
        c.copy(assignments = c.assignments.map { if (it.id == id) f(it) else it })
    }

    fun deleteAssignment(id: String) = updateClass { c -> c.copy(assignments = c.assignments.filterNot { it.id == id }) }

    fun setStatus(assignmentId: String, studentIds: Collection<String>, status: HwStatus) = editAssignment(assignmentId) { a ->
        val m = a.statuses.toMutableMap()
        studentIds.forEach { if (status == HwStatus.NONE) m.remove(it) else m[it] = status }
        // 改成其他状态时取消复审不合格、补交和抄袭标记
        a.copy(statuses = m, reviewFailed = a.reviewFailed - studentIds.toSet(), makeup = a.makeup - studentIds.toSet()).withoutPlagiarism(studentIds)
    }

    /** 抄袭：抄袭者抄了提供者的，双方都记为未交（扣分翻倍，累犯加重） */
    fun markPlagiarism(assignmentId: String, receivers: Collection<String>, providers: Collection<String>) = editAssignment(assignmentId) { a ->
        val p = a.plagiarism.toMutableMap()
        // 提供者就是这次选的人；一个都没选 = 提供者不明
        val real = providers.filter { it != UNKNOWN_PROVIDER }.distinct()
        for (r in receivers) p[r] = real.filter { it != r }.ifEmpty { listOf(UNKNOWN_PROVIDER) }
        a.copy(statuses = a.statuses + (receivers + real).associateWith { HwStatus.MISSING }, plagiarism = p)
    }

    /** 取消这些同学的抄袭标记（状态保持“未交”，需要时再改） */
    fun clearPlagiarism(assignmentId: String, studentIds: Collection<String>) = editAssignment(assignmentId) { it.withoutPlagiarism(studentIds) }

    /** 复审不合格：记为未交（多算一次未交），扣分翻倍 */
    fun markReviewFailed(assignmentId: String, studentIds: Collection<String>) = editAssignment(assignmentId) { a ->
        a.copy(statuses = a.statuses + studentIds.associateWith { HwStatus.MISSING }, reviewFailed = (a.reviewFailed + studentIds).distinct())
    }

    /** 作业评分：设置 / 清除一批同学的完成度（value 为 null 时清除） */
    fun setGrades(assignmentId: String, studentIds: Collection<String>, value: Double?) = editAssignment(assignmentId) { it.withGrades(studentIds, value) }

    /** 补交：仍记为未交（照常算未交次数、组长惩罚），这一次扣分减半 */
    fun markMakeup(assignmentId: String, studentIds: Collection<String>) = editAssignment(assignmentId) { a ->
        a.copy(statuses = a.statuses + studentIds.associateWith { HwStatus.MISSING }, makeup = (a.makeup + studentIds).distinct())
    }

    /** 取消补交标记（仍为未交，扣分恢复） */
    fun clearMakeup(assignmentId: String, studentIds: Collection<String>) = editAssignment(assignmentId) { a ->
        a.copy(makeup = a.makeup - studentIds.toSet())
    }

    /** 未登记的人 -> 某状态 */
    fun fillRemaining(assignmentId: String, status: HwStatus) = updateClass { c ->
        c.copy(assignments = c.assignments.map { a ->
            if (a.id != assignmentId) a else {
                val m = a.statuses.toMutableMap()
                val filled = c.students.map { it.id }.filter { (m[it] ?: HwStatus.NONE) == HwStatus.NONE }.toSet()
                filled.forEach { m[it] = status }
                a.copy(statuses = m, makeup = a.makeup - filled)
            }
        })
    }

    fun setComment(assignmentId: String, studentId: String, text: String) = editAssignment(assignmentId) { a ->
        val m = a.comments.toMutableMap()
        if (text.isBlank()) m.remove(studentId) else m[studentId] = text
        a.copy(comments = m)
    }

    // ---------- 积分 ----------
    fun addScore(studentIds: Collection<String>, delta: Double, reason: String) {
        if (!delta.isFinite() || delta == 0.0 || studentIds.isEmpty()) return
        val ids = studentIds.toSet()
        updateClass { c ->
            c.copy(scores = c.scores + c.students.filter { it.id in ids }.map { ScoreEntry(studentId = it.id, delta = delta, reason = reason) })
        }
    }

    fun removeScore(entryId: String) = updateClass { c -> c.copy(scores = c.scores.filterNot { it.id == entryId }) }

    fun clearScores() = updateClass { c -> c.copy(scores = emptyList(), recharges = emptyList()) }

    fun resetScores(studentIds: Collection<String>, target: Double) = updateClass { c ->
        c.resetStudentScores(_data.value.settings.rules, studentIds, target)
    }

    /** 积分重置：只重置积分并留下记录，历史加减分与作业状态不变 */
    fun rechargeScores(studentIds: Collection<String>, target: Double, note: String = "", effectiveAt: Long? = null, assignmentId: String? = null) = updateClass { c ->
        c.recharge(_data.value.settings.rules, studentIds, target, note, effectiveAt = effectiveAt, assignment = c.assignments.firstOrNull { it.id == assignmentId })
    }

    // ---------- 考试 / 小组 ----------
    fun upsertExam(e: Exam) = updateClass { it.upsertExam(e) }
    fun deleteExam(id: String) = updateClass { it.removeExam(id) }
    /** 不计入分析：ids 里的考试设为 skip（其余不变） */
    fun setSkipAnalysis(ids: Collection<String>, skip: Boolean) = updateClass { c -> val set = ids.toSet(); c.copy(exams = c.exams.map { if (it.id in set) it.copy(skipAnalysis = skip) else it }) }
    /** 一次选好哪些考试不计入分析（其余都计入） */
    fun setSkippedExams(skipped: Set<String>) = updateClass { c -> c.copy(exams = c.exams.map { it.copy(skipAnalysis = it.id in skipped) }) }
    fun setExamScore(examId: String, studentId: String, score: Double?, absent: Boolean = false) = updateClass { c ->
        c.copy(exams = c.exams.map { e ->
            if (e.id != examId) e else e.copy(
                scores = if (score == null || absent) e.scores - studentId else e.scores + (studentId to score),
                absent = if (absent) (e.absent + studentId).distinct() else e.absent - studentId,
            )
        })
    }
    /** 把一批同学记为缺考（会去掉他们的分数） */
    fun markAbsent(examId: String, studentIds: Collection<String>) = updateClass { c ->
        val ids = studentIds.toSet()
        c.copy(exams = c.exams.map { e -> if (e.id != examId) e else e.copy(scores = e.scores - ids, absent = (e.absent + ids).distinct()) })
    }
    /** 取消缺考（scores=false）或清除成绩（scores=true） */
    fun clearExamMarks(examId: String, studentIds: Collection<String>, scores: Boolean) = updateClass { c ->
        val ids = studentIds.toSet()
        c.copy(exams = c.exams.map { e -> if (e.id != examId) e else if (scores) e.copy(scores = e.scores - ids) else e.copy(absent = e.absent - ids) })
    }
    fun setGroupLeader(group: String, studentId: String?) = updateClass { it.setGroupLeader(group, studentId) }
    /** 设为 / 取消课代表（可以同时是组长） */
    fun setRep(studentId: String, on: Boolean) = updateClass { c -> c.copy(reps = if (on) (c.reps + studentId).distinct() else c.reps - studentId) }

    /** 撤销某次重置（删除记录，分数按全部历史重新计算） */
    fun removeRecharge(id: String) = updateClass { c -> c.undoRecharge(id) }

    /** 设置每月定期重置（null = 关闭并清除设置） */
    fun setAutoReset(ar: AutoReset?) {
        updateClass { c -> c.copy(autoReset = ar?.let { n -> n.copy(skipped = (c.autoReset?.skipped.orEmpty() + n.skipped).distinct()) } ?: c.autoReset?.copy(enabled = false)) }
        applyAutoResets()
    }

    /** 补上所有班级到期的定期重置，以及与之联动的结算（打开 App、回到前台时调用） */
    fun applyAutoResets(now: Long = System.currentTimeMillis()) {
        if (_readOnly.value) return
        // 第一次运行新版本时记下联动结算的起点，之前的定期重置不追溯结算
        if (_data.value.settings.rules.settlement.autoSince <= 0L)
            update(undoable = false) { it.copy(settings = it.settings.copy(rules = it.settings.rules.copy(settlement = it.settings.rules.settlement.copy(autoSince = now)))) }
        val d = _data.value
        val rules = d.settings.rules
        fun step(c: SchoolClass) = Settle.applyAuto(c.applyAutoReset(rules, now), rules)
        val next = d.classes.map { step(it) }
        if (next.indices.any { next[it] != d.classes[it] }) update(undoable = false) { it.copy(classes = it.classes.map { c -> step(c) }) }
    }

    /** 结算：写入记录和每人加减分；[resetTo] 不为空时随即开始新一轮（结算分计入新一轮） */
    fun settle(s: Settlement, resetTo: Double?) = updateClass { c ->
        if (resetTo == null) Settle.apply(c, s)
        else {
            val withReset = c.recharge(_data.value.settings.rules, c.students.map { it.id }, resetTo, "${s.title}后开始新一轮", time = s.time)
            Settle.apply(withReset, s.copy(resetId = withReset.recharges.last().id), entryTime = s.time + 1)
        }
    }

    /** 撤销结算（同时删除结算产生的加减分；若结算时开始了新一轮，那次重置也一起撤销） */
    fun undoSettlement(id: String) = updateClass { c ->
        val s = c.settlements.firstOrNull { it.id == id }
        val out = Settle.undo(c, id)
        if (s?.resetId != null && !id.startsWith(AUTO_SETTLE_PREFIX)) out.removeRecharge(s.resetId) else out
    }

    /** 批量加减分：每人分值可以不同 */
    fun addScores(deltas: Map<String, Double>, reason: String) {
        val items = deltas.filterValues { it.isFinite() && it != 0.0 }
        if (items.isEmpty()) return
        val t = System.currentTimeMillis()
        updateClass { c ->
            c.copy(scores = c.scores + c.students.filter { it.id in items }.map { ScoreEntry(studentId = it.id, delta = items.getValue(it.id), reason = reason, time = t) })
        }
    }

    // ---------- 学生 ----------
    fun upsertStudent(s: Student) = updateClass { c ->
        if (c.students.any { it.id == s.id }) c.copy(students = c.students.map { if (it.id == s.id) s else it })
        else c.copy(students = c.students + s)
    }

    fun deleteStudent(id: String) = updateClass { c ->
        c.copy(
            students = c.students.filterNot { it.id == id },
            scores = c.scores.filterNot { it.studentId == id },
            exams = c.exams.map { e -> e.copy(scores = e.scores - id, absent = e.absent - id) },
            groupLeaders = c.groupLeaders.filterValues { it != id },
            recharges = c.recharges.mapNotNull { r ->
                if (id !in r.studentIds) r else r.copy(studentIds = r.studentIds - id, before = r.before - id).takeIf { it.studentIds.isNotEmpty() }
            },
            assignments = c.assignments.map { it.copy(statuses = it.statuses - id, makeup = it.makeup - id) },
            seating = c.seating?.let { it.copy(seats = it.seats - id) },
        )
    }

    /** 修改当前班级的座位表（null = 清空） */
    fun setSeating(classId: String? = null, f: (Seating?) -> Seating?) = updateClass(classId) { it.copy(seating = f(it.seating)) }

    fun sortStudents() = updateClass { c -> c.copy(students = c.students.sortedWith(compareBy({ it.no.length }, { it.no }))) }

    /** 导入名单：按学号合并（同学号更新姓名），或整体替换 */
    fun importRoster(r: RosterImport.Result, replace: Boolean, asNewClass: Boolean): Int {
        if (asNewClass) {
            update { d ->
                val c = SchoolClass(name = r.className ?: "新班级", students = r.students)
                d.copy(classes = d.classes + c, currentClassId = c.id)
            }
            return r.students.size
        }
        updateClass { c ->
            if (replace) c.copy(students = r.students, assignments = emptyList(), scores = emptyList(), recharges = emptyList(), exams = emptyList(), groupLeaders = emptyMap(), name = r.className ?: c.name)
            else {
                val byNo = c.students.associateBy { it.no }
                val merged = c.students.map { old ->
                    r.students.firstOrNull { it.no == old.no }?.let { n ->
                        old.copy(name = n.name, group = n.group.ifBlank { old.group }, gender = n.gender.ifBlank { old.gender })
                    } ?: old
                }
                c.copy(students = merged + r.students.filter { it.no !in byNo })
            }
        }
        return r.students.size
    }

    // ---------- 备份 ----------
    fun exportBackup(): String = Json { prettyPrint = true; encodeDefaults = true }.encodeToString(_data.value)

    suspend fun restoreBackup(text: String): Boolean = withContext(Dispatchers.Default) {
        if (_readOnly.value) {
            notices.tryEmit("预览模式：登录后才能恢复备份")
            return@withContext false
        }
        try {
            val d = json.decodeFromString<AppData>(text)
            // 本机的 AI Key 不随备份恢复丢失
            val keep = d.copy(settings = d.settings.copy(ai = d.settings.ai.copy(apiKey = d.settings.ai.apiKey.ifBlank { _data.value.settings.ai.apiKey })))
            withContext(Dispatchers.Main) { safetyBackup(LocalBackups.Reason.BEFORE_RESTORE); update { keep } }
            true
        } catch (e: Exception) {
            false
        }
    }

    /** 清空所有班级数据（保留设置） */
    fun resetAll() { safetyBackup(LocalBackups.Reason.BEFORE_RESET); update { AppData(settings = it.settings) } }
}

/** 旧版 preview_cache.json 没有记录来源，不能在切换账号时把它当作公开缓存。 */
internal fun previewCacheFile(dir: File, userId: String?, adminId: String?): File? {
    if (userId == null) return File(dir, "preview_public.json")
    if (userId.isBlank() || adminId.isNullOrBlank()) return null
    val key = UUID.nameUUIDFromBytes("$userId/$adminId".toByteArray(Charsets.UTF_8))
    return File(dir, "preview_member_$key.json")
}

/** 老师才能改的设置：积分规则（作业、考试、结算等）、科目、常用加减分理由 */
internal fun teacherOwned(s: Settings) = Triple(s.rules, s.subjects, s.quickReasons)

/** 保留这份设置里老师的规则，其余（主题、排版、识别、语音、反馈等本机设置）取 [local] 的 */
internal fun Settings.withLocalDisplay(local: Settings): Settings =
    local.copy(rules = rules, subjects = subjects, quickReasons = quickReasons)
