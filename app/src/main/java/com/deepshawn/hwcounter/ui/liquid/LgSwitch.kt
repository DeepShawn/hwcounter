package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs

// switch.tsx：画在 160×67 的格子里，按 26/67 缩放成 26 高（62 宽）
private const val S = 26f / 67f
private const val TRAVEL = 57.9f * S

/**
 * LiquidUI 的开关（switch.tsx 的复刻）：白色圆钮在轨道上，按住时圆钮浮起变成透明的玻璃透镜，
 * 透过它能看到缩小一圈的轨道；可以拖动，松手停在哪边就是哪边；快速上下滑交给页面滚动。
 */
@Composable
fun LgSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = lg()
    val scope = rememberCoroutineScope()
    val initial = if (checked) 1f else 0f
    val position = remember { Animatable(initial) }
    val color = remember { Animatable(initial) }
    val lift = remember { Animatable(0f) }
    val latest by rememberUpdatedState(checked)
    val change by rememberUpdatedState(onCheckedChange)
    val active by rememberUpdatedState(enabled && onCheckedChange != null)
    var gesture by remember { mutableStateOf(false) }
    val move = lgSpring<Float>(LgSprings.switchMove.first, LgSprings.switchMove.second)
    val liftSpec = lgSpring<Float>(LgSprings.switchLift.first, LgSprings.switchLift.second)

    fun sync() {
        val t = if (latest) 1f else 0f
        scope.launch { position.animateTo(t, move) }
        scope.launch { color.animateTo(t, move) }
    }
    LaunchedEffect(checked) { if (!gesture) sync() }

    Box(
        modifier
            .size(62.dp, 26.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
                stateDescription = if (checked) "开" else "关"
            }
            .pointerInput(Unit) {
                val travel = TRAVEL.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!active) return@awaitEachGesture
                    val at = down.uptimeMillis
                    val from = if (latest) 1f else 0f
                    var moved = false
                    gesture = true
                    scope.launch { lift.animateTo(1f, liftSpec) }
                    fun settle(next: Boolean?) {
                        gesture = false
                        scope.launch { lift.animateTo(0f, liftSpec) }
                        if (next != null && next != latest) change?.invoke(next)
                        // 外面没有接受这次改动时回到原来的位置（接受了由 LaunchedEffect 跟上）
                        val t = if (next ?: latest) 1f else 0f
                        scope.launch { position.animateTo(t, move) }
                        scope.launch { color.animateTo(t, move) }
                    }
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        val dx = ch.position.x - down.position.x
                        val dy = abs(ch.position.y - down.position.y)
                        val held = moved || ch.uptimeMillis - at >= HOLD_MS
                        if (!ch.pressed) {
                            val value = from + dx / travel
                            val near = ch.position.y >= -24.dp.toPx() && ch.position.y <= size.height + 24.dp.toPx()
                            ch.consume()
                            settle(if (moved) value > 0.5f else if (near) !latest else null)
                            return@awaitEachGesture
                        }
                        // 页面已经拿走了这次滑动（滚动），或是快速的竖向滑动：放手
                        if (!held && dy > 10.dp.toPx() && dy > abs(dx) + 4.dp.toPx()) {
                            settle(null)
                            return@awaitEachGesture
                        }
                        // 按住够久以后触摸归开关，页面不再滚动
                        if (held) ch.consume()
                        if (!moved && abs(dx) < 4.dp.toPx()) {
                            if (!held && awaitPointerEvent(PointerEventPass.Final).changes.any { it.id == down.id && it.isConsumed }) {
                                settle(null)
                                return@awaitEachGesture
                            }
                            continue
                        }
                        moved = true
                        ch.consume()
                        val value = from + dx / travel
                        val over = if (value < 0) value else if (value > 1) value - 1 else 0f
                        scope.launch { position.animateTo(unit(value) + over / 22f, move) }
                        scope.launch { color.animateTo(if (value > 0.5f) 1f else 0f, move) }
                    }
                    settle(null)
                }
            },
    ) {
        Canvas(Modifier.size(62.dp, 26.dp)) {
            drawSwitch(c, position.value, unit(color.value), lift.value)
        }
    }
}

