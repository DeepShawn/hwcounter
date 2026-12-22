package com.deepshawn.hwcounter.data

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 单场考试分析。从“整体水平、分布形态、试卷质量、纵向变化、横向对比、作业关联、个人发挥”
 * 几个角度看同一场考试，页面图表与 Excel／打印版共用这一份数据。
 *
 * 口径（Web、iOS 版与此一致）：
 * - 名单按当前班级；缺考优先于成绩；没有成绩为未录入；负数或非数值为成绩异常。只有有效成绩进入统计。
 * - 得分率、分数线、分布都按 0–100 的百分比表示，满分无效时为 null。
 * - 分档：优秀 ≥85%，良好 75–85%，及格 60–75%，不及格 40–60%，低分 <40%。
 * - 同科对比取更早且计入分析的同科考试中最近的一场，只比较两场都有有效成绩的同学；变化在 ±3 个百分点以内算持平。
 * - 个人发挥：本场相对全班平均的得分率差，与本人此前最多 5 场同科考试的平均相对差比较，至少需要 2 场历史。
 * - 作业关联：考试日前 30 天（含当天）布置的作业，至少有 3 次登记（已交、优秀、迟交、未交）才计算完成率。
 * - 达线情况：达到各条得分率线（含）的累计人数。三段分层：按名次把有效成绩分成前、中、后三段，前后各 round(n/3) 人，至少 3 人。
 * - 变化分布：两场得分率差按 ↓15 以上、↓8–15、↓3–8、±3 以内、↑3–8、↑8–15、↑15 以上分段（与进步、持平、退步口径一致）。
 */
