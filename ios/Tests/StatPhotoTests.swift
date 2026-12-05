// 拍照统计表：画一张歪着的登记表（两栏、格子线、手写的 ✓ × ○），文字识别只认出姓名，标记全靠笔迹。
// 与安卓 StatPhotoTest.kt 同一张“照片”、同样的用例。
import Foundation

func statPhotoTests(_ check: (Bool, String) -> Void) {
    let names = ["张锦宇", "李子涵", "林静", "王芳", "冉浩", "周杰", "赵一鸣", "钱多多", "孙小美", "吴天", "郑和平", "冯雪", "陈晨", "褚卫"]
    let students = names.enumerated().map { Student(id: "s\($0.offset + 1)", no: "\($0.offset + 1)", name: $0.element) }

    /// 一格里画的东西：v 勾、x 叉、o 圈、s 乱写的字（OCR 认成“优”）
    final class Sheet {
        let w: Int, h: Int, ang: Double
        var gray: [UInt8]
        init(_ w: Int, _ h: Int, _ ang: Double) { self.w = w; self.h = h; self.ang = ang; gray = [UInt8](repeating: 235, count: w * h) }
        func tx(_ x: Double, _ y: Double) -> (Double, Double) { (60 + x * cos(ang) - y * sin(ang), 40 + x * sin(ang) + y * cos(ang)) }
        func seg(_ x0: Double, _ y0: Double, _ x1: Double, _ y1: Double, _ t: Double) {
            let a = tx(x0, y0), b = tx(x1, y1)
            let xa = max(0, Int(min(a.0, b.0) - t)), xb = min(w - 1, Int(max(a.0, b.0) + t))
            let ya = max(0, Int(min(a.1, b.1) - t)), yb = min(h - 1, Int(max(a.1, b.1) + t))
            let dx = b.0 - a.0, dy = b.1 - a.1, l2 = dx * dx + dy * dy
            if xa > xb || ya > yb { return }
            for y in ya...yb { for x in xa...xb {
                let k = l2 == 0 ? 0 : min(max(((Double(x) - a.0) * dx + (Double(y) - a.1) * dy) / l2, 0), 1)
                if hypot(Double(x) - a.0 - k * dx, Double(y) - a.1 - k * dy) <= t / 2 { gray[y * w + x] = 30 }
            } }
        }
        func mark(_ kind: Character, _ cx: Double, _ cy: Double, _ s: Double) {
            switch kind {
            case "v": seg(cx - 0.3 * s, cy, cx - 0.1 * s, cy + 0.3 * s, 3); seg(cx - 0.1 * s, cy + 0.3 * s, cx + 0.35 * s, cy - 0.35 * s, 3)
            case "x": seg(cx - 0.3 * s, cy - 0.3 * s, cx + 0.3 * s, cy + 0.3 * s, 3); seg(cx + 0.3 * s, cy - 0.3 * s, cx - 0.3 * s, cy + 0.3 * s, 3)
            case "o": for k in 0..<24 { let a0 = Double(k) * .pi / 12, a1 = Double(k + 1) * .pi / 12; seg(cx + 0.3 * s * cos(a0), cy + 0.3 * s * sin(a0), cx + 0.3 * s * cos(a1), cy + 0.3 * s * sin(a1), 3) }
            case "s": seg(cx - 0.3 * s, cy - 0.2 * s, cx + 0.3 * s, cy - 0.2 * s, 2); seg(cx - 0.1 * s, cy - 0.35 * s, cx - 0.2 * s, cy + 0.35 * s, 2); seg(cx + 0.1 * s, cy - 0.1 * s, cx + 0.1 * s, cy + 0.3 * s, 2); seg(cx + 0.1 * s, cy + 0.3 * s, cx + 0.3 * s, cy + 0.25 * s, 2)
            default: break
            }
        }
    }

    /// 左右两栏：每栏 序号 | 姓名 | 3 个格子；右栏比左栏低半行
    func draw(_ marks: [String], _ ang: Double, _ grid: Bool) -> (Sheet, [StatPhoto.Piece]) {
        let sh = Sheet(1000, 640, ang)
        let rh = 40.0, per = 7
        var pieces: [StatPhoto.Piece] = []
        for t in 0...1 {
            let ox = Double(t) * 430, oy = 40.0 + Double(t) * 20
            let xs = [0.0, 40, 160, 200, 240, 280].map { $0 + ox }
            if grid {
                for r in 0...per { sh.seg(xs.first!, oy + Double(r) * rh, xs.last!, oy + Double(r) * rh, 2) }
                for x in xs { sh.seg(x, oy, x, oy + Double(per) * rh, 2) }
            }
            for r in 0..<per {
                let i = t * per + r
                let cy = oy + Double(r) * rh + rh / 2
                let name = names[i]
                for c in 0..<name.count { let x = xs[1] + 10 + Double(c) * 22; sh.seg(x, cy - 8, x + 16, cy - 8, 2); sh.seg(x + 8, cy - 10, x + 8, cy + 9, 2); sh.seg(x + 2, cy + 6, x + 15, cy + 6, 2) }
                let l = sh.tx(xs[1] + 10, cy), rr = sh.tx(xs[1] + 10 + Double(name.count) * 22 - 4, cy)
                let n0 = sh.tx(xs[0] + 10, cy), n1 = sh.tx(xs[0] + 26, cy)
                if let p = StatPhoto.join([StatPhoto.Part(text: "\(i + 1)", lx: n0.0, ly: n0.1, rx: n1.0, ry: n1.1, h: 18)]) { pieces.append(p) }
                pieces.append(StatPhoto.join([StatPhoto.Part(text: name, lx: l.0, ly: l.1, rx: rr.0, ry: rr.1, h: 18)])!)
                for (k, kind) in marks[i].enumerated() where kind != "." { sh.mark(kind, (xs[2 + k] + xs[3 + k]) / 2, cy, rh) }
            }
        }
        return (sh, pieces)
    }
    func run(_ marks: [String], _ ang: Double, grid: Bool = true, extra: [StatPhoto.Piece] = [], ink: Bool = true) -> StatTable.Result {
        let (sh, pieces) = draw(marks, ang, grid)
        return StatPhoto.recognize(pieces + extra, students, ink: ink ? StatPhoto.Ink.fromGray(sh.gray, sh.w, sh.h) : nil)
    }
    func col(_ r: StatTable.Result, _ k: Int) -> [HwStatus] { students.map { s in r.rows.first { $0.studentId == s.id }.map { k < $0.cells.count ? $0.cells[k] : .NONE } ?? .NONE } }
    func st(_ c: Character) -> HwStatus { switch c { case "v": return .SUBMITTED; case "x": return .MISSING; case "o": return .LEAVE; case "s": return .EXCELLENT; default: return .NONE } }
    func want(_ m: [String], _ k: Int) -> [HwStatus] { m.map { st(Array($0)[k]) } }
    func show(_ a: [HwStatus]) -> String { a.map(\.rawValue).joined(separator: ",") }

    print("== 拍照统计表（笔迹）")
    let marks = ["v..", "x..", "o..", "...", "vv.", "v.x", ".o.", "v..", "x..", "...", "o..", "v..", "vxx", "..."]
    for ang in [0.0, 0.06, -0.08] {
        let r = run(marks, ang)
        let ok = r.columns.count == 3 && r.rows.count == 14 && (0..<3).allSatisfy { col(r, $0) == want(marks, $0) }
        check(ok, "倾斜 \(ang)：勾 → 已交、叉 → 未交、圈 → 请假，两栏 3 列" + (ok ? "" : "  得到 \(r.columns.count) 列 " + (0..<min(3, r.columns.count)).map { show(col(r, $0)) }.joined(separator: " | ")))
    }
    do {
        var m = marks; m[3] = "s.."
        let (sh, _) = draw(m, 0.04, true)
        let p = sh.tx(180, 40 + 3 * 40 + 20)
        let r = run(m, 0.04, extra: [StatPhoto.Piece(text: "优", x: p.0 - 9, y: p.1 - 9, w: 18, h: 18)])
        check(col(r, 0)[3] == .EXCELLENT && col(r, 0)[0] == .SUBMITTED, "格子里认出的文字（优）优先")
    }
    do {
        let m = ["v", "x", "o", ".", "v", "v", "x", "v", ".", "o", "v", "x", "v", "."]
        let r = run(m, 0.05, grid: false)
        check(col(r, 0) == want(m, 0), "没有格子线的名单" + (col(r, 0) == want(m, 0) ? "" : "  得到 " + show(col(r, 0))))
    }
    do {
        let (sh, pieces) = draw([String](repeating: "...", count: 14), 0.07, true)
        let extra = [(0, "√"), (1, "×"), (2, "○"), (8, "√"), (11, "×")].map { (i, t) -> StatPhoto.Piece in
            let tc = Double(i / 7), r = Double(i % 7)
            let p = sh.tx(tc * 430 + 180, 40 + tc * 20 + r * 40 + 20)
            return StatPhoto.Piece(text: t, x: p.0 - 8, y: p.1 - 8, w: 16, h: 16)
        }
        let r = StatPhoto.recognize(pieces + extra, students, ink: nil)
        var w = [HwStatus](repeating: .NONE, count: 14); w[0] = .SUBMITTED; w[1] = .MISSING; w[2] = .LEAVE; w[8] = .SUBMITTED; w[11] = .MISSING
        check(col(r, 0) == w, "没有笔迹图：文字标记分给左边最近的姓名（歪了也不串行）")
    }
    do {
        let (sh, pieces) = draw(marks, 0.03, true)
        let fixed = pieces.map { p -> StatPhoto.Piece in
            switch p.text {
            case "林静": var q = p; q.text = "林睁"; return q
            case "钱多多": return StatPhoto.Piece(text: "钱多", x: p.x, y: p.y, w: p.w * 2 / 3, h: p.h, charX: p.charX.map { Array($0.prefix(2)) }, charY: p.charY.map { Array($0.prefix(2)) })
            default: return p
            }
        }
        let r = StatPhoto.recognize(fixed, students, ink: StatPhoto.Ink.fromGray(sh.gray, sh.w, sh.h))
        check(r.missingStudents.isEmpty && col(r, 0) == want(marks, 0), "姓名认错一个字也能对上")
    }
    check(StatTable.parseStatus("○") == .LEAVE && StatTable.parseStatus("〇") == .LEAVE && StatTable.scanStatuses("√ × ○") == [.SUBMITTED, .MISSING, .LEAVE], "表格里的 ○ 算请假")
}
