package com.deepshawn.hwcounter.ui.components

import com.deepshawn.hwcounter.ui.liquid.controlSelect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepshawn.hwcounter.ui.liquid.LgSlider
import com.deepshawn.hwcounter.ui.liquid.lg
import com.deepshawn.hwcounter.ui.liquid.liquidOn
import kotlin.math.roundToInt

/** 共用的刻度轨道，支持选档及本轮积分进度。 */
@Composable
internal fun IntensityTrack(
    fraction: Float,
    modifier: Modifier = Modifier,
    stops: Int = 0,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val liquid = liquidOn()
    val colors = MaterialTheme.colorScheme
    val track = if (liquid) lg().track else colors.surfaceContainerHighest
    val tick = colors.onSurfaceVariant
    Canvas(modifier.fillMaxWidth().height(if (liquid) 7.dp else 6.dp)) {
        val radius = CornerRadius(size.height / 2f)
        val rtl = layoutDirection == LayoutDirection.Rtl
        val progress = fraction.coerceIn(0f, 1f)
        val width = size.width * progress
        drawRoundRect(track, cornerRadius = radius)
        if (width > 0f) {
            drawRoundRect(color, Offset(if (rtl) size.width - width else 0f, 0f), Size(width, size.height), radius)
        }
        if (stops >= 2) {
            val tickRadius = 1.2.dp.toPx()
            repeat(stops) {
                val value = it / (stops - 1f)
                val x = (if (rtl) 1f - value else value) * size.width
                val ink = if (value <= progress && progress > 0f) Color.White else tick
                drawCircle(ink.copy(alpha = 0.68f), tickRadius, Offset(x.coerceIn(tickRadius, maxOf(tickRadius, size.width - tickRadius)), center.y))
            }
        }
    }
}

/** 六档均可点按，也可横向拖动。滑动由 Compose 处理，纵向手势交给页面。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IntensitySlider(
    title: String,
    stops: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onSelectionFinished: () -> Unit = {},
) {
    require(stops.size >= 2)
    val active = selected.coerceIn(stops.indices)
    val colors = MaterialTheme.colorScheme
    val liquid = liquidOn()
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val slot = maxWidth / stops.size
        Column {
            if (liquid) {
                LgSlider(
                    active.toFloat(), { onSelect(it.roundToInt().coerceIn(stops.indices)) },
                    valueRange = 0f..stops.lastIndex.toFloat(), steps = stops.size - 2,
                    label = title, valueLabel = stops[active], onFinished = onSelectionFinished,
                )
            } else {
                Slider(
                    value = active.toFloat(),
                    onValueChange = { onSelect(it.roundToInt().coerceIn(stops.indices)) },
                    modifier = Modifier.fillMaxWidth().semantics {
                        contentDescription = title
                        stateDescription = stops[active]
                    },
                    valueRange = 0f..stops.lastIndex.toFloat(),
                    steps = stops.size - 2,
                    onValueChangeFinished = onSelectionFinished,
                    interactionSource = interaction,
                    thumb = {
                        Box(Modifier.size(slot, 32.dp), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(14.dp, 23.dp).background(colors.primary, CircleShape)
                                .then(if (focused) Modifier.border(1.5.dp, colors.onSurface, CircleShape) else Modifier))
                        }
                    },
                    track = { IntensityTrack(it.value / stops.lastIndex, stops = stops.size, color = colors.primary) },
                )
            }
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                stops.forEachIndexed { index, label ->
                    val selectedStop = index == active
                    Box(
                        Modifier.weight(1f).heightIn(min = 38.dp).clip(CircleShape)
                            .controlSelect(selectedStop, role = Role.RadioButton) {
                                onSelect(index)
                                onSelectionFinished()
                            }.padding(horizontal = 2.dp, vertical = 3.dp),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Text(
                            label, fontSize = 11.sp, lineHeight = 13.sp, textAlign = TextAlign.Center,
                            color = if (selectedStop) colors.onSurface else colors.onSurfaceVariant,
                            fontWeight = if (selectedStop) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}
