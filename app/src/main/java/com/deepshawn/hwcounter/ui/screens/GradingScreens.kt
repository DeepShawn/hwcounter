@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.deepshawn.hwcounter.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepshawn.hwcounter.data.AppData
import com.deepshawn.hwcounter.data.AppViewModel
import com.deepshawn.hwcounter.data.GRADE_PRESETS
import com.deepshawn.hwcounter.data.GradeReport
import com.deepshawn.hwcounter.data.HwStatus
import com.deepshawn.hwcounter.data.Student
import com.deepshawn.hwcounter.data.compareStudentNumbers
import com.deepshawn.hwcounter.data.fmt
import com.deepshawn.hwcounter.data.gradeOf
import com.deepshawn.hwcounter.data.gradeStat
import com.deepshawn.hwcounter.data.gradeText
import com.deepshawn.hwcounter.ui.LocalKit
import com.deepshawn.hwcounter.ui.Route
import com.deepshawn.hwcounter.ui.components.ActionSheet
import com.deepshawn.hwcounter.ui.components.Avatar
import com.deepshawn.hwcounter.ui.components.HCard
import com.deepshawn.hwcounter.ui.components.HTabs
import com.deepshawn.hwcounter.ui.components.Histogram
import com.deepshawn.hwcounter.ui.components.HyperDialog
import com.deepshawn.hwcounter.ui.components.MiuixPage
import com.deepshawn.hwcounter.ui.components.SheetAction
import com.deepshawn.hwcounter.ui.components.glass
import com.deepshawn.hwcounter.ui.components.listCell
import com.deepshawn.hwcounter.ui.components.pctText
import com.deepshawn.hwcounter.ui.components.statusColor
import com.deepshawn.hwcounter.ui.liquid.MiuixIconButton as IconButton
import com.deepshawn.hwcounter.ui.liquid.SmallTitle
import com.deepshawn.hwcounter.ui.liquid.TextButton
import com.deepshawn.hwcounter.ui.liquid.TextField
import com.deepshawn.hwcounter.ui.liquid.controlLongClick
import com.deepshawn.hwcounter.ui.liquid.controlClick
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 完成度颜色：≥85% 绿、<60% 红 */
@Composable
fun gradeColor(x: Double): Color = when {
    x >= 85.0 -> Color(0xFF169B68)
    x < 60.0 -> Color(0xFFE5384D)
    else -> MiuixTheme.colorScheme.onSurface
}

