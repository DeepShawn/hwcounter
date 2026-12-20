package com.deepshawn.hwcounter.data

import kotlinx.serialization.Serializable
import java.util.UUID
import java.util.Locale

fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(16)

private val studentNumberParts = Regex("[0-9]+|[^0-9]+")

/** 学号按自然顺序比较，不转换为数值，避免长学号溢出。空学号排在最后。 */
fun compareStudentNumbers(left: String, right: String): Int {
    val a = left.trim().lowercase(Locale.ROOT)
    val b = right.trim().lowercase(Locale.ROOT)
    if (a.isEmpty() || b.isEmpty()) return if (a == b) 0 else if (a.isEmpty()) 1 else -1
    val xs = studentNumberParts.findAll(a).map { it.value }.toList()
    val ys = studentNumberParts.findAll(b).map { it.value }.toList()
    for (i in 0 until minOf(xs.size, ys.size)) {
        var x = xs[i]; var y = ys[i]
        if (x[0] in '0'..'9' && y[0] in '0'..'9') {
            x = x.trimStart('0').ifEmpty { "0" }; y = y.trimStart('0').ifEmpty { "0" }
            if (x.length != y.length) return x.length.compareTo(y.length)
        }
        if (x != y) return x.compareTo(y)
    }
    return xs.size.compareTo(ys.size)
}

/** 作业提交状态 */
@Serializable
enum class HwStatus(val label: String, val short: String, val emoji: String) {
    NONE("未登记", "—", "⏳"),
    SUBMITTED("已交", "交", "✅"),
    EXCELLENT("优秀", "优", "🌟"),
    LATE("迟交", "迟", "🐢"),
    MISSING("未交", "缺", "❌"),
    LEAVE("请假", "假", "🏖️");
}

@Serializable
data class Student(
    val id: String = newId(),
    val no: String,
    val name: String,
    val group: String = "",
    val gender: String = "",
    val note: String = "",
    /** 长期请假：新建作业时自动标为请假 */
    val longLeave: Boolean = false,
)

@Serializable
data class Assignment(
    val id: String = newId(),
    val title: String,
    val subject: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val statuses: Map<String, HwStatus> = emptyMap(),
    val comments: Map<String, String> = emptyMap(),
    /** 通过“数本数”得到的实物本数 */
    val countedBooks: Int? = null,
    val pinned: Boolean = false,
    /** 复审不合格的同学：状态记为未交（多算一次未交），扣分按 [ReviewRules.multiplier] 翻倍 */
    val reviewFailed: List<String> = emptyList(),
    /** 抄袭：抄袭者 id → 提供者 id 列表（提供者不明时为 [[UNKNOWN_PROVIDER]]）。抄袭者和提供者都记为未交，扣分按 [PlagiarismRules] 翻倍、累犯加重 */
    val plagiarism: Map<String, List<String>> = emptyMap(),
    /** 补交的同学：状态仍记为未交（照常算未交次数、组长惩罚），这一次的扣分 × [MAKEUP_FACTOR]（减半） */
    val makeup: List<String> = emptyList(),
    /** 开启作业评分：给每位同学打完成度（0–100%），统计像考试一样，但只看完成度，不加减积分 */
    val graded: Boolean = false,
    /** 作业评分：学生 id → 完成度（0–100） */
    val grades: Map<String, Double> = emptyMap(),
) {
    /** 这位同学是否补交（只有状态仍是“未交”时才算） */
    fun madeUp(studentId: String): Boolean = studentId in makeup && statuses[studentId] == HwStatus.MISSING

    /** 这位同学是否复审不合格（只有状态仍是“未交”时才算） */
    fun failedReview(studentId: String): Boolean = studentId in reviewFailed && statuses[studentId] == HwStatus.MISSING

    /** 这位同学抄了谁的（只有状态仍是“未交”时才算） */
    fun copiedFrom(studentId: String): List<String> = if (statuses[studentId] == HwStatus.MISSING) plagiarism[studentId].orEmpty() else emptyList()

    /** 谁抄了这位同学的（只有状态仍是“未交”时才算） */
    fun copiedBy(studentId: String): List<String> =
        if (statuses[studentId] != HwStatus.MISSING) emptyList() else plagiarism.filter { (r, ps) -> studentId in ps && statuses[r] == HwStatus.MISSING }.keys.toList()

    /** 这次作业记为抄袭但提供者不明 */
    fun unknownProvider(studentId: String): Boolean = UNKNOWN_PROVIDER in copiedFrom(studentId)

    /** 这次作业是否涉及抄袭（抄袭者或提供者） */
    fun plagiarized(studentId: String): Boolean = copiedFrom(studentId).isNotEmpty() || copiedBy(studentId).isNotEmpty()

    /** 去掉这些同学的抄袭标记（作为抄袭者和提供者） */
    fun withoutPlagiarism(ids: Collection<String>): Assignment {
        if (plagiarism.isEmpty()) return this
        val set = ids.toSet()
        return copy(plagiarism = plagiarism.filterKeys { it !in set }.mapValues { (_, ps) -> ps - set }.filterValues { it.isNotEmpty() })
    }
}

