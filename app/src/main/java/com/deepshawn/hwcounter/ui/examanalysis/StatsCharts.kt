@file:OptIn(ExperimentalLayoutApi::class)

package com.deepshawn.hwcounter.ui.examanalysis

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepshawn.hwcounter.data.Analytics
import com.deepshawn.hwcounter.data.GradeReport
import com.deepshawn.hwcounter.data.GradeStat
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 统计页（考试栏目、作业评分）共用的图表，安卓与 Windows 用同一份代码。
 * 数值一律为 0–100 的百分数。
 */

@Composable private fun sub() = MiuixTheme.colorScheme.onSurfaceVariantSummary

@Composable
private fun Cap(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) =
    Text(text, modifier, fontSize = 12.sp, color = sub(), textAlign = align, lineHeight = 17.sp)

@Composable
private fun Key(items: List<Pair<Color, String>>, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { (c, t) -> Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(8.dp).clip(CircleShape).background(c)); Spacer(Modifier.width(5.dp)); Cap(t) } }
    }
}

@Composable
private fun Tip(text: String) = Text(
    text, Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(MiuixTheme.colorScheme.primary.copy(alpha = 0.08f)).padding(horizontal = 10.dp, vertical = 6.dp),
    fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurface, maxLines = 3,
)

private fun p0(v: Double?) = if (v == null || !v.isFinite()) "—" else "${v.roundToInt()}%"

// ———————————————————— 通用图表 ————————————————————

/** 一根百分比堆叠柱：parts 为从上到下各段占比（0–100，合计约 100） */
data class StackCol(val label: String, val parts: List<Double>, val detail: String, val id: String? = null)

