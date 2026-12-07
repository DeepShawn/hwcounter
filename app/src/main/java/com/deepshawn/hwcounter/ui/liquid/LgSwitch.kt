package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.deepshawn.hwcounter.ui.theme.LocalUiPrefs

private const val SwitchScale = 26f / 67f
private const val SwitchTravel = 57.9f * SwitchScale

/** Android 原生开关的 62×26 轨道、浮起透镜及回弹。 */
@Composable
internal fun LgSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    embedded: Boolean = false,
    interaction: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val c = lg()
    val prefs = LocalUiPrefs.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val travel = with(LocalDensity.current) { SwitchTravel.dp.toPx() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val latestChecked by rememberUpdatedState(checked)
    val change by rememberUpdatedState(onCheckedChange)
    val checkedPosition = if (checked) 1f else 0f
    var dragPosition by remember { mutableStateOf<Float?>(null) }
    val liftTarget = if (pressed || dragPosition != null) 1f else 0f
    val lift = if (prefs.motion) animateFloatAsState(liftTarget, LgSprings.switchLift, label = "LiquidUI switch lift") else null
    val position = if (prefs.motion) animateFloatAsState(checkedPosition, LgSprings.switchMove, label = "LiquidUI switch position") else null

    Box(
        modifier
            .defaultMinSize(minHeight = if (embedded) 26.dp else 48.dp)
            .then(if (onCheckedChange != null && !embedded) {
                Modifier.toggleable(checked, interaction, indication = null, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            } else Modifier)
            .then(if (enabled && onCheckedChange != null) Modifier.pointerInput(travel, rtl) {
                try {
                    detectHorizontalDragGestures(
                        onDragStart = { dragPosition = if (latestChecked) 1f else 0f },
                        onHorizontalDrag = { _, delta ->
                            val movement = if (rtl) -delta else delta
                            dragPosition = ((dragPosition ?: 0f) + movement / travel).coerceIn(0f, 1f)
                        },
                        onDragCancel = { dragPosition = null },
                        onDragEnd = {
                            val next = (dragPosition ?: 0f) >= 0.5f
                            dragPosition = null
                            if (next != latestChecked) change?.invoke(next)
                        },
                    )
                } finally {
                    dragPosition = null
                }
            } else Modifier)
            .alpha(if (enabled) 1f else 0.4f),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(62.dp, 26.dp)) {
            val current = dragPosition ?: position?.value ?: checkedPosition
            val fraction = current.coerceIn(0f, 1f)
            val raised = if (prefs.lowPerf) 0f else (lift?.value ?: liftTarget).coerceIn(0f, 1f)
            val radius = CornerRadius(size.height / 2)
            drawRoundRect(c.track, cornerRadius = radius)
            drawRoundRect(c.on.copy(alpha = fraction), cornerRadius = radius)
            if (focused) drawRoundRect(c.fill, cornerRadius = radius, style = Stroke(1.5.dp.toPx()))

            val scale = 0.65f + 0.35f * raised
            val width = (146f * SwitchScale * scale).dp.toPx()
            val height = (92f * SwitchScale * scale).dp.toPx()
            val center = (19.8f + SwitchTravel * fraction).dp.toPx().let { if (rtl) size.width - it else it }
            val topLeft = Offset(center - width / 2, (size.height - height) / 2)
            val thumb = Size(width, height)
            val pill = CornerRadius(height / 2)
            if (!prefs.lowPerf) drawRoundRect(Color.Black.copy(alpha = 0.14f), topLeft + Offset(0f, 3.dp.toPx()), thumb, pill)
            val tint = if (prefs.glassOn) 1f - 0.92f * raised else 1f
            drawRoundRect(Color.White.copy(alpha = tint), topLeft, thumb, pill)
            drawRoundRect(Color.White.copy(alpha = 0.64f), topLeft, thumb, pill, style = Stroke(0.8.dp.toPx()))
        }
    }
}
