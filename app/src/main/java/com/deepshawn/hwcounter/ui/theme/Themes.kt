package com.deepshawn.hwcounter.ui.theme

import android.os.Build
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepshawn.hwcounter.data.HwStatus
import com.deepshawn.hwcounter.ui.liquid.LocalLiquidColors
import com.deepshawn.hwcounter.ui.liquid.lgColors
import com.deepshawn.hwcounter.ui.liquid.LgColors
import com.deepshawn.hwcounter.ui.liquid.LiquidIndication

@Immutable
data class AppPalette(
    val key: String,
    val name: String,
    val emoji: String,
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val lightBg: Color,
    val darkBg: Color,
    val gradient: List<Color>,
    val forceDark: Boolean = false,
)

val Palettes = listOf(
    AppPalette("hyper", "液态蓝", "💧", Color(0xFF3482FF), Color(0xFF00B4FF), Color(0xFFFF9F0A), Color(0xFFF7F7F7), Color(0xFF000000), listOf(Color(0xFF3482FF), Color(0xFF6E5BFF))),
    AppPalette("mint", "薄荷清新", "🌿", Color(0xFF0FA38A), Color(0xFF3D8BFD), Color(0xFFFFB74D), Color(0xFFF4FBF8), Color(0xFF0F1715), listOf(Color(0xFF12C2A0), Color(0xFF2F8FEA))),
    AppPalette("academy", "学院蓝", "🎓", Color(0xFF2F5BEA), Color(0xFF00A6D6), Color(0xFFFF8A65), Color(0xFFF5F7FF), Color(0xFF0E1220), listOf(Color(0xFF3A6BFF), Color(0xFF6A3DF0))),
    AppPalette("sakura", "樱花粉", "🌸", Color(0xFFE2557B), Color(0xFFB370E0), Color(0xFFFFB300), Color(0xFFFFF6F8), Color(0xFF1C1215), listOf(Color(0xFFFF7EA5), Color(0xFFB57BFF))),
    AppPalette("sunset", "暖阳橙", "🌅", Color(0xFFF07C1F), Color(0xFFE53935), Color(0xFF8E7CC3), Color(0xFFFFF8F1), Color(0xFF1C140E), listOf(Color(0xFFFFA62B), Color(0xFFFF5E62))),
    AppPalette("neon", "赛博霓虹", "🌃", Color(0xFF8C6CFF), Color(0xFF00E5FF), Color(0xFFFF4FD8), Color(0xFFF6F3FF), Color(0xFF0B0A14), listOf(Color(0xFF7F5CFF), Color(0xFF00D4FF)), forceDark = true),
    AppPalette("forest", "森林物语", "🌲", Color(0xFF3E7B3A), Color(0xFF8D6E3F), Color(0xFF4FA3A5), Color(0xFFF6F8F1), Color(0xFF111610), listOf(Color(0xFF4C8C3F), Color(0xFF1F5E54))),
    AppPalette("paper", "纸本手账", "📒", Color(0xFF8B5E34), Color(0xFFB5523B), Color(0xFF5B7F6B), Color(0xFFFAF4E8), Color(0xFF1A1611), listOf(Color(0xFFC79A63), Color(0xFF8B5E34))),
    AppPalette("grape", "葡萄汽水", "🍇", Color(0xFF8E44AD), Color(0xFF16A085), Color(0xFFF39C12), Color(0xFFFAF5FF), Color(0xFF15101A), listOf(Color(0xFF9B59B6), Color(0xFF3498DB))),
    AppPalette("ink", "水墨极简", "🖌️", Color(0xFF263238), Color(0xFF607D8B), Color(0xFFD84315), Color(0xFFFAFAFA), Color(0xFF101213), listOf(Color(0xFF37474F), Color(0xFF90A4AE))),
    AppPalette("dynamic", "动态取色", "🎨", Color(0xFF6750A4), Color(0xFF625B71), Color(0xFF7D5260), Color(0xFFFFFBFE), Color(0xFF1C1B1F), listOf(Color(0xFF6750A4), Color(0xFF7D5260))),
)

fun paletteOf(key: String) = Palettes.firstOrNull { it.key == key } ?: Palettes[0]

@Immutable
data class Extra(
    val palette: AppPalette,
    val gradient: List<Color>,
    val isDark: Boolean,
    val compact: Boolean,
    val corner: Int,
)

val LocalExtra = staticCompositionLocalOf {
    Extra(Palettes[0], Palettes[0].gradient, false, false, 20)
}

