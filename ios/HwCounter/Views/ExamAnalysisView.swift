import SwiftUI
import Charts

/// 考试分析：总览 → 主要发现 → 分布 → 试卷质量 → 同科对比 → 走势 → 小组 → 作业 → 个人发挥 → 关注名单 → 明细
struct ExamAnalysisView: View {
    @EnvironmentObject var store: Store
    let examId: String
    @State private var share: ShareFile?

    var body: some View {
        Group {
            if let c = store.data.currentClass, let e = c.exams.first(where: { $0.id == examId }) {
                let a = c.examAnalysis(e, store.data.rules.exam)
                AppList {
                    Text(a.subtitle).font(.subheadline).foregroundStyle(.secondary)
                    Section("总览") { OverviewBlock(a: a) }
                    Section("主要发现") { FindingsBlock(items: a.findings) }
                    if a.summary.count > 0 {
                        Section("成绩分布") { DistributionBlock(a: a); StripBlock(a: a) }
                        if !a.lines.isEmpty { Section("达线与分层") { LinesBlock(a: a) } }
                        Section("试卷质量") { QualityBlock(a: a) }
                    }
                    Section("与上一场同科考试比较") {
                        if let cmp = a.compare, !cmp.moves.isEmpty { CompareBlock(a: a, c: cmp) }
                        else { Text(a.compareNote).foregroundStyle(.secondary) }
                    }
                    if a.trend.count >= 2 { Section("历次走势") { TrendBlock(trend: a.trend) } }
                    if a.groups.contains(where: { $0.pct != nil }) { Section("小组对比") { GroupBlock(a: a) } }
                    if let h = a.homework { Section("作业与成绩") { HomeworkBlock(h: h) } }
                    if let f = a.form { Section("个人发挥") { FormBlock(f: f) } }
                    Section("关注名单") { WatchBlock(a: a) }
                    Section("成绩明细") { TableBlock(a: a) }
                }
                .toolbar {
                    ToolbarItem(placement: .primaryAction) {
                        AppMenu {
                            Button { export(a, excel: true) } label: { Label("Excel 工作簿", systemImage: "tablecells") }
                            Button { export(a, excel: false) } label: { Label("可打印报告（HTML）", systemImage: "printer") }
                        } label: { Label("导出", systemImage: "square.and.arrow.up") }
                    }
                }
            } else { Text("这场考试已被删除") }
        }
        .navigationTitle("考试分析")
        .sheet(item: $share) { file in ShareSheet(items: [file.url]) }
    }

    private func export(_ a: ExamAnalysis, excel: Bool) {
        let file = FileManager.default.temporaryDirectory.appendingPathComponent(a.fileStem).appendingPathExtension(excel ? "xlsx" : "html")
        do {
            let data = excel ? Xlsx.build(a.sheets) : Data(a.html.utf8)
            try data.write(to: file, options: .atomic)
            share = ShareFile(url: file)
        } catch { store.say("导出失败，\(error.localizedDescription)") }
    }
}

// MARK: - 共用

private enum EA {
    static let good = Color(red: 0.09, green: 0.61, blue: 0.41)
    static let blue = Color(red: 0.20, green: 0.51, blue: 1.0)
    static let teal = Color(red: 0.08, green: 0.64, blue: 0.72)
    static let warn = Color(red: 0.91, green: 0.47, blue: 0.17)
    static let bad = Color(red: 0.90, green: 0.22, blue: 0.30)
    static let gray = Color(red: 0.60, green: 0.64, blue: 0.70)
    static let bands = [good, blue, teal, warn, bad]
    static func forPct(_ p: Double) -> Color { p >= 85 ? good : p >= 75 ? blue : p >= 60 ? teal : p >= 40 ? warn : bad }
    static func delta(_ x: Double?) -> Color { guard let x else { return gray }; return x >= 0.5 ? good : x <= -0.5 ? bad : gray }
    static func tone(_ t: ExamAnalysis.Tone) -> Color { t == .good ? good : t == .warn ? warn : .accentColor }
    static let num = ExamAnalysis.num, pct = ExamAnalysis.pct, pts = ExamAnalysis.pts, coef = ExamAnalysis.coef
}

private struct Kpi: View {
    let label: String, value: String
    var note: String? = nil
    var color: Color? = nil
    var body: some View {
        VStack(spacing: 2) {
            Text(value).font(.title3.weight(.semibold)).monospacedDigit().foregroundStyle(color ?? .primary).lineLimit(1).minimumScaleFactor(0.6)
            Text(label).font(.caption).foregroundStyle(.secondary)
            if let note, !note.isEmpty { Text(note).font(.caption2).foregroundStyle(.secondary).lineLimit(1) }
        }
        .frame(maxWidth: .infinity)
    }
}

private struct Legend: View {
    let items: [(Color, String)]
    var body: some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 12) { content }
            VStack(alignment: .leading, spacing: 4) { content }
        }
        .font(.caption).foregroundStyle(.secondary)
    }
    @ViewBuilder private var content: some View {
        ForEach(Array(items.enumerated()), id: \.offset) { _, it in
            HStack(spacing: 5) { Circle().fill(it.0).frame(width: 8, height: 8); Text(it.1) }
        }
    }
}