/** 抄袭的提供者不明时，提供者列表里放这个占位 id（不是任何同学） */
const val UNKNOWN_PROVIDER = "?"

/** 这次作业里这位同学的抄袭关系：“抄袭 甲” / “抄袭（提供者不明）” / “提供给 乙 抄”（三端同样的文字） */
fun SchoolClass.plagiarismDesc(a: Assignment, sid: String): String {
    fun names(ids: List<String>) = ids.mapNotNull { id -> students.firstOrNull { it.id == id }?.name }.joinToString("、")
    val from = a.copiedFrom(sid).filter { it != UNKNOWN_PROVIDER }; val by = a.copiedBy(sid)
    val copied = when {
        from.isNotEmpty() -> "抄袭 ${names(from)}"
        a.unknownProvider(sid) -> "抄袭（提供者不明）"
        else -> null
    }
    return listOfNotNull(copied, by.takeIf { it.isNotEmpty() }?.let { "提供给 ${names(it)} 抄" }).joinToString("；")
}

@Serializable
data class ScoreEntry(
    val id: String = newId(),
    val studentId: String,
    val delta: Double,
    val reason: String,
    val time: Long = System.currentTimeMillis(),
    /** 来自哪次结算（撤销结算时一起删除） */
    val settlementId: String? = null,
)

@Serializable
data class SchoolClass(
    val id: String = newId(),
    val name: String,
    val students: List<Student> = emptyList(),
    val assignments: List<Assignment> = emptyList(),
    val scores: List<ScoreEntry> = emptyList(),
    val emoji: String = "🎒",
    /** 座位表（可选） */
    val seating: Seating? = null,
    /** 积分重置记录（见 Recharge.kt） */
    val recharges: List<ScoreRecharge> = emptyList(),
    /** 考试（见 Exams.kt），与作业分开统计 */
    val exams: List<Exam> = emptyList(),
    /** 小组 → 组长学生 id */
    val groupLeaders: Map<String, String> = emptyMap(),
    /** 课代表（学生 id）：每次结算加分；可以同时是组长 */
    val reps: List<String> = emptyList(),
    /** 每月定期重置（见 AutoReset.kt），null = 未设置 */
    val autoReset: AutoReset? = null,
    /** 结算记录（见 Settlement.kt） */
    val settlements: List<Settlement> = emptyList(),
)

/** 座位表：seats 为 学生id → 下标(行*cols+列)；frontAtTop 讲台是否在上方。三端同一格式 */
@Serializable
data class Seating(
    val rows: Int = 1,
    val cols: Int = 1,
    val seats: Map<String, Int> = emptyMap(),
    val frontAtTop: Boolean = true,
)

