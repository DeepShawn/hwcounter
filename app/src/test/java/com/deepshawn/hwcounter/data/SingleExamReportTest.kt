package com.deepshawn.hwcounter.data

import com.deepshawn.hwcounter.export.SingleExamReportExport
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class SingleExamReportTest {
    private val roster = "ABCDEFGH".mapIndexed { i, s -> Student(id = "$s", no = "0${i + 1}", name = "$s") }
    private val exam = Exam(title = "<单测>", subject = "数学", date = 3, fullScore = 50.0,
        scores = mapOf("A" to 55.0, "B" to 50.0, "C" to 50.0, "D" to 30.0, "E" to 0.0, "F" to 9.0, "G" to -1.0, "X" to 50.0),
        absent = listOf("F", "F"))
    private val prev = Exam(title = "上次", subject = "数学", date = 1, scores = mapOf("A" to 90.0, "D" to 60.0, "F" to 70.0))
    private val c = SchoolClass(name = "班", students = roster, exams = listOf(prev, prev.copy(id = "skip", date = 2, skipAnalysis = true), exam))

    @Test fun pairedSamplesAndTies() {
        val r = c.singleExamReport(exam, ExamRules(absent = -3.0))
        assertEquals(8, r.tables.size)
        assertEquals(5, r.tables[3].rows.sumOf { it[2] as Int })
        assertEquals(2, r.tables[3].rows[9][2])
        assertEquals(1, r.tables[3].rows[10][2])
        assertEquals(listOf(1, 2, 2, 4, 5, null, null, null), r.tables.last().rows.map { it[4] })
        assertEquals(-1, r.tables.last().rows[3][12])
        assertEquals(-3.0, r.tables.last().rows[5].last())
        assertEquals(2, r.tables[5].rows[4][1])
        assertEquals(10.0, r.tables[5].rows[5][3] as Double, 1e-8)
        assertNull(c.singleExamReport(Exam(title = "空"), ExamRules()).tables[1].rows[0][1])
    }

    @Test fun exports() {
        val r = c.singleExamReport(exam, ExamRules())
        assertTrue(SingleExamReportExport.html(r).contains("&lt;单测&gt;"))
        val out = ByteArrayOutputStream()
        SingleExamReportExport.write(r, out, true)
        val xml = ZipInputStream(out.toByteArray().inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.first { it.name.endsWith("sheet8.xml") }
            zip.readBytes().toString(Charsets.UTF_8)
        }
        assertTrue(xml.contains(">01</t>"))
        assertTrue(xml.contains("<v>55.0</v>"))
    }
}