/// 按人数比例分段的横条
private struct StackBar: View {
    let parts: [(Int, Color)]
    var height: CGFloat = 12
    var labels = false
    var body: some View {
        let shown = parts.filter { $0.0 > 0 }
        let total = max(1, shown.reduce(0) { $0 + $1.0 })
        GeometryReader { g in
            HStack(spacing: 0) {
                ForEach(Array(shown.enumerated()), id: \.offset) { _, p in
                    ZStack {
                        Rectangle().fill(p.1)
                        if labels && p.0 * 8 >= total { Text("\(p.0)").font(.caption2.weight(.semibold)).foregroundStyle(.white) }
                    }
                    .frame(width: g.size.width * CGFloat(p.0) / CGFloat(total))
                }
            }
        }
        .frame(height: height)
        .background(Color.secondary.opacity(0.15))
        .clipShape(RoundedRectangle(cornerRadius: height / 2))
    }
}

private struct PctBar: View {
    let label: String, value: Double, color: Color, trailing: String
    var marker: Double? = nil
    var body: some View {
        HStack(spacing: 8) {
            Text(label).font(.subheadline).frame(width: 84, alignment: .leading).lineLimit(1)
            GeometryReader { g in
                ZStack(alignment: .leading) {
                    Capsule().fill(Color.secondary.opacity(0.15))
                    Capsule().fill(color).frame(width: max(2, g.size.width * min(1, max(0, value / 100))))
                    if let marker { Rectangle().fill(Color.primary).frame(width: 1.5, height: 18).offset(x: g.size.width * min(1, max(0, marker / 100))) }
                }
            }
            .frame(height: 12)
            Text(trailing).font(.caption).monospacedDigit().foregroundStyle(.secondary).frame(minWidth: 70, alignment: .trailing)
        }
    }
}

private struct Note: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View { Text(text).font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true) }
}

private struct NameList: View {
    let title: String, items: [(Student, String)], color: Color
    var body: some View {
        if !items.isEmpty {
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) { Circle().fill(color).frame(width: 8, height: 8); Text(title).font(.subheadline.weight(.semibold)) }
                Text(items.map { "\($0.0.name)（\($0.1)）" }.joined(separator: "、")).font(.subheadline).foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .padding(.vertical, 2)
        }
    }
}

// MARK: - 各分块

private struct OverviewBlock: View {
    let a: ExamAnalysis
    var body: some View {
        let s = a.summary, p = a.participation
        let d: Double? = (s.pct != nil && a.compare?.prevPct != nil) ? s.pct! - a.compare!.prevPct! : nil
        VStack(spacing: 12) {
            LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 4), spacing: 10) {
                Kpi(label: "平均分", value: EA.num(s.avg), note: "得分率 \(EA.pct(s.pct))")
                Kpi(label: "中位数", value: EA.num(s.median), note: "Q1 \(EA.num(s.q1)) · Q3 \(EA.num(s.q3))")
                Kpi(label: "最高", value: EA.num(s.max), note: (s.fullMarks ?? 0) > 0 ? "满分 \(s.fullMarks!) 人" : nil, color: EA.good)
                Kpi(label: "最低", value: EA.num(s.min), note: "极差 \(EA.num(s.range))", color: EA.bad)
                Kpi(label: "及格率", value: EA.pct(s.passRate), note: "良好率 \(EA.pct(s.goodRate))")
                Kpi(label: "优秀率", value: EA.pct(s.excellentRate), note: "低分率 \(EA.pct(s.lowRate))")
                Kpi(label: "标准差", value: EA.num(s.std), note: s.cv.map { "变异系数 \(EA.pct($0))" })
                Kpi(label: "较上次", value: d.map { EA.pts($0) } ?? "—", note: d == nil ? nil : "全班平均得分率", color: d == nil ? nil : EA.delta(d))
            }
            StackBar(parts: [(p.scored, EA.blue), (p.absent, EA.warn), (p.missing, EA.gray), (p.invalid, EA.bad)], height: 10)
            Legend(items: legend(p))
            Note("名单 \(p.roster) 人" + (p.outside > 0 ? " · 名单外记录 \(p.outside) 条未计入" : "") + (p.conflicts > 0 ? " · \(p.conflicts) 人同时有成绩和缺考，按缺考统计" : ""))
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.vertical, 6)
    }

    private func legend(_ p: ExamAnalysis.Participation) -> [(Color, String)] {
        var out: [(Color, String)] = [(EA.blue, "有效成绩 \(p.scored)")]
        if p.absent > 0 { out.append((EA.warn, "缺考 \(p.absent)")) }
        if p.missing > 0 { out.append((EA.gray, "未录入 \(p.missing)")) }
        if p.invalid > 0 { out.append((EA.bad, "成绩异常 \(p.invalid)")) }
        return out
    }
}

private struct FindingsBlock: View {
    let items: [ExamAnalysis.Finding]
    var body: some View {
        ForEach(Array(items.enumerated()), id: \.offset) { _, f in
            HStack(alignment: .firstTextBaseline, spacing: 10) {
                Circle().fill(EA.tone(f.tone)).frame(width: 8, height: 8)
                Text(f.text).fixedSize(horizontal: false, vertical: true)
            }
        }
    }
}