data class ExamAnalysis(
    val className: String,
    val exam: Exam,
    val full: Double?,
    val participation: Participation,
    val summary: Summary,
    val bands: List<Band>,
    val bins: List<Bin>,
    /** 超过满分（含加分）的人数 */
    val bonus: Int,
    /** 达线情况，顺序为 [LINES]，满分无效或没有成绩时为空 */
    val lines: List<Line>,
    /** 前、中、后三段，有效成绩不足 3 份时为空 */
    val tiers: List<Tier>,
    val groups: List<GroupStat>,
    val genders: List<GroupStat>,
    val compare: Compare?,
    val compareNote: String,
    val trend: List<TrendPoint>,
    val homework: Homework?,
    val form: Form?,
    val students: List<Row>,
    val watch: List<Watch>,
    val findings: List<Finding>,
) {
    enum class Mark(val label: String) { SCORED("已录入"), ABSENT("缺考"), MISSING("未录入"), INVALID("成绩异常") }
    enum class Tone { GOOD, INFO, WARN }
    data class Finding(val tone: Tone, val text: String)

    data class Participation(val roster: Int, val scored: Int, val absent: Int, val missing: Int, val invalid: Int, val outside: Int, val conflicts: Int)

    data class Summary(
        val count: Int,
        val avg: Double?, val pct: Double?, val median: Double?, val q1: Double?, val q3: Double?,
        val min: Double?, val max: Double?, val std: Double?,
        /** 变异系数（%）：标准差 ÷ 平均分 */
        val cv: Double?,
        /** 偏度：负数表示高分扎堆、低分拖尾 */
        val skew: Double?,
        /** 最高、最低约 27% 同学的平均得分率，至少 4 份有效成绩 */
        val top27: Double?, val bottom27: Double?,
        val passRate: Double?, val goodRate: Double?, val excellentRate: Double?, val lowRate: Double?,
        val fullMarks: Int?,
    ) {
        val range get() = if (max != null && min != null) max - min else null
        val iqr get() = if (q3 != null && q1 != null) q3 - q1 else null
        /** 难度系数 P（0–1，越大越容易） */
        val difficulty get() = pct?.div(100)
        /** 区分度 D（0–1） */
        val discrimination get() = if (top27 != null && bottom27 != null) (top27 - bottom27) / 100 else null
        val difficultyText get() = difficulty?.let { Analytics.difficultyText(it + EPS) }
        val discriminationText get() = discrimination?.let { Analytics.discriminationText(it + EPS) }
        val shapeText get() = skew?.let { when { it <= -0.5 -> "高分扎堆，少数低分拖尾"; it >= 0.5 -> "低分扎堆，少数高分拉开"; else -> "大致对称" } }
    }

    /** 分档（不累计）。hi 为 null 表示不设上限 */
    data class Band(val label: String, val lo: Double, val hi: Double?, val count: Int, val rate: Double?)
    /** 每 10% 一档，末档含满分 */
    data class Bin(val lo: Int, val hi: Int, val rawLo: Double, val rawHi: Double, val count: Int) { val label get() = "$lo–$hi%" }
    /** 得分率达到 pct%（含）的人数 */
    data class Line(val pct: Int, val count: Int, val rate: Double?)
    data class Tier(val label: String, val count: Int, val avgPct: Double?, val minPct: Double?, val maxPct: Double?)

    data class GroupStat(
        val name: String, val members: Int, val scored: Int, val avg: Double?, val pct: Double?, val diff: Double?,
        val passRate: Double?, val excellentRate: Double?, val minPct: Double?, val maxPct: Double?, val best: Student?,
        /** 各档人数，顺序为 [BAND_LABELS]；满分无效时为空 */
        val bands: List<Int>,
    )

    data class Move(val student: Student, val before: Double, val now: Double, val oldRank: Int?, val newRank: Int?) {
        val change get() = now - before
        val rankMove get() = if (oldRank != null && newRank != null) oldRank - newRank else null
    }

    data class Compare(
        val exam: Exam,
        val moves: List<Move>,
        /** 前一场全班（有效成绩）平均得分率 */
        val prevPct: Double?,
        val nowAvg: Double?, val beforeAvg: Double?, val change: Double?,
        val passNow: Double?, val passBefore: Double?,
        val up: Int, val flat: Int, val down: Int,
        val risers: List<Move>, val fallers: List<Move>,
        /** 档位流向：行是前一场，列是本场，顺序为 [LEVELS] */
        val matrix: List<List<Int>>,
        val levelUp: Int, val levelDown: Int, val levelSame: Int,
        val toPass: List<Student>, val toFail: List<Student>,
        /** 两场得分率的相关系数，越接近 1 说明名次越稳定 */
        val stability: Double?,
        /** 变化分布，顺序为 [SHIFTS] */
        val shifts: List<Int>,
    )

    data class TrendPoint(val exam: Exam, val pct: Double, val passRate: Double, val excellentRate: Double, val count: Int, val current: Boolean)

    data class HwPoint(val student: Student, val rate: Double, val pct: Double)
    data class HwBucket(val label: String, val count: Int, val avgPct: Double?)
    /** slope、intercept：本场得分率 ≈ intercept + slope × 作业完成率（最小二乘），完成率全相同时为 null */
    data class Homework(val assignments: Int, val points: List<HwPoint>, val r: Double?, val buckets: List<HwBucket>, val slope: Double?, val intercept: Double?)

    data class FormItem(val student: Student, val delta: Double, val history: Int)
    data class Form(val counted: Int, val above: List<FormItem>, val below: List<FormItem>)

    data class Row(
        val student: Student, val group: String, val mark: Mark, val rank: Int?, val score: Double?, val pct: Double?,
        /** 标准分 z = (分数 − 平均分) ÷ 标准差 */
        val z: Double?,
        /** 超过全班百分之多少的有效成绩 */
        val beat: Double?,
        val vsAvg: Double?, val prevPct: Double?, val change: Double?, val rankMove: Int?,
        val self: Double?, val hwRate: Double?, val points: Double?,
    )

    enum class WatchKind(val label: String, val advice: String) {
        LOW("低分（<40%）", "单独核对基础题失分，安排分步练习"),
        FAIL("不及格（40–55%）", "归类错题，复测基础题"),
        NEAR_PASS("临界及格（55–60%）", "选几道可追回分数的题订正后复测"),
        NEAR_EXCELLENT("临界优秀（80–85%）", "查漏补缺，冲击优秀"),
        DROP("较上次退步 ≥10 个百分点", "了解原因，对比两次失分点"),
        BELOW_SELF("低于自身水平 ≥8 个百分点", "关注状态，个别谈话"),
        ABSENT("缺考", "确认缺考原因与补考安排"),
        MISSING("未录入", "补录成绩"),
        INVALID("成绩异常", "对照原卷核对登记"),
    }
    data class Watch(val student: Student, val kind: WatchKind, val note: String)

    val subtitle get() = listOf(className, exam.title, exam.subject, fmtDay(exam.date)).filter { it.isNotBlank() }.joinToString(" · ")
    val fileStem get() = "${className.take(16)}_${exam.title.take(28)}_考试分析_${fmtDay(exam.date)}".replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
    fun watchOf(kind: WatchKind) = watch.filter { it.kind == kind }

    companion object {
        const val EPS = 1e-9
        const val STEADY = 3.0
        val LEVELS = listOf("优秀", "良好", "及格", "不及格")
        fun levelOf(pct: Double) = when { pct >= 85 - EPS -> 0; pct >= 75 - EPS -> 1; pct >= 60 - EPS -> 2; else -> 3 }
        val BAND_LABELS = listOf("优秀", "良好", "及格", "不及格", "低分")
        fun bandOf(pct: Double) = when { pct >= 85 - EPS -> 0; pct >= 75 - EPS -> 1; pct >= 60 - EPS -> 2; pct >= 40 - EPS -> 3; else -> 4 }
        val LINES = listOf(100, 90, 85, 80, 75, 70, 60, 50, 40)
        val SHIFTS = listOf("↓15 以上", "↓8–15", "↓3–8", "±3 以内", "↑3–8", "↑8–15", "↑15 以上")
        fun shiftOf(change: Double) = when {
            change <= -15 + EPS -> 0; change <= -8 + EPS -> 1; change <= -STEADY + EPS -> 2; change < STEADY - EPS -> 3
            change < 8 - EPS -> 4; change < 15 - EPS -> 5; else -> 6
        }

        private val numberFormat = ThreadLocal.withInitial { DecimalFormat("0.##", DecimalFormatSymbols(Locale.ROOT)) }
        /** 数值保留至多两位小数，空值为“—” */
        fun num(value: Double?): String = value?.takeIf(Double::isFinite)?.let { numberFormat.get().format(it + 0.0) } ?: "—"
        /** 0–100 的百分比，取整 */
        fun pct(value: Double?): String = value?.takeIf(Double::isFinite)?.let { "${it.roundToInt()}%" } ?: "—"
        /** 带符号的百分点 */
        fun pts(value: Double?): String = value?.takeIf(Double::isFinite)?.let { v -> val r = v.roundToInt(); if (r > 0) "+$r" else "$r" } ?: "—"
        fun coef(value: Double?): String = value?.takeIf(Double::isFinite)?.let { String.format(Locale.ROOT, "%.2f", it) } ?: "—"
        fun names(list: List<Student>, limit: Int = 6) = list.take(limit).joinToString("、") { it.name } + if (list.size > limit) " 等 ${list.size} 人" else ""
    }
}

