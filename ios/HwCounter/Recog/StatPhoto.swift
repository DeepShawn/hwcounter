import Foundation

/// 拍照的登记表：先用文字识别找到每个同学的姓名，再顺着这一行（纠正倾斜、纸张弯曲）看右边每个格子里有没有笔迹：
/// 打勾 → 已交，打叉 → 未交，画圈 → 请假；格子里认出了文字（优、迟、假…）就按文字算。
/// 手写的 ✓ × ○ 文字识别常常认不出或认到别的行，所以以格子里的笔迹为准。
/// 与安卓版 StatPhoto.kt 同一套规则（Tests/main.swift 与安卓 StatPhotoTest 用同一张“照片”）。
enum StatPhoto {
    /// 一段识别出的文字（图片像素坐标，左上角为原点）；charX / charY 为每个字的中心（可选）
    struct Piece { var text: String; var x: Double; var y: Double; var w: Double; var h: Double; var charX: [Double]? = nil; var charY: [Double]? = nil }

    /// 识别器给出的一小段：文字从 (lx,ly) 写到 (rx,ry)（左右两端的中点），字高 h
    struct Part {
        var text: String; var lx: Double; var ly: Double; var rx: Double; var ry: Double; var h: Double
        static func box(_ text: String, _ x: Double, _ y: Double, _ w: Double, _ h: Double) -> Part { Part(text: text, lx: x, ly: y + h / 2, rx: x + w, ry: y + h / 2, h: h) }
    }

    static func weight(_ c: Character) -> Double { (c.unicodeScalars.first?.value ?? 0) < 0x2E80 ? 0.55 : 1 }

    /// 把同一行的几小段拼成一个 Piece：每段内部按字宽比例分配每个字的位置，段与段之间加空格
    static func join(_ parts: [Part]) -> Piece? {
        let ps = parts.filter { !$0.text.trimmingCharacters(in: .whitespaces).isEmpty }.sorted { $0.lx < $1.lx }
        if ps.isEmpty { return nil }
        var chars: [Character] = [], xs: [Double] = [], ys: [Double] = []
        for p in ps {
            if !chars.isEmpty { chars.append(" "); xs.append(p.lx); ys.append(p.ly) }
            let total = max(0.01, p.text.reduce(0.0) { $0 + weight($1) })
            var acc = 0.0
            for c in p.text { let wt = weight(c); let f = (acc + wt / 2) / total; chars.append(c); xs.append(p.lx + (p.rx - p.lx) * f); ys.append(p.ly + (p.ry - p.ly) * f); acc += wt }
        }
        let x0 = ps.map { min($0.lx, $0.rx) }.min()!, x1 = ps.map { max($0.lx, $0.rx) }.max()!
        let y0 = ps.map { min($0.ly, $0.ry) - $0.h / 2 }.min()!, y1 = ps.map { max($0.ly, $0.ry) + $0.h / 2 }.max()!
        let h = ps.map(\.h).sorted()[ps.count / 2]
        return Piece(text: String(chars), x: x0, y: (y0 + y1) / 2 - h / 2, w: x1 - x0, h: h, charX: xs, charY: ys)
    }

    /// 黑白笔迹图（1 = 有墨）
    struct Ink {
        let w: Int, h: Int, dark: [UInt8]
        func at(_ x: Double, _ y: Double) -> Bool {
            // 也挡住 NaN / 无穷大（Int() 会崩）
            guard x >= 0, y >= 0, x < Double(w), y < Double(h) else { return false }
            return dark[Int(y) * w + Int(x)] != 0
        }
        /// 灰度（0~255）→ 局部自适应阈值
        static func fromGray(_ gray: [UInt8], _ w: Int, _ h: Int) -> Ink {
            let w1 = w + 1
            var s = [Int](repeating: 0, count: w1 * (h + 1))
            for y in 0..<h {
                var row = 0
                for x in 0..<w { row += Int(gray[y * w + x]); s[(y + 1) * w1 + x + 1] = s[y * w1 + x + 1] + row }
            }
            let r = max(8, min(w, h) / 40)
            var out = [UInt8](repeating: 0, count: w * h)
            for y in 0..<h {
                let y0 = max(0, y - r), y1 = min(h, y + r + 1)
                for x in 0..<w {
                    let x0 = max(0, x - r), x1 = min(w, x + r + 1)
                    let sum = s[y1 * w1 + x1] - s[y0 * w1 + x1] - s[y1 * w1 + x0] + s[y0 * w1 + x0]
                    let g = Int(gray[y * w + x])
                    if g < 200 && Double(g) * Double((x1 - x0) * (y1 - y0)) < Double(sum) * 0.85 { out[y * w + x] = 1 }
                }
            }
            return Ink(w: w, h: h, dark: out)
        }
    }

    // ---------------- 文字 ----------------
    struct Mark { let x: Double; let y: Double; let st: HwStatus; let strong: Bool }
    final class Anchor {
        let s: Student; let x0: Double; let x1: Double; let cy: Double; let h: Double; let raw: String
        var cx: Double { (x0 + x1) / 2 }
        var slope = 0.0, pitch = 0.0, chain = -1, refX = 0.0
        init(_ s: Student, _ x0: Double, _ x1: Double, _ cy: Double, _ h: Double, _ raw: String) { self.s = s; self.x0 = x0; self.x1 = x1; self.cy = cy; self.h = h; self.raw = raw; refX = x0 }
    }
    final class Other {
        let text: String; let x0: Double; let x1: Double; let cy: Double; let h: Double; let marks: [Mark]; let stop: Bool
        var hx0: Double, hx1: Double
        init(_ text: String, _ x0: Double, _ x1: Double, _ cy: Double, _ h: Double, _ marks: [Mark], _ stop: Bool) { self.text = text; self.x0 = x0; self.x1 = x1; self.cy = cy; self.h = h; self.marks = marks; self.stop = stop; hx0 = x0; hx1 = x1 }
    }