private struct DistributionBlock: View {
    let a: ExamAnalysis
    var body: some View {
        let s = a.summary
        VStack(alignment: .leading, spacing: 14) {
            Chart {
                ForEach(Array(a.bins.enumerated()), id: \.offset) { _, b in
                    BarMark(xStart: .value("下限", Double(b.lo) + 0.8), xEnd: .value("上限", Double(b.hi) - 0.8), y: .value("人数", b.count))
                        .foregroundStyle(EA.forPct(Double(b.lo) + 5))
                        .annotation(position: .top) { if b.count > 0 { Text("\(b.count)").font(.caption2).foregroundStyle(.secondary) } }
                }
                if let p = s.pct { RuleMark(x: .value("平均", p)).foregroundStyle(.primary).lineStyle(StrokeStyle(lineWidth: 1.5, dash: [5, 4])) }
                if let m = s.median, let f = a.full { RuleMark(x: .value("中位", m / f * 100)).foregroundStyle(.secondary).lineStyle(StrokeStyle(lineWidth: 1.5, dash: [1.5, 4])) }
            }
            .chartXScale(domain: 0.0...100.0)
            .chartXAxis { AxisMarks(values: stride(from: 0.0, through: 100.0, by: 10.0).map { $0 }) }
            .frame(height: 170)
            Note("虚线为平均 \(EA.pct(s.pct))，点线为中位数" + (a.bonus > 0 ? "；另有 \(a.bonus) 人超过满分（含加分）" : ""))
            StackBar(parts: a.bands.enumerated().map { ($0.element.count, EA.bands[$0.offset]) }, height: 22, labels: true)
            Legend(items: a.bands.enumerated().map { (EA.bands[$0.offset], "\($0.element.label) \($0.element.count) 人 · \(EA.pct($0.element.rate))") })
            if let mn = s.min, let mx = s.max, let q1 = s.q1, let q3 = s.q3, let md = s.median {
                let top = max(a.full ?? mx, mx)
                Chart {
                    RuleMark(xStart: .value("最低", mn), xEnd: .value("最高", mx), y: .value("", "分数")).foregroundStyle(.primary)
                    BarMark(xStart: .value("Q1", q1), xEnd: .value("Q3", q3), y: .value("", "分数"), height: .fixed(26)).foregroundStyle(Color.accentColor.opacity(0.25))
                    BarMark(xStart: .value("中位", md - top * 0.004), xEnd: .value("中位", md + top * 0.004), y: .value("", "分数"), height: .fixed(30)).foregroundStyle(Color.accentColor)
                    if let avg = s.avg { PointMark(x: .value("平均", avg), y: .value("", "分数")).foregroundStyle(EA.warn).symbolSize(70) }
                    if let f = a.full { RuleMark(x: .value("及格线", f * 0.6)).foregroundStyle(EA.warn.opacity(0.7)).lineStyle(StrokeStyle(lineWidth: 1, dash: [4, 3])) }
                }
                .chartXScale(domain: 0...top)
                .chartYAxis(.hidden)
                .frame(height: 70)
                HStack {
                    ForEach(Array([("最低", mn), ("Q1", q1), ("中位", md), ("Q3", q3), ("最高", mx)].enumerated()), id: \.offset) { _, kv in
                        let (k, v) = kv
                        VStack(spacing: 2) { Text(EA.num(v)).font(.subheadline.weight(.semibold)).monospacedDigit(); Text(k).font(.caption).foregroundStyle(.secondary) }
                            .frame(maxWidth: .infinity)
                    }
                }
                Note("箱为中间一半同学（\(EA.num(q1))–\(EA.num(q3)) 分），粗线为中位数，圆点为平均 \(EA.num(s.avg)) 分，虚线为及格线。" + (s.shapeText.map { "分布形态：\($0)（偏度 \(EA.coef(s.skew))）。" } ?? ""))
            }
        }
        .padding(.vertical, 6)
    }
}

private struct Meter: View {
    let label: String, value: Double?, maxValue: Double, zones: [(Double, Color)], valueText: String, verdict: String?
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline) {
                Text(label).font(.subheadline)
                Spacer()
                Text(valueText).font(.headline).monospacedDigit()
                if let verdict { Text(verdict).font(.subheadline).foregroundStyle(.secondary) }
            }
            GeometryReader { g in
                ZStack(alignment: .leading) {
                    HStack(spacing: 0) {
                        ForEach(Array(zones.enumerated()), id: \.offset) { i, z in
                            let start = i == 0 ? 0 : zones[i - 1].0
                            Rectangle().fill(z.1.opacity(0.35)).frame(width: g.size.width * CGFloat((z.0 - start) / maxValue))
                        }
                    }
                    .clipShape(Capsule())
                    if let value {
                        Circle().fill(Color.primary).frame(width: 12, height: 12).overlay(Circle().stroke(Color(.systemBackground), lineWidth: 2))
                            .offset(x: g.size.width * CGFloat(min(1, max(0, value / maxValue))) - 6)
                    }
                }
            }
            .frame(height: 12)
        }
        .padding(.vertical, 4)
    }
}

