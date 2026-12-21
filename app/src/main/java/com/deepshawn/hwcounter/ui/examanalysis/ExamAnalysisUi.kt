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
import androidx.compose.ui.geometry.CornerRadius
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
import com.deepshawn.hwcounter.data.ExamAnalysis
import com.deepshawn.hwcounter.data.ExamAnalysis.Companion.coef
import com.deepshawn.hwcounter.data.ExamAnalysis.Companion.num
import com.deepshawn.hwcounter.data.ExamAnalysis.Companion.pct
import com.deepshawn.hwcounter.data.ExamAnalysis.Companion.pts
import com.deepshawn.hwcounter.data.Student
import com.deepshawn.hwcounter.data.fmtDay
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/**
 * 考试分析的图表与分块（安卓、Windows 共用同一份界面代码）。
 * 每个分块只画内容，外层卡片和标题由各端页面提供。
 */
object ExamPalette {
    val GOOD = Color(0xFF169B68)
    val BLUE = Color(0xFF3482FF)
    val TEAL = Color(0xFF14A3B8)
    val WARN = Color(0xFFE8792C)
    val BAD = Color(0xFFE5384D)
    val GRAY = Color(0xFF9AA4B2)
    /** 优秀、良好、及格、不及格、低分 */
    val bands = listOf(GOOD, BLUE, TEAL, WARN, BAD)
    fun forPct(p: Double) = when { p >= 85 -> GOOD; p >= 75 -> BLUE; p >= 60 -> TEAL; p >= 40 -> WARN; else -> BAD }
    fun tone(t: ExamAnalysis.Tone, primary: Color) = when (t) { ExamAnalysis.Tone.GOOD -> GOOD; ExamAnalysis.Tone.WARN -> WARN; else -> primary }
    fun delta(x: Double?) = when { x == null -> GRAY; x >= 0.5 -> GOOD; x <= -0.5 -> BAD; else -> GRAY }
}

@Composable private fun sub() = MiuixTheme.colorScheme.onSurfaceVariantSummary

@Composable
private fun Caption(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) =
    Text(text, modifier, fontSize = 12.sp, color = sub(), textAlign = align, lineHeight = 17.sp)

@Composable
private fun Dot(color: Color, size: Dp = 8.dp) = Box(Modifier.size(size).clip(CircleShape).background(color))

@Composable
private fun Legend(items: List<Pair<Color, String>>, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { (c, t) -> Row(verticalAlignment = Alignment.CenterVertically) { Dot(c); Spacer(Modifier.width(5.dp)); Caption(t) } }
    }
}

/** 选中点的说明条 */
@Composable
private fun Readout(text: String) = Text(
    text, Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(MiuixTheme.colorScheme.primary.copy(alpha = 0.08f)).padding(horizontal = 10.dp, vertical = 6.dp),
    fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurface, maxLines = 2,
)

// ———————————————————— 概览 ————————————————————

@Composable
private fun Kpi(label: String, value: String, note: String?, modifier: Modifier, color: Color? = null) {
    Column(modifier.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = color ?: MiuixTheme.colorScheme.onSurface, maxLines = 1)
        Text(label, fontSize = 11.sp, color = sub(), maxLines = 1)
        if (note != null) Text(note, fontSize = 10.sp, color = sub(), maxLines = 1)
    }
}

/** 八个核心指标 + 登记情况条 */
@Composable
fun ExamOverview(a: ExamAnalysis, modifier: Modifier = Modifier) {
    val s = a.summary
    val cmp = a.compare
    val avgDelta = if (s.pct != null && cmp?.prevPct != null) s.pct - cmp.prevPct else null
    Column(modifier) {
        Row {
            Kpi("平均分", num(s.avg), "得分率 ${pct(s.pct)}", Modifier.weight(1f))
            Kpi("中位数", num(s.median), "Q1 ${num(s.q1)} · Q3 ${num(s.q3)}", Modifier.weight(1f))
            Kpi("最高", num(s.max), if (s.fullMarks != null && s.fullMarks > 0) "满分 ${s.fullMarks} 人" else null, Modifier.weight(1f), ExamPalette.GOOD)
            Kpi("最低", num(s.min), "极差 ${num(s.range)}", Modifier.weight(1f), ExamPalette.BAD)
        }
        Row(Modifier.padding(top = 4.dp)) {
            Kpi("及格率", pct(s.passRate), "良好率 ${pct(s.goodRate)}", Modifier.weight(1f))
            Kpi("优秀率", pct(s.excellentRate), "低分率 ${pct(s.lowRate)}", Modifier.weight(1f))
            Kpi("标准差", num(s.std), s.cv?.let { "变异系数 ${pct(it)}" }, Modifier.weight(1f))
            Kpi("较上次", if (avgDelta == null) "—" else pts(avgDelta), if (avgDelta == null) null else "全班平均得分率", Modifier.weight(1f), if (avgDelta == null) null else ExamPalette.delta(avgDelta))
        }
        Spacer(Modifier.height(10.dp))
        ParticipationBar(a.participation)
    }
}

@Composable
fun ParticipationBar(p: ExamAnalysis.Participation) {
    val parts = listOf(p.scored to ExamPalette.BLUE, p.absent to ExamPalette.WARN, p.missing to ExamPalette.GRAY, p.invalid to ExamPalette.BAD).filter { it.first > 0 }
    val total = parts.sumOf { it.first }.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(MiuixTheme.colorScheme.dividerLine)) {
        parts.forEach { (n, c) -> Box(Modifier.weight(n.toFloat() / total).fillMaxHeight().background(c)) }
    }
    Legend(listOfNotNull(
        ExamPalette.BLUE to "有效成绩 ${p.scored}",
        (ExamPalette.WARN to "缺考 ${p.absent}").takeIf { p.absent > 0 },
        (ExamPalette.GRAY to "未录入 ${p.missing}").takeIf { p.missing > 0 },
        (ExamPalette.BAD to "成绩异常 ${p.invalid}").takeIf { p.invalid > 0 },
    ), Modifier.padding(top = 6.dp))
    Caption("名单 ${p.roster} 人" + (if (p.outside > 0) " · 名单外记录 ${p.outside} 条未计入" else "") + (if (p.conflicts > 0) " · ${p.conflicts} 人同时有成绩和缺考，按缺考统计" else ""))
}