/** 一场考试按当前名单清洗后的有效成绩 */
private class Sample(val exam: Exam, roster: List<Student>) {
    val full = exam.fullScore.takeIf { it.isFinite() && it > 0 }
    private val absentIds = exam.absent.toSet()
    val marks = roster.associate { s ->
        val v = exam.scores[s.id]
        s.id to when {
            s.id in absentIds -> ExamAnalysis.Mark.ABSENT
            v == null -> ExamAnalysis.Mark.MISSING
            !v.isFinite() || v < 0 -> ExamAnalysis.Mark.INVALID
            else -> ExamAnalysis.Mark.SCORED
        }
    }
    val scores: Map<String, Double> = roster.filter { marks[it.id] == ExamAnalysis.Mark.SCORED }.associate { it.id to exam.scores.getValue(it.id) }
    val clean = exam.copy(scores = scores, absent = roster.filter { marks[it.id] == ExamAnalysis.Mark.ABSENT }.map { it.id })
    val values = scores.values.sorted()
    val ranks = clean.ranks()
    val avg = values.average().takeIf { values.isNotEmpty() }
    fun pct(score: Double?): Double? = if (score == null || full == null) null else (score / full * 100).takeIf(Double::isFinite)
    val avgPct get() = pct(avg)
}

private fun mean(v: List<Double>) = if (v.isEmpty()) null else v.average()
private fun rateOf(count: Int, base: Int): Double? = if (base > 0) count.toDouble() / base * 100 else null
private val HANDED = setOf(HwStatus.SUBMITTED, HwStatus.EXCELLENT, HwStatus.LATE)
private const val DAY = 86_400_000L