private struct QualityBlock: View {
    let a: ExamAnalysis
    var body: some View {
        let s = a.summary
        VStack(alignment: .leading, spacing: 10) {
            Meter(label: "难度系数 P（越大越容易）", value: s.difficulty, maxValue: 1, zones: [(0.55, EA.bad), (0.7, EA.warn), (0.85, EA.good), (1, EA.blue)],
                  valueText: EA.coef(s.difficulty), verdict: s.difficultyText)
            if s.discrimination != nil {
                Meter(label: "区分度 D（前 27% 与后 27% 之差）", value: s.discrimination, maxValue: 0.6, zones: [(0.2, EA.bad), (0.3, EA.warn), (0.4, EA.teal), (0.6, EA.good)],
                      valueText: EA.coef(s.discrimination), verdict: s.discriminationText)
            } else { Note("至少 4 份有效成绩才计算区分度。") }
            if let t = s.top27, let b = s.bottom27 {
                PctBar(label: "高分组", value: t, color: EA.good, trailing: EA.pct(t))
                PctBar(label: "全班", value: s.pct ?? 0, color: .accentColor, trailing: EA.pct(s.pct))
                PctBar(label: "低分组", value: b, color: EA.bad, trailing: EA.pct(b))
            }
            Note("难度：≥0.85 偏易，0.7–0.85 适中，0.55–0.7 偏难，<0.55 很难。区分度：≥0.4 很好，0.3–0.4 良好，0.2–0.3 一般，<0.2 偏低。按本班成绩估计，仅供参考。")
        }
        .padding(.vertical, 6)
    }
}

private struct Scatter: View {
    struct P { let x, y: Double; let name: String }
    let points: [P], xLabel: String, yLabel: String, diagonal: Bool
    var fit: (Double, Double)? = nil
    var body: some View {
        let lo = min(90, max(0, (min(points.map(\.x).min() ?? 0, points.map(\.y).min() ?? 0) / 10).rounded(.down) * 10))
        let hi = max(100, points.map(\.x).max() ?? 100, points.map(\.y).max() ?? 100)
        Chart {
            if diagonal {
                LineMark(x: .value(xLabel, lo), y: .value(yLabel, lo), series: .value("参考", "y=x")).foregroundStyle(.secondary).lineStyle(StrokeStyle(lineWidth: 1.2, dash: [5, 4]))
                LineMark(x: .value(xLabel, hi), y: .value(yLabel, hi), series: .value("参考", "y=x")).foregroundStyle(.secondary).lineStyle(StrokeStyle(lineWidth: 1.2, dash: [5, 4]))
            }
            if let fit, let x0 = points.map(\.x).min(), let x1 = points.map(\.x).max(), x1 > x0 {
                LineMark(x: .value(xLabel, x0), y: .value(yLabel, min(hi, max(lo, fit.0 + fit.1 * x0))), series: .value("参考", "趋势")).foregroundStyle(EA.warn).lineStyle(StrokeStyle(lineWidth: 2))
                LineMark(x: .value(xLabel, x1), y: .value(yLabel, min(hi, max(lo, fit.0 + fit.1 * x1))), series: .value("参考", "趋势")).foregroundStyle(EA.warn).lineStyle(StrokeStyle(lineWidth: 2))
            }
            if lo < 60 { RuleMark(y: .value("及格", 60.0)).foregroundStyle(EA.warn.opacity(0.5)).lineStyle(StrokeStyle(lineWidth: 1, dash: [3, 4])) }
            ForEach(Array(points.enumerated()), id: \.offset) { _, p in
                PointMark(x: .value(xLabel, p.x), y: .value(yLabel, p.y))
                    .foregroundStyle(!diagonal ? Color.accentColor : abs(p.y - p.x) < ExamAnalysis.steady ? EA.gray : EA.delta(p.y - p.x))
                    .accessibilityLabel(p.name)
            }
        }
        .chartXScale(domain: lo...hi)
        .chartYScale(domain: lo...hi)
        .chartXAxisLabel(xLabel)
        .chartYAxisLabel(yLabel)
        .frame(height: 260)
    }
}

