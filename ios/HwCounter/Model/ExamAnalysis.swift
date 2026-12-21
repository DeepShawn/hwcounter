import Foundation

/// 考试分析：与安卓、Windows（ExamAnalysis.kt）和网页（examanalysis.js）同一口径、同一组结论文字。
/// 百分比一律为 0–100；满分无效时得分率相关字段为 nil。
struct ExamAnalysis {
    static let eps = 1e-9
    static let steady = 3.0
    static let levels = ["优秀", "良好", "及格", "不及格"]
    static func levelOf(_ p: Double) -> Int { p >= 85 - eps ? 0 : p >= 75 - eps ? 1 : p >= 60 - eps ? 2 : 3 }
    static let bandLabels = ["优秀", "良好", "及格", "不及格", "低分"]
    static func bandOf(_ p: Double) -> Int { p >= 85 - eps ? 0 : p >= 75 - eps ? 1 : p >= 60 - eps ? 2 : p >= 40 - eps ? 3 : 4 }
    static let lineMarks = [100, 90, 85, 80, 75, 70, 60, 50, 40]
    static let shiftLabels = ["↓15 以上", "↓8–15", "↓3–8", "±3 以内", "↑3–8", "↑8–15", "↑15 以上"]
    static func shiftOf(_ d: Double) -> Int {
        if d <= -15 + eps { return 0 }; if d <= -8 + eps { return 1 }; if d <= -steady + eps { return 2 }; if d < steady - eps { return 3 }
        if d < 8 - eps { return 4 }; if d < 15 - eps { return 5 }; return 6
    }

    enum Tone: String { case good = "GOOD", info = "INFO", warn = "WARN" }
    struct Finding { let tone: Tone; let text: String }
    struct Participation: Equatable { let roster, scored, absent, missing, invalid, outside, conflicts: Int }
    struct Summary {
        let count: Int
        let avg, pct, median, q1, q3, min, max, std, cv, skew, top27, bottom27: Double?
        let passRate, goodRate, excellentRate, lowRate: Double?
        let fullMarks: Int?
        var range: Double? { if let max, let min { return max - min }; return nil }
        var iqr: Double? { if let q3, let q1 { return q3 - q1 }; return nil }
        var difficulty: Double? { pct.map { $0 / 100 } }
        var discrimination: Double? { if let top27, let bottom27 { return (top27 - bottom27) / 100 }; return nil }
        var difficultyText: String? { difficulty.map { p in let x = p + ExamAnalysis.eps; return x >= 0.85 ? "偏易" : x >= 0.7 ? "适中" : x >= 0.55 ? "偏难" : "很难" } }
        var discriminationText: String? { discrimination.map { d in let x = d + ExamAnalysis.eps; return x >= 0.4 ? "很好" : x >= 0.3 ? "良好" : x >= 0.2 ? "一般" : "偏低" } }
        var shapeText: String? { skew.map { $0 <= -0.5 ? "高分扎堆，少数低分拖尾" : $0 >= 0.5 ? "低分扎堆，少数高分拉开" : "大致对称" } }
    }
    struct Band { let label: String; let lo: Double; let hi: Double?; let count: Int; let rate: Double? }
    struct Bin { let lo, hi: Int; let rawLo, rawHi: Double; let count: Int; var label: String { "\(lo)–\(hi)%" } }
    /// 得分率达到 pct%（含）的人数
    struct Line { let pct: Int; let count: Int; let rate: Double? }
    struct Tier { let label: String; let count: Int; let avgPct, minPct, maxPct: Double? }
    struct GroupStat {
        let name: String; let members, scored: Int
        let avg, pct, diff, passRate, excellentRate, minPct, maxPct: Double?
        let best: Student?
        /// 各档人数，顺序同 bandLabels；满分无效时为空
        let bands: [Int]
    }
    struct Move {
        let student: Student; let before, now: Double; let oldRank, newRank: Int?
        var change: Double { now - before }
        var rankMove: Int? { if let oldRank, let newRank { return oldRank - newRank }; return nil }
    }
    struct Compare {
        let exam: Exam; let moves: [Move]; let prevPct: Double?
        let nowAvg, beforeAvg, change, passNow, passBefore: Double?
        let up, flat, down: Int
        let risers, fallers: [Move]
        let matrix: [[Int]]
        let levelUp, levelDown, levelSame: Int
        let toPass, toFail: [Student]
        let stability: Double?
        /// 变化分布，顺序同 shiftLabels
        let shifts: [Int]
    }
    struct TrendPoint { let exam: Exam; let pct, passRate, excellentRate: Double; let count: Int; let current: Bool }
    struct HwPoint { let student: Student; let rate, pct: Double }
    struct HwBucket { let label: String; let count: Int; let avgPct: Double? }
    /// slope、intercept：本场得分率 ≈ intercept + slope × 作业完成率
    struct Homework { let assignments: Int; let points: [HwPoint]; let r: Double?; let buckets: [HwBucket]; let slope, intercept: Double? }
    struct FormItem { let student: Student; let delta: Double; let history: Int }
    struct Form { let counted: Int; let above, below: [FormItem] }
    struct Row {
        let student: Student; let group: String; let mark: String; let rank: Int?
        let score, pct, z, beat, vsAvg, prevPct, change: Double?
        let rankMove: Int?
        let selfDelta, hwRate, points: Double?
    }
    enum WatchKind: String, CaseIterable {
        case LOW, FAIL, NEAR_PASS, NEAR_EXCELLENT, DROP, BELOW_SELF, ABSENT, MISSING, INVALID
        var label: String {
            switch self {
            case .LOW: return "低分（<40%）"; case .FAIL: return "不及格（40–55%）"; case .NEAR_PASS: return "临界及格（55–60%）"
            case .NEAR_EXCELLENT: return "临界优秀（80–85%）"; case .DROP: return "较上次退步 ≥10 个百分点"; case .BELOW_SELF: return "低于自身水平 ≥8 个百分点"
            case .ABSENT: return "缺考"; case .MISSING: return "未录入"; case .INVALID: return "成绩异常"
            }
        }
        var advice: String {
            switch self {
            case .LOW: return "单独核对基础题失分，安排分步练习"; case .FAIL: return "归类错题，复测基础题"
            case .NEAR_PASS: return "选几道可追回分数的题订正后复测"; case .NEAR_EXCELLENT: return "查漏补缺，冲击优秀"
            case .DROP: return "了解原因，对比两次失分点"; case .BELOW_SELF: return "关注状态，个别谈话"
            case .ABSENT: return "确认缺考原因与补考安排"; case .MISSING: return "补录成绩"; case .INVALID: return "对照原卷核对登记"
            }
        }
    }
    struct Watch { let student: Student; let kind: WatchKind; let note: String }

