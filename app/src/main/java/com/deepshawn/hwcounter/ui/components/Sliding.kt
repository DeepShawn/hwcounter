package com.deepshawn.hwcounter.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * 页面左右滑动切换选项卡：横向滑动超过 72dp 且明显比纵向多时，切到上一项 / 下一项。
 * 只是旁观手势、不拦截：图表、热力图等自己能横向滚动的内容先处理，它们处理过的手势不会触发切换。
 */
@Composable
fun Modifier.swipeToSwitch(count: Int, selected: Int, onSelect: (Int) -> Unit): Modifier {
    val select by rememberUpdatedState(onSelect)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    if (count < 2) return this
    return pointerInput(count, selected, rtl) {
        val threshold = 72.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            var childScrolled = false
            var dx = 0f; var dy = 0f
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Final)
                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                dx = ch.position.x - down.position.x; dy = ch.position.y - down.position.y
                // 横向为主的手势被消耗了 = 里面有能横向滚动的内容在处理
                if (ch.isConsumed && abs(dx) > abs(dy)) childScrolled = true
                if (!ch.pressed) break
            }
            if (!childScrolled && abs(dx) > threshold && abs(dx) > abs(dy) * 2) {
                val next = if ((dx < 0) != rtl) selected + 1 else selected - 1
                if (next in 0 until count) select(next)
            }
        }
    }
}