private struct CompareBlock: View {
    let a: ExamAnalysis, c: ExamAnalysis.Compare
    var body: some View {
        let dp: Double? = (c.passNow != nil && c.passBefore != nil) ? c.passNow! - c.passBefore! : nil
        VStack(alignment: .leading, spacing: 14) {
            Note("对比「\(c.exam.title)」（\(examDay(c.exam.date))），两场都有成绩 \(c.moves.count) 人")
            HStack {
                Kpi(label: "平均得分率", value: "\(EA.pct(c.beforeAvg))→\(EA.pct(c.nowAvg))", note: "\(EA.pts(c.change)) 个百分点", color: EA.delta(c.change))
                Kpi(label: "及格率", value: "\(EA.pct(c.passBefore))→\(EA.pct(c.passNow))", note: "\(EA.pts(dp)) 个百分点", color: EA.delta(dp))
                Kpi(label: "升档 / 降档", value: "\(c.levelUp) / \(c.levelDown)", note: "不变 \(c.levelSame)")
                Kpi(label: "名次稳定度", value: EA.coef(c.stability), note: "两场相关系数")
            }
            StackBar(parts: [(c.up, EA.good), (c.flat, EA.gray), (c.down, EA.bad)], height: 10)
            Legend(items: [(EA.good, "进步 \(c.up)"), (EA.gray, "持平 \(c.flat)"), (EA.bad, "退步 \(c.down)")])
            Note("变化在 ±3 个百分点以内算持平。")
            ShiftChart(c: c)
            Note("散点图中每个点是一位同学，虚线上方为提高，下方为下降。")
            Scatter(points: c.moves.map { Scatter.P(x: $0.before, y: $0.now, name: "\($0.student.name)：\(EA.pct($0.before)) → \(EA.pct($0.now))") },
                    xLabel: "上一场得分率", yLabel: "本场得分率", diagonal: true)
            MatrixView(c: c)
            let tag: (ExamAnalysis.Move) -> String = { m in EA.pts(m.change) + ((m.rankMove ?? 0) != 0 ? " · 第\(m.oldRank!)→\(m.newRank!)名" : "") }
            NameList(title: "进步最多", items: c.risers.map { ($0.student, tag($0)) }, color: EA.good)
            NameList(title: "退步最多", items: c.fallers.map { ($0.student, tag($0)) }, color: EA.bad)
            NameList(title: "由不及格转为及格", items: c.toPass.map { ($0, "过线") }, color: EA.good)
            NameList(title: "跌破及格线", items: c.toFail.map { ($0, "掉线") }, color: EA.bad)
        }
        .padding(.vertical, 6)
    }
}

private struct MatrixView: View {
    let c: ExamAnalysis.Compare
    var body: some View {
        let maxN = max(1, c.matrix.flatMap { $0 }.max() ?? 1)
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 4) {
                Text("前一场＼本场").font(.caption).foregroundStyle(.secondary).frame(width: 84, alignment: .leading)
                ForEach(ExamAnalysis.levels, id: \.self) { Text($0).font(.caption).foregroundStyle(.secondary).frame(maxWidth: .infinity) }
            }
            ForEach(0..<4, id: \.self) { i in
                HStack(spacing: 4) {
                    Text(ExamAnalysis.levels[i]).font(.subheadline).frame(width: 84, alignment: .leading)
                    ForEach(0..<4, id: \.self) { j in
                        let n = c.matrix[i][j]
                        let base = j < i ? EA.good : j > i ? EA.bad : EA.blue
                        let op = n == 0 ? 0 : 0.15 + 0.6 * Double(n) / Double(maxN)
                        Text(n == 0 ? "·" : "\(n)").font(.subheadline.weight(n > 0 ? .semibold : .regular)).monospacedDigit()
                            .foregroundStyle(op > 0.6 ? Color.white : Color.primary)
                            .frame(maxWidth: .infinity, minHeight: 32)
                            .background(n == 0 ? Color.secondary.opacity(0.08) : base.opacity(op), in: RoundedRectangle(cornerRadius: 6))
                    }
                }
            }
            Note("对角线为档位不变；左下为升档，右上为降档。档位：优秀 ≥85%，良好 ≥75%，及格 ≥60%。")
        }
    }
}

private struct TrendBlock: View {
    let trend: [ExamAnalysis.TrendPoint]
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Chart {
                RuleMark(y: .value("及格", 60.0)).foregroundStyle(EA.warn.opacity(0.5)).lineStyle(StrokeStyle(lineWidth: 1, dash: [3, 4]))
                ForEach(Array(trend.enumerated()), id: \.offset) { i, t in
                    LineMark(x: .value("场次", i), y: .value("得分率", t.passRate), series: .value("指标", "及格率"))
                        .foregroundStyle(EA.good).lineStyle(StrokeStyle(lineWidth: 2, dash: [6, 4]))
                    LineMark(x: .value("场次", i), y: .value("得分率", t.pct), series: .value("指标", "平均得分率"))
                        .foregroundStyle(Color.accentColor).lineStyle(StrokeStyle(lineWidth: 2.2))
                    PointMark(x: .value("场次", i), y: .value("得分率", t.pct)).foregroundStyle(Color.accentColor).symbolSize(t.current ? 110 : 30)
                        .annotation(position: .top) { if t.current { Text("本场 \(EA.pct(t.pct))").font(.caption2.weight(.semibold)) } }
                }
            }
            .chartYScale(domain: 0.0...100.0)
            .chartXAxis { AxisMarks(values: Array(trend.indices)) { v in AxisGridLine(); AxisValueLabel { Text(trend[v.as(Int.self) ?? 0].exam.title).font(.caption2) } } }
            .frame(height: 200)
            Legend(items: [(Color.accentColor, "平均得分率"), (EA.good, "及格率（虚线）"), (EA.warn, "60% 线")])
            Text("历次成绩构成").font(.subheadline).foregroundStyle(.secondary).padding(.top, 6)
            Chart {
                ForEach(Array(trend.enumerated()), id: \.offset) { i, t in
                    BarMark(x: .value("考试", "\(i + 1). \(t.exam.title)"), y: .value("占比", t.excellentRate)).foregroundStyle(by: .value("档位", "优秀"))
                    BarMark(x: .value("考试", "\(i + 1). \(t.exam.title)"), y: .value("占比", t.passRate - t.excellentRate)).foregroundStyle(by: .value("档位", "及格未优秀"))
                    BarMark(x: .value("考试", "\(i + 1). \(t.exam.title)"), y: .value("占比", 100 - t.passRate)).foregroundStyle(by: .value("档位", "不及格"))
                }
            }
            .chartForegroundStyleScale(["优秀": EA.good, "及格未优秀": EA.teal, "不及格": EA.warn])
            .chartYScale(domain: 0.0...100.0)
            .chartXAxis { AxisMarks { v in AxisValueLabel { Text(v.as(String.self) ?? "").font(.caption2) } } }
            .frame(height: 160)
            ForEach(Array(trend.enumerated().reversed()), id: \.offset) { _, t in
                HStack {
                    Text(t.exam.title).fontWeight(t.current ? .semibold : .regular)
                    Text(examDay(t.exam.date)).font(.caption).foregroundStyle(.secondary)
                    Spacer()
                    Text("平均 \(EA.pct(t.pct)) · 及格 \(EA.pct(t.passRate)) · \(t.count) 人").font(.caption).monospacedDigit().foregroundStyle(.secondary)
                }
            }
        }
        .padding(.vertical, 6)
    }
}

