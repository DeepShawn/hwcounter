package com.deepshawn.hwcounter.recog

import com.deepshawn.hwcounter.data.HwStatus
import com.deepshawn.hwcounter.data.Student
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 拍照的登记表：先用文字识别找到每个同学的姓名，再顺着这一行（纠正倾斜、纸张弯曲）看右边每个格子里有没有笔迹：
 * 打勾 → 已交，打叉 → 未交，画圈 → 请假；格子里认出了文字（优、迟、假…）就按文字算。
 * 手写的 ✓ × ○ 文字识别常常认不出或认到别的行，所以以格子里的笔迹为准。
 * 与网页版 statphoto.js、iPad 版 StatPhoto.swift 同一套规则（tools/stat-sim 里有测试）。
 */
object StatPhoto {
    /** 一段识别出的文字（图片像素坐标）；charX / charY 为每个字的中心（可选，没有就按字宽比例估算） */
    class Piece(val text: String, val x: Float, val y: Float, val w: Float, val h: Float, val charX: FloatArray? = null, val charY: FloatArray? = null)

    /**
     * 识别器给出的一小段（ML Kit 的 element、Vision 的单字、Tesseract 的词）：文字从 (lx,ly) 写到 (rx,ry)（左右两端的中点），字高 h。
     * 照片歪了时两端高低不同，每个字的位置沿这条线分配
     */
    class Part(val text: String, val lx: Float, val ly: Float, val rx: Float, val ry: Float, val h: Float) {
        companion object {
            /** 只有横平竖直的外框时 */
            fun box(text: String, x: Float, y: Float, w: Float, h: Float) = Part(text, x, y + h / 2, x + w, y + h / 2, h)
        }
    }

    private fun weight(c: Char) = if (c.code < 0x2e80) 0.55f else 1f

    /** 把同一行的几小段拼成一个 Piece：每段内部按字宽比例分配每个字的位置，段与段之间加空格 */
    fun join(parts: List<Part>): Piece? {
        val ps = parts.filter { it.text.isNotBlank() }.sortedBy { it.lx }
        if (ps.isEmpty()) return null
        val sb = StringBuilder(); val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
        for (p in ps) {
            if (sb.isNotEmpty()) { sb.append(' '); xs += p.lx; ys += p.ly }
            val t = p.text
            val total = t.sumOf { weight(it).toDouble() }.toFloat().coerceAtLeast(0.01f)
            var acc = 0f
            for (c in t) { val wt = weight(c); val f = (acc + wt / 2) / total; sb.append(c); xs += p.lx + (p.rx - p.lx) * f; ys += p.ly + (p.ry - p.ly) * f; acc += wt }
        }
        val x0 = ps.minOf { min(it.lx, it.rx) }; val x1 = ps.maxOf { max(it.lx, it.rx) }
        val y0 = ps.minOf { min(it.ly, it.ry) - it.h / 2 }; val y1 = ps.maxOf { max(it.ly, it.ry) + it.h / 2 }
        val h = ps.map { it.h }.sorted()[ps.size / 2]
        // Piece 的 h 用字高（不是外框高度：歪着的长行外框会很高）
        return Piece(sb.toString(), x0, (y0 + y1) / 2 - h / 2, x1 - x0, h, xs.toFloatArray(), ys.toFloatArray())
    }

    /** 黑白笔迹图（1 = 有墨） */
    class Ink(val w: Int, val h: Int, val dark: ByteArray) {
        fun at(x: Float, y: Float): Boolean {
            if (x < 0f || y < 0f) return false
            val xi = x.toInt(); val yi = y.toInt()
            return xi < w && yi < h && dark[yi * w + xi].toInt() != 0
        }

        companion object {
            /** 灰度（0~255）→ 局部自适应阈值（应付拍照光照不均） */
            fun fromGray(gray: IntArray, w: Int, h: Int): Ink {
                val w1 = w + 1
                val s = LongArray(w1 * (h + 1))
                for (y in 0 until h) {
                    var row = 0L
                    for (x in 0 until w) { row += gray[y * w + x]; s[(y + 1) * w1 + x + 1] = s[y * w1 + x + 1] + row }
                }
                val r = max(8, min(w, h) / 40)
                val out = ByteArray(w * h)
                for (y in 0 until h) {
                    val y0 = max(0, y - r); val y1 = min(h, y + r + 1)
                    for (x in 0 until w) {
                        val x0 = max(0, x - r); val x1 = min(w, x + r + 1)
                        val sum = s[y1 * w1 + x1] - s[y0 * w1 + x1] - s[y1 * w1 + x0] + s[y0 * w1 + x0]
                        val g = gray[y * w + x]
                        if (g < 200 && g * (x1 - x0).toDouble() * (y1 - y0) < sum * 0.85) out[y * w + x] = 1
                    }
                }
                return Ink(w, h, out)
            }
        }
    }

    // ---------------- 文字 ----------------
    private class Mark(val x: Float, val y: Float, val st: HwStatus, val strong: Boolean)
    private class Anchor(val s: Student, val x0: Float, val x1: Float, val cy: Float, val h: Float, val raw: String) {
        val cx get() = (x0 + x1) / 2
        var slope = 0f // 姓名这一列的走向：每往下 1 像素，横向偏多少
        var pitch = 0f // 行距
        var chain = -1 // 同一栏（同一张表的姓名列）编号
        var refX = 0f // 这一栏姓名左边线在这一行的位置（整栏拟合，比单个姓名稳）
    }
    private class Other(val text: String, val x0: Float, val x1: Float, val cy: Float, val h: Float, val marks: List<Mark>, val stop: Boolean) {
        /** 汉字部分的左右边（“肖子吃v”认作姓名时，右边不能算到 v） */
        var hx0 = x0; var hx1 = x1
    }

