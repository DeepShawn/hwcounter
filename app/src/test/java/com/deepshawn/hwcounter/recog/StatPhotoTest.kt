package com.deepshawn.hwcounter.recog

import com.deepshawn.hwcounter.data.HwStatus
import com.deepshawn.hwcounter.data.HwStatus.EXCELLENT
import com.deepshawn.hwcounter.data.HwStatus.LEAVE
import com.deepshawn.hwcounter.data.HwStatus.MISSING
import com.deepshawn.hwcounter.data.HwStatus.NONE
import com.deepshawn.hwcounter.data.HwStatus.SUBMITTED
import com.deepshawn.hwcounter.data.Student
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * 拍照统计表：画一张歪着的登记表（两栏、格子线、手写的 ✓ × ○），文字识别只认出姓名，标记全靠笔迹。
 * 与 iPad 版 ios/Tests/StatPhotoTests.swift 用同一张“照片”。
 */
class StatPhotoTest {
    private val names = listOf("张锦宇", "李子涵", "林静", "王芳", "冉浩", "周杰", "赵一鸣", "钱多多", "孙小美", "吴天", "郑和平", "冯雪", "陈晨", "褚卫")
    private val students = names.mapIndexed { i, n -> Student("s${i + 1}", "${i + 1}", n) }

    /** 一格里画的东西：v 勾、x 叉、o 圈、s 乱写的字（OCR 认成“优”） */
    private class Sheet(val w: Int, val h: Int, val ang: Double, val grid: Boolean) {
        val gray = IntArray(w * h) { 235 }
        fun tx(x: Double, y: Double) = doubleArrayOf(60 + x * cos(ang) - y * sin(ang), 40 + x * sin(ang) + y * cos(ang))
        fun seg(x0: Double, y0: Double, x1: Double, y1: Double, t: Double) {
            val a = tx(x0, y0); val b = tx(x1, y1)
            val xa = max(0, (min(a[0], b[0]) - t).toInt()); val xb = min(w - 1, (max(a[0], b[0]) + t).toInt())
            val ya = max(0, (min(a[1], b[1]) - t).toInt()); val yb = min(h - 1, (max(a[1], b[1]) + t).toInt())
            val dx = b[0] - a[0]; val dy = b[1] - a[1]; val l2 = dx * dx + dy * dy
            for (y in ya..yb) for (x in xa..xb) {
                val k = if (l2 == 0.0) 0.0 else (((x - a[0]) * dx + (y - a[1]) * dy) / l2).coerceIn(0.0, 1.0)
                if (hypot(x - a[0] - k * dx, y - a[1] - k * dy) <= t / 2) gray[y * w + x] = 30
            }
        }
        fun mark(kind: Char, cx: Double, cy: Double, s: Double) {
            when (kind) {
                'v' -> { seg(cx - 0.3 * s, cy, cx - 0.1 * s, cy + 0.3 * s, 3.0); seg(cx - 0.1 * s, cy + 0.3 * s, cx + 0.35 * s, cy - 0.35 * s, 3.0) }
                'x' -> { seg(cx - 0.3 * s, cy - 0.3 * s, cx + 0.3 * s, cy + 0.3 * s, 3.0); seg(cx + 0.3 * s, cy - 0.3 * s, cx - 0.3 * s, cy + 0.3 * s, 3.0) }
                'o' -> for (k in 0 until 24) { val a0 = k * Math.PI / 12; val a1 = (k + 1) * Math.PI / 12; seg(cx + 0.3 * s * cos(a0), cy + 0.3 * s * sin(a0), cx + 0.3 * s * cos(a1), cy + 0.3 * s * sin(a1), 3.0) }
                's' -> { seg(cx - 0.3 * s, cy - 0.2 * s, cx + 0.3 * s, cy - 0.2 * s, 2.0); seg(cx - 0.1 * s, cy - 0.35 * s, cx - 0.2 * s, cy + 0.35 * s, 2.0); seg(cx + 0.1 * s, cy - 0.1 * s, cx + 0.1 * s, cy + 0.3 * s, 2.0); seg(cx + 0.1 * s, cy + 0.3 * s, cx + 0.3 * s, cy + 0.25 * s, 2.0) }
            }
        }
    }

    /** 左右两栏：每栏 序号 | 姓名 | 3 个格子；右栏比左栏低半行 */
    private fun draw(marks: List<String>, ang: Double, grid: Boolean): Pair<Sheet, List<StatPhoto.Piece>> {
        val sh = Sheet(1000, 640, ang, grid)
        val rh = 40.0; val per = 7
        val pieces = ArrayList<StatPhoto.Piece>()
        for (t in 0..1) {
            val ox = t * 430.0; val oy = 40.0 + t * 20
            val xs = listOf(0.0, 40.0, 160.0, 200.0, 240.0, 280.0).map { it + ox }
            if (grid) {
                for (r in 0..per) sh.seg(xs.first(), oy + r * rh, xs.last(), oy + r * rh, 2.0)
                for (x in xs) sh.seg(x, oy, x, oy + per * rh, 2.0)
            }
            for (r in 0 until per) {
                val i = t * per + r
                val cy = oy + r * rh + rh / 2
                // 序号、姓名：用笔迹画几笔，OCR 给出位置
                val name = names[i]
                for (c in name.indices) { val x = xs[1] + 10 + c * 22; sh.seg(x, cy - 8, x + 16, cy - 8, 2.0); sh.seg(x + 8, cy - 10, x + 8, cy + 9, 2.0); sh.seg(x + 2, cy + 6, x + 15, cy + 6, 2.0) }
                val l = sh.tx(xs[1] + 10, cy); val rr = sh.tx(xs[1] + 10 + name.length * 22 - 4, cy)
                StatPhoto.join(listOf(StatPhoto.Part("${i + 1}", sh.tx(xs[0] + 10, cy)[0].toFloat(), sh.tx(xs[0] + 10, cy)[1].toFloat(), sh.tx(xs[0] + 26, cy)[0].toFloat(), sh.tx(xs[0] + 26, cy)[1].toFloat(), 18f)))?.let { pieces += it }
                pieces += StatPhoto.join(listOf(StatPhoto.Part(name, l[0].toFloat(), l[1].toFloat(), rr[0].toFloat(), rr[1].toFloat(), 18f)))!!
                marks[i].forEachIndexed { k, kind -> if (kind != '.') sh.mark(kind, (xs[2 + k] + xs[3 + k]) / 2, cy, rh) }
            }
        }
        return sh to pieces
    }

