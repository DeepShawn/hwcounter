package com.deepshawn.hwcounter.ui.liquid

import android.graphics.RenderEffect
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.deepshawn.hwcounter.ui.theme.LocalUiPrefs
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.effect

@Composable
internal fun Modifier.controlSurface(shape: Shape, tint: Color): Modifier =
    if (liquidOn()) liquidSurface(shape, tint) else clip(shape).background(tint)

/** 卡片用轻量的玻璃底色，悬浮栏从已经记录的页面背景取样。 */
@Composable
internal fun Modifier.liquidSurface(
    shape: Shape,
    tint: Color = lg().panel,
    backdrop: Backdrop? = null,
    frost: Dp = 3.dp,
    depth: Dp = 9.dp,
    elevated: Boolean = false,
    inline: Boolean = false,
): Modifier {
    val c = lg()
    val prefs = LocalUiPrefs.current
    val visibleTint = if (inline && prefs.glassOn) tint.copy(alpha = tint.alpha * if (c.dark) 0.78f else 0.76f) else tint
    val base = if (elevated && !prefs.lowPerf) shadow(8.dp, shape, clip = false) else this
    if (backdrop == null || !prefs.glassOn) {
        return base.clip(shape).background(visibleTint).border(0.5.dp, c.edge, shape)
    }

    val tintOnBackdrop = tint.copy(alpha = tint.alpha * if (c.dark) 0.67f else 0.64f)
    val useOptics = prefs.lensOn && depth > 0.dp
    return base.drawBackdrop(
        backdrop,
        shape = { shape },
        effects = {
            blur(frost.toPx())
            if (useOptics && Build.VERSION.SDK_INT >= 33) {
                liquidOptics(
                    tintOnBackdrop, depth.toPx(), frost.toPx(),
                    shine = if (c.dark) 0.27f else 0.5f, saturation = if (c.dark) 1.7f else 1.95f,
                )
            }
        },
        highlight = null,
        shadow = null,
        onDrawSurface = { if (!useOptics) drawRect(tintOnBackdrop) },
    ).border(0.5.dp, c.edge, shape)
}

/**
 * GPU adaptation of Paint::glass and RimLight::Along in LiquidUI's
 * native/core/paint.cpp. Backdrop keeps the input on the render thread.
 */
@RequiresApi(33)
private fun BackdropEffectScope.liquidOptics(tint: Color, depth: Float, blur: Float, shine: Float, saturation: Float) {
    // The backdrop node can attach before its first measurement.
    if (!size.isSpecified || size.width <= 0f || size.height <= 0f) return
    val outline = shape.createOutline(size, layoutDirection, this)
    val radius = (outline as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 0f
    // Paint::glass includes the displaced samples and three blur radii inside its clip.
    padding = maxOf(padding, depth * 1.12f + blur * 3f + 2.dp.toPx())
    val shader = obtainRuntimeShader("LiquidUI.Native.Optics", LiquidShader)
    shader.setFloatUniform("center", size.width * 0.5f + padding, size.height * 0.5f + padding)
    shader.setFloatUniform("halfSize", size.width * 0.5f, size.height * 0.5f)
    shader.setFloatUniform("sourceSize", size.width + padding * 2f, size.height + padding * 2f)
    shader.setFloatUniform("corner", radius)
    shader.setFloatUniform("depth", depth)
    shader.setFloatUniform("unitPx", 1.dp.toPx())
    shader.setFloatUniform("shine", shine)
    shader.setFloatUniform("saturation", saturation)
    shader.setColorUniform("tint", android.graphics.Color.valueOf(tint.red, tint.green, tint.blue, tint.alpha))
    effect(RenderEffect.createRuntimeShaderEffect(shader, "content"))
}

private const val LiquidShader = """
    uniform shader content;
    uniform float2 center;
    uniform float2 halfSize;
    uniform float2 sourceSize;
    uniform float corner;
    uniform float depth;
    uniform float unitPx;
    uniform float shine;
    uniform float saturation;
    layout(color) uniform half4 tint;

    half4 sampleClipped(float2 point) {
        return content.eval(clamp(point, float2(0.5), sourceSize - 0.5));
    }

    half4 main(float2 point) {
        float2 local = point - center;
        float radius = min(corner, min(halfSize.x, halfSize.y));
        float2 edge = abs(local) - halfSize + radius;
        float distance = length(max(edge, 0.0)) + min(max(edge.x, edge.y), 0.0) - radius;

        float round = min(max(radius, depth), min(halfSize.x, halfSize.y));
        float2 q = abs(local) - halfSize + round;
        float2 normal = q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0);
        if (q.x > 0.0 && q.y > 0.0) {
            normal = normalize(q);
        }
        normal *= sign(local);
        float fraction = clamp(-distance / max(depth, 0.001), 0.0, 1.0);
        float pull = depth * (1.0 - sqrt((2.0 - fraction) * fraction));
        float2 origin = point - normal * pull;
        float2 spread = normal * (pull * 0.12);
        half4 pixel = sampleClipped(origin);
        half3 rgb = pixel.rgb;
        if (pull * 0.12 >= 0.2) {
            half4 a = sampleClipped(origin + spread);
            half4 b = sampleClipped(origin + spread * 0.6667);
            half4 c = sampleClipped(origin + spread * 0.3333);
            half4 e = sampleClipped(origin - spread * 0.3333);
            half4 f = sampleClipped(origin - spread * 0.6667);
            half4 g = sampleClipped(origin - spread);
            rgb = half3(
                (a.r + b.r * 0.6667 + c.r * 0.3333) * 0.5,
                (b.g * 0.3333 + c.g * 0.6667 + pixel.g + e.g * 0.6667 + f.g * 0.3333) / 3.0,
                (e.b * 0.3333 + f.b * 0.6667 + g.b) * 0.5
            );
        }
        half gray = dot(rgb, half3(0.2126, 0.7152, 0.0722));
        rgb = clamp(mix(half3(gray), rgb, saturation), 0.0, pixel.a);
        half alpha = tint.a + pixel.a * (1.0 - tint.a);
        rgb = mix(rgb, tint.rgb, tint.a);

        float inside = max(0.0, -distance / unitPx);
        float line = 1.0 - pow(min(1.0, inside / 1.22), 1.5);
        float glow = 0.31 * exp(-inside / 2.1) * max(0.0, 1.0 - inside / 7.0);
        float face = abs(normal.y);
        return half4(mix(rgb, half3(alpha), shine * face * face * face * max(line, glow)), alpha);
    }
"""
