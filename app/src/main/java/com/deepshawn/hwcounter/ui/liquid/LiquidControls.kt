package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ChipColors
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.deepshawn.hwcounter.ui.theme.LocalUiPrefs
import com.deepshawn.hwcounter.ui.components.HCard
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun IconButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit,
) {
    if (liquidOn()) LgIconButton(onClick, modifier, enabled = enabled, content = content)
    else androidx.compose.material3.IconButton(onClick, modifier, enabled = enabled, content = content)
}

@Composable
internal fun MiuixIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (liquidOn()) LgIconButton(onClick, modifier, content = content)
    else top.yukonga.miuix.kmp.basic.IconButton(onClick = onClick, modifier = modifier) { content() }
}

@Composable
internal fun FilledIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (liquidOn()) LgIconButton(onClick, modifier, filled = true, content = content)
    else androidx.compose.material3.FilledIconButton(onClick, modifier, content = content)
}

@Composable
private fun LgIconButton(onClick: () -> Unit, modifier: Modifier, filled: Boolean = false, enabled: Boolean = true, content: @Composable () -> Unit) {
    LgButton(
        onClick, modifier, enabled = enabled, variant = if (filled) LgVariant.Filled else LgVariant.Glass,
        size = 40.dp, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
    ) { content() }
}

@Composable
internal fun LiquidChromeOnDark(content: @Composable () -> Unit) {
    if (liquidOn()) {
        val c = lg().copy(
            foreground = Color.White, text = Color.White, panel = Color.Black.copy(alpha = 0.38f),
            glass = Color.Black.copy(alpha = 0.32f), field = Color.Black.copy(alpha = 0.38f),
            edge = Color.White.copy(alpha = 0.25f), fieldEdge = Color.White.copy(alpha = 0.25f), dark = true,
        )
        val motion = com.deepshawn.hwcounter.ui.theme.LocalUiPrefs.current.motion
        val indication = androidx.compose.runtime.remember(motion) {
            LiquidIndication(Color.White.copy(alpha = 0.18f), Color.White, motion)
        }
        CompositionLocalProvider(
            LocalLiquidColors provides c, androidx.compose.foundation.LocalIndication provides indication, content = content,
        )
    } else content()
}

@Composable
internal fun AssistChip(
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    leadingIcon: (@Composable () -> Unit)? = null,
    shape: Shape = AssistChipDefaults.shape,
    colors: ChipColors = AssistChipDefaults.assistChipColors(),
) {
    if (liquidOn()) {
        LgButton(onClick, size = 32.dp) {
            leadingIcon?.invoke()
            label()
        }
    } else androidx.compose.material3.AssistChip(onClick, label, leadingIcon = leadingIcon, shape = shape, colors = colors)
}

@Composable
internal fun Card(content: @Composable () -> Unit) {
    if (liquidOn()) HCard { content() } else top.yukonga.miuix.kmp.basic.Card { content() }
}

@Composable
internal fun Surface(
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    color: Color = MaterialTheme.colorScheme.surface,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    border: BorderStroke? = null,
    content: @Composable () -> Unit,
) {
    if (!liquidOn()) {
        androidx.compose.material3.Surface(modifier, shape, color, contentColorFor(color), tonalElevation, shadowElevation, border, content)
        return
    }
    val outline = if (shape == RectangleShape && color != Color.Transparent) MaterialTheme.shapes.large else shape
    val surface = if (color == Color.Transparent) modifier else {
        modifier.liquidSurface(outline, tint = color, elevated = shadowElevation >= 4.dp, inline = shadowElevation < 4.dp)
    }
    CompositionLocalProvider(LocalContentColor provides contentColorFor(color)) {
        Box(if (border != null) surface.border(border, outline) else surface, propagateMinConstraints = true) { content() }
    }
}

@Composable
internal fun HorizontalDivider(modifier: Modifier = Modifier, thickness: Dp = 1.dp, color: Color = MaterialTheme.colorScheme.outlineVariant) {
    if (liquidOn()) Box(modifier.fillMaxWidth().height(thickness.coerceAtMost(0.6.dp)).background(color))
    else androidx.compose.material3.HorizontalDivider(modifier, thickness, color)
}

@Composable
internal fun CircularProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    strokeWidth: Dp = 4.dp,
) {
    if (!liquidOn()) {
        androidx.compose.material3.CircularProgressIndicator(modifier, color, strokeWidth)
        return
    }
    val phase = if (LocalUiPrefs.current.motion) {
        rememberInfiniteTransition(label = "LiquidUI spinner").animateFloat(
            0f, 1f, infiniteRepeatable(tween(800, easing = LinearEasing)), label = "LiquidUI spinner phase",
        )
    } else null
    Canvas(modifier.size(24.dp).progressSemantics()) {
        val diameter = size.minDimension
        val width = diameter * 0.125f
        for (i in 0..7) {
            val angle = i * (Math.PI / 4)
            val axis = Offset(sin(angle).toFloat(), -cos(angle).toFloat()) * diameter
            val t = ((phase?.value ?: 0.125f) + 1f - 0.125f * i) % 1f
            val opacity = if (t < 0.125f) 0.05f + 0.55f * LiquidEase.transform(t / 0.125f)
            else 0.60f - 0.55f * LiquidEase.transform((t - 0.125f) / 0.875f)
            drawLine(color.copy(alpha = color.alpha * opacity), center + axis * 0.2625f, center + axis * 0.4375f, width, StrokeCap.Round)
        }
    }
}

@Composable
internal fun LinearProgressIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    if (!liquidOn()) {
        androidx.compose.material3.LinearProgressIndicator(progress, modifier, color)
        return
    }
    val c = lg()
    val fraction = progress().coerceIn(0f, 1f)
    Canvas(modifier.size(240.dp, 6.dp).progressSemantics(fraction)) {
        val radius = CornerRadius(size.height / 2)
        val width = size.width * fraction
        val start = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
        drawRoundRect(c.track, cornerRadius = radius)
        drawRoundRect(color, Offset(start, 0f), Size(width, size.height), radius)
    }
}
