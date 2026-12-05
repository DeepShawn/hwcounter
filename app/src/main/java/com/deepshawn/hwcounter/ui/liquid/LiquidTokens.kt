package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.deepshawn.hwcounter.ui.theme.LocalExtra
import com.deepshawn.hwcounter.ui.theme.LocalUiPrefs
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.sqrt

/*
 * 原生 LiquidUI 样式（安卓版）：按 DeepShawn/LiquidUI（Glisse，React）的组件一比一复刻。
 * 颜色取自它的 styles.css（浅色 / 深色两套 --lg-* 变量），弹簧取自 spring.ts 和各组件里的刚度 / 阻尼。
 * 网页版直接用 React 组件（web/vendor/liquidui），这里是同一套外观和手感的 Compose 版本。
 */

/** 设置里打开了“原生 LiquidUI 样式” */
@Composable
fun liquidOn(): Boolean = LocalUiPrefs.current.native

@Immutable
data class LgColors(
    val foreground: Color,
    val muted: Color,
    val fieldGlass: Color,
    val fieldGlassActive: Color,
    val fieldOutline: Color,
    val fieldShade: Color,
    val fieldInner: Color,
    val drop: Color,
    val tabSelection: Color,
    val tabWell: Color,
    /** 选中标签的颜色：--lg-fill 混入 --lg-tab-vivid */
    val tabSelected: Color,
    val lens: Color,
    val lensDrop: Color,
    val segmentTrack: Color,
    val segmentThumb: Color,
    val segmentLabel: Color,
    val segmentLens: Color,
    val track: Color,
    val on: Color,
    val fill: Color,
    val destructive: Color,
    /** 浅色页面：选中的透镜沉到标签下面、边缘更亮（--lg-lens-shine < 0） */
    val light: Boolean,
)

private fun rgb(r: Int, g: Int, b: Int, a: Float = 1f) = Color(r / 255f, g / 255f, b / 255f, a)

/** styles.css 里的两套颜色；[fill] 是强调色（默认 #0088ff / #0091ff，其它配色用主题主色，和网页版一样） */
fun lgColors(dark: Boolean, fill: Color? = null): LgColors {
    val f = fill ?: if (dark) Color(0xFF0091FF) else Color(0xFF0088FF)
    return if (!dark) LgColors(
        foreground = rgb(0, 0, 0, 0.88f),
        muted = rgb(60, 60, 67, 0.6f),
        fieldGlass = rgb(252, 252, 252, 0.5f),
        fieldGlassActive = rgb(236, 236, 240, 0.8f),
        fieldOutline = rgb(0, 0, 0, 0.06f),
        fieldShade = rgb(0, 0, 0, 0.07f),
        fieldInner = rgb(0, 0, 0, 0.018f),
        drop = rgb(0, 0, 0, 0.06f),
        tabSelection = rgb(0, 0, 0, 0.1f),
        tabWell = Color.Transparent,
        tabSelected = lerp(f, Color.Black, 0.08f),
        lens = rgb(0, 0, 0, 0.03f),
        lensDrop = rgb(0, 0, 0, 0.11f),
        segmentTrack = rgb(118, 118, 128, 0.12f),
        segmentThumb = Color.White,
        segmentLabel = Color.Black,
        segmentLens = rgb(0, 0, 0, 0.03f),
        track = rgb(59, 59, 66, 0.3f),
        on = Color(0xFF34C759),
        fill = f,
        destructive = Color(0xFFFF383C),
        light = true,
    ) else LgColors(
        foreground = Color.White,
        muted = rgb(235, 235, 245, 0.6f),
        fieldGlass = rgb(110, 110, 110, 0.35f),
        fieldGlassActive = rgb(150, 150, 150, 0.4f),
        fieldOutline = rgb(0, 0, 0, 0.2f),
        fieldShade = rgb(0, 0, 0, 0.2f),
        fieldInner = Color.Transparent,
        drop = Color.Transparent,
        tabSelection = Color.Transparent,
        tabWell = rgb(0, 0, 0, 0.25f),
        tabSelected = lerp(f, Color.White, 0.18f),
        lens = rgb(255, 255, 255, 0.055f),
        lensDrop = Color.Transparent,
        segmentTrack = Color.Transparent,
        segmentThumb = rgb(235, 235, 245, 0.3f),
        segmentLabel = Color.White,
        segmentLens = Color.Transparent,
        track = rgb(235, 235, 245, 0.3f),
        on = Color(0xFF30D158),
        fill = f,
        destructive = Color(0xFFFF4245),
        light = false,
    )
}

/** 当前主题下的 LiquidUI 颜色：默认的澎湃蓝用 LiquidUI 自己的蓝，其它配色用主题主色 */
@Composable
fun lg(): LgColors {
    val extra = LocalExtra.current
    val fill = if (extra.palette.key == "hyper") null else MiuixTheme.colorScheme.primary
    return lgColors(extra.isDark, fill)
}

/**
 * spring.ts 的弹簧（质量 1，刚度 k、阻尼 c）换成 Compose 的写法：阻尼比 = c / (2√k)。
 * 两边都是同一个解析解，所以轨迹一样。
 */
fun <T> lgSpring(stiffness: Float, damping: Float, visibility: T? = null): SpringSpec<T> =
    spring(dampingRatio = damping / (2f * sqrt(stiffness)), stiffness = stiffness, visibilityThreshold = visibility)

/** 各组件里的弹簧参数（刚度, 阻尼） */
internal object LgSprings {
    // segments.tsx：REST = 滑块 / 浮起，DRAG = 拖动时
    val restX = 1024f to 58.9f
    val restLift = 676f to 47.8f
    val dragX = 2500f to 94f
    val dragLift = 576f to 44.2f
    // switch.tsx
    val switchMove = 1000f to 80f
    val switchLift = 2000f to 80f
    // press.ts：手指按下 / 松开
    val press = 515f to 27.3f
    val release = 250f to 11.8f
    const val PRESS_GROW = 15f
}

/** hold.ts：手指停留这么久（毫秒）以后，触摸归控件而不是页面滚动 */
internal const val HOLD_MS = 150L

internal fun unit(v: Float) = v.coerceIn(0f, 1f)