    static func isHan(_ c: Character) -> Bool { c.unicodeScalars.contains { (0x4E00...0x9FFF).contains($0.value) } }
    private static let headerWords = ["姓名", "序号", "学号", "统计", "登记", "签", "班级", "年级", "日期", "备注", "作业", "合计", "总计"]
    private static let schoolWords = ["学校", "中学", "附中", "小学", "学生"]
    /// 照片里这些多半是手画的圈
    private static let circle: Set<String> = ["0", "o", "〇", "○", "◯", "口", "d", "q"]

    private static func lcs(_ a: [Character], _ b: [Character]) -> Int {
        var d = [[Int]](repeating: [Int](repeating: 0, count: b.count + 1), count: a.count + 1)
        for i in a.indices { for j in b.indices { d[i + 1][j + 1] = a[i] == b[j] ? d[i][j] + 1 : max(d[i][j + 1], d[i + 1][j]) } }
        return d[a.count][b.count]
    }
    static func median(_ a: [Double], _ def: Double) -> Double { a.isEmpty ? def : a.sorted()[a.count / 2] }

    /// 调试输出（测试用）
    static var debug: ((String) -> Void)? = nil

    /// 照片 → 每个同学每列的状态（结构同 StatTable.recognizeTable）。ink 为空时只按文字判断
    static func recognize(_ pieces0: [Piece], _ students: [Student], ink: Ink?, inkScale: Double = 1) -> StatTable.Result {
        let k = ink != nil ? inkScale : 1
        let pieces = k == 1 ? pieces0 : pieces0.map { p in Piece(text: p.text, x: p.x * k, y: p.y * k, w: p.w * k, h: p.h * k, charX: p.charX?.map { $0 * k }, charY: p.charY?.map { $0 * k }) }
        let m = SeatingLogic.SeatMatcher(students)
        let named = pieces.filter { p in let t = Array(StatTable.half(p.text)); return m.all(String(t)).contains { h in t[h.at..<(h.at + h.len)].contains(where: isHan) } }.count
        var anchors: [Anchor] = [], others: [Other] = []

        for p in pieces {
            let t = Array(StatTable.half(p.text))
            if t.allSatisfy({ $0.isWhitespace }) { continue }
            let n = t.count
            let hasChars = (p.charX?.count ?? -1) == n
            let total = max(0.01, t.reduce(0.0) { $0 + weight($1) })
            var acc = 0.0
            let xs: [Double] = hasChars ? p.charX! : t.map { c in let wt = weight(c); let v = p.x + p.w * (acc + wt / 2) / total; acc += wt; return v }
            let ys: [Double] = (p.charY?.count ?? -1) == n ? p.charY! : [Double](repeating: p.y + p.h / 2, count: n)
            let cw = hasChars ? p.h : p.w / total
            func half(_ i: Int) -> Double { cw * weight(t[i]) / 2 }
            func avgY(_ a: Int, _ b: Int) -> Double { ys[a...b].reduce(0, +) / Double(b - a + 1) }
            func addOther(_ from: Int, _ to: Int) {
                var i = from
                while i < to {
                    while i < to && t[i].isWhitespace { i += 1 }
                    var j = i
                    while j < to && !t[j].isWhitespace { j += 1 }
                    if j > i {
                        let w = String(t[i..<j]), wa = Array(w)
                        let (found, unknown) = StatTable.scanMarks(w)
                        let marks = found.map { f -> Mark in
                            let a = f.a, b = f.b, st = f.st
                            let tok = String(wa[a..<b]).lowercased()
                            let mid = (i + a + i + b - 1) / 2
                            return Mark(x: (xs[i + a] + xs[i + b - 1]) / 2, y: ys[mid], st: circle.contains(tok) ? .LEAVE : st, strong: tok.unicodeScalars.contains { $0.value > 127 } && tok != "口")
                        }
                        let han = wa.filter(isHan).count
                        let stop = (unknown > 0 || found.isEmpty) && (han > 0 || w.range(of: "\\d{2,}", options: .regularExpression) != nil)
                        let o = Other(w, xs[i] - half(i), xs[j - 1] + half(j - 1), avgY(i, j - 1), p.h, (unknown == 0 || han == 0) ? marks : [], stop)
                        let hs = (i..<j).filter { isHan(t[$0]) }
                        if let f = hs.first, let l = hs.last { o.hx0 = xs[f] - half(f); o.hx1 = xs[l] + half(l) }
                        others.append(o)
                    }
                    i = j
                }
            }
            let hits = m.all(String(t)).filter { h in named < 3 || t[h.at..<(h.at + h.len)].contains(where: isHan) }
            var pos = 0
            for h in hits where h.at >= pos {
                addOther(pos, h.at)
                let e = h.at + h.len - 1
                anchors.append(Anchor(h.s, xs[h.at] - half(h.at), xs[e] + half(e), avgY(h.at, e), p.h, String(t[h.at...e])))
                pos = h.at + h.len
            }
            addOther(pos, n)
        }
        // 同一个人认到两次：保留先出现的
        var seen = Set<String>()
        anchors.sort { $0.cy < $1.cy }
        anchors = anchors.filter { seen.insert($0.s.id).inserted }
        // 认错一两个字的姓名：和还没找到的同学比，只有唯一最像的才算
        let rest = students.filter { !seen.contains($0.id) && $0.name.count >= 2 }
        if !rest.isEmpty {
            var keep: [Other] = []
            for o in others {
                let z = o.text.filter(isHan)
                guard o.stop, (2...5).contains(z.count), !headerWords.contains(where: { z.contains($0) }) else { keep.append(o); continue }
                let za = Array(z)
                let scored = rest.filter { !seen.contains($0.id) }.map { s in (s, lcs(za, Array(s.name))) }.filter { s, l in
                    (l >= 2 && l >= s.name.count - 1 && z.count <= s.name.count + 1) || (s.name.count == 2 && z.count == 2 && za[0] == s.name.first!)
                }
                guard let best = scored.map({ $0.1 }).max() else { keep.append(o); continue }
                let top = scored.filter { $0.1 == best }
                if top.count != 1 { keep.append(o); continue }
                let s = top[0].0
                seen.insert(s.id); anchors.append(Anchor(s, o.hx0, o.hx1, o.cy, o.h, o.text))
            }
            others = keep
            anchors.sort { $0.cy < $1.cy }
        }

        layout(anchors)
        let probes: [Probe] = ink.map { ink in anchors.map { probe($0, anchors, others, ink) } } ?? []
        shareBorders(probes)
        let read: [[HwStatus]?] = anchors.indices.map { i in i < probes.count ? readRow(probes[i]) : nil }
        // 没有笔迹图（或这一行找不到格子）：把识别出的标记分给左边最近的姓名
        var byText: [ObjectIdentifier: [(Double, HwStatus)]] = [:]
        if read.contains(where: { $0 == nil }) {
            for o in others { for mk in o.marks {
                var best: Anchor? = nil, bu = Double.greatestFiniteMagnitude
                for a in anchors {
                    let (u, v) = proj(a, mk.x, mk.y)
                    if u > -0.3 * a.h && u < 30 * a.pitch && abs(v) < 0.5 * a.pitch && u < bu { bu = u; best = a }
                }
                if let b = best { byText[ObjectIdentifier(b), default: []].append((bu, mk.st)) }
            } }
        }
        let cells: [[HwStatus]] = anchors.indices.map { i in read[i] ?? (byText[ObjectIdentifier(anchors[i])] ?? []).sorted { $0.0 < $1.0 }.map { $0.1 } }
        // 最右边只有零星一两个标记的列多半是杂迹（纸边、手指、下一张表）：去掉
        var width = 1
        let maxW = cells.map(\.count).max() ?? 0
        for j in stride(from: maxW - 1, through: 0, by: -1) {
            let reach = cells.filter { $0.count > j }.count
            let n = cells.filter { j < $0.count && $0[j] != .NONE }.count
            if Double(reach) < 0.3 * Double(cells.count) { continue }
            if n >= max(2, Int(0.1 * Double(reach))) || (n >= 1 && cells.count <= 3) { width = j + 1; break }
        }
        let rows = anchors.indices.map { i in StatTable.Row(studentId: anchors[i].s.id, cells: (0..<width).map { j in j < cells[i].count ? cells[i][j] : .NONE }, raw: anchors[i].raw) }
        let unmatched = others.filter { o in
            let z = o.text.filter(isHan)
            return o.stop && (2...5).contains(z.count) && !headerWords.contains(where: { z.contains($0) }) && !schoolWords.contains(where: { z.contains($0) })
        }.map(\.text)
        return StatTable.Result(columns: (0..<width).map { StatTable.Column(index: $0, header: "第\($0 + 1)列") }, rows: rows, unmatched: unmatched, missingStudents: students.filter { !seen.contains($0.id) }.map(\.id))
    }

