package com.deepshawn.hwcounter.data

import kotlin.math.round
import kotlin.math.sqrt

/**
 * 作业评分：新建作业时可开启，给每位同学打“完成度”（0–100%）。
 * 统计参考考试（平均、中位、最高、最低、标准差、分段），但只看完成度：不排名次、不加减积分。
 * 请假的同学不参加统计。四端（Android / iPad / 网页 / Windows）同一算法。
 */

/** 完成度快捷档 */
val GRADE_PRESETS = listOf(100.0, 90.0, 80.0, 70.0, 60.0, 50.0, 30.0, 0.0)

/** 完成度规整到 0–100，保留一位小数 */
fun cleanGrade(x: Double): Double = (round(x.coerceIn(0.0, 100.0) * 10) / 10)

/** 这位同学这次作业的完成度（请假或未评分为 null） */
fun Assignment.gradeOf(studentId: String): Double? =
    if (statuses[studentId] == HwStatus.LEAVE) null else grades[studentId]?.takeIf { it.isFinite() }

data class GradeStat(
    /** 已评分人数 */
    val count: Int,
    /** 请假（不参加评分统计） */
    val leave: Int,
    /** 应评分但还没评分 */
    val ungraded: Int,
    val avg: Double,
    val median: Double,
    val max: Double,
    val min: Double,
    val std: Double,
    /** 全部完成（100%）、完成 ≥80%、完成 ≥60%、不足 60% 的比例（以已评分人数为分母） */
    val fullRate: Double,
    val highRate: Double,
    val passRate: Double,
    val lowRate: Double,
    /** 完成度分段：0–10 … 90–100（最后一段含 100） */
    val bins: List<Pair<String, Int>>,
)

fun Assignment.gradeStat(students: List<Student>): GradeStat {
    val leave = students.count { statuses[it.id] == HwStatus.LEAVE }
    val v = students.mapNotNull { gradeOf(it.id) }.sorted()
    val n = v.size
    val avg = if (n == 0) 0.0 else v.average()
    val median = when { n == 0 -> 0.0; n % 2 == 1 -> v[n / 2]; else -> (v[n / 2 - 1] + v[n / 2]) / 2 }
    val std = if (n < 2) 0.0 else sqrt(v.sumOf { (it - avg) * (it - avg) } / n)
    fun share(f: (Double) -> Boolean) = if (n == 0) 0.0 else v.count(f).toDouble() / n
    val bins = (0 until 10).map { k ->
        val lo = k * 10.0; val hi = lo + 10
        "${k * 10}–${k * 10 + 10}" to v.count { it >= lo && (it < hi || (k == 9 && it <= hi)) }
    }
    return GradeStat(
        count = n, leave = leave, ungraded = (students.size - leave - n).coerceAtLeast(0),
        avg = avg, median = median, max = v.lastOrNull() ?: 0.0, min = v.firstOrNull() ?: 0.0, std = std,
        fullRate = share { it >= 100.0 }, highRate = share { it >= 80.0 }, passRate = share { it >= 60.0 }, lowRate = share { it < 60.0 },
        bins = bins,
    )
}

/** 开启了评分且至少有一人评过分的作业（按布置时间） */
val SchoolClass.gradedAssignments: List<Assignment>
    get() = assignments.filter { a -> a.graded && students.any { a.gradeOf(it.id) != null } }.sortedBy { it.createdAt }

data class GradeStudent(val student: Student, val count: Int, val avg: Double, val last: Double?)

data class GradeReport(
    val assignments: List<Pair<Assignment, GradeStat>>,
    /** 所有评分的平均完成度 */
    val avg: Double,
    val students: List<GradeStudent>,
    /** 平均完成度不足 60% 的同学（低到高） */
    val low: List<GradeStudent>,
    /** 平均完成度 ≥ 95% 的同学（高到低） */
    val top: List<GradeStudent>,
)

/** 全班作业评分汇总（没有评过分的作业时为 null） */
fun SchoolClass.gradeReport(): GradeReport? {
    val list = gradedAssignments
    if (list.isEmpty()) return null
    val all = list.flatMap { a -> students.mapNotNull { a.gradeOf(it.id) } }
    val per = students.mapNotNull { s ->
        val g = list.mapNotNull { it.gradeOf(s.id) }
        if (g.isEmpty()) null else GradeStudent(s, g.size, g.average(), g.last())
    }.sortedWith(compareByDescending<GradeStudent> { it.avg }.thenComparator { a, b -> compareStudentNumbers(a.student.no, b.student.no) })
    return GradeReport(
        assignments = list.map { it to it.gradeStat(students) },
        avg = if (all.isEmpty()) 0.0 else all.average(),
        students = per,
        low = per.filter { it.avg < 60.0 }.sortedBy { it.avg },
        top = per.filter { it.avg >= 95.0 },
    )
}

/** 设置 / 清除一批同学的完成度（value 为 null 时清除） */
fun Assignment.withGrades(studentIds: Collection<String>, value: Double?): Assignment =
    copy(grades = if (value == null) grades - studentIds.toSet() else grades + studentIds.associateWith { cleanGrade(value) })

/** 完成度文字：“85%”“92.5%” */
fun gradeText(x: Double): String = x.fmt() + "%"
