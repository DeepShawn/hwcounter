import Foundation
import SwiftUI

struct SyncState {
    var email: String? = nil
    var busy = false
    var message = ""
    var error = false
    var conflict: AppData? = nil
    var conflictVersion = 0
    var publicRead: Bool? = nil
    var previewState = "" // loading / ok / none / error
}

/// 数据中心：本机存储 + 撤销 + 云同步 + 未登录预览（只读）
@MainActor
final class Store: ObservableObject {
    @Published private(set) var data: AppData
    @Published var sync = SyncState()
    @Published var toast: String? = nil
    @Published private(set) var canUndo = false
    /// 草稿：只保存在本机（drafts.json），不进云端快照
    @Published private(set) var drafts: [Draft] = Store.loadDrafts()
    private var draftTimer: Timer? = nil

    /// 凭邀请码注册的普通用户：只读查看所属老师的数据（与安卓一致）
    @Published private(set) var member: MemberInfo? = nil
    var readOnly: Bool { sync.email == nil || member != nil }
    var isMember: Bool { member != nil }
    /// 登录入口默认隐藏：设置页底部的作业通图标连续点三下才显示（只存本机）；已登录时总是显示
    static let loginUnlockedKey = "loginUnlocked"
    static var loginUnlocked: Bool { UserDefaults.standard.bool(forKey: loginUnlockedKey) }

    private let cloud = CloudClient.shared
    private var undoStack: [AppData] = []
    private var syncTask: Task<Void, Never>? = nil
    private var toastTask: Task<Void, Never>? = nil

    private static let dir = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
    private static let file = dir.appendingPathComponent("hwcounter.json")
    private static let previewFile = dir.appendingPathComponent("preview_cache.json")
    private static let draftFile = dir.appendingPathComponent("drafts.json")