    private fun run(marks: List<String>, ang: Double, grid: Boolean, extra: List<StatPhoto.Piece> = emptyList(), withInk: Boolean = true): StatTable.Result {
        val (sh, pieces) = draw(marks, ang, grid)
        return StatPhoto.recognize(pieces + extra, students, if (withInk) StatPhoto.Ink.fromGray(sh.gray, sh.w, sh.h) else null)
    }

    private fun col(r: StatTable.Result, k: Int) = students.map { s -> r.rows.firstOrNull { it.studentId == s.id }?.cells?.getOrNull(k) ?: NONE }
    private fun st(c: Char) = when (c) { 'v' -> SUBMITTED; 'x' -> MISSING; 'o' -> LEAVE; 's' -> EXCELLENT; else -> NONE }

    private val marks = listOf("v..", "x..", "o..", "...", "vv.", "v.x", ".o.", "v..", "x..", "...", "o..", "v..", "vxx", "...")

    @Test fun tickCrossCircleOnTiltedTwoColumnSheet() {
        for (ang in listOf(0.0, 0.06, -0.08)) {
            val r = run(marks, ang, grid = true)
            assertEquals("tilt $ang", 3, r.columns.size)
            for (k in 0..2) assertEquals("tilt $ang col $k", marks.map { st(it[k]) }, col(r, k))
            assertEquals(14, r.rows.size)
        }
    }

    @Test fun ocrWordInCellWins() {
        val m = marks.toMutableList(); m[3] = "s.."
        val (sh, _) = draw(m, 0.04, true)
        // OCR 在 王芳 的第 1 格认出了“优”
        val cy = 40.0 + 3 * 40 + 20; val p = sh.tx(180.0, cy)
        val r = run(m, 0.04, grid = true, extra = listOf(StatPhoto.Piece("优", p[0].toFloat() - 9, p[1].toFloat() - 9, 18f, 18f)))
        assertEquals(EXCELLENT, col(r, 0)[3])
        assertEquals(SUBMITTED, col(r, 0)[0])
    }

    @Test fun listWithoutGridLines() {
        val m = listOf("v", "x", "o", ".", "v", "v", "x", "v", ".", "o", "v", "x", "v", ".")
        val r = run(m, 0.05, grid = false)
        assertEquals(m.map { st(it[0]) }, col(r, 0))
    }

    @Test fun textOnlyWhenNoImage() {
        // 没有笔迹图：OCR 认出的标记分给左边最近的姓名（照片歪了也不串行）
        val (sh, pieces) = draw(List(14) { "..." }, 0.07, true)
        val extra = listOf(0 to "√", 1 to "×", 2 to "○", 8 to "√", 11 to "×").map { (i, t) ->
            val tcol = i / 7; val r = i % 7
            val p = sh.tx(tcol * 430.0 + 180, 40.0 + tcol * 20 + r * 40 + 20)
            StatPhoto.Piece(t, p[0].toFloat() - 8, p[1].toFloat() - 8, 16f, 16f)
        }
        val r = StatPhoto.recognize(pieces + extra, students, null)
        val want = MutableList(14) { NONE }; want[0] = SUBMITTED; want[1] = MISSING; want[2] = LEAVE; want[8] = SUBMITTED; want[11] = MISSING
        assertEquals(want, col(r, 0))
    }

    @Test fun misreadNamesStillMatched() {
        val (sh, pieces) = draw(marks, 0.03, true)
        // “林静”认成“林睁”、“钱多多”认成“钱多”
        val fixed = pieces.map { p -> when (p.text) { "林静" -> StatPhoto.Piece("林睁", p.x, p.y, p.w, p.h, p.charX, p.charY); "钱多多" -> StatPhoto.Piece("钱多", p.x, p.y, p.w * 2 / 3, p.h, p.charX?.copyOf(2), p.charY?.copyOf(2)); else -> p } }
        val r = StatPhoto.recognize(fixed, students, StatPhoto.Ink.fromGray(sh.gray, sh.w, sh.h))
        assertEquals(emptyList<String>(), r.missingStudents)
        assertEquals(marks.map { st(it[0]) }, col(r, 0))
    }

    @Test fun circleMeansLeaveInTables() {
        assertEquals(LEAVE, StatTable.parseStatus("○"))
        assertEquals(LEAVE, StatTable.parseStatus("〇"))
        assertEquals(listOf(SUBMITTED, MISSING, LEAVE), StatTable.scanStatuses("√ × ○"))
    }
}