/** 百分比堆叠柱状图：点按查看构成，再点一次打开 */
@Composable
fun StackColumns(cols: List<StackCol>, colors: List<Color>, legend: List<String>, hint: String, onOpen: ((String) -> Unit)? = null, height: Dp = 130.dp) {
    if (cols.isEmpty()) return
    var sel by remember(cols) { mutableStateOf<Int?>(null) }
    Column {
        Tip(sel?.let { cols[it].detail } ?: hint)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(if (cols.size > 10) 3.dp else 6.dp)) {
            cols.forEachIndexed { i, col ->
                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(MiuixTheme.colorScheme.dividerLine)
                    .clickable { if (sel == i) col.id?.let { onOpen?.invoke(it) }; sel = i }) {
                    col.parts.forEachIndexed { k, v -> if (v > 0.05) Box(Modifier.fillMaxWidth().weight(v.toFloat()).background(colors[k].copy(alpha = if (sel == null || sel == i) 1f else 0.45f))) }
                    val rest = 100 - col.parts.sum()
                    if (rest > 0.5) Spacer(Modifier.fillMaxWidth().weight(rest.toFloat()))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(if (cols.size > 10) 3.dp else 6.dp)) {
            cols.forEachIndexed { i, c -> Text(c.label, Modifier.weight(1f), fontSize = 10.sp, color = if (i == sel) MiuixTheme.colorScheme.onSurface else sub(), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Key(legend.mapIndexed { i, t -> colors[i] to t }, Modifier.padding(top = 6.dp))
    }
}

data class LineSeries(val name: String, val color: Color, val values: List<Double?>, val dashed: Boolean = false)

/** 多条折线（0–100），点按某一列查看数值 */
@Composable
fun MultiLine(labels: List<String>, series: List<LineSeries>, readout: (Int) -> String, height: Dp = 160.dp, guide: Double? = 60.0, onOpen: ((Int) -> Unit)? = null) {
    if (labels.size < 2) return
    var sel by remember(labels, series) { mutableStateOf(labels.lastIndex) }
    val grid = MiuixTheme.colorScheme.dividerLine
    val surface = MiuixTheme.colorScheme.surface
    val on = MiuixTheme.colorScheme.onSurface
    Column {
        Tip(readout(sel))
        Spacer(Modifier.height(8.dp))
        Row {
            Column(Modifier.height(height), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) { Cap("100%"); Cap("50%"); Cap("0") }
            Spacer(Modifier.width(6.dp))
            Canvas(Modifier.weight(1f).height(height).pointerInput(labels) {
                detectTapGestures { o ->
                    val i = ((o.x / size.width) * (labels.size - 1)).roundToInt().coerceIn(0, labels.lastIndex)
                    if (i == sel) onOpen?.invoke(i); sel = i
                }
            }) {
                val pad = 6.dp.toPx(); val w = size.width - pad * 2
                fun x(i: Int) = pad + w * i / (labels.size - 1)
                fun y(v: Double) = (size.height - v.coerceIn(0.0, 100.0) / 100 * size.height).toFloat()
                listOf(0.0, 50.0, 100.0).forEach { drawLine(grid, Offset(0f, y(it)), Offset(size.width, y(it)), 1f) }
                guide?.let { drawLine(ExamPalette.WARN.copy(alpha = 0.5f), Offset(0f, y(it)), Offset(size.width, y(it)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 5f))) }
                drawLine(on.copy(alpha = 0.25f), Offset(x(sel), 0f), Offset(x(sel), size.height), 1.dp.toPx())
                series.forEach { s ->
                    val path = Path(); var open = false
                    s.values.forEachIndexed { i, v -> if (v == null) open = false else { if (open) path.lineTo(x(i), y(v)) else path.moveTo(x(i), y(v)); open = true } }
                    drawPath(path, s.color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, pathEffect = if (s.dashed) PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) else null))
                    s.values.forEachIndexed { i, v -> if (v != null) {
                        val r = if (i == sel) 5.dp.toPx() else 3.dp.toPx()
                        drawCircle(surface, r + 1.dp.toPx(), Offset(x(i), y(v))); drawCircle(s.color, r, Offset(x(i), y(v)))
                    } }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 36.dp, top = 4.dp)) {
            Cap(labels.first(), Modifier.weight(1f)); Cap(labels.last(), Modifier.weight(1f), TextAlign.End)
        }
        Key(series.map { it.color to it.name + if (it.dashed) "（虚线）" else "" } + listOfNotNull(guide?.let { ExamPalette.WARN to "${it.roundToInt()}% 线" }), Modifier.padding(top = 6.dp))
    }
}

/** 按 10 个百分点分档的直方图；names 为每个值对应的姓名（点按某档显示名单） */
@Composable
fun PctHistogram(values: List<Pair<String, Double>>, hint: String, height: Dp = 120.dp, marker: Double? = null) {
    if (values.isEmpty()) return
    fun bin(v: Double) = (v / 10).toInt().coerceIn(0, 9)
    val counts = IntArray(10).also { a -> values.forEach { a[bin(it.second)]++ } }
    val max = counts.max().coerceAtLeast(1)
    var sel by remember(values) { mutableStateOf<Int?>(null) }
    val on = MiuixTheme.colorScheme.onSurface
    Column {
        Tip(sel?.let { i ->
            val names = values.filter { bin(it.second) == i }.sortedByDescending { it.second }.map { it.first }
            "${i * 10}–${i * 10 + 10}%：${counts[i]} 人" + if (names.isNotEmpty()) "（" + names.take(10).joinToString("、") + (if (names.size > 10) " 等" else "") + "）" else ""
        } ?: hint)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(height)) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
                for (i in 0 until 10) {
                    val n = counts[i]
                    Column(Modifier.weight(1f).fillMaxHeight().clickable { sel = if (sel == i) null else i }, verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                        if (n > 0) Text("$n", fontSize = 11.sp, color = sub())
                        val c = ExamPalette.forPct(i * 10 + 5.0)
                        Box(Modifier.fillMaxWidth().height(((height.value - 20) * n / max).coerceAtLeast(if (n > 0) 3f else 1f).dp)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(if (n == 0) MiuixTheme.colorScheme.dividerLine else if (sel == null || sel == i) c else c.copy(alpha = 0.35f)))
                    }
                }
            }
            if (marker != null) Canvas(Modifier.matchParentSize()) {
                val px = (marker.coerceIn(0.0, 100.0) / 100 * size.width).toFloat()
                drawLine(on, Offset(px, 0f), Offset(px, size.height), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 0 until 10) Text("${i * 10}", Modifier.weight(1f), fontSize = 10.sp, color = sub(), maxLines = 1)
        }
    }
}

