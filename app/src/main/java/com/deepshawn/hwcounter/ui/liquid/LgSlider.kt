package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.deepshawn.hwcounter.ui.theme.LocalUiPrefs
import kotlin.math.roundToInt

private val ThumbWidth = 36.dp

internal fun snapSliderValue(value: Float, range: ClosedFloatingPointRange<Float>, steps: Int): Float {
    val span = range.endInclusive - range.start
    val clamped = value.coerceIn(range.start, range.endInclusive)
    if (steps < 1 || span == 0f) return clamped
    val intervals = steps + 1
    val index = ((clamped - range.start) / span * intervals).roundToInt()
    return range.start + span * index / intervals
}

/** LiquidUI's 36 × 24 lens, 6 dp rail and elastic lift. Vertical motion belongs to the parent list. */
@Composable
internal fun LgSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    label: String? = null,
    valueLabel: String? = null,
    onFinished: () -> Unit = {},
) {
    val c = lg()
    val prefs = LocalUiPrefs.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val selected = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val span = valueRange.endInclusive - valueRange.start
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val current by rememberUpdatedState(selected)
    val change by rememberUpdatedState(onValueChange)
    val finish by rememberUpdatedState(onFinished)
    var held by remember { mutableStateOf(false) }
    val lift = if (prefs.motion) {
        animateFloatAsState(if (held) 1f else 0f, LgSprings.sliderLift, label = "LiquidUI slider lift")
    } else null
    fun choose(next: Float): Boolean {
        val accepted = snapSliderValue(next, valueRange, steps)
        if (accepted == current) return false
        change(accepted)
        return true
    }

    Canvas(
        modifier.fillMaxWidth().heightIn(min = 48.dp)
            .semantics {
                if (label != null) contentDescription = label
                if (valueLabel != null) stateDescription = valueLabel
                progressBarRangeInfo = ProgressBarRangeInfo(selected, valueRange, steps)
                setProgress { requested ->
                    if (choose(requested)) { finish(); true } else false
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || span == 0f) return@onPreviewKeyEvent false
                val step = span / if (steps > 0) steps + 1 else 20
                val direction = if (rtl) -1 else 1
                val target = when (event.key) {
                    Key.DirectionLeft -> current - direction * step
                    Key.DirectionRight -> current + direction * step
                    Key.DirectionUp -> current + step
                    Key.DirectionDown -> current - step
                    Key.MoveHome -> valueRange.start
                    Key.MoveEnd -> valueRange.endInclusive
                    else -> return@onPreviewKeyEvent false
                }
                if (choose(target)) finish()
                true
            }
            .focusable(enabled = span > 0f, interactionSource = interaction)
            .pointerInput(valueRange, steps, rtl) {
                if (span == 0f) return@pointerInput
                try {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        held = true
                        fun fromTouch(x: Float): Float {
                            val inset = minOf(ThumbWidth.toPx() / 2, size.width / 2f)
                            val fraction = ((x - inset) / (size.width - 2 * inset).coerceAtLeast(1f)).coerceIn(0f, 1f)
                            return valueRange.start + span * (if (rtl) 1f - fraction else fraction)
                        }
                        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { pointer, _ -> pointer.consume() }
                        if (drag == null) {
                            val up = currentEvent.changes.firstOrNull { it.id == down.id }
                            if (up != null && !up.pressed && !up.isConsumed) {
                                up.consume()
                                choose(fromTouch(up.position.x))
                                finish()
                            }
                        } else {
                            choose(fromTouch(drag.position.x))
                            val released = horizontalDrag(drag.id) { pointer ->
                                choose(fromTouch(pointer.position.x))
                                pointer.consume()
                            }
                            if (released) finish()
                        }
                        held = false
                    }
                } finally {
                    held = false
                }
            },
    ) {
        val amount = (lift?.value ?: if (held && !prefs.lowPerf) 1f else 0f).coerceIn(0f, 1f)
        val fraction = if (span > 0f) (selected - valueRange.start) / span else 0f
        val thumbWidth = ThumbWidth.toPx().coerceAtMost(size.width)
        val inset = thumbWidth / 2f
        val trackHeight = 6.dp.toPx()
        val corner = CornerRadius(trackHeight / 2f)
        val top = center.y - trackHeight / 2f
        val progress = inset + (size.width - thumbWidth) * fraction
        val x = if (rtl) size.width - progress else progress
        drawRoundRect(c.highlight, Offset(0f, top), Size(size.width, trackHeight), corner)
        drawRoundRect(c.fill, Offset(if (rtl) size.width - progress else 0f, top), Size(progress, trackHeight), corner)
        for (index in 1..steps) {
            val stop = index / (steps + 1f)
            val position = inset + (size.width - thumbWidth) * stop
            drawCircle(if (stop <= fraction) Color.White.copy(alpha = 0.75f) else c.quiet, 1.15.dp.toPx(),
                Offset(if (rtl) size.width - position else position, center.y))
        }
        val growth = 1f + amount * (2f / 3f)
        val window = Size(thumbWidth * growth, 24.dp.toPx() * growth)
        val thumb = Offset(x - window.width / 2, center.y - window.height / 2)
        val radius = CornerRadius(window.height / 2f)
        if (!prefs.lowPerf) drawRoundRect(Color.Black.copy(alpha = 0.11f), thumb + Offset(0f, 3.6.dp.toPx()), window, radius)
        drawRoundRect(Color.White.copy(alpha = 1f - amount * if (prefs.glassOn) 0.64f else 0.17f), thumb, window, radius)
        drawRoundRect(if (focused) c.fill else c.edge, thumb, window, radius, style = Stroke(if (focused) 2.dp.toPx() else 0.75.dp.toPx()))
    }
}