private struct GroupBlock: View {
    let a: ExamAnalysis
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            ForEach(Array(a.groups.filter { $0.pct != nil }.enumerated()), id: \.offset) { _, g in
                PctBar(label: g.name, value: g.pct!, color: EA.forPct(g.pct!), trailing: "\(EA.pct(g.pct)) · \(EA.pts(g.diff))", marker: a.summary.pct)
            }
            Note("竖线为全班平均 \(EA.pct(a.summary.pct))；右侧为平均得分率与距全班的百分点。")
            ForEach(Array(a.groups.enumerated()), id: \.offset) { _, g in
                HStack {
                    Text(g.name).font(.subheadline.weight(.semibold)).frame(width: 84, alignment: .leading)
                    Text("\(g.scored)/\(g.members) 人 · 及格 \(EA.pct(g.passRate)) · 优秀 \(EA.pct(g.excellentRate))" + (g.minPct == nil ? "" : " · \(EA.pct(g.minPct))–\(EA.pct(g.maxPct))") + (g.best.map { " · 最高 \($0.name)" } ?? ""))
                        .font(.caption).foregroundStyle(.secondary)
                }
            }
            let banded = a.groups.filter { $0.bands.reduce(0, +) > 0 }
            if !banded.isEmpty {
                Text("各组分档构成").font(.subheadline).foregroundStyle(.secondary).padding(.top, 6)
                ForEach(Array(banded.enumerated()), id: \.offset) { _, g in
                    HStack(spacing: 8) {
                        Text(g.name).font(.subheadline).frame(width: 84, alignment: .leading).lineLimit(1)
                        StackBar(parts: g.bands.enumerated().map { ($0.element, EA.bands[$0.offset]) }, height: 14)
                        Text("\(g.bands.reduce(0, +))人").font(.caption).foregroundStyle(.secondary).frame(minWidth: 40, alignment: .trailing)
                    }
                }
                Legend(items: ExamAnalysis.bandLabels.enumerated().map { (EA.bands[$0.offset], $0.element) })
                Text("各组得分率范围").font(.subheadline).foregroundStyle(.secondary).padding(.top, 6)
                ForEach(Array(a.groups.filter { $0.pct != nil && $0.minPct != nil }.enumerated()), id: \.offset) { _, g in
                    RangeRow(label: g.name, lo: g.minPct!, avg: g.pct!, hi: g.maxPct!, color: EA.forPct(g.pct!), trailing: "\(EA.pct(g.minPct))–\(EA.pct(g.maxPct))", marker: a.summary.pct)
                }
            }
            if a.genders.count == 2 {
                Text("男女生").font(.subheadline).foregroundStyle(.secondary).padding(.top, 6)
                ForEach(Array(a.genders.enumerated()), id: \.offset) { _, g in
                    PctBar(label: g.name, value: g.pct ?? 0, color: g.name.hasPrefix("男") ? EA.blue : .pink, trailing: "\(EA.pct(g.pct)) · 及格 \(EA.pct(g.passRate))", marker: a.summary.pct)
                }
            }
        }
        .padding(.vertical, 6)
    }
}

private struct HomeworkBlock: View {
    let h: ExamAnalysis.Homework
    var body: some View {
        let word = h.r.map { $0 >= 0.5 ? "明显正相关" : $0 >= 0.3 ? "正相关" : $0 > -0.3 ? "关系不明显" : "负相关" }
        VStack(alignment: .leading, spacing: 10) {
            Note("考前 30 天共 \(h.assignments) 次作业，\(h.points.count) 人可比。" + (h.r.map { "相关系数 r = \(EA.coef($0))（\(word!)）" } ?? ""))
            ForEach(Array(h.buckets.filter { $0.count > 0 }.enumerated()), id: \.offset) { _, b in
                PctBar(label: "完成率\(b.label)", value: b.avgPct ?? 0, color: EA.forPct(b.avgPct ?? 0), trailing: "\(EA.pct(b.avgPct)) · \(b.count)人")
            }
            Note("条长为该组同学本场平均得分率。")
            Scatter(points: h.points.map { Scatter.P(x: $0.rate, y: $0.pct, name: "\($0.student.name)：作业 \(EA.pct($0.rate))，本场 \(EA.pct($0.pct))") },
                    xLabel: "作业完成率", yLabel: "本场得分率", diagonal: false, fit: (h.slope != nil && h.intercept != nil) ? (h.intercept!, h.slope!) : nil)
            if let k = h.slope { Note("橙线为趋势线：完成率每高 10 个百分点，得分率平均\(k >= 0 ? "高" : "低") \(EA.num(abs(k) * 10)) 个百分点。") }
        }
        .padding(.vertical, 6)
    }
}

