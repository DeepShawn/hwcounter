package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.deepshawn.hwcounter.ui.theme.LocalUiPrefs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class LiquidMenuPosition(private val margin: Int, private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val end = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - popupContentSize.width else anchorBounds.left
        val below = anchorBounds.bottom + gap
        val above = anchorBounds.top - gap - popupContentSize.height
        val maxX = (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)
        val maxY = (windowSize.height - popupContentSize.height - margin).coerceAtLeast(margin)
        val y = when {
            below <= maxY -> below
            above >= margin -> above
            windowSize.height - anchorBounds.bottom > anchorBounds.top -> below
            else -> above
        }
        return IntOffset(end.coerceIn(margin, maxX), y.coerceIn(margin, maxY))
    }
}

@Composable
internal fun LiquidPopup(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = lg()
    val motion = LocalUiPrefs.current.motion
    val margin = with(LocalDensity.current) { 8.dp.roundToPx() }
    val gap = with(LocalDensity.current) { 5.dp.roundToPx() }
    val position = remember(margin, gap) { LiquidMenuPosition(margin, gap) }
    val height = (LocalConfiguration.current.screenHeightDp.dp * 0.62f).coerceAtMost(448.dp)
    val reveal = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(motion) { if (motion) reveal.animateTo(1f, LgSprings.menu) else reveal.snapTo(1f) }

    Popup(position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        CompositionLocalProvider(LocalContentColor provides c.text) {
            Column(
                Modifier.widthIn(min = 168.dp, max = 320.dp).heightIn(max = height)
                    .graphicsLayer {
                        val amount = reveal.value
                        alpha = amount.coerceIn(0f, 1f)
                        scaleX = 0.94f + 0.06f * amount
                        scaleY = scaleX
                        transformOrigin = TransformOrigin(0.5f, 0f)
                    }
                    .liquidSurface(RoundedCornerShape(19.dp), tint = c.overlayPanel, elevated = true)
                    .verticalScroll(rememberScrollState(), overscrollEffect = null),
                content = content,
            )
        }
    }
}

@Composable
internal fun LiquidBottomPanel(
    onDismiss: () -> Unit,
    title: String = "面板",
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = lg()
    val motion = LocalUiPrefs.current.motion
    val close by rememberUpdatedState(onDismiss)
    val scope = rememberCoroutineScope()
    val opening = remember { Animatable(if (motion) 1f else 0f) }
    var distance by remember { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(motion) { if (motion) opening.animateTo(0f, LgSprings.sheet) else opening.snapTo(0f) }

    fun returnToRest() {
        settling?.cancel()
        if (!motion) distance = 0f
        else settling = scope.launch { Animatable(distance).animateTo(0f, LgSprings.sheetThrown) { distance = value } }
    }

    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize()
                .background(Color.Black.copy(alpha = if (c.dark) 0.58f else 0.32f))
                .clickable(interactionSource = null, indication = null, onClickLabel = "关闭面板") { close() })
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.BottomCenter) {
                CompositionLocalProvider(LocalContentColor provides c.text) {
                    Column(
                        Modifier.widthIn(max = 600.dp).fillMaxWidth().heightIn(max = maxHeight)
                            .graphicsLayer { translationY = size.height * opening.value.coerceAtLeast(0f) + distance }
                            .liquidSurface(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), tint = c.overlayPanel, elevated = true)
                            .semantics { paneTitle = title; dismiss { close(); true } }
                            // Keep the scrim behind empty areas of the panel without consuming its children's input.
                            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
                        verticalArrangement = Arrangement.Top,
                    ) {
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = 32.dp)
                                .semantics { contentDescription = "面板拖动条" }
                                .pointerInput(motion) {
                                    detectVerticalDragGestures(
                                        onDragStart = { settling?.cancel() },
                                        onVerticalDrag = { event, delta -> event.consume(); distance = (distance + delta).coerceAtLeast(0f) },
                                        onDragCancel = { returnToRest() },
                                        onDragEnd = { if (distance >= 74.dp.toPx()) close() else returnToRest() },
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) { Box(Modifier.size(36.dp, 5.dp).background(c.track, CircleShape)) }
                        content()
                    }
                }
            }
        }
    }
}