/** 一条按人数分段的横条 + 图例 */
@Composable
fun ShareBar(parts: List<Triple<String, Int, Color>>, modifier: Modifier = Modifier) {
    val total = parts.sumOf { it.second }
    if (total == 0) return
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(6.dp)).background(MiuixTheme.colorScheme.dividerLine)) {
            parts.forEach { (_, n, c) ->
                if (n > 0) Box(Modifier.weight(n.toFloat() / total).fillMaxHeight().background(c), contentAlignment = Alignment.Center) {
                    if (n * 8 >= total) Text("$n", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Key(parts.map { (l, n, c) -> c to "$l $n 人 · ${p0(n * 100.0 / total)}" }, Modifier.padding(top = 8.dp))
    }
}

data class DivItem(val label: String, val value: Int, val id: String? = null)

/** 左右发散条形图：正数向右（绿），负数向左（红） */
@Composable
fun DivergingBars(items: List<DivItem>, unit: String = "", onOpen: ((String) -> Unit)? = null) {
    if (items.isEmpty()) return
    val max = items.maxOf { abs(it.value) }.coerceAtLeast(1)
    val axis = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.3f)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { d ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).then(if (onOpen != null && d.id != null) Modifier.clickable { onOpen(d.id) } else Modifier), verticalAlignment = Alignment.CenterVertically) {
                Text(d.label, Modifier.width(64.dp), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.weight(1f).height(16.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
                        if (d.value < 0) Box(Modifier.fillMaxWidth(-d.value.toFloat() / max).fillMaxHeight().clip(RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp)).background(ExamPalette.BAD))
                    }
                    Box(Modifier.width(1.dp).fillMaxHeight().background(axis))
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                        if (d.value > 0) Box(Modifier.fillMaxWidth(d.value.toFloat() / max).fillMaxHeight().clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)).background(ExamPalette.GOOD))
                    }
                }
                Text((if (d.value > 0) "↑" else if (d.value < 0) "↓" else "") + abs(d.value) + unit, Modifier.width(48.dp), fontSize = 12.sp, textAlign = TextAlign.End,
                    color = if (d.value > 0) ExamPalette.GOOD else if (d.value < 0) ExamPalette.BAD else sub(), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

data class QualityDot(val label: String, val difficulty: Double, val discrimination: Double, val id: String? = null)

/** 试卷质量地图：横轴平均得分率（难度），纵轴区分度；背景色带表示区分度好坏 */
@Composable
fun QualityMap(points: List<QualityDot>, onOpen: ((String) -> Unit)? = null, height: Dp = 180.dp) {
    if (points.isEmpty()) return
    var sel by remember(points) { mutableStateOf(points.lastIndex) }
    val on = MiuixTheme.colorScheme.onSurface
    val primary = MiuixTheme.colorScheme.primary
    val grid = MiuixTheme.colorScheme.dividerLine
    val top = maxOf(0.6, points.maxOf { it.discrimination } + 0.05)
    val bottom = minOf(0.0, points.minOf { it.discrimination } - 0.05)
    Column {
        val s = points[sel]
        Tip("${s.label}：平均得分率 ${p0(s.difficulty)}（${Analytics.difficultyText(s.difficulty / 100)}），区分度 ${"%.2f".format(s.discrimination)}（${Analytics.discriminationText(s.discrimination)}）" + if (onOpen != null && s.id != null) "。再点一次打开" else "")
        Spacer(Modifier.height(8.dp))
        Row {
            Column(Modifier.height(height), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) { Cap("%.1f".format(top)); Cap("%.1f".format((top + bottom) / 2)); Cap("%.1f".format(bottom)) }
            Spacer(Modifier.width(6.dp))
            Canvas(Modifier.weight(1f).height(height).pointerInput(points) {
                detectTapGestures { o ->
                    val best = points.indices.minByOrNull { i ->
                        val px = (points[i].difficulty / 100 * size.width).toFloat(); val py = ((top - points[i].discrimination) / (top - bottom) * size.height).toFloat()
                        (px - o.x) * (px - o.x) + (py - o.y) * (py - o.y)
                    } ?: return@detectTapGestures
                    if (best == sel) points[best].id?.let { onOpen?.invoke(it) }; sel = best
                }
            }) {
                fun px(v: Double) = (v.coerceIn(0.0, 100.0) / 100 * size.width).toFloat()
                fun py(v: Double) = ((top - v) / (top - bottom) * size.height).toFloat()
                val zones = listOf(Triple(top, 0.4, ExamPalette.GOOD), Triple(0.4, 0.3, ExamPalette.BLUE), Triple(0.3, 0.2, ExamPalette.GRAY), Triple(0.2, bottom, ExamPalette.WARN))
                zones.forEach { (hi, lo, c) -> if (hi > lo) drawRect(c.copy(alpha = 0.08f), Offset(0f, py(hi)), Size(size.width, py(lo) - py(hi))) }
                listOf(0.0, 0.2, 0.3, 0.4).filter { it in bottom..top }.forEach { drawLine(grid, Offset(0f, py(it)), Offset(size.width, py(it)), 1f) }
                listOf(40.0, 60.0, 80.0).forEach { drawLine(grid, Offset(px(it), 0f), Offset(px(it), size.height), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 5f))) }
                if (points.size > 1) {
                    val path = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(px(p.difficulty), py(p.discrimination)) else lineTo(px(p.difficulty), py(p.discrimination)) } }
                    drawPath(path, primary.copy(alpha = 0.25f), style = Stroke(1.dp.toPx()))
                }
                points.forEachIndexed { i, p ->
                    val c = when { p.discrimination >= 0.4 -> ExamPalette.GOOD; p.discrimination >= 0.3 -> ExamPalette.BLUE; p.discrimination >= 0.2 -> ExamPalette.GRAY; else -> ExamPalette.WARN }
                    val r = if (i == sel) 6.dp.toPx() else 4.5.dp.toPx()
                    drawCircle(c, r, Offset(px(p.difficulty), py(p.discrimination)))
                    if (i == sel) drawCircle(on, r + 2.dp.toPx(), Offset(px(p.difficulty), py(p.discrimination)), style = Stroke(1.5.dp.toPx()))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 30.dp, top = 4.dp)) { Cap("0"); Spacer(Modifier.weight(1f)); Cap("平均得分率（越靠右越容易）"); Spacer(Modifier.weight(1f)); Cap("100%") }
        Key(listOf(ExamPalette.GOOD to "区分度很好 ≥0.4", ExamPalette.BLUE to "良好 0.3–0.4", ExamPalette.GRAY to "一般 0.2–0.3", ExamPalette.WARN to "偏低 <0.2"), Modifier.padding(top = 6.dp))
    }
}

