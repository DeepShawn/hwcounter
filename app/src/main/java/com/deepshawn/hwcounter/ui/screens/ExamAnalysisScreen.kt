package com.deepshawn.hwcounter.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.deepshawn.hwcounter.data.AppData
import com.deepshawn.hwcounter.data.AppViewModel
import com.deepshawn.hwcounter.data.ExamAnalysis
import com.deepshawn.hwcounter.data.examAnalysis
import com.deepshawn.hwcounter.export.ExamAnalysisExport
import com.deepshawn.hwcounter.export.Exporter
import com.deepshawn.hwcounter.ui.LocalKit
import com.deepshawn.hwcounter.ui.Route
import com.deepshawn.hwcounter.ui.components.*
import com.deepshawn.hwcounter.ui.examanalysis.*
import com.deepshawn.hwcounter.ui.liquid.SmallTitle
import com.deepshawn.hwcounter.ui.liquid.TextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File

/** 考试分析：结论 → 分布 → 试卷 → 纵向 → 横向 → 作业 → 个人 → 名单 → 成绩表 */
@Composable
fun ExamAnalysisScreen(vm: AppViewModel, data: AppData, examId: String) {
    val kit = LocalKit.current
    val ctx = LocalContext.current
    val c = vm.currentClass(data)
    val exam = c?.exams?.find { it.id == examId }
    if (c == null || exam == null) { LaunchedEffect(Unit) { kit.nav.pop() }; return }
    val rules = data.settings.rules.exam
    val a = remember(c, exam, rules) { c.examAnalysis(exam, rules) }
    val scope = rememberCoroutineScope()
    var show by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val open: (String) -> Unit = { kit.nav.push(Route.StudentDetail(it)) }
    fun export(excel: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    File.createTempFile(a.fileStem + "_", if (excel) ".xlsx" else ".html", Exporter.exportDir(ctx)).also { f ->
                        f.outputStream().use { ExamAnalysisExport.write(a, it, excel) }
                    }
                }
                Exporter.shareFile(ctx, file, if (excel) "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" else "text/html", "分享考试分析")
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                kit.toast("导出失败，${e.message.orEmpty()}")
            } finally { busy = false }
        }
    }
    MiuixPage(title = "考试分析", onBack = { kit.nav.pop() }, actions = {
        TextButton(if (busy) "生成中" else "导出", enabled = !busy, onClick = { show = true }, modifier = Modifier.padding(end = 12.dp))
    }) {
        item(key = "sub") { Text(a.subtitle, Modifier.padding(horizontal = 24.dp), color = MiuixTheme.colorScheme.primary) }
        section("overview", "总览") { ExamOverview(a) }
        section("findings", "主要发现") { FindingList(a.findings) }
        if (a.summary.count > 0) {
            section("dist", "成绩分布") {
                ScoreHistogram(a)
                Spacer(Modifier.height(16.dp)); BandStack(a)
                Spacer(Modifier.height(16.dp)); BoxPlot(a)
                Spacer(Modifier.height(18.dp)); ChartTitle("每位同学的位置"); StudentStrip(a, open)
            }
            section("lines", "达线与分层") {
                ChartTitle("达线人数"); LineBars(a)
                Spacer(Modifier.height(18.dp)); ChartTitle("前、中、后三段"); TierPanel(a)
            }
            section("quality", "试卷质量") { QualityPanel(a) }
        }
        section("compare", "与上一场同科考试比较") {
            val cmp = a.compare
            if (cmp == null || cmp.moves.isEmpty()) Text(a.compareNote, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            else {
                CompareSummary(a, cmp)
                Spacer(Modifier.height(18.dp)); ChartTitle("变化分布"); ShiftHistogram(cmp)
                Spacer(Modifier.height(18.dp)); ChartTitle("两场得分率对照")
                ScatterPlot(cmp.moves.map { ScatterPoint(it.student.id, it.before, it.now, "${it.student.name}：${ExamAnalysis.pct(it.before)} → ${ExamAnalysis.pct(it.now)}（${ExamAnalysis.pts(it.change)} 个百分点）") },
                    "上一场得分率", "本场得分率", diagonal = true, hint = "每个点是一位同学：虚线上方为提高，下方为下降", onOpen = open)
                Spacer(Modifier.height(16.dp)); TransitionMatrix(cmp)
                Spacer(Modifier.height(12.dp)); CompareMovers(cmp, open)
            }
        }
        if (a.trend.size >= 2) section("trend", "历次走势") { TrendChart(a.trend); Spacer(Modifier.height(18.dp)); ChartTitle("历次成绩构成"); TrendComposition(a.trend) }
        if (a.groups.any { it.pct != null }) section("groups", "小组对比") { GroupComparison(a) { kit.nav.push(Route.Group(it)) }; Spacer(Modifier.height(18.dp)); GroupBands(a) { kit.nav.push(Route.Group(it)) } }
        a.homework?.let { h -> section("hw", "作业与成绩") { HomeworkLink(h, open) } }
        a.form?.let { f -> section("form", "个人发挥") { FormPanel(f, open) } }
        section("watch", "关注名单") { WatchPanel(a, open) }
        section("table", "成绩明细") { ExamStudentTable(a, open) }
    }
    ActionSheet(show, "导出考试分析", listOf(
        SheetAction("Excel 工作簿", "概览、分布、小组、对比、走势、名单和明细") { export(true) },
        SheetAction("可打印报告", "HTML 文件，可在浏览器中打印或存为 PDF") { export(false) },
    )) { show = false }
}

private fun LazyListScope.section(key: String, title: String, content: @Composable ColumnScope.() -> Unit) = item(key = key) {
    Column {
        SmallTitle(title)
        HCard(Modifier.padding(horizontal = 12.dp).fillMaxWidth()) { Column(Modifier.padding(16.dp), content = content) }
    }
}