    let className: String
    let exam: Exam
    let full: Double?
    let participation: Participation
    let summary: Summary
    let bands: [Band]
    let bins: [Bin]
    let bonus: Int
    let lines: [Line]
    let tiers: [Tier]
    let groups: [GroupStat]
    let genders: [GroupStat]
    let compare: Compare?
    let compareNote: String
    let trend: [TrendPoint]
    let homework: Homework?
    let form: Form?
    let students: [Row]
    let watch: [Watch]
    var findings: [Finding] = []

    func watchOf(_ k: WatchKind) -> [Watch] { watch.filter { $0.kind == k } }
    var subtitle: String { [className, exam.title, exam.subject, examDay(exam.date)].filter { !$0.isEmpty }.joined(separator: " · ") }
    var fileStem: String {
        let s = "\(className.prefix(16))_\(exam.title.prefix(28))_考试分析_\(examDay(exam.date))"
        return String(s.map { "\\/:*?\"<>|\n\r".contains($0) ? "_" : $0 })
    }

    // —— 格式 ——
    static func num(_ x: Double?) -> String {
        guard let x, x.isFinite else { return "—" }
        var s = String(format: "%.2f", x + 0)
        while s.contains(".") && (s.hasSuffix("0") || s.hasSuffix(".")) { s.removeLast() }
        return s == "-0" ? "0" : s
    }
    static func pct(_ x: Double?) -> String { guard let x, x.isFinite else { return "—" }; return "\(Int(x.rounded()))%" }
    static func pts(_ x: Double?) -> String { guard let x, x.isFinite else { return "—" }; let r = Int(x.rounded()); return r > 0 ? "+\(r)" : "\(r)" }
    static func coef(_ x: Double?) -> String { guard let x, x.isFinite else { return "—" }; return String(format: "%.2f", x) }
    static func names(_ list: [Student], limit: Int = 6) -> String {
        list.prefix(limit).map(\.name).joined(separator: "、") + (list.count > limit ? " 等 \(list.count) 人" : "")
    }
}

func examDay(_ t: Int64) -> String {
    let f = DateFormatter()
    f.locale = Locale(identifier: "zh_CN")
    f.dateFormat = "yyyy年M月d日"
    return f.string(from: Date(timeIntervalSince1970: Double(t) / 1000))
}

/// 按当前名单清洗后的一场考试：缺考优先，没有成绩为未录入，负数或非数值为成绩异常
struct ExamSample {
    let exam: Exam
    let full: Double?
    let values: [Double]
    let ranks: [String: Int]
    let marks: [String: String]
    var scores: [String: Double] { exam.scores }
    var avg: Double? { values.isEmpty ? nil : values.reduce(0, +) / Double(values.count) }
    var avgPct: Double? { pct(avg) }

    init(_ original: Exam, _ students: [Student]) {
        let absent = Set(original.absent)
        var clean = original
        clean.scores = [:]
        clean.absent = []
        var status = [String: String]()
        for s in students {
            if absent.contains(s.id) { status[s.id] = "缺考"; clean.absent.append(s.id) }
            else if let score = original.scores[s.id] {
                if score.isFinite && score >= 0 { status[s.id] = "已录入"; clean.scores[s.id] = score }
                else { status[s.id] = "成绩异常" }
            } else { status[s.id] = "未录入" }
        }
        var rank = 0
        var result = [String: Int]()
        let sorted = clean.scores.sorted { $0.value > $1.value }
        for (i, entry) in sorted.enumerated() {
            if i == 0 || abs(entry.value - sorted[i - 1].value) >= 1e-9 { rank = i + 1 }
            result[entry.key] = rank
        }
        exam = clean
        marks = status
        ranks = result
        values = clean.scores.values.sorted()
        full = clean.fullScore.isFinite && clean.fullScore > 0 ? clean.fullScore : nil
    }
    func pct(_ n: Double?) -> Double? {
        guard let n, let full else { return nil }
        return n / full * 100
    }
}

private func mean(_ v: [Double]) -> Double? { v.isEmpty ? nil : v.reduce(0, +) / Double(v.count) }
private func rate(_ n: Int, _ total: Int) -> Double? { total > 0 ? Double(n) / Double(total) * 100 : nil }
private func quantile(_ v: [Double], _ p: Double) -> Double? {
    guard !v.isEmpty else { return nil }
    let pos = Double(v.count - 1) * p, lo = Int(pos.rounded(.down)), hi = Int(pos.rounded(.up))
    return v[lo] + (v[hi] - v[lo]) * (pos - Double(lo))
}
/// 皮尔逊相关系数（至少 4 对）
func examPearson(_ xs: [Double], _ ys: [Double]) -> Double? {
    let n = min(xs.count, ys.count)
    guard n >= 4 else { return nil }
    let mx = xs.prefix(n).reduce(0, +) / Double(n), my = ys.prefix(n).reduce(0, +) / Double(n)
    var sxy = 0.0, sxx = 0.0, syy = 0.0
    for i in 0..<n { let dx = xs[i] - mx, dy = ys[i] - my; sxy += dx * dy; sxx += dx * dx; syy += dy * dy }
    return sxx == 0 || syy == 0 ? nil : sxy / (sxx * syy).squareRoot()
}

