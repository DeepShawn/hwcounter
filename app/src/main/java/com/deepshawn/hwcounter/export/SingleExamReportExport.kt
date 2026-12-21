package com.deepshawn.hwcounter.export

import com.deepshawn.hwcounter.data.SingleExamReport
import java.io.OutputStream

/** Android、Windows 共用。学号按文本保存，分析数值仍可在 Excel 中计算。 */
object SingleExamReportExport {
    fun write(report: SingleExamReport, out: OutputStream, excel: Boolean) {
        if (!excel) {
            out.bufferedWriter().use { it.write(html(report)) }
            return
        }
        val book = XlsxWriter()
        for (table in report.tables) book.sheet(table.title) {
            freezeCols = 1
            widths = table.columns.mapIndexed { i, col ->
                when {
                    col == "说明" || col == "口径" -> 52.0
                    table.columns.size <= 4 && i < 2 -> 34.0
                    else -> (col.length * 2 + 4).coerceAtLeast(15).toDouble()
                }
            }
            rowCells(table.columns.map { XlsxWriter.Cell(it, XlsxWriter.Style.HEADER) })
            table.rows.forEach { row(*it.toTypedArray()) }
            if (table.rows.isEmpty()) row("暂无符合条件的记录")
            if (table.note.isNotEmpty()) row(table.note)
        }
        book.write(out)
    }

    private fun escape(v: Any?) = SingleExamReport.display(v).replace("&", "&amp;").replace("<", "&lt;")
        .replace(">", "&gt;").replace("\"", "&quot;")

    fun html(report: SingleExamReport) = buildString {
        append("""<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>单场分析报告 · ${escape(report.subtitle)}</title><style>
            @page{size:A4 landscape;margin:12mm}body{font:14px/1.55 system-ui,sans-serif;margin:2em auto;padding:0 1em;color:#18243b;max-width:1200px}
            h1,h2{color:#164a87;margin-bottom:4px;break-after:avoid}p{color:#506078;margin:4px 0 12px;break-after:avoid}
            table{border-collapse:collapse;width:100%;font-variant-numeric:tabular-nums}
            th,td{padding:6px;border-bottom:1px solid #ccd7e5;text-align:left;overflow-wrap:anywhere;min-width:3em}
            th{background:#e9f1fb}tr{break-inside:avoid}thead{display:table-header-group}div{overflow-x:auto}
            @media print{body{margin:0;padding:0;font-size:9pt}div{overflow:visible}th,td{min-width:0;padding:4px}}
            </style><body><h1>单场分析报告</h1><p>${escape(report.subtitle)}</p>""")
        for (t in report.tables) {
            append("<h2>${escape(t.title)}</h2><p>${escape(t.note)}</p>")
            if (t.rows.isEmpty()) { append("<p>暂无符合条件的记录</p>"); continue }
            append("<div><table><thead><tr>")
            t.columns.forEach { append("<th>${escape(it)}</th>") }
            append("</tr></thead><tbody>")
            for (row in t.rows) {
                append("<tr>")
                t.columns.indices.forEach { append("<td>${if (it in row.indices) escape(row[it]) else ""}</td>") }
                append("</tr>")
            }
            append("</tbody></table></div>")
        }
        append("</body></html>")
    }
}