    // ---------------- 版面：每个姓名所在这一列的走向、行距 ----------------
    private static func layout(_ anchors: [Anchor]) {
        if anchors.isEmpty { return }
        let mh = median(anchors.map(\.h), 20)
        var next: [ObjectIdentifier: Anchor] = [:], prev: [ObjectIdentifier: Anchor] = [:]
        for a in anchors {
            let cands = anchors.filter { b in let dy = b.cy - a.cy; return dy > 0.5 * mh && dy < 6 * mh && abs(b.cx - a.cx) <= 0.3 * dy + 1.2 * mh }
            guard let b = cands.min(by: { ($0.cy - a.cy) + 2 * abs($0.cx - a.cx) < ($1.cy - a.cy) + 2 * abs($1.cx - a.cx) }) else { continue }
            let old = prev[ObjectIdentifier(b)]
            if old == nil || abs(old!.cx - b.cx) > abs(a.cx - b.cx) {
                if let o = old { next[ObjectIdentifier(o)] = nil }
                prev[ObjectIdentifier(b)] = a; next[ObjectIdentifier(a)] = b
            }
        }
        let chains: [[Anchor]] = anchors.filter { prev[ObjectIdentifier($0)] == nil }.map { h in
            var c = [h]; var cur = h
            while let n = next[ObjectIdentifier(cur)] { c.append(n); cur = n }
            return c
        }
        let gaps = chains.flatMap { c in zip(c, c.dropFirst()).map { $1.cy - $0.cy } }
        let pitch = min(max(median(gaps, 1.6 * mh), 0.9 * mh), 4 * mh)
        var slopes: [Double] = []
        for (ci, c) in chains.enumerated() {
            for (i, a) in c.enumerated() {
                let win = Array(c[max(0, i - 6)..<min(c.count, i + 7)])
                a.slope = .nan; a.chain = ci; a.refX = a.x0
                if win.count >= 3 {
                    let my = win.map(\.cy).reduce(0, +) / Double(win.count), mx = win.map(\.x0).reduce(0, +) / Double(win.count)
                    var sxy = 0.0, syy = 0.0
                    for w in win { sxy += (w.cy - my) * (w.x0 - mx); syy += (w.cy - my) * (w.cy - my) }
                    if syy > 0 {
                        a.slope = min(max(sxy / syy, -0.4), 0.4); slopes.append(a.slope)
                        a.refX = mx + a.slope * (a.cy - my)
                    }
                }
                let g = zip(win, win.dropFirst()).map { $1.cy - $0.cy }.filter { $0 < 1.6 * pitch }
                a.pitch = min(max(median(g, pitch), 0.75 * pitch), 1.35 * pitch)
            }
        }
        let gs = median(slopes, 0)
        for a in anchors where a.slope.isNaN { a.slope = gs }
    }