extension SchoolClass {
    func examAnalysis(_ exam: Exam, _ rules: ExamRules) -> ExamAnalysis {
        let eps = ExamAnalysis.eps
        let roster = students.sorted { compareStudentNumbers($0.no, $1.no) < 0 }
        let cur = ExamSample(exam, roster)
        let full = cur.full, v = cur.values, n = v.count, avg = cur.avg, avgPct = cur.avgPct
        func groupOf(_ s: Student) -> String { let g = s.group.trimmingCharacters(in: .whitespaces); return g.isEmpty ? "未分组" : g }
        func countMark(_ m: String) -> Int { cur.marks.values.filter { $0 == m }.count }
        let rosterIds = Set(roster.map(\.id))
        let participation = ExamAnalysis.Participation(
            roster: roster.count, scored: n, absent: countMark("缺考"), missing: countMark("未录入"), invalid: countMark("成绩异常"),
            outside: Set(exam.scores.keys).union(exam.absent).subtracting(rosterIds).count,
            conflicts: cur.exam.absent.filter { exam.scores[$0] != nil }.count)

        // —— 整体与形态 ——
        let std = avg.map { m in (v.reduce(0.0) { $0 + ($1 - m) * ($1 - m) } / Double(n)).squareRoot() }
        var skew: Double? = nil
        if n >= 3, let std, let avg, std > eps { skew = v.reduce(0.0) { let d = ($1 - avg) / std; return $0 + d * d * d } / Double(n) }
        let tail = max(1, Int((Double(n) * 0.27).rounded()))
        func above(_ p: Double) -> Double? { full.flatMap { f in rate(v.filter { $0 >= f * p / 100 - eps }.count, n) } }
        let summary = ExamAnalysis.Summary(
            count: n, avg: avg, pct: avgPct, median: quantile(v, 0.5), q1: quantile(v, 0.25), q3: quantile(v, 0.75),
            min: v.first, max: v.last, std: std, cv: (std != nil && (avg ?? 0) > eps) ? std! / avg! * 100 : nil, skew: skew,
            top27: n >= 4 ? cur.pct(mean(Array(v.suffix(tail)))) : nil, bottom27: n >= 4 ? cur.pct(mean(Array(v.prefix(tail)))) : nil,
            passRate: above(60), goodRate: above(75), excellentRate: above(85),
            lowRate: full.flatMap { f in rate(v.filter { $0 < f * 0.4 - eps }.count, n) }, fullMarks: full.map { f in v.filter { $0 >= f - eps }.count })
        let pcts = v.compactMap { cur.pct($0) }
        var bands = [ExamAnalysis.Band]()
        var bins = [ExamAnalysis.Bin]()
        var bonus = 0
        if let full {
            let defs: [(String, Double, Double?)] = [("优秀", 85, nil), ("良好", 75, 85), ("及格", 60, 75), ("不及格", 40, 60), ("低分", 0, 40)]
            bands = defs.map { d in
                let k = pcts.filter { p in (d.1 == 0 || p >= d.1 - eps) && (d.2 == nil || p < d.2! - eps) }.count
                return ExamAnalysis.Band(label: d.0, lo: d.1, hi: d.2, count: k, rate: rate(k, n))
            }
            bins = (0..<10).map { i in
                let lo = full * Double(i) / 10, hi = full * Double(i + 1) / 10
                return ExamAnalysis.Bin(lo: i * 10, hi: (i + 1) * 10, rawLo: lo, rawHi: hi,
                                        count: v.filter { $0 >= lo - eps && ($0 < hi - eps || (i == 9 && $0 <= hi + eps)) }.count)
            }
            bonus = v.filter { $0 > full + eps }.count
        }
        let lines = (full == nil || n == 0) ? [] : ExamAnalysis.lineMarks.map { l -> ExamAnalysis.Line in
            let k = pcts.filter { $0 >= Double(l) - eps }.count
            return ExamAnalysis.Line(pct: l, count: k, rate: rate(k, n))
        }

        // —— 小组与性别 ——
        func stat(_ name: String, _ members: [Student]) -> ExamAnalysis.GroupStat {
            let got = members.filter { cur.scores[$0.id] != nil }
            let ps = got.compactMap { cur.pct(cur.scores[$0.id]) }
            let m = mean(got.compactMap { cur.scores[$0.id] }), p = cur.pct(m)
            return ExamAnalysis.GroupStat(
                name: name, members: members.count, scored: got.count, avg: m, pct: p, diff: (p != nil && avgPct != nil) ? p! - avgPct! : nil,
                passRate: full == nil ? nil : rate(ps.filter { $0 >= 60 - eps }.count, ps.count),
                excellentRate: full == nil ? nil : rate(ps.filter { $0 >= 85 - eps }.count, ps.count),
                minPct: ps.min(), maxPct: ps.max(), best: got.max { (cur.scores[$0.id] ?? 0) < (cur.scores[$1.id] ?? 0) },
                bands: full == nil ? [] : ps.reduce(into: [0, 0, 0, 0, 0]) { $0[ExamAnalysis.bandOf($1)] += 1 })
        }
        func grouped(_ key: (Student) -> String) -> [(String, [Student])] {
            var order = [String](), map = [String: [Student]]()
            for s in roster { let k = key(s); if map[k] == nil { order.append(k) }; map[k, default: []].append(s) }
            return order.map { ($0, map[$0]!) }
        }
        let groups = grouped(groupOf).map { stat($0.0, $0.1) }
            .sorted { ($0.pct ?? -.infinity, $1.name) > ($1.pct ?? -.infinity, $0.name) }
        var genders = grouped { String($0.gender.trimmingCharacters(in: .whitespaces).prefix(1)) }
            .filter { $0.0 == "男" || $0.0 == "女" }.map { stat("\($0.0)生", $0.1) }.filter { $0.scored > 0 }.sorted { $0.name < $1.name }
        if genders.count != 2 { genders = [] }

        // —— 同科对比 ——
        let subject = exam.subject.trimmingCharacters(in: .whitespaces)
        let same = subject.isEmpty ? [] : analysisExams.filter { $0.id != exam.id && $0.subject.trimmingCharacters(in: .whitespaces) == subject }
        let prior = same.filter { $0.date < exam.date }.max { $0.date < $1.date }
        let prev = prior.map { ExamSample($0, roster) }
        let ordered = roster.enumerated().sorted { a, b in
            let ra = cur.ranks[a.element.id] ?? Int.max, rb = cur.ranks[b.element.id] ?? Int.max
            return ra != rb ? ra < rb : a.offset < b.offset
        }.map(\.element)
        var tiers = [ExamAnalysis.Tier]()
        if n >= 3 {
            let byRank: [Double?] = ordered.compactMap { s -> Double?? in cur.scores[s.id].map { cur.pct($0) } }
            let k = Int((Double(n) / 3).rounded())
            let parts: [(String, [Double?])] = [("前 1/3", Array(byRank.prefix(k))), ("中间 1/3", Array(byRank[k..<(n - k)])), ("后 1/3", Array(byRank.suffix(k)))]
            tiers = parts.map { part -> ExamAnalysis.Tier in
                let ps = part.1.compactMap { $0 }
                return ExamAnalysis.Tier(label: part.0, count: part.1.count, avgPct: mean(ps), minPct: ps.min(), maxPct: ps.max())
            }
        }
        var compare: ExamAnalysis.Compare? = nil
        if let prev, let prior {
            let moves = ordered.compactMap { s -> ExamAnalysis.Move? in
                guard let b = prev.pct(prev.scores[s.id]), let a = cur.pct(cur.scores[s.id]) else { return nil }
                return ExamAnalysis.Move(student: s, before: b, now: a, oldRank: prev.ranks[s.id], newRank: cur.ranks[s.id])
            }
            var matrix = Array(repeating: Array(repeating: 0, count: 4), count: 4)
            for m in moves { matrix[ExamAnalysis.levelOf(m.before)][ExamAnalysis.levelOf(m.now)] += 1 }
            let k = moves.count, st = ExamAnalysis.steady
            compare = ExamAnalysis.Compare(
                exam: prior, moves: moves, prevPct: prev.avgPct,
                nowAvg: mean(moves.map(\.now)), beforeAvg: mean(moves.map(\.before)), change: mean(moves.map(\.change)),
                passNow: rate(moves.filter { $0.now >= 60 - eps }.count, k), passBefore: rate(moves.filter { $0.before >= 60 - eps }.count, k),
                up: moves.filter { $0.change >= st - eps }.count, flat: moves.filter { abs($0.change) < st - eps }.count,
                down: moves.filter { $0.change <= -st + eps }.count,
                risers: Array(moves.filter { $0.change >= st - eps }.sorted { $0.change > $1.change }.prefix(5)),
                fallers: Array(moves.filter { $0.change <= -st + eps }.sorted { $0.change < $1.change }.prefix(5)),
                matrix: matrix,
                levelUp: moves.filter { ExamAnalysis.levelOf($0.now) < ExamAnalysis.levelOf($0.before) }.count,
                levelDown: moves.filter { ExamAnalysis.levelOf($0.now) > ExamAnalysis.levelOf($0.before) }.count,
                levelSame: moves.filter { ExamAnalysis.levelOf($0.now) == ExamAnalysis.levelOf($0.before) }.count,
                toPass: moves.filter { $0.before < 60 - eps && $0.now >= 60 - eps }.map(\.student),
                toFail: moves.filter { $0.before >= 60 - eps && $0.now < 60 - eps }.map(\.student),
                stability: examPearson(moves.map(\.before), moves.map(\.now)),
                shifts: moves.reduce(into: [0, 0, 0, 0, 0, 0, 0]) { $0[ExamAnalysis.shiftOf($1.change)] += 1 })
        }
        let compareNote = subject.isEmpty ? "本场未设置科目，无法与其他考试对比" : prev == nil ? "没有更早且计入分析的同科考试"
            : (compare?.moves.isEmpty ?? true) ? "两场都有有效成绩的同学为 0 人" : ""

        // —— 历次走势 ——
        var trend = [ExamAnalysis.TrendPoint]()
        if !subject.isEmpty {
            let list = (same.filter { $0.date <= exam.date } + [exam]).enumerated().sorted { a, b in
                if a.element.date != b.element.date { return a.element.date < b.element.date }
                let ca = a.element.id == exam.id ? 1 : 0, cb = b.element.id == exam.id ? 1 : 0
                return ca != cb ? ca < cb : a.offset < b.offset
            }.map(\.element).suffix(12)
            trend = list.compactMap { x in
                let s = x.id == exam.id ? cur : ExamSample(x, roster)
                guard let p = s.avgPct else { return nil }
                return ExamAnalysis.TrendPoint(exam: x, pct: p, passRate: rate(s.values.filter { (s.pct($0) ?? 0) >= 60 - eps }.count, s.values.count) ?? 0,
                                               excellentRate: rate(s.values.filter { (s.pct($0) ?? 0) >= 85 - eps }.count, s.values.count) ?? 0,
                                               count: s.values.count, current: x.id == exam.id)
            }
            if trend.count < 2 { trend = [] }
        }

        // —— 个人发挥 ——
        let history = same.filter { $0.date < exam.date }.sorted { $0.date < $1.date }.map { ExamSample($0, roster) }.filter { $0.avgPct != nil }
        var selfDelta = [String: (Double, Int)]()
        if let avgPct {
            for s in roster {
                guard let now = cur.pct(cur.scores[s.id]) else { continue }
                let past = Array(history.compactMap { h in h.pct(h.scores[s.id]).map { $0 - h.avgPct! } }.suffix(5))
                if past.count >= 2 { selfDelta[s.id] = (now - avgPct - mean(past)!, past.count) }
            }
        }
        var form: ExamAnalysis.Form? = nil
        let items = ordered.compactMap { s in selfDelta[s.id].map { ExamAnalysis.FormItem(student: s, delta: $0.0, history: $0.1) } }
        if !items.isEmpty {
            form = ExamAnalysis.Form(counted: items.count,
                                     above: Array(items.filter { $0.delta >= 8 - eps }.sorted { $0.delta > $1.delta }.prefix(6)),
                                     below: Array(items.filter { $0.delta <= -8 + eps }.sorted { $0.delta < $1.delta }.prefix(6)))
        }

        // —— 作业关联 ——
        let day: Int64 = 86_400_000
        let win = assignments.filter { $0.createdAt >= exam.date - 30 * day && $0.createdAt < exam.date + day }
        var hwRate = [String: Double]()
        for s in roster {
            let st = win.compactMap { $0.statuses[s.id] }.filter { $0 != "NONE" && $0 != "LEAVE" }
            if st.count >= 3 { hwRate[s.id] = Double(st.filter { ["SUBMITTED", "EXCELLENT", "LATE"].contains($0) }.count) / Double(st.count) * 100 }
        }
        var homework: ExamAnalysis.Homework? = nil
        let hp = ordered.compactMap { s -> ExamAnalysis.HwPoint? in
            guard let r = hwRate[s.id], let p = cur.pct(cur.scores[s.id]) else { return nil }
            return ExamAnalysis.HwPoint(student: s, rate: r, pct: p)
        }
        if hp.count >= 3 {
            func bucket(_ label: String, _ f: (Double) -> Bool) -> ExamAnalysis.HwBucket {
                let l = hp.filter { f($0.rate) }
                return ExamAnalysis.HwBucket(label: label, count: l.count, avgPct: mean(l.map(\.pct)))
            }
            let mx = mean(hp.map(\.rate))!, my = mean(hp.map(\.pct))!
            let sxx = hp.reduce(0.0) { $0 + ($1.rate - mx) * ($1.rate - mx) }
            let slope: Double? = sxx > eps ? hp.reduce(0.0) { $0 + ($1.rate - mx) * ($1.pct - my) } / sxx : nil
            homework = ExamAnalysis.Homework(assignments: win.count, points: hp, r: examPearson(hp.map(\.rate), hp.map(\.pct)), buckets: [
                bucket("≥90%") { $0 >= 90 - eps }, bucket("70–90%") { $0 >= 70 - eps && $0 < 90 - eps }, bucket("<70%") { $0 < 70 - eps },
            ], slope: slope, intercept: slope.map { my - $0 * mx })
        }

        // —— 明细与关注 ——
        let moveOf = Dictionary(uniqueKeysWithValues: (compare?.moves ?? []).map { ($0.student.id, $0) })
        let rows = ordered.map { s -> ExamAnalysis.Row in
            let score = cur.scores[s.id], p = cur.pct(score), mv = moveOf[s.id]
            var z: Double? = nil
            if let score, let avg, let std, std > eps { z = (score - avg) / std }
            let oldRank = prev?.ranks[s.id], newRank = cur.ranks[s.id]
            return ExamAnalysis.Row(
                student: s, group: groupOf(s), mark: cur.marks[s.id] ?? "未录入", rank: newRank, score: score, pct: p, z: z,
                beat: (score != nil && n > 1) ? Double(v.filter { $0 < score! - eps }.count) / Double(n - 1) * 100 : nil,
                vsAvg: (score != nil && avg != nil) ? score! - avg! : nil,
                prevPct: prev?.pct(prev?.scores[s.id]), change: mv?.change,
                rankMove: mv?.rankMove ?? ((oldRank != nil && newRank != nil) ? oldRank! - newRank! : nil),
                selfDelta: selfDelta[s.id]?.0, hwRate: hwRate[s.id], points: rules.delta(cur.exam, s.id))
        }
        let num = ExamAnalysis.num, pct = ExamAnalysis.pct
        var watch = [ExamAnalysis.Watch]()
        for r in rows {
            switch r.mark {
            case "缺考": watch.append(.init(student: r.student, kind: .ABSENT, note: "缺考"))
            case "未录入": watch.append(.init(student: r.student, kind: .MISSING, note: "未录入"))
            case "成绩异常": watch.append(.init(student: r.student, kind: .INVALID, note: "原始记录 \(num(exam.scores[r.student.id]))"))
            default:
                guard let p = r.pct, let full, let sc = r.score else { continue }
                if p < 40 - eps { watch.append(.init(student: r.student, kind: .LOW, note: "\(num(sc)) 分 · \(pct(p))")) }
                else if p < 55 - eps { watch.append(.init(student: r.student, kind: .FAIL, note: "\(num(sc)) 分 · 差 \(num(full * 0.6 - sc)) 分及格")) }
                else if p < 60 - eps { watch.append(.init(student: r.student, kind: .NEAR_PASS, note: "\(num(sc)) 分 · 差 \(num(full * 0.6 - sc)) 分及格")) }
                else if p >= 80 - eps && p < 85 - eps { watch.append(.init(student: r.student, kind: .NEAR_EXCELLENT, note: "\(num(sc)) 分 · 差 \(num(full * 0.85 - sc)) 分优秀")) }
            }
        }
        for r in rows.filter({ ($0.change ?? 0) <= -10 + eps }).sorted(by: { $0.change! < $1.change! }) {
            watch.append(.init(student: r.student, kind: .DROP, note: "\(pct(r.prevPct)) → \(pct(r.pct))"))
        }
        for r in rows.filter({ ($0.selfDelta ?? 0) <= -8 + eps }).sorted(by: { $0.selfDelta! < $1.selfDelta! }) {
            watch.append(.init(student: r.student, kind: .BELOW_SELF, note: "\(ExamAnalysis.pts(r.selfDelta)) 个百分点"))
        }

        var a = ExamAnalysis(className: name, exam: exam, full: full, participation: participation, summary: summary, bands: bands, bins: bins, bonus: bonus,
                             lines: lines, tiers: tiers, groups: groups, genders: genders, compare: compare, compareNote: compareNote, trend: trend, homework: homework, form: form,
                             students: rows, watch: watch)
        a.findings = a.makeFindings()
        return a
    }
}

