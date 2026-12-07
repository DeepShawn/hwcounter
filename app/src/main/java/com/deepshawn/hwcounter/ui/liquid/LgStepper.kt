package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.deepshawn.hwcounter.ui.theme.LocalUiPrefs
import kotlinx.coroutines.delay

@Composable
internal fun LgStepper(
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier,
    canDecrease: Boolean = true,
    canIncrease: Boolean = true,
) {
    val c = lg()
    val glass = LocalUiPrefs.current.glassOn
    Row(modifier.liquidSurface(CircleShape, tint = if (glass) c.field else c.panel), verticalAlignment = Alignment.CenterVertically) {
        StepHalf(false, canDecrease, onDecrease)
        Box(Modifier.width(1.dp).height(16.dp).background(c.line))
        StepHalf(true, canIncrease, onIncrease)
    }
}

@Composable
private fun StepHalf(increase: Boolean, enabled: Boolean, onStep: () -> Unit) {
    val c = lg()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val step by rememberUpdatedState(onStep)
    var repeated by remember { mutableStateOf(false) }
    LaunchedEffect(source) {
        source.interactions.collect { if (it is PressInteraction.Cancel) repeated = false }
    }
    LaunchedEffect(pressed, enabled) {
        if (!pressed || !enabled) return@LaunchedEffect
        repeated = false
        delay(430)
        while (true) {
            repeated = true
            step()
            delay(100)
        }
    }
    Box(
        Modifier.size(43.dp, 44.dp)
            .clickable(source, indication = androidx.compose.foundation.LocalIndication.current, enabled = enabled, role = Role.Button) {
                if (!repeated) step()
                repeated = false
            }
            .semantics { contentDescription = if (increase) "增加" else "减少" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(16.dp)) {
            val ink = if (enabled) c.text else c.quiet
            val reach = 4.5.dp.toPx()
            val stroke = 1.8.dp.toPx()
            drawLine(ink, center - Offset(reach, 0f), center + Offset(reach, 0f), stroke, StrokeCap.Round)
            if (increase) drawLine(ink, center - Offset(0f, reach), center + Offset(0f, reach), stroke, StrokeCap.Round)
        }
    }
}
