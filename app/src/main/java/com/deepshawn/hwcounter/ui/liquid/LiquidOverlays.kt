package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val PanelShape = RoundedCornerShape(24.dp)
private val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    if (!liquidOn()) {
        androidx.compose.material3.AlertDialog(onDismissRequest, confirmButton, dismissButton = dismissButton, title = title, text = text)
        return
    }
    LiquidDialog(onDismissRequest) {
        if (title != null) ProvideTextStyle(MaterialTheme.typography.titleLarge, content = title)
        if (text != null) {
            CompositionLocalProvider(LocalContentColor provides lg().muted) {
                ProvideTextStyle(MaterialTheme.typography.bodyMedium, content = text)
            }
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            dismissButton?.invoke()
            confirmButton()
        }
    }
}

@Composable
internal fun SuperDialog(
    show: Boolean,
    title: String,
    summary: String? = null,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (!liquidOn()) {
        top.yukonga.miuix.kmp.extra.SuperDialog(show = show, title = title, summary = summary, onDismissRequest = onDismissRequest) { content() }
        return
    }
    if (!show) return
    LiquidDialog(onDismissRequest) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        if (!summary.isNullOrBlank()) Text(summary, style = MaterialTheme.typography.bodyMedium, color = lg().muted)
        content()
    }
}

@Composable
private fun LiquidDialog(onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalContentColor provides lg().foreground) {
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth(0.9f).liquidSurface(PanelShape, tint = lg().overlayPanel, elevated = true)
                    .verticalScroll(rememberScrollState(), overscrollEffect = null).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }
}

@Composable
internal fun ModalBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!liquidOn()) {
        androidx.compose.material3.ModalBottomSheet(onDismissRequest, sheetState = sheetState, content = content)
        return
    }
    val c = lg()
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest, sheetState = sheetState,
        shape = SheetShape, containerColor = c.overlayPanel, contentColor = c.foreground, scrimColor = MaterialTheme.colorScheme.scrim,
        dragHandle = {
            Box(Modifier.padding(vertical = 12.dp).size(36.dp, 5.dp).background(c.track, CircleShape))
        },
        content = content,
    )
}

@Composable
internal fun SuperBottomSheet(
    show: Boolean,
    title: String,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (!liquidOn()) {
        top.yukonga.miuix.kmp.extra.SuperBottomSheet(show = show, title = title, onDismissRequest = onDismissRequest, content = content)
        return
    }
    if (!show) return
    ModalBottomSheet(onDismissRequest, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text(
            title, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
            color = lg().foreground, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge,
        )
        content()
    }
}

@Composable
internal fun DropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!liquidOn()) {
        androidx.compose.material3.DropdownMenu(expanded, onDismissRequest, content = content)
        return
    }
    // 关闭菜单后，菜单项可以立刻打开新的弹层。
    if (!expanded) return
    val c = lg()
    androidx.compose.material3.DropdownMenu(
        true, onDismissRequest, shape = RoundedCornerShape(18.dp), containerColor = c.overlayPanel,
        shadowElevation = 6.dp, border = BorderStroke(0.5.dp, c.edge), content = content,
    )
}

@Composable
internal fun DropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    selected: Boolean? = null,
    destructive: Boolean = false,
) {
    if (!liquidOn()) {
        androidx.compose.material3.DropdownMenuItem(text, onClick, leadingIcon = leadingIcon, trailingIcon = trailingIcon)
        return
    }
    val c = lg()
    val ink = when {
        destructive -> c.destructive
        selected == true -> c.ink
        else -> c.foreground
    }
    val action = if (selected != null) Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick)
        else Modifier.clickable(role = Role.Button, onClick = onClick)
    Row(
        Modifier.widthIn(min = 156.dp, max = 320.dp).fillMaxWidth().padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(12.dp)).background(if (selected == true) c.selection else Color.Transparent)
            .then(action).heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides ink) {
            leadingIcon?.invoke()
            Box(Modifier.weight(1f)) { ProvideTextStyle(MaterialTheme.typography.bodyMedium, content = text) }
            trailingIcon?.invoke()
        }
    }
}

@Composable
internal fun DatePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!liquidOn()) {
        androidx.compose.material3.DatePickerDialog(onDismissRequest, confirmButton, dismissButton = dismissButton, content = content)
        return
    }
    AlertDialog(
        onDismissRequest, confirmButton, dismissButton,
        title = { Text("选择日期") }, text = { Column(content = content) },
    )
}

@Composable
internal fun TopAppBar(
    title: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    if (!liquidOn()) {
        androidx.compose.material3.TopAppBar(title = title, navigationIcon = navigationIcon, actions = actions)
        return
    }
    Row(
        Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth()
            .liquidSurface(RoundedCornerShape(22.dp)).heightIn(min = 54.dp).padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        navigationIcon()
        Box(Modifier.weight(1f)) { ProvideTextStyle(MaterialTheme.typography.titleLarge, content = title) }
        actions()
    }
}
