package com.deepshawn.hwcounter.data

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** 单场考试的预览和导出使用同一组表，保留每个数值的原始精度。 */
data class SingleExamReport(val className: String, val exam: Exam, val tables: List<Table>) {
    data class Table(
        val title: String,
        val columns: List<String>,
        val rows: List<List<Any?>>,
        val note: String = "",
        val barColumn: Int? = null,
    ) {
        fun detail(row: List<Any?>) = row.indices.drop(1)
            .filter { row[it] != "" }
            .joinToString("  ·  ") { "${columns[it]} ${display(row[it])}" }
    }

    val subtitle: String get() = listOf(className, exam.title, exam.subject, fmtDay(exam.date)).filter { it.isNotBlank() }.joinToString(" · ")
    val fileStem: String get() = "${className.take(16)}_${exam.title.take(28)}_单场考试分析_${fmtDay(exam.date)}".replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")

    companion object {
        private val numberFormat = ThreadLocal.withInitial { DecimalFormat("0.##", DecimalFormatSymbols(Locale.ROOT)) }

        fun display(value: Any?): String = when (value) {
            null -> "—"
            is Double -> if (value.isFinite()) numberFormat.get().format(value) else "—"
            else -> value.toString()
        }
    }
}

private enum class ExamMark(val label: String) {
    SCORED("已录入"), ABSENT("缺考"), MISSING("未录入"), INVALID("成绩异常"),
}

private data class ExamReportRecord(val student: Student, val mark: ExamMark, val score: Double?)

private class ExamReportSample(val exam: Exam, roster: List<Student>) {
    val full = exam.fullScore.takeIf { it.isFinite() && it > 0 }
    private val absent = exam.absent.toSet()
    val records = roster.map { student ->
        val score = exam.scores[student.id]
        val mark = when {
            student.id in absent -> ExamMark.ABSENT
            score == null -> ExamMark.MISSING
            !score.isFinite() || score < 0 -> ExamMark.INVALID
            else -> ExamMark.SCORED
        }
        ExamReportRecord(student, mark, score.takeIf { mark == ExamMark.SCORED })
    }
    private val validScores = records.mapNotNull { row -> row.score?.let { row.student.id to it } }.toMap()
    val scoredExam = exam.copy(scores = validScores, absent = records.filter { it.mark == ExamMark.ABSENT }.map { it.student.id })
    val stats = scoredExam.stat(roster)
    val scores = validScores.values.sorted()
    val ranks = scoredExam.ranks()
    val counts = records.groupingBy { it.mark }.eachCount()

    fun pct(score: Double?): Double? = score?.let { s -> full?.let { (s / it * 100).takeIf(Double::isFinite) } }
    fun count(mark: ExamMark) = counts[mark] ?: 0
}

