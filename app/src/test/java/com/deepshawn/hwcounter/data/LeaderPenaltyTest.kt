package com.deepshawn.hwcounter.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LeaderPenaltyTest {
    private val missing = HwStatus.MISSING
    private val submitted = HwStatus.SUBMITTED
    private val rules = ScoreRules(
        escalation = MissingEscalation(mode = 1),
        leader = LeaderRules(enabled = false), groupRank = GroupRankRules(enabled = false),
        roundPoints = false, leaderPenaltyEnabled = true,
    )

    private fun classroom(vararg marks: HwStatus) = SchoolClass(
        id = "c", name = "一班", groupLeaders = mapOf("一组" to "leader"),
        students = listOf(Student(id = "leader", no = "01", name = "组长", group = "一组"), Student(id = "member", no = "02", name = "组员", group = "一组")),
        assignments = marks.mapIndexed { index, mark ->
            Assignment(id = "a$index", title = "作业${index + 1}", createdAt = (index + 1) * 1000L, statuses = mapOf("leader" to if (index == 2) missing else submitted, "member" to mark))
        },
    )

    @Test fun halvesStartOnSecondMissAndUseSeparateLedgerRows() {
        val c = classroom(missing, missing, missing)
        assertEquals(mapOf("a1" to -2.0, "a2" to -4.0), c.leaderPenaltyPoints(rules)["leader"])
        val leader = c.studentStats(rules).first { it.student.id == "leader" }
        assertEquals(92.0, leader.score, 0.0)
        assertEquals(1, leader.missing)
        assertEquals(86.0, c.studentStats(rules).first { it.student.id == "member" }.score, 0.0)
        assertEquals(listOf(-4.0, -2.0), c.ledger(rules, "leader").filter { it.key.startsWith("lp:") }.map { it.delta })
        assertEquals("本次 -6 · 本人 -2 · 组长惩罚积分 -4", c.assignmentPointNote(rules, "a2", "leader"))
    }

    @Test fun intermittentMissesAndInvalidLeadersDoNotTransferPoints() {
        val c = classroom(missing, submitted, missing)
        assertEquals(-4.0, c.autoPoints(rules, "member").getValue("a2"), 0.0)
        assertTrue(c.leaderPenaltyPoints(rules).isEmpty())
        for (status in listOf(HwStatus.LEAVE, HwStatus.NONE)) {
            val interrupted = classroom(missing, status, missing)
            assertEquals(-4.0, interrupted.autoPoints(rules, "member").getValue("a2"), 0.0)
            assertTrue(interrupted.leaderPenaltyPoints(rules).isEmpty())
        }
        val invalid = classroom(missing, missing).copy(groupLeaders = mapOf("一组" to "不存在"))
        assertTrue(invalid.leaderPenaltyPoints(rules).isEmpty())
    }

    @Test fun membersAndLeaderKeepIndependentResetBoundaries() {
        val c = classroom(missing, missing, missing)
        val memberReset = c.recharge(rules, listOf("member"), 100.0, time = 4000, assignment = c.assignments.last())
        assertEquals(mapOf("a1" to -2.0), memberReset.leaderPenaltyPoints(rules)["leader"])
        val leaderReset = c.recharge(rules, listOf("leader"), 80.0, time = 4000, assignment = c.assignments.last())
        assertEquals(74.0, leaderReset.studentStats(rules).first { it.student.id == "leader" }.score, 0.0)
        assertFalse(leaderReset.ledger(rules, "leader").first { it.key == "lp:a1" }.counted)
    }

    @Test fun halfOfActualDeductionsAddsAcrossMembers() {
        val c = classroom(missing, missing)
        val extra = Student(id = "extra", no = "03", name = "乙", group = "一组")
        val withTwo = c.copy(students = c.students + extra, assignments = c.assignments.map { it.copy(statuses = it.statuses + (extra.id to missing)) })
        val fixed = rules.copy(missing = -3.5, escalation = MissingEscalation(enabled = false))
        assertEquals(mapOf("a1" to -3.5), withTwo.leaderPenaltyPoints(fixed)["leader"])
    }

    @Test fun oldSettingsDefaultToOffAndNewSettingsRoundTrip() {
        assertFalse(Json.decodeFromString<ScoreRules>("{}").leaderPenaltyEnabled)
        assertTrue(Json.decodeFromString<ScoreRules>(Json.encodeToString(rules)).leaderPenaltyEnabled)
        assertTrue(classroom(missing, missing).leaderPenaltyPoints(rules.copy(leaderPenaltyEnabled = false)).isEmpty())
    }
}
