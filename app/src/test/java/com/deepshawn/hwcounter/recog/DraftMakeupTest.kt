package com.deepshawn.hwcounter.recog

import com.deepshawn.hwcounter.data.AppData
import com.deepshawn.hwcounter.data.Assignment
import com.deepshawn.hwcounter.data.HwStatus
import com.deepshawn.hwcounter.data.SchoolClass
import com.deepshawn.hwcounter.data.Student
import org.junit.Assert.assertEquals
import org.junit.Test

class DraftMakeupTest {
    private val students = listOf(Student(id = "A", no = "01", name = "甲"), Student(id = "B", no = "02", name = "乙"))
    private fun data(a: Assignment) = AppData(classes = listOf(SchoolClass(id = "c", name = "班", students = students, assignments = listOf(a))))

    @Test
    fun commentOnlyDraftKeepsLiveStatusAndMakeup() {
        val base = Assignment(id = "a", title = "作业", statuses = mapOf("A" to HwStatus.SUBMITTED))
        val d = StatTable.newDraft(data(base).classes[0], base).let { it.copy(comments = it.comments + ("A" to "字迹潦草")) }
        // 草稿期间，别处把 A 改成未交 + 补交
        val live = base.copy(statuses = mapOf("A" to HwStatus.MISSING), makeup = listOf("A"))
        val out = StatTable.applyDraft(data(live), d).classes[0].assignments[0]
        assertEquals(HwStatus.MISSING, out.statuses["A"])
        assertEquals(listOf("A"), out.makeup)
        assertEquals("字迹潦草", out.comments["A"])
    }

    @Test
    fun statusChangeInDraftClearsMakeup() {
        val live = Assignment(id = "a", title = "作业", statuses = mapOf("A" to HwStatus.MISSING), makeup = listOf("A"))
        val d = StatTable.newDraft(data(live).classes[0], live).let { it.copy(statuses = it.statuses + ("A" to HwStatus.SUBMITTED)) }
        val out = StatTable.applyDraft(data(live), d).classes[0].assignments[0]
        assertEquals(HwStatus.SUBMITTED, out.statuses["A"])
        assertEquals(emptyList<String>(), out.makeup)
    }
}
