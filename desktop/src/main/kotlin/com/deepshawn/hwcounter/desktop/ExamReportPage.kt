package com.deepshawn.hwcounter.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.deepshawn.hwcounter.data.ExamAnalysis
import com.deepshawn.hwcounter.data.examAnalysis
import com.deepshawn.hwcounter.export.ExamAnalysisExport
import com.deepshawn.hwcounter.ui.examanalysis.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import java.awt.FileDialog
import java.io.File

/** 考试分析（图表与安卓共用 ui/examanalysis） */
@Composable
fun ExamReportPage(x: Ctx, id: String) {
    val e = x.c.exams.find { it.id == id } ?: run { Page("考试", x::back) { Empty(text = "这场考试已被删除") }; return }
    val a = remember(x.c, e, x.rules.exam) { x.c.examAnalysis(e, x.rules.exam) }
    var status by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val open: (String) -> Unit = { x.open(Route.Student(it)) }
    fun save(excel: Boolean) {
        val dialog = FileDialog(null as java.awt.Frame?, "保存考试分析", FileDialog.SAVE)
        dialog.file = a.fileStem + if (excel) ".xlsx" else ".html"
        dialog.isVisible = true
        val path = dialog.file?.let { File(dialog.directory, it) }
        dialog.dispose()
        if (path == null) return
        scope.launch {
            status = "正在保存…"
            status = withContext(Dispatchers.IO) {
                runCatching { path.outputStream().use { ExamAnalysisExport.write(a, it, excel) } }
                    .fold({ "已保存到 ${path.absolutePath}" }, { "保存失败，${it.message}" })
            }
        }
    }
    @Composable fun Block(title: String, content: @Composable ColumnScope.() -> Unit) = Group(title) { Column(Modifier.padding(16.dp), content = content) }
    Page("考试分析", x::back, actions = {
        Act("导出 Excel") { save(true) }
        Act("可打印报告") { save(false) }
    }) {
        Meta(a.subtitle)
        if (status.isNotEmpty()) Meta(status)
        Block("总览") { ExamOverview(a) }
        Block("主要发现") { FindingList(a.findings) }
        if (a.summary.count > 0) {
            Block("成绩分布") {
                ScoreHistogram(a)
                Spacer(Modifier.height(16.dp)); BandStack(a)
                Spacer(Modifier.height(16.dp)); BoxPlot(a)
                Spacer(Modifier.height(18.dp)); ChartTitle("每位同学的位置"); StudentStrip(a, open)
            }
            Block("达线与分层") {
                ChartTitle("达线人数"); LineBars(a)
                Spacer(Modifier.height(18.dp)); ChartTitle("前、中、后三段"); TierPanel(a)
            }
            Block("试卷质量") { QualityPanel(a) }
        }
        Block("与上一场同科考试比较") {
            val cmp = a.compare
            if (cmp == null || cmp.moves.isEmpty()) Text(a.compareNote, color = sub())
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
        if (a.trend.size >= 2) Block("历次走势") { TrendChart(a.trend); Spacer(Modifier.height(18.dp)); ChartTitle("历次成绩构成"); TrendComposition(a.trend) }
        if (a.groups.any { it.pct != null }) Block("小组对比") { GroupComparison(a) { x.open(Route.Group(it)) }; Spacer(Modifier.height(18.dp)); GroupBands(a) { x.open(Route.Group(it)) } }
        a.homework?.let { h -> Block("作业与成绩") { HomeworkLink(h, open) } }
        a.form?.let { f -> Block("个人发挥") { FormPanel(f, open) } }
        Block("关注名单") { WatchPanel(a, open) }
        Block("成绩明细") { ExamStudentTable(a, open) }
    }
}
