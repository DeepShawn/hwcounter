package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.graphics.Shape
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepshawn.hwcounter.ui.theme.LocalUiPrefs

@Composable
internal fun LgSearchField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value, onChange, modifier,
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(Icons.Rounded.Search, null, Modifier.size(16.dp)) },
        trailingIcon = if (value.isEmpty()) null else {
            { IconButton({ onChange("") }) { Icon(Icons.Rounded.Close, "清除搜索", Modifier.size(16.dp)) } }
        },
        singleLine = true,
        minHeight = 44.dp,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
        inputDescription = placeholder,
    )
}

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
        else -> c.fieldEdge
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
            textStyle = textStyle.copy(color = c.text),
            singleLine = singleLine, minLines = minLines, maxLines = maxLines,
            keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, visualTransformation = visualTransformation,
            cursorBrush = SolidColor(c.fill), interactionSource = interactions,
            decorationBox = { editor ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = minHeight).clip(shape)
                        .background(if (prefs.glassOn) c.field else c.panel)
                        .border(if (focused || errorMessage != null) 1.5.dp else 0.6.dp, border, shape)
                        .padding(horizontal = 14.dp, vertical = if (singleLine) 4.dp else 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
                ) {
                    if (leadingIcon != null) {
                        CompositionLocalProvider(LocalContentColor provides if (focused) c.ink else c.muted, content = leadingIcon)
                    }
                    Box(Modifier.weight(1f), propagateMinConstraints = true) {
                        if (value.isEmpty() && placeholder != null) {
                            CompositionLocalProvider(LocalContentColor provides c.placeholder) {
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
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val focused by interactions.collectIsFocusedAsState()
    val scale = if (LocalUiPrefs.current.motion) {
        animateFloatAsState(if (pressed) 0.92f else 1f, tween(120, easing = LiquidEase), label = "LiquidUI checkbox press")
    } else null
    Box(
        modifier.then(if (onCheckedChange != null) Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .toggleable(checked, interactions, indication = null, role = Role.Checkbox, onValueChange = onCheckedChange) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(20.dp).graphicsLayer {
            scaleX = scale?.value ?: if (pressed) 0.92f else 1f
            scaleY = scaleX
        }) {
            val corner = CornerRadius(6.dp.toPx())
            drawRoundRect(if (checked) c.fill else c.selection, cornerRadius = corner)
            if (focused || !checked) {
                drawRoundRect(if (focused) c.fill else c.edge, cornerRadius = corner, style = Stroke(if (focused) 1.5.dp.toPx() else 0.5.dp.toPx()))
            }
            if (checked) {
                val start = Offset(size.width * 0.275f, size.height * 0.525f)
                val turn = Offset(size.width * 0.425f, size.height * 0.675f)
                val end = Offset(size.width * 0.725f, size.height * 0.325f)
                drawLine(Color.White, start, turn, 2.2.dp.toPx(), StrokeCap.Round)
                drawLine(Color.White, turn, end, 2.2.dp.toPx(), StrokeCap.Round)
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
    label: String? = null,
) {
    if (!liquidOn()) {
        androidx.compose.material3.Slider(value, onValueChange, modifier, valueRange = valueRange, steps = steps)
        return
    }
    LgSlider(value, onValueChange, modifier, valueRange, steps, label = label)
}