fun SchoolClass.examAnalysis(exam: Exam, rules: ExamRules): ExamAnalysis {
    val eps = ExamAnalysis.EPS
    val roster = students.sortedWith { a, b -> compareStudentNumbers(a.no, b.no) }
    val cur = Sample(exam, roster)
    val full = cur.full
    val v = cur.values
    val n = v.size
    val avg = cur.avg
    val avgPct = cur.avgPct
    val groupOf: (Student) -> String = { it.group.ifBlank { "未分组" } }
    fun countMark(m: ExamAnalysis.Mark) = cur.marks.values.count { it == m }
    val rosterIds = roster.map { it.id }.toSet()
    val participation = ExamAnalysis.Participation(
        roster.size, n, countMark(ExamAnalysis.Mark.ABSENT), countMark(ExamAnalysis.Mark.MISSING), countMark(ExamAnalysis.Mark.INVALID),
        (exam.scores.keys + exam.absent).count { it !in rosterIds }, cur.clean.absent.count { it in exam.scores },
    )

    // —— 整体与形态 ——
    val std = avg?.let { m -> sqrt(v.sumOf { (it - m) * (it - m) } / n) }
    val skew = if (n >= 3 && std != null && std > eps) v.sumOf { val d = (it - avg) / std; d * d * d } / n else null
    val tail = (n * 0.27).roundToInt().coerceAtLeast(1)
    fun above(p: Int) = full?.let { f -> rateOf(v.count { it >= f * p / 100 - eps }, n) }
    val summary = ExamAnalysis.Summary(
        count = n, avg = avg, pct = avgPct,
        median = if (n > 0) Analytics.quantile(v, 0.5) else null,
        q1 = if (n > 0) Analytics.quantile(v, 0.25) else null, q3 = if (n > 0) Analytics.quantile(v, 0.75) else null,
        min = v.firstOrNull(), max = v.lastOrNull(), std = std,
        cv = if (std != null && avg != null && avg > eps) std / avg * 100 else null, skew = skew,
        top27 = if (n >= 4) cur.pct(v.takeLast(tail).average()) else null,
        bottom27 = if (n >= 4) cur.pct(v.take(tail).average()) else null,
        passRate = above(60), goodRate = above(75), excellentRate = above(85),
        lowRate = full?.let { f -> rateOf(v.count { it < f * 0.4 - eps }, n) },
        fullMarks = full?.let { f -> v.count { it >= f - eps } },
    )
    val pcts = v.mapNotNull { cur.pct(it) }
    val bands = if (full == null) emptyList() else listOf(
        Triple("优秀", 85.0, null), Triple("良好", 75.0, 85.0), Triple("及格", 60.0, 75.0), Triple("不及格", 40.0, 60.0), Triple("低分", 0.0, 40.0),
    ).map { (label, lo, hi) ->
        val count = pcts.count { (lo == 0.0 || it >= lo - eps) && (hi == null || it < hi - eps) }
        ExamAnalysis.Band(label, lo, hi, count, rateOf(count, n))
    }
    val bins = if (full == null) emptyList() else (0 until 10).map { i ->
        val lo = full * i / 10; val hi = full * (i + 1) / 10
        ExamAnalysis.Bin(i * 10, (i + 1) * 10, lo, hi, v.count { it >= lo - eps && (it < hi - eps || (i == 9 && it <= hi + eps)) })
    }
    val bonus = if (full == null) 0 else v.count { it > full + eps }
    val lines = if (full == null || n == 0) emptyList() else ExamAnalysis.LINES.map { l -> pcts.count { it >= l - eps }.let { ExamAnalysis.Line(l, it, rateOf(it, n)) } }
    val tiers = if (n < 3) emptyList() else {
        val byRank = roster.sortedWith(compareBy<Student> { cur.ranks[it.id] ?: Int.MAX_VALUE }.thenComparator { a, b -> compareStudentNumbers(a.no, b.no) })
            .filter { it.id in cur.scores }.map { cur.pct(cur.scores[it.id]) }
        val k = (n / 3.0).roundToInt()
        listOf("前 1/3" to byRank.take(k), "中间 1/3" to byRank.subList(k, n - k), "后 1/3" to byRank.takeLast(k)).map { (label, list) ->
            val ps = list.filterNotNull()
            ExamAnalysis.Tier(label, list.size, mean(ps), ps.minOrNull(), ps.maxOrNull())
        }
    }

    // —— 小组与性别 ——
    fun stat(name: String, members: List<Student>): ExamAnalysis.GroupStat {
        val got = members.filter { it.id in cur.scores }
        val ps = got.mapNotNull { cur.pct(cur.scores[it.id]) }
        val m = mean(got.map { cur.scores.getValue(it.id) })
        val p = cur.pct(m)
        return ExamAnalysis.GroupStat(
            name, members.size, got.size, m, p, if (p != null && avgPct != null) p - avgPct else null,
            if (full == null) null else rateOf(ps.count { it >= 60 - eps }, ps.size), if (full == null) null else rateOf(ps.count { it >= 85 - eps }, ps.size),
            ps.minOrNull(), ps.maxOrNull(), got.maxByOrNull { cur.scores.getValue(it.id) },
            if (full == null) emptyList() else IntArray(5).also { b -> ps.forEach { b[ExamAnalysis.bandOf(it)]++ } }.toList(),
        )
    }
    val groups = roster.groupBy(groupOf).map { (g, m) -> stat(g, m) }
        .sortedWith(compareByDescending<ExamAnalysis.GroupStat> { it.pct ?: Double.NEGATIVE_INFINITY }.thenBy { it.name })
    val genders = roster.groupBy { it.gender.trim().take(1) }.filterKeys { it == "男" || it == "女" }
        .map { (g, m) -> stat("${g}生", m) }.filter { it.scored > 0 }.sortedBy { it.name }.takeIf { it.size == 2 }.orEmpty()

    // —— 同科对比 ——
    val subject = exam.subject.trim()
    val sameSubject = if (subject.isEmpty()) emptyList() else analysisExams.filter { it.id != exam.id && it.subject.trim() == subject }
    val priorExam = sameSubject.filter { it.date < exam.date }.maxByOrNull { it.date }
    val prev = priorExam?.let { Sample(it, roster) }
    val ordered = roster.sortedWith(compareBy<Student> { cur.ranks[it.id] ?: Int.MAX_VALUE }.thenComparator { a, b -> compareStudentNumbers(a.no, b.no) })
    val compare = prev?.let { p ->
        val moves = ordered.mapNotNull { s ->
            val b = p.pct(p.scores[s.id]) ?: return@mapNotNull null
            val a = cur.pct(cur.scores[s.id]) ?: return@mapNotNull null
            ExamAnalysis.Move(s, b, a, p.ranks[s.id], cur.ranks[s.id])
        }
        val matrix = List(4) { IntArray(4) }
        moves.forEach { matrix[ExamAnalysis.levelOf(it.before)][ExamAnalysis.levelOf(it.now)]++ }
        val k = moves.size
        ExamAnalysis.Compare(
            exam = p.exam, moves = moves, prevPct = p.avgPct,
            nowAvg = mean(moves.map { it.now }), beforeAvg = mean(moves.map { it.before }), change = mean(moves.map { it.change }),
            passNow = rateOf(moves.count { it.now >= 60 - eps }, k), passBefore = rateOf(moves.count { it.before >= 60 - eps }, k),
            up = moves.count { it.change >= ExamAnalysis.STEADY - eps }, flat = moves.count { abs(it.change) < ExamAnalysis.STEADY - eps },
            down = moves.count { it.change <= -ExamAnalysis.STEADY + eps },
            risers = moves.filter { it.change >= ExamAnalysis.STEADY - eps }.sortedByDescending { it.change }.take(5),
            fallers = moves.filter { it.change <= -ExamAnalysis.STEADY + eps }.sortedBy { it.change }.take(5),
            matrix = matrix.map { it.toList() },
            levelUp = moves.count { ExamAnalysis.levelOf(it.now) < ExamAnalysis.levelOf(it.before) },
            levelDown = moves.count { ExamAnalysis.levelOf(it.now) > ExamAnalysis.levelOf(it.before) },
            levelSame = moves.count { ExamAnalysis.levelOf(it.now) == ExamAnalysis.levelOf(it.before) },
            toPass = moves.filter { it.before < 60 - eps && it.now >= 60 - eps }.map { it.student },
            toFail = moves.filter { it.before >= 60 - eps && it.now < 60 - eps }.map { it.student },
            stability = Analytics.pearson(moves.map { it.before }, moves.map { it.now }),
            shifts = IntArray(7).also { b -> moves.forEach { b[ExamAnalysis.shiftOf(it.change)]++ } }.toList(),
        )
    }
    val compareNote = when {
        subject.isEmpty() -> "本场未设置科目，无法与其他考试对比"
        prev == null -> "没有更早且计入分析的同科考试"
        compare?.moves?.isEmpty() == true -> "两场都有有效成绩的同学为 0 人"
        else -> ""
    }

    // —— 历次走势（同科，最近 12 场，含本场） ——
    val trend = (sameSubject.filter { it.date <= exam.date } + exam).sortedWith(compareBy<Exam> { it.date }.thenBy { if (it.id == exam.id) 1 else 0 })
        .takeLast(12).mapNotNull { e ->
            val s = if (e.id == exam.id) cur else Sample(e, roster)
            val p = s.avgPct ?: return@mapNotNull null
            ExamAnalysis.TrendPoint(e, p, rateOf(s.values.count { s.pct(it)!! >= 60 - eps }, s.values.size) ?: 0.0,
                rateOf(s.values.count { s.pct(it)!! >= 85 - eps }, s.values.size) ?: 0.0, s.values.size, e.id == exam.id)
        }
        .let { if (subject.isEmpty() || it.size < 2) emptyList() else it }

    // —— 个人发挥：相对全班的位置与自己以往比较 ——
    val selfDelta = HashMap<String, Pair<Double, Int>>()
    if (avgPct != null) {
        val history = sameSubject.filter { it.date < exam.date }.sortedBy { it.date }.map { Sample(it, roster) }.filter { it.avgPct != null }
        for (s in roster) {
            val now = cur.pct(cur.scores[s.id]) ?: continue
            val past = history.mapNotNull { h -> h.pct(h.scores[s.id])?.let { it - h.avgPct!! } }.takeLast(5)
            if (past.size >= 2) selfDelta[s.id] = (now - avgPct - past.average()) to past.size
        }
    }
    val form = if (selfDelta.isEmpty()) null else {
        val items = ordered.mapNotNull { s -> selfDelta[s.id]?.let { ExamAnalysis.FormItem(s, it.first, it.second) } }
        ExamAnalysis.Form(items.size, items.filter { it.delta >= 8 - eps }.sortedByDescending { it.delta }.take(6),
            items.filter { it.delta <= -8 + eps }.sortedBy { it.delta }.take(6))
    }

    // —— 作业关联 ——
    val window = assignments.filter { it.createdAt >= exam.date - 30 * DAY && it.createdAt < exam.date + DAY }
    val hwRate = roster.associate { s ->
        val marks = window.mapNotNull { a -> a.statuses[s.id]?.takeIf { it != HwStatus.NONE && it != HwStatus.LEAVE } }
        s.id to if (marks.size >= 3) marks.count { it in HANDED }.toDouble() / marks.size * 100 else null
    }
    val homework = run {
        val points = ordered.mapNotNull { s -> val r = hwRate[s.id] ?: return@mapNotNull null; val p = cur.pct(cur.scores[s.id]) ?: return@mapNotNull null; ExamAnalysis.HwPoint(s, r, p) }
        if (points.size < 3) null else {
            fun bucket(label: String, f: (Double) -> Boolean) = points.filter { f(it.rate) }.let { ExamAnalysis.HwBucket(label, it.size, mean(it.map { p -> p.pct })) }
            val mx = points.map { it.rate }.average(); val my = points.map { it.pct }.average()
            val sxx = points.sumOf { (it.rate - mx) * (it.rate - mx) }
            val slope = if (sxx > eps) points.sumOf { (it.rate - mx) * (it.pct - my) } / sxx else null
            ExamAnalysis.Homework(window.size, points, Analytics.pearson(points.map { it.rate }, points.map { it.pct }), listOf(
                bucket("≥90%") { it >= 90 - eps }, bucket("70–90%") { it >= 70 - eps && it < 90 - eps }, bucket("<70%") { it < 70 - eps },
            ), slope, slope?.let { my - it * mx })
        }
    }

    // —— 明细与关注 ——
    val moveOf = compare?.moves?.associateBy { it.student.id }.orEmpty()
    val rows = ordered.map { s ->
        val id = s.id
        val score = cur.scores[id]
        val ratio = cur.pct(score)
        val mv = moveOf[id]
        ExamAnalysis.Row(
            s, groupOf(s), cur.marks.getValue(id), cur.ranks[id], score, ratio,
            if (score != null && avg != null && std != null && std > eps) (score - avg) / std else null,
            if (score != null && n > 1) v.count { it < score - eps }.toDouble() / (n - 1) * 100 else null,
            if (score != null && avg != null) score - avg else null,
            prev?.pct(prev.scores[id]), mv?.change, mv?.rankMove ?: prev?.ranks?.get(id)?.let { old -> cur.ranks[id]?.let { old - it } },
            selfDelta[id]?.first, hwRate[id], rules.deltaFor(cur.clean, id).takeIf(Double::isFinite),
        )
    }
    val watch = buildList {
        for (r in rows) {
            val p = r.pct
            when (r.mark) {
                ExamAnalysis.Mark.ABSENT -> add(ExamAnalysis.Watch(r.student, ExamAnalysis.WatchKind.ABSENT, "缺考"))
                ExamAnalysis.Mark.MISSING -> add(ExamAnalysis.Watch(r.student, ExamAnalysis.WatchKind.MISSING, "未录入"))
                ExamAnalysis.Mark.INVALID -> add(ExamAnalysis.Watch(r.student, ExamAnalysis.WatchKind.INVALID, "原始记录 ${ExamAnalysis.num(exam.scores[r.student.id])}"))
                ExamAnalysis.Mark.SCORED -> if (p != null && full != null) {
                    val score = r.score!!
                    when {
                        p < 40 - eps -> add(ExamAnalysis.Watch(r.student, ExamAnalysis.WatchKind.LOW, "${ExamAnalysis.num(score)} 分 · ${ExamAnalysis.pct(p)}"))
                        p < 55 - eps -> add(ExamAnalysis.Watch(r.student, ExamAnalysis.WatchKind.FAIL, "${ExamAnalysis.num(score)} 分 · 差 ${ExamAnalysis.num(full * 0.6 - score)} 分及格"))
                        p < 60 - eps -> add(ExamAnalysis.Watch(r.student, ExamAnalysis.WatchKind.NEAR_PASS, "${ExamAnalysis.num(score)} 分 · 差 ${ExamAnalysis.num(full * 0.6 - score)} 分及格"))
                        p >= 80 - eps && p < 85 - eps -> add(ExamAnalysis.Watch(r.student, ExamAnalysis.WatchKind.NEAR_EXCELLENT, "${ExamAnalysis.num(score)} 分 · 差 ${ExamAnalysis.num(full * 0.85 - score)} 分优秀"))
                    }
                }
            }
        }
        rows.filter { (it.change ?: 0.0) <= -10 + eps }.sortedBy { it.change }
            .forEach { add(ExamAnalysis.Watch(it.student, ExamAnalysis.WatchKind.DROP, "${ExamAnalysis.pct(it.prevPct)} → ${ExamAnalysis.pct(it.pct)}")) }
        rows.filter { (it.self ?: 0.0) <= -8 + eps }.sortedBy { it.self }
            .forEach { add(ExamAnalysis.Watch(it.student, ExamAnalysis.WatchKind.BELOW_SELF, "${ExamAnalysis.pts(it.self)} 个百分点")) }
    }

    val base = ExamAnalysis(name, exam, full, participation, summary, bands, bins, bonus, lines, tiers, groups, genders, compare, compareNote, trend, homework, form, rows, watch, emptyList())
    return base.copy(findings = examFindings(base))
}

