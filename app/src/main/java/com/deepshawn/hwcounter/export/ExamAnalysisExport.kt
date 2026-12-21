package com.deepshawn.hwcounter.export

import com.deepshawn.hwcounter.data.ExamAnalysis
import com.deepshawn.hwcounter.data.ExamAnalysis.Companion.coef
import com.deepshawn.hwcounter.data.ExamAnalysis.Companion.num
import com.deepshawn.hwcounter.data.ExamAnalysis.Companion.pct
import com.deepshawn.hwcounter.data.fmtDay
import java.io.OutputStream

/**
 * 考试分析的 Excel 与可打印报告（安卓、Windows 共用）。
 * 数值单元格保留原始精度，学号按文本保存。
 */
object ExamAnalysisExport {
    data class Table(val title: String, val columns: List<String>, val rows: List<List<Any?>>, val note: String = "", val bar: Int? = null)

    fun tables(a: ExamAnalysis): List<Table> = buildList {
        val s = a.summary; val p = a.participation; val e = a.exam
        add(Table("概览", listOf("项目", "数值", "说明"), buildList {
            add(listOf("班级", a.className)); add(listOf("考试", e.title)); add(listOf("科目", e.subject.ifBlank { "未设置" }))
            add(listOf("日期", fmtDay(e.date))); add(listOf("满分", a.full, if (a.full == null) "满分无效，请先更正" else ""))
            add(listOf("名单人数", p.roster)); add(listOf("有效成绩", p.scored)); add(listOf("缺考", p.absent))
            add(listOf("未录入", p.missing)); add(listOf("成绩异常", p.invalid))
            if (p.outside > 0) add(listOf("名单外记录", p.outside, "不计入统计"))
            if (p.conflicts > 0) add(listOf("同时有成绩和缺考标记", p.conflicts, "按缺考统计"))
            add(listOf("平均分", s.avg)); add(listOf("平均得分率（%）", s.pct)); add(listOf("中位数", s.median))
            add(listOf("最高分", s.max)); add(listOf("最低分", s.min)); add(listOf("极差", s.range))
            add(listOf("下四分位 Q1", s.q1)); add(listOf("上四分位 Q3", s.q3)); add(listOf("四分位距", s.iqr, "中间一半同学的分数跨度"))
            add(listOf("标准差", s.std, "总体标准差")); add(listOf("变异系数（%）", s.cv, "标准差 ÷ 平均分"))
            add(listOf("偏度", s.skew, s.shapeText.orEmpty()))
            add(listOf("及格率（%）", s.passRate, "≥60%")); add(listOf("良好率（%）", s.goodRate, "≥75%"))
            add(listOf("优秀率（%）", s.excellentRate, "≥85%")); add(listOf("低分率（%）", s.lowRate, "<40%"))
            add(listOf("满分人数", s.fullMarks)); add(listOf("超满分人数", a.bonus))
            add(listOf("难度系数", s.difficulty, s.difficultyText.orEmpty()))
            add(listOf("区分度", s.discrimination, s.discriminationText.orEmpty()))
            add(listOf("高分组（前 27%）得分率（%）", s.top27)); add(listOf("低分组（后 27%）得分率（%）", s.bottom27))
            a.findings.forEachIndexed { i, f -> add(listOf(if (i == 0) "主要发现" else "", f.text)) }
        }, "百分比按 0–100 表示。难度系数越大越容易；区分度 ≥0.4 很好，0.3–0.4 良好，0.2–0.3 一般。"))
        add(Table("分档", listOf("档位", "得分率范围", "人数", "占有效成绩（%）"),
            a.bands.map { listOf(it.label, bandRange(it), it.count, it.rate) }, "分档不累计。", bar = 2))
        add(Table("分数段", listOf("得分率", "原始分", "人数"),
            a.bins.map { listOf(it.label, "${num(it.rawLo)}–${num(it.rawHi)}", it.count) } + if (a.bonus > 0) listOf(listOf(">100%", ">${num(a.full)}", a.bonus)) else emptyList(),
            "每段含下限，末段含满分。", bar = 2))
        add(Table("达线情况", listOf("得分率线", "对应分数", "达到人数", "占有效成绩（%）"),
            a.lines.map { listOf("≥${it.pct}%", a.full?.let { f -> f * it.pct / 100 }, it.count, it.rate) }, "累计人数：达到该得分率（含）的有效成绩。", bar = 2))
        if (a.tiers.isNotEmpty()) add(Table("三段分层", listOf("分层", "人数", "平均得分率（%）", "最低得分率（%）", "最高得分率（%）"),
            a.tiers.map { listOf(it.label, it.count, it.avgPct, it.minPct, it.maxPct) }, "按名次分成前、中、后三段，前后两段人数相同。", bar = 2))
        add(Table("小组与性别", listOf("分组", "人数", "有效成绩", "平均分", "平均得分率（%）", "距全班（百分点）", "及格率（%）", "优秀率（%）", "最低得分率（%）", "最高得分率（%）", "组内最高") + ExamAnalysis.BAND_LABELS,
            (a.groups + a.genders).map { listOf(it.name, it.members, it.scored, it.avg, it.pct, it.diff, it.passRate, it.excellentRate, it.minPct, it.maxPct, it.best?.name) + it.bands },
            "各组以本组有效成绩为分母。", bar = 4))
        val c = a.compare
        if (c == null) add(Table("同科对比", listOf("项目", "说明"), listOf(listOf("可比情况", a.compareNote))))
        else {
            add(Table("同科对比", listOf("项目", "本场", "前一场", "变化（百分点）"), listOf(
                listOf("对比考试", e.title, c.exam.title), listOf("日期", fmtDay(e.date), fmtDay(c.exam.date)),
                listOf("全班平均得分率（%）", s.pct, c.prevPct, if (s.pct != null && c.prevPct != null) s.pct - c.prevPct else null),
                listOf("两场都有成绩", c.moves.size),
                listOf("同一批同学平均得分率（%）", c.nowAvg, c.beforeAvg, c.change),
                listOf("同一批同学及格率（%）", c.passNow, c.passBefore, if (c.passNow != null && c.passBefore != null) c.passNow - c.passBefore else null),
                listOf("进步（≥3 个百分点）", c.up), listOf("持平", c.flat), listOf("退步（≥3 个百分点）", c.down),
                listOf("升档", c.levelUp), listOf("降档", c.levelDown), listOf("档位不变", c.levelSame),
                listOf("由不及格转为及格", c.toPass.size, ExamAnalysis.names(c.toPass, 50)),
                listOf("跌破及格线", c.toFail.size, ExamAnalysis.names(c.toFail, 50)),
                listOf("两场相关系数", c.stability, "越接近 1，名次越稳定"),
            ), "只比较两场都有有效成绩的同学，按各场满分折算得分率。"))
            add(Table("档位流向", listOf("前一场＼本场") + ExamAnalysis.LEVELS, c.matrix.mapIndexed { i, r -> listOf<Any?>(ExamAnalysis.LEVELS[i]) + r },
                "行为前一场档位，列为本场档位。"))
            add(Table("变化分布", listOf("得分率变化（百分点）", "人数"), ExamAnalysis.SHIFTS.mapIndexed { i, l -> listOf(l, c.shifts[i]) },
                "变化在 ±3 个百分点以内算持平。", bar = 1))
            add(Table("进退明细", listOf("姓名", "学号", "前一场得分率（%）", "本场得分率（%）", "变化（百分点）", "前一场名次", "本场名次", "名次进退"),
                c.moves.sortedByDescending { it.change }.map { listOf(it.student.name, it.student.no, it.before, it.now, it.change, it.oldRank, it.newRank, it.rankMove) }))
        }
        if (a.trend.isNotEmpty()) add(Table("历次走势", listOf("考试", "日期", "有效成绩", "平均得分率（%）", "及格率（%）", "优秀率（%）", "本场"),
            a.trend.map { listOf(it.exam.title, fmtDay(it.exam.date), it.count, it.pct, it.passRate, it.excellentRate, if (it.current) "是" else "") }, "同科、计入分析的考试，最多 12 场。", bar = 3))
        a.homework?.let { h ->
            add(Table("作业关联", listOf("姓名", "学号", "近 30 天作业完成率（%）", "本场得分率（%）"),
                h.points.map { listOf(it.student.name, it.student.no, it.rate, it.pct) },
                "统计 ${h.assignments} 次作业，至少 3 次登记才计算。相关系数 r = ${coef(h.r)}。" +
                    (h.slope?.let { "回归：得分率 ≈ ${num(h.intercept)} + ${coef(it)} × 完成率。" } ?: "") +
                    h.buckets.joinToString("；", prefix = " ") { "完成率${it.label} ${it.count} 人，平均得分率 ${pct(it.avgPct)}" }))
        }
        add(Table("关注名单", listOf("类别", "姓名", "学号", "情况", "建议"),
            a.watch.map { listOf(it.kind.label, it.student.name, it.student.no, it.note, it.kind.advice) }))
        add(Table("学生明细", listOf("名次", "姓名", "学号", "小组", "状态", "原始分", "得分率（%）", "标准分", "超过同学（%）", "距平均分", "前一场得分率（%）", "较前一场（百分点）", "名次进退", "相对自身（百分点）", "作业完成率（%）", "考试积分"),
            a.students.map { listOf(it.rank, it.student.name, it.student.no, it.group, it.mark.label, it.score, it.pct, it.z, it.beat, it.vsAvg, it.prevPct, it.change, it.rankMove, it.self, it.hwRate, it.points) },
            "同分并列。标准分 = (分数 − 平均分) ÷ 标准差。相对自身：本场相对全班的得分率差减去本人以往同科考试的平均相对差。"))
    }