@Composable
fun FindingList(items: List<ExamAnalysis.Finding>, modifier: Modifier = Modifier) {
    val primary = MiuixTheme.colorScheme.primary
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEach { f ->
            Row {
                Box(Modifier.padding(top = 6.dp)) { Dot(ExamPalette.tone(f.tone, primary)) }
                Spacer(Modifier.width(10.dp))
                Text(f.text, fontSize = 14.sp, lineHeight = 21.sp, color = MiuixTheme.colorScheme.onSurface)
            }
        }
    }
}

// ———————————————————— 分布 ————————————————————

/** 分数段直方图：柱色对应分档，虚线标平均，点线标中位数 */
@Composable
fun ScoreHistogram(a: ExamAnalysis, height: Dp = 150.dp) {
    if (a.bins.isEmpty()) return Caption("满分无效，无法分段。")
    val bins = a.bins
    val max = bins.maxOf { it.count }.coerceAtLeast(1)
    var sel by remember(a) { mutableStateOf<Int?>(null) }
    val line = MiuixTheme.colorScheme.onSurface
    val n = a.summary.count
    Column {
        Readout(sel?.let { i -> val b = bins[i]; "${b.label}（${num(b.rawLo)}–${num(b.rawHi)} 分）：${b.count} 人，占 ${pct(if (n > 0) b.count * 100.0 / n else null)}" }
            ?: "点按柱子查看人数。虚线为平均 ${pct(a.summary.pct)}，点线为中位数 ${pct(a.summary.median?.let { m -> a.full?.let { m / it * 100 } })}")
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(height)) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
                bins.forEachIndexed { i, b ->
                    Column(Modifier.weight(1f).fillMaxHeight().clickable { sel = if (sel == i) null else i }, verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                        if (b.count > 0) Text("${b.count}", fontSize = 11.sp, color = sub())
                        val c = ExamPalette.forPct(b.lo + 5.0)
                        Box(Modifier.fillMaxWidth().height(((height.value - 20) * b.count / max).coerceAtLeast(if (b.count > 0) 3f else 1f).dp)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(if (b.count == 0) MiuixTheme.colorScheme.dividerLine else if (sel == null || sel == i) c else c.copy(alpha = 0.35f)))
                    }
                }
            }
            Canvas(Modifier.matchParentSize()) {
                fun x(p: Double) = (p.coerceIn(0.0, 100.0) / 100 * size.width).toFloat()
                a.summary.pct?.let { drawLine(line, Offset(x(it), 0f), Offset(x(it), size.height), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))) }
                val med = a.summary.median?.let { m -> a.full?.let { m / it * 100 } }
                med?.let { drawLine(line.copy(alpha = 0.6f), Offset(x(it), 0f), Offset(x(it), size.height), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 5f))) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            bins.forEach { Text("${it.lo}", Modifier.weight(1f), fontSize = 10.sp, color = sub(), textAlign = TextAlign.Start, maxLines = 1) }
        }
        if (a.bonus > 0) Caption("另有 ${a.bonus} 人超过满分（含加分）。", Modifier.padding(top = 4.dp))
    }
}

/** 分档堆叠条 + 每档人数 */
@Composable
fun BandStack(a: ExamAnalysis) {
    if (a.bands.isEmpty()) return
    val total = a.bands.sumOf { it.count }.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(6.dp)).background(MiuixTheme.colorScheme.dividerLine)) {
        a.bands.forEachIndexed { i, b ->
            if (b.count > 0) Box(Modifier.weight(b.count.toFloat() / total).fillMaxHeight().background(ExamPalette.bands[i]), contentAlignment = Alignment.Center) {
                if (b.count * 8 >= total) Text("${b.count}", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    Legend(a.bands.mapIndexed { i, b -> ExamPalette.bands[i] to "${b.label} ${b.count} 人 · ${pct(b.rate)}" }, Modifier.padding(top = 8.dp))
}

/** 箱线图：须为最低到最高，箱为 Q1–Q3，粗线为中位数，圆点为平均分，竖虚线为及格线 */
@Composable
fun BoxPlot(a: ExamAnalysis) {
    val s = a.summary
    if (s.count == 0 || s.min == null || s.max == null || s.q1 == null || s.q3 == null || s.median == null) return
    val top = maxOf(a.full ?: s.max, s.max).coerceAtLeast(1e-9)
    val primary = MiuixTheme.colorScheme.primary
    val on = MiuixTheme.colorScheme.onSurface
    val grid = MiuixTheme.colorScheme.dividerLine
    Column {
        Canvas(Modifier.fillMaxWidth().height(48.dp)) {
            fun x(v: Double) = (v / top * size.width).toFloat()
            val cy = size.height / 2
            drawLine(grid, Offset(0f, cy), Offset(size.width, cy), 1.dp.toPx())
            a.full?.let { f -> val px = x(f * 0.6); drawLine(ExamPalette.WARN, Offset(px, 0f), Offset(px, size.height), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))) }
            drawLine(on, Offset(x(s.min), cy), Offset(x(s.max), cy), 1.5.dp.toPx())
            listOf(s.min, s.max).forEach { drawLine(on, Offset(x(it), cy - 8.dp.toPx()), Offset(x(it), cy + 8.dp.toPx()), 1.5.dp.toPx()) }
            val h = 26.dp.toPx()
            drawRoundRect(primary.copy(alpha = 0.22f), Offset(x(s.q1), cy - h / 2), Size((x(s.q3) - x(s.q1)).coerceAtLeast(2f), h), CornerRadius(4.dp.toPx()))
            drawRoundRect(primary, Offset(x(s.q1), cy - h / 2), Size((x(s.q3) - x(s.q1)).coerceAtLeast(2f), h), CornerRadius(4.dp.toPx()), style = Stroke(1.5.dp.toPx()))
            drawLine(primary, Offset(x(s.median), cy - h / 2), Offset(x(s.median), cy + h / 2), 3.dp.toPx(), cap = StrokeCap.Round)
            s.avg?.let { drawCircle(ExamPalette.WARN, 5.dp.toPx(), Offset(x(it), cy)) }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("最低" to s.min, "Q1" to s.q1, "中位" to s.median, "Q3" to s.q3, "最高" to s.max).forEach { (k, v) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(num(v), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Caption(k)
                }
            }
        }
        Legend(listOf(primary to "中间一半同学：${num(s.q1)}–${num(s.q3)} 分", ExamPalette.WARN to "平均 ${num(s.avg)} 分 · 虚线为及格线"), Modifier.padding(top = 6.dp))
        s.shapeText?.let { Caption("分布形态：$it（偏度 ${coef(s.skew)}）", Modifier.padding(top = 4.dp)) }
    }
}

// ———————————————————— 试卷质量 ————————————————————

@Composable
private fun Meter(label: String, value: Double?, max: Double, zones: List<Pair<Double, Color>>, valueText: String, verdict: String?) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(label, Modifier.weight(1f), fontSize = 13.sp)
            Text(valueText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (verdict != null) Text("  $verdict", fontSize = 13.sp, color = sub())
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(10.dp)) {
            Row(Modifier.fillMaxSize().clip(CircleShape)) {
                var last = 0.0
                zones.forEach { (end, c) -> Box(Modifier.weight(((end - last) / max).toFloat().coerceAtLeast(0.001f)).fillMaxHeight().background(c.copy(alpha = 0.35f))); last = end }
            }
            if (value != null) Canvas(Modifier.matchParentSize()) {
                val px = (value.coerceIn(0.0, max) / max * size.width).toFloat()
                drawCircle(Color.White, 7.dp.toPx(), Offset(px, size.height / 2))
                drawCircle(Color(0xFF18243B), 5.dp.toPx(), Offset(px, size.height / 2))
            }
        }
    }
}

