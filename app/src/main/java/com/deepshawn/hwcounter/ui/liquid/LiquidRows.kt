package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun SmallTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = lg().muted,
    )
}

@Composable
internal fun SuperArrow(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    titleColor: Color = Color.Unspecified,
    startAction: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    LiquidRow(title, summary, onClick, modifier, titleColor = titleColor, start = startAction) {
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp), tint = lg().muted)
    }
}

@Composable
internal fun SuperDropdown(
    items: List<String>,
    selectedIndex: Int,
    title: String,
    onSelectedIndexChange: (Int) -> Unit,
    summary: String? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        LiquidRow(title, summary, onClick = { expanded = items.isNotEmpty() }) {
            Text(
                items.getOrNull(selectedIndex).orEmpty(), Modifier.weight(0.7f, fill = false),
                color = lg().muted, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(18.dp), tint = lg().muted)
        }
        DropdownMenu(expanded, { expanded = false }) {
            items.forEachIndexed { i, item ->
                DropdownMenuItem(
                    text = { Text(item) },
                    selected = i == selectedIndex,
                    trailingIcon = if (i == selectedIndex) ({ Icon(Icons.Rounded.Check, null, tint = lg().ink) }) else null,
                    onClick = { expanded = false; if (selectedIndex != i) onSelectedIndexChange(i) },
                )
            }
        }
    }
}

@Composable
private fun LiquidRow(
    title: String,
    summary: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    titleColor: Color = Color.Unspecified,
    start: (@Composable () -> Unit)? = null,
    end: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val c = lg()
    Row(
        modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        start?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = if (titleColor != Color.Unspecified) titleColor else c.foreground, fontSize = 16.sp)
            if (!summary.isNullOrEmpty()) Text(summary, color = c.muted, fontSize = 13.sp)
        }
        end()
    }
}