extension ExamAnalysis {
    /// 主要发现：整体 → 试卷 → 形态 → 纵向 → 横向 → 作业 → 个人 → 临界 → 数据
    func makeFindings() -> [Finding] {
        var out = [Finding]()
        func add(_ t: Tone, _ s: String) { out.append(Finding(tone: t, text: s)) }
        let s = summary, num = ExamAnalysis.num, pct = ExamAnalysis.pct
        func ab(_ x: Double) -> Int { Int(abs(x).rounded()) }
        if full == nil { add(.warn, "满分设置无效，得分率、分数线和分布都无法计算，请先修改考试满分。") }
        if s.count == 0 { add(.warn, "还没有有效成绩，录入成绩后即可查看分析。") }
        else {
            add(.info, s.pct != nil ? "平均 \(num(s.avg)) 分（得分率 \(pct(s.pct))），中位数 \(num(s.median)) 分；及格率 \(pct(s.passRate))，优秀率 \(pct(s.excellentRate))。"
                : "平均 \(num(s.avg)) 分，中位数 \(num(s.median)) 分。")
            if s.count >= 4, s.difficulty != nil, s.discrimination != nil {
                add(.info, "试卷难度\(s.difficultyText!)（难度系数 \(ExamAnalysis.coef(s.difficulty))），区分度\(s.discriminationText!)（\(ExamAnalysis.coef(s.discrimination))）。")
            }
            if s.count >= 5, let k = s.skew {
                if k <= -0.5 { add(.info, "多数同学集中在高分段，少数低分拉低了平均分（平均分低于中位数）。") }
                else if k >= 0.5 { add(.warn, "多数同学集中在低分段，少数高分拉高了平均分（平均分高于中位数）。") }
            }
            if s.count >= 4, let full, let std = s.std {
                if std / full >= 0.18 { add(.warn, "分数很分散（标准差 \(num(std)) 分），两极分化明显，适合分层讲评。") }
                else if std / full < 0.08 { add(.info, "分数比较集中（标准差 \(num(std)) 分）。") }
            }
            if s.count >= 5, let b = bins.reversed().reduce(nil as Bin?, { m, x in (m == nil || x.count > m!.count) ? x : m }), b.count > 0 {
                add(.info, "成绩最集中在 \(b.label)（\(b.count) 人，占 \(pct(Double(b.count) * 100 / Double(s.count)))）。")
            }
            if s.count >= 6, tiers.count == 3, let top = tiers[0].avgPct, let bottom = tiers[2].avgPct {
                add(top - bottom >= 40 ? .warn : .info, "前 1/3 同学平均得分率 \(pct(top))，后 1/3 为 \(pct(bottom))，相差 \(ab(top - bottom)) 个百分点。")
            }
        }
        if let c = compare, !c.moves.isEmpty {
            let ch = c.change ?? 0
            let head = "与「\(c.exam.title)」相比，两场都有成绩的 \(c.moves.count) 人平均得分率"
            let tail = "（\(pct(c.beforeAvg)) → \(pct(c.nowAvg))）"
            if ch >= 2 { add(.good, "\(head)提高 \(ab(ch)) 个百分点\(tail)。") }
            else if ch <= -2 { add(.warn, "\(head)下降 \(ab(ch)) 个百分点\(tail)。") }
            else { add(.info, "\(head)基本持平\(tail)。") }
            let x = c.toPass.count, y = c.toFail.count
            if x + y > 0 { add(x > y ? .good : y > x ? .warn : .info, "\(x) 人由不及格转为及格，\(y) 人跌破及格线；共 \(c.levelUp) 人升档、\(c.levelDown) 人降档。") }
            let big = c.shifts[5] + c.shifts[6], drop = c.shifts[0] + c.shifts[1]
            if big + drop > 0 { add(big > drop ? .good : drop > big ? .warn : .info, "\(big) 人提高 8 个百分点以上，\(drop) 人下降 8 个百分点以上。") }
        }
        if trend.count >= 3, let now = trend.first(where: \.current) {
            let subject = exam.subject.trimmingCharacters(in: .whitespaces)
            if trend.allSatisfy({ $0.current || $0.pct < now.pct - ExamAnalysis.eps }) { add(.good, "本场是近 \(trend.count) 场\(subject)考试中平均得分率最高的一次。") }
            else if trend.allSatisfy({ $0.current || $0.pct > now.pct + ExamAnalysis.eps }) { add(.warn, "本场是近 \(trend.count) 场\(subject)考试中平均得分率最低的一次。") }
        }
        let scored = groups.filter { $0.pct != nil && $0.diff != nil }
        if scored.count >= 2, let hi = scored.first, let lo = scored.last {
            if hi.diff! >= 5 { add(.good, "「\(hi.name)」平均得分率 \(pct(hi.pct))，比全班高 \(ab(hi.diff!)) 个百分点。") }
            if lo.diff! <= -5 { add(.warn, "「\(lo.name)」平均得分率 \(pct(lo.pct))，比全班低 \(ab(lo.diff!)) 个百分点。") }
        }
        if genders.count == 2 {
            let g = genders.sorted { ($0.pct ?? 0) > ($1.pct ?? 0) }
            if let x = g[0].pct, let y = g[1].pct, x - y >= 5 { add(.info, "\(g[0].name)平均得分率 \(pct(x))，比\(g[1].name)高 \(ab(x - y)) 个百分点。") }
        }
        if let h = homework, h.points.count >= 8, let r = h.r {
            let hi = h.buckets[0], lo = h.buckets[2]
            let extra = hi.count > 0 && lo.count > 0 ? "：近 30 天作业完成率 ≥90% 的同学平均得分率 \(pct(hi.avgPct))，低于 70% 的同学 \(pct(lo.avgPct))" : ""
            let per10 = (h.slope ?? 0) > 0 ? "；完成率每高 10 个百分点，得分率平均约高 \(num((h.slope! * 100).rounded() / 10)) 个百分点" : ""
            if r >= 0.3 { add(.info, "作业完成情况与本次成绩正相关（r = \(ExamAnalysis.coef(r))）\(extra)\(per10)。") }
            else { add(.info, "作业完成情况与本次成绩关系不明显（r = \(ExamAnalysis.coef(r))）。") }
        }
        if let f = form {
            if !f.above.isEmpty { add(.good, "发挥超出自身以往水平：\(ExamAnalysis.names(f.above.map(\.student)))。") }
            if !f.below.isEmpty { add(.warn, "低于自身以往水平：\(ExamAnalysis.names(f.below.map(\.student)))，建议了解原因。") }
        }
        let near = watchOf(.NEAR_PASS)
        if !near.isEmpty { add(.warn, "差一点及格（55–60%）：\(ExamAnalysis.names(near.map(\.student)))。") }
        let low = watchOf(.LOW)
        if !low.isEmpty { add(.warn, "\(low.count) 人低于满分的 40%，需要单独跟进。") }
        let nearEx = watchOf(.NEAR_EXCELLENT)
        if !nearEx.isEmpty { add(.info, "差一点优秀（80–85%）：\(ExamAnalysis.names(nearEx.map(\.student)))。") }
        let p = participation
        let issues = [p.missing > 0 ? "\(p.missing) 人未录入" : nil, p.invalid > 0 ? "\(p.invalid) 份成绩异常" : nil].compactMap { $0 }
        if !issues.isEmpty { add(.warn, issues.joined(separator: "、") + "，统计还不完整。") }
        return out
    }

