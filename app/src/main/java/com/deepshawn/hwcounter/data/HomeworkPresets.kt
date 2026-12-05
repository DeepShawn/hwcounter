package com.deepshawn.hwcounter.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

@Serializable
internal enum class HomeworkIntensity(val label: String) {
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High"),
    EXTRA_HIGH("Extra high"),
    MAX("Max"),
    ULTRA("Ultra"),
}

/** 作业自动计分的配置。套用时保留班级初始分、考试、结算等独立设置。 */
@Serializable
internal data class HomeworkScoring(
    val submitted: Double,
    val excellent: Double,
    val late: Double,
    val missing: Double,
    val leave: Double,
    val escalation: MissingEscalation,
    val streakBonus: StreakBonus,
    val review: ReviewRules,
    val plagiarism: PlagiarismRules,
) {
    constructor(rules: ScoreRules) : this(
        rules.submitted, rules.excellent, rules.late, rules.missing, rules.leave,
        rules.escalation, rules.streakBonus, rules.review, rules.plagiarism,
    )

    fun applyTo(rules: ScoreRules): ScoreRules = rules.copy(
        submitted = submitted, excellent = excellent, late = late, missing = missing, leave = leave,
        escalation = escalation, streakBonus = streakBonus, review = review, plagiarism = plagiarism,
    )
}

@Serializable
internal data class HomeworkPreset(val name: String, val scoring: HomeworkScoring)

@Serializable
internal data class HomeworkPresetLibrary(
    val slots: Map<HomeworkIntensity, HomeworkPreset> = emptyMap(),
    val lastApplied: HomeworkIntensity? = null,
) {
    fun activeLevel(current: HomeworkScoring): HomeworkIntensity? =
        lastApplied?.takeIf { slots[it]?.scoring == current }
            ?: HomeworkIntensity.entries.firstOrNull { slots[it]?.scoring == current }

    fun move(from: HomeworkIntensity, to: HomeworkIntensity): HomeworkPresetLibrary {
        val preset = slots[from] ?: return this
        if (from == to) return this
        val displaced = slots[to]
        val reordered = slots.toMutableMap()
        reordered[to] = preset
        if (displaced == null) reordered.remove(from) else reordered[from] = displaced
        val active = when (lastApplied) {
            from -> to
            to -> from
            else -> lastApplied
        }
        return copy(slots = reordered, lastApplied = active)
    }
}

/** 预设保存在 Android 本机。实际使用的规则仍由 AppData 存储与同步。 */
internal class HomeworkPresetStore(context: Context, private val json: Json) {
    private val prefs = context.getSharedPreferences("homework_presets", Context.MODE_PRIVATE)
    private val library = MutableStateFlow(
        runCatching { prefs.getString("library", null)?.let { json.decodeFromString<HomeworkPresetLibrary>(it) } }
            .getOrNull() ?: HomeworkPresetLibrary(),
    )
    val state = library.asStateFlow()

    @Synchronized
    fun update(change: (HomeworkPresetLibrary) -> HomeworkPresetLibrary) {
        val next = change(library.value)
        if (next == library.value) return
        prefs.edit().putString("library", json.encodeToString(HomeworkPresetLibrary.serializer(), next)).apply()
        library.value = next
    }
}
