package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepshawn.hwcounter.ui.theme.LocalUiPrefs
import kotlinx.coroutines.delay

@Composable
internal fun LiquidNoticeHost(host: SnackbarHostState) {
    val notice = host.currentSnackbarData ?: return
    val accessibility = LocalAccessibilityManager.current
    val message = notice.visuals
    val duration = when (message.duration) {
        SnackbarDuration.Short -> 4_000L
        SnackbarDuration.Long -> 10_000L
        SnackbarDuration.Indefinite -> Long.MAX_VALUE
    }
    val timeout = accessibility?.calculateRecommendedTimeoutMillis(duration, containsText = true, containsControls = message.actionLabel != null) ?: duration
    val c = lg()
    val motion = LocalUiPrefs.current.motion
    val opening = remember(notice) { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(notice, motion) { if (motion) opening.animateTo(1f, LgSprings.dialog) else opening.snapTo(1f) }
    LaunchedEffect(notice, timeout) {
        if (timeout != Long.MAX_VALUE) {
            delay(timeout)
            notice.dismiss()
        }
    }
    Row(
        Modifier.padding(horizontal = 18.dp, vertical = 6.dp).widthIn(max = 520.dp).fillMaxWidth()
            .graphicsLayer { alpha = opening.value.coerceIn(0f, 1f); translationY = (1f - opening.value) * 8.dp.toPx() }
            .liquidSurface(RoundedCornerShape(19.dp), tint = c.overlayPanel, elevated = true)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message.message, Modifier.weight(1f).padding(vertical = 6.dp), fontSize = 14.sp, color = c.text)
        message.actionLabel?.let { LgButton(it, notice::performAction, size = 32.dp, tint = c.ink) }
    }
}