private fun DrawScope.drawSwitch(c: LgColors, pos: Float, on: Float, liftRaw: Float) {
    val w = size.width; val h = size.height
    val lift = unit(liftRaw)
    val r = CornerRadius(h / 2, h / 2)
    // 轨道：关是灰（--lg-track），开的颜色（--lg-on）淡入盖在上面
    drawRoundRect(c.track, cornerRadius = r)
    if (on > 0f) drawRoundRect(c.on.copy(alpha = c.on.alpha * on), cornerRadius = r)

    // 圆钮：left = -21.95，宽 146，高 92（都乘缩放），按住时从 0.65 放大到 0.9
    val px = 1.dp.toPx()
    val scale = 0.65f + 0.25f * liftRaw
    val cx = (-21.95f + 73f + pos * 57.9f) * S * px
    val tw = 146f * S * px * scale
    val th = 92f * S * px * scale
    val rect = RoundRect(cx - tw / 2, h / 2 - th / 2, cx + tw / 2, h / 2 + th / 2, CornerRadius(th / 2, th / 2))
    val shape = Path().apply { addRoundRect(rect) }

    // 0 6px 24px rgb(0 0 0 / 0.2)
    drawIntoCanvas { canvas ->
        val paint = androidx.compose.ui.graphics.Paint().asFrameworkPaint().apply {
            isAntiAlias = true
            this.color = android.graphics.Color.TRANSPARENT
            setShadowLayer(12f * px, 0f, 6f * px, Color.Black.copy(alpha = 0.2f).toArgb())
        }
        canvas.nativeCanvas.drawRoundRect(rect.left, rect.top, rect.right, rect.bottom, th / 2, th / 2, paint.apply { this.color = Color.White.copy(alpha = 0.01f).toArgb() })
    }

    clipPath(shape) {
        // 浮起的玻璃里看到的轨道：小一圈，随浮起长大（.lg-switch-inset）
        if (lift > 0.01f) {
            val iw = w * (0.85f + 0.1f * lift)
            val ih = h * 0.75f * (0.525f + 0.45f * lift)
            val tl = Offset((w - iw) / 2, (h - ih) / 2)
            val ir = CornerRadius(ih / 2, ih / 2)
            drawRoundRect(c.track, tl, Size(iw, ih), ir)
            if (on > 0f) drawRoundRect(c.on.copy(alpha = c.on.alpha * on), tl, Size(iw, ih), ir)
            // 玻璃本身：一点点提亮和磨砂
            drawRect(Color.White.copy(alpha = 0.10f * lift))
        }
        // 白色的钮面，浮起时淡到 15%
        drawRect(Color.White.copy(alpha = 1f - 0.85f * lift), Offset(rect.left, rect.top), Size(rect.width, rect.height))
        // inset 2px 7px 24px rgb(0 0 0 / 0.09)、inset -2px -7px 24px rgb(255 255 255 / 0.16)：上暗下亮
        drawRect(
            Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.09f), Color.Transparent, Color.White.copy(alpha = 0.16f)), rect.top, rect.bottom),
            Offset(rect.left, rect.top), Size(rect.width, rect.height),
        )
        // inset 0 2px 1px rgb(255 255 255 / 0.45)：顶上一道高光
        drawRoundRect(
            Color.White.copy(alpha = 0.45f), Offset(rect.left, rect.top + 1f * px), Size(rect.width, rect.height),
            CornerRadius(th / 2, th / 2), style = Stroke(1.5f * px),
        )
    }
    // inset 0 0 0 1.5px rgb(255 255 255 / 0.5)：一圈亮边
    drawRoundRect(Color.White.copy(alpha = 0.5f), Offset(rect.left + 0.75f * px, rect.top + 0.75f * px), Size(rect.width - 1.5f * px, rect.height - 1.5f * px), CornerRadius(th / 2, th / 2), style = Stroke(1.5f * px))
}
