package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun Modifier.controlClick(
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier {
    val native = liquidOn()
    val target = if (native && enabled) pointerHoverIcon(PointerIcon.Hand) else this
    return target.clickable(enabled = enabled, onClickLabel = onClickLabel, role = if (native) role ?: Role.Button else role, onClick = onClick)
}

@Composable
internal fun Modifier.controlLongClick(
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: Role? = null,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onDoubleClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier {
    val native = liquidOn()
    val target = if (native && enabled) pointerHoverIcon(PointerIcon.Hand) else this
    return target.combinedClickable(
        enabled = enabled, onClickLabel = onClickLabel, role = if (native) role ?: Role.Button else role,
        onLongClickLabel = onLongClickLabel, onLongClick = onLongClick, onDoubleClick = onDoubleClick, onClick = onClick,
    )
}

@Composable
internal fun Modifier.controlSelect(
    selected: Boolean,
    enabled: Boolean = true,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier {
    val native = liquidOn()
    val target = if (native && enabled) pointerHoverIcon(PointerIcon.Hand) else this
    return target.selectable(selected = selected, enabled = enabled, role = if (native) role ?: Role.RadioButton else role, onClick = onClick)
}

/** LiquidUI feedback for list rows, cards, and other controls using Compose's click semantics. */
internal data class LiquidIndication(
    private val tint: Color,
    private val focusColor: Color,
    private val motion: Boolean,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): Modifier.Node =
        LiquidInteractionNode(interactionSource, tint, focusColor, motion)
}

private class LiquidInteractionNode(
    private val interactions: InteractionSource,
    private val tint: Color,
    private val focusColor: Color,
    motion: Boolean,
) : Modifier.Node(), DrawModifierNode {
    private val animated = if (motion) Animatable(0f) else null
    private var animation: Job? = null
    private var amount by mutableStateOf(0f)
    private var focused by mutableStateOf(false)

    override fun onAttach() {
        coroutineScope.launch {
            var press: PressInteraction.Press? = null
            var hover: HoverInteraction.Enter? = null
            var focus: FocusInteraction.Focus? = null
            interactions.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> press = interaction
                    is PressInteraction.Release -> if (press == interaction.press) press = null
                    is PressInteraction.Cancel -> if (press == interaction.press) press = null
                    is HoverInteraction.Enter -> hover = interaction
                    is HoverInteraction.Exit -> if (hover == interaction.enter) hover = null
                    is FocusInteraction.Focus -> focus = interaction
                    is FocusInteraction.Unfocus -> if (focus == interaction.focus) focus = null
                }
                focused = focus != null
                val target = when {
                    press != null -> 1f
                    hover != null -> 0.45f
                    else -> 0f
                }
                if (animated == null) {
                    amount = target
                } else if (animated.targetValue != target || animation?.isActive != true && animated.value != target) {
                    animation?.cancel()
                    animation = launch { animated.animateTo(target, if (press != null) LgSprings.press else LgSprings.release) }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val strength = (animated?.value ?: amount).coerceIn(0f, 1f)
        if (size.minDimension <= 0f) return
        val corner = CornerRadius(minOf(14.dp.toPx(), size.minDimension / 2f))
        if (strength > 0f) drawRoundRect(tint.copy(alpha = tint.alpha * strength), cornerRadius = corner)
        if (focused) {
            val inset = 0.75.dp.toPx()
            if (size.minDimension > inset * 2f) drawRoundRect(
                focusColor, Offset(inset, inset), Size(size.width - inset * 2f, size.height - inset * 2f),
                corner, style = Stroke(1.5.dp.toPx()),
            )
        }
    }
}