    // —— 导出 ——
    struct Table { let title: String; let columns: [String]; let rows: [[Xlsx.Cell]]; var note = ""; var bar: Int? = nil }

    static func cell(_ v: Any?) -> Xlsx.Cell {
        if let d = v as? Double { return Xlsx.Cell(v: nil, n: d.isFinite ? d : nil) }
        if let i = v as? Int { return Xlsx.num(i) }
        if let s = v as? String { return Xlsx.Cell(v: s) }
        return Xlsx.Cell(v: nil)
    }
    static func row(_ cells: Any?...) -> [Xlsx.Cell] { cells.map(cell) }

    var tables: [Table] {
        let s = summary, p = participation, e = exam, row = ExamAnalysis.row
        var t = [Table]()
        var ov: [[Xlsx.Cell]] = [row("班级", className), row("考试", e.title), row("科目", e.subject.isEmpty ? "未设置" : e.subject), row("日期", examDay(e.date)),
                                 row("满分", full, full == nil ? "满分无效，请先更正" : ""), row("名单人数", p.roster), row("有效成绩", p.scored),
                                 row("缺考", p.absent), row("未录入", p.missing), row("成绩异常", p.invalid)]
        if p.outside > 0 { ov.append(row("名单外记录", p.outside, "不计入统计")) }
        if p.conflicts > 0 { ov.append(row("同时有成绩和缺考标记", p.conflicts, "按缺考统计")) }
        ov += [row("平均分", s.avg), row("平均得分率（%）", s.pct), row("中位数", s.median), row("最高分", s.max), row("最低分", s.min), row("极差", s.range),
               row("下四分位 Q1", s.q1), row("上四分位 Q3", s.q3), row("四分位距", s.iqr, "中间一半同学的分数跨度"), row("标准差", s.std, "总体标准差"),
               row("变异系数（%）", s.cv, "标准差 ÷ 平均分"), row("偏度", s.skew, s.shapeText ?? ""),
               row("及格率（%）", s.passRate, "≥60%"), row("良好率（%）", s.goodRate, "≥75%"), row("优秀率（%）", s.excellentRate, "≥85%"), row("低分率（%）", s.lowRate, "<40%"),
               row("满分人数", s.fullMarks), row("超满分人数", bonus), row("难度系数", s.difficulty, s.difficultyText ?? ""), row("区分度", s.discrimination, s.discriminationText ?? ""),
               row("高分组（前 27%）得分率（%）", s.top27), row("低分组（后 27%）得分率（%）", s.bottom27)]
        for (i, f) in findings.enumerated() { ov.append(row(i == 0 ? "主要发现" : "", f.text)) }
        t.append(Table(title: "概览", columns: ["项目", "数值", "说明"], rows: ov, note: "百分比按 0–100 表示。难度系数越大越容易；区分度 ≥0.4 很好，0.3–0.4 良好，0.2–0.3 一般。"))
        func bandRange(_ b: Band) -> String { b.hi == nil ? "≥\(ExamAnalysis.num(b.lo))%" : b.lo == 0 ? "<\(ExamAnalysis.num(b.hi))%" : "\(ExamAnalysis.num(b.lo))–\(ExamAnalysis.num(b.hi))%" }
        t.append(Table(title: "分档", columns: ["档位", "得分率范围", "人数", "占有效成绩（%）"], rows: bands.map { row($0.label, bandRange($0), $0.count, $0.rate) }, note: "分档不累计。", bar: 2))
        t.append(Table(title: "分数段", columns: ["得分率", "原始分", "人数"],
                       rows: bins.map { row($0.label, "\(ExamAnalysis.num($0.rawLo))–\(ExamAnalysis.num($0.rawHi))", $0.count) } + (bonus > 0 ? [row(">100%", ">\(ExamAnalysis.num(full))", bonus)] : []),
                       note: "每段含下限，末段含满分。", bar: 2))
        t.append(Table(title: "达线情况", columns: ["得分率线", "对应分数", "达到人数", "占有效成绩（%）"],
                       rows: lines.map { l in row("≥\(l.pct)%", full.map { $0 * Double(l.pct) / 100 }, l.count, l.rate) }, note: "累计人数：达到该得分率（含）的有效成绩。", bar: 2))
        if !tiers.isEmpty {
            t.append(Table(title: "三段分层", columns: ["分层", "人数", "平均得分率（%）", "最低得分率（%）", "最高得分率（%）"],
                           rows: tiers.map { row($0.label, $0.count, $0.avgPct, $0.minPct, $0.maxPct) }, note: "按名次分成前、中、后三段，前后两段人数相同。", bar: 2))
        }
        t.append(Table(title: "小组与性别", columns: ["分组", "人数", "有效成绩", "平均分", "平均得分率（%）", "距全班（百分点）", "及格率（%）", "优秀率（%）", "最低得分率（%）", "最高得分率（%）", "组内最高"] + ExamAnalysis.bandLabels,
                       rows: (groups + genders).map { row($0.name, $0.members, $0.scored, $0.avg, $0.pct, $0.diff, $0.passRate, $0.excellentRate, $0.minPct, $0.maxPct, $0.best?.name) + $0.bands.map { Xlsx.num($0) } },
                       note: "各组以本组有效成绩为分母。", bar: 4))
        if let c = compare {
            func d(_ x: Double?, _ y: Double?) -> Double? { (x != nil && y != nil) ? x! - y! : nil }
            t.append(Table(title: "同科对比", columns: ["项目", "本场", "前一场", "变化（百分点）"], rows: [
                row("对比考试", e.title, c.exam.title), row("日期", examDay(e.date), examDay(c.exam.date)), row("全班平均得分率（%）", s.pct, c.prevPct, d(s.pct, c.prevPct)),
                row("两场都有成绩", c.moves.count), row("同一批同学平均得分率（%）", c.nowAvg, c.beforeAvg, c.change),
                row("同一批同学及格率（%）", c.passNow, c.passBefore, d(c.passNow, c.passBefore)),
                row("进步（≥3 个百分点）", c.up), row("持平", c.flat), row("退步（≥3 个百分点）", c.down), row("升档", c.levelUp), row("降档", c.levelDown), row("档位不变", c.levelSame),
                row("由不及格转为及格", c.toPass.count, ExamAnalysis.names(c.toPass, limit: 50)), row("跌破及格线", c.toFail.count, ExamAnalysis.names(c.toFail, limit: 50)),
                row("两场相关系数", c.stability, "越接近 1，名次越稳定"),
            ], note: "只比较两场都有有效成绩的同学，按各场满分折算得分率。"))
            t.append(Table(title: "档位流向", columns: ["前一场＼本场"] + ExamAnalysis.levels,
                           rows: c.matrix.enumerated().map { [ExamAnalysis.cell(ExamAnalysis.levels[$0.offset])] + $0.element.map { Xlsx.num($0) } }, note: "行为前一场档位，列为本场档位。"))
            t.append(Table(title: "变化分布", columns: ["得分率变化（百分点）", "人数"],
                           rows: ExamAnalysis.shiftLabels.enumerated().map { row($0.element, c.shifts[$0.offset]) }, note: "变化在 ±3 个百分点以内算持平。", bar: 1))
            t.append(Table(title: "进退明细", columns: ["姓名", "学号", "前一场得分率（%）", "本场得分率（%）", "变化（百分点）", "前一场名次", "本场名次", "名次进退"],
                           rows: c.moves.sorted { $0.change > $1.change }.map { row($0.student.name, $0.student.no, $0.before, $0.now, $0.change, $0.oldRank, $0.newRank, $0.rankMove) }))
        } else {
            t.append(Table(title: "同科对比", columns: ["项目", "说明"], rows: [row("可比情况", compareNote)]))
        }
        if !trend.isEmpty {
            t.append(Table(title: "历次走势", columns: ["考试", "日期", "有效成绩", "平均得分率（%）", "及格率（%）", "优秀率（%）", "本场"],
                           rows: trend.map { row($0.exam.title, examDay($0.exam.date), $0.count, $0.pct, $0.passRate, $0.excellentRate, $0.current ? "是" : "") }, note: "同科、计入分析的考试，最多 12 场。", bar: 3))
        }
        if let h = homework {
            t.append(Table(title: "作业关联", columns: ["姓名", "学号", "近 30 天作业完成率（%）", "本场得分率（%）"], rows: h.points.map { row($0.student.name, $0.student.no, $0.rate, $0.pct) },
                           note: "统计 \(h.assignments) 次作业，至少 3 次登记才计算。相关系数 r = \(ExamAnalysis.coef(h.r))。" + (h.slope.map { "回归：得分率 ≈ \(ExamAnalysis.num(h.intercept)) + \(ExamAnalysis.coef($0)) × 完成率。" } ?? "") + " " + h.buckets.map { "完成率\($0.label) \($0.count) 人，平均得分率 \(ExamAnalysis.pct($0.avgPct))" }.joined(separator: "；")))
        }
        t.append(Table(title: "关注名单", columns: ["类别", "姓名", "学号", "情况", "建议"], rows: watch.map { row($0.kind.label, $0.student.name, $0.student.no, $0.note, $0.kind.advice) }))
        t.append(Table(title: "学生明细", columns: ["名次", "姓名", "学号", "小组", "状态", "原始分", "得分率（%）", "标准分", "超过同学（%）", "距平均分", "前一场得分率（%）", "较前一场（百分点）", "名次进退", "相对自身（百分点）", "作业完成率（%）", "考试积分"],
                       rows: students.map { row($0.rank, $0.student.name, $0.student.no, $0.group, $0.mark, $0.score, $0.pct, $0.z, $0.beat, $0.vsAvg, $0.prevPct, $0.change, $0.rankMove, $0.selfDelta, $0.hwRate, $0.points) },
                       note: "同分并列。标准分 = (分数 − 平均分) ÷ 标准差。相对自身：本场相对全班的得分率差减去本人以往同科考试的平均相对差。"))
        return t
    }