private struct FormBlock: View {
    let f: ExamAnalysis.Form
    var body: some View {
        Note("把本场相对全班平均的位置，与本人此前最多 5 场同科考试比较；\(f.counted) 人有足够历史。")
        NameList(title: "超出自身水平（≥8 个百分点）", items: f.above.map { ($0.student, EA.pts($0.delta)) }, color: EA.good)
        NameList(title: "低于自身水平（≥8 个百分点）", items: f.below.map { ($0.student, EA.pts($0.delta)) }, color: EA.bad)
        if f.above.isEmpty && f.below.isEmpty { Note("大家发挥都在各自的正常范围内。") }
    }
}

private struct WatchBlock: View {
    let a: ExamAnalysis
    private func color(_ k: ExamAnalysis.WatchKind) -> Color {
        switch k { case .LOW, .DROP, .BELOW_SELF: return EA.bad; case .FAIL, .NEAR_PASS: return EA.warn; case .NEAR_EXCELLENT: return EA.blue; default: return EA.gray }
    }
    var body: some View {
        if a.watch.isEmpty { Note("没有需要特别关注的同学。") }
        ForEach(ExamAnalysis.WatchKind.allCases, id: \.self) { k in
            let list = a.watchOf(k)
            if !list.isEmpty {
                VStack(alignment: .leading, spacing: 2) {
                    NameList(title: "\(k.label) · \(list.count) 人", items: list.map { ($0.student, $0.note) }, color: color(k))
                    Note("建议：\(k.advice)")
                }
            }
        }
    }
}

private struct TableBlock: View {
    let a: ExamAnalysis
    var body: some View {
        HStack {
            Text("名次").frame(width: 44, alignment: .leading)
            Text("姓名").frame(maxWidth: .infinity, alignment: .leading)
            Text("分数").frame(width: 56, alignment: .leading)
            Text("得分率").frame(width: 56, alignment: .leading)
            Text("标准分").frame(width: 56, alignment: .leading)
            Text("较上次").frame(width: 56, alignment: .leading)
            Text("名次±").frame(width: 50, alignment: .leading)
        }
        .font(.caption).foregroundStyle(.secondary)
        ForEach(a.students, id: \.student.id) { r in
            HStack {
                Text(r.rank.map { "\($0)" } ?? "—").foregroundStyle(.secondary).frame(width: 44, alignment: .leading)
                Text(r.student.name).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
                if r.mark != "已录入" {
                    Text(r.mark).foregroundStyle(r.mark == "缺考" ? EA.warn : .secondary).frame(width: 286, alignment: .leading)
                } else {
                    Text(EA.num(r.score)).fontWeight(.semibold).frame(width: 56, alignment: .leading)
                    Text(EA.pct(r.pct)).foregroundStyle(EA.forPct(r.pct ?? 0)).frame(width: 56, alignment: .leading)
                    Text(r.z.map { ($0 > 0 ? "+" : "") + EA.coef($0) } ?? "—").foregroundStyle(.secondary).frame(width: 56, alignment: .leading)
                    Text(r.change.map { EA.pts($0) } ?? "—").foregroundStyle(EA.delta(r.change)).frame(width: 56, alignment: .leading)
                    Text(r.rankMove.map { $0 > 0 ? "↑\($0)" : $0 < 0 ? "↓\(-$0)" : "—" } ?? "—").foregroundStyle(EA.delta(r.rankMove.map { Double($0) }))
                        .frame(width: 50, alignment: .leading)
                }
            }
            .font(.subheadline).monospacedDigit()
        }
        Note("标准分 = (分数 − 平均分) ÷ 标准差，0 为全班平均。较上次为得分率变化的百分点。")
    }
}

// MARK: - 扩展图表

