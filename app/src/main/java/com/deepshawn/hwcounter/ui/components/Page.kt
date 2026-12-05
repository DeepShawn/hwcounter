package com.deepshawn.hwcounter.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.deepshawn.hwcounter.ui.LocalKit
import com.deepshawn.hwcounter.ui.liquid.IconButton
import com.deepshawn.hwcounter.ui.liquid.SmallTitle
import com.deepshawn.hwcounter.ui.liquid.lg
import com.deepshawn.hwcounter.ui.liquid.liquidSurface
import com.deepshawn.hwcounter.ui.theme.LocalUiPrefs
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

/** 带滚动标题和悬浮操作的 LiquidUI 列表页面。 */
@Composable
fun LiquidPage(
    title: String,
    modifier: Modifier = Modifier,
    largeTitle: String = title,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    extraBottom: Dp = 0.dp,
    floating: @Composable BoxScope.(Backdrop?) -> Unit = {},
    swipe: Triple<Int, Int, (Int) -> Unit>? = null,
    content: LazyListScope.() -> Unit,
) {
    val glassEnabled = LocalUiPrefs.current.glassOn
    val background = LocalGlassBg.current
    val surface = if (background != null && glassEnabled) Color.Transparent else MaterialTheme.colorScheme.surface
    val pageBackdrop = rememberLayerBackdrop()
    val barBackdrop = when {
        !glassEnabled -> null
        background == null -> pageBackdrop
        else -> rememberCombinedBackdrop(background, pageBackdrop)
    }
    val glass = pageBackdrop.takeIf { glassEnabled }
    val bottom = LocalBottomInset.current + extraBottom
    val threshold = with(LocalDensity.current) { 48.dp.roundToPx() }
    val collapsed by remember(listState, threshold) {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset >= threshold }
    }
    val entrance = remember(swipe?.second) { PageEntrance(System.currentTimeMillis()) }

    CompositionLocalProvider(LocalPageEntrance provides entrance) {
        Box(modifier.fillMaxSize().then(if (swipe != null) Modifier.swipeToSwitch(swipe.first, swipe.second, swipe.third) else Modifier)) {
            Scaffold(
                containerColor = surface,
                contentWindowInsets = WindowInsets(0),
                topBar = { LiquidPageBar(if (collapsed) title else largeTitle, barBackdrop, onBack, actions) },
            ) { padding ->
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize()
                        .then(if (glass == null) Modifier else Modifier.layerBackdrop(glass)).background(surface),
                    contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = bottom + 12.dp),
                    content = content,
                )
            }
            CompositionLocalProvider(LocalBackdrop provides glass) { floating(glass) }
        }
    }
}

@Composable
private fun LiquidPageBar(title: String, backdrop: Backdrop?, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit) {
    val c = lg()
    Row(
        Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth()
            .liquidSurface(RoundedCornerShape(22.dp), c.panel, backdrop, frost = 6.dp)
            .heightIn(min = 52.dp).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = c.foreground)
        }
        Text(
            title, Modifier.weight(1f).padding(start = if (onBack == null) 10.dp else 2.dp),
            style = MaterialTheme.typography.titleLarge, color = c.foreground, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        actions()
    }
}

fun LazyListScope.group(title: String?, key: String? = null, content: @Composable ColumnScope.() -> Unit) {
    item(key = key) {
        Column {
            if (title != null) SmallTitle(title)
            HCard(Modifier.padding(horizontal = 12.dp).padding(bottom = 6.dp).fillMaxWidth(), content = content)
        }
    }
}

@Composable
fun popNav(): () -> Unit {
    val kit = LocalKit.current
    return { kit.nav.pop() }
}
