package com.deepshawn.hwcounter.data

import com.deepshawn.hwcounter.export.ExamAnalysisExport
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/** 考试分析：同一组数据也写在 Web（exam-analysis.test.mjs）与 iOS（Tests/main.swift）测试里 */
class ExamAnalysisModelTest {
    private val day = 86_400_000L
    private val roster = "ABCDEFGH".mapIndexed { i, s -> Student(id = "$s", no = "0${i + 1}", name = "$s") }
    private val exam = Exam(id = "now", title = "<单测>", subject = "数学", date = 3 * day, fullScore = 50.0,
        scores = mapOf("A" to 55.0, "B" to 50.0, "C" to 50.0, "D" to 30.0, "E" to 0.0, "F" to 9.0, "G" to -1.0, "X" to 50.0),
        absent = listOf("F", "F"))
    private val prev0 = Exam(id = "p0", title = "更早", subject = "数学", date = 0, scores = mapOf("A" to 80.0, "D" to 70.0, "B" to 50.0, "E" to 20.0))
    private val prev1 = Exam(id = "p1", title = "上次", subject = "数学", date = day, scores = mapOf("A" to 90.0, "D" to 60.0, "F" to 70.0, "B" to 40.0))
    private val skipped = prev1.copy(id = "skip", date = 2 * day, skipAnalysis = true, scores = mapOf("A" to 0.0))
    private fun hw(id: String, t: Long, vararg s: Pair<String, HwStatus>) = Assignment(id = id, title = id, createdAt = t, statuses = mapOf(*s))
    private val c = SchoolClass(name = "班", students = roster, exams = listOf(prev0, prev1, skipped, exam), assignments = listOf(
        hw("h1", day, "A" to HwStatus.SUBMITTED, "E" to HwStatus.MISSING, "B" to HwStatus.SUBMITTED, "D" to HwStatus.SUBMITTED),
        hw("h2", 2 * day, "A" to HwStatus.SUBMITTED, "E" to HwStatus.MISSING, "B" to HwStatus.LATE, "D" to HwStatus.MISSING),
        hw("h3", 3 * day, "A" to HwStatus.SUBMITTED, "E" to HwStatus.MISSING, "B" to HwStatus.LEAVE, "D" to HwStatus.EXCELLENT),
        hw("old", -40 * day, "E" to HwStatus.SUBMITTED),
    ))
    private val a = c.examAnalysis(exam, ExamRules(absent = -3.0))

    @Test fun participationAndSummary() {
        assertEquals(ExamAnalysis.Participation(8, 5, 1, 1, 1, 1, 1), a.participation)
        val s = a.summary
        assertEquals(37.0, s.avg!!, 1e-9); assertEquals(74.0, s.pct!!, 1e-9); assertEquals(50.0, s.median!!, 1e-9)
        assertEquals(30.0, s.q1!!, 1e-9); assertEquals(50.0, s.q3!!, 1e-9)
        assertEquals(Math.sqrt(416.0), s.std!!, 1e-9)
        assertEquals(80.0, s.passRate!!, 1e-9); assertEquals(60.0, s.excellentRate!!, 1e-9); assertEquals(3, s.fullMarks)
        assertEquals(listOf(3, 0, 1, 0, 1), a.bands.map { it.count })
        assertEquals(1, a.bins[0].count); assertEquals(1, a.bins[6].count); assertEquals(2, a.bins[9].count); assertEquals(1, a.bonus)
    }

    @Test fun rowsRanksAndWatch() {
        assertEquals(listOf("A", "B", "C", "D", "E", "F", "G", "H"), a.students.map { it.student.id })
        assertEquals(listOf(1, 2, 2, 4, 5, null, null, null), a.students.map { it.rank })
        assertEquals(18 / Math.sqrt(416.0), a.students[0].z!!, 1e-9)
        assertEquals(listOf(100.0, 50.0, 50.0, 25.0, 0.0), a.students.take(5).map { it.beat })
        assertEquals(-3.0, a.students[5].points!!, 1e-9)
        assertEquals(ExamAnalysis.Mark.INVALID, a.students[6].mark)
        assertEquals(listOf("E"), a.watchOf(ExamAnalysis.WatchKind.LOW).map { it.student.id })
        assertEquals(listOf("D"), a.watchOf(ExamAnalysis.WatchKind.BELOW_SELF).map { it.student.id })
        assertEquals(listOf("F", "H", "G"), listOf(ExamAnalysis.WatchKind.ABSENT, ExamAnalysis.WatchKind.MISSING, ExamAnalysis.WatchKind.INVALID).flatMap { k -> a.watchOf(k).map { it.student.id } })
    }

