package com.deepshawn.hwcounter.cloud

import com.deepshawn.hwcounter.data.AppData
import com.deepshawn.hwcounter.data.Assignment
import com.deepshawn.hwcounter.data.HwStatus
import com.deepshawn.hwcounter.data.SchoolClass
import org.junit.Assert.assertEquals
import org.junit.Test

class MergeMakeupTest {
    private fun data(statuses: Map<String, HwStatus>, makeup: List<String>) = AppData(
        classes = listOf(SchoolClass(id = "c", name = "班", assignments = listOf(Assignment(id = "a", title = "作业", statuses = statuses, makeup = makeup)))),
    )

    @Test
    fun makeupFollowsTheStatusThatWins() {
        val remote = data(mapOf("A" to HwStatus.MISSING, "B" to HwStatus.MISSING), listOf("A"))
        // 本机只改了 B → A 的补交保留
        val m = SyncManager.merge(data(mapOf("B" to HwStatus.SUBMITTED), emptyList()), remote).classes[0].assignments[0]
        assertEquals(listOf("A"), m.makeup)
        assertEquals(HwStatus.SUBMITTED, m.statuses["B"])
        // 本机自己登记了 A（本机优先）→ 用本机的补交标记
        val m2 = SyncManager.merge(data(mapOf("A" to HwStatus.MISSING), emptyList()), remote).classes[0].assignments[0]
        assertEquals(emptyList<String>(), m2.makeup)
    }
}
