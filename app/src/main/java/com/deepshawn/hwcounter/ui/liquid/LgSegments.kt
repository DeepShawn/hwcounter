package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepshawn.hwcounter.ui.components.LocalBackdrop
import com.deepshawn.hwcounter.ui.components.glass
import com.deepshawn.hwcounter.ui.components.glassActive
import com.deepshawn.hwcounter.ui.components.glassPanel
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** 标签栏的一项（选中时同一个图标换成强调色） */
class LgTab(val label: String, val icon: ImageVector? = null)

// segments.tsx：浮起到一半（UNDER）以后，浅色页面上的透镜沉到标签下面、填色才出来
private const val UNDER = 0.5f

/**
 * LiquidUI 的标签栏（TabBar）：玻璃底，选中项的选区在各项之间弹簧滑动；按住时选区浮起成放大的透镜，
 * 透过它的标签是强调色；按住左右拖动，透镜跟着手指，松手选中透镜所在的一项。
 */
@Composable
fun LgTabBar(items: List<LgTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    LgSegments(tabBar = true, items = items, selected = selected, onSelect = onSelect, modifier = modifier, height = if (items.any { it.icon != null }) 52.dp else 32.dp)
}

/**
 * LiquidUI 的分段选择（SegmentedControl）：轨道上一个白色滑块，按住时滑块淡去、浮起一枚透镜，
 * 拖动跟手、松手吸附。[height] 为 28（sm）、32（md）或 40（lg）。
 */
@Composable
fun LgSegmentedControl(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, height: Dp = 32.dp) {
    LgSegments(tabBar = false, items = remember(labels) { labels.map { LgTab(it) } }, selected = selected, onSelect = onSelect, modifier = modifier, height = height)
}