    var sheets: [Xlsx.Sheet] {
        tables.map { t in
            var rows = [t.columns.map(Xlsx.h)] + t.rows
            if t.rows.isEmpty { rows.append([Xlsx.t("暂无记录")]) }
            if !t.note.isEmpty { rows.append([Xlsx.t(t.note)]) }
            return Xlsx.Sheet(name: t.title, rows: rows)
        }
    }

    var html: String {
        func esc(_ s: String) -> String {
            s.replacingOccurrences(of: "&", with: "&amp;").replacingOccurrences(of: "<", with: "&lt;")
                .replacingOccurrences(of: ">", with: "&gt;").replacingOccurrences(of: "\"", with: "&quot;")
        }
        func text(_ c: Xlsx.Cell) -> String { c.n.map { ExamAnalysis.num($0) } ?? c.v ?? "—" }
        let s = summary
        let kpi: [(String, String)] = [("平均分", ExamAnalysis.num(s.avg)), ("平均得分率", ExamAnalysis.pct(s.pct)), ("中位数", ExamAnalysis.num(s.median)),
                                       ("最高 / 最低", "\(ExamAnalysis.num(s.max)) / \(ExamAnalysis.num(s.min))"), ("及格率", ExamAnalysis.pct(s.passRate)),
                                       ("优秀率", ExamAnalysis.pct(s.excellentRate)), ("标准差", ExamAnalysis.num(s.std)),
                                       ("难度 / 区分度", "\(ExamAnalysis.coef(s.difficulty)) / \(ExamAnalysis.coef(s.discrimination))")]
        var out = """
        <!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
        <title>考试分析 · \(esc(subtitle))</title><style>
        @page{size:A4;margin:12mm}body{font:14px/1.6 system-ui,sans-serif;margin:2em auto;padding:0 1em;color:#18243b;max-width:1100px}
        h1{color:#164a87;margin:0}h2{color:#164a87;margin:28px 0 6px;break-after:avoid}.sub,.note{color:#5a6a82;margin:4px 0 12px}
        .kpi{display:grid;grid-template-columns:repeat(4,1fr);gap:8px;margin:16px 0}.kpi div{border:1px solid #d5deea;border-radius:10px;padding:8px 12px}
        .kpi b{display:block;font-size:22px}.kpi span{color:#5a6a82;font-size:12px}
        ul.f{padding-left:18px}ul.f li{margin:4px 0}li.GOOD::marker{color:#169b68}li.WARN::marker{color:#e8792c}li.INFO::marker{color:#3482ff}
        table{border-collapse:collapse;width:100%;font-variant-numeric:tabular-nums}th,td{padding:5px 6px;border-bottom:1px solid #d5deea;text-align:left}
        th{background:#eaf1fb}tr{break-inside:avoid}thead{display:table-header-group}.bar{display:inline-block;height:9px;border-radius:5px;background:#3482ff;margin-left:6px;vertical-align:middle}
        @media print{body{margin:0;padding:0;font-size:9pt}.kpi b{font-size:16px}}
        </style><body><h1>考试分析报告</h1><p class="sub">\(esc(subtitle))</p><div class="kpi">
        """
        out += kpi.map { "<div><b>\(esc($0.1))</b><span>\(esc($0.0))</span></div>" }.joined() + "</div><h2>主要发现</h2><ul class=\"f\">"
        out += findings.map { "<li class=\"\($0.tone.rawValue)\">\(esc($0.text))</li>" }.joined() + "</ul>"
        for t in tables where t.title != "概览" {
            out += "<h2>\(esc(t.title))</h2>" + (t.note.isEmpty ? "" : "<p class=\"note\">\(esc(t.note))</p>")
            if t.rows.isEmpty { out += "<p class=\"note\">暂无记录</p>"; continue }
            let maxV = t.bar.map { b in t.rows.compactMap { b < $0.count ? $0[b].n : nil }.max() ?? 0 } ?? 0
            out += "<table><thead><tr>" + t.columns.map { "<th>\(esc($0))</th>" }.joined() + "</tr></thead><tbody>"
            for r in t.rows {
                out += "<tr>" + t.columns.indices.map { i in
                    guard i < r.count else { return "<td></td>" }
                    var cellHtml = "<td>\(esc(text(r[i])))"
                    if i == t.bar, maxV > 0, let n = r[i].n { cellHtml += "<span class=\"bar\" style=\"width:\(max(2, Int(n / maxV * 120)))px\"></span>" }
                    return cellHtml + "</td>"
                }.joined() + "</tr>"
            }
            out += "</tbody></table>"
        }
        return out + "</body></html>"
    }
}
