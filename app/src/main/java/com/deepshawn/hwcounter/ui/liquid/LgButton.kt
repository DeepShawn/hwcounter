package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepshawn.hwcounter.ui.theme.LocalUiPrefs

internal enum class LgVariant { Glass, Filled }

/** 胶囊大小和按压弹簧来自 LiquidUI 原生按钮。点击由 Compose 处理。 */
@Composable
internal fun LgButton(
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
    val prefs = LocalUiPrefs.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val filled = variant == LgVariant.Filled || destructive
    val ink = if (destructive) c.destructive else tint ?: c.fill
    val base = if (filled) ink else if (prefs.glassOn) c.field else c.panel
    val fg = if (filled) Color.White else tint ?: c.text
    val motion = if (prefs.motion) {
        animateFloatAsState(
            if (pressed) 1f else 0f,
            if (pressed) LgSprings.press else LgSprings.release,
            label = "LiquidUI button lift",
        )
    } else null
    val pad = if (size <= 32.dp) 12.dp else 16.dp

    Row(
        modifier
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .then(if (motion != null) Modifier.graphicsLayer {
                val grow = 1f + motion.value * 15.dp.toPx() / maxOf(this.size.width, this.size.height, 1f)
                scaleX = grow
                scaleY = grow
            } else Modifier)
            .defaultMinSize(minWidth = size, minHeight = size)
            .clip(CircleShape)
            .background(when {
                pressed -> lerp(base, if (filled || !c.dark) Color.Black else Color.White, 0.10f)
                hovered -> lerp(base, if (filled || !c.dark) Color.Black else Color.White, 0.05f)
                else -> base
            })
            .border(
                if (focused) 1.5.dp else 0.6.dp,
                if (focused) c.fill else if (filled) Color.White.copy(alpha = 0.20f) else c.fieldEdge,
                CircleShape,
            )
            .padding(contentPadding ?: PaddingValues(horizontal = pad, vertical = 4.dp)),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides fg) {
            ProvideTextStyle(TextStyle(fontSize = if (size <= 32.dp) 13.sp else 14.sp, fontWeight = FontWeight.Medium)) {
                content()
            }
        }
    }
}

@Composable
internal fun LgButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    variant: LgVariant = LgVariant.Glass,
    destructive: Boolean = false,
    tint: Color? = null,
    size: Dp = 40.dp,
    contentPadding: PaddingValues? = null,
) = LgButton(onClick, modifier, enabled, variant, destructive, tint, size, contentPadding) {
    Text(text)
}
