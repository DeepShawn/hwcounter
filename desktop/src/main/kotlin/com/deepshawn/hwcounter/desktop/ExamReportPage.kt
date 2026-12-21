package com.deepshawn.hwcounter.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepshawn.hwcounter.data.SingleExamReport
import com.deepshawn.hwcounter.data.singleExamReport
import com.deepshawn.hwcounter.export.SingleExamReportExport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import java.awt.FileDialog
import java.io.File

@Composable
fun ExamReportPage(x: Ctx, id: String) {
    val e = x.c.exams.find { it.id == id } ?: run { Page("考试", x::back) { Empty(text = "这场考试已被删除") }; return }
    val report = remember(x.c, e, x.rules.exam) { x.c.singleExamReport(e, x.rules.exam) }
    var status by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    fun save(excel: Boolean) {
        val ext = if (excel) ".xlsx" else ".html"
        val dialog = FileDialog(null as java.awt.Frame?, "保存单场分析报告", FileDialog.SAVE)
        dialog.file = report.fileStem + ext
        dialog.isVisible = true
        val path = dialog.file?.let { File(dialog.directory, it) }
        dialog.dispose()
        if (path == null) return
        scope.launch {
            status = "正在保存…"
            status = withContext(Dispatchers.IO) {
                runCatching { path.outputStream().use { SingleExamReportExport.write(report, it, excel) } }
                    .fold({ "已保存到 ${path.absolutePath}" }, { "保存失败，${it.message}" })
            }
        }
    }
    Page("单场分析报告", x::back, actions = {
        Act("导出 Excel") { save(true) }
        Act("可打印报告") { save(false) }
    }) {
        Meta(report.subtitle)
        if (status.isNotEmpty()) Meta(status)
        report.tables.forEach { t ->
            Group(t.title) {
                if (t.note.isNotEmpty()) Cell(t.note, dim = true)
                if (t.rows.isEmpty()) Cell("暂无符合条件的记录")
                for (row in t.rows) Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(SingleExamReport.display(row.first()), fontWeight = FontWeight.SemiBold)
                    Text(t.detail(row), fontSize = 13.sp, color = sub())
                }
            }
        }
    }
}