    private fun bandRange(b: ExamAnalysis.Band) = when {
        b.hi == null -> "≥${num(b.lo)}%"
        b.lo == 0.0 -> "<${num(b.hi)}%"
        else -> "${num(b.lo)}–${num(b.hi)}%"
    }

    fun write(a: ExamAnalysis, out: OutputStream, excel: Boolean) {
        if (!excel) { out.bufferedWriter().use { it.write(html(a)) }; return }
        val book = XlsxWriter()
        for (t in tables(a)) book.sheet(t.title) {
            freezeCols = 1
            widths = t.columns.mapIndexed { i, col -> if (t.title == "概览" && i > 0) 40.0 else (col.length * 2 + 4).coerceIn(10, 30).toDouble() }
            rowCells(t.columns.map { XlsxWriter.Cell(it, XlsxWriter.Style.HEADER) })
            t.rows.forEach { row(*it.toTypedArray()) }
            if (t.rows.isEmpty()) row("暂无记录")
            if (t.note.isNotEmpty()) row(t.note)
        }
        book.write(out)
    }

    private fun esc(v: Any?): String = (if (v is Double) num(v) else v?.toString() ?: "—")
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun html(a: ExamAnalysis): String = buildString {
        val s = a.summary
        append("""<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>考试分析 · ${esc(a.subtitle)}</title><style>
@page{size:A4;margin:12mm}body{font:14px/1.6 system-ui,sans-serif;margin:2em auto;padding:0 1em;color:#18243b;max-width:1100px}
h1{color:#164a87;margin:0}h2{color:#164a87;margin:28px 0 6px;break-after:avoid}.sub,.note{color:#5a6a82;margin:4px 0 12px}
.kpi{display:grid;grid-template-columns:repeat(4,1fr);gap:8px;margin:16px 0}.kpi div{border:1px solid #d5deea;border-radius:10px;padding:8px 12px}
.kpi b{display:block;font-size:22px}.kpi span{color:#5a6a82;font-size:12px}
ul.f{padding-left:18px}ul.f li{margin:4px 0}li.GOOD::marker{color:#169b68}li.WARN::marker{color:#e8792c}li.INFO::marker{color:#3482ff}
table{border-collapse:collapse;width:100%;font-variant-numeric:tabular-nums}th,td{padding:5px 6px;border-bottom:1px solid #d5deea;text-align:left}
th{background:#eaf1fb}tr{break-inside:avoid}thead{display:table-header-group}.bar{display:inline-block;height:9px;border-radius:5px;background:#3482ff;margin-left:6px;vertical-align:middle}
@media print{body{margin:0;padding:0;font-size:9pt}.kpi b{font-size:16px}}
</style><body><h1>考试分析报告</h1><p class="sub">${esc(a.subtitle)}</p><div class="kpi">""")
        listOf("平均分" to num(s.avg), "平均得分率" to pct(s.pct), "中位数" to num(s.median), "最高 / 最低" to "${num(s.max)} / ${num(s.min)}",
            "及格率" to pct(s.passRate), "优秀率" to pct(s.excellentRate), "标准差" to num(s.std), "难度 / 区分度" to "${coef(s.difficulty)} / ${coef(s.discrimination)}")
            .forEach { (k, v) -> append("<div><b>${esc(v)}</b><span>${esc(k)}</span></div>") }
        append("</div><h2>主要发现</h2><ul class=\"f\">")
        a.findings.forEach { append("<li class=\"${it.tone}\">${esc(it.text)}</li>") }
        append("</ul>")
        for (t in tables(a)) {
            if (t.title == "概览") continue
            append("<h2>${esc(t.title)}</h2>")
            if (t.note.isNotEmpty()) append("<p class=\"note\">${esc(t.note)}</p>")
            if (t.rows.isEmpty()) { append("<p class=\"note\">暂无记录</p>"); continue }
            val max = t.bar?.let { b -> t.rows.maxOfOrNull { (it.getOrNull(b) as? Number)?.toDouble() ?: 0.0 } }?.takeIf { it > 0 }
            append("<table><thead><tr>")
            t.columns.forEach { append("<th>${esc(it)}</th>") }
            append("</tr></thead><tbody>")
            for (r in t.rows) {
                append("<tr>")
                t.columns.indices.forEach { i ->
                    val v = r.getOrNull(i)
                    append("<td>${if (v == null && i >= r.size) "" else esc(v)}")
                    if (i == t.bar && max != null && v is Number) append("<span class=\"bar\" style=\"width:${(v.toDouble() / max * 120).toInt().coerceAtLeast(2)}px\"></span>")
                    append("</td>")
                }
                append("</tr>")
            }
            append("</tbody></table>")
        }
        append("</body></html>")
    }
}
