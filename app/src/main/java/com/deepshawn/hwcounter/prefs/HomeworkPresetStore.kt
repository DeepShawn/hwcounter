package com.deepshawn.hwcounter.prefs

import android.content.Context
import com.deepshawn.hwcounter.data.HomeworkPresetLibrary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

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