    init() {
        let logged = CloudClient.shared.session != nil
        // 上次是普通用户：先显示缓存的老师数据，等确认身份
        let wasMember = logged && Store.cachedRole(CloudClient.shared.session?.userId ?? "") == "member"
        data = logged && !wasMember ? Store.loadMain() : Store.loadPreview()
        sync.email = CloudClient.shared.session?.email
        Task { await self.start() }
        // 定时上传草稿：每 15 秒检查一次（App 在前台时）；错过的回到前台时立即补传
        draftTimer = Timer.scheduledTimer(withTimeInterval: 15, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.uploadDueDrafts() }
        }
    }

    // ---------- 草稿 ----------
    private static func loadDrafts() -> [Draft] {
        LocalJSONFile.read([Draft].self, from: draftFile) ?? []
    }
    private func setDrafts(_ list: [Draft]) {
        drafts = list
        LocalJSONFile.write(list, to: Store.draftFile)
    }
    func addDraft(_ d: Draft) { setDrafts([d] + drafts) }
    func addDrafts(_ ds: [Draft]) { setDrafts(ds + drafts) }
    func deleteDraft(_ id: String) { setDrafts(drafts.filter { $0.id != id }) }
    func editDraft(_ id: String, _ f: (inout Draft) -> Void) {
        var list = drafts
        guard let i = list.firstIndex(where: { $0.id == id }) else { return }
        f(&list[i]); list[i].updatedAt = nowMillis()
        setDrafts(list)
    }
    func setDraftStatus(_ id: String, _ ids: [String], _ st: HwStatus) {
        editDraft(id) { d in for s in ids { if st == .NONE { d.statuses.removeValue(forKey: s) } else { d.statuses[s] = st.rawValue } } }
    }
    func setDraftComment(_ id: String, _ sid: String, _ text: String) {
        editDraft(id) { d in if text.trimmingCharacters(in: .whitespaces).isEmpty { d.comments.removeValue(forKey: sid) } else { d.comments[sid] = text } }
    }

    /// 上传草稿：写进作业 → 立即同步到云端。返回成功上传的份数
    @discardableResult
    func uploadDrafts(_ ids: [String], why: String = "") -> Int {
        if readOnly { say(Store.loginUnlocked ? "请先在“设置”里登录，才能上传到云端" : "预览模式：不能上传到云端"); return 0 }
        var d = data, done: [String] = [], errs: [String] = []
        for dr in drafts where ids.contains(dr.id) {
            do { d = try StatTable.apply(d, dr); done.append(dr.id) } catch { errs.append("\(dr.title.isEmpty ? "草稿" : dr.title)：\(error.localizedDescription)") }
        }
        if !done.isEmpty {
            let next = d
            update { $0 = next }
            setDrafts(drafts.filter { !done.contains($0.id) })
            syncTask?.cancel()
            Task { await runSync() }
            say("\(why)已上传 \(done.count) 份草稿" + (errs.isEmpty ? "" : "；" + errs.joined(separator: "；")))
        } else if !errs.isEmpty { say(errs.joined(separator: "；")) }
        return done.count
    }

    func uploadDueDrafts() {
        guard !readOnly else { return }
        let now = nowMillis()
        let due = drafts.filter { ($0.scheduledAt ?? Int64.max) <= now }.map(\.id)
        if !due.isEmpty { uploadDrafts(due, why: "定时上传：") }
    }

    private func start() async {
        if cloud.session != nil {
            await resolveRole()
            if isMember { await refreshPreview() } else { applyAutoResets(); await runSync() }
        } else { applyAutoResets(); await refreshPreview() }
    }

    // ---------- 身份 ----------
    private static func cachedRole(_ uid: String) -> String? { UserDefaults.standard.string(forKey: "role.\(uid)") }
    /// 读取身份；网络不通时用上次的结果
    private func resolveRole() async {
        guard let uid = cloud.session?.userId else { member = nil; return }
        if let me = try? await cloud.me() {
            UserDefaults.standard.set(me.isMember ? "member" : "teacher", forKey: "role.\(uid)")
            member = me.isMember ? me : nil
        } else if Store.cachedRole(uid) == "member" {
            member = member ?? MemberInfo(role: "member", userId: uid, adminId: nil, username: CloudConfig.displayEmail(cloud.session?.email) ?? "", displayName: "", status: "active")
        } else { member = nil }
    }

    // ---------- 本机文件 ----------
    private static func read(_ url: URL) -> AppData? {
        LocalJSONFile.read(AppData.self, from: url)
    }
    private static func loadMain() -> AppData { read(file) ?? AppData() }
    private static func loadPreview() -> AppData {
        guard let cached = read(previewFile) else {
            var empty = AppData()
            empty.settings = loadMain().settings
            return empty
        }
        return previewWithLocalSettings(cached)
    }
    private static func previewWithLocalSettings(_ snapshot: AppData) -> AppData {
        var preview = snapshot
        var settings = loadMain().settings
        settings["rules"] = snapshot.settings["rules"]
        preview.settings = settings
        return preview
    }
    private static func write(_ d: AppData, to url: URL) {
        LocalJSONFile.write(d, to: url)
    }

    // ---------- 提示 ----------
    func say(_ msg: String) {
        toast = msg
        toastTask?.cancel()
        toastTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            if !Task.isCancelled { self?.toast = nil }
        }
    }

    // ---------- 修改 ----------
    func update(undoable: Bool = true, _ f: (inout AppData) -> Void) {
        let old = data
        var new = old
        f(&new)
        if new == old { return }
        if readOnly {
            // 预览模式 / 普通用户：班级数据和老师的规则只读；只允许切换班级、改主题等本机显示设置
            if new.classes != old.classes || new.rules != old.rules {
                say(isMember ? "普通用户只能查看，不能修改" : Store.loginUnlocked ? "预览模式：登录后才能修改" : "预览模式：只能查看"); return
            }
            data = new
            var main = Store.loadMain()
            if isMember {
                main.theme = new.theme
            } else {
                var settings = new.settings
                settings["rules"] = main.settings["rules"]
                main.settings = settings
            }
            Store.write(main, to: Store.file)
            return
        }
        if undoable {
            undoStack.append(old)
            if undoStack.count > 30 { undoStack.removeFirst() }
        }
        data = new
        canUndo = !undoStack.isEmpty
        Store.write(new, to: Store.file)
        scheduleSync()
    }

    func undo() {
        guard !readOnly, let prev = undoStack.popLast() else { return }
        data = prev
        canUndo = !undoStack.isEmpty
        Store.write(prev, to: Store.file)
        scheduleSync()
    }

    private func replaceAll(_ d: AppData) {
        data = d
        Store.write(d, to: Store.file)
    }

    func updateClass(_ id: String? = nil, undoable: Bool = true, _ f: @escaping (inout SchoolClass) -> Void) {
        update(undoable: undoable) { d in
            guard let cid = id ?? d.currentClass?.id, let i = d.classes.firstIndex(where: { $0.id == cid }) else { return }
            f(&d.classes[i])
        }
    }

    func editAssignment(_ aid: String, _ f: @escaping (inout Assignment) -> Void) {
        updateClass { c in
            if let i = c.assignments.firstIndex(where: { $0.id == aid }) { f(&c.assignments[i]) }
        }
    }

    // 班级
    func switchClass(_ id: String) { update(undoable: false) { $0.currentClassId = id } }
    func addClass(name: String, emoji: String) {
        update { d in
            let c = SchoolClass(name: name, emoji: emoji)
            d.classes.append(c); d.currentClassId = c.id
        }
    }
    func renameClass(_ id: String, name: String, emoji: String) { updateClass(id) { $0.name = name; $0.emoji = emoji } }
    func deleteClass(_ id: String) {
        update { d in
            d.classes.removeAll { $0.id == id }
            if d.currentClassId == id { d.currentClassId = d.classes.first?.id }
        }
    }

    // 作业
    @discardableResult
    func createAssignment(title: String, subject: String, graded: Bool = false) -> String {
        var a = Assignment(title: title, subject: subject)
        a.graded = graded
        if let c = data.currentClass {
            for s in c.students where s.longLeave { a.statuses[s.id] = HwStatus.LEAVE.rawValue }
        }
        let new = a
        updateClass { $0.assignments.append(new) }
        return a.id
    }
    /// 作业评分：设置 / 清除一批同学的完成度（value 为 nil 时清除）
    func setGrades(_ aid: String, _ ids: [String], _ value: Double?) { editAssignment(aid) { $0.setGrades(ids, value) } }
    func deleteAssignment(_ id: String) { updateClass { $0.assignments.removeAll { $0.id == id } } }
    func setStatus(_ aid: String, _ ids: [String], _ st: HwStatus) {
        editAssignment(aid) { a in
            for id in ids { if st == .NONE { a.statuses.removeValue(forKey: id) } else { a.statuses[id] = st.rawValue } }
            // 改成其他状态时取消复审不合格、补交和抄袭标记
            a.reviewFailed.removeAll { ids.contains($0) }
            a.makeup.removeAll { ids.contains($0) }
            a.removePlagiarism(ids)
        }
    }
    /// 抄袭：抄袭者抄了提供者的，双方都记为未交（扣分翻倍，累犯加重）
    func markPlagiarism(_ aid: String, receivers: [String], providers: [String]) {
        editAssignment(aid) { a in
            // 提供者就是这次选的人；一个都没选 = 提供者不明
            var real: [String] = []
            for p in providers where p != unknownProviderId && !real.contains(p) { real.append(p) }
            for r in receivers { let l = real.filter { $0 != r }; a.plagiarism[r] = l.isEmpty ? [unknownProviderId] : l }
            for id in receivers + real { a.statuses[id] = HwStatus.MISSING.rawValue }
        }
    }
    /// 取消抄袭标记（状态保持未交）
    func clearPlagiarism(_ aid: String, _ ids: [String]) { editAssignment(aid) { $0.removePlagiarism(ids) } }
    /// 复审不合格：记为未交（多算一次未交），扣分翻倍；没复审的默认合格
    func markReviewFailed(_ aid: String, _ ids: [String]) {
        editAssignment(aid) { a in
            for id in ids { a.statuses[id] = HwStatus.MISSING.rawValue; if !a.reviewFailed.contains(id) { a.reviewFailed.append(id) } }
        }
    }
    /// 补交：仍记为未交（照常算未交次数、组长惩罚），这一次扣分减半
    func markMakeup(_ aid: String, _ ids: [String]) {
        editAssignment(aid) { a in
            for id in ids { a.statuses[id] = HwStatus.MISSING.rawValue; if !a.makeup.contains(id) { a.makeup.append(id) } }
        }
    }
    /// 取消补交（仍为未交，扣分恢复）
    func clearMakeup(_ aid: String, _ ids: [String]) { editAssignment(aid) { a in a.makeup.removeAll { ids.contains($0) } } }
    func fillRemaining(_ aid: String, _ st: HwStatus) {
        updateClass { c in
            guard let i = c.assignments.firstIndex(where: { $0.id == aid }) else { return }
            for s in c.students where c.assignments[i].status(s.id) == .NONE {
                c.assignments[i].statuses[s.id] = st.rawValue
                c.assignments[i].makeup.removeAll { $0 == s.id }
            }
        }
    }
    func setComment(_ aid: String, _ sid: String, _ text: String) {
        editAssignment(aid) { a in
            if text.trimmingCharacters(in: .whitespaces).isEmpty { a.comments.removeValue(forKey: sid) } else { a.comments[sid] = text }
        }
    }

    // 积分
    func addScore(_ ids: [String], _ delta: Double, _ reason: String, classId: String? = nil) {
        guard delta.isFinite, delta != 0, !ids.isEmpty else { return }
        let selected = Set(ids)
        updateClass(classId) { c in
            c.scores += c.students.filter { selected.contains($0.id) }.map { ScoreEntry(studentId: $0.id, delta: delta, reason: reason) }
        }
    }
    func removeScore(_ id: String) { updateClass { $0.scores.removeAll { $0.id == id } } }

    func resetScores(_ ids: [String], target: Double, classId: String) {
        let rules = data.rules
        updateClass(classId) { $0 = $0.resettingScores(rules, ids: ids, target: target) }
    }
    /// 积分重置：只重置积分并留下记录
    func rechargeScores(_ ids: [String], target: Double, note: String, classId: String, effectiveAt: Int64? = nil, assignmentId: String? = nil) {
        let rules = data.rules
        updateClass(classId) { $0 = $0.recharging(rules, ids: ids, target: target, note: note, effectiveAt: effectiveAt, assignmentId: assignmentId) }
    }
    func removeRecharge(_ id: String, classId: String) { updateClass(classId) { $0 = $0.undoingRecharge(id) } }

    /// 补上所有班级到期的每月定期重置
    func applyAutoResets() {
        guard !readOnly else { return }
        let rules = data.rules
        let next = data.classes.map { $0.applyingAutoReset(rules) }
        if next != data.classes { update(undoable: false) { $0.classes = $0.classes.map { $0.applyingAutoReset(rules) } } }
    }

    // 考试（与安卓 AppViewModel 同样的规则）
    func upsertExam(_ e: Exam) {
        updateClass { c in if let i = c.exams.firstIndex(where: { $0.id == e.id }) { c.exams[i] = e } else { c.exams.append(e) } }
    }
    func deleteExam(_ id: String) { updateClass { $0.exams.removeAll { $0.id == id } } }
    /// 一次选好哪些考试不计入分析（其余都计入）
    func setSkippedExams(_ ids: Set<String>) { updateClass { c in for i in c.exams.indices { c.exams[i].skipAnalysis = ids.contains(c.exams[i].id) } } }
    /// 录入一位同学的成绩（score 为 nil 时清除），absent 为 true 时记为缺考
    func setExamScore(_ eid: String, _ sid: String, _ score: Double?, absent: Bool = false) {
        updateClass { c in
            guard let i = c.exams.firstIndex(where: { $0.id == eid }) else { return }
            if absent || score == nil { c.exams[i].scores.removeValue(forKey: sid) } else { c.exams[i].scores[sid] = score }
            if absent { if !c.exams[i].absent.contains(sid) { c.exams[i].absent.append(sid) } } else { c.exams[i].absent.removeAll { $0 == sid } }
        }
    }

    // 组长、课代表
    func setGroupLeader(_ group: String, _ sid: String?) { updateClass { c in if let sid { c.groupLeaders[group] = sid } else { c.groupLeaders.removeValue(forKey: group) } } }
    func setRep(_ sid: String, _ on: Bool) { updateClass { c in c.reps.removeAll { $0 == sid }; if on { c.reps.append(sid) } } }
    /// 保存同学，同时设置课代表、组长（一次撤销）
    func saveStudent(_ s: Student, rep: Bool, leader: Bool) {
        updateClass { c in
            if let i = c.students.firstIndex(where: { $0.id == s.id }) { c.students[i] = s } else { c.students.append(s) }
            c.reps.removeAll { $0 == s.id }; if rep { c.reps.append(s.id) }
            if let old = c.groupLeaders.first(where: { $0.value == s.id })?.key, !leader || old != s.group { c.groupLeaders.removeValue(forKey: old) }
            if leader && !s.group.isEmpty { c.groupLeaders[s.group] = s.id }
        }
    }

    // 学生
    func upsertStudent(_ s: Student) {
        updateClass { c in
            if let i = c.students.firstIndex(where: { $0.id == s.id }) { c.students[i] = s } else { c.students.append(s) }
        }
    }
    func deleteStudent(_ id: String) {
        updateClass { c in
            c.students.removeAll { $0.id == id }
            c.scores.removeAll { $0.studentId == id }
            for i in c.exams.indices { c.exams[i].scores.removeValue(forKey: id); c.exams[i].absent.removeAll { $0 == id } }
            c.groupLeaders = c.groupLeaders.filter { $0.value != id }
            c.recharges = c.recharges.compactMap { r in
                var r = r; r.studentIds.removeAll { $0 == id }; r.before.removeValue(forKey: id)
                return r.studentIds.isEmpty ? nil : r
            }
            c.seating?.seats.removeValue(forKey: id)
            for i in c.assignments.indices {
                c.assignments[i].statuses.removeValue(forKey: id)
                c.assignments[i].comments.removeValue(forKey: id)
                c.assignments[i].makeup.removeAll { $0 == id }
            }
        }
    }
    func importRoster(className: String?, students: [Student], mode: Int) {
        // mode 0 合并 1 替换 2 新班级
        if mode == 2 || data.classes.isEmpty {
            update { d in
                let c = SchoolClass(name: className ?? "新班级", students: students)
                d.classes.append(c); d.currentClassId = c.id
            }
            return
        }
        updateClass { c in
            if mode == 1 {
                c.students = students; c.assignments = []; c.scores = []; c.recharges = []; c.exams = []; c.groupLeaders = [:]
                if let n = className { c.name = n }
            } else {
                for n in students {
                    if let i = c.students.firstIndex(where: { $0.no == n.no }) {
                        c.students[i].name = n.name
                        if !n.group.isEmpty { c.students[i].group = n.group }
                        if !n.gender.isEmpty { c.students[i].gender = n.gender }
                    } else { c.students.append(n) }
                }
            }
        }
    }

    /// 修改当前班级的座位表（nil = 清空）
    func setSeating(_ f: @escaping (Seating?) -> Seating?) { updateClass { $0.seating = f($0.seating) } }

    func setSetting(_ f: (inout AppData) -> Void) { update(undoable: false, f) }

    // ---------- 预览 ----------
    func refreshPreview() async {
        if let m = member {
            // 普通用户：读取所属老师的数据，积分按老师的规则算；只保留本机的主题
            sync.previewState = "loading"
            do {
                let me = (try? await cloud.me()) ?? m
                if me.isMember { member = me }
                guard me.status == "active", let adm = me.adminId, let row = try await cloud.pullOf(adm) else { sync.previewState = "none"; return }
                Store.write(row.data, to: Store.previewFile)
                guard isMember else { return }
                var d = row.data
                d.theme = Store.loadMain().theme
                if let cur = data.currentClassId, d.classes.contains(where: { $0.id == cur }) { d.currentClassId = cur }
                data = d
                sync.previewState = "ok"
            } catch { sync.previewState = "error" }
            return
        }
        guard cloud.session == nil else { return }
        sync.previewState = "loading"
        do {
            guard let row = try await cloud.pullPublic() else { sync.previewState = "none"; return }
            Store.write(row.data, to: Store.previewFile)
            guard cloud.session == nil else { return }
            var d = Store.previewWithLocalSettings(row.data)
            if let cur = data.currentClassId, d.classes.contains(where: { $0.id == cur }) { d.currentClassId = cur }
            data = d
            sync.previewState = "ok"
        } catch {
            sync.previewState = "error"
        }
    }

    // ---------- 账号 ----------
    func signIn(_ email: String, _ pw: String) async {
        sync.busy = true; sync.error = false; sync.message = "登录中…"
        do {
            try await cloud.signIn(email, pw)
            onLogin()
        } catch {
            sync.busy = false; sync.error = true; sync.message = error.localizedDescription
        }
    }

    func signUp(_ email: String, _ pw: String) async {
        sync.busy = true; sync.error = false; sync.message = "注册中…"
        do {
            if try await cloud.signUp(email, pw) { onLogin() }
            else { sync.busy = false; sync.message = "注册成功！请到邮箱点确认链接，然后回来登录" }
        } catch {
            sync.busy = false; sync.error = true; sync.message = error.localizedDescription
        }
    }

    func recover(_ email: String) async {
        do { try await cloud.recover(email); sync.message = "重置密码邮件已发送"; sync.error = false }
        catch { sync.message = error.localizedDescription; sync.error = true }
    }

    func changePassword(old: String, new: String) async throws {
        try await cloud.changePassword(old: old, new: new)
        say("密码已修改")
    }

    private func onLogin() {
        undoStack.removeAll(); canUndo = false
        sync = SyncState(email: cloud.session?.email, busy: true, message: "登录成功，正在读取身份…")
        Task {
            await resolveRole()
            sync.busy = false
            if isMember {
                sync.message = "已登录：普通用户，只读查看老师的班级数据"
                data = Store.loadPreview()
                await refreshPreview()
            } else {
                sync.message = "登录成功"
                data = Store.loadMain()
                applyAutoResets()
                await runSync()
            }
        }
    }

    func signOut() async {
        syncTask?.cancel()
        await cloud.signOut()
        member = nil
        undoStack.removeAll(); canUndo = false
        data = Store.loadPreview()
        sync = SyncState(message: "已退出登录，回到预览模式")
        await refreshPreview()
    }

    // ---------- 同步 ----------
    var autoSync: Bool {
        get { cloud.meta.auto }
        set { var m = cloud.meta; m.auto = newValue; cloud.meta = m; objectWillChange.send() }
    }
    var lastSyncAt: Double { cloud.meta.lastSyncAt }
    var baseVersion: Int { cloud.meta.baseVersion }

    func scheduleSync(_ ms: UInt64 = 4000) {
        syncTask?.cancel()
        guard cloud.session != nil, !isMember, cloud.meta.auto, sync.conflict == nil else { return }
        syncTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: ms * 1_000_000)
            if Task.isCancelled { return }
            await self?.runSync()
        }
    }

    func onActive() {
        if cloud.session != nil && !isMember { scheduleSync(300) } else { Task { await refreshPreview() } }
        uploadDueDrafts()
        applyAutoResets()
    }

    func runSync(retry: Int = 0) async {
        guard cloud.session != nil, !isMember else { return }
        sync.busy = true; sync.error = false; sync.message = "同步中…"
        do {
            let (action, msg, pr) = try await syncOnce()
            sync.busy = false; sync.message = msg
            if let pr { sync.publicRead = pr }
            // 首次同步：默认开放“未登录预览”
            if !cloud.meta.previewInit, action != "conflict", action == "uploaded" || pr != nil {
                if (try? await cloud.setPublic(true)) != nil {
                    var m = cloud.meta; m.previewInit = true; cloud.meta = m
                    sync.publicRead = true
                }
            }
        } catch let e as CloudError where e.remoteVersion != nil && retry < 2 {
            await runSync(retry: retry + 1)
        } catch {
            sync.busy = false; sync.error = true; sync.message = error.localizedDescription
            if cloud.session == nil { await signOut() }
        }
    }

    private func syncOnce() async throws -> (String, String, Bool?) {
        var m = cloud.meta
        let local = data
        let localHash = CloudClient.hash(local)
        let changed = localHash != m.syncedHash
        let empty = local.classes.isEmpty
        let remote = try await cloud.pull()
        let pr = remote?.publicRead
        func upload(_ base: Int) async throws -> (String, String, Bool?) {
            let v = try await cloud.push(local, base: base)
            m.baseVersion = v; m.syncedHash = localHash; m.lastSyncAt = Date().timeIntervalSince1970 * 1000
            cloud.meta = m
            return ("uploaded", "已上传到云端", pr)
        }
        guard let remote else {
            return empty ? ("none", "云端还没有数据", nil) : try await upload(0)
        }
        if remote.version == m.baseVersion {
            if changed { return try await upload(remote.version) }
            m.lastSyncAt = Date().timeIntervalSince1970 * 1000; cloud.meta = m
            return ("none", "已是最新", pr)
        }
        if !changed || empty {
            replaceAll(remote.data)
            m.baseVersion = remote.version; m.syncedHash = CloudClient.hash(remote.data); m.lastSyncAt = Date().timeIntervalSince1970 * 1000
            cloud.meta = m
            return ("downloaded", "已从云端更新（来自 \(remote.device.isEmpty ? "其它设备" : remote.device)）", pr)
        }
        sync.conflict = remote.data
        sync.conflictVersion = remote.version
        return ("conflict", "本机和云端都有改动，请选择怎么处理", pr)
    }

    /// 0 用云端 1 用本机 2 合并
    func resolve(_ choice: Int) async {
        guard let remote = sync.conflict else { return }
        let v = sync.conflictVersion
        sync.conflict = nil; sync.busy = true; sync.message = "处理中…"
        do {
            if choice == 0 {
                replaceAll(remote)
                var m = cloud.meta
                m.baseVersion = v; m.syncedHash = CloudClient.hash(remote); m.lastSyncAt = Date().timeIntervalSince1970 * 1000
                cloud.meta = m
                sync.message = "已使用云端数据"
            } else {
                let d = choice == 2 ? CloudClient.merge(local: data, remote: remote) : data
                if choice == 2 { replaceAll(d) }
                try await pushAs(d, base: v)
                sync.message = choice == 2 ? "已合并并上传" : "已用本机覆盖云端"
            }
            sync.busy = false
        } catch {
            sync.busy = false; sync.error = true; sync.message = error.localizedDescription
        }
    }

    private func pushAs(_ d: AppData, base: Int) async throws {
        let v = try await cloud.push(d, base: base)
        var m = cloud.meta
        m.baseVersion = v; m.syncedHash = CloudClient.hash(d); m.lastSyncAt = Date().timeIntervalSince1970 * 1000
        cloud.meta = m
    }

    func setPublic(_ flag: Bool) async {
        do {
            try await cloud.setPublic(flag)
            sync.publicRead = flag
            var m = cloud.meta; m.previewInit = true; cloud.meta = m
            say(flag ? "已允许未登录预览" : "已关闭未登录预览")
        } catch { say(error.localizedDescription) }
    }

    func history() async -> [HistoryItem] {
        do { return try await cloud.history() } catch { say(error.localizedDescription); return [] }
    }

    func restoreHistory(_ id: Int64) async {
        do {
            let d = try await cloud.historyData(id)
            update { $0 = d }
            try await pushAs(d, base: -1)
            sync.message = "已恢复该历史版本"
        } catch { say(error.localizedDescription) }
    }

    // ---------- 备份 ----------
    func backupJSON() -> Data {
        let enc = JSONEncoder(); enc.outputFormatting = [.prettyPrinted, .sortedKeys]
        return (try? enc.encode(data)) ?? Data()
    }
}