    private val HAN = Regex("[\\u4e00-\\u9fff]")
    private val HEADER = Regex("姓名|序号|学号|统计|登记|签|班级|年级|日期|备注|作业|合计|总计")
    /** 照片里这些多半是手画的圈 */
    private val CIRCLE = setOf("0", "o", "〇", "○", "◯", "口", "d", "q")

    private fun photoStatus(tok: String, st: HwStatus) = if (tok in CIRCLE) HwStatus.LEAVE else st

    /** 字符串里第 i 个字的中心 */
    private class Geo(val p: Piece) {
        val n = p.text.length
        val xs: FloatArray = p.charX?.takeIf { it.size == n } ?: run {
            val total = p.text.sumOf { weight(it).toDouble() }.toFloat().coerceAtLeast(0.01f)
            var acc = 0f
            FloatArray(n) { i -> val wt = weight(p.text[i]); val v = p.x + p.w * (acc + wt / 2) / total; acc += wt; v }
        }
        val ys: FloatArray = p.charY?.takeIf { it.size == n } ?: FloatArray(n) { p.y + p.h / 2 }
        // 有每个字的位置时（可能是好几段拼起来的）字宽按字高算；否则按外框宽度分
        val cw = if (p.charX?.size == n || n == 0) p.h else p.w / p.text.sumOf { weight(it).toDouble() }.toFloat().coerceAtLeast(0.01f)
        fun half(i: Int) = cw * weight(p.text[i]) / 2
    }