fun SchoolClass.singleExamReport(exam: Exam, rules: ExamRules): SingleExamReport {
    val roster = students.sortedWith { a, b -> compareStudentNumbers(a.no, b.no) }
    val current = ExamReportSample(exam, roster)
    val stats = current.stats
    val n = stats.count
    val full = current.full
    val values = current.scores
    val average = stats.avg.takeIf { n > 0 }
    val prev = exam.subject.takeIf { it.isNotBlank() }?.let { previousExam(exam) }?.let { ExamReportSample(it, roster) }
    val pairs = current.records.mapNotNull { row ->
        val before = prev?.let { it.pct(it.scoredExam.scores[row.student.id]) } ?: return@mapNotNull null
        val now = current.pct(row.score) ?: return@mapNotNull null
        before to now
    }
    val rosterIds = roster.map { it.id }.toSet()
    val outside = (exam.scores.keys + exam.absent).count { it !in rosterIds }
    val conflicts = current.records.count { it.mark == ExamMark.ABSENT && it.student.id in exam.scores }
    val groupName: (Student) -> String = { it.group.ifBlank { "未分组" } }
    val scoredPct = current.pct(average)
    val q1 = Analytics.quantile(values, 0.25).takeIf { n > 0 }
    val q3 = Analytics.quantile(values, 0.75).takeIf { n > 0 }
    val tailSize = (n * 0.27).roundToInt().coerceAtLeast(1)
    val top = current.pct(values.takeLast(tailSize).average()).takeIf { n >= 4 }
    val bottom = current.pct(values.take(tailSize).average()).takeIf { n >= 4 }
    val pass = full?.let { it * 60 / 100 }
    val excellent = full?.let { it * 85 / 100 }
    val sameChange = 1e-9

    return SingleExamReport(name, exam, buildList {
        add(SingleExamReport.Table("概览", listOf("项目", "结果", "口径"), buildList {
            add(listOf("班级", name)); add(listOf("考试", exam.title)); add(listOf("科目", exam.subject.ifBlank { "未设置" }))
            add(listOf("考试日期", fmtDay(exam.date))); add(listOf("满分", full, if (full == null) "满分无效，请先更正" else ""))
            add(listOf("汇总统计", if (exam.skipAnalysis) "不计入分析" else "计入分析"))
            if (exam.note.isNotBlank()) add(listOf("考试备注", exam.note))
            add(listOf("名单人数", roster.size, "按当前班级名单"))
            ExamMark.entries.forEach { mark -> add(listOf(mark.label, current.count(mark))) }
            add(listOf("登记覆盖率（%）", rateOf(n + stats.absent, roster.size), "有效成绩与缺考登记之和 ÷ 名单人数"))
            if (outside > 0) add(listOf("名单外记录", outside, "按学生 ID 去重，排除于报告统计"))
            if (conflicts > 0) add(listOf("同时有成绩和缺考标记", conflicts, "这类记录按缺考统计"))
        }))

        add(SingleExamReport.Table("成绩指标", listOf("指标", "数值", "说明"), listOf(
            listOf("平均分", average, "以 $n 份有效总分为分母"),
            listOf("平均得分率（%）", scoredPct, "平均分 ÷ 满分"),
            listOf("最低分", stats.min.takeIf { n > 0 }), listOf("最高分", stats.max.takeIf { n > 0 }),
            listOf("极差", (stats.max - stats.min).takeIf { n > 0 }, "最高分减最低分"),
            listOf("第 25 百分位（Q1）", q1), listOf("中位数（Q2）", stats.median.takeIf { n > 0 }),
            listOf("第 75 百分位（Q3）", q3), listOf("四分位距", if (q3 != null && q1 != null) q3 - q1 else null, "中间 50% 的分数跨度"),
            listOf("标准差", stats.std.takeIf { n > 0 }, "按有效成绩样本的总体标准差计算"),
            listOf("最高约 27% 平均得分率（%）", top), listOf("最低约 27% 平均得分率（%）", bottom),
            listOf("高低分组得分率差（百分点）", if (top != null && bottom != null) top - bottom else null, "至少 4 份有效成绩时计算"),
            listOf("难度参考", scoredPct?.let { Analytics.difficultyText((it + sameChange) / 100) }, "根据本班平均得分率估计，受学生构成影响"),
            listOf("区分度参考", if (top != null && bottom != null) Analytics.discriminationText((top - bottom + sameChange) / 100) else null, "依据高低分组得分率差，小样本仅供参考"),
        ), "四分位数使用线性插值。有效成绩可包含超满分的加分成绩。"))

        val thresholds = listOf("低分（<40%）" to 40, "及格（≥60%）" to 60, "良好（≥75%）" to 75, "优秀（≥85%）" to 85, "满分及以上（≥100%）" to 100)
        add(SingleExamReport.Table("达标情况", listOf("指标", "分数线", "人数", "有效成绩占比（%）"), thresholds.mapIndexed { i, (label, ratio) ->
            val cutoff = full?.let { it * ratio / 100 }
            val count = cutoff?.let { line -> values.count { if (i == 0) it < line else it >= line } }
            listOf(label, cutoff, count, count?.let { rateOf(it, n) })
        }, "及格、良好、优秀和满分率为累计比例。缺考、未录入及异常成绩不进入分母。"))

        val bands = full?.let { max ->
            (0 until 10).map { i ->
                val lo = max * i / 10; val hi = max * (i + 1) / 10
                val count = values.count { it >= lo && (it < hi || (i == 9 && it == hi)) }
                listOf("${i * 10}%–${(i + 1) * 10}%", "${SingleExamReport.display(lo)}–${SingleExamReport.display(hi)}", count, rateOf(count, n))
            } + listOf(listOf(">100%", ">${SingleExamReport.display(max)}", values.count { it > max }, rateOf(values.count { it > max }, n)))
        }.orEmpty()
        add(SingleExamReport.Table("分数分布", listOf("得分率区间", "原始分区间", "人数", "有效成绩占比（%）"), bands,
            "每档含下限，末档也含 100%。超满分单列。", barColumn = 2))

        val groups = current.records.groupBy { groupName(it.student) }.map { (group, rows) ->
            val groupScores = rows.mapNotNull { it.score }.sorted()
            val count = groupScores.size
            val groupAvg = groupScores.average().takeIf { count > 0 }
            val groupPct = current.pct(groupAvg)
            groupPct to listOf(group, rows.size, count, rows.count { it.mark == ExamMark.ABSENT }, rows.count { it.mark == ExamMark.MISSING },
                rows.count { it.mark == ExamMark.INVALID }, groupAvg, Analytics.quantile(groupScores, 0.5).takeIf { count > 0 }, groupPct,
                if (groupPct != null && scoredPct != null) groupPct - scoredPct else null,
                pass?.let { p -> rateOf(groupScores.count { it >= p }, count) },
                excellent?.let { p -> rateOf(groupScores.count { it >= p }, count) })
        }.sortedByDescending { it.first ?: Double.NEGATIVE_INFINITY }.map { it.second }
        add(SingleExamReport.Table("小组对比", listOf("小组", "名单人数", "有效成绩", "缺考", "未录入", "异常", "平均分", "中位数", "平均得分率（%）", "距全班平均（百分点）", "及格率（%）", "优秀率（%）"), groups,
            "各组采用当前分组，并以本组有效成绩为分母。"))

        val before = pairs.map { it.first }; val now = pairs.map { it.second }
        val change = pairs.map { (a, b) -> b - a }
        val compare = when {
            exam.subject.isBlank() -> listOf(listOf("可比情况", "本场未设置科目"))
            prev == null -> listOf(listOf("可比情况", "无更早且计入分析的同科考试"))
            else -> listOf(
                listOf("对比考试", prev.exam.title), listOf("对比日期", fmtDay(prev.exam.date)), listOf("满分", full, prev.full),
                listOf("各场有效成绩", n, prev.stats.count), listOf("两场都有可比成绩", pairs.size),
                listOf("同一批学生平均得分率（%）", now.average().takeIf { pairs.isNotEmpty() }, before.average().takeIf { pairs.isNotEmpty() }, change.average().takeIf { pairs.isNotEmpty() }),
                listOf("同一批学生及格率（%）", rateOf(now.count { it >= 60 - sameChange }, pairs.size), rateOf(before.count { it >= 60 - sameChange }, pairs.size)),
                listOf("由不及格转为及格", pairs.count { (a, b) -> a < 60 - sameChange && b >= 60 - sameChange }),
                listOf("由及格转为不及格", pairs.count { (a, b) -> a >= 60 - sameChange && b < 60 - sameChange }),
                listOf("得分率上升人数", change.count { it > sameChange }), listOf("得分率持平人数", change.count { abs(it) <= sameChange }),
                listOf("得分率下降人数", change.count { it < -sameChange }),
            )
        }
        add(SingleExamReport.Table("同科对比", listOf("项目", "本场／结果", "前一场", "变化（百分点）"), compare,
            "比较两场都有有效成绩的学生，按各场满分折算得分率。各场名次以该场全部有效成绩计算。"))

        val ordered = current.records.sortedBy { current.ranks[it.student.id] ?: Int.MAX_VALUE }
        val followUp = ordered.mapNotNull { row ->
            val ratio = current.pct(row.score)
            val label = when {
                row.mark != ExamMark.SCORED -> row.mark.label
                ratio != null && ratio < 40 -> "低于满分的 40%"
                ratio != null && ratio < 55 -> "低于及格线"
                ratio != null && ratio < 60 -> "接近及格线"
                ratio != null && ratio >= 80 && ratio < 85 -> "接近优秀线"
                else -> return@mapNotNull null
            }
            val gap = when (label) {
                "低于满分的 40%", "低于及格线", "接近及格线" -> row.score?.let { pass?.minus(it) }
                "接近优秀线" -> row.score?.let { excellent?.minus(it) }
                else -> null
            }
            val action = when (label) {
                "缺考" -> "确认缺考原因与补考安排"
                "未录入", "成绩异常" -> "对照原卷核对登记"
                "低于满分的 40%" -> "单独核对基础题失分，安排分步练习"
                "低于及格线" -> "归类错题，复测基础题"
                else -> "按差距选取可追回分数的题目，订正后复测"
            }
            listOf(row.student.name, row.student.no, groupName(row.student), label, row.score, gap, action)
        }
        add(SingleExamReport.Table("关注与核对", listOf("姓名", "学号", "小组", "项目", "原始分", "距对应分数线", "跟进建议"), followUp,
            "接近分数线按低于该线 5 个百分点以内筛选。该表也列出需要核对的录入状态。"))

        add(SingleExamReport.Table("学生明细", listOf("姓名", "学号", "小组", "状态", "名次", "原始分", "得分率（%）", "距平均分", "前场名次", "前场原始分", "前场得分率（%）", "较前场变化（百分点）", "名次进退（正数上升）", "考试积分"), ordered.map { row ->
            val id = row.student.id
            val priorScore = prev?.scoredExam?.scores?.get(id)
            val ratio = current.pct(row.score); val priorPct = prev?.pct(priorScore)
            val delta = rules.deltaFor(current.scoredExam, id).takeIf(Double::isFinite)
            listOf(row.student.name, row.student.no, groupName(row.student), row.mark.label, current.ranks[id], row.score, ratio,
                if (row.score != null && average != null) row.score - average else null, prev?.ranks?.get(id), priorScore, priorPct,
                if (ratio != null && priorPct != null) ratio - priorPct else null,
                prev?.ranks?.get(id)?.let { old -> current.ranks[id]?.let { old - it } }, delta)
        }, "同分并列并跳过后续名次。考试积分按当前考试计分规则列示。"))
    })
}

private fun rateOf(count: Int, base: Int): Double? = if (base > 0) count.toDouble() / base * 100 else null
