package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.graphics.Shape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepshawn.hwcounter.ui.theme.LocalUiPrefs

/** LiquidUI 输入框。使用 Compose 的原生编辑器处理键盘、选区和复制粘贴。 */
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
    minHeight: Dp = 48.dp,
    inputDescription: String = "",
    errorMessage: String? = null,
    hint: String? = null,
) {
    if (!liquidOn()) {
        androidx.compose.material3.OutlinedTextField(
            value, onValueChange, modifier,
            label = label, placeholder = placeholder, leadingIcon = leadingIcon, trailingIcon = trailingIcon,
            singleLine = singleLine, minLines = minLines, maxLines = maxLines, textStyle = textStyle,
            keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, visualTransformation = visualTransformation,
        )
        return
    }
    val c = lg()
    val prefs = LocalUiPrefs.current
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val shape = if (singleLine) CircleShape else RoundedCornerShape(18.dp)
    val border = when {
        errorMessage != null -> c.destructive
        focused -> c.fill
        else -> c.edge
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (label != null) {
            Column(Modifier.padding(horizontal = 6.dp)) {
                CompositionLocalProvider(LocalContentColor provides if (focused) c.ink else c.muted) {
                    ProvideTextStyle(MaterialTheme.typography.labelMedium, content = label)
                }
            }
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth().semantics {
                if (inputDescription.isNotEmpty()) contentDescription = inputDescription
                if (errorMessage != null) error(errorMessage)
            },
            textStyle = textStyle.copy(color = c.foreground),
            singleLine = singleLine, minLines = minLines, maxLines = maxLines,
            keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, visualTransformation = visualTransformation,
            cursorBrush = SolidColor(c.fill), interactionSource = interactions,
            decorationBox = { editor ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = minHeight).clip(shape)
                        .background(if (prefs.glassOn && !focused) c.glass else c.panel)
                        .border(if (focused || errorMessage != null) 1.5.dp else 0.6.dp, border, shape)
                        .padding(horizontal = 14.dp, vertical = if (singleLine) 4.dp else 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
                ) {
                    if (leadingIcon != null) {
                        CompositionLocalProvider(LocalContentColor provides if (focused) c.ink else c.muted, content = leadingIcon)
                    }
                    Box(Modifier.weight(1f), propagateMinConstraints = true) {
                        if (value.isEmpty() && placeholder != null) {
                            CompositionLocalProvider(LocalContentColor provides c.muted) {
                                ProvideTextStyle(MaterialTheme.typography.bodyLarge, content = placeholder)
                            }
                        }
                        editor()
                    }
                    trailingIcon?.invoke()
                }
            },
        )
        val note = errorMessage ?: hint
        if (note != null) Text(note, Modifier.padding(horizontal = 6.dp), fontSize = 12.sp, color = if (errorMessage != null) c.destructive else c.muted)
    }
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
            keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, inputDescription = label,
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

@Composable
internal fun Checkbox(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    if (!liquidOn()) {
        androidx.compose.material3.Checkbox(checked, onCheckedChange, modifier)
        return
    }
    val c = lg()
    Box(
        modifier.then(if (onCheckedChange != null) Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .toggleable(checked, role = Role.Checkbox, onValueChange = onCheckedChange) else Modifier),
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
    val dragged by interaction.collectIsDraggedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val prefs = LocalUiPrefs.current
    val lifting = (pressed || dragged) && !prefs.lowPerf
    val scale = if (prefs.motion) {
        animateFloatAsState(if (lifting) 1.34f else 1f, if (lifting) LgSprings.lift else LgSprings.lower, label = "LiquidUI slider")
    } else null
    androidx.compose.material3.Slider(
        value, onValueChange, modifier,
        valueRange = valueRange, steps = steps, interactionSource = interaction,
        thumb = {
            Box(
                Modifier.size(width = 36.dp, height = 24.dp)
                    .graphicsLayer { scaleX = scale?.value ?: if (lifting) 1.12f else 1f; scaleY = scaleX }
                    .liquidSurface(CircleShape, tint = if (c.dark) Color(0xFFE7E7EA) else Color.White, elevated = true)
                    .then(if (focused) Modifier.border(1.5.dp, c.fill, CircleShape) else Modifier),
            )
        },
        track = { state ->
            Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                val span = valueRange.endInclusive - valueRange.start
                val fraction = if (span > 0f) ((state.value - valueRange.start) / span).coerceIn(0f, 1f) else 0f
                val corner = CornerRadius(size.height / 2f)
                val fillWidth = size.width * fraction
                val start = if (layoutDirection == LayoutDirection.Rtl) size.width - fillWidth else 0f
                drawRoundRect(c.track, cornerRadius = corner)
                if (fillWidth > 0f) drawRoundRect(c.fill, Offset(start, 0f), Size(fillWidth, size.height), corner)
                if (steps > 0) {
                    val spacing = size.width / (steps + 1)
                    for (i in 1..steps) drawCircle(c.foreground.copy(alpha = 0.25f), 1.dp.toPx(), Offset(spacing * i, center.y))
                }
            }
        },
    )
}
