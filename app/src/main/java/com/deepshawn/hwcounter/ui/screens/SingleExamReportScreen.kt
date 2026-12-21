package com.deepshawn.hwcounter.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepshawn.hwcounter.data.AppData
import com.deepshawn.hwcounter.data.AppViewModel
import com.deepshawn.hwcounter.data.SingleExamReport
import com.deepshawn.hwcounter.data.singleExamReport
import com.deepshawn.hwcounter.export.Exporter
import com.deepshawn.hwcounter.export.SingleExamReportExport
import com.deepshawn.hwcounter.ui.LocalKit
import com.deepshawn.hwcounter.ui.components.*
import com.deepshawn.hwcounter.ui.liquid.SmallTitle
import com.deepshawn.hwcounter.ui.liquid.TextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File

@Composable
fun SingleExamReportScreen(vm: AppViewModel, data: AppData, examId: String) {
    val kit = LocalKit.current
    val ctx = LocalContext.current
    val c = vm.currentClass(data)
    val exam = c?.exams?.find { it.id == examId }
    if (c == null || exam == null) { LaunchedEffect(Unit) { kit.nav.pop() }; return }
    val rules = data.settings.rules.exam
    val report = remember(c, exam, rules) { c.singleExamReport(exam, rules) }
    val scope = rememberCoroutineScope()
    val colors = MiuixTheme.colorScheme
    var show by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun export(excel: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val f = File.createTempFile(report.fileStem + "_", if (excel) ".xlsx" else ".html", Exporter.exportDir(ctx))
                    f.outputStream().use { SingleExamReportExport.write(report, it, excel) }
                    f
                }
                val mime = if (excel) "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" else "text/html"
                Exporter.shareFile(ctx, file, mime, "分享单场分析报告")
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                kit.toast("导出失败，${e.message.orEmpty()}")
            } finally { busy = false }
        }
    }
    MiuixPage(title = "单场分析报告", onBack = { kit.nav.pop() }, actions = {
        TextButton(if (busy) "生成中" else "导出", enabled = !busy, onClick = { show = true }, modifier = Modifier.padding(end = 12.dp))
    }) {
        item { Text(report.subtitle, Modifier.padding(horizontal = 24.dp), color = colors.primary) }
        report.tables.forEach { table ->
            val maxCount = table.barColumn?.let { i -> table.rows.maxOfOrNull { it[i] as Int } } ?: 0
            item {
                SmallTitle(table.title)
                if (table.note.isNotBlank()) Text(table.note, Modifier.padding(horizontal = 24.dp, vertical = 6.dp), color = colors.onSurfaceVariantSummary, fontSize = 13.sp)
                if (table.rows.isEmpty()) Text("暂无符合条件的记录", Modifier.padding(horizontal = 24.dp))
            }
            itemsIndexed(table.rows, key = { i, _ -> "${table.title}-$i" }) { _, row ->
                HCard(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(SingleExamReport.display(row.first()), fontWeight = FontWeight.SemiBold)
                        Text(table.detail(row), fontSize = 13.sp, color = colors.onSurfaceVariantSummary)
                        if (maxCount > 0) table.barColumn?.let { i ->
                            Box(Modifier.padding(top = 6.dp).fillMaxWidth((row[i] as Int).toFloat() / maxCount).height(4.dp).background(colors.primary))
                        }
                    }
                }
            }
        }
    }
    ActionSheet(show, "导出单场分析报告", listOf(
        SheetAction("Excel 工作簿", "八张工作表，含学生明细") { export(true) },
        SheetAction("可打印报告", "HTML 文件，可在浏览器中打印或存为 PDF") { export(false) },
    )) { show = false }
}