@Composable
fun QualityPanel(a: ExamAnalysis) {
    val s = a.summary
    if (s.count == 0) return Caption("暂无有效成绩。")
    Meter("难度系数 P（越大越容易）", s.difficulty, 1.0,
        listOf(0.55 to ExamPalette.BAD, 0.7 to ExamPalette.WARN, 0.85 to ExamPalette.GOOD, 1.0 to ExamPalette.BLUE), coef(s.difficulty), s.difficultyText)
    if (s.discrimination != null) Meter("区分度 D（前 27% 与后 27% 之差）", s.discrimination, 0.6,
        listOf(0.2 to ExamPalette.BAD, 0.3 to ExamPalette.WARN, 0.4 to ExamPalette.TEAL, 0.6 to ExamPalette.GOOD), coef(s.discrimination), s.discriminationText)
    else Caption("至少 4 份有效成绩才计算区分度。")
    if (s.top27 != null && s.bottom27 != null) {
        Spacer(Modifier.height(6.dp))
        PctBars(listOf(Triple("高分组", s.top27, ExamPalette.GOOD), Triple("全班", s.pct ?: 0.0, MiuixTheme.colorScheme.primary), Triple("低分组", s.bottom27, ExamPalette.BAD)))
    }
    Caption("难度：≥0.85 偏易，0.7–0.85 适中，0.55–0.7 偏难，<0.55 很难。区分度：≥0.4 很好，0.3–0.4 良好，0.2–0.3 一般，<0.2 偏低。按本班成绩估计，仅供参考。", Modifier.padding(top = 8.dp))
}

/** 0–100 的横向条 */
@Composable
fun PctBars(items: List<Triple<String, Double, Color>>, marker: Double? = null, labelWidth: Dp = 56.dp, trailing: (Int) -> String = { pct(items[it].second) }, onClick: ((Int) -> Unit)? = null) {
    val track = MiuixTheme.colorScheme.secondaryContainer
    val on = MiuixTheme.colorScheme.onSurface
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, (label, v, c) ->
            Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable { onClick(i) } else Modifier), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.width(labelWidth), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.weight(1f).height(12.dp)) {
                    Box(Modifier.fillMaxSize().clip(CircleShape).background(track))
                    Box(Modifier.fillMaxWidth((v / 100).toFloat().coerceIn(0.01f, 1f)).fillMaxHeight().clip(CircleShape).background(c))
                    if (marker != null) Canvas(Modifier.matchParentSize()) {
                        val px = (marker.coerceIn(0.0, 100.0) / 100 * size.width).toFloat()
                        drawLine(on, Offset(px, -3.dp.toPx()), Offset(px, size.height + 3.dp.toPx()), 1.5.dp.toPx())
                    }
                }
                Text(trailing(i), Modifier.widthIn(min = 64.dp).padding(start = 8.dp), fontSize = 12.sp, color = sub(), textAlign = TextAlign.End, maxLines = 1)
            }
        }
    }
}

// ———————————————————— 同科对比 ————————————————————

@Composable
fun CompareSummary(a: ExamAnalysis, c: ExamAnalysis.Compare) {
    Caption("对比「${c.exam.title}」（${fmtDay(c.exam.date)}），两场都有成绩 ${c.moves.size} 人")
    Row(Modifier.padding(top = 6.dp)) {
        Kpi("平均得分率", "${pct(c.beforeAvg)}→${pct(c.nowAvg)}", "${pts(c.change)} 个百分点", Modifier.weight(1f), ExamPalette.delta(c.change))
        val dp = if (c.passNow != null && c.passBefore != null) c.passNow - c.passBefore else null
        Kpi("及格率", "${pct(c.passBefore)}→${pct(c.passNow)}", "${pts(dp)} 个百分点", Modifier.weight(1f), ExamPalette.delta(dp))
        Kpi("升档 / 降档", "${c.levelUp} / ${c.levelDown}", "不变 ${c.levelSame}", Modifier.weight(1f))
        Kpi("名次稳定度", coef(c.stability), "两场相关系数", Modifier.weight(1f))
    }
    val total = (c.up + c.flat + c.down).coerceAtLeast(1)
    Row(Modifier.padding(top = 10.dp).fillMaxWidth().height(10.dp).clip(CircleShape)) {
        listOf(c.up to ExamPalette.GOOD, c.flat to ExamPalette.GRAY, c.down to ExamPalette.BAD).forEach { (n, col) -> if (n > 0) Box(Modifier.weight(n.toFloat() / total).fillMaxHeight().background(col)) }
    }
    Legend(listOf(ExamPalette.GOOD to "进步 ${c.up}", ExamPalette.GRAY to "持平 ${c.flat}", ExamPalette.BAD to "退步 ${c.down}"), Modifier.padding(top = 6.dp))
    Caption("变化在 ±3 个百分点以内算持平。", Modifier.padding(top = 2.dp))
}

