package com.deepshawn.hwcounter.data

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeworkPresetTest {
    @Test fun applyingPresetChangesHomeworkScoringOnly() {
        val saved = ScoreRules(
            initial = 250.0,
            late = -4.0,
            missing = -8.0,
            escalation = MissingEscalation(enabled = true, base = 7.0),
            review = ReviewRules(multiplier = 3.0),
            roundPoints = true,
        )
        val current = ScoreRules(initial = 77.0, roundPoints = false)
        val applied = HomeworkScoring(saved).applyTo(current)

        assertEquals(HomeworkScoring(saved), HomeworkScoring(applied))
        assertEquals(current.copy(
            late = saved.late, missing = saved.missing,
            escalation = saved.escalation, review = saved.review,
        ), applied)
    }

    @Test fun reorderingSwapsOccupiedTiersAndKeepsTheAppliedPreset() {
        val strict = HomeworkPreset("严格", HomeworkScoring(ScoreRules(missing = -6.0)))
        val mild = HomeworkPreset("提醒", HomeworkScoring(ScoreRules(missing = -1.0)))
        val before = HomeworkPresetLibrary(
            slots = mapOf(HomeworkIntensity.HIGH to strict, HomeworkIntensity.MAX to mild),
            lastApplied = HomeworkIntensity.HIGH,
        )
        val after = before.move(HomeworkIntensity.HIGH, HomeworkIntensity.MAX)
        assertEquals(strict, after.slots[HomeworkIntensity.MAX])
        assertEquals(mild, after.slots[HomeworkIntensity.HIGH])
        assertEquals(HomeworkIntensity.MAX, after.activeLevel(strict.scoring))
        assertNull(after.activeLevel(HomeworkScoring(ScoreRules(missing = -7.0))))

        val moved = after.move(HomeworkIntensity.MAX, HomeworkIntensity.ULTRA)
        assertNull(moved.slots[HomeworkIntensity.MAX])
        assertEquals(HomeworkIntensity.ULTRA, moved.lastApplied)
        assertEquals(moved, Json.decodeFromString<HomeworkPresetLibrary>(Json.encodeToString(moved)))
    }
}