    private fun lcs(a: String, b: String): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in a.indices) for (j in b.indices) d[i + 1][j + 1] = if (a[i] == b[j]) d[i][j] + 1 else max(d[i][j + 1], d[i + 1][j])
        return d[a.length][b.length]
    }

    /** 调试输出（测试用） */
    var debug: ((String) -> Unit)? = null

    private fun median(a: List<Float>, def: Float) = if (a.isEmpty()) def else a.sorted()[a.size / 2]

    /** 照片 → 每个同学每列的状态（结构同 StatTable.recognizeTable）。ink 为空时只按文字判断 */
    fun recognize(pieces0: List<Piece>, students: List<Student>, ink: Ink?, inkScale: Float = 1f): StatTable.Result {
        val k = if (ink != null) inkScale else 1f
        val pieces = if (k == 1f) pieces0 else pieces0.map { p ->
            Piece(p.text, p.x * k, p.y * k, p.w * k, p.h * k, p.charX?.let { a -> FloatArray(a.size) { a[it] * k } }, p.charY?.let { a -> FloatArray(a.size) { a[it] * k } })
        }
        val m = SeatingLogic.SeatMatcher(students)
        val named = pieces.count { p -> m.all(StatTable.half(p.text)).any { h -> HAN.containsMatchIn(p.text.substring(h.at, h.at + h.len)) } }
        val anchors = ArrayList<Anchor>(); val others = ArrayList<Other>()

        fun addOther(p: Piece, g: Geo, text: String, from: Int, to: Int) {
            // 按空白再切开：每个词单独定位
            var i = from
            while (i < to) {
                while (i < to && text[i].isWhitespace()) i++
                var j = i
                while (j < to && !text[j].isWhitespace()) j++
                if (j > i) {
                    val w = text.substring(i, j)
                    val (found, unknown) = StatTable.scanMarks(w)
                    val marks = found.map { (a, b, st) ->
                        val tok = w.substring(a, b).lowercase()
                        val mid = (i + a + i + b - 1) / 2
                        Mark((g.xs[i + a] + g.xs[i + b - 1]) / 2, g.ys[mid], photoStatus(tok, st), tok.any { it.code > 127 } && tok != "口")
                    }
                    val han = w.count { HAN.matches(it.toString()) }
                    val stop = (unknown > 0 || found.isEmpty()) && (han > 0 || Regex("\\d{2,}").containsMatchIn(w))
                    val o = Other(w, g.xs[i] - g.half(i), g.xs[j - 1] + g.half(j - 1), g.ys.slice(i until j).average().toFloat(), p.h, if (unknown == 0 || han == 0) marks else emptyList(), stop)
                    val hs = (i until j).filter { HAN.matches(text[it].toString()) }
                    if (hs.isNotEmpty()) { o.hx0 = g.xs[hs.first()] - g.half(hs.first()); o.hx1 = g.xs[hs.last()] + g.half(hs.last()) }
                    others += o
                }
                i = j
            }
        }

        for (p in pieces) {
            val text = StatTable.half(p.text)
            if (text.isBlank()) continue
            val g = Geo(p)
            val hits = m.all(text).filter { h -> named < 3 || HAN.containsMatchIn(text.substring(h.at, h.at + h.len)) }
            var pos = 0
            for (h in hits) {
                if (h.at < pos) continue
                addOther(p, g, text, pos, h.at)
                val e = h.at + h.len - 1
                anchors += Anchor(h.s, g.xs[h.at] - g.half(h.at), g.xs[e] + g.half(e), g.ys.slice(h.at..e).average().toFloat(), p.h, text.substring(h.at, h.at + h.len))
                pos = h.at + h.len
            }
            addOther(p, g, text, pos, text.length)
        }
        // 同一个人认到两次：保留先出现的
        val seen = HashSet<String>()
        anchors.sortBy { it.cy }
        anchors.retainAll { seen.add(it.s.id) }
        // 认错一两个字的姓名（“桑奔然”“梁子”）：和还没找到的同学比，只有唯一最像的才算
        val rest = students.filter { it.id !in seen && it.name.length >= 2 }
        if (rest.isNotEmpty()) {
            val it = others.listIterator()
            while (it.hasNext()) {
                val o = it.next()
                if (!o.stop) continue
                val z = o.text.filter { HAN.matches(it.toString()) }
                if (z.length < 2 || z.length > 5 || HEADER.containsMatchIn(z)) continue
                val scored = rest.filter { it.id !in seen }.map { s -> s to lcs(z, s.name) }.filter { (s, l) ->
                    (l >= 2 && l >= s.name.length - 1 && z.length <= s.name.length + 1) ||
                        (s.name.length == 2 && z.length == 2 && z[0] == s.name[0]) // 两个字的名字：姓对上、名认错一个字
                }
                val best = scored.maxOfOrNull { it.second } ?: continue
                val top = scored.filter { it.second == best }
                if (top.size != 1) continue
                val s = top[0].first
                seen += s.id; anchors += Anchor(s, o.hx0, o.hx1, o.cy, o.h, o.text); it.remove()
            }
            anchors.sortBy { it.cy }
        }

        layout(anchors)
        val probes = if (ink != null) anchors.map { probe(it, anchors, others, ink) } else emptyList()
        shareBorders(probes)
        val rows = anchors.mapIndexed { i, a -> a to probes.getOrNull(i)?.let { readRow(it) } }
        // 没有笔迹图（或这一行找不到格子）：把识别出的标记分给左边最近的姓名
        val byText = HashMap<Anchor, MutableList<Pair<Float, HwStatus>>>()
        if (rows.any { it.second == null }) for (o in others) for (mk in o.marks) {
            var best: Anchor? = null; var bu = Float.MAX_VALUE
            for (a in anchors) {
                val (u, v) = proj(a, mk.x, mk.y)
                if (u > -0.3f * a.h && u < 30 * a.pitch && abs(v) < 0.5f * a.pitch && u < bu) { bu = u; best = a }
            }
            best?.let { b -> byText.getOrPut(b) { ArrayList() } += bu to mk.st }
        }
        val cells = rows.map { (a, c) -> c ?: byText[a].orEmpty().sortedBy { it.first }.map { it.second } }
        // 最右边只有零星一两个标记的列多半是杂迹（纸边、手指、下一张表）：去掉
        var width = 1
        val maxW = cells.maxOfOrNull { it.size } ?: 0
        for (j in maxW - 1 downTo 0) {
            val reach = cells.count { it.size > j }
            val n = cells.count { (it.getOrNull(j) ?: HwStatus.NONE) != HwStatus.NONE }
            // 只有少数几行读得到的列（表格外面）不算
            if (reach < 0.3f * cells.size) continue
            if (n >= max(2, (0.1f * reach).toInt()) || (n >= 1 && cells.size <= 3)) { width = j + 1; break }
        }
        val out = anchors.mapIndexed { i, a -> StatTable.Row(a.s.id, MutableList(width) { j -> cells[i].getOrNull(j) ?: HwStatus.NONE }, a.raw) }
        val unmatched = others.filter { o ->
            val z = o.text.filter { HAN.matches(it.toString()) }
            o.stop && z.length in 2..5 && !HEADER.containsMatchIn(z) && !Regex("学校|中学|附中|小学|学生").containsMatchIn(z)
        }.map { it.text }
        return StatTable.Result((0 until width).map { StatTable.Column(it, "第${it + 1}列") }, out, unmatched, students.filter { it.id !in seen }.map { it.id })
    }

    // ---------------- 版面：每个姓名所在这一列的走向、行距 ----------------
    private fun layout(anchors: List<Anchor>) {
        if (anchors.isEmpty()) return
        val mh = median(anchors.map { it.h }, 20f)
        // 往下找同一列的下一个姓名，连成一串
        val next = HashMap<Anchor, Anchor>(); val prev = HashMap<Anchor, Anchor>()
        for (a in anchors) {
            val b = anchors.filter { b -> val dy = b.cy - a.cy; dy > 0.5f * mh && dy < 6 * mh && abs(b.cx - a.cx) <= 0.3f * dy + 1.2f * mh }
                .minByOrNull { b -> (b.cy - a.cy) + 2 * abs(b.cx - a.cx) } ?: continue
            val old = prev[b]
            if (old == null || abs(old.cx - b.cx) > abs(a.cx - b.cx)) { old?.let { next.remove(it) }; prev[b] = a; next[a] = b }
        }
        val chains = anchors.filter { it !in prev }.map { h -> generateSequence(h) { next[it] }.toList() }
        val gaps = chains.flatMap { c -> c.zipWithNext { a, b -> b.cy - a.cy } }
        val pitch = median(gaps, 1.6f * mh).coerceIn(0.9f * mh, 4f * mh)
        val slopes = ArrayList<Float>()
        chains.forEachIndexed { ci, c ->
            c.forEachIndexed { i, a ->
                val win = c.subList(max(0, i - 6), min(c.size, i + 7))
                a.slope = Float.NaN; a.chain = ci; a.refX = a.x0
                if (win.size >= 3) {
                    val my = win.map { it.cy }.average(); val mx = win.map { it.x0 }.average()
                    var sxy = 0.0; var syy = 0.0
                    for (w in win) { sxy += (w.cy - my) * (w.x0 - mx); syy += (w.cy - my) * (w.cy - my) }
                    if (syy > 0) {
                        a.slope = (sxy / syy).toFloat().coerceIn(-0.4f, 0.4f).also { slopes += it }
                        a.refX = (mx + a.slope * (a.cy - my)).toFloat()
                    }
                }
                val g = win.zipWithNext { p, q -> q.cy - p.cy }.filter { it < 1.6f * pitch }
                a.pitch = median(g, pitch).coerceIn(0.75f * pitch, 1.35f * pitch)
            }
        }
        val gs = median(slopes, 0f)
        for (a in anchors) if (a.slope.isNaN()) a.slope = gs
    }

    /** 点在这个姓名的“行坐标”里：u 沿着行往右，v 往下 */
    private fun proj(a: Anchor, x: Float, y: Float): Pair<Float, Float> {
        val n = sqrt(1 + a.slope * a.slope); val cx = a.slope / n; val cy = 1 / n
        val rx = cy; val ry = -cx
        val dx = x - a.x1; val dy = y - a.cy
        return (dx * rx + dy * ry) to (dx * -ry + dy * rx)
    }

    // ---------------- 笔迹：沿着这一行读格子 ----------------
    private class Band(val ink: Ink, val ox: Float, val oy: Float, val rx: Float, val ry: Float) {
        fun at(u: Float, v: Float) = ink.at(ox + u * rx - v * ry, oy + u * ry + v * rx)
        fun proj(x: Float, y: Float): Pair<Float, Float> { val dx = x - ox; val dy = y - oy; return (dx * rx + dy * ry) to (-dx * ry + dy * rx) }
    }

    /** 一行的初步测量：沿行的坐标系、上下横线、这一行看到的竖线、能读到多远 */
    private class Probe(
        val a: Anchor, val band: Band, val top: Float?, val bot: Float?, val lines: List<Float>, val umax: Float,
        val marks: List<Triple<Float, Float, Mark>>, val p: Float, val mh: Float, val dAng: Float,
    ) {
        val grid get() = top != null && bot != null
        /** 整栏共用的格子边（u 坐标）；null = 按这一行自己看到的竖线 */
        var shared: List<Float>? = null
    }

    private fun probe(a: Anchor, anchors: List<Anchor>, others: List<Other>, ink: Ink): Probe {
        val p = a.pitch.coerceAtLeast(8f); val mh = a.h.coerceAtLeast(6f)
        val n = sqrt(1 + a.slope * a.slope)
        val baseAng = kotlin.math.atan2(-a.slope / n, 1 / n) // 行方向 = 列方向转 90°
        // 0) 姓名的上下位置以纸上的字为准（识别器的外框可能连着旁边一栏的字，偏高或偏低）
        var ox = a.x1; var oy = a.cy
        run {
            val b0 = Band(ink, a.x1, a.cy, cos(baseAng), sin(baseAng))
            val nw = (a.x1 - a.x0).toInt().coerceAtLeast(4)
            val r = (0.6f * p).toInt()
            val prof = IntArray(2 * r + 1)
            for (v in -r..r) { var c = 0; for (u in -nw..0) if (b0.at(u.toFloat(), v.toFloat())) c++; prof[v + r] = if (c >= 0.85f * nw) 0 else c }
            val l = max(3, (0.9f * mh).toInt())
            fun sum(c: Int) = (c - l / 2..c + l / 2).sumOf { prof.getOrElse(it + r) { 0 } }
            val bv = (-r..r).maxByOrNull { sum(it) - abs(it) * 0.01f } ?: 0
            if (sum(0) < 0.75f * sum(bv)) { ox += -sin(baseAng) * bv; oy += cos(baseAng) * bv }
        }
        // 1) 细调角度：横线最“齐”的方向
        val win = (3 * p).toInt()
        var best = baseAng; var bestScore = -1.0
        for (d in -15..15) {
            val ang = baseAng + d * 0.01f
            val b = Band(ink, ox, oy, cos(ang), sin(ang))
            var score = 0.0
            for (v in -p.toInt()..p.toInt()) { var c = 0; for (u in 0 until win) if (b.at(u.toFloat(), v.toFloat())) c++; score += c.toDouble() * c }
            if (score > bestScore) { bestScore = score; best = ang }
        }
        var band = Band(ink, ox, oy, cos(best), sin(best))
        // 2) 上下两条横线
        val prof = IntArray(2 * p.toInt() + 1)
        for (v in -p.toInt()..p.toInt()) for (u in 0 until win) if (band.at(u.toFloat(), v.toFloat())) prof[v + p.toInt()]++
        fun isLine(v: Int) = prof[v + p.toInt()] >= 0.45f * win && (v - 1 < -p.toInt() || prof[v + p.toInt()] >= prof[v - 1 + p.toInt()]) && (v + 1 > p.toInt() || prof[v + p.toInt()] >= prof[v + 1 + p.toInt()])
        val lim = (0.22f * mh).toInt()
        val top0 = (-lim downTo -p.toInt()).firstOrNull { isLine(it) }
        val bot0 = (lim..p.toInt()).firstOrNull { isLine(it) }
        val grid = top0 != null && bot0 != null && bot0 - top0 >= 0.5f * p && bot0 - top0 <= 1.5f * p
        // 没有横线可对齐：细调出的角度不可信，用姓名列的走向
        if (!grid) { best = baseAng; band = Band(ink, ox, oy, cos(baseAng), sin(baseAng)) }
        // 3) 这一行能读到多远：下一个姓名 / 序号、别的文字 / 图片边
        var umax = 40 * p
        run {
            var u = 0f
            while (u < umax) { val x = ox + u * band.rx; val y = oy + u * band.ry; if (x < 0 || y < 0 || x >= ink.w || y >= ink.h) break; u += 4f }
            umax = min(umax, u)
        }
        for (b in anchors) if (b !== a) { val (u, v) = band.proj(b.x0, b.cy); if (u > 0.3f * mh && abs(v) < 0.6f * p) umax = min(umax, u) }
        for (o in others) if (o.stop) { val (u, v) = band.proj(o.x0, o.cy); val (u1, _) = band.proj(o.x1, o.cy); if (u > 1.5f * mh && abs(v) < 0.45f * p) umax = min(umax, u) }
        val marks = others.flatMap { it.marks }.map { mk -> val (u, v) = band.proj(mk.x, mk.y); Triple(u, v, mk) }

        val lines = ArrayList<Float>()
        if (grid) {
            val top = top0!!.toFloat(); val bot = bot0!!.toFloat()
            val hh = bot - top
            // 4) 竖线（格子边）
            val v0 = top + 0.25f * hh; val v1 = bot - 0.25f * hh
            val nv = (v1 - v0).toInt().coerceAtLeast(1)
            var run0 = Int.MIN_VALUE; var last = Int.MIN_VALUE
            val u0 = (-0.6f * (a.x1 - a.x0)).toInt()
            for (u in u0..umax.toInt()) {
                var c = 0
                for (i in 0 until nv) if (band.at(u - 1f, v0 + i) || band.at(u.toFloat(), v0 + i) || band.at(u + 1f, v0 + i)) c++
                if (c >= 0.8f * nv) { if (u - last > 2) { if (run0 != Int.MIN_VALUE) lines += (run0 + last) / 2f; run0 = u }; last = u }
            }
            if (run0 != Int.MIN_VALUE) lines += (run0 + last) / 2f
        }
        return Probe(a, band, if (grid) top0!!.toFloat() else null, if (grid) bot0!!.toFloat() else null, lines, umax, marks, p, mh, best - baseAng)
    }

    /**
     * 同一栏的各行一起找格子边：某一行的竖线被笔迹挡住、印得淡，别的行能补上；
     * 姓名格的右边线 = 在（几乎）所有姓名右边的第一条线，之后的格子才是标记列，各行列号一致
     */
    private fun shareBorders(probes: List<Probe>) {
        for ((_, chain) in probes.filter { it.grid && it.a.chain >= 0 }.groupBy { it.a.chain }) {
            if (chain.size < 3) continue
            val ps = chain.sortedBy { it.a.cy }
            // q：从这一栏姓名左边线量起的距离；u = q - off
            val off = ps.map { pr -> (pr.band.ox - pr.a.refX) * pr.band.rx + (pr.band.oy - pr.a.cy) * pr.band.ry }
            // 纸弯、透视：只和上下相邻的几行比
            for (i in ps.indices) {
                val lo = max(0, i - 4); val hi = min(ps.size, i + 5)
                val mh = median(ps.subList(lo, hi).map { it.mh }, 20f)
                val qs = (lo until hi).flatMap { k -> ps[k].lines.map { (it + off[k]) to k } }.sortedBy { it.first }
                val cols = ArrayList<Float>()
                var x = 0
                while (x < qs.size) {
                    var y = x
                    while (y + 1 < qs.size && qs[y + 1].first - qs[x].first <= 0.3f * mh) y++
                    val grp = qs.subList(x, y + 1)
                    if (grp.map { it.second }.toSet().size >= max(2f, 0.4f * (hi - lo))) cols += median(grp.map { it.first }, 0f)
                    x = y + 1
                }
                // 姓名格的右边线：大多数姓名（偶尔有位置估错的）都在它左边
                val ends = (lo until hi).map { off[it] }.sorted()
                val eEnd = ends[min(ends.size - 1, (ends.size * 0.75f).toInt())]
                val from = cols.indexOfFirst { it >= eEnd - 0.35f * mh }
                if (from < 0) continue
                val qq = regular(cols.subList(from, cols.size), mh)
                if (qq.size < 2) continue
                val pr = ps[i]; val o = off[i]
                val cw = median(qq.zipWithNext { u, v -> v - u }, mh)
                // 按这一行自己看到的竖线微调
                pr.shared = qq.map { q -> val u = q - o; pr.lines.minByOrNull { abs(it - u) }?.takeIf { abs(it - u) <= 0.25f * cw } ?: u }
                if (i == 0) debug?.invoke("chain ${pr.a.s.name}.. rows=${ps.size} cols=${cols.map { it.toInt() }} end=${eEnd.toInt()} qq=${qq.map { it.toInt() }}")
            }
        }
    }

    /** 读一行的格子；找不到能用的格子 / 笔迹时返回 null（改按文字判断） */
    private fun readRow(pr: Probe): List<HwStatus>? {
        val a = pr.a; val band = pr.band; val p = pr.p; val mh = pr.mh; val marks = pr.marks; val umax = pr.umax
        val top0 = pr.top; val bot0 = pr.bot
        if (top0 != null && bot0 != null) {
            var top: Float = top0; var bot: Float = bot0
            val hh = bot - top
            val ls = pr.shared ?: regular(pr.lines.filter { it >= -0.35f * mh }, mh)
            debug?.invoke("${a.s.name} grid top=$top bot=$bot p=$p ang=${pr.dAng} lines=${ls.map { it.toInt() }} shared=${pr.shared != null} umax=${umax.toInt()}")
            if (ls.size >= 2) {
                val out = ArrayList<HwStatus>()
                val w0 = ls[1] - ls[0]
                for (i in 0 until ls.size - 1) {
                    val ua = ls[i]; val ub = ls[i + 1]; val cw = ub - ua
                    if (cw > 1.8f * w0 || cw < 0.5f * w0 || cw > 6 * p || ub > umax + 0.25f * cw) break
                    // 纸弯了：每个格子重新对齐上下横线
                    snap(band, ua, ub, top, bot)?.let { (t, b) -> top = t; bot = b }
                    val cell = cellInk(band, ua, ub, top, bot)
                    val inCell = marks.filter { (u, v, _) -> u >= ua - 0.15f * cw && u <= ub + 0.15f * cw && v >= top - 0.2f * hh && v <= bot + 0.2f * hh }.map { it.third }
                    val whole = if (cell.present) wholeMark(band, ua, ub, top, bot) else cell
                    out += decide(cell, inCell, whole)
                    debug?.invoke("   cell $i [${ua.toInt()},${ub.toInt()}] n=${cell.count} ${cell.w}x${cell.h} bb=${cell.bx0},${cell.by0}-${cell.bx1},${cell.by1} -> ${out.last()}")
                }
                return out
            }
        }
        debug?.invoke("${a.s.name} nogrid p=$p umax=${umax.toInt()}")
        // 没有表格线：沿行找一块块笔迹
        val vc = 0f
        val half = 0.38f * p
        val vs = (vc - half).toInt(); val ve = (vc + half).toInt()
        val start = (0.12f * mh).toInt(); val end = min(umax, 25 * p).toInt()
        if (end <= start) return null
        val col = IntArray(end - start + 1)
        for (u in start..end) { var c = 0; for (v in vs..ve) if (band.at(u.toFloat(), v.toFloat())) c++; col[u - start] = if (c >= 0.85f * (ve - vs + 1)) 0 else c }
        val blobs = ArrayList<Pair<Int, Int>>()
        var bs = -1; var be = -1
        for (u in start..end) {
            if (col[u - start] > 0) { if (bs < 0 || u - be > 0.4f * mh) { if (bs >= 0) blobs += bs to be; bs = u }; be = u }
        }
        if (bs >= 0) blobs += bs to be
        val out = ArrayList<HwStatus>()
        for ((s, e) in blobs) {
            if (e - s < 0.2f * mh) continue
            // 这一块笔迹上下的范围：取离这一行中线最近的一段（不连到上下行的标记）
            val r = (0.65f * p).toInt()
            val prof = IntArray(2 * r + 1) { k -> var c = 0; for (u in s..e) if (band.at(u.toFloat(), vc + k - r)) c++; c }
            var seg: Pair<Int, Int>? = null; var segD = Int.MAX_VALUE
            var k = 0
            while (k <= 2 * r) {
                if (prof[k] == 0) { k++; continue }
                var j = k; var gap = 0
                while (j + 1 <= 2 * r && (prof[j + 1] > 0 || gap < 2)) { if (prof[j + 1] > 0) gap = 0 else gap++; j++ }
                while (prof[j] == 0) j--
                val d = if (k - r <= 0 && j - r >= 0) 0 else min(abs(k - r), abs(j - r))
                if (d < segD) { segD = d; seg = k to j }
                k = j + 1
            }
            val (sa, sb) = seg ?: continue
            if (abs((sa + sb) / 2f - r) > 0.25f * p) continue
            val cell = cellInk(band, s - 1f, e + 1f, vc + sa - r - 1f, vc + sb - r + 1f, margin = false)
            if (cell.count < 6) continue
            val inCell = marks.filter { (u, v, _) -> u >= s - 0.3f * mh && u <= e + 0.3f * mh && abs(v - vc) <= p * 0.6f }.map { it.third }
            out += decide(cell, inCell)
            debug?.invoke("   blob [$s,$e] n=${cell.count} -> ${out.last()}")
        }
        return if (out.isEmpty() && marks.none { (u, v, _) -> u > 0 && u < umax && abs(v - vc) < 0.5f * p }) emptyList() else if (out.isEmpty()) null else out
    }

    /**
     * 竖线 → 格子边：从右往左去掉挨得太近的（字的竖笔画），补上漏掉的一条（被笔迹挡住、印得淡）
     */
    private fun regular(lines: List<Float>, mh: Float): List<Float> {
        if (lines.size < 2) return lines
        val diffs = lines.zipWithNext { a, b -> b - a }.filter { it >= 0.4f * mh }
        if (diffs.isEmpty()) return lines
        val cw = median(diffs, mh)
        val keep = ArrayList<Float>()
        for (x in lines.asReversed()) if (keep.isEmpty() || keep.last() - x >= 0.7f * cw) keep += x
        keep.reverse()
        val out = ArrayList<Float>()
        for (x in keep) {
            val last = out.lastOrNull()
            if (last != null) {
                val n = Math.round((x - last) / cw)
                if (n == 2 && abs(x - last - n * cw) < 0.25f * cw * n) out += (last + x) / 2
            }
            out += x
        }
        return out
    }

    /** 在格子 [ua,ub] 里找离 top / bot 最近的横线 */
    private fun snap(band: Band, ua: Float, ub: Float, top: Float, bot: Float): Pair<Float, Float>? {
        val hh = bot - top; val r = (0.3f * hh).toInt()
        val w = (ub - ua - 4).toInt(); if (w < 4) return null
        fun find(c: Float): Float? {
            var bv = Float.NaN; var bc = 0
            for (d in -r..r) {
                var n = 0
                for (i in 0 until w) if (band.at(ua + 2 + i, c + d - 1) || band.at(ua + 2 + i, c + d) || band.at(ua + 2 + i, c + d + 1)) n++
                if (n > bc || (n == bc && abs(d) < abs(bv - c))) { bc = n; bv = c + d }
            }
            return if (bc >= 0.75f * w) bv else null
        }
        val t = find(top); val b = find(bot)
        return when {
            t != null && b != null && b - t > 0.6f * hh && b - t < 1.4f * hh -> t to b
            t != null -> t to t + hh
            b != null -> b - hh to b
            else -> null
        }
    }

    private class Cell(val w: Int, val h: Int, val px: BooleanArray, val count: Int, val bx0: Int, val by0: Int, val bx1: Int, val by1: Int) {
        val present get() = count >= max(8, (0.03f * w * h).toInt()) && (bx1 - bx0 + 1 >= 0.3f * w || by1 - by0 + 1 >= 0.3f * h)
        fun on(x: Int, y: Int) = x in 0 until w && y in 0 until h && px[y * w + x]
    }

    /** 取格子内部的笔迹（避开格子线；残留的整行 / 整列当作线去掉） */
    private fun cellInk(band: Band, ua: Float, ub: Float, top: Float, bot: Float, margin: Boolean = true): Cell {
        val mx = if (margin) max(2f, 0.12f * (ub - ua)) else 0f
        val my = if (margin) max(2f, 0.12f * (bot - top)) else 0f
        val w = (ub - ua - 2 * mx).toInt().coerceAtLeast(1); val h = (bot - top - 2 * my).toInt().coerceAtLeast(1)
        val px = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) px[y * w + x] = band.at(ua + mx + x, top + my + y)
        for (y in 0 until h) if ((0 until w).count { px[y * w + it] } >= 0.85f * w && w >= 6) for (x in 0 until w) px[y * w + x] = false
        for (x in 0 until w) if ((0 until h).count { px[it * w + x] } >= 0.85f * h && h >= 6) for (y in 0 until h) px[y * w + x] = false
        // 斜着穿过格子的一段格子线（纸弯了没对齐）：又长又扁的一块，去掉
        val seen = BooleanArray(w * h); val stack = IntArray(w * h)
        for (st in 0 until w * h) {
            if (!px[st] || seen[st]) continue
            var sp = 0; stack[sp++] = st; seen[st] = true
            val comp = ArrayList<Int>()
            var cx0 = w; var cy0 = h; var cx1 = -1; var cy1 = -1
            while (sp > 0) {
                val q = stack[--sp]; comp += q
                val qx = q % w; val qy = q / w
                cx0 = min(cx0, qx); cx1 = max(cx1, qx); cy0 = min(cy0, qy); cy1 = max(cy1, qy)
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = qx + dx; val ny = qy + dy
                    if (nx in 0 until w && ny in 0 until h) { val r = ny * w + nx; if (px[r] && !seen[r]) { seen[r] = true; stack[sp++] = r } }
                }
            }
            val cw = cx1 - cx0 + 1; val ch = cy1 - cy0 + 1
            if ((cw >= 0.85f * w && ch <= 0.4f * h) || (ch >= 0.85f * h && cw <= 0.4f * w)) for (q in comp) px[q] = false
        }
        var n = 0; var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) if (px[y * w + x]) { n++; x0 = min(x0, x); y0 = min(y0, y); x1 = max(x1, x); y1 = max(y1, y) }
        return Cell(w, h, px, n, x0, y0, x1, y1)
    }

    /**
     * 整个标记（判断形状用）：手写的勾叉圈常常压线、出格。把格子往外扩一圈，擦掉格子线（笔画穿过线的地方接上），
     * 只留和格子内部连着的笔迹
     */
    private fun wholeMark(band: Band, ua: Float, ub: Float, top: Float, bot: Float): Cell {
        val cw = ub - ua; val hh = bot - top
        // 左边是姓名格（字会连进来），少扩一点；勾叉多半往右上出格
        val l = 0.2f * cw; val r = 0.45f * cw; val t = 0.3f * hh; val b = 0.25f * hh
        val u0 = ua - l; val v0 = top - t
        val w = (cw + l + r).toInt().coerceAtLeast(4); val h = (hh + t + b).toInt().coerceAtLeast(4)
        val px = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) px[y * w + x] = band.at(u0 + x, v0 + y)
        fun on(x: Int, y: Int) = x in 0 until w && y in 0 until h && px[y * w + x]
        // 竖线：（容许 1 像素歪斜）几乎整列都是墨
        val vline = BooleanArray(w) { x -> (0 until h).count { y -> on(x - 1, y) || on(x, y) || on(x + 1, y) } >= 0.75f * h }
        val hline = BooleanArray(h) { y -> (0 until w).count { x -> on(x, y - 1) || on(x, y) || on(x, y + 1) } >= 0.75f * w }
        val keep = px.copyOf()
        for (x in 0 until w) if (vline[x]) for (y in 0 until h) keep[y * w + x] = false
        for (y in 0 until h) if (hline[y]) for (x in 0 until w) keep[y * w + x] = false
        fun k(x: Int, y: Int) = x in 0 until w && y in 0 until h && keep[y * w + x]
        // 笔画穿过线的地方接上：线两边同一高度（宽度）都有墨
        var x = 0
        while (x < w) {
            if (!vline[x]) { x++; continue }
            var e = x; while (e + 1 < w && vline[e + 1]) e++
            for (y in 0 until h) if ((k(x - 1, y) || k(x - 2, y)) && (k(e + 1, y) || k(e + 2, y))) for (i in x..e) keep[y * w + i] = true
            x = e + 1
        }
        var y = 0
        while (y < h) {
            if (!hline[y]) { y++; continue }
            var e = y; while (e + 1 < h && hline[e + 1]) e++
            for (xx in 0 until w) if ((k(xx, y - 1) || k(xx, y - 2)) && (k(xx, e + 1) || k(xx, e + 2))) for (i in y..e) keep[i * w + xx] = true
            y = e + 1
        }
        // 只留和格子内部连着的
        val ix0 = (l + 0.15f * cw).toInt(); val ix1 = (l + 0.85f * cw).toInt()
        val iy0 = (t + 0.15f * hh).toInt(); val iy1 = (t + 0.85f * hh).toInt()
        val out = BooleanArray(w * h); val stack = IntArray(w * h); var sp = 0
        for (yy in iy0..iy1) for (xx in ix0..ix1) if (k(xx, yy) && !out[yy * w + xx]) { out[yy * w + xx] = true; stack[sp++] = yy * w + xx }
        while (sp > 0) {
            val q = stack[--sp]; val qx = q % w; val qy = q / w
            for (dy in -1..1) for (dx in -1..1) { val nx = qx + dx; val ny = qy + dy; if (k(nx, ny) && !out[ny * w + nx]) { out[ny * w + nx] = true; stack[sp++] = ny * w + nx } }
        }
        var n = 0; var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (yy in 0 until h) for (xx in 0 until w) if (out[yy * w + xx]) { n++; x0 = min(x0, xx); y0 = min(y0, yy); x1 = max(x1, xx); y1 = max(y1, yy) }
        return Cell(w, h, out, n, x0, y0, x1, y1)
    }

    private fun decide(c: Cell, marks: List<Mark>, whole: Cell = c): HwStatus {
        if (c.present) return marks.firstOrNull { it.strong }?.st ?: shape(whole)
        return marks.firstOrNull()?.st ?: HwStatus.NONE
    }

    /** 笔迹形状：中间空、四周都围起来 → 圈（请假）；中间交叉、四角都有 → 叉（未交）；其余 → 勾（已交） */
    private fun shape(c: Cell): HwStatus {
        val bw = c.bx1 - c.bx0 + 1; val bh = c.by1 - c.by0 + 1
        val cx = (c.bx0 + c.bx1) / 2; val cy = (c.by0 + c.by1) / 2
        val rr = max(1, (0.12f * min(bw, bh)).toInt())
        var centre = 0
        for (y in cy - rr..cy + rr) for (x in cx - rr..cx + rr) if (c.on(x, y)) centre++
        if (centre == 0 && bw >= 5 && bh >= 5) {
            var hits = 0
            for (k in 0 until 16) {
                val ang = k * Math.PI / 8; val dx = cos(ang); val dy = sin(ang)
                var t = 1.0
                while (true) {
                    val x = (cx + dx * t).toInt(); val y = (cy + dy * t).toInt()
                    if (x < c.bx0 - 1 || x > c.bx1 + 1 || y < c.by0 - 1 || y > c.by1 + 1) break
                    if (c.on(x, y)) { hits++; break }
                    t += 1.0
                }
            }
            // 圈是封闭的（手画的接口处最多漏一条）；V 形的勾上面是敞开的
            if (hits >= 15) return HwStatus.LEAVE
        }
        // 叉：上面、下面都分成两条腿，中间交叉；勾 / V 的下面收成一个尖
        fun legs(f0: Float, f1: Float): Boolean {
            var two = 0; var rows = 0
            for (y in (c.by0 + bh * f0).toInt()..(c.by0 + bh * f1).toInt()) {
                rows++
                var first = -1; var lastEnd = -1; var gap = 0
                var x = c.bx0
                while (x <= c.bx1) {
                    if (c.on(x, y)) {
                        val s0 = x
                        while (x <= c.bx1 && c.on(x, y)) x++
                        if (first < 0) first = x - 1 else gap = max(gap, s0 - lastEnd)
                        lastEnd = x - 1
                    } else x++
                }
                if (gap >= max(3f, 0.25f * bw)) two++
            }
            return rows > 0 && two * 2 > rows
        }
        val mid = (c.bx0 + bw / 3 until c.bx0 + 2 * bw / 3).sumOf { x -> (c.by0 + bh / 3 until c.by0 + 2 * bh / 3).count { y -> c.on(x, y) } }
        // 两条笔画都差不多沿着对角线走（勾的短笔画到不了右下角，V 的两笔到不了下面两个角）
        fun diag(x0: Int, y0: Int, x1: Int, y1: Int): Float {
            val rad = max(2, (0.15f * min(bw, bh)).toInt())
            var hit = 0
            for (i in 0..20) {
                val x = x0 + (x1 - x0) * i / 20; val y = y0 + (y1 - y0) * i / 20
                var f = false
                for (dy in -rad..rad) { for (dx in -rad..rad) if (c.on(x + dx, y + dy)) { f = true; break }; if (f) break }
                if (f) hit++
            }
            return hit / 21f
        }
        val d1 = diag(c.bx0, c.by0, c.bx1, c.by1); val d2 = diag(c.bx1, c.by0, c.bx0, c.by1)
        if (mid >= 2 && bw < 3 * bh && bh < 3 * bw && legs(0.08f, 0.28f) && (legs(0.72f, 0.92f) && min(d1, d2) >= 0.75f || min(d1, d2) >= 0.95f)) return HwStatus.MISSING
        return HwStatus.SUBMITTED
    }
}