    /// 点在这个姓名的“行坐标”里：u 沿着行往右，v 往下
    private static func proj(_ a: Anchor, _ x: Double, _ y: Double) -> (Double, Double) {
        let n = (1 + a.slope * a.slope).squareRoot(), cx = a.slope / n, cy = 1 / n
        let rx = cy, ry = -cx, dx = x - a.x1, dy = y - a.cy
        return (dx * rx + dy * ry, dx * -ry + dy * rx)
    }

    // ---------------- 笔迹：沿着这一行读格子 ----------------
    struct Band {
        let ink: Ink, ox: Double, oy: Double, rx: Double, ry: Double
        func at(_ u: Double, _ v: Double) -> Bool { ink.at(ox + u * rx - v * ry, oy + u * ry + v * rx) }
        func proj(_ x: Double, _ y: Double) -> (Double, Double) { let dx = x - ox, dy = y - oy; return (dx * rx + dy * ry, -dx * ry + dy * rx) }
    }

    final class Probe {
        let a: Anchor, band: Band, top: Double?, bot: Double?, lines: [Double], umax: Double, marks: [(Double, Double, Mark)], p: Double, mh: Double
        var shared: [Double]? = nil
        var grid: Bool { top != nil && bot != nil }
        init(_ a: Anchor, _ band: Band, _ top: Double?, _ bot: Double?, _ lines: [Double], _ umax: Double, _ marks: [(Double, Double, Mark)], _ p: Double, _ mh: Double) {
            self.a = a; self.band = band; self.top = top; self.bot = bot; self.lines = lines; self.umax = umax; self.marks = marks; self.p = p; self.mh = mh
        }
    }