data class ScatterPoint(val id: String, val x: Double, val y: Double, val label: String)

/** 散点图（0–100 × 0–100）。diagonal 为 true 时画 y = x 参考线，线上方为提高 */
@Composable
fun ScatterPlot(points: List<ScatterPoint>, xLabel: String, yLabel: String, diagonal: Boolean, hint: String, onOpen: ((String) -> Unit)? = null, height: Dp = 220.dp,
                /** 回归线：y = first + second × x */
                fit: Pair<Double, Double>? = null) {
    if (points.isEmpty()) return
    var sel by remember(points) { mutableStateOf<Int?>(null) }
    val primary = MiuixTheme.colorScheme.primary
    val grid = MiuixTheme.colorScheme.dividerLine
    val on = MiuixTheme.colorScheme.onSurface
    val lo = (minOf(points.minOf { it.x }, points.minOf { it.y }) / 10).toInt().times(10).toDouble().coerceIn(0.0, 90.0)
    val hi = maxOf(100.0, points.maxOf { it.x }, points.maxOf { it.y })
    Column {
        Readout(sel?.let { points[it].label } ?: hint)
        Spacer(Modifier.height(8.dp))
        Row {
            Column(Modifier.height(height), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
                Caption(num(hi)); Caption(num((hi + lo) / 2)); Caption(num(lo))
            }
            Spacer(Modifier.width(6.dp))
            Canvas(Modifier.weight(1f).height(height).pointerInput(points) {
                detectTapGestures { o ->
                    val w = size.width.toFloat(); val h = size.height.toFloat()
                    val best = points.indices.minByOrNull { i ->
                        val px = ((points[i].x - lo) / (hi - lo) * w).toFloat(); val py = (h - (points[i].y - lo) / (hi - lo) * h).toFloat()
                        (px - o.x) * (px - o.x) + (py - o.y) * (py - o.y)
                    }
                    if (best != null) { if (sel == best) onOpen?.invoke(points[best].id); sel = best }
                }
            }) {
                fun px(v: Double) = ((v - lo) / (hi - lo) * size.width).toFloat()
                fun py(v: Double) = (size.height - (v - lo) / (hi - lo) * size.height).toFloat()
                listOf(lo, (lo + hi) / 2, hi).forEach { g ->
                    drawLine(grid, Offset(0f, py(g)), Offset(size.width, py(g)), 1f)
                    drawLine(grid, Offset(px(g), 0f), Offset(px(g), size.height), 1f)
                }
                if (diagonal) drawLine(on.copy(alpha = 0.5f), Offset(px(lo), py(lo)), Offset(px(hi), py(hi)), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                fit?.let { (b0, b1) ->
                    val xs = points.map { it.x }
                    val x0 = xs.min(); val x1 = xs.max()
                    if (x1 > x0) drawLine(ExamPalette.WARN, Offset(px(x0), py((b0 + b1 * x0).coerceIn(lo, hi))), Offset(px(x1), py((b0 + b1 * x1).coerceIn(lo, hi))), 2.dp.toPx(), cap = StrokeCap.Round)
                }
                if (lo < 60) {
                    drawLine(ExamPalette.WARN.copy(alpha = 0.5f), Offset(0f, py(60.0)), Offset(size.width, py(60.0)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 5f)))
                }
                points.forEachIndexed { i, p ->
                    val d = p.y - p.x
                    val col = if (!diagonal) primary else if (kotlin.math.abs(d) < ExamAnalysis.STEADY) ExamPalette.GRAY else ExamPalette.delta(d)
                    val r = if (i == sel) 6.dp.toPx() else 4.dp.toPx()
                    drawCircle(col.copy(alpha = if (sel == null || sel == i) 0.85f else 0.35f), r, Offset(px(p.x), py(p.y)))
                    if (i == sel) drawCircle(on, r + 2.dp.toPx(), Offset(px(p.x), py(p.y)), style = Stroke(1.5.dp.toPx()))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 30.dp, top = 4.dp)) {
            Caption(num(lo)); Spacer(Modifier.weight(1f)); Caption(xLabel); Spacer(Modifier.weight(1f)); Caption(num(hi))
        }
        Caption("纵轴：$yLabel" + if (onOpen != null) "。再点一次打开该同学" else "", Modifier.padding(top = 2.dp))
    }
}

/** 档位流向矩阵：行为前一场，列为本场；左下（升档）绿、右上（降档）红 */
@Composable
fun TransitionMatrix(c: ExamAnalysis.Compare) {
    val max = c.matrix.flatten().maxOrNull()?.coerceAtLeast(1) ?: 1
    val cell = Modifier.height(34.dp)
    Column {
        Row {
            Caption("前一场＼本场", Modifier.weight(1.4f).align(Alignment.CenterVertically))
            ExamAnalysis.LEVELS.forEach { Caption(it, Modifier.weight(1f), TextAlign.Center) }
        }
        c.matrix.forEachIndexed { i, row ->
            Row(Modifier.padding(top = 4.dp)) {
                Text(ExamAnalysis.LEVELS[i], Modifier.weight(1.4f).align(Alignment.CenterVertically), fontSize = 13.sp)
                row.forEachIndexed { j, n ->
                    val base = when { j < i -> ExamPalette.GOOD; j > i -> ExamPalette.BAD; else -> ExamPalette.BLUE }
                    Box(cell.weight(1f).padding(horizontal = 2.dp).clip(RoundedCornerShape(6.dp)).background(if (n == 0) MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.5f) else base.copy(alpha = 0.15f + 0.6f * n / max)), contentAlignment = Alignment.Center) {
                        Text(if (n == 0) "·" else "$n", fontSize = 13.sp, fontWeight = if (n > 0) FontWeight.SemiBold else FontWeight.Normal, color = if (n.toFloat() / max > 0.6f) Color.White else MiuixTheme.colorScheme.onSurface)
                    }
                }
            }
        }
        Caption("对角线为档位不变；左下为升档，右上为降档。档位：优秀 ≥85%，良好 ≥75%，及格 ≥60%。", Modifier.padding(top = 6.dp))
    }
}