// ———————————————————— 统计页的考试图表 ————————————————————

private val EXAM_COLORS = listOf(ExamPalette.GOOD, ExamPalette.BLUE, ExamPalette.TEAL, ExamPalette.WARN, ExamPalette.BAD)
private val EXAM_LEGEND = listOf("优秀 ≥85%", "良好 75–85%", "及格 60–75%", "不及格 40–60%", "低分 <40%")

private val mdFormat = java.text.SimpleDateFormat("M/d", java.util.Locale.CHINA)
private fun shortDate(t: Long): String = synchronized(mdFormat) { mdFormat.format(java.util.Date(t)) }

/** 各场平均得分率、及格率、优秀率走势 */
@Composable
fun ExamRatesTrend(r: Analytics.ExamReport, onOpenExam: (String) -> Unit) {
    val ex = r.exams.takeLast(16)
    if (ex.size < 2) return
    val st = ex.map { r.stats.getValue(it.id) }
    MultiLine(
        ex.map { shortDate(it.date) },
        listOf(
            LineSeries("平均得分率", MiuixTheme.colorScheme.primary, ex.mapIndexed { i, e -> if (e.fullScore > 0) st[i].avg / e.fullScore * 100 else null }),
            LineSeries("及格率", ExamPalette.GOOD, st.map { it.passRate * 100 }, dashed = true),
            LineSeries("优秀率", ExamPalette.TEAL, st.map { it.excellentRate * 100 }, dashed = true),
        ),
        readout = { i -> val e = ex[i]; val s = st[i]; "${shortDate(e.date)} ${"${e.subject} ${e.title}".trim()}：平均 ${p0(if (e.fullScore > 0) s.avg / e.fullScore * 100 else null)}，及格 ${p0(s.passRate * 100)}，优秀 ${p0(s.excellentRate * 100)}，${s.count} 人。再点一次打开" },
        onOpen = { onOpenExam(ex[it].id) },
    )
}