    private static func probe(_ a: Anchor, _ anchors: [Anchor], _ others: [Other], _ ink: Ink) -> Probe {
        let p = max(a.pitch, 8), mh = max(a.h, 6)
        let n = (1 + a.slope * a.slope).squareRoot()
        let baseAng = atan2(-a.slope / n, 1 / n)
        let pi = Int(p)
        // 0) 姓名的上下位置以纸上的字为准
        var ox = a.x1, oy = a.cy
        do {
            let b0 = Band(ink: ink, ox: a.x1, oy: a.cy, rx: cos(baseAng), ry: sin(baseAng))
            let nw = max(4, Int(a.x1 - a.x0))
            let r = Int(0.6 * p)
            var prof = [Int](repeating: 0, count: 2 * r + 1)
            for v in -r...r { var c = 0; for u in -nw...0 where b0.at(Double(u), Double(v)) { c += 1 }; prof[v + r] = Double(c) >= 0.85 * Double(nw) ? 0 : c }
            let l = max(3, Int(0.9 * mh))
            func sum(_ c: Int) -> Int {
                var s = 0
                for v in (c - l / 2)...(c + l / 2) { let i = v + r; if i >= 0 && i < prof.count { s += prof[i] } }
                return s
            }
            func score(_ v: Int) -> Double { Double(sum(v)) - Double(abs(v)) * 0.01 }
            let bv = (-r...r).max { score($0) < score($1) } ?? 0
            if Double(sum(0)) < 0.75 * Double(sum(bv)) { ox += -sin(baseAng) * Double(bv); oy += cos(baseAng) * Double(bv) }
        }
        // 1) 细调角度：横线最“齐”的方向
        let win = Int(3 * p)
        var best = baseAng, bestScore = -1.0
        for d in -15...15 {
            let ang = baseAng + Double(d) * 0.01
            let b = Band(ink: ink, ox: ox, oy: oy, rx: cos(ang), ry: sin(ang))
            var score = 0.0
            for v in -pi...pi { var c = 0; for u in 0..<win where b.at(Double(u), Double(v)) { c += 1 }; score += Double(c * c) }
            if score > bestScore { bestScore = score; best = ang }
        }
        var band = Band(ink: ink, ox: ox, oy: oy, rx: cos(best), ry: sin(best))
        // 2) 上下两条横线
        var prof = [Int](repeating: 0, count: 2 * pi + 1)
        for v in -pi...pi { for u in 0..<win where band.at(Double(u), Double(v)) { prof[v + pi] += 1 } }
        func isLine(_ v: Int) -> Bool {
            Double(prof[v + pi]) >= 0.45 * Double(win) && (v - 1 < -pi || prof[v + pi] >= prof[v - 1 + pi]) && (v + 1 > pi || prof[v + pi] >= prof[v + 1 + pi])
        }
        let lim = Int(0.22 * mh)
        let top0 = lim <= pi ? stride(from: -lim, through: -pi, by: -1).first(where: isLine) : nil
        let bot0 = lim <= pi ? (lim...pi).first(where: isLine) : nil
        var grid = false
        if let t = top0, let b = bot0, Double(b - t) >= 0.5 * p, Double(b - t) <= 1.5 * p { grid = true }
        if !grid { band = Band(ink: ink, ox: ox, oy: oy, rx: cos(baseAng), ry: sin(baseAng)) }
        // 3) 这一行能读到多远
        var umax = 40 * p
        do {
            var u = 0.0
            while u < umax { let x = ox + u * band.rx, y = oy + u * band.ry; if x < 0 || y < 0 || x >= Double(ink.w) || y >= Double(ink.h) { break }; u += 4 }
            umax = min(umax, u)
        }
        for b in anchors where b !== a { let (u, v) = band.proj(b.x0, b.cy); if u > 0.3 * mh && abs(v) < 0.6 * p { umax = min(umax, u) } }
        for o in others where o.stop { let (u, v) = band.proj(o.x0, o.cy); if u > 1.5 * mh && abs(v) < 0.45 * p { umax = min(umax, u) } }
        let marks = others.flatMap(\.marks).map { mk -> (Double, Double, Mark) in let (u, v) = band.proj(mk.x, mk.y); return (u, v, mk) }
        var lines: [Double] = []
        if grid, let t = top0, let b = bot0 {
            let hh = Double(b - t)
            let v0 = Double(t) + 0.25 * hh, v1 = Double(b) - 0.25 * hh
            let nv = max(1, Int(v1 - v0))
            var run0 = Int.min, last = Int.min
            let u0 = Int(-0.6 * (a.x1 - a.x0))
            if u0 <= Int(umax) {
                for u in u0...Int(umax) {
                    var c = 0
                    for i in 0..<nv { let vv = v0 + Double(i); if band.at(Double(u) - 1, vv) || band.at(Double(u), vv) || band.at(Double(u) + 1, vv) { c += 1 } }
                    if Double(c) >= 0.8 * Double(nv) { if last == Int.min || u - last > 2 { if run0 != Int.min { lines.append(Double(run0 + last) / 2) }; run0 = u }; last = u }
                }
            }
            if run0 != Int.min { lines.append(Double(run0 + last) / 2) }
        }
        return Probe(a, band, grid ? Double(top0!) : nil, grid ? Double(bot0!) : nil, lines, umax, marks, p, mh)
    }

    /// 同一栏相邻几行一起找格子边：某一行的竖线被挡住、印得淡，别的行能补上；姓名格右边线之后的格子才是标记列
    private static func shareBorders(_ probes: [Probe]) {
        let groups = Dictionary(grouping: probes.filter { $0.grid && $0.a.chain >= 0 }, by: { $0.a.chain })
        for (_, chain) in groups {
            if chain.count < 3 { continue }
            let ps = chain.sorted { $0.a.cy < $1.a.cy }
            let off = ps.map { pr in (pr.band.ox - pr.a.refX) * pr.band.rx + (pr.band.oy - pr.a.cy) * pr.band.ry }
            for i in ps.indices {
                let lo = max(0, i - 4), hi = min(ps.count, i + 5)
                let mh = median(ps[lo..<hi].map(\.mh), 20)
                let qs = (lo..<hi).flatMap { k in ps[k].lines.map { ($0 + off[k], k) } }.sorted { $0.0 < $1.0 }
                var cols: [Double] = []
                var x = 0
                while x < qs.count {
                    var y = x
                    while y + 1 < qs.count && qs[y + 1].0 - qs[x].0 <= 0.3 * mh { y += 1 }
                    let grp = qs[x...y]
                    if Double(Set(grp.map { $0.1 }).count) >= max(2, 0.4 * Double(hi - lo)) { cols.append(median(grp.map { $0.0 }, 0)) }
                    x = y + 1
                }
                let ends = (lo..<hi).map { off[$0] }.sorted()
                let eEnd = ends[min(ends.count - 1, Int(Double(ends.count) * 0.75))]
                guard let from = cols.firstIndex(where: { $0 >= eEnd - 0.35 * mh }) else { continue }
                let qq = regular(Array(cols[from...]), mh)
                if qq.count < 2 { continue }
                let pr = ps[i], o = off[i]
                let cw = median(zip(qq, qq.dropFirst()).map { $1 - $0 }, mh)
                pr.shared = qq.map { q in
                    let u = q - o
                    if let near = pr.lines.min(by: { abs($0 - u) < abs($1 - u) }), abs(near - u) <= 0.25 * cw { return near }
                    return u
                }
            }
        }
    }

    /// 竖线 → 格子边：从右往左去掉挨得太近的（字的竖笔画），补上漏掉的一条
    private static func regular(_ lines: [Double], _ mh: Double) -> [Double] {
        if lines.count < 2 { return lines }
        let diffs = zip(lines, lines.dropFirst()).map { $1 - $0 }.filter { $0 >= 0.4 * mh }
        if diffs.isEmpty { return lines }
        let cw = median(diffs, mh)
        var keep: [Double] = []
        for x in lines.reversed() where keep.isEmpty || keep.last! - x >= 0.7 * cw { keep.append(x) }
        keep.reverse()
        var out: [Double] = []
        for x in keep {
            if let last = out.last {
                let n = Int(((x - last) / cw).rounded())
                if n == 2 && abs(x - last - 2 * cw) < 0.5 * cw { out.append((last + x) / 2) }
            }
            out.append(x)
        }
        return out
    }

