package com.deepshawn.hwcounter.ui.components

import com.deepshawn.hwcounter.ui.liquid.controlClick
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepshawn.hwcounter.ui.liquid.LgSprings
import com.deepshawn.hwcounter.ui.liquid.lg
import com.deepshawn.hwcounter.ui.liquid.liquidOn
import com.deepshawn.hwcounter.ui.liquid.liquidSurface
import com.deepshawn.hwcounter.ui.theme.LocalExtra
import com.deepshawn.hwcounter.ui.theme.LocalUiPrefs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/*
 * 强度选择器：照“思考强度选择器”的样子做——居中的档位名和副标题、左右两颗小按钮、
 * 24dp 高的圆角轨道上有刻度点，黑色（深色模式白色）填充跟着 28dp 的白色圆钮走，松手吸附到最近一档；
 * 最高一档（Ultra）标题变紫，填充换成从右向左扫入的蓝紫渐变，里面有缓慢流动的光带和闪烁的光点。
 */

private class EffortColors(
    val track: Color, val dot: Color, val fill: Color, val text: Color, val sub: Color,
    val icon: Color, val hover: Color, val ultra: Color, val thumbShadow: Color,
)

private fun effortColors(dark: Boolean) = if (dark) EffortColors(
    track = Color(0xFF383838), dot = Color(0xFF8C8C8C), fill = Color.White, text = Color(0xFFF2F2F2), sub = Color(0xFFB3B3B3),
    icon = Color(0xFF9A9A9A), hover = Color.White.copy(alpha = 0.06f), ultra = Color(0xFF9A6BFF), thumbShadow = Color.Black.copy(alpha = 0.35f),
) else EffortColors(
    track = Color(0xFFE9E9E9), dot = Color(0xFFA3A3A3), fill = Color.Black, text = Color(0xFF0D0D0D), sub = Color(0xFF6B6B6B),
    icon = Color(0xFF8A8A8A), hover = Color.Black.copy(alpha = 0.05f), ultra = Color(0xFF8A4CF6), thumbShadow = Color.Black.copy(alpha = 0.22f),
)

private val ULTRA_GRADIENT = listOf(
    0f to Color(0xFF2346D8), 0.22f to Color(0xFF4F55EE), 0.45f to Color(0xFF8A63F6),
    0.58f to Color(0xFFAD86FF), 0.78f to Color(0xFF8C5DF5), 1f to Color(0xFF6A49EC),
)
private fun c(r: Int, g: Int, b: Int, a: Float) = Color(r / 255f, g / 255f, b / 255f, a)
private val BAND = listOf(
    0f to c(150, 120, 255, 0f), 70f / 280f to c(185, 150, 255, 0.55f), 150f / 280f to c(120, 90, 255, 0f),
    210f / 280f to c(60, 90, 255, 0.35f), 1f to c(150, 120, 255, 0f),
)
private val SNAP = CubicBezierEasing(0.25f, 0.9f, 0.3f, 1.15f)
private val SWEEP = CubicBezierEasing(0.3f, 0.7f, 0.2f, 1f)

private const val THUMB = 28f
private const val OVER = 2f

private class Spark(var x: Float, var y: Float, var r: Float, var a: Float, var soft: Boolean, var ph: Float, var tw: Float)

private fun seed(s: Spark, x: Float, h: Float): Spark {
    s.x = x; s.y = Random.nextFloat() * h
    s.soft = Random.nextFloat() < 0.22f
    s.r = if (s.soft) 1.15f + Random.nextFloat() * 0.3f else 0.6f + Random.nextFloat() * 0.45f
    s.a = if (s.soft) 0.6f + Random.nextFloat() * 0.25f else 0.55f + Random.nextFloat() * 0.45f
    s.ph = Random.nextFloat() * 2f * PI.toFloat()
    s.tw = 0.8f + Random.nextFloat() * 1.6f
    return s
}

private fun strokeIcon(name: String, vararg paths: String, width: Float) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
    paths.forEach {
        addPath(
            PathParser().parsePathString(it).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        )
    }
}.build()

private val ResetIcon = strokeIcon("reset", "M3.5 12a8.5 8.5 0 1 0 2.6-6.1", "M3.5 3.5v4.5H8", width = 1.8f)
private val ChevronIcon = strokeIcon("chevron", "m9 5 7 7-7 7", width = 2.4f)

