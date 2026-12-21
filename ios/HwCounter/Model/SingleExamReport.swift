import Foundation

/// 详情、工作簿和打印版共享数值，百分比按 0–100 表示。
struct SingleExamReport {
    typealias Row = [Xlsx.Cell]
    struct Table {
        let title: String
        let columns: [String]
        let rows: [Row]
        let note: String
        var barColumn: Int? = nil
    }
    let subtitle: String
    let fileStem: String
    let tables: [Table]

    static func display(_ cell: Xlsx.Cell) -> String {
        if let n = cell.n { return n.formatted(.number.grouping(.never).precision(.fractionLength(0...2))) }
        return cell.v ?? "—"
    }

    var sheets: [Xlsx.Sheet] {
        tables.map { t in
            var rows = [t.columns.map(Xlsx.h)] + t.rows
            if t.rows.isEmpty { rows.append([Xlsx.t("暂无符合条件的记录")]) }
            if !t.note.isEmpty { rows.append([Xlsx.t(t.note)]) }
            return Xlsx.Sheet(name: t.title, rows: rows)
        }
    }

    var html: String {
        func esc(_ s: String) -> String {
            s.replacingOccurrences(of: "&", with: "&amp;").replacingOccurrences(of: "<", with: "&lt;")
                .replacingOccurrences(of: ">", with: "&gt;").replacingOccurrences(of: "\"", with: "&quot;")
        }
        var s = """
        <!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
        <title>单场分析报告 · \(esc(subtitle))</title><style>
        @page{size:A4 landscape;margin:12mm}body{font:14px/1.55 system-ui,sans-serif;margin:2em auto;padding:0 1em;color:#18243b;max-width:1200px}
        h1,h2{color:#164a87;margin-bottom:4px;break-after:avoid}p{color:#506078;margin:4px 0 12px;break-after:avoid}
        table{border-collapse:collapse;width:100%;font-variant-numeric:tabular-nums}
        th,td{padding:6px;border-bottom:1px solid #ccd7e5;text-align:left;overflow-wrap:anywhere;min-width:3em}
        th{background:#e9f1fb}tr{break-inside:avoid}thead{display:table-header-group}div{overflow-x:auto}
        @media print{body{margin:0;padding:0;font-size:9pt}div{overflow:visible}th,td{min-width:0;padding:4px}}
        </style><body><h1>单场分析报告</h1><p>\(esc(subtitle))</p>
        """
        for t in tables {
            s += "<h2>\(esc(t.title))</h2><p>\(esc(t.note))</p>"
            if t.rows.isEmpty { s += "<p>暂无符合条件的记录</p>"; continue }
            s += "<div><table><thead><tr>" + t.columns.map { "<th>\(esc($0))</th>" }.joined() + "</tr></thead><tbody>"
            for row in t.rows {
                s += "<tr>" + t.columns.indices.map { i in
                    "<td>" + (row.indices.contains(i) ? esc(Self.display(row[i])) : "") + "</td>"
                }.joined() + "</tr>"
            }
            s += "</tbody></table></div>"
        }
        return s + "</body></html>"
    }
}