    @Test fun compareTrendFormHomework() {
        val cmp = a.compare!!
        assertEquals("上次", cmp.exam.title)
        assertEquals(listOf("A", "B", "D"), cmp.moves.map { it.student.id })
        assertEquals(80.0 / 3, cmp.change!!, 1e-9)
        assertEquals(listOf("B", "A"), cmp.risers.map { it.student.id })
        assertEquals(Triple(2, 1, 0), Triple(cmp.up, cmp.flat, cmp.down))
        assertEquals(listOf(listOf(1, 0, 0, 0), listOf(0, 0, 0, 0), listOf(0, 0, 1, 0), listOf(1, 0, 0, 0)), cmp.matrix)
        assertEquals(listOf("B"), cmp.toPass.map { it.id }); assertEquals(1, cmp.levelUp)
        assertEquals(listOf("更早", "上次", "<单测>"), a.trend.map { it.exam.title })
        listOf(55.0, 65.0, 74.0).forEachIndexed { i, x -> assertEquals(x, a.trend[i].pct, 1e-9) }
        val f = a.form!!
        assertEquals(3, f.counted)
        assertEquals(listOf("B", "A"), f.above.map { it.student.id }); assertEquals(41.0, f.above[0].delta, 1e-9)
        assertEquals(listOf("D"), f.below.map { it.student.id })
        val h = a.homework!!
        assertEquals(3, h.assignments)
        assertEquals(listOf("A", "D", "E"), h.points.map { it.student.id })
        assertEquals(200.0 / 3, h.points[1].rate, 1e-9)
        assertNull(a.students[1].hwRate)
        assertEquals(listOf(1, 0, 2), h.buckets.map { it.count })
    }

    @Test fun linesTiersShiftsAndFit() {
        assertEquals(listOf(100, 90, 85, 80, 75, 70, 60, 50, 40), a.lines.map { it.pct })
        assertEquals(listOf(3, 3, 3, 3, 3, 3, 4, 4, 4), a.lines.map { it.count })
        assertEquals(80.0, a.lines.last().rate!!, 1e-9)
        assertEquals(listOf(2, 1, 2), a.tiers.map { it.count })
        assertEquals(105.0, a.tiers[0].avgPct!!, 1e-9); assertEquals(100.0, a.tiers[1].avgPct!!, 1e-9); assertEquals(30.0, a.tiers[2].avgPct!!, 1e-9)
        assertEquals(0.0, a.tiers[2].minPct!!, 1e-9); assertEquals(110.0, a.tiers[0].maxPct!!, 1e-9)
        assertEquals(listOf(3, 0, 1, 0, 1), a.groups.single().bands)
        assertEquals(listOf(0, 0, 0, 1, 0, 0, 2), a.compare!!.shifts)
        listOf(0.0, 25.0, 60.0).forEachIndexed { i, x -> assertEquals(x, a.trend[i].excellentRate, 1e-9) }
        assertEquals(15.0 / 14, a.homework!!.slope!!, 1e-9); assertEquals(-20.0 / 7, a.homework!!.intercept!!, 1e-9)
        assertEquals(listOf(0, 1, 1, 2, 3, 3, 4, 4, 5, 5, 6), listOf(-15.0, -14.9, -8.0, -3.0, -2.9, 2.9, 3.0, 7.9, 8.0, 14.9, 15.0).map { ExamAnalysis.shiftOf(it) })
    }

    @Test fun findings() {
        val t = a.findings.map { it.text }
        assertTrue(t.contains("与「上次」相比，两场都有成绩的 3 人平均得分率提高 27 个百分点（63% → 90%）。"))
        assertTrue(t.contains("1 人由不及格转为及格，0 人跌破及格线；共 1 人升档、0 人降档。"))
        assertTrue(t.contains("本场是近 3 场数学考试中平均得分率最高的一次。"))
        assertTrue(t.contains("低于自身以往水平：D，建议了解原因。"))
        assertTrue(t.contains("成绩最集中在 90–100%（2 人，占 40%）。"))
        assertTrue(t.contains("2 人提高 8 个百分点以上，0 人下降 8 个百分点以上。"))
        assertEquals("1 人未录入、1 份成绩异常，统计还不完整。", t.last())
        assertEquals("满分设置无效，得分率、分数线和分布都无法计算，请先修改考试满分。", c.examAnalysis(exam.copy(fullScore = 0.0), ExamRules()).findings[0].text)
        val empty = c.examAnalysis(Exam(title = "空"), ExamRules())
        assertEquals("还没有有效成绩，录入成绩后即可查看分析。", empty.findings[0].text)
        assertNull(empty.compare); assertEquals("本场未设置科目，无法与其他考试对比", empty.compareNote)
    }

    @Test fun exports() {
        assertTrue(ExamAnalysisExport.html(a).contains("&lt;单测&gt;"))
        val out = ByteArrayOutputStream()
        ExamAnalysisExport.write(a, out, true)
        val files = ZipInputStream(out.toByteArray().inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes().toString(Charsets.UTF_8) }
        }
        assertTrue(files.getValue("xl/workbook.xml").contains("进退明细"))
        listOf("达线情况", "三段分层", "变化分布").forEach { assertTrue(it, files.getValue("xl/workbook.xml").contains(it)) }
        assertTrue(files.values.any { it.contains(">01</t>") })
    }
}
