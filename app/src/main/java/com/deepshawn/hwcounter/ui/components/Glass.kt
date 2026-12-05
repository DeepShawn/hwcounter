package com.deepshawn.hwcounter.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.deepshawn.hwcounter.ui.liquid.LgSegmentedControl
import com.deepshawn.hwcounter.ui.liquid.liquidSurface
import com.deepshawn.hwcounter.ui.theme.LocalExtra
import com.deepshawn.hwcounter.ui.theme.LocalUiPrefs
import com.kyant.backdrop.Backdrop

/** 悬浮控件使用这层内容做玻璃取样。 */
val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }
val LocalGlassBg = staticCompositionLocalOf<Backdrop?> { null }
val LocalBottomInset = staticCompositionLocalOf { 0.dp }

@Composable
fun Modifier.glass(
    shape: Shape = RoundedCornerShape(28.dp),
    backdrop: Backdrop? = LocalBackdrop.current,
    tint: Color = MaterialTheme.colorScheme.surfaceContainer,
    refraction: Dp = 18.dp,
    elevated: Boolean = true,
): Modifier = liquidSurface(shape, tint, backdrop, frost = 6.dp, depth = refraction, elevated = elevated)

/** 页面底色和柔光共用缓存，滚动时直接绘制。 */
@Composable
fun GlassBackground(modifier: Modifier = Modifier) {
    val surface = MaterialTheme.colorScheme.surface
    val extra = LocalExtra.current
    val opacity = if (extra.isDark) 0.24f else 0.16f
    val first = extra.gradient.first()
    val last = extra.gradient.last()
    Box(modifier.background(surface).drawWithCache {
        val radius = size.width.coerceAtLeast(1f)
        val top = Brush.radialGradient(listOf(first.copy(alpha = opacity), Color.Transparent), Offset(size.width * 0.14f, 0f), radius)
        val bottom = Brush.radialGradient(listOf(last.copy(alpha = opacity), Color.Transparent), Offset(size.width * 0.92f, size.height * 0.84f), radius)
        onDrawBehind { drawRect(top); drawRect(bottom) }
    })
}

/** 行内卡片共用柔光背景，每张卡片只需要画玻璃底色和边框。 */
@Composable
fun Modifier.glassPanel(
    shape: Shape = RoundedCornerShape(18.dp),
    tint: Color = MaterialTheme.colorScheme.surfaceContainer,
): Modifier = liquidSurface(shape, tint, inline = LocalGlassBg.current != null)

@Composable
fun rowTint(): Color {
    val color = MaterialTheme.colorScheme.surfaceContainer
    return if (LocalGlassBg.current != null && LocalUiPrefs.current.glassOn) color.copy(alpha = 0.88f) else color
}

@Composable
fun HCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    radius: Dp = (LocalExtra.current.corner + 4).dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val surface = modifier.appear().glassPanel(RoundedCornerShape(radius))
    Column(
        if (onClick == null && onLongClick == null) surface.smoothSize()
        else surface.combinedClickable(onClick = onClick ?: {}, onLongClick = onLongClick).smoothSize(),
        content = content,
    )
}

@Composable
fun HTabs(tabs: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, height: Dp = 40.dp) {
    val size = when { height >= 36.dp -> 40.dp; height >= 30.dp -> 32.dp; else -> 28.dp }
    LgSegmentedControl(tabs, selected, onSelect, modifier.fillMaxWidth(), size)
}