    /// 读一行的格子；找不到能用的格子 / 笔迹时返回 nil（改按文字判断）
    private static func readRow(_ pr: Probe) -> [HwStatus]? {
        let band = pr.band, p = pr.p, mh = pr.mh, marks = pr.marks, umax = pr.umax
        if let top0 = pr.top, let bot0 = pr.bot {
            var top = top0, bot = bot0
            let hh = bot - top
            let ls = pr.shared ?? regular(pr.lines.filter { $0 >= -0.35 * mh }, mh)
            debug?("\(pr.a.s.name) grid top=\(top) bot=\(bot) lines=\(ls.map { Int($0) }) shared=\(pr.shared != nil) umax=\(Int(umax))")
            if ls.count >= 2 {
                var out: [HwStatus] = []
                let w0 = ls[1] - ls[0]
                for i in 0..<(ls.count - 1) {
                    let ua = ls[i], ub = ls[i + 1], cw = ub - ua
                    if cw > 1.8 * w0 || cw < 0.5 * w0 || cw > 6 * p || ub > umax + 0.25 * cw { break }
                    if let tb = snap(band, ua, ub, top, bot) { top = tb.0; bot = tb.1 }
                    let cell = cellInk(band, ua, ub, top, bot)
                    let inCell = marks.filter { $0.0 >= ua - 0.15 * cw && $0.0 <= ub + 0.15 * cw && $0.1 >= top - 0.2 * hh && $0.1 <= bot + 0.2 * hh }.map { $0.2 }
                    let whole = cell.present ? wholeMark(band, ua, ub, top, bot) : cell
                    out.append(decide(cell, inCell, whole))
                    debug?("   cell \(i) [\(Int(ua)),\(Int(ub))] n=\(cell.count) -> \(out.last!.rawValue)")
                }
                return out
            }
        }
        // 没有表格线：沿行找一块块笔迹
        let vc = 0.0
        let half = 0.38 * p
        let vs = Int(vc - half), ve = Int(vc + half)
        let start = Int(0.12 * mh), end = Int(min(umax, 25 * p))
        if end <= start { return nil }
        var col = [Int](repeating: 0, count: end - start + 1)
        for u in start...end {
            var c = 0
            for v in vs...ve where band.at(Double(u), Double(v)) { c += 1 }
            col[u - start] = Double(c) >= 0.85 * Double(ve - vs + 1) ? 0 : c
        }
        var blobs: [(Int, Int)] = []
        var bs = -1, be = -1
        for u in start...end where col[u - start] > 0 {
            if bs < 0 || Double(u - be) > 0.4 * mh { if bs >= 0 { blobs.append((bs, be)) }; bs = u }
            be = u
        }
        if bs >= 0 { blobs.append((bs, be)) }
        var out: [HwStatus] = []
        for (s, e) in blobs {
            if Double(e - s) < 0.2 * mh { continue }
            // 这一块笔迹上下的范围：取离这一行中线最近的一段
            let r = Int(0.65 * p)
            let prof: [Int] = (0...(2 * r)).map { k in (s...e).filter { band.at(Double($0), vc + Double(k - r)) }.count }
            var seg: (Int, Int)? = nil, segD = Int.max
            var k = 0
            while k <= 2 * r {
                if prof[k] == 0 { k += 1; continue }
                var j = k, gap = 0
                while j + 1 <= 2 * r && (prof[j + 1] > 0 || gap < 2) { if prof[j + 1] > 0 { gap = 0 } else { gap += 1 }; j += 1 }
                while prof[j] == 0 { j -= 1 }
                let d = (k - r <= 0 && j - r >= 0) ? 0 : min(abs(k - r), abs(j - r))
                if d < segD { segD = d; seg = (k, j) }
                k = j + 1
            }
            guard let sg = seg else { continue }
            let sa = sg.0, sb = sg.1
            if abs(Double(sa + sb) / 2 - Double(r)) > 0.25 * p { continue }
            let cell = cellInk(band, Double(s) - 1, Double(e) + 1, vc + Double(sa - r) - 1, vc + Double(sb - r) + 1, margin: false)
            if cell.count < 6 { continue }
            let inCell = marks.filter { $0.0 >= Double(s) - 0.3 * mh && $0.0 <= Double(e) + 0.3 * mh && abs($0.1 - vc) <= p * 0.6 }.map { $0.2 }
            out.append(decide(cell, inCell))
        }
        if out.isEmpty && !marks.contains(where: { $0.0 > 0 && $0.0 < umax && abs($0.1 - vc) < 0.5 * p }) { return [] }
        return out.isEmpty ? nil : out
    }

    /// 在格子 [ua,ub] 里找离 top / bot 最近的横线
    private static func snap(_ band: Band, _ ua: Double, _ ub: Double, _ top: Double, _ bot: Double) -> (Double, Double)? {
        let hh = bot - top, r = Int(0.3 * hh)
        let w = Int(ub - ua - 4); if w < 4 { return nil }
        func find(_ c: Double) -> Double? {
            var bv = Double.nan, bc = 0
            for d in -r...r {
                var n = 0
                for i in 0..<w { let u = ua + 2 + Double(i), v = c + Double(d); if band.at(u, v - 1) || band.at(u, v) || band.at(u, v + 1) { n += 1 } }
                if n > bc || (n == bc && abs(Double(d)) < abs(bv - c)) { bc = n; bv = c + Double(d) }
            }
            return Double(bc) >= 0.75 * Double(w) ? bv : nil
        }
        let t = find(top), b = find(bot)
        if let t, let b, b - t > 0.6 * hh, b - t < 1.4 * hh { return (t, b) }
        if let t { return (t, t + hh) }
        if let b { return (b - hh, b) }
        return nil
    }

