package com.deepshawn.hwcounter.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import com.deepshawn.hwcounter.ui.liquid.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deepshawn.hwcounter.data.AppViewModel
import com.deepshawn.hwcounter.data.HomeworkIntensity
import com.deepshawn.hwcounter.data.HomeworkScoring
import com.deepshawn.hwcounter.data.ScoreRules
import com.deepshawn.hwcounter.data.signed
import com.deepshawn.hwcounter.ui.LocalKit
import com.deepshawn.hwcounter.ui.components.HCard
import com.deepshawn.hwcounter.ui.components.EffortPicker
import com.deepshawn.hwcounter.ui.liquid.AlertDialog
import com.deepshawn.hwcounter.ui.liquid.IconButton
import com.deepshawn.hwcounter.ui.liquid.OutlinedTextField
import com.deepshawn.hwcounter.ui.liquid.SuperBottomSheet
import com.deepshawn.hwcounter.ui.liquid.TextButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeworkIntensityPanel(vm: AppViewModel, rules: ScoreRules) {
    val kit = LocalKit.current
    val palette = MaterialTheme.colorScheme
    val library by vm.homeworkPresets.collectAsStateWithLifecycle()
    val levels = HomeworkIntensity.entries
    val current = HomeworkScoring(rules)
    val applied = library.activeLevel(current)
    var index by rememberSaveable { mutableIntStateOf((applied ?: HomeworkIntensity.MEDIUM).ordinal) }
    val level = levels[index.coerceIn(levels.indices)]
    val preset = library.slots[level]
    var saving by rememberSaveable { mutableStateOf(false) }
    var reordering by rememberSaveable { mutableStateOf(false) }

    HCard(Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("惩戒强度", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(
                    if (applied == null) "当前 自定义" else "当前 ${applied.label}",
                    fontSize = 12.sp, color = palette.onSurfaceVariant,
                )
            }
            EffortPicker(
                "惩戒强度", levels.map { it.label }, level.ordinal, { index = it },
                subtitle = preset?.name ?: "尚未保存规则",
                onSubtitle = if (library.slots.isNotEmpty()) ({ reordering = true }) else null,
                ultraNote = "最严厉的一档",
                onReset = { index = HomeworkIntensity.MEDIUM.ordinal },
                onTick = { kit.haptic() },
            )
            HorizontalDivider(color = palette.outlineVariant)
            if (preset != null) {
                val preview = preset.scoring
                val missing = if (preview.escalation.enabled) preview.escalation.describe() else preview.missing.signed()
                Text("迟交 ${preview.late.signed()}  ·  未交 $missing", fontSize = 13.sp, color = palette.onSurfaceVariant)
            } else {
                Text("先调好作业计分规则，再点“保存当前规则”存到 ${level.label}", fontSize = 13.sp, color = palette.onSurfaceVariant)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (preset != null && level != applied) {
                    TextButton("应用规则", onClick = {
                        val changed = vm.applyHomeworkPreset(level) ?: return@TextButton
                        kit.haptic()
                        if (changed) kit.undoable("已应用 ${preset.name}，作业积分已重算")
                        else kit.toast("已选择 ${level.label}")
                    }, colors = ButtonDefaults.textButtonColorsPrimary())
                }
                TextButton("保存当前规则", { saving = true })
                if (library.slots.isNotEmpty()) TextButton("排列预设", { reordering = true })
            }
        }
    }

    if (saving) {
        var name by rememberSaveable(level) { mutableStateOf(preset?.name ?: level.label) }
        AlertDialog(
            onDismissRequest = { saving = false },
            title = { Text("保存到 ${level.label}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        name, { name = it.take(24) }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("预设名称") }, singleLine = true, inputDescription = "预设名称",
                    )
                    if (preset != null) Text("保存后，该档将使用当前作业计分规则。", fontSize = 13.sp)
                }
            },
            confirmButton = {
                TextButton(if (preset == null) "保存" else "覆盖预设", {
                    vm.saveHomeworkPreset(level, name)
                    saving = false
                    kit.toast("已保存到 ${level.label}")
                }, enabled = name.isNotBlank(), colors = ButtonDefaults.textButtonColorsPrimary())
            },
            dismissButton = { TextButton("取消", { saving = false }) },
        )
    }

    SuperBottomSheet(show = reordering, title = "排列预设", onDismissRequest = { reordering = false }) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text("本机预设 · 移到已有规则的档位时互换", fontSize = 13.sp, color = palette.onSurfaceVariant)
            levels.forEachIndexed { i, from ->
                val entry = library.slots[from]
                fun move(to: HomeworkIntensity) {
                    vm.moveHomeworkPreset(from, to)
                    if (level == from) index = to.ordinal else if (level == to) index = i
                    kit.haptic()
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(from.label, fontSize = 12.sp, color = palette.onSurfaceVariant)
                        Text(entry?.name ?: "未保存", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (entry == null) {
                        Box(Modifier.size(width = 88.dp, height = 40.dp))
                    } else {
                        IconButton(
                            onClick = { levels.getOrNull(i - 1)?.let(::move) },
                            enabled = i > 0,
                        ) { Icon(Icons.Rounded.KeyboardArrowUp, "${from.label} 前移") }
                        IconButton(
                            onClick = { levels.getOrNull(i + 1)?.let(::move) },
                            enabled = i < levels.lastIndex,
                        ) { Icon(Icons.Rounded.KeyboardArrowDown, "${from.label} 后移") }
                    }
                }
                if (i < levels.lastIndex) HorizontalDivider(color = palette.outlineVariant)
            }
            TextButton("完成", { reordering = false }, modifier = Modifier.align(Alignment.End))
        }
    }
}
