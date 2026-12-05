package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

@Composable
internal fun OutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    textStyle: TextStyle = LocalTextStyle.current,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val colors = if (liquidOn()) {
        val c = lg()
        OutlinedTextFieldDefaults.colors(
            focusedContainerColor = c.panel,
            unfocusedContainerColor = c.panel,
            focusedBorderColor = c.fill,
            unfocusedBorderColor = c.edge,
            focusedTextColor = c.foreground,
            unfocusedTextColor = c.foreground,
            focusedPlaceholderColor = c.muted,
            unfocusedPlaceholderColor = c.muted,
            focusedLabelColor = c.ink,
            unfocusedLabelColor = c.muted,
            cursorColor = c.fill,
        )
    } else OutlinedTextFieldDefaults.colors()
    androidx.compose.material3.OutlinedTextField(
        value, onValueChange, modifier,
        label = label, placeholder = placeholder, leadingIcon = leadingIcon, trailingIcon = trailingIcon,
        singleLine = singleLine, minLines = minLines, maxLines = maxLines, textStyle = textStyle,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, visualTransformation = visualTransformation,
        shape = if (liquidOn()) fieldShape(singleLine) else OutlinedTextFieldDefaults.shape, colors = colors,
    )
}

@Composable
internal fun TextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
    useLabelAsPlaceholder: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    cornerRadius: Dp = 16.dp,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    if (liquidOn()) {
        OutlinedTextField(
            value, onValueChange, modifier,
            label = if (label.isEmpty() || useLabelAsPlaceholder) null else ({ Text(label) }),
            placeholder = if (label.isNotEmpty() && useLabelAsPlaceholder) ({ Text(label) }) else null,
            leadingIcon = leadingIcon, trailingIcon = trailingIcon, singleLine = singleLine, minLines = minLines, maxLines = maxLines,
            keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        )
    } else {
        top.yukonga.miuix.kmp.basic.TextField(
            value, onValueChange, modifier, label = label, useLabelAsPlaceholder = useLabelAsPlaceholder,
            leadingIcon = leadingIcon, trailingIcon = trailingIcon, singleLine = singleLine, minLines = minLines, maxLines = maxLines,
            cornerRadius = cornerRadius, keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        )
    }
}

@Composable
internal fun TextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: @Composable () -> Unit,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    shape: Shape = TextFieldDefaults.shape,
    colors: TextFieldColors = TextFieldDefaults.colors(),
    singleLine: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    if (liquidOn()) {
        OutlinedTextField(
            value, onValueChange, modifier, placeholder = placeholder, singleLine = singleLine,
            leadingIcon = leadingIcon, trailingIcon = trailingIcon, keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        )
    } else {
        androidx.compose.material3.TextField(
            value, onValueChange, modifier, placeholder = placeholder, shape = shape, colors = colors, singleLine = singleLine,
            leadingIcon = leadingIcon, trailingIcon = trailingIcon, keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        )
    }
}

internal fun fieldShape(singleLine: Boolean): Shape = if (singleLine) CircleShape else RoundedCornerShape(16.dp)

@Composable
internal fun Checkbox(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    if (!liquidOn()) {
        androidx.compose.material3.Checkbox(checked, onCheckedChange, modifier)
        return
    }
    val c = lg()
    Box(
        modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .toggleable(checked, role = Role.Checkbox, onValueChange = onCheckedChange),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(16.dp)) {
            val corner = CornerRadius(4.dp.toPx())
            drawRoundRect(if (checked) c.fill else c.track, cornerRadius = corner)
            drawRoundRect(c.edge, cornerRadius = corner, style = Stroke(0.6.dp.toPx()))
            if (checked) {
                val start = Offset(size.width * 0.24f, size.height * 0.5f)
                val turn = Offset(size.width * 0.43f, size.height * 0.70f)
                val end = Offset(size.width * 0.78f, size.height * 0.31f)
                drawLine(Color.White, start, turn, 1.55.dp.toPx(), StrokeCap.Round)
                drawLine(Color.White, turn, end, 1.55.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

@Composable
internal fun Slider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
) {
    if (!liquidOn()) {
        androidx.compose.material3.Slider(value, onValueChange, modifier, valueRange = valueRange, steps = steps)
        return
    }
    val c = lg()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    androidx.compose.material3.Slider(
        value, onValueChange, modifier,
        valueRange = valueRange, steps = steps, interactionSource = interaction,
        thumb = {
            Box(
                Modifier.size(width = 36.dp, height = 24.dp)
                    .graphicsLayer { scaleX = if (pressed) 1.14f else 1f; scaleY = scaleX }
                    .liquidSurface(CircleShape, tint = if (c.dark) Color(0xFFE7E7EA) else Color.White, elevated = true),
            )
        },
        track = { state ->
            Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                val width = valueRange.endInclusive - valueRange.start
                val fraction = if (width > 0) ((state.value - valueRange.start) / width).coerceIn(0f, 1f) else 0f
                val corner = CornerRadius(size.height / 2)
                val fillWidth = size.width * fraction
                val start = if (layoutDirection == LayoutDirection.Rtl) size.width - fillWidth else 0f
                drawRoundRect(c.track, cornerRadius = corner)
                drawRoundRect(c.fill, Offset(start, 0f), Size(fillWidth, size.height), corner)
            }
        },
    )
}
