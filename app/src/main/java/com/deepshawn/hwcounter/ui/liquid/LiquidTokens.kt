package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import com.deepshawn.hwcounter.ui.theme.LocalUiPrefs
import top.yukonga.miuix.kmp.theme.Colors
import kotlin.math.sqrt

/**
 * DeepShawn/LiquidUI native core, 0ae920091b3b2b18620213ab22f17acbf11f750b.
 * The tokens follow palette() in controls.cpp. Compose's unit-mass spring uses
 * the same equation as spring.hpp, with the timings from showcase.cpp.
 */
@Immutable
internal data class LgColors(
    val page: Color,
    val foreground: Color,
    val muted: Color,
    val line: Color,
    val panel: Color,
    val glass: Color,
    val edge: Color,
    val fill: Color,
    val track: Color,
    val clear: Color,
    val text: Color,
    val quiet: Color,
    val placeholder: Color,
    val field: Color,
    val fieldEdge: Color,
    val highlight: Color,
    val selection: Color,
    val destructive: Color,
    val on: Color,
    val dark: Boolean,
) {
    val overlayPanel: Color get() = if (panel.alpha < 1f) panel.compositeOver(page) else panel
    val ink: Color get() = if (dark) lerp(fill, Color.White, 0.18f) else lerp(fill, Color.Black, 0.08f)
    val disabled: Color get() = muted.copy(alpha = 0.48f)
    val restingThumb: Color get() = if (dark) track else Color.White
    val tabThumb: Color get() = Color.Black.copy(alpha = if (dark) 0.25f else 0.10f)
}

internal fun lgColors(dark: Boolean, accent: Color? = null): LgColors {
    return if (dark) LgColors(
        page = Color(0xFF0A0A0A),
        foreground = Color(0xFFFAFAFA),
        muted = Color(0xFFA1A1A6),
        line = Color(0xFF232326),
        panel = Color(0xFF141416),
        glass = Color(0xFF282828).copy(alpha = 0.62f),
        edge = Color.White.copy(alpha = 0.12f),
        fill = accent ?: Color(0xFF0091FF),
        track = Color(0xFFEBEBF5).copy(alpha = 0.30f),
        clear = Color.White.copy(alpha = 0.145f),
        text = Color.White,
        quiet = Color(0xFFEBEBF5).copy(alpha = 0.6f),
        placeholder = Color.White.copy(alpha = 0.66f),
        field = Color(0xFF6E6E6E).copy(alpha = 0.35f),
        fieldEdge = Color.Black.copy(alpha = 0.2f),
        highlight = Color(0xFFEBEBF5).copy(alpha = 0.13f),
        selection = Color.White.copy(alpha = 0.145f),
        destructive = Color(0xFFFF4245),
        on = Color(0xFF30D158),
        dark = true,
    ) else LgColors(
        page = Color.White,
        foreground = Color(0xFF0A0A0A),
        muted = Color(0xFF6B6B70),
        line = Color(0xFFE7E7EA),
        panel = Color(0xFFF6F6F7),
        glass = Color.White.copy(alpha = 0.55f),
        edge = Color.Black.copy(alpha = 0.105f),
        fill = accent ?: Color(0xFF0088FF),
        track = Color(0xFF787880).copy(alpha = 0.28f),
        clear = Color.Black.copy(alpha = 0.08f),
        text = Color.Black.copy(alpha = 0.88f),
        quiet = Color(0xFF3C3C43).copy(alpha = 0.6f),
        placeholder = Color.Black.copy(alpha = 0.5f),
        field = Color(0xFFFCFCFC).copy(alpha = 0.5f),
        fieldEdge = Color.Black.copy(alpha = 0.06f),
        highlight = Color(0xFF3C3C43).copy(alpha = 0.09f),
        selection = Color.Black.copy(alpha = 0.1f),
        destructive = Color(0xFFFF383C),
        on = Color(0xFF34C759),
        dark = false,
    )
}

internal val LocalLiquidColors = staticCompositionLocalOf { lgColors(false) }

@Composable
internal fun lg(): LgColors = LocalLiquidColors.current

@Composable
fun liquidOn(): Boolean = LocalUiPrefs.current.native

/** 给仍用系统文本、图表和颜色槽位的控件提供同一套配色。 */
internal fun Colors.withLiquid(c: LgColors): Colors = copy(
    primary = c.fill,
    onPrimary = Color.White,
    primaryVariant = c.ink,
    disabledPrimary = c.disabled,
    disabledOnPrimary = c.muted,
    disabledPrimaryButton = c.line,
    disabledOnPrimaryButton = c.muted,
    error = c.destructive,
    onError = Color.White,
    errorContainer = c.destructive.copy(alpha = 0.14f).compositeOver(c.panel),
    onErrorContainer = c.foreground,
    secondaryContainer = c.line,
    onSecondaryContainer = c.foreground,
    onSecondaryVariant = c.muted,
    tertiaryContainer = c.selection,
    tertiaryContainerVariant = c.selection,
    onTertiaryContainer = c.ink,
    background = c.page,
    onBackground = c.foreground,
    surface = c.page,
    onSurface = c.foreground,
    onSurfaceSecondary = c.foreground,
    onSurfaceVariantSummary = c.muted,
    onSurfaceVariantActions = c.ink,
    disabledOnSurface = c.disabled,
    surfaceContainer = c.panel,
    surfaceContainerHigh = lerp(c.panel, c.line, 0.4f),
    surfaceContainerHighest = c.line,
    onSurfaceContainer = c.foreground,
    onSurfaceContainerHigh = c.foreground,
    outline = c.edge,
    dividerLine = c.line,
    windowDimming = Color.Black.copy(alpha = if (c.dark) 0.56f else 0.32f),
    sliderBackground = c.track,
)

internal fun lgSpring(stiffness: Float, damping: Float): SpringSpec<Float> =
    spring(dampingRatio = damping / (2f * sqrt(stiffness)), stiffness = stiffness, visibilityThreshold = 0.001f)

internal object LgSprings {
    val settle = lgSpring(1024f, 58.9f)
    val drag = lgSpring(2500f, 94f)
    val lift = lgSpring(576f, 44.2f)
    val lower = lgSpring(676f, 47.8f)
    val switchMove = lgSpring(1000f, 80f)
    val switchLift = lgSpring(2000f, 80f)
    val press = lgSpring(515f, 27.3f)
    val release = lgSpring(250f, 11.8f)
    val sliderLift = lgSpring(2000f, 80f)
    val sheet = lgSpring(380f, 39f)
    val sheetThrown = lgSpring(380f, 31f)
    val dialog = lgSpring(520f, 42f)
    val menu = lgSpring(600f, 46f)
}

internal val LiquidEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