/**
 * @param title 无障碍名称（读屏时的“滑块名”）
 * @param subtitle 档位名下面的一行小字；[onSubtitle] 不为空时可点，后面带一个 ›
 * @param ultraNote 刚拖到最高一档时，副标题临时换成这句话（1.6 秒后换回）
 * @param onReset 右上角 ↺ 按钮；为空时不显示
 * @param onTick 拖动中每跨过一档调用一次（轻震）
 */
@Composable
internal fun EffortPicker(
    title: String,
    stops: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onSubtitle: (() -> Unit)? = null,
    ultraNote: String? = null,
    onReset: (() -> Unit)? = null,
    onTick: () -> Unit = {},
) {
    require(stops.size >= 2)
    val last = stops.lastIndex
    val native = liquidOn()
    val glass = lg()
    val colors = if (native) EffortColors(
        glass.highlight, glass.muted, glass.fill, glass.text, glass.quiet, glass.text, glass.highlight,
        Color(if (glass.dark) 0xFFA98AFF else 0xFF6A42D6), Color.Black.copy(alpha = .20f),
    ) else effortColors(LocalExtra.current.isDark)
    val prefs = LocalUiPrefs.current
    val motion = prefs.motion && !prefs.lowPerf
    val scope = rememberCoroutineScope()
    val active = selected.coerceIn(0, last)
    val current by rememberUpdatedState(active)
    val tick by rememberUpdatedState(onTick)
    val select by rememberUpdatedState(onSelect)

    // 圆钮位置以“档”为单位（0..last），拖动时跟手，松手吸附
    val pos = remember { Animatable(active.toFloat()) }
    var shown by remember { mutableIntStateOf(active) }
    var dragging by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }

    fun show(i: Int) {
        if (i != shown) { shown = i; tick() }
    }
    fun snap(i: Int) {
        scope.launch {
            if (motion) pos.animateTo(i.toFloat(), if (native) LgSprings.settle else tween(260, easing = SNAP))
            else pos.snapTo(i.toFloat())
        }
    }
    fun commit(i: Int) {
        val v = i.coerceIn(0, last)
        show(v); snap(v)
        if (v != current) select(v)
    }
    LaunchedEffect(active) {
        if (!dragging) { shown = active; snap(active) }
    }

    val ultra = shown == last
    // 副标题：刚到最高一档时临时显示提醒
    var note by remember { mutableStateOf<String?>(null) }
    var prevShown by remember { mutableIntStateOf(shown) }
    LaunchedEffect(shown) {
        val before = prevShown
        prevShown = shown
        if (ultra && before != last && ultraNote != null) {
            note = ultraNote; delay(1600); note = null
        } else note = null
    }

    Column(modifier.fillMaxWidth()) {
        // ---------- 头部：左边占位、居中标题 + 副标题、右边 ↺ ----------
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Spacer(Modifier.size(30.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                val titleColor by animateColorAsState(if (ultra) colors.ultra else colors.text, tween(250), label = "effortTitle")
                Text(
                    stops[shown], color = titleColor, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.2.sp, textAlign = TextAlign.Center, maxLines = 1,
                )
                val line = note ?: subtitle
                if (line != null) AnimatedContent(
                    targetState = line to (note == null && onSubtitle != null),
                    transitionSpec = { fadeIn(tween(140, 140)) togetherWith fadeOut(tween(140)) },
                    label = "effortSub",
                ) { (text, link) ->
                    Row(
                        Modifier.padding(top = 1.dp).clip(RoundedCornerShape(6.dp))
                            .then(if (link) Modifier.controlClick(role = Role.Button) { onSubtitle?.invoke() } else Modifier)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(text, color = colors.sub, fontSize = 12.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (link) Icon(ChevronIcon, null, Modifier.size(9.dp), tint = colors.sub)
                    }
                }
            }
            if (onReset != null) {
                val spin = remember { Animatable(0f) }
                val flash = remember { Animatable(0f) }
                val resetShape = RoundedCornerShape(9.dp)
                val resetSurface = if (native) Modifier.liquidSurface(resetShape, glass.field) else Modifier.clip(resetShape)
                Box(
                    Modifier.size(30.dp).then(resetSurface)
                        .background(colors.hover.copy(alpha = colors.hover.alpha * flash.value))
                        .controlClick(role = Role.Button) {
                            scope.launch { flash.snapTo(1f); flash.animateTo(0f, tween(350)) }
                            if (motion) scope.launch { spin.snapTo(0f); spin.animateTo(-360f, tween(450, easing = CubicBezierEasing(0f, 0f, 0.58f, 1f))) }
                            onReset()
                        }
                        .semantics { contentDescription = "恢复默认" },
                    contentAlignment = Alignment.Center,
                ) { Icon(ResetIcon, null, Modifier.size(17.dp).rotate(spin.value), tint = colors.icon) }
            } else Spacer(Modifier.size(30.dp))
        }

        // ---------- 轨道 ----------
        val railHeight = if (native) 44.dp else 28.dp
        BoxWithConstraints(Modifier.padding(start = 2.dp, end = 2.dp, top = 9.dp).fillMaxWidth().height(railHeight)) {
            val density = LocalDensity.current
            val w = with(density) { maxWidth.toPx() }
            val dp = density.density
            val xMin = (THUMB / 2 - OVER) * dp
            val xMax = w - (THUMB / 2 - OVER) * dp
            fun xOf(p: Float) = xMin + (xMax - xMin) * p / last
            fun posOf(x: Float) = ((x - xMin) / (xMax - xMin).coerceAtLeast(1f) * last).coerceIn(0f, last.toFloat())

            // 最高一档的渐变：扫入进度、光点可见度
            val sweep = remember { Animatable(if (ultra) 1f else 0f) }
            LaunchedEffect(ultra) {
                if (ultra) { sweep.snapTo(0f); if (motion) sweep.animateTo(1f, tween(700, easing = SWEEP)) else sweep.snapTo(1f) }
            }
            val gradAlpha by animateFloatAsState(if (ultra) 1f else 0f, tween(200), label = "effortGrad")
            val sparks = remember { mutableListOf<Spark>() }
            var clock by remember { mutableFloatStateOf(0f) }
            var vis by remember { mutableFloatStateOf(0f) }
            var bandX by remember { mutableFloatStateOf(0f) }
            val h = 24f * dp
            if (sparks.isEmpty() && w > 0f) repeat(20) { sparks += seed(Spark(0f, 0f, 0f, 0f, false, 0f, 0f), (it + Random.nextFloat()) / 20f * (w + 6 * dp), h) }
            LaunchedEffect(ultra, motion, w) {
                if (!motion) { vis = if (ultra) 1f else 0f; return@LaunchedEffect }
                var lastT = 0L
                while (true) {
                    val t = withFrameNanos { it }
                    val dt = if (lastT == 0L) 0f else ((t - lastT) / 1e9f).coerceAtMost(0.05f)
                    lastT = t
                    vis += ((if (ultra) 1f else 0f) - vis) * (dt * 6f).coerceAtMost(1f)
                    bandX -= dt * 4f * dp
                    for (s in sparks) {
                        s.x -= 1.5f * dp * dt
                        if (s.x < -3 * dp) seed(s, s.x + w + 6 * dp, h)
                        s.ph += dt * s.tw
                    }
                    clock += dt
                    if (!ultra && vis < 0.01f) { vis = 0f; break }
                }
            }

            val thumbScale by animateFloatAsState(
                if (pressed && (motion || !native)) 1.08f else 1f,
                if (native) LgSprings.sliderLift else tween(150), label = "effortThumb",
            )
            Box(
                Modifier.fillMaxWidth().height(railHeight)
                    .semantics {
                        contentDescription = title
                        stateDescription = stops[shown]
                        progressBarRangeInfo = ProgressBarRangeInfo(active.toFloat(), 0f..last.toFloat(), last - 1)
                        setProgress { v -> commit(v.roundToInt()); true }
                    }
                    .pointerInput(last, w, native, motion) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            pressed = true
                            val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { ch, _ -> ch.consume() }
                            if (drag == null) {
                                val up = currentEvent.changes.firstOrNull { it.id == down.id }
                                // 点按：跳到最近的一档；被页面滚动拿走：什么都不做
                                if (up != null && !up.pressed && !up.isConsumed) commit(posOf(down.position.x).roundToInt())
                                pressed = false
                                return@awaitEachGesture
                            }
                            dragging = true
                            var x = drag.position.x
                            scope.launch { pos.snapTo(posOf(x)) }
                            show(posOf(x).roundToInt())
                            val completed = horizontalDrag(drag.id) { ch ->
                                x = ch.position.x
                                ch.consume()
                                val p = posOf(x)
                                scope.launch { pos.snapTo(p) }
                                show(p.roundToInt())
                            }
                            dragging = false
                            pressed = false
                            if (completed) commit(posOf(x).roundToInt())
                            else { shown = current; snap(current) }
                        }
                    },
            ) {
                Canvas(Modifier.fillMaxWidth().height(24.dp).align(Alignment.Center)) {
                    clock // 光点动画每帧重画
                    val r = CornerRadius(12 * dp)
                    drawRoundRect(colors.track, cornerRadius = r)
                    for (i in 1..last) drawCircle(colors.dot, 2 * dp, Offset(xOf(i.toFloat()), size.height / 2))
                    val fw = (xOf(pos.value) + (THUMB / 2 - OVER) * dp).coerceAtMost(size.width)
                    if (fw <= 0f) return@Canvas
                    drawRoundRect(if (gradAlpha > 0f) lerpColor(colors.fill, Color.White, gradAlpha) else colors.fill, Offset.Zero, Size(fw, size.height), r)
                    if (gradAlpha <= 0f) return@Canvas
                    // 只在填充的圆角范围内画渐变、光带和光点
                    val clip = androidx.compose.ui.graphics.Path().apply {
                        addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, fw, size.height, r))
                    }
                    clipPath(clip) {
                        drawIntoLayer(gradAlpha) {
                            drawRect(Brush.horizontalGradient(*ULTRA_GRADIENT.toTypedArray(), startX = 0f, endX = fw), size = Size(fw, size.height))
                            drawRect(
                                Brush.linearGradient(*BAND.toTypedArray(), start = Offset(bandX, 0f), end = Offset(bandX + 280 * dp, 0f), tileMode = TileMode.Repeated),
                                size = Size(fw, size.height), alpha = 0.55f, blendMode = BlendMode.Screen,
                            )
                            // 从右往左扫入的遮罩（mask: linear-gradient(270deg, #000 sweep, transparent sweep+35%)）
                            val s = -0.35f + 1.35f * sweep.value
                            drawRect(
                                Brush.horizontalGradient(
                                    0f to Color.Transparent, 1f to Color.Black,
                                    startX = fw - (s + 0.35f) * fw, endX = fw - s * fw,
                                ),
                                size = Size(fw, size.height), blendMode = BlendMode.DstIn,
                            )
                        }
                        // 闪烁的光点（左端淡出）
                        if (vis > 0.01f) clipRect(right = fw) {
                            for (sp in sparks) {
                                if (sp.x > fw + 3 * dp) continue
                                val tw = 0.78f + 0.22f * sin(sp.ph) * 2.2f
                                val edge = ((sp.x - 2 * dp) / (20 * dp)).coerceIn(0f, 1f)
                                val a = sp.a * tw.coerceIn(0f, 1f) * edge * vis
                                if (a < 0.01f) continue
                                drawCircle(Color.White.copy(alpha = a * if (sp.soft) 0.22f else 0.16f), sp.r * dp * if (sp.soft) 1.7f else 2f, Offset(sp.x, sp.y))
                                drawCircle(Color.White.copy(alpha = a), sp.r * dp, Offset(sp.x, sp.y))
                            }
                        }
                    }
                }
                // 圆钮：28dp 白色，上下各超出轨道 2dp
                val left = with(density) { (xOf(pos.value) - THUMB / 2 * dp).toDp() }
                val lens = if (native) Modifier.liquidSurface(CircleShape, Color.White, elevated = true) else {
                    Modifier.shadow(3.dp, CircleShape, ambientColor = colors.thumbShadow, spotColor = colors.thumbShadow)
                        .background(Color.White, CircleShape)
                }
                Box(
                    Modifier.offset(x = left).size(THUMB.dp).align(Alignment.CenterStart)
                        .scale(thumbScale)
                        .then(lens),
                )
            }
        }
    }
}

private fun lerpColor(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t.coerceIn(0f, 1f))

/** 在单独的图层里画（让 DstIn 遮罩只作用于这几层），整体乘 [alpha] */
private inline fun androidx.compose.ui.graphics.drawscope.DrawScope.drawIntoLayer(alpha: Float, block: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) {
    val paint = androidx.compose.ui.graphics.Paint().apply { this.alpha = alpha }
    drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(Offset.Zero, size), paint)
    block()
    drawContext.canvas.restore()
}