    struct Cell {
        let w: Int, h: Int, px: [Bool], count: Int, bx0: Int, by0: Int, bx1: Int, by1: Int
        var present: Bool { count >= max(8, Int(0.03 * Double(w * h))) && (Double(bx1 - bx0 + 1) >= 0.3 * Double(w) || Double(by1 - by0 + 1) >= 0.3 * Double(h)) }
        func on(_ x: Int, _ y: Int) -> Bool { x >= 0 && x < w && y >= 0 && y < h && px[y * w + x] }
        static func of(_ w: Int, _ h: Int, _ px: [Bool]) -> Cell {
            var n = 0, x0 = w, y0 = h, x1 = -1, y1 = -1
            for y in 0..<h { for x in 0..<w where px[y * w + x] { n += 1; x0 = min(x0, x); y0 = min(y0, y); x1 = max(x1, x); y1 = max(y1, y) } }
            return Cell(w: w, h: h, px: px, count: n, bx0: x0, by0: y0, bx1: x1, by1: y1)
        }
    }

    /// 取格子内部的笔迹（避开格子线；残留的整行 / 整列、斜穿过的一段线去掉）
    private static func cellInk(_ band: Band, _ ua: Double, _ ub: Double, _ top: Double, _ bot: Double, margin: Bool = true) -> Cell {
        let mx = margin ? max(2, 0.12 * (ub - ua)) : 0, my = margin ? max(2, 0.12 * (bot - top)) : 0
        let w = max(1, Int(ub - ua - 2 * mx)), h = max(1, Int(bot - top - 2 * my))
        var px = [Bool](repeating: false, count: w * h)
        for y in 0..<h { for x in 0..<w { px[y * w + x] = band.at(ua + mx + Double(x), top + my + Double(y)) } }
        for y in 0..<h where w >= 6 && Double((0..<w).filter { px[y * w + $0] }.count) >= 0.85 * Double(w) { for x in 0..<w { px[y * w + x] = false } }
        for x in 0..<w where h >= 6 && Double((0..<h).filter { px[$0 * w + x] }.count) >= 0.85 * Double(h) { for y in 0..<h { px[y * w + x] = false } }
        var seen = [Bool](repeating: false, count: w * h)
        for st in 0..<(w * h) where px[st] && !seen[st] {
            var stack = [st]; seen[st] = true
            var comp: [Int] = []
            var cx0 = w, cy0 = h, cx1 = -1, cy1 = -1
            while let q = stack.popLast() {
                comp.append(q)
                let qx = q % w, qy = q / w
                cx0 = min(cx0, qx); cx1 = max(cx1, qx); cy0 = min(cy0, qy); cy1 = max(cy1, qy)
                for dy in -1...1 { for dx in -1...1 {
                    let nx = qx + dx, ny = qy + dy
                    if nx >= 0 && nx < w && ny >= 0 && ny < h { let r = ny * w + nx; if px[r] && !seen[r] { seen[r] = true; stack.append(r) } }
                } }
            }
            let cw = Double(cx1 - cx0 + 1), ch = Double(cy1 - cy0 + 1)
            if (cw >= 0.85 * Double(w) && ch <= 0.4 * Double(h)) || (ch >= 0.85 * Double(h) && cw <= 0.4 * Double(w)) { for q in comp { px[q] = false } }
        }
        return Cell.of(w, h, px)
    }