@Serializable
data class ScoreRules(
    val initial: Double = 100.0,
    val submitted: Double = 0.0,
    val excellent: Double = 1.0,
    val late: Double = -1.0,
    val missing: Double = -2.0,
    val leave: Double = 0.0,
    /** 考试按分数档自动加减分 */
    val exam: ExamRules = ExamRules(),
    /** 未交连续递增扣分（开启时代替固定的 [missing]） */
    val escalation: MissingEscalation = MissingEscalation(),
    /** 连续交作业奖励 */
    val streakBonus: StreakBonus = StreakBonus(),
    /** 最终显示的总积分取整：正分向上、负分向下（单笔加减分保留原值） */
    val roundPoints: Boolean = true,
    /** 结算规则 */
    val settlement: SettlementRules = SettlementRules(),
    /** 作业复审：不合格记一次未交，扣分翻倍 */
    val review: ReviewRules = ReviewRules(),
    /** 抄袭：抄袭者和提供者都记未交、扣分翻倍，累犯逐次加重（见 Penalty.kt） */
    val plagiarism: PlagiarismRules = PlagiarismRules(),
    /** 组长奖惩：按课代表选的周期，看小组人均作业扣分（见 Leader.kt） */
    val leader: LeaderRules = LeaderRules(),
    /** 小组对抗排名：按名次给整组每人加减分（见 GroupRank.kt） */
    val groupRank: GroupRankRules = GroupRankRules(),
    /** 信誉分加减分：个人 / 小组分别选加分和扣分、只加不扣、只扣不加、不计入（见 Credit.kt） */
    val credit: CreditRules = CreditRules(),
    /** 组员连续未交，从第二次起由组长承担该次扣分的一半。 */
    val leaderPenaltyEnabled: Boolean = false,
) {
    fun of(s: HwStatus): Double = when (s) {
        HwStatus.NONE -> 0.0
        HwStatus.SUBMITTED -> submitted
        HwStatus.EXCELLENT -> excellent
        HwStatus.LATE -> late
        HwStatus.MISSING -> missing
        HwStatus.LEAVE -> leave
    }
}

@Serializable
data class AiConfig(
    /** openai: OpenAI 兼容接口（通义千问/DeepSeek/豆包/Kimi/GPT 等）; anthropic: Claude */
    val provider: String = "openai",
    val baseUrl: String = "https://dashscope.aliyuncs.com/compatible-mode/v1",
    val apiKey: String = "",
    val model: String = "qwen-vl-max",
    /** 模型能否直接看图；纯文本模型（如 deepseek-chat）改为“本地 OCR 文字 → AI 校对匹配” */
    val vision: Boolean = true,
)

object RecogMode {
    const val LOCAL = 0
    const val AI = 1
    const val HYBRID = 2
}

@Serializable
data class Settings(
    val theme: String = "hyper",
    /** 0 跟随系统 1 浅色 2 深色 */
    val dark: Int = 0,
    /** list / grid / seat / group */
    val layout: String = "grid",
    /** 0 方正 1 圆润 2 超圆 */
    val shape: Int = 1,
    val compact: Boolean = false,
    val rules: ScoreRules = ScoreRules(),
    val ai: AiConfig = AiConfig(),
    val recogMode: Int = RecogMode.LOCAL,
    val minIdLength: Int = 4,
    val fuzzy: Boolean = true,
    val matchNames: Boolean = true,
    val haptic: Boolean = true,
    val sound: Boolean = true,
    val confetti: Boolean = true,
    val subjects: List<String> = listOf("语文", "数学", "英语", "物理", "化学", "生物", "历史", "地理", "政治"),
    val quickReasons: List<String> = listOf("课堂表现好", "主动回答", "作业优秀", "进步明显", "迟到", "违反纪律", "未带作业"),
    val onboarded: Boolean = false,
    /** 语音登记的模糊程度：0 严格 1 标准 2 宽松 */
    val voiceFuzzy: Int = 1,
    /** 语音登记：拼音首字母匹配（如 ZJY = 张锦宇） */
    val voiceInitials: Boolean = true,
)

@Serializable
data class AppData(
    val version: Int = 1,
    val classes: List<SchoolClass> = emptyList(),
    val currentClassId: String? = null,
    val settings: Settings = Settings(),
)

// ---------- 派生计算 ----------

data class StudentStat(
    val student: Student,
    val score: Double,
    val counts: Map<HwStatus, Int>,
) {
    val missing get() = counts[HwStatus.MISSING] ?: 0
    val late get() = counts[HwStatus.LATE] ?: 0
    val submitted get() = (counts[HwStatus.SUBMITTED] ?: 0) + (counts[HwStatus.EXCELLENT] ?: 0)
}

fun SchoolClass.statusOf(a: Assignment, s: Student): HwStatus = a.statuses[s.id] ?: HwStatus.NONE

/** 新增调整流水，不删除历史加减分，也不修改作业及未交次数。 */
fun SchoolClass.resetStudentScores(rules: ScoreRules, studentIds: Collection<String>, target: Double): SchoolClass {
    if (!target.isFinite()) return this
    val ids = studentIds.toSet()
    val entries = studentStats(rules).filter { it.student.id in ids && it.score != target }.map {
        ScoreEntry(studentId = it.student.id, delta = target - it.score, reason = "重置分数至 ${target.fmt()}")
    }
    return if (entries.isEmpty()) this else copy(scores = scores + entries)
}