@Composable
private fun LgSegments(tabBar: Boolean, items: List<LgTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier, height: Dp) {
    val c = lg()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val n = items.size.coerceAtLeast(1)
    val icons = tabBar && items.any { it.icon != null }
    // 尺寸（styles.css）：标签栏 --lg-tab-inset 4、选区不缩进；分段选择没有内边距、滑块缩进 2
    val inset = if (tabBar) 4.dp else 0.dp
    val thumbInset = if (tabBar) 0.dp else 2.dp
    val growX = if (tabBar && !icons) 27.dp else 24.dp
    val growY = if (tabBar && !icons) 20.dp else 16.dp
    val outer = height + inset * 2
    val shape = RoundedCornerShape(outer / 2)
    val insetPx = with(density) { inset.toPx() }
    val thumbInsetPx = with(density) { thumbInset.toPx() }

    var width by remember { mutableIntStateOf(0) }
    val slot = if (width > 0) (width - 2 * insetPx) / n else 0f
    val x = remember { Animatable(0f) }
    val lift = remember { Animatable(0f) }
    var gesture by remember { mutableStateOf(false) }
    var lifted by remember { mutableStateOf(false) }
    var lightX by remember { mutableFloatStateOf(0f) }
    var shown by remember { mutableStateOf(false) }
    val active by rememberUpdatedState(selected)
    val select by rememberUpdatedState(onSelect)
    val slotNow by rememberUpdatedState(slot)

    fun move(target: Float, up: Boolean, instant: Boolean = false) {
        val (sk, sd) = if (gesture) LgSprings.dragX else LgSprings.restX
        val (lk, ld) = if (gesture) LgSprings.dragLift else LgSprings.restLift
        scope.launch { if (instant) x.snapTo(target) else x.animateTo(target, lgSpring(sk, sd)) }
        scope.launch { if (instant) lift.snapTo(if (up) 1f else 0f) else lift.animateTo(if (up) 1f else 0f, lgSpring(lk, ld)) }
    }

    fun settle(instant: Boolean = false) {
        if (gesture) return
        val s = slotNow
        if (active >= 0 && s > 0f) {
            move(active * s, false, instant || !shown)
            shown = true
        }
    }
    LaunchedEffect(selected, slot) { settle(instant = !shown) }

    // 选区（标签栏的选中块 / 分段选择的滑块 / 透镜）现在的位置和大小
    fun selection(): RoundRect {
        val w = slot - 2 * thumbInsetPx
        val h = with(density) { height.toPx() } - 2 * thumbInsetPx
        val l = lift.value
        val sx = 1f + with(density) { growX.toPx() } / w.coerceAtLeast(1f) * l
        val sy = 1f + with(density) { growY.toPx() } / h.coerceAtLeast(1f) * l
        val cx = insetPx + thumbInsetPx + x.value + w / 2
        val cy = insetPx + thumbInsetPx + h / 2
        val hw = w * sx / 2; val hh = h * sy / 2
        val r = (h / 2) * sy.coerceAtMost(sx)
        return RoundRect(cx - hw, cy - hh, cx + hw, cy + hh, CornerRadius(r, r))
    }

    val thumbAlpha by animateFloatAsState(if (lifted) 0f else 1f, tween(if (lifted) 100 else 140), label = "thumb")
    val wellAlpha by animateFloatAsState(if (lifted) 0f else 1f, tween(if (lifted) 100 else 140), label = "well")
    val glow by animateFloatAsState(if (lifted) 1f else 0f, tween(if (lifted) 120 else 160), label = "glow")

    val glassOn = glassActive() || (tabBar && LocalBackdrop.current != null)
    Box(
        modifier
            .fillMaxWidth()
            .height(outer)
            .onSizeChanged { width = it.width }
            .then(
                when {
                    tabBar -> Modifier.glass(shape = shape, tint = if (c.light) Color(0xFFFCFCFC) else Color(0xFF6E6E6E), refraction = 18.dp)
                    glassOn -> Modifier.glassPanel(shape, tint = if (c.light) Color(0xFFFCFCFC) else Color(0xFF6E6E6E), refraction = 6.dp)
                    else -> Modifier.clip(shape).background(c.fieldGlass)
                },
            )
            .then(if (!tabBar) Modifier.background(c.segmentTrack, shape) else Modifier)
            .border(0.5.dp, c.fieldOutline, shape)
            .pointerInput(n) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val s = slotNow
                    if (s <= 0f) return@awaitEachGesture
                    val at = down.uptimeMillis
                    val anchor = ((down.position.x - insetPx) / s).toInt().coerceIn(0, n - 1) * s
                    var moved = false
                    var held = false
                    gesture = true; lifted = true; lightX = down.position.x
                    move(anchor, true, instant = !shown)
                    shown = true
                    fun release() { gesture = false; lifted = false }
                    var pos = anchor
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id }
                        if (ch == null) { release(); settle(); return@awaitEachGesture }
                        val dx = ch.position.x - down.position.x
                        val dy = ch.position.y - down.position.y
                        if (!ch.pressed) {
                            val index = (pos / s).roundToInt().coerceIn(0, n - 1)
                            // 拖动：松手在哪里都算；点按：要在栏上（上下各放宽 24）
                            val near = ch.position.y >= -24.dp.toPx() && ch.position.y <= size.height + 24.dp.toPx()
                            release()
                            if (moved || near) {
                                ch.consume()
                                select(index)
                                // 等外面换好选中项再落位（外面不同意就回到原来的一项）
                                scope.launch { withFrameNanos { }; settle() }
                            } else settle()
                            return@awaitEachGesture
                        }
                        held = held || moved || ch.uptimeMillis - at >= HOLD_MS
                        // 快速的竖向滑动交给页面滚动
                        if (!moved && !held && abs(dy) > 10.dp.toPx() && abs(dy) > abs(dx)) { release(); settle(); return@awaitEachGesture }
                        if (!moved && abs(dx) > 6.dp.toPx()) moved = true
                        if (moved) {
                            pos = (anchor + dx).coerceIn(0f, s * (n - 1))
                            move(pos, true)
                        }
                        lightX = ch.position.x
                        if (moved || held) ch.consume()
                        // 页面滚动拿走了这次触摸：放手
                        else if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.id == down.id && it.isConsumed }) { release(); settle(); return@awaitEachGesture }
                    }
                }
            },
    ) {
        // 玻璃上跟着手指的柔光（.lg-tab-bar-glass::before）
        Canvas(Modifier.matchParentSize()) {
            if (glow > 0f) drawRect(
                Brush.radialGradient(
                    0f to Color.White.copy(alpha = 0.09f * glow), 0.6f to Color.White.copy(alpha = 0.045f * glow), 1f to Color.Transparent,
                    center = Offset(lightX, size.height / 2), radius = 260.dp.toPx(),
                ),
            )
            if (width <= 0 || active < 0) return@Canvas
            val sel = selection()
            val l = unit(lift.value)
            if (!tabBar) {
                // 分段选择的白色滑块
                if (thumbAlpha > 0f) drawRoundRect(c.segmentThumb.copy(alpha = c.segmentThumb.alpha * thumbAlpha), Offset(sel.left, sel.top), Size(sel.width, sel.height), CornerRadius(sel.topLeftCornerRadius.x))
                // 浅色页面：浮起的透镜在标签下面
                if (c.light && lifted) lensBody(c, sel, l, tabBar = false, fill = c.segmentLens)
            } else {
                // 标签栏：深色页面选中项下面的“井”（--lg-tab-well），浮起时淡去
                if (wellAlpha > 0f && c.tabWell.alpha > 0f) drawRoundRect(c.tabWell.copy(alpha = c.tabWell.alpha * wellAlpha), Offset(sel.left, sel.top), Size(sel.width, sel.height), CornerRadius(sel.topLeftCornerRadius.x))
                // 浅色页面浮起过半：透镜沉到标签下面，填色随浮起出现
                if (c.light && l > UNDER) lensBody(c, sel, l, tabBar = true, fill = c.lens.copy(alpha = c.lens.alpha * unit((l - UNDER) / (1 - UNDER))))
            }
        }
        // 标签：一行是普通颜色，一行是强调色（只在选区 / 透镜里看得到）
        val base = if (!tabBar) c.segmentLabel else if (icons) c.foreground else c.muted
        val accent = if (!tabBar) c.segmentLabel else c.tabSelected
        LabelRow(items, base, selected, tabBar, icons, inset, height, select)
        if (tabBar) Box(
            Modifier.matchParentSize().drawWithContent {
                if (width <= 0 || active < 0) return@drawWithContent
                val sel = selection()
                clipPath(Path().apply { addRoundRect(sel) }) { this@drawWithContent.drawContent() }
            },
        ) { LabelRow(items, accent, selected, tabBar, icons, inset, height, null) }
        // 透镜（在标签上面）：浅色页的灰色选中块、深色页浮起后的玻璃、阴影和亮边
        Canvas(Modifier.matchParentSize()) {
            if (width <= 0 || active < 0) return@Canvas
            val sel = selection()
            val l = unit(lift.value)
            if (tabBar) {
                // 浅色页：选中块的灰（--lg-tab-selection）盖在标签上，浮起到一半时淡完
                val rest = if (c.light) unit(1f - l / UNDER) else (1f - l)
                if (c.tabSelection.alpha > 0f && rest > 0f) drawRoundRect(c.tabSelection.copy(alpha = c.tabSelection.alpha * rest), Offset(sel.left, sel.top), Size(sel.width, sel.height), CornerRadius(sel.topLeftCornerRadius.x))
                if (!c.light && lifted) lensBody(c, sel, l, tabBar = true, fill = c.lens)
                if (c.light && l > 0.01f && l <= UNDER) lensRim(sel, l)
            } else if (!c.light && lifted) lensBody(c, sel, l, tabBar = false, fill = c.segmentLens)
        }
    }
}

