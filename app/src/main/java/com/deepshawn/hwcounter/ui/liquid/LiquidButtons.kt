package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButtonColors
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 作业通按钮与开关的交互入口。 */

// ---------- miuix 的 TextButton(text, onClick, ...) ----------

@Composable
fun TextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = MiuixButtonDefaults.CornerRadius,
    minWidth: Dp = MiuixButtonDefaults.MinWidth,
    minHeight: Dp = MiuixButtonDefaults.MinHeight,
    colors: TextButtonColors = MiuixButtonDefaults.textButtonColors(),
    insideMargin: PaddingValues = MiuixButtonDefaults.InsideMargin,
) {
    if (!liquidOn()) {
        top.yukonga.miuix.kmp.basic.TextButton(
            text, onClick, modifier, enabled,
            cornerRadius = cornerRadius, minWidth = minWidth, minHeight = minHeight, colors = colors, insideMargin = insideMargin,
        )
        return
    }
    val plain = colors == MiuixButtonDefaults.textButtonColors()
    val primary = colors == MiuixButtonDefaults.textButtonColorsPrimary()
    val danger = colors.color == MiuixTheme.colorScheme.error
    // miuix 的按钮大多 38–44 高；LiquidUI 只有 28 / 32 / 40 三档
    val size = when { minHeight <= 30.dp -> 28.dp; minHeight <= 36.dp -> 32.dp; else -> maxOf(minHeight, 40.dp) }
    LgButton(
        text = text, onClick = onClick, modifier = modifier.widthIn(min = minWidth), enabled = enabled,
        variant = if (plain || danger) LgVariant.Glass else LgVariant.Filled,
        destructive = danger,
        tint = if (plain || primary || danger) null else colors.color,
        size = size,
        contentPadding = insideMargin.takeUnless { it == MiuixButtonDefaults.InsideMargin },
    )
}

// ---------- Material 的按钮 ----------

/** Material Button：实心强调色 */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = androidx.compose.material3.ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    if (!liquidOn()) androidx.compose.material3.Button(onClick, modifier, enabled, contentPadding = contentPadding, content = content)
    else LgButton(onClick, modifier, enabled, LgVariant.Filled, contentPadding = native(contentPadding), content = content)
}

/** FilledTonalButton：玻璃按钮 */
@Composable
fun FilledTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = androidx.compose.material3.ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    if (!liquidOn()) androidx.compose.material3.FilledTonalButton(onClick, modifier, enabled, contentPadding = contentPadding, content = content)
    else LgButton(onClick, modifier, enabled, LgVariant.Glass, contentPadding = native(contentPadding), content = content)
}

/** OutlinedButton：玻璃按钮 */
@Composable
fun OutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = androidx.compose.material3.ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    if (!liquidOn()) androidx.compose.material3.OutlinedButton(onClick, modifier, enabled, contentPadding = contentPadding, content = content)
    else LgButton(onClick, modifier, enabled, LgVariant.Glass, contentPadding = native(contentPadding), content = content)
}

/** Material TextButton（多在对话框里）：玻璃按钮 */
@Composable
fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = androidx.compose.material3.ButtonDefaults.TextButtonContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    if (!liquidOn()) androidx.compose.material3.TextButton(onClick, modifier, enabled, contentPadding = contentPadding, content = content)
    else LgButton(onClick, modifier, enabled, LgVariant.Glass, contentPadding = native(contentPadding), content = content)
}

/** 页面特意给的内边距（比如 0）照用，Material 的默认值换成 LiquidUI 自己的 */
private fun native(p: PaddingValues): PaddingValues? =
    if (p == androidx.compose.material3.ButtonDefaults.ContentPadding || p == androidx.compose.material3.ButtonDefaults.TextButtonContentPadding) null else p

// ---------- 开关 ----------

/** Material Switch */
@Composable
fun Switch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    if (!liquidOn()) androidx.compose.material3.Switch(checked, onCheckedChange, modifier, enabled = enabled)
    else LgSwitch(checked, onCheckedChange, modifier, enabled)
}

/** miuix 的 SuperSwitch：标题、说明，右边一个开关，整行可点 */
@Composable
fun SuperSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    insideMargin: PaddingValues = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.InsideMargin,
    enabled: Boolean = true,
) {
    if (!liquidOn()) {
        top.yukonga.miuix.kmp.extra.SuperSwitch(
            checked = checked, onCheckedChange = { v -> onCheckedChange?.invoke(v) }, title = title, modifier = modifier,
            summary = summary, insideMargin = insideMargin, enabled = enabled,
        )
        return
    }
    val c = lg()
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onCheckedChange != null) Modifier.toggleable(
                checked, interaction, LocalIndication.current, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange,
            ) else Modifier)
            .alpha(if (enabled) 1f else 0.5f)
            .padding(insideMargin),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            androidx.compose.material3.Text(title, fontSize = 16.sp, color = c.foreground)
            if (!summary.isNullOrEmpty()) androidx.compose.material3.Text(
                summary, fontSize = 13.sp, color = c.muted, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        LgSwitch(checked, onCheckedChange, enabled = enabled, embedded = true, interaction = interaction)
    }
}