struct ExamSample {
    let exam: Exam
    let full: Double?
    let values: [Double]
    let ranks: [String: Int]
    let marks: [String: String]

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

extension SchoolClass {
    func singleExamReport(_ e: Exam, _ rules: ExamRules) -> SingleExamReport {
        typealias Row = SingleExamReport.Row
        func row(_ cells: Any?...) -> Row {
            cells.map { v in
                if let n = v as? Double { return Xlsx.Cell(v: nil, n: n.isFinite ? n : nil) }
                if let n = v as? Int { return Xlsx.num(n) }
                return Xlsx.Cell(v: v as? String)
            }
        }
        func day(_ t: Int64) -> String {
            let f = DateFormatter()
            f.locale = Locale(identifier: "zh_CN")
            f.dateFormat = "yyyy年M月d日"
            return f.string(from: Date(timeIntervalSince1970: Double(t) / 1000))
        }
        func avg(_ v: [Double]) -> Double? { v.isEmpty ? nil : v.reduce(0, +) / Double(v.count) }
        func rate(_ n: Int, _ total: Int) -> Double? { total > 0 ? Double(n) / Double(total) * 100 : nil }
        func q(_ v: [Double], _ p: Double) -> Double? {
            guard !v.isEmpty else { return nil }
            let pos = Double(v.count - 1) * p, lo = Int(pos), hi = Int(ceil(pos))
            return v[lo] + (v[hi] - v[lo]) * (pos - Double(lo))
        }
        func diff(_ x: Double?, _ y: Double?) -> Double? {
            guard let x, let y else { return nil }
            return x - y
        }
        func group(_ s: Student) -> String { s.group.isEmpty ? "未分组" : s.group }
        var tables = [SingleExamReport.Table]()
        func add(_ title: String, _ columns: [String], _ data: [Row], _ note: String = "", bar: Int? = nil) {
            tables.append(.init(title: title, columns: columns, rows: data, note: note, barColumn: bar))
        }
        let roster = students.sorted { compareStudentNumbers($0.no, $1.no) < 0 }
        let cur = ExamSample(e, roster)
        let v = cur.values, n = v.count, full = cur.full, mean = avg(v)
        let subject = e.subject.trimmingCharacters(in: .whitespacesAndNewlines)
        let previous = analysisExams.filter { $0.id != e.id && $0.date < e.date && $0.subject == e.subject && !subject.isEmpty }
            .max { $0.date < $1.date }.map { ExamSample($0, roster) }
        var overview = [row("班级", name), row("考试", e.title), row("科目", subject.isEmpty ? "未设置" : subject),
                        row("考试日期", day(e.date)), row("满分", full, full == nil ? "满分无效，请先更正" : ""),
                        row("汇总统计", e.skipAnalysis ? "不计入分析" : "计入分析")]
        if !e.note.isEmpty { overview.append(row("考试备注", e.note)) }
        overview.append(row("名单人数", roster.count, "按当前班级名单"))
        for mark in ["已录入", "缺考", "未录入", "成绩异常"] { overview.append(row(mark, cur.marks.values.filter { $0 == mark }.count)) }
        overview.append(row("登记覆盖率（%）", rate(n + cur.exam.absent.count, roster.count), "有效成绩与缺考登记之和 ÷ 名单人数"))
        let outside = Set(e.scores.keys).union(e.absent).subtracting(roster.map(\.id)).count
        let conflicts = cur.exam.absent.filter { e.scores[$0] != nil }.count
        if outside > 0 { overview.append(row("名单外记录", outside, "按学生 ID 去重，排除于报告统计")) }
        if conflicts > 0 { overview.append(row("同时有成绩和缺考标记", conflicts, "这类记录按缺考统计")) }
        add("概览", ["项目", "结果", "口径"], overview)
        let q1 = q(v, 0.25), q3 = q(v, 0.75)
        let std = mean.map { m in sqrt(v.reduce(0.0) { $0 + ($1 - m) * ($1 - m) } / Double(n)) }
        let k = max(1, Int((Double(n) * 0.27).rounded()))
        let top = n >= 4 ? cur.pct(avg(Array(v.suffix(k)))) : nil
        let bottom = n >= 4 ? cur.pct(avg(Array(v.prefix(k)))) : nil
        let difficulty = cur.pct(mean).map { $0 >= 85 - 1e-9 ? "偏易" : $0 >= 70 - 1e-9 ? "适中" : $0 >= 55 - 1e-9 ? "偏难" : "很难" }
        let discrimination = diff(top, bottom).map { $0 >= 40 - 1e-9 ? "很好" : $0 >= 30 - 1e-9 ? "良好" : $0 >= 20 - 1e-9 ? "一般" : "偏低" }
        add("成绩指标", ["指标", "数值", "说明"], [
            row("平均分", mean, "以 \(n) 份有效总分为分母"), row("平均得分率（%）", cur.pct(mean), "平均分 ÷ 满分"),
            row("最低分", v.first), row("最高分", v.last), row("极差", diff(v.last, v.first)), row("第 25 百分位（Q1）", q1),
            row("中位数（Q2）", q(v, 0.5)), row("第 75 百分位（Q3）", q3), row("四分位距", diff(q3, q1), "中间 50% 的分数跨度"),
            row("标准差", std, "总体标准差"), row("最高约 27% 平均得分率（%）", top), row("最低约 27% 平均得分率（%）", bottom),
            row("高低分组得分率差（百分点）", diff(top, bottom), "至少 4 份有效成绩时计算"),
            row("难度参考", difficulty, "根据本班平均得分率估计，受学生构成影响"),
            row("区分度参考", discrimination, "依据高低分组得分率差，小样本仅供参考")
        ], "四分位数使用线性插值。有效成绩可包含超满分的加分成绩。")
        let levels = [("低分（<40%）", 40.0), ("及格（≥60%）", 60.0), ("良好（≥75%）", 75.0), ("优秀（≥85%）", 85.0), ("满分及以上（≥100%）", 100.0)]
        var thresholds = [Row]()
        for (i, level) in levels.enumerated() {
            let cutoff = full.map { $0 * level.1 / 100 }
            let count = cutoff.map { line in v.filter { i == 0 ? $0 < line : $0 >= line }.count }
            thresholds.append(row(level.0, cutoff, count, count.flatMap { rate($0, n) }))
        }
        add("达标情况", ["指标", "分数线", "人数", "有效成绩占比（%）"], thresholds, "及格、良好、优秀和满分率为累计比例。缺考、未录入及异常成绩不进入分母。")
        var bands = [Row]()
        if let full {
            for i in 0..<10 {
                let lo = full * Double(i) / 10, hi = full * Double(i + 1) / 10
                let count = v.filter { $0 >= lo && ($0 < hi || (i == 9 && $0 == hi)) }.count
                bands.append(row("\(i * 10)%–\((i + 1) * 10)%", "\(fmtNum(lo))–\(fmtNum(hi))", count, rate(count, n)))
            }
            let bonus = v.filter { $0 > full }.count
            bands.append(row(">100%", ">\(fmtNum(full))", bonus, rate(bonus, n)))
        }
        add("分数分布", ["得分率区间", "原始分区间", "人数", "有效成绩占比（%）"], bands, "每档含下限，末档也含 100%。超满分单列。", bar: 2)
        var groups = [(Double, Row)]()
        for (label, members) in Dictionary(grouping: roster, by: group) {
            let a = members.compactMap { cur.exam.scores[$0.id] }.sorted()
            func count(_ mark: String) -> Int { members.filter { cur.marks[$0.id] == mark }.count }
            func over(_ line: Double) -> Double? { full.flatMap { f in rate(a.filter { $0 >= f * line / 100 }.count, a.count) } }
            let m = avg(a), p = cur.pct(m)
            groups.append((p ?? -1, row(label, members.count, a.count, count("缺考"), count("未录入"), count("成绩异常"),
                                        m, q(a, 0.5), p, diff(p, cur.pct(mean)), over(60), over(85))))
        }
        add("小组对比", ["小组", "名单人数", "有效成绩", "缺考", "未录入", "异常", "平均分", "中位数", "平均得分率（%）", "距全班平均（百分点）", "及格率（%）", "优秀率（%）"],
            groups.sorted { $0.0 > $1.0 }.map { $0.1 }, "各组采用当前分组，并以本组有效成绩为分母。")
        var now = [Double](), before = [Double](), changes = [Double]()
        var follow = [Row](), details = [Row]()
        let ordered = roster.sorted { (cur.ranks[$0.id] ?? Int.max) < (cur.ranks[$1.id] ?? Int.max) }
        for s in ordered {
            let score = cur.exam.scores[s.id], prior = previous?.exam.scores[s.id]
            let p = cur.pct(score), old = previous?.pct(prior), mark = cur.marks[s.id] ?? "未录入"
            if let p, let old { now.append(p); before.append(old); changes.append(p - old) }
            var reason: String?, gap: Double?
            if mark != "已录入" { reason = mark }
            else if let p, let full, let score {
                if p < 60 {
                    reason = p < 40 ? "低于满分的 40%" : p < 55 ? "低于及格线" : "接近及格线"
                    gap = full * 60 / 100 - score
                }
                else if p >= 80 && p < 85 { reason = "接近优秀线"; gap = full * 85 / 100 - score }
            }
            if let reason {
                let action: String
                switch reason {
                case "缺考": action = "确认缺考原因与补考安排"
                case "未录入", "成绩异常": action = "对照原卷核对登记"
                case "低于满分的 40%": action = "单独核对基础题失分，安排分步练习"
                case "低于及格线": action = "归类错题，复测基础题"
                default: action = "按差距选取可追回分数的题目，订正后复测"
                }
                follow.append(row(s.name, s.no, group(s), reason, score, gap, action))
            }
            let rankChange = previous?.ranks[s.id].flatMap { old in cur.ranks[s.id].map { old - $0 } }
            details.append(row(s.name, s.no, group(s), mark, cur.ranks[s.id], score, p, diff(score, mean),
                               previous?.ranks[s.id], prior, old, diff(p, old), rankChange, rules.delta(cur.exam, s.id)))
        }
        var compare = [row("可比情况", subject.isEmpty ? "本场未设置科目" : "无更早且计入分析的同科考试")]
        if let previous {
            func pass(_ v: [Double]) -> Double? { rate(v.filter { $0 >= 60 - 1e-9 }.count, v.count) }
            compare = [row("对比考试", previous.exam.title), row("对比日期", day(previous.exam.date)), row("满分", full, previous.full),
                       row("各场有效成绩", n, previous.values.count), row("两场都有可比成绩", now.count),
                       row("同一批学生平均得分率（%）", avg(now), avg(before), avg(changes)),
                       row("同一批学生及格率（%）", pass(now), pass(before)),
                       row("由不及格转为及格", now.indices.filter { before[$0] < 60 - 1e-9 && now[$0] >= 60 - 1e-9 }.count),
                       row("由及格转为不及格", now.indices.filter { before[$0] >= 60 - 1e-9 && now[$0] < 60 - 1e-9 }.count),
                       row("得分率上升人数", changes.filter { $0 > 1e-9 }.count),
                       row("得分率持平人数", changes.filter { abs($0) <= 1e-9 }.count),
                       row("得分率下降人数", changes.filter { $0 < -1e-9 }.count)]
        }
        add("同科对比", ["项目", "本场／结果", "前一场", "变化（百分点）"], compare, "比较两场都有有效成绩的学生，按各场满分折算得分率。各场名次以该场全部有效成绩计算。")
        add("关注与核对", ["姓名", "学号", "小组", "项目", "原始分", "距对应分数线", "跟进建议"], follow, "接近分数线按低于该线 5 个百分点以内筛选。该表也列出需要核对的录入状态。")
        add("学生明细", ["姓名", "学号", "小组", "状态", "名次", "原始分", "得分率（%）", "距平均分", "前场名次", "前场原始分", "前场得分率（%）", "较前场变化（百分点）", "名次进退（正数上升）", "考试积分"], details, "同分并列并跳过后续名次。考试积分按当前考试计分规则列示。")
        let subtitle = [name, e.title, subject, day(e.date)].filter { !$0.isEmpty }.joined(separator: " · ")
        let file = "\(name.prefix(16))_\(e.title.prefix(28))_单场考试分析_\(day(e.date))"
        return SingleExamReport(subtitle: subtitle, fileStem: String(file.map { "\\/:*?\"<>|\n\r".contains($0) ? "_" : $0 }), tables: tables)
    }
}