/** 浮起的透镜：iOS 的阴影（0 7px 11px，随浮起出现）、淡淡的填色、亮边和按下时的柔光 */
private fun DrawScope.lensBody(c: LgColors, sel: RoundRect, lift: Float, tabBar: Boolean, fill: Color) {
    val px = 1.dp.toPx()
    val sy = 1f
    if (c.lensDrop.alpha > 0f && lift > 0f) drawIntoCanvas { canvas ->
        val paint = androidx.compose.ui.graphics.Paint().asFrameworkPaint().apply {
            isAntiAlias = true
            color = android.graphics.Color.TRANSPARENT
            setShadowLayer(5.5f * px / sy, 0f, 7f * px / sy, c.lensDrop.copy(alpha = c.lensDrop.alpha * lift).toArgb())
        }
        canvas.nativeCanvas.drawRoundRect(sel.left, sel.top, sel.right, sel.bottom, sel.topLeftCornerRadius.x, sel.topLeftCornerRadius.y, paint.apply { color = Color.White.copy(alpha = 0.01f).toArgb() })
    }
    if (fill.alpha > 0f) drawRoundRect(fill, Offset(sel.left, sel.top), Size(sel.width, sel.height), CornerRadius(sel.topLeftCornerRadius.x))
    // 按住时透镜里的柔光（.lg-tab-lens[data-pressed]::after，0.2）
    drawRoundRect(
        Brush.radialGradient(listOf(Color.White.copy(alpha = 0.04f * lift), Color.Transparent), center = sel.center, radius = sel.width.coerceAtLeast(1f)),
        Offset(sel.left, sel.top), Size(sel.width, sel.height), CornerRadius(sel.topLeftCornerRadius.x),
    )
    lensRim(sel, lift, bright = c.light)
}