/** 各场成绩构成（五档百分比堆叠柱） */
@Composable
fun ExamMixColumns(r: Analytics.ExamReport, onOpenExam: (String) -> Unit) {
    val ex = r.exams.takeLast(16)
    if (ex.isEmpty()) return
    val cols = ex.map { e ->
        val s = r.stats.getValue(e.id)
        val parts = listOf(s.excellentRate, s.goodRate - s.excellentRate, s.passRate - s.goodRate, 1 - s.passRate - s.lowRate, s.lowRate).map { (it * 100).coerceAtLeast(0.0) }
        StackCol(shortDate(e.date), parts, "${"${e.subject} ${e.title}".trim()}（${s.count} 人）：" + EXAM_LEGEND.indices.joinToString("，") { "${EXAM_LEGEND[it].substringBefore(" ")} ${p0(parts[it])}" }, e.id)
    }
    StackColumns(cols, EXAM_COLORS, EXAM_LEGEND, "每根柱是一场考试，从上到下为优秀到低分的占比。点按查看，再点一次打开", onOpenExam)
}

/** 难度与区分度地图 */
@Composable
fun ExamQualityMap(r: Analytics.ExamReport, onOpenExam: (String) -> Unit) =
    QualityMap(r.quality.takeLast(16).map { QualityDot("${shortDate(it.exam.date)} ${"${it.exam.subject} ${it.exam.title}".trim()}", it.difficulty * 100, it.discrimination, it.exam.id) }, onOpenExam)

/** 学生平均得分率分布 + 稳定性构成 */
@Composable
fun ExamStudentSpread(r: Analytics.ExamReport) {
    val v = r.students.mapNotNull { s -> s.avgPct?.let { s.student.name to it * 100 } }
    if (v.isEmpty()) return
    Column {
        PctHistogram(v, "每位同学各场平均得分率的分布（虚线为全班平均 ${p0(v.map { it.second }.average())}），点按查看名单", marker = v.map { it.second }.average())
        val std = r.students.mapNotNull { it.stdPct }
        if (std.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text("成绩稳定性（各场得分率的波动）", fontSize = 13.sp, color = sub(), fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 6.dp))
            ShareBar(listOf(
                Triple("稳定 <6", std.count { it < 0.06 }, ExamPalette.GOOD),
                Triple("一般 6–12", std.count { it >= 0.06 && it < 0.12 }, ExamPalette.BLUE),
                Triple("波动大 ≥12", std.count { it >= 0.12 }, ExamPalette.WARN),
            ))
        }
    }
}