/**
 * 按“对象本身”缓存最近几次的计算结果：班级和规则都是不可变的，数据一改就是新对象，
 * 所以同一班级、同一规则重复计算时直接复用（各页面、各区块都会调用积分计算）。
 */
internal class IdentityCache<T>(private val size: Int = 8) {
    private val entries = ArrayList<Triple<Any, Any, T>>()
    @Synchronized fun get(a: Any, b: Any, compute: () -> T): T {
        val i = entries.indexOfFirst { it.first === a && it.second === b }
        if (i >= 0) { val e = entries.removeAt(i); entries.add(0, e); return e.third }
        val v = compute()
        entries.add(0, Triple(a, b, v))
        while (entries.size > size) entries.removeAt(entries.lastIndex)
        return v
    }
}

private val statsCache = IdentityCache<List<StudentStat>>()

fun SchoolClass.studentStats(rules: ScoreRules): List<StudentStat> = statsCache.get(this, rules) { computeStudentStats(rules) }

private fun SchoolClass.computeStudentStats(rules: ScoreRules): List<StudentStat> {
    val last = latestRecharges()
    val manual = HashMap<String, Double>()
    for (e in scores) if (e.countsAfter(last[e.studentId])) manual[e.studentId] = (manual[e.studentId] ?: 0.0) + rules.pt(e.delta)
    val lead = leaderPeriods(rules)
    val leaderPenalties = leaderPenaltyPoints(rules)
    val rank = groupRankPoints(rules)
    val cred = creditPoints(rules)
    return students.map { st ->
        val r = last[st.id]
        val counts = HashMap<HwStatus, Int>()
        var auto = 0.0
        val pts = autoPoints(rules, st.id)
        val penalties = leaderPenalties[st.id].orEmpty()
        for (a in assignments) {
            val s = a.statuses[st.id] ?: HwStatus.NONE
            counts[s] = (counts[s] ?: 0) + 1
            if (a.countsAfter(r)) auto += (pts[a.id] ?: rules.of(s)) + (penalties[a.id] ?: 0.0)
        }
        var examPts = 0.0
        for (e in exams) if (r == null || r.counts(e.date)) examPts += rules.pt(rules.exam.deltaFor(e, st.id))
        val leaderPts = lead[st.id].orEmpty().filter { r == null || r.counts(it.time) }.sumOf { rules.pt(it.points) }
        val rankPts = rank[st.id].orEmpty().filter { r == null || r.counts(it.first.time) }.sumOf { rules.pt(it.third) }
        val creditPts = cred[st.id].orEmpty().filter { r == null || r.counts(it.period.time) }.sumOf { rules.pt(it.points) }
        StudentStat(st, rules.shown((r?.target ?: rules.initial) + auto + (manual[st.id] ?: 0.0) + examPts + leaderPts + rankPts + creditPts), counts)
    }
}

data class AssignmentSummary(val total: Int, val counts: Map<HwStatus, Int>) {
    fun c(s: HwStatus) = counts[s] ?: 0
    val handedIn get() = c(HwStatus.SUBMITTED) + c(HwStatus.EXCELLENT) + c(HwStatus.LATE)
    /** 应交人数（去掉请假） */
    val expected get() = total - c(HwStatus.LEAVE)
    val rate: Float get() = if (expected <= 0) 1f else handedIn.toFloat() / expected
}

fun SchoolClass.summary(a: Assignment): AssignmentSummary {
    val counts = HashMap<HwStatus, Int>()
    for (st in students) {
        val s = a.statuses[st.id] ?: HwStatus.NONE
        counts[s] = (counts[s] ?: 0) + 1
    }
    return AssignmentSummary(students.size, counts)
}

fun Double.fmt(): String {
    val r = Math.round(this * 10) / 10.0
    return if (r == Math.floor(r)) r.toLong().toString() else r.toString()
}

fun Double.signed(): String = if (this > 0) "+" + fmt() else fmt()

/** 给不方便用扩展函数的地方（函数引用） */
fun fmtNumber(x: Double): String = x.fmt()