private fun Color.mix(o: Color, t: Float) = Color(
    red = red + (o.red - red) * t, green = green + (o.green - green) * t,
    blue = blue + (o.blue - blue) * t, alpha = 1f,
)

object StatusColors {
    fun of(s: HwStatus, dark: Boolean): Color = when (s) {
        HwStatus.NONE -> if (dark) Color(0xFF5C5F66) else Color(0xFFB8BCC4)
        HwStatus.SUBMITTED -> Color(0xFF1DB57A)
        HwStatus.EXCELLENT -> if (dark) Color(0xFFFFB300) else Color(0xFFD99A00)
        HwStatus.LATE -> Color(0xFFFF8A3D)
        HwStatus.MISSING -> Color(0xFFF0475A)
        HwStatus.LEAVE -> Color(0xFF4A8CFF)
    }

    fun container(s: HwStatus, dark: Boolean): Color = of(s, dark).copy(alpha = if (dark) 0.22f else 0.14f)
}

private fun liquidScheme(c: LgColors): ColorScheme {
    val base = if (c.dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = c.fill, onPrimary = Color.White,
        primaryContainer = c.selection, onPrimaryContainer = c.ink,
        secondary = c.ink, onSecondary = Color.White,
        secondaryContainer = c.line, onSecondaryContainer = c.foreground,
        tertiary = c.ink, tertiaryContainer = c.selection, onTertiaryContainer = c.ink,
        background = c.page, onBackground = c.foreground,
        surface = c.page, onSurface = c.foreground,
        surfaceVariant = c.line, onSurfaceVariant = c.muted,
        surfaceContainerLowest = c.panel, surfaceContainerLow = c.panel, surfaceContainer = c.panel,
        surfaceContainerHigh = c.line, surfaceContainerHighest = lerp(c.panel, c.line, 0.4f),
        inverseSurface = c.foreground, inverseOnSurface = c.page,
        outline = c.edge, outlineVariant = c.line,
        error = c.destructive, onError = Color.White,
        errorContainer = c.destructive.copy(alpha = 0.14f).compositeOver(c.panel),
        onErrorContainer = c.foreground,
        scrim = Color.Black.copy(alpha = if (c.dark) 0.56f else 0.32f),
    )
}

@Composable
fun HwTheme(
    paletteKey: String,
    darkMode: Int,
    shapeStyle: Int,
    compact: Boolean,
    ui: UiPrefs = UiPrefs(),
    content: @Composable () -> Unit,
) {
    val p = paletteOf(paletteKey)
    val systemOverscroll = LocalOverscrollFactory.current
    val dark = p.forceDark || when (darkMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val accent = when {
        p.key == "hyper" -> null
        p.key == "dynamic" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context).primary else dynamicLightColorScheme(context).primary
        dark -> p.primary.mix(Color.White, 0.24f)
        else -> p.primary
    }
    val liquid = remember(dark, accent) { lgColors(dark, accent) }
    val scheme = remember(liquid) { liquidScheme(liquid) }
    val gradient = if (p.key == "dynamic" || p.key == "hyper") {
        listOf(liquid.fill, liquid.fill.mix(Color(0xFF7A5CFF), 0.45f))
    } else p.gradient
    val indication = remember(liquid, ui.motion) {
        val overlay = if (dark) Color.White.copy(alpha = 0.13f) else liquid.ink.copy(alpha = 0.11f)
        LiquidIndication(overlay, liquid.ink, ui.motion)
    }
    val corner = when (shapeStyle) { 0 -> 8; 2 -> 28; else -> 18 }
    val shapes = Shapes(
        extraSmall = RoundedCornerShape((corner / 3).dp),
        small = RoundedCornerShape((corner / 2).dp),
        medium = RoundedCornerShape(corner.dp),
        large = RoundedCornerShape((corner + 4).dp),
        extraLarge = RoundedCornerShape((corner + 10).dp),
    )
    val base = Typography()
    val typography = base.copy(
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.1.sp),
    )
    MaterialTheme(colorScheme = scheme, shapes = shapes, typography = typography) {
        CompositionLocalProvider(
            LocalExtra provides Extra(p, gradient, dark, compact, corner),
            LocalUiPrefs provides ui,
            LocalLiquidColors provides liquid,
            LocalContentColor provides scheme.onSurface,
            LocalIndication provides indication,
            LocalOverscrollFactory provides if (ui.lowPerf) null else systemOverscroll,
            content = content,
        )
    }
}
