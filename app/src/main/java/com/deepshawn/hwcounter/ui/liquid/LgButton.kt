package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

enum class LgVariant { Glass, Filled }

/**
 * press.ts：按下时整块玻璃长大（较长的一边约大 15），拖动时顺着方向拉长、跟着手指挪一点，
 * 松手弹回并稍微越过原来的大小。[onPress] 在按下 / 松开时回调（用来点亮背景）。
 */
fun Modifier.lgPress(enabled: Boolean, onTap: () -> Unit, onPress: (Boolean, Offset) -> Unit = { _, _ -> }): Modifier = composed {
    val scope = rememberCoroutineScope()
    val sx = remember { Animatable(1f) }
    val sy = remember { Animatable(1f) }
    val tx = remember { Animatable(0f) }
    val ty = remember { Animatable(0f) }
    val tap by rememberUpdatedState(onTap)
    val press by rememberUpdatedState(onPress)
    val on by rememberUpdatedState(enabled)
    fun target(v: FloatArray, k: Pair<Float, Float>) {
        val spec = lgSpring<Float>(k.first, k.second)
        scope.launch { sx.animateTo(v[0], spec) }
        scope.launch { sy.animateTo(v[1], spec) }
        scope.launch { tx.animateTo(v[2], spec) }
        scope.launch { ty.animateTo(v[3], spec) }
    }
    this
        .graphicsLayer { scaleX = sx.value; scaleY = sy.value; translationX = tx.value; translationY = ty.value }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                if (!on) return@awaitEachGesture
                val px = 1.dp.toPx()
                val w = size.width / px; val h = (size.height / px).coerceAtLeast(1f)
                val base = 1f + LgSprings.PRESS_GROW / max(w, h)
                press(true, down.position)
                fun track(p: Offset) {
                    val aspect = w / h
                    val dx = (p.x - down.position.x) / px / aspect
                    val dy = (p.y - down.position.y) / px
                    val len = hypot(dx, dy)
                    if (len == 0f) return target(floatArrayOf(base, base, 0f, 0f), LgSprings.press)
                    val nx = dx / len; val ny = dy / len
                    val rubber = 1f - 1f / (1f + len / h / (5f * aspect))
                    val stretch = 1f + (6f / h) * rubber * abs(abs(nx) - abs(ny))
                    val horizontal = abs(nx) > abs(ny)
                    target(
                        floatArrayOf(
                            base * (if (horizontal) stretch else 1f / stretch),
                            base * (if (horizontal) 1f / stretch else stretch),
                            nx * 8f * rubber * px, ny * 8f * rubber * px,
                        ),
                        LgSprings.press,
                    )
                }
                track(down.position)
                fun end() { press(false, down.position); target(floatArrayOf(1f, 1f, 0f, 0f), LgSprings.release) }
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: run { end(); return@awaitEachGesture }
                    if (!ch.pressed) {
                        end()
                        val p = ch.position
                        if (p.x >= 0 && p.y >= 0 && p.x <= size.width && p.y <= size.height) { ch.consume(); tap() }
                        return@awaitEachGesture
                    }
                    track(ch.position)
                    // 页面滚动拿走了这次触摸：不算点按
                    val fin = awaitPointerEvent(PointerEventPass.Final)
                    if (fin.changes.any { it.id == down.id && it.isConsumed }) { end(); return@awaitEachGesture }
                }
            }
        }
}

/**
 * LiquidUI 的按钮（button.tsx）：玻璃胶囊，高 40（sm 28、md 32），按下立即变亮、松开 200ms 淡回；
 * [LgVariant.Filled] 用强调色填满、白字；[destructive] 是红色玻璃、白字。
 */
@Composable
fun LgButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    variant: LgVariant = LgVariant.Glass,
    destructive: Boolean = false,
    tint: Color? = null,
    size: Dp = 40.dp,
    contentPadding: PaddingValues? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val c = lg()
    var pressed by remember { mutableStateOf(false) }
    var at by remember { mutableStateOf(Offset.Zero) }
    var glow by remember { mutableFloatStateOf(0f) }
    val filled = variant == LgVariant.Filled
    val fill = tint ?: c.fill
    val red = tint ?: c.destructive
    val bgRest = when {
        filled -> fill
        destructive -> red.copy(alpha = red.alpha * 0.86f)
        else -> c.fieldGlass
    }
    val bgPressed = when {
        filled || destructive -> lerp(bgRest, Color.Black.copy(alpha = bgRest.alpha), 0.15f)
        else -> c.fieldGlassActive
    }
    val bg by animateColorAsState(if (pressed) bgPressed else bgRest, tween(if (pressed) 0 else 200), label = "lgButtonBg")
    val fg = when {
        filled || destructive -> Color.White
        tint != null -> tint
        else -> c.foreground
    }
    val shape = RoundedCornerShape(size / 2)
    val pad = when { size <= 28.dp -> 12.dp; size <= 32.dp -> 14.dp; else -> 16.dp }
    val fontSize = if (size <= 32.dp) 13.sp else 14.sp
    Row(
        modifier
            .alpha(if (enabled) 1f else 0.35f)
            .lgPress(enabled, onClick) { p, pos -> pressed = p; at = pos; glow = if (p) 1f else 0f }
            .semantics {
                role = Role.Button
                if (!enabled) disabled()
                onClick { if (enabled) onClick(); enabled }
            }
            .defaultMinSize(minWidth = size, minHeight = size)
            // 0 1px 3px --lg-drop 的投影 + 0.5px 的外描边（--lg-field-outline）
            .drawBehind {
                if (c.drop.alpha > 0f) drawRoundRect(c.drop, Offset(0f, 1.dp.toPx()), this.size, androidx.compose.ui.geometry.CornerRadius(this.size.height / 2))
            }
            .background(bg, shape)
            .border(0.5.dp, c.fieldOutline, shape)
            // 按下时手指下面的一点柔光（.lg-glass[data-pressed]::after）
            .drawBehind {
                if (glow > 0f && !filled) drawRoundRect(
                    Brush.radialGradient(listOf(Color.White.copy(alpha = 0.035f), Color.White.copy(alpha = 0.025f), Color.Transparent), center = at, radius = 240.dp.toPx()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(this.size.height / 2),
                )
            }
            .padding(contentPadding ?: PaddingValues(horizontal = pad)),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides fg,
            LocalTextStyle provides LocalTextStyle.current.copy(fontSize = fontSize, fontWeight = FontWeight.Normal, color = fg),
        ) { content() }
    }
}

/** 只有文字的 LiquidUI 按钮 */
@Composable
fun LgButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    variant: LgVariant = LgVariant.Glass,
    destructive: Boolean = false,
    tint: Color? = null,
    size: Dp = 40.dp,
) = LgButton(onClick, modifier, enabled, variant, destructive, tint, size) {
    androidx.compose.material3.Text(text, color = LocalContentColor.current, fontSize = if (size <= 32.dp) 13.sp else 14.sp, maxLines = 1)
}