/** 主要发现：整体 → 试卷 → 形态 → 纵向 → 横向 → 作业 → 个人 → 临界 → 数据 */
internal fun examFindings(a: ExamAnalysis): List<ExamAnalysis.Finding> = buildList {
    val good = ExamAnalysis.Tone.GOOD; val info = ExamAnalysis.Tone.INFO; val warn = ExamAnalysis.Tone.WARN
    fun add(t: ExamAnalysis.Tone, s: String) = add(ExamAnalysis.Finding(t, s))
    val s = a.summary
    val num = ExamAnalysis::num; val pct = ExamAnalysis::pct
    fun abs0(x: Double) = abs(x).roundToInt()
    if (a.full == null) add(warn, "满分设置无效，得分率、分数线和分布都无法计算，请先修改考试满分。")
    if (s.count == 0) add(warn, "还没有有效成绩，录入成绩后即可查看分析。")
    else {
        add(info, if (s.pct != null) "平均 ${num(s.avg)} 分（得分率 ${pct(s.pct)}），中位数 ${num(s.median)} 分；及格率 ${pct(s.passRate)}，优秀率 ${pct(s.excellentRate)}。"
            else "平均 ${num(s.avg)} 分，中位数 ${num(s.median)} 分。")
        if (s.count >= 4 && s.difficulty != null && s.discrimination != null)
            add(info, "试卷难度${s.difficultyText}（难度系数 ${ExamAnalysis.coef(s.difficulty)}），区分度${s.discriminationText}（${ExamAnalysis.coef(s.discrimination)}）。")
        if (s.count >= 5 && s.skew != null) {
            if (s.skew <= -0.5) add(info, "多数同学集中在高分段，少数低分拉低了平均分（平均分低于中位数）。")
            else if (s.skew >= 0.5) add(warn, "多数同学集中在低分段，少数高分拉高了平均分（平均分高于中位数）。")
        }
        if (s.count >= 4 && a.full != null && s.std != null) {
            val spread = s.std / a.full
            if (spread >= 0.18) add(warn, "分数很分散（标准差 ${num(s.std)} 分），两极分化明显，适合分层讲评。")
            else if (spread < 0.08) add(info, "分数比较集中（标准差 ${num(s.std)} 分）。")
        }
        if (s.count >= 5) a.bins.asReversed().maxByOrNull { it.count }?.takeIf { it.count > 0 }?.let { b ->
            add(info, "成绩最集中在 ${b.label}（${b.count} 人，占 ${pct(b.count * 100.0 / s.count)}）。")
        }
        if (s.count >= 6 && a.tiers.size == 3) {
            val top = a.tiers[0]; val bottom = a.tiers[2]
            if (top.avgPct != null && bottom.avgPct != null) {
                val gap = top.avgPct - bottom.avgPct
                add(if (gap >= 40) warn else info, "前 1/3 同学平均得分率 ${pct(top.avgPct)}，后 1/3 为 ${pct(bottom.avgPct)}，相差 ${abs0(gap)} 个百分点。")
            }
        }
    }
    a.compare?.takeIf { it.moves.isNotEmpty() }?.let { c ->
        val ch = c.change ?: 0.0
        val head = "与「${c.exam.title}」相比，两场都有成绩的 ${c.moves.size} 人平均得分率"
        val tail = "（${pct(c.beforeAvg)} → ${pct(c.nowAvg)}）"
        if (ch >= 2) add(good, "${head}提高 ${abs0(ch)} 个百分点$tail。")
        else if (ch <= -2) add(warn, "${head}下降 ${abs0(ch)} 个百分点$tail。")
        else add(info, "${head}基本持平$tail。")
        val x = c.toPass.size; val y = c.toFail.size
        if (x + y > 0) add(if (x > y) good else if (y > x) warn else info, "$x 人由不及格转为及格，$y 人跌破及格线；共 ${c.levelUp} 人升档、${c.levelDown} 人降档。")
        val big = c.shifts[5] + c.shifts[6]; val drop = c.shifts[0] + c.shifts[1]
        if (big + drop > 0) add(if (big > drop) good else if (drop > big) warn else info, "$big 人提高 8 个百分点以上，$drop 人下降 8 个百分点以上。")
    }
    // 新建、全员缺考或清空成绩时，走势可以有多场历史成绩，却没有本场数据点。
    val now = a.trend.lastOrNull { it.current }
    if (a.trend.size >= 3 && now != null) {
        val subject = a.exam.subject.trim()
        if (a.trend.all { it.current || it.pct < now.pct - ExamAnalysis.EPS }) add(good, "本场是近 ${a.trend.size} 场${subject}考试中平均得分率最高的一次。")
        else if (a.trend.all { it.current || it.pct > now.pct + ExamAnalysis.EPS }) add(warn, "本场是近 ${a.trend.size} 场${subject}考试中平均得分率最低的一次。")
    }
    val scored = a.groups.filter { it.pct != null && it.diff != null }
    if (scored.size >= 2) {
        val hi = scored.first(); val lo = scored.last()
        if (hi.diff!! >= 5) add(good, "「${hi.name}」平均得分率 ${pct(hi.pct)}，比全班高 ${abs0(hi.diff)} 个百分点。")
        if (lo.diff!! <= -5) add(warn, "「${lo.name}」平均得分率 ${pct(lo.pct)}，比全班低 ${abs0(lo.diff)} 个百分点。")
    }
    if (a.genders.size == 2) {
        val (x, y) = a.genders.sortedByDescending { it.pct ?: 0.0 }
        if (x.pct != null && y.pct != null && x.pct - y.pct >= 5) add(info, "${x.name}平均得分率 ${pct(x.pct)}，比${y.name}高 ${abs0(x.pct - y.pct)} 个百分点。")
    }
    a.homework?.takeIf { it.points.size >= 8 && it.r != null }?.let { h ->
        val hi = h.buckets[0]; val lo = h.buckets[2]
        val extra = if (hi.count > 0 && lo.count > 0) "：近 30 天作业完成率 ≥90% 的同学平均得分率 ${pct(hi.avgPct)}，低于 70% 的同学 ${pct(lo.avgPct)}" else ""
        val per10 = h.slope?.takeIf { it > 0 }?.let { "；完成率每高 10 个百分点，得分率平均约高 ${num((it * 100).roundToInt() / 10.0)} 个百分点" }.orEmpty()
        if (h.r!! >= 0.3) add(info, "作业完成情况与本次成绩正相关（r = ${ExamAnalysis.coef(h.r)}）$extra$per10。")
        else add(info, "作业完成情况与本次成绩关系不明显（r = ${ExamAnalysis.coef(h.r)}）。")
    }
    a.form?.let { f ->
        if (f.above.isNotEmpty()) add(good, "发挥超出自身以往水平：${ExamAnalysis.names(f.above.map { it.student })}。")
        if (f.below.isNotEmpty()) add(warn, "低于自身以往水平：${ExamAnalysis.names(f.below.map { it.student })}，建议了解原因。")
    }
    val near = a.watchOf(ExamAnalysis.WatchKind.NEAR_PASS)
    if (near.isNotEmpty()) add(warn, "差一点及格（55–60%）：${ExamAnalysis.names(near.map { it.student })}。")
    val low = a.watchOf(ExamAnalysis.WatchKind.LOW)
    if (low.isNotEmpty()) add(warn, "${low.size} 人低于满分的 40%，需要单独跟进。")
    val nearEx = a.watchOf(ExamAnalysis.WatchKind.NEAR_EXCELLENT)
    if (nearEx.isNotEmpty()) add(info, "差一点优秀（80–85%）：${ExamAnalysis.names(nearEx.map { it.student })}。")
    val p = a.participation
    val issues = listOfNotNull(p.missing.takeIf { it > 0 }?.let { "$it 人未录入" }, p.invalid.takeIf { it > 0 }?.let { "$it 份成绩异常" })
    if (issues.isNotEmpty()) add(warn, issues.joinToString("、") + "，统计还不完整。")
}