/** 透镜的亮边：上下沿最亮（--lg-rim-lit: along），随浮起出现 */
private fun DrawScope.lensRim(sel: RoundRect, lift: Float, bright: Boolean = false) {
    if (lift <= 0.01f) return
    val px = 1.dp.toPx()
    val a = (if (bright) 0.9f else 0.55f) * lift
    drawRoundRect(
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = a), 0.3f to Color.White.copy(alpha = a * 0.25f), 0.7f to Color.White.copy(alpha = a * 0.25f), 1f to Color.White.copy(alpha = a * 0.8f),
            startY = sel.top, endY = sel.bottom,
        ),
        Offset(sel.left + 0.5f * px, sel.top + 0.5f * px), Size(sel.width - px, sel.height - px), CornerRadius(sel.topLeftCornerRadius.x),
        style = Stroke(1.2f * px),
    )
}

private val RoundRect.center get() = Offset((left + right) / 2, (top + bottom) / 2)

@Composable
private fun LabelRow(items: List<LgTab>, color: Color, selected: Int, tabBar: Boolean, icons: Boolean, inset: Dp, height: Dp, onSelect: ((Int) -> Unit)?) {
    Row(Modifier.fillMaxWidth().height(height + inset * 2).padding(inset)) {
        items.forEachIndexed { i, t ->
            val sel = i == selected
            Box(
                Modifier.weight(1f).fillMaxHeight().then(
                    if (onSelect != null) Modifier.semantics(mergeDescendants = true) {
                        role = if (tabBar) Role.Tab else Role.RadioButton
                        this.selected = sel
                        onClick(t.label) { onSelect(i); true }
                    } else Modifier,
                ),
                contentAlignment = Alignment.Center,
            ) {
                if (icons) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    t.icon?.let { Icon(it, null, tint = color, modifier = Modifier.size(26.dp)) }
                    Spacer(Modifier.height(1.dp))
                    androidx.compose.material3.Text(t.label, color = color, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                } else androidx.compose.material3.Text(
                    t.label, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontSize = if (tabBar) 14.sp else 13.sp,
                    fontWeight = if (!tabBar && sel) FontWeight.Medium else FontWeight.Normal,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}