/** 名次进退发散条 */
@Composable
fun ExamRankShifts(r: Analytics.ExamReport, onOpenStudent: (String) -> Unit) {
    val items = (r.improvers + r.decliners).filter { (it.rankChange ?: 0) != 0 }.sortedByDescending { it.rankChange ?: 0 }
        .map { DivItem(it.student.name, it.rankChange ?: 0, it.student.id) }
    DivergingBars(items, " 名", onOpenStudent)
}

// ———————————————————— 作业评分图表 ————————————————————

private val GRADE_COLORS = listOf(ExamPalette.GOOD, ExamPalette.BLUE, ExamPalette.WARN, ExamPalette.BAD)
private val GRADE_LEGEND = listOf("全部完成", "80–100%", "60–80%", "不足 60%")

/** 完成度构成：全部完成、80–100%、60–80%、不足 60%（0–100） */
fun GradeStat.mix() = listOf(fullRate, highRate - fullRate, passRate - highRate, lowRate).map { (it * 100).coerceAtLeast(0.0) }

/** 单次作业的完成度构成条 */
@Composable
fun GradeMixBar(st: GradeStat, modifier: Modifier = Modifier) {
    if (st.count == 0) return
    val counts = listOf(st.fullRate, st.highRate - st.fullRate, st.passRate - st.highRate, st.lowRate).map { (it * st.count).roundToInt().coerceAtLeast(0) }
    ShareBar(GRADE_LEGEND.indices.map { Triple(GRADE_LEGEND[it], counts[it], GRADE_COLORS[it]) }, modifier)
}

/** 作业评分汇总图：完成度走势、每次构成、同学平均完成度分布 */
@Composable
fun GradeReportCharts(r: GradeReport, onOpenAssignment: (String) -> Unit) {
    val list = r.assignments.takeLast(16)
    if (list.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (list.size >= 2) Column {
            Text("完成度走势", fontSize = 13.sp, color = sub(), fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 6.dp))
            MultiLine(
                list.map { shortDate(it.first.createdAt) },
                listOf(
                    LineSeries("平均完成度", MiuixTheme.colorScheme.primary, list.map { it.second.avg }),
                    LineSeries("全部完成比例", ExamPalette.GOOD, list.map { it.second.fullRate * 100 }, dashed = true),
                    LineSeries("不足 60% 比例", ExamPalette.BAD, list.map { it.second.lowRate * 100 }, dashed = true),
                ),
                readout = { i -> val (a, s) = list[i]; "${shortDate(a.createdAt)}「${a.title}」：平均 ${p0(s.avg)}，全部完成 ${p0(s.fullRate * 100)}，不足 60% ${p0(s.lowRate * 100)}，${s.count} 人。再点一次打开" },
                guide = null, onOpen = { onOpenAssignment(list[it].first.id) },
            )
        }
        Column {
            Text("每次完成度构成", fontSize = 13.sp, color = sub(), fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 6.dp))
            StackColumns(list.map { (a, s) -> val m = s.mix(); StackCol(shortDate(a.createdAt), m, "「${a.title}」（${s.count} 人）：" + GRADE_LEGEND.indices.joinToString("，") { "${GRADE_LEGEND[it]} ${p0(m[it])}" }, a.id) },
                GRADE_COLORS, GRADE_LEGEND, "每根柱是一次作业，点按查看构成，再点一次打开", onOpenAssignment)
        }
        val v = r.students.map { it.student.name to it.avg }
        if (v.size >= 2) Column {
            Text("同学平均完成度分布", fontSize = 13.sp, color = sub(), fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 6.dp))
            PctHistogram(v, "每位同学所有评分作业的平均完成度，点按查看名单", marker = r.avg)
        }
    }
}