@Composable
private fun GNum(label: String, value: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(label, fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

/** 一次作业的评分页：给同学打完成度，统计参考考试（只看完成度，不排名、不加减积分） */
@Composable
fun GradingScreen(vm: AppViewModel, data: AppData, assignmentId: String) {
    val kit = LocalKit.current
    val colors = MiuixTheme.colorScheme
    val c = vm.currentClass(data) ?: return
    val a = c.assignments.firstOrNull { it.id == assignmentId } ?: run { androidx.compose.runtime.LaunchedEffect(Unit) { kit.nav.pop() }; return }
    val readOnly by vm.readOnly.collectAsState()
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    var editFor by remember { mutableStateOf<List<String>?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    fun exitSelect() { selecting = false; selected = emptySet() }
    val st = remember(a, c.students) { a.gradeStat(c.students) }
    val byNo = remember(c.students) { c.students.sortedWith { x, y -> compareStudentNumbers(x.no, y.no) } }
    val rows = remember(a, byNo, sort) {
        if (sort == 1) byNo
        else byNo.filter { a.gradeOf(it.id) != null }.sortedByDescending { a.gradeOf(it.id) } + byNo.filter { a.gradeOf(it.id) == null }
    }
    val handedIn = setOf(HwStatus.SUBMITTED, HwStatus.EXCELLENT, HwStatus.LATE)
    val pendingIn = c.students.filter { (a.statuses[it.id] ?: HwStatus.NONE) in handedIn && a.gradeOf(it.id) == null }.map { it.id }

    MiuixPage(
        title = "作业评分",
        onBack = { kit.nav.pop() },
        extraBottom = if (selecting) 120.dp else 0.dp,
        swipe = Triple(2, sort) { sort = it },
        actions = {
            if (!readOnly) TextButton(
                if (selecting) "完成" else "多选", onClick = { if (selecting) exitSelect() else selecting = true },
                minHeight = 34.dp, insideMargin = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                colors = if (selecting) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
            )
            if (!readOnly) IconButton(onClick = { menu = true }, modifier = Modifier.padding(start = 4.dp, end = 16.dp)) { Icon(Icons.Filled.MoreVert, "更多", tint = colors.onSurface) }
        },
        floating = {
            androidx.compose.animation.AnimatedVisibility(
                selecting && !readOnly, Modifier.align(Alignment.BottomCenter),
                enter = androidx.compose.animation.slideInVertically { it } + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.slideOutVertically { it } + androidx.compose.animation.fadeOut(),
            ) {
                Column(
                    Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp + com.deepshawn.hwcounter.ui.components.LocalBottomInset.current)
                        .widthIn(max = 560.dp).fillMaxWidth().glass(RoundedCornerShape(24.dp)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val pad = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("已选 ${selected.size} 人", Modifier.weight(1f).padding(start = 6.dp), fontWeight = FontWeight.SemiBold)
                        TextButton("全选", onClick = { selected = c.students.filter { a.statuses[it.id] != HwStatus.LEAVE }.map { it.id }.toSet() }, minHeight = 34.dp, insideMargin = pad)
                        Spacer(Modifier.width(6.dp))
                        TextButton("未评分", onClick = { selected = c.students.filter { a.statuses[it.id] != HwStatus.LEAVE && a.gradeOf(it.id) == null }.map { it.id }.toSet() }, minHeight = 34.dp, insideMargin = pad)
                        Spacer(Modifier.width(6.dp))
                        TextButton("清空", onClick = { selected = emptySet() }, minHeight = 34.dp, insideMargin = pad)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton("统一评分", enabled = selected.isNotEmpty(), colors = ButtonDefaults.textButtonColorsPrimary(), modifier = Modifier.weight(1f), onClick = { editFor = selected.toList() })
                        TextButton("清除评分", enabled = selected.any { it in a.grades }, modifier = Modifier.weight(1f), onClick = {
                            val ids = selected.filter { it in a.grades }; vm.setGrades(a.id, ids, null); exitSelect(); kit.undoable("已清除 ${ids.size} 人的评分")
                        })
                    }
                }
            }
        },
    ) {
        item(key = "sub") {
            Text(
                listOf(a.title, a.subject, "只看完成度，不加减积分").filter { it.isNotBlank() }.joinToString(" · "),
                fontSize = 13.sp, color = colors.onSurfaceVariantSummary, modifier = Modifier.padding(start = 28.dp, end = 28.dp, bottom = 10.dp),
            )
        }
        item(key = "stats") {
            HCard(Modifier.padding(horizontal = 12.dp).fillMaxWidth()) {
                Row(Modifier.padding(top = 16.dp)) {
                    GNum("平均完成度", if (st.count == 0) "–" else gradeText(st.avg), Modifier.weight(1f))
                    GNum("中位数", if (st.count == 0) "–" else gradeText(st.median), Modifier.weight(1f))
                    GNum("最高", if (st.count == 0) "–" else gradeText(st.max), Modifier.weight(1f))
                    GNum("最低", if (st.count == 0) "–" else gradeText(st.min), Modifier.weight(1f))
                }
                Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth().height(0.5.dp).background(colors.dividerLine))
                Row(Modifier.padding(bottom = 6.dp)) {
                    GNum("全部完成", pctText(st.fullRate.toFloat()), Modifier.weight(1f))
                    GNum("完成≥80%", pctText(st.highRate.toFloat()), Modifier.weight(1f))
                    GNum("完成≥60%", pctText(st.passRate.toFloat()), Modifier.weight(1f))
                    GNum("不足60%", pctText(st.lowRate.toFloat()), Modifier.weight(1f))
                }
                Text(
                    "已评 ${st.count} 人" + (if (st.ungraded > 0) " · 未评 ${st.ungraded} 人" else "") + (if (st.leave > 0) " · 请假 ${st.leave} 人不计" else "") + " · 标准差 ${st.std.fmt()}",
                    fontSize = 12.sp, color = colors.onSurfaceVariantSummary, modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (st.count > 0) item(key = "dist") {
            SmallTitle("完成度构成与分布")
            HCard(Modifier.padding(horizontal = 12.dp).fillMaxWidth()) {
                com.deepshawn.hwcounter.ui.examanalysis.GradeMixBar(st, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp))
                val first = (st.bins.indexOfFirst { it.second > 0 } - 1).coerceAtLeast(0)
                Histogram(st.bins.drop(first).map { (l, n) -> l.substringBefore("–") to n }, Modifier.padding(16.dp))
            }
        }
        val low = byNo.filter { (a.gradeOf(it.id) ?: 100.0) < 60.0 }
        if (low.isNotEmpty()) item(key = "low") {
            Text("完成度不足 60%：" + low.joinToString("、") { "${it.name}（${gradeText(a.gradeOf(it.id)!!)}）" }, fontSize = 13.sp, color = colors.onSurfaceSecondary, modifier = Modifier.padding(horizontal = 28.dp, vertical = 10.dp))
        }
        item(key = "sort") {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) { HTabs(listOf("按完成度", "按学号"), sort, { sort = it }) }
        }
        itemsIndexed(rows, key = { _, s -> s.id }) { i, s ->
            val g = a.gradeOf(s.id)
            val status = a.statuses[s.id] ?: HwStatus.NONE
            val leave = status == HwStatus.LEAVE
            val sel = s.id in selected
            Row(
                Modifier.listCell(i, rows.size)
                    .background(if (sel) colors.primary.copy(alpha = 0.10f) else Color.Transparent)
                    .controlLongClick(
                        onClick = { when { selecting -> { if (!leave) selected = if (sel) selected - s.id else selected + s.id }; !readOnly && !leave -> editFor = listOf(s.id); else -> kit.nav.push(Route.StudentDetail(s.id)) } },
                        onLongClick = { if (readOnly || leave) kit.nav.push(Route.StudentDetail(s.id)) else { selecting = true; selected = selected + s.id } },
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selecting) {
                    Box(Modifier.size(22.dp).clip(CircleShape).background(if (sel) colors.primary else colors.secondaryContainer), contentAlignment = Alignment.Center) {
                        if (sel) Icon(Icons.Filled.Check, null, Modifier.size(14.dp), tint = Color.White)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Text(s.no.takeLast(3), Modifier.width(34.dp), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                Avatar(s.name, size = 36.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.name, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                    Text(status.label, fontSize = 12.sp, color = statusColor(status), maxLines = 1)
                }
                when {
                    leave -> Text("请假不计", fontSize = 14.sp, color = colors.onSurfaceVariantSummary)
                    g != null -> Text(gradeText(g), fontWeight = FontWeight.SemiBold, fontSize = 19.sp, color = gradeColor(g))
                    else -> Text("未评分", fontSize = 14.sp, color = colors.onSurfaceVariantActions)
                }
            }
        }
    }

    if (menu) ActionSheet(true, "作业评分", listOf(
        SheetAction("已交未评分的记为 100%", if (pendingIn.isEmpty()) "已交的同学都已评分" else "${pendingIn.size} 人已交（含优秀、迟交）还没评分", enabled = pendingIn.isNotEmpty()) {
            vm.setGrades(a.id, pendingIn, 100.0); kit.undoable("已把 ${pendingIn.size} 人记为完成 100%")
        },
        SheetAction("多选评分", "一次给几位同学打同样的完成度") { selecting = true },
        SheetAction("清除全部评分", enabled = a.grades.isNotEmpty(), danger = true) {
            vm.setGrades(a.id, a.grades.keys, null); kit.undoable("已清除全部评分")
        },
        SheetAction("关闭作业评分", "评分记录会保留，重新开启后恢复") {
            vm.editAssignment(a.id) { it.copy(graded = false) }; kit.nav.pop(); kit.undoable("已关闭「${a.title}」的作业评分")
        },
    ), onDismiss = { menu = false })

    editFor?.let { ids ->
        val one = ids.singleOrNull()?.let { id -> c.students.firstOrNull { it.id == id } }
        var text by remember(ids) { mutableStateOf(one?.let { a.gradeOf(it.id)?.fmt() } ?: "") }
        val v = text.trim().removeSuffix("%").toDoubleOrNull()?.takeIf { it in 0.0..100.0 }
        fun save(x: Double?) {
            vm.setGrades(a.id, ids, x); editFor = null; kit.haptic()
            if (ids.size > 1) { exitSelect(); kit.undoable(if (x == null) "已清除 ${ids.size} 人的评分" else "已给 ${ids.size} 人评完成度 ${gradeText(x)}") }
        }
        HyperDialog(
            true, if (one != null) "${one.name} 的完成度" else "给 ${ids.size} 人评分", { editFor = null },
            summary = "0–100%，只看完成度，不加减积分",
            confirmText = "保存", confirmEnabled = v != null,
            onConfirm = { save(v) },
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GRADE_PRESETS.forEach { p -> TextButton(gradeText(p), onClick = { save(p) }, minHeight = 34.dp, insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) }
            }
            Spacer(Modifier.height(10.dp))
            TextField(text, { text = it }, label = "完成度（%）", singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
            if (ids.any { it in a.grades }) {
                Spacer(Modifier.height(10.dp))
                TextButton("清除评分", onClick = { save(null) }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** 统计页里的“作业评分”汇总：各次平均完成度、同学平均完成度 */
@Composable
fun GradeReportCard(r: GradeReport, onOpenAssignment: (String) -> Unit, onOpenStudent: (String) -> Unit) {
    val colors = MiuixTheme.colorScheme
    SmallTitle("作业评分（完成度）")
    HCard(Modifier.padding(horizontal = 12.dp).fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${r.assignments.size} 次评分作业 · 平均完成度 ${gradeText(r.avg)}", fontWeight = FontWeight.SemiBold)
            Box(Modifier.padding(vertical = 6.dp)) { com.deepshawn.hwcounter.ui.examanalysis.GradeReportCharts(r, onOpenAssignment) }
            Text("最近的评分作业", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            r.assignments.takeLast(8).reversed().forEach { (a, st) ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).controlClick { onOpenAssignment(a.id) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(a.title, Modifier.weight(1f), fontSize = 14.sp, maxLines = 1)
                    Text("${st.count} 人 · ", fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                    Text(gradeText(st.avg), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = gradeColor(st.avg))
                }
            }
            if (r.low.isNotEmpty()) {
                Text("平均完成度不足 60%", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    r.low.take(20).forEach { g -> TextButton("${g.student.name} ${gradeText(g.avg)}", onClick = { onOpenStudent(g.student.id) }, minHeight = 30.dp, insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) }
                }
            }
            if (r.top.isNotEmpty()) {
                Text("平均完成度 ≥95%", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                Text(r.top.take(30).joinToString("、") { it.student.name }, fontSize = 13.sp, color = colors.onSurfaceSecondary)
            }
        }
    }
}