/** 一组可点按的名字标签 */
@Composable
fun NameTags(title: String, items: List<Pair<Student, String>>, color: Color, onOpen: (String) -> Unit) {
    if (items.isEmpty()) return
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(title, fontSize = 13.sp, color = sub(), modifier = Modifier.padding(bottom = 6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items.forEach { (s, tag) ->
                Text("${s.name} · $tag", Modifier.clip(CircleShape).background(color.copy(alpha = 0.13f)).clickable { onOpen(s.id) }.padding(horizontal = 10.dp, vertical = 5.dp),
                    fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
fun CompareMovers(c: ExamAnalysis.Compare, onOpen: (String) -> Unit) {
    fun tag(m: ExamAnalysis.Move) = "${pts(m.change)}" + (m.rankMove?.let { if (it != 0) " · 第${m.oldRank}→${m.newRank}名" else "" } ?: "")
    NameTags("进步最多", c.risers.map { it.student to tag(it) }, ExamPalette.GOOD, onOpen)
    NameTags("退步最多", c.fallers.map { it.student to tag(it) }, ExamPalette.BAD, onOpen)
    NameTags("由不及格转为及格", c.toPass.map { it to "过线" }, ExamPalette.GOOD, onOpen)
    NameTags("跌破及格线", c.toFail.map { it to "掉线" }, ExamPalette.BAD, onOpen)
}

// ———————————————————— 走势 ————————————————————

@Composable
fun TrendChart(trend: List<ExamAnalysis.TrendPoint>, height: Dp = 170.dp) {
    if (trend.size < 2) return
    var sel by remember(trend) { mutableStateOf(trend.indexOfFirst { it.current }.coerceAtLeast(0)) }
    val primary = MiuixTheme.colorScheme.primary
    val grid = MiuixTheme.colorScheme.dividerLine
    val surface = MiuixTheme.colorScheme.surface
    Column {
        val t = trend[sel]
        Readout("${t.exam.title}（${fmtDay(t.exam.date)}）：平均得分率 ${pct(t.pct)}，及格率 ${pct(t.passRate)}，${t.count} 人" + if (t.current) " · 本场" else "")
        Spacer(Modifier.height(8.dp))
        Row {
            Column(Modifier.height(height), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) { Caption("100%"); Caption("50%"); Caption("0") }
            Spacer(Modifier.width(6.dp))
            Canvas(Modifier.weight(1f).height(height).pointerInput(trend) {
                detectTapGestures { o -> sel = if (trend.size == 1) 0 else ((o.x / size.width) * (trend.size - 1)).roundToInt().coerceIn(0, trend.lastIndex) }
            }) {
                val pad = 6.dp.toPx(); val w = size.width - pad * 2
                fun x(i: Int) = pad + w * i / (trend.size - 1)
                fun y(v: Double) = (size.height - v.coerceIn(0.0, 100.0) / 100 * size.height).toFloat()
                listOf(0.0, 50.0, 100.0).forEach { drawLine(grid, Offset(0f, y(it)), Offset(size.width, y(it)), 1f) }
                drawLine(ExamPalette.WARN.copy(alpha = 0.5f), Offset(0f, y(60.0)), Offset(size.width, y(60.0)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 5f)))
                fun series(values: List<Double>, col: Color, dashed: Boolean) {
                    val path = Path().apply { values.forEachIndexed { i, v -> if (i == 0) moveTo(x(i), y(v)) else lineTo(x(i), y(v)) } }
                    drawPath(path, col, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) else null))
                    values.forEachIndexed { i, v ->
                        val big = trend[i].current
                        drawCircle(surface, (if (big) 6 else 4).dp.toPx(), Offset(x(i), y(v)))
                        drawCircle(col, (if (big) 5 else 3).dp.toPx(), Offset(x(i), y(v)))
                    }
                }
                series(trend.map { it.passRate }, ExamPalette.GOOD, true)
                series(trend.map { it.pct }, primary, false)
                drawLine(primary.copy(alpha = 0.3f), Offset(x(sel), 0f), Offset(x(sel), size.height), 1.dp.toPx())
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 36.dp, top = 4.dp)) {
            Caption(trend.first().exam.title, Modifier.weight(1f)); Caption(trend.last().exam.title, Modifier.weight(1f), TextAlign.End)
        }
        Legend(listOf(primary to "平均得分率", ExamPalette.GOOD to "及格率（虚线）", ExamPalette.WARN to "60% 线"), Modifier.padding(top = 6.dp))
    }
}

// ———————————————————— 小组、性别 ————————————————————

@Composable
fun GroupComparison(a: ExamAnalysis, onOpenGroup: ((String) -> Unit)? = null) {
    val list = a.groups.filter { it.pct != null }
    if (list.isEmpty()) return Caption("暂无有效成绩。")
    PctBars(list.map { Triple(it.name, it.pct!!, ExamPalette.forPct(it.pct)) }, marker = a.summary.pct, labelWidth = 64.dp,
        trailing = { i -> "${pct(list[i].pct)} · ${pts(list[i].diff)}" }, onClick = onOpenGroup?.let { f -> { i: Int -> f(list[i].name) } })
    Caption("竖线为全班平均 ${pct(a.summary.pct)}；右侧为平均得分率与距全班的百分点。", Modifier.padding(top = 6.dp))
    Spacer(Modifier.height(8.dp))
    Row(Modifier.padding(vertical = 4.dp)) {
        listOf("小组" to 1.4f, "人数" to 0.8f, "及格率" to 1f, "优秀率" to 1f, "最低–最高" to 1.4f, "组内最高" to 1.2f).forEach { (t, w) -> Caption(t, Modifier.weight(w)) }
    }
    a.groups.forEach { g ->
        Row(Modifier.padding(vertical = 3.dp)) {
            Text(g.name, Modifier.weight(1.4f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${g.scored}/${g.members}", Modifier.weight(0.8f), fontSize = 13.sp)
            Text(pct(g.passRate), Modifier.weight(1f), fontSize = 13.sp)
            Text(pct(g.excellentRate), Modifier.weight(1f), fontSize = 13.sp)
            Text(if (g.minPct == null) "—" else "${pct(g.minPct)}–${pct(g.maxPct)}", Modifier.weight(1.4f), fontSize = 13.sp)
            Text(g.best?.name ?: "—", Modifier.weight(1.2f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (a.genders.size == 2) {
        Spacer(Modifier.height(12.dp))
        Text("男女生", fontSize = 13.sp, color = sub(), modifier = Modifier.padding(bottom = 6.dp))
        PctBars(a.genders.map { Triple(it.name, it.pct ?: 0.0, if (it.name.startsWith("男")) ExamPalette.BLUE else Color(0xFFE0569B)) }, marker = a.summary.pct,
            trailing = { i -> "${pct(a.genders[i].pct)} · 及格 ${pct(a.genders[i].passRate)}" })
    }
}

// ———————————————————— 作业关联 ————————————————————

@Composable
fun HomeworkLink(h: ExamAnalysis.Homework, onOpen: (String) -> Unit) {
    val r = h.r
    Caption("考前 30 天共 ${h.assignments} 次作业，${h.points.size} 人可比。" + if (r != null) "相关系数 r = ${coef(r)}（${when { r >= 0.5 -> "明显正相关"; r >= 0.3 -> "正相关"; r > -0.3 -> "关系不明显"; else -> "负相关" }}）" else "")
    Spacer(Modifier.height(8.dp))
    PctBars(h.buckets.filter { it.count > 0 }.map { Triple("完成率${it.label}", it.avgPct ?: 0.0, ExamPalette.forPct(it.avgPct ?: 0.0)) }, labelWidth = 96.dp,
        trailing = { i -> h.buckets.filter { it.count > 0 }[i].let { "${pct(it.avgPct)} · ${it.count}人" } })
    Caption("条长为该组同学本场平均得分率。", Modifier.padding(top = 4.dp, bottom = 10.dp))
    ScatterPlot(h.points.map { ScatterPoint(it.student.id, it.rate, it.pct, "${it.student.name}：作业完成率 ${pct(it.rate)}，本场得分率 ${pct(it.pct)}") },
        "作业完成率", "本场得分率", diagonal = false, hint = "每个点是一位同学，点按查看", onOpen = onOpen, height = 180.dp,
        fit = if (h.slope != null && h.intercept != null) h.intercept to h.slope else null)
    if (h.slope != null) Caption("橙线为趋势线：完成率每高 10 个百分点，得分率平均${if (h.slope >= 0) "高" else "低"} ${num(kotlin.math.abs(h.slope) * 10)} 个百分点。", Modifier.padding(top = 4.dp))
}

// ———————————————————— 个人发挥、关注名单 ————————————————————

@Composable
fun FormPanel(f: ExamAnalysis.Form, onOpen: (String) -> Unit) {
    Caption("把本场相对全班平均的位置，与本人此前最多 5 场同科考试比较；${f.counted} 人有足够历史。")
    Spacer(Modifier.height(6.dp))
    NameTags("超出自身水平（≥8 个百分点）", f.above.map { it.student to pts(it.delta) }, ExamPalette.GOOD, onOpen)
    NameTags("低于自身水平（≥8 个百分点）", f.below.map { it.student to pts(it.delta) }, ExamPalette.BAD, onOpen)
    if (f.above.isEmpty() && f.below.isEmpty()) Caption("大家发挥都在各自的正常范围内。")
}

@Composable
fun WatchPanel(a: ExamAnalysis, onOpen: (String) -> Unit) {
    if (a.watch.isEmpty()) return Caption("没有需要特别关注的同学。")
    val color = mapOf(
        ExamAnalysis.WatchKind.LOW to ExamPalette.BAD, ExamAnalysis.WatchKind.FAIL to ExamPalette.WARN, ExamAnalysis.WatchKind.NEAR_PASS to ExamPalette.WARN,
        ExamAnalysis.WatchKind.NEAR_EXCELLENT to ExamPalette.BLUE, ExamAnalysis.WatchKind.DROP to ExamPalette.BAD, ExamAnalysis.WatchKind.BELOW_SELF to ExamPalette.BAD,
    )
    ExamAnalysis.WatchKind.entries.forEach { k ->
        val list = a.watchOf(k)
        if (list.isNotEmpty()) {
            NameTags("${k.label} · ${list.size} 人 — ${k.advice}", list.map { it.student to it.note }, color[k] ?: ExamPalette.GRAY, onOpen)
            Spacer(Modifier.height(4.dp))
        }
    }
}

// ———————————————————— 成绩表 ————————————————————

@Composable
fun ExamStudentTable(a: ExamAnalysis, onOpen: (String) -> Unit) {
    val cols = listOf("名次" to 0.7f, "姓名" to 1.4f, "分数" to 0.9f, "得分率" to 0.9f, "标准分" to 0.9f, "较上次" to 0.9f, "名次±" to 0.8f)
    Row(Modifier.padding(vertical = 6.dp)) { cols.forEach { (t, w) -> Caption(t, Modifier.weight(w)) } }
    a.students.forEach { r ->
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { onOpen(r.student.id) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(r.rank?.toString() ?: "—", Modifier.weight(0.7f), fontSize = 13.sp, color = sub())
            Text(r.student.name, Modifier.weight(1.4f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (r.mark != ExamAnalysis.Mark.SCORED) {
                Text(r.mark.label, Modifier.weight(5.3f), fontSize = 13.sp, color = if (r.mark == ExamAnalysis.Mark.ABSENT) ExamPalette.WARN else sub())
            } else {
                Text(num(r.score), Modifier.weight(0.9f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(pct(r.pct), Modifier.weight(0.9f), fontSize = 13.sp, color = r.pct?.let { ExamPalette.forPct(it) } ?: sub())
                Text(r.z?.let { (if (it > 0) "+" else "") + coef(it) } ?: "—", Modifier.weight(0.9f), fontSize = 13.sp, color = sub())
                Text(if (r.change == null) "—" else pts(r.change), Modifier.weight(0.9f), fontSize = 13.sp, color = ExamPalette.delta(r.change))
                Text(r.rankMove?.let { if (it > 0) "↑$it" else if (it < 0) "↓${-it}" else "—" } ?: "—", Modifier.weight(0.8f), fontSize = 13.sp,
                    color = ExamPalette.delta(r.rankMove?.toDouble()))
            }
        }
    }
    Caption("标准分 = (分数 − 平均分) ÷ 标准差，0 为全班平均。较上次为得分率变化的百分点。", Modifier.padding(top = 6.dp))
}

// ———————————————————— 扩展图表 ————————————————————

/** 分块内的小标题 */
@Composable
fun ChartTitle(text: String, modifier: Modifier = Modifier) = Text(text, modifier.padding(bottom = 6.dp), fontSize = 13.sp, color = sub(), fontWeight = FontWeight.Medium)

/** 每位同学的位置：横轴为得分率，相近的点向上叠放，颜色对应分档 */
@Composable
fun StudentStrip(a: ExamAnalysis, onOpen: (String) -> Unit) {
    val rows = a.students.filter { it.pct != null }
    if (rows.isEmpty()) return Caption("暂无有效成绩。")
    val top = maxOf(100.0, rows.maxOf { it.pct!! })
    var sel by remember(a) { mutableStateOf<Int?>(null) }
    val on = MiuixTheme.colorScheme.onSurface
    val grid = MiuixTheme.colorScheme.dividerLine
    Column {
        Readout(sel?.let { i -> rows[i].let { "${it.student.name}：${num(it.score)} 分，得分率 ${pct(it.pct)}，第 ${it.rank} 名。再点一次打开" } } ?: "每个点是一位同学，点按查看；竖线为及格线、优秀线，虚线为平均")
        Spacer(Modifier.height(8.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val r = 5.dp; val gap = 1.dp
            val cols = (maxWidth / (r * 2 + gap)).toInt().coerceAtLeast(10)
            val colOf = rows.map { ((it.pct!! / top) * (cols - 1)).roundToInt() }
            val level = IntArray(rows.size); val used = HashMap<Int, Int>()
            colOf.forEachIndexed { i, c -> level[i] = used.getOrDefault(c, 0); used[c] = level[i] + 1 }
            val stacks = (used.values.maxOrNull() ?: 1).coerceAtLeast(1)
            val height = (r * 2 + gap) * stacks + 10.dp
            Canvas(Modifier.fillMaxWidth().height(height).pointerInput(rows) {
                detectTapGestures { o ->
                    val step = size.width.toFloat() / cols
                    val best = rows.indices.minByOrNull { i ->
                        val px = step * (colOf[i] + 0.5f); val py = size.height - (r.toPx() + (r.toPx() * 2 + gap.toPx()) * level[i])
                        (px - o.x) * (px - o.x) + (py - o.y) * (py - o.y)
                    }
                    if (best != null) { if (sel == best) onOpen(rows[best].student.id); sel = best }
                }
            }) {
                val step = size.width / cols
                fun x(p: Double) = (p / top * (cols - 1) + 0.5).toFloat() * step
                drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                listOf(60.0 to ExamPalette.WARN, 85.0 to ExamPalette.GOOD).forEach { (p, c) -> drawLine(c.copy(alpha = 0.6f), Offset(x(p), 0f), Offset(x(p), size.height), 1.dp.toPx()) }
                a.summary.pct?.let { drawLine(on.copy(alpha = 0.6f), Offset(x(it), 0f), Offset(x(it), size.height), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))) }
                rows.forEachIndexed { i, row ->
                    val c = Offset(step * (colOf[i] + 0.5f), size.height - (r.toPx() + (r.toPx() * 2 + gap.toPx()) * level[i]))
                    val col = ExamPalette.bands[ExamAnalysis.bandOf(row.pct!!)]
                    drawCircle(col.copy(alpha = if (sel == null || sel == i) 0.9f else 0.35f), r.toPx(), c)
                    if (sel == i) drawCircle(on, r.toPx() + 2.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) { Caption("0"); Spacer(Modifier.weight(1f)); Caption("50%"); Spacer(Modifier.weight(1f)); Caption("${num(top)}%") }
    }
}

/** 达线情况：达到各条得分率线的累计人数 */
@Composable
fun LineBars(a: ExamAnalysis) {
    if (a.lines.isEmpty()) return Caption("满分无效或暂无成绩。")
    PctBars(a.lines.map { Triple("≥${it.pct}%", it.rate ?: 0.0, ExamPalette.forPct(it.pct.toDouble())) }, labelWidth = 52.dp,
        trailing = { i -> a.lines[i].let { l -> "${l.count} 人 · ${pct(l.rate)}" } })
    Caption("条长为达到该得分率（含）的人数占比" + (a.full?.let { f -> "；及格线 ${num(f * 0.6)} 分，优秀线 ${num(f * 0.85)} 分" } ?: "") + "。", Modifier.padding(top = 6.dp))
}

data class RangeItem(val label: String, val lo: Double, val avg: Double, val hi: Double, val color: Color, val trailing: String)

/** 范围条：浅色为最低到最高，圆点为平均 */
@Composable
fun RangeRows(items: List<RangeItem>, marker: Double? = null, labelWidth: Dp = 64.dp, onClick: ((Int) -> Unit)? = null) {
    if (items.isEmpty()) return
    val top = maxOf(100.0, items.maxOf { it.hi })
    val track = MiuixTheme.colorScheme.secondaryContainer
    val on = MiuixTheme.colorScheme.onSurface
    val surface = MiuixTheme.colorScheme.surface
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, it ->
            Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable { onClick(i) } else Modifier), verticalAlignment = Alignment.CenterVertically) {
                Text(it.label, Modifier.width(labelWidth), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Canvas(Modifier.weight(1f).height(16.dp)) {
                    fun x(v: Double) = (v.coerceIn(0.0, top) / top * size.width).toFloat()
                    val cy = size.height / 2; val h = 8.dp.toPx()
                    drawRoundRect(track, Offset(0f, cy - h / 2), Size(size.width, h), CornerRadius(h / 2))
                    drawRoundRect(it.color.copy(alpha = 0.35f), Offset(x(it.lo), cy - h / 2), Size((x(it.hi) - x(it.lo)).coerceAtLeast(h), h), CornerRadius(h / 2))
                    marker?.let { m -> drawLine(on, Offset(x(m), 0f), Offset(x(m), size.height), 1.5.dp.toPx()) }
                    drawCircle(surface, 6.dp.toPx(), Offset(x(it.avg), cy))
                    drawCircle(it.color, 5.dp.toPx(), Offset(x(it.avg), cy))
                }
                Text(it.trailing, Modifier.widthIn(min = 84.dp).padding(start = 8.dp), fontSize = 12.sp, color = sub(), textAlign = TextAlign.End, maxLines = 1)
            }
        }
    }
}

/** 前、中、后三段的得分率范围与平均 */
@Composable
fun TierPanel(a: ExamAnalysis) {
    val list = a.tiers.filter { it.avgPct != null }
    if (list.isEmpty()) return Caption("至少 3 份有效成绩才分层。")
    val cols = listOf(ExamPalette.GOOD, ExamPalette.BLUE, ExamPalette.WARN)
    RangeRows(list.mapIndexed { i, t -> RangeItem("${t.label}", t.minPct!!, t.avgPct!!, t.maxPct!!, cols[i % 3], "平均 ${pct(t.avgPct)} · ${t.count}人") }, marker = a.summary.pct, labelWidth = 72.dp)
    Caption("浅色条为该段最低到最高得分率，圆点为平均，竖线为全班平均。" +
        if (list.size == 3) "前后两段平均相差 ${num(((list[0].avgPct!! - list[2].avgPct!!) * 10).roundToInt() / 10.0)} 个百分点。" else "", Modifier.padding(top = 6.dp))
}

/** 每组的分档构成（堆叠条）与得分率范围 */
@Composable
fun GroupBands(a: ExamAnalysis, onOpenGroup: ((String) -> Unit)? = null) {
    val list = a.groups.filter { it.bands.sum() > 0 }
    if (list.isEmpty()) return
    Text("各组分档构成", fontSize = 13.sp, color = sub(), modifier = Modifier.padding(bottom = 6.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        list.forEach { g ->
            val total = g.bands.sum()
            Row(Modifier.fillMaxWidth().then(if (onOpenGroup != null) Modifier.clickable { onOpenGroup(g.name) } else Modifier), verticalAlignment = Alignment.CenterVertically) {
                Text(g.name, Modifier.width(64.dp), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.weight(1f).height(14.dp).clip(RoundedCornerShape(4.dp))) {
                    g.bands.forEachIndexed { i, n -> if (n > 0) Box(Modifier.weight(n.toFloat() / total).fillMaxHeight().background(ExamPalette.bands[i])) }
                }
                Text("${total}人", Modifier.widthIn(min = 44.dp).padding(start = 8.dp), fontSize = 12.sp, color = sub(), textAlign = TextAlign.End)
            }
        }
    }
    Legend(ExamAnalysis.BAND_LABELS.mapIndexed { i, l -> ExamPalette.bands[i] to l }, Modifier.padding(top = 8.dp))
    val ranged = a.groups.filter { it.avgPct() != null }
    if (ranged.isNotEmpty()) {
        Text("各组得分率范围", fontSize = 13.sp, color = sub(), modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
        RangeRows(ranged.map { RangeItem(it.name, it.minPct!!, it.pct!!, it.maxPct!!, ExamPalette.forPct(it.pct), "${pct(it.minPct)}–${pct(it.maxPct)}") }, marker = a.summary.pct,
            onClick = onOpenGroup?.let { f -> { i: Int -> f(ranged[i].name) } })
    }
}
private fun ExamAnalysis.GroupStat.avgPct() = if (pct != null && minPct != null && maxPct != null) pct else null

/** 两场得分率变化的分布 */
@Composable
fun ShiftHistogram(c: ExamAnalysis.Compare, height: Dp = 120.dp) {
    val max = c.shifts.maxOrNull()?.coerceAtLeast(1) ?: 1
    val colors = listOf(ExamPalette.BAD, ExamPalette.BAD.copy(alpha = 0.75f), ExamPalette.BAD.copy(alpha = 0.5f), ExamPalette.GRAY,
        ExamPalette.GOOD.copy(alpha = 0.5f), ExamPalette.GOOD.copy(alpha = 0.75f), ExamPalette.GOOD)
    var sel by remember(c) { mutableStateOf<Int?>(null) }
    Column {
        Readout(sel?.let { i -> "${ExamAnalysis.SHIFTS[i]}：${c.shifts[i]} 人" + c.moves.filter { ExamAnalysis.shiftOf(it.change) == i }.take(8).joinToString("、", prefix = "（", postfix = "）") { it.student.name }.takeIf { c.shifts[i] > 0 }.orEmpty() }
            ?: "得分率变化（百分点）的人数分布，点按查看名单")
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            c.shifts.forEachIndexed { i, n ->
                Column(Modifier.weight(1f).fillMaxHeight().clickable { sel = if (sel == i) null else i }, verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                    if (n > 0) Text("$n", fontSize = 11.sp, color = sub())
                    Box(Modifier.fillMaxWidth().height(((height.value - 20) * n / max).coerceAtLeast(if (n > 0) 3f else 1f).dp)
                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(if (n == 0) MiuixTheme.colorScheme.dividerLine else colors[i]))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ExamAnalysis.SHIFTS.forEach { Text(it, Modifier.weight(1f), fontSize = 10.sp, color = sub(), textAlign = TextAlign.Center, maxLines = 2, lineHeight = 12.sp) }
        }
    }
}

/** 历次成绩构成：每场优秀、及格（未达优秀）、不及格的占比 */
@Composable
fun TrendComposition(trend: List<ExamAnalysis.TrendPoint>, height: Dp = 120.dp) {
    if (trend.size < 2) return
    var sel by remember(trend) { mutableStateOf(trend.indexOfFirst { it.current }.coerceAtLeast(0)) }
    val t = trend[sel]
    Column {
        Readout("${t.exam.title}：优秀 ${pct(t.excellentRate)}，及格未优秀 ${pct(t.passRate - t.excellentRate)}，不及格 ${pct(100 - t.passRate)}")
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            trend.forEachIndexed { i, p ->
                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(4.dp)).clickable { sel = i }) {
                    val parts = listOf(p.excellentRate to ExamPalette.GOOD, p.passRate - p.excellentRate to ExamPalette.TEAL, 100 - p.passRate to ExamPalette.WARN)
                    parts.forEach { (v, c) -> if (v > 0.01) Box(Modifier.fillMaxWidth().weight(v.toFloat()).background(c.copy(alpha = if (i == sel) 1f else 0.55f))) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            trend.forEachIndexed { i, p -> Text(p.exam.title, Modifier.weight(1f), fontSize = 10.sp, color = if (i == sel) MiuixTheme.colorScheme.onSurface else sub(), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Legend(listOf(ExamPalette.GOOD to "优秀 ≥85%", ExamPalette.TEAL to "及格未优秀", ExamPalette.WARN to "不及格 <60%"), Modifier.padding(top = 6.dp))
    }
}
