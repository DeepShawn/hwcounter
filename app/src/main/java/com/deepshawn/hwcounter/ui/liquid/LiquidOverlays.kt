package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
                Modifier.widthIn(max = 480.dp).fillMaxWidth(0.9f).liquidSurface(PanelShape, elevated = true)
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
    val active = liquidOn()
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest, sheetState = sheetState,
        shape = if (active) SheetShape else androidx.compose.material3.BottomSheetDefaults.ExpandedShape,
        containerColor = if (active) lg().panel else androidx.compose.material3.BottomSheetDefaults.ContainerColor,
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
    if (liquidOn()) {
        // Actions can open another window. Dispose the menu in the same frame.
        if (!expanded) return
        val c = lg()
        androidx.compose.material3.DropdownMenu(
            true, onDismissRequest, shape = RoundedCornerShape(18.dp), containerColor = c.panel,
            shadowElevation = 6.dp, border = BorderStroke(0.5.dp, c.edge), content = content,
        )
    } else androidx.compose.material3.DropdownMenu(expanded, onDismissRequest, content = content)
}

@Composable
internal fun DatePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val active = liquidOn()
    androidx.compose.material3.DatePickerDialog(
        onDismissRequest, confirmButton, dismissButton = dismissButton,
        shape = if (active) PanelShape else DatePickerDefaults.shape,
        colors = if (active) DatePickerDefaults.colors(containerColor = lg().panel) else DatePickerDefaults.colors(),
        content = content,
    )
}

@Composable
internal fun DatePicker(state: DatePickerState) {
    androidx.compose.material3.DatePicker(
        state,
        colors = if (liquidOn()) DatePickerDefaults.colors(containerColor = lg().panel) else DatePickerDefaults.colors(),
    )
}

@Composable
internal fun TopAppBar(
    title: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    if (liquidOn()) {
        androidx.compose.material3.TopAppBar(
            title = title, navigationIcon = navigationIcon, actions = actions,
            modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 12.dp, vertical = 6.dp)
                .liquidSurface(RoundedCornerShape(22.dp)).heightIn(min = 54.dp),
            windowInsets = WindowInsets(0), expandedHeight = 54.dp,
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, titleContentColor = lg().foreground),
        )
    } else androidx.compose.material3.TopAppBar(title = title, navigationIcon = navigationIcon, actions = actions)
}