/// 每位同学的位置：相近得分率向上叠放
private struct StripBlock: View {
    let a: ExamAnalysis
    private struct Dot: Identifiable { let id: String; let name: String; let pct: Double; let col: Int; let level: Int }
    var body: some View {
        let rows = a.students.filter { $0.pct != nil }
        let top = max(100, rows.map { $0.pct! }.max() ?? 100)
        let cols = 40
        let dots: [Dot] = {
            var used = [Int: Int](), out = [Dot]()
            for r in rows {
                let c = Int((r.pct! / top * Double(cols - 1)).rounded())
                let l = used[c, default: 0]; used[c] = l + 1
                out.append(Dot(id: r.student.id, name: r.student.name, pct: r.pct!, col: c, level: l))
            }
            return out
        }()
        let stacks = max(1, (dots.map(\.level).max() ?? 0) + 1)
        VStack(alignment: .leading, spacing: 6) {
            Text("每位同学的位置").font(.subheadline).foregroundStyle(.secondary)
            Chart {
                RuleMark(x: .value("及格线", 60.0)).foregroundStyle(EA.warn.opacity(0.6))
                RuleMark(x: .value("优秀线", 85.0)).foregroundStyle(EA.good.opacity(0.6))
                if let p = a.summary.pct { RuleMark(x: .value("平均", p)).foregroundStyle(.secondary).lineStyle(StrokeStyle(lineWidth: 1, dash: [5, 4])) }
                ForEach(dots) { d in
                    PointMark(x: .value("得分率", (Double(d.col) + 0.5) / Double(cols) * top), y: .value("叠放", Double(d.level) + 0.5))
                        .foregroundStyle(EA.bands[ExamAnalysis.bandOf(d.pct)])
                        .symbolSize(70)
                        .accessibilityLabel("\(d.name) \(EA.pct(d.pct))")
                }
            }
            .chartXScale(domain: 0.0...top)
            .chartYScale(domain: 0.0...Double(stacks))
            .chartYAxis(.hidden)
            .frame(height: CGFloat(stacks) * 12 + 36)
            Note("每个点是一位同学，颜色对应分档；竖线为及格线、优秀线，虚线为平均。")
        }
        .padding(.vertical, 6)
    }
}

private struct RangeRow: View {
    let label: String, lo: Double, avg: Double, hi: Double, color: Color, trailing: String
    var marker: Double? = nil
    var body: some View {
        HStack(spacing: 8) {
            Text(label).font(.subheadline).frame(width: 84, alignment: .leading).lineLimit(1)
            GeometryReader { g in
                let top = max(100, hi)
                let x: (Double) -> CGFloat = { g.size.width * CGFloat(min(1, max(0, $0 / top))) }
                ZStack(alignment: .leading) {
                    Capsule().fill(Color.secondary.opacity(0.15)).frame(height: 8)
                    Capsule().fill(color.opacity(0.35)).frame(width: max(8, x(hi) - x(lo)), height: 8).offset(x: x(lo))
                    if let marker { Rectangle().fill(Color.primary).frame(width: 1.5, height: 16).offset(x: x(marker)) }
                    Circle().fill(color).frame(width: 10, height: 10).overlay(Circle().stroke(Color(.systemBackground), lineWidth: 2)).offset(x: x(avg) - 5)
                }
                .frame(height: 16)
            }
            .frame(height: 16)
            Text(trailing).font(.caption).monospacedDigit().foregroundStyle(.secondary).frame(minWidth: 80, alignment: .trailing)
        }
    }
}

private struct LinesBlock: View {
    let a: ExamAnalysis
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("达线人数").font(.subheadline).foregroundStyle(.secondary)
            ForEach(Array(a.lines.enumerated()), id: \.offset) { _, l in
                PctBar(label: "≥\(l.pct)%", value: l.rate ?? 0, color: EA.forPct(Double(l.pct)), trailing: "\(l.count) 人 · \(EA.pct(l.rate))")
            }
            Note("条长为达到该得分率（含）的人数占比" + (a.full.map { "；及格线 \(EA.num($0 * 0.6)) 分，优秀线 \(EA.num($0 * 0.85)) 分" } ?? "") + "。")
            let tiers = a.tiers.filter { $0.avgPct != nil }
            if !tiers.isEmpty {
                Text("前、中、后三段").font(.subheadline).foregroundStyle(.secondary).padding(.top, 6)
                ForEach(Array(tiers.enumerated()), id: \.offset) { i, t in
                    RangeRow(label: t.label, lo: t.minPct!, avg: t.avgPct!, hi: t.maxPct!, color: [EA.good, EA.blue, EA.warn][i % 3],
                             trailing: "平均 \(EA.pct(t.avgPct)) · \(t.count)人", marker: a.summary.pct)
                }
                Note("浅色条为该段最低到最高得分率，圆点为平均，竖线为全班平均。")
            }
        }
        .padding(.vertical, 6)
    }
}

private struct ShiftChart: View {
    let c: ExamAnalysis.Compare
    var body: some View {
        let colors: [Color] = [EA.bad, EA.bad.opacity(0.75), EA.bad.opacity(0.5), EA.gray, EA.good.opacity(0.5), EA.good.opacity(0.75), EA.good]
        VStack(alignment: .leading, spacing: 4) {
            Text("变化分布").font(.subheadline).foregroundStyle(.secondary)
            Chart {
                ForEach(Array(ExamAnalysis.shiftLabels.enumerated()), id: \.offset) { i, label in
                    BarMark(x: .value("变化", label), y: .value("人数", c.shifts[i]))
                        .foregroundStyle(colors[i])
                        .annotation(position: .top) { if c.shifts[i] > 0 { Text("\(c.shifts[i])").font(.caption2).foregroundStyle(.secondary) } }
                }
            }
            .chartXAxis { AxisMarks { v in AxisValueLabel { Text(v.as(String.self) ?? "").font(.caption2) } } }
            .frame(height: 140)
        }
    }
}
