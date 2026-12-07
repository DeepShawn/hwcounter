package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepshawn.hwcounter.ui.components.LocalBackdrop
import com.deepshawn.hwcounter.ui.theme.LocalUiPrefs
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class LgTab(val label: String, val icon: ImageVector? = null, val accent: Color? = null)

@Composable
internal fun LgTabBar(items: List<LgTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    LgSegments(items, selected, onSelect, modifier, height = 52.dp, tabBar = true)
}

@Composable
internal fun LgSegmentedControl(
    labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier,
    height: Dp = 32.dp, accents: List<Color> = emptyList(),
) = LgSegments(
    remember(labels, accents) { labels.mapIndexed { index, label -> LgTab(label, accent = accents.getOrNull(index)) } },
    selected, onSelect, modifier, height,
)

@Composable
internal fun LgIconSegments(items: List<LgTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) =
    LgSegments(items, selected, onSelect, modifier, 38.dp, showLabels = false)

/** 滑块、透镜和标签颜色跟随上游原生分段控件，手势只在横向拖动后接管。 */
@Composable
private fun LgSegments(
    items: List<LgTab>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier,
    height: Dp,
    tabBar: Boolean = false,
    showLabels: Boolean = true,
) {
    if (items.isEmpty()) return
    val c = lg()
    val prefs = LocalUiPrefs.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val count = items.size
    val current = selected.coerceIn(0, count - 1)
    val onChange by rememberUpdatedState(onSelect)
    val latest by rememberUpdatedState(current)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focus = remember(count) { List(count) { FocusRequester() } }
    var focused by remember { mutableStateOf<Int?>(null) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val target = drag ?: current.toFloat()
    val raised = drag != null || pressed
    val position = if (prefs.motion) {
        animateFloatAsState(target, if (drag == null) LgSprings.settle else LgSprings.drag, label = "LiquidUI selection")
    } else null
    val lift = if (prefs.motion) {
        animateFloatAsState(if (raised) 1f else 0f, if (raised) LgSprings.lift else LgSprings.lower, label = "LiquidUI lens lift")
    } else null

    val inset = if (tabBar) 4.dp else 0.dp
    val track = if (tabBar) c.field.copy(alpha = 1f) else if (c.dark) c.field else c.track.copy(alpha = 0.13f)
    val surface = if (tabBar) Modifier.liquidSurface(
        CircleShape, tint = track, backdrop = LocalBackdrop.current, elevated = true, depth = 15.dp,
    ) else Modifier.liquidSurface(CircleShape, tint = track)

    Box(
        modifier
            .heightIn(min = height)
            .selectableGroup()
            .then(if (count > 1) Modifier.pointerInput(count, rtl) {
                fun index(x: Float): Float {
                    val width = (size.width - 2 * inset.toPx()).coerceAtLeast(1f)
                    val slot = (x - inset.toPx()) / (width / count) - 0.5f
                    return (if (rtl) count - 1 - slot else slot).coerceIn(0f, count - 1f)
                }
                detectHorizontalDragGestures(
                    onDragStart = { drag = index(it.x) },
                    onHorizontalDrag = { change, _ -> drag = index(change.position.x) },
                    onDragCancel = { drag = null },
                    onDragEnd = {
                        val next = drag?.roundToInt()
                        drag = null
                        if (next != null && next != latest) onChange(next)
                    },
                )
            } else Modifier),
    ) {
        Box(Modifier.matchParentSize().then(surface))
        Canvas(Modifier.matchParentSize()) {
            val left = inset.toPx()
            val slot = (size.width - 2 * left) / count
            val choice = (position?.value ?: target).coerceIn(0f, count - 1f)
            val displayed = if (rtl) count - 1 - choice else choice
            val amount = if (prefs.lowPerf) 0f else (lift?.value ?: if (raised) 1f else 0f).coerceIn(0f, 1f)
            val lighten = (amount / 0.6f).coerceIn(0f, 1f)
            val gap = if (tabBar) 0f else 2.dp.toPx()
            val thumb = Size((slot - 2 * gap).coerceAtLeast(0f), (size.height - 2 * (left + gap)).coerceAtLeast(0f))
            val origin = Offset(left + slot * displayed + gap, left + gap)
            val rest = if (tabBar) c.tabThumb else items[current].accent?.copy(alpha = 0.25f)
                ?.compositeOver(c.restingThumb) ?: c.restingThumb
            drawRoundRect(rest.copy(alpha = rest.alpha * (1f - lighten)), origin, thumb, CornerRadius(thumb.height / 2))
            if (lighten > 0f) {
                val expandX = 12.dp.toPx() * amount
                val expandY = 8.dp.toPx() * amount
                val topLeft = origin - Offset(expandX, expandY)
                val raisedSize = Size(thumb.width + 2 * expandX, thumb.height + 2 * expandY)
                val rim = CornerRadius(raisedSize.height / 2)
                drawRoundRect(if (c.dark) Color.White.copy(alpha = 0.055f * lighten) else c.clear.copy(alpha = c.clear.alpha * lighten), topLeft, raisedSize, rim)
                drawRoundRect(Color.White.copy(alpha = (if (c.dark) 0.25f else 0.50f) * lighten), topLeft, raisedSize, rim, style = Stroke(1.dp.toPx()))
            }
        }
        Row(Modifier.padding(inset)) {
            items.forEachIndexed { i, item ->
                val amount = if (prefs.lowPerf) 0f else (lift?.value ?: if (raised) 1f else 0f).coerceIn(0f, 1f)
                val underLens = (1f - abs((position?.value ?: target) - i)).coerceIn(0f, 1f)
                val emphasis = lerp(if (i == current) 1f else 0f, underLens, (amount / 0.6f).coerceIn(0f, 1f))
                val foreground = if (tabBar) lerp(c.foreground, c.ink, emphasis) else c.foreground
                Column(
                    Modifier.weight(1f).heightIn(min = height - inset * 2)
                        .focusRequester(focus[i])
                        .onFocusChanged { if (it.isFocused) focused = i else if (focused == i) focused = null }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            val next = when (event.key) {
                                Key.DirectionLeft -> i + if (rtl) 1 else -1
                                Key.DirectionRight -> i + if (rtl) -1 else 1
                                Key.MoveHome -> 0
                                Key.MoveEnd -> count - 1
                                else -> return@onPreviewKeyEvent false
                            }.coerceIn(0, count - 1)
                            if (next != i) focus[next].requestFocus()
                            if (next != latest) onChange(next)
                            true
                        }
                        .selectable(i == current, interactionSource = interaction, indication = null, role = Role.Tab) {
                            if (i != latest) onChange(i)
                        }
                        .then(if (focused == i) Modifier.border(1.5.dp, c.fill, CircleShape) else Modifier)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    item.icon?.let { Icon(it, contentDescription = item.label.takeUnless { showLabels }, modifier = Modifier.size(if (tabBar) 24.dp else 20.dp), tint = foreground) }
                    if (showLabels) Text(
                        item.label,
                        color = foreground,
                        fontSize = if (tabBar) 10.sp else 13.sp,
                        fontWeight = if (i == current || tabBar) FontWeight.Medium else FontWeight.Normal,
                        maxLines = if (tabBar) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun lerp(from: Float, to: Float, t: Float): Float = from + (to - from) * t
