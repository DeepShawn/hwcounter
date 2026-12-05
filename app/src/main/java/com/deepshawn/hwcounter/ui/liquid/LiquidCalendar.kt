package com.deepshawn.hwcounter.ui.liquid

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

private val MonthLabel = DateTimeFormatter.ofPattern("yyyy 年 M 月", Locale.CHINA)
private val DayLabel = DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.CHINA)

private fun Long.utcDate() = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
private fun LocalDate.utcMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

/** 选择单日，保留调用方使用的 UTC 日期值和可选范围。 */
@Composable
internal fun DatePicker(state: DatePickerState) {
    if (!liquidOn()) {
        androidx.compose.material3.DatePicker(state)
        return
    }
    val c = lg()
    val month = YearMonth.from(state.displayedMonthMillis.utcDate())
    val selected = state.selectedDateMillis?.utcDate()
    val today = LocalDate.now()
    val weekStart = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    val firstColumn = (month.atDay(1).dayOfWeek.value - weekStart.value + 7) % 7
    var jumping by rememberSaveable { mutableStateOf(false) }

    fun moveTo(target: YearMonth) {
        if (target.year in state.yearRange) state.displayedMonthMillis = target.atDay(1).utcMillis()
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        selected?.let { Text("已选择 " + it.format(DayLabel), color = c.muted, style = MaterialTheme.typography.bodyMedium) }
        Row(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { moveTo(month.minusMonths(1)) },
                enabled = month.minusMonths(1).year in state.yearRange,
            ) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "上个月") }
            TextButton(
                month.format(MonthLabel), { jumping = !jumping },
                modifier = Modifier.weight(1f).semantics { contentDescription = "跳转月份" },
            )
            IconButton(
                onClick = { moveTo(month.plusMonths(1)) },
                enabled = month.plusMonths(1).year in state.yearRange,
            ) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "下个月") }
        }
        if (jumping) {
            var year by rememberSaveable { mutableStateOf(month.year.toString()) }
            var monthNumber by rememberSaveable { mutableStateOf(month.monthValue.toString()) }
            val targetYear = year.toIntOrNull()?.takeIf { it in state.yearRange }
            val targetMonth = monthNumber.toIntOrNull()?.takeIf { it in 1..12 }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                CalendarNumberField(year, { year = it }, "年", 4, Modifier.weight(1.2f))
                CalendarNumberField(monthNumber, { monthNumber = it }, "月", 2, Modifier.weight(1f))
                TextButton("跳转", enabled = targetYear != null && targetMonth != null, onClick = {
                    if (targetYear != null && targetMonth != null) {
                        moveTo(YearMonth.of(targetYear, targetMonth))
                        jumping = false
                    }
                })
            }
        }
        Row(Modifier.fillMaxWidth()) {
            repeat(7) { i ->
                Box(Modifier.weight(1f).height(24.dp), contentAlignment = Alignment.Center) {
                    Text(weekStart.plus(i.toLong()).getDisplayName(TextStyle.NARROW, Locale.CHINA), color = c.muted)
                }
            }
        }
        Column(Modifier.selectableGroup()) {
            repeat(6) { row ->
                Row(Modifier.fillMaxWidth()) {
                    repeat(7) { col ->
                        val day = row * 7 + col - firstColumn + 1
                        if (day !in 1..month.lengthOfMonth()) {
                            Box(Modifier.weight(1f).height(42.dp))
                        } else {
                            val date = month.atDay(day)
                            val selectedDay = date == selected
                            val enabled = state.selectableDates.isSelectableYear(date.year) &&
                                state.selectableDates.isSelectableDate(date.utcMillis())
                            val target = Modifier.weight(1f).height(42.dp).padding(2.dp)
                            val chrome = when {
                                selectedDay -> target.liquidSurface(CircleShape, tint = c.selection)
                                date == today -> target.clip(CircleShape).border(1.dp, c.edge, CircleShape)
                                else -> target.clip(CircleShape)
                            }
                            Box(
                                chrome.selectable(selectedDay, enabled = enabled, role = Role.RadioButton) { state.selectedDateMillis = date.utcMillis() }
                                    .semantics { contentDescription = date.format(DayLabel) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    day.toString(), color = when {
                                        !enabled -> c.muted.copy(alpha = 0.46f)
                                        selectedDay || date == today -> c.ink
                                        else -> c.foreground
                                    },
                                    fontWeight = if (selectedDay) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CalendarNumberField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    maxDigits: Int,
    modifier: Modifier = Modifier,
) {
    TextField(
        value, { input -> onChange(input.filter { it in '0'..'9' }.take(maxDigits)) },
        modifier, label = label, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}
