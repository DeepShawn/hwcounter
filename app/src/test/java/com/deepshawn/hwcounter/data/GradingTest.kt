package com.deepshawn.hwcounter.data

import com.deepshawn.hwcounter.cloud.SyncManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 作业评分：网页 tools/web-tests/grading.test.mjs 用同一组数据，四端结果一致 */
class GradingTest {
    private val students = listOf("A", "B", "C", "D", "E", "F").mapIndexed { i, id -> Student(id = id, no = "${i + 1}", name = id) }
    private val a = Assignment(
        id = "a", title = "练习", graded = true,
        statuses = mapOf("A" to HwStatus.SUBMITTED, "B" to HwStatus.SUBMITTED, "C" to HwStatus.MISSING, "D" to HwStatus.LEAVE, "F" to HwStatus.SUBMITTED),
        grades = mapOf("A" to 100.0, "B" to 75.0, "C" to 40.0, "D" to 90.0, "F" to 85.0),
    )

    @Test
    fun statLooksOnlyAtCompletionAndSkipsLeave() {
        val st = a.gradeStat(students)
        assertEquals(4, st.count)
        assertEquals(1, st.leave)
        assertEquals(1, st.ungraded)
        assertEquals(75.0, st.avg, 1e-9)
        assertEquals(80.0, st.median, 1e-9)
        assertEquals(100.0, st.max, 1e-9)
        assertEquals(40.0, st.min, 1e-9)
        assertEquals(22.0794, st.std, 1e-4)
        assertEquals(0.25, st.fullRate, 1e-9)
        assertEquals(0.5, st.highRate, 1e-9)
        assertEquals(0.75, st.passRate, 1e-9)
        assertEquals(0.25, st.lowRate, 1e-9)
        assertEquals(listOf(0, 0, 0, 0, 1, 0, 0, 1, 1, 1), st.bins.map { it.second })
        assertEquals("90–100", st.bins.last().first)
        assertNull(a.gradeOf("D"))
    }

    @Test
    fun reportAveragesGradedAssignmentsOnly() {
        val b = Assignment(id = "b", title = "第二次", graded = true, createdAt = a.createdAt + 1, grades = mapOf("A" to 90.0, "C" to 20.0))
        val off = Assignment(id = "x", title = "没开评分", grades = mapOf("A" to 0.0))
        val c = SchoolClass(id = "c", name = "班", students = students, assignments = listOf(a, b, off))
        val r = c.gradeReport()!!
        assertEquals(listOf("a", "b"), r.assignments.map { it.first.id })
        assertEquals((100 + 75 + 40 + 85 + 90 + 20) / 6.0, r.avg, 1e-9)
        assertEquals(95.0, r.students.first { it.student.id == "A" }.avg, 1e-9)
        assertEquals(listOf("C"), r.low.map { it.student.id })
        assertEquals(listOf("A", "F"), r.top.map { it.student.id })
        assertNull(SchoolClass(name = "空", students = students, assignments = listOf(off)).gradeReport())
    }

    @Test
    fun gradesAreClampedAndCleared() {
        val g = a.withGrades(listOf("E"), 123.456).withGrades(listOf("A"), null)
        assertEquals(100.0, g.grades["E"]!!, 1e-9)
        assertFalse("A" in g.grades)
        assertEquals(66.7, cleanGrade(66.66), 1e-9)
        assertEquals(0.0, cleanGrade(-5.0), 1e-9)
    }

    @Test
    fun mergeKeepsGradingFromBothDevices() {
        fun data(x: Assignment) = AppData(classes = listOf(SchoolClass(id = "c", name = "班", students = students, assignments = listOf(x))))
        val remote = data(Assignment(id = "a", title = "练习", graded = true, grades = mapOf("A" to 80.0, "B" to 60.0)))
        val local = data(Assignment(id = "a", title = "练习", grades = mapOf("B" to 70.0, "C" to 50.0)))
        val m = SyncManager.merge(local, remote).classes[0].assignments[0]
        assertTrue(m.graded)
        assertEquals(mapOf("A" to 80.0, "B" to 70.0, "C" to 50.0), m.grades)
    }
}