    /// 整个标记（判断形状用）：格子往外扩一圈，擦掉格子线（笔画穿过线的地方接上），只留和格子内部连着的笔迹
    private static func wholeMark(_ band: Band, _ ua: Double, _ ub: Double, _ top: Double, _ bot: Double) -> Cell {
        let cw = ub - ua, hh = bot - top
        // 左边是姓名格（字会连进来），少扩一点；勾叉多半往右上出格
        let l = 0.2 * cw, r = 0.45 * cw, t = 0.3 * hh, b = 0.25 * hh
        let u0 = ua - l, v0 = top - t
        let w = max(4, Int(cw + l + r)), h = max(4, Int(hh + t + b))
        var px = [Bool](repeating: false, count: w * h)
        for y in 0..<h { for x in 0..<w { px[y * w + x] = band.at(u0 + Double(x), v0 + Double(y)) } }
        func on(_ x: Int, _ y: Int) -> Bool { x >= 0 && x < w && y >= 0 && y < h && px[y * w + x] }
        let vline = (0..<w).map { x in Double((0..<h).filter { y in on(x - 1, y) || on(x, y) || on(x + 1, y) }.count) >= 0.75 * Double(h) }
        let hline = (0..<h).map { y in Double((0..<w).filter { x in on(x, y - 1) || on(x, y) || on(x, y + 1) }.count) >= 0.75 * Double(w) }
        var keep = px
        for x in 0..<w where vline[x] { for y in 0..<h { keep[y * w + x] = false } }
        for y in 0..<h where hline[y] { for x in 0..<w { keep[y * w + x] = false } }
        func k(_ x: Int, _ y: Int) -> Bool { x >= 0 && x < w && y >= 0 && y < h && keep[y * w + x] }
        var x = 0
        while x < w {
            if !vline[x] { x += 1; continue }
            var e = x; while e + 1 < w && vline[e + 1] { e += 1 }
            for y in 0..<h where (k(x - 1, y) || k(x - 2, y)) && (k(e + 1, y) || k(e + 2, y)) { for i in x...e { keep[y * w + i] = true } }
            x = e + 1
        }
        var y = 0
        while y < h {
            if !hline[y] { y += 1; continue }
            var e = y; while e + 1 < h && hline[e + 1] { e += 1 }
            for xx in 0..<w where (k(xx, y - 1) || k(xx, y - 2)) && (k(xx, e + 1) || k(xx, e + 2)) { for i in y...e { keep[i * w + xx] = true } }
            y = e + 1
        }
        let ix0 = Int(l + 0.15 * cw), ix1 = Int(l + 0.85 * cw), iy0 = Int(t + 0.15 * hh), iy1 = Int(t + 0.85 * hh)
        var out = [Bool](repeating: false, count: w * h)
        var stack: [Int] = []
        if iy0 <= iy1 && ix0 <= ix1 { for yy in iy0...iy1 { for xx in ix0...ix1 where k(xx, yy) && !out[yy * w + xx] { out[yy * w + xx] = true; stack.append(yy * w + xx) } } }
        while let q = stack.popLast() {
            let qx = q % w, qy = q / w
            for dy in -1...1 { for dx in -1...1 { let nx = qx + dx, ny = qy + dy; if k(nx, ny) && !out[ny * w + nx] { out[ny * w + nx] = true; stack.append(ny * w + nx) } } }
        }
        return Cell.of(w, h, out)
    }

    private static func decide(_ c: Cell, _ marks: [Mark], _ whole: Cell? = nil) -> HwStatus {
        if c.present { return marks.first(where: \.strong)?.st ?? shape(whole ?? c) }
        return marks.first?.st ?? .NONE
    }

    /// 笔迹形状：中间空、四周都围起来 → 圈（请假）；两条笔画交叉、上下都分两条腿 → 叉（未交）；其余 → 勾（已交）
    private static func shape(_ c: Cell) -> HwStatus {
        let bw = c.bx1 - c.bx0 + 1, bh = c.by1 - c.by0 + 1
        let cx = (c.bx0 + c.bx1) / 2, cy = (c.by0 + c.by1) / 2
        let rr = max(1, Int(0.12 * Double(min(bw, bh))))
        var centre = 0
        for y in (cy - rr)...(cy + rr) { for x in (cx - rr)...(cx + rr) where c.on(x, y) { centre += 1 } }
        if centre == 0 && bw >= 5 && bh >= 5 {
            var hits = 0
            for k in 0..<16 {
                let ang = Double(k) * Double.pi / 8, dx = cos(ang), dy = sin(ang)
                var t = 1.0
                while true {
                    let x = Int(Double(cx) + dx * t), y = Int(Double(cy) + dy * t)
                    if x < c.bx0 - 1 || x > c.bx1 + 1 || y < c.by0 - 1 || y > c.by1 + 1 { break }
                    if c.on(x, y) { hits += 1; break }
                    t += 1
                }
            }
            // 圈是封闭的（手画的接口处最多漏一条）；V 形的勾上面是敞开的
            if hits >= 15 { return .LEAVE }
        }
        func legs(_ f0: Double, _ f1: Double) -> Bool {
            var two = 0, rows = 0
            for y in Int(Double(c.by0) + Double(bh) * f0)...Int(Double(c.by0) + Double(bh) * f1) {
                rows += 1
                var first = -1, lastEnd = -1, gap = 0
                var x = c.bx0
                while x <= c.bx1 {
                    if c.on(x, y) {
                        let s0 = x
                        while x <= c.bx1 && c.on(x, y) { x += 1 }
                        if first < 0 { first = x - 1 } else { gap = max(gap, s0 - lastEnd) }
                        lastEnd = x - 1
                    } else { x += 1 }
                }
                if Double(gap) >= max(3, 0.25 * Double(bw)) { two += 1 }
            }
            return rows > 0 && two * 2 > rows
        }
        var mid = 0
        for x in (c.bx0 + bw / 3)..<(c.bx0 + 2 * bw / 3) { for y in (c.by0 + bh / 3)..<(c.by0 + 2 * bh / 3) where c.on(x, y) { mid += 1 } }
        func diag(_ x0: Int, _ y0: Int, _ x1: Int, _ y1: Int) -> Double {
            let rad = max(2, Int(0.15 * Double(min(bw, bh))))
            var hit = 0
            for i in 0...20 {
                let x = x0 + (x1 - x0) * i / 20, y = y0 + (y1 - y0) * i / 20
                var f = false
                outer: for dy in -rad...rad { for dx in -rad...rad where c.on(x + dx, y + dy) { f = true; break outer } }
                if f { hit += 1 }
            }
            return Double(hit) / 21
        }
        let d = min(diag(c.bx0, c.by0, c.bx1, c.by1), diag(c.bx1, c.by0, c.bx0, c.by1))
        if mid >= 2 && bw < 3 * bh && bh < 3 * bw && legs(0.08, 0.28) && ((legs(0.72, 0.92) && d >= 0.75) || d >= 0.95) { return .MISSING }
        return .SUBMITTED
    }
}
