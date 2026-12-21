import SwiftUI
import Charts

/// 统计页与作业评分的图表（与安卓、Windows 的 StatsCharts.kt、网页 statscharts.js 对应）
enum SC {
    static let good = Color(red: 0.09, green: 0.61, blue: 0.41)
    static let blue = Color(red: 0.20, green: 0.51, blue: 1.0)
    static let teal = Color(red: 0.08, green: 0.64, blue: 0.72)
    static let warn = Color(red: 0.91, green: 0.47, blue: 0.17)
    static let bad = Color(red: 0.90, green: 0.22, blue: 0.30)
    static let gray = Color(red: 0.60, green: 0.64, blue: 0.70)
    static func forPct(_ p: Double) -> Color { p >= 85 ? good : p >= 75 ? blue : p >= 60 ? teal : p >= 40 ? warn : bad }
    static func p0(_ v: Double) -> String { v.isFinite ? "\(Int(v.rounded()))%" : "—" }
    static func md(_ t: Int64) -> String {
        let d = Date(timeIntervalSince1970: Double(t) / 1000)
        let c = Calendar.current.dateComponents([.month, .day], from: d)
        return "\(c.month ?? 0)/\(c.day ?? 0)"
    }
}

private struct SCLegend: View {
    let items: [(Color, String)]
    var body: some View {
        HStack(spacing: 12) {
            ForEach(Array(items.enumerated()), id: \.offset) { _, x in
                HStack(spacing: 4) { Circle().fill(x.0).frame(width: 8, height: 8); Text(x.1).font(.caption).foregroundStyle(.secondary) }
            }
        }
    }
}

private struct ChartCaption: View {
    let text: String
    var body: some View { Text(text).font(.subheadline).foregroundStyle(.secondary).padding(.top, 6) }
}

/// 按人数分段的横条 + 图例
struct ShareStrip: View {
    let parts: [(String, Int, Color)]
    var body: some View {
        let total = parts.reduce(0) { $0 + $1.1 }
        if total > 0 {
            VStack(alignment: .leading, spacing: 8) {
                GeometryReader { geo in
                    HStack(spacing: 0) {
                        ForEach(Array(parts.enumerated()), id: \.offset) { _, p in
                            if p.1 > 0 {
                                ZStack {
                                    Rectangle().fill(p.2)
                                    if p.1 * 8 >= total { Text("\(p.1)").font(.caption2.weight(.semibold)).foregroundStyle(.white) }
                                }
                                .frame(width: geo.size.width * CGFloat(p.1) / CGFloat(total))
                            }
                        }
                    }
                }
                .frame(height: 22)
                .clipShape(RoundedRectangle(cornerRadius: 6))
                VStack(alignment: .leading, spacing: 3) {
                    ForEach(Array(parts.enumerated()), id: \.offset) { _, p in
                        HStack(spacing: 5) {
                            Circle().fill(p.2).frame(width: 8, height: 8)
                            Text("\(p.0) \(p.1) 人 · \(SC.p0(Double(p.1) * 100 / Double(total)))").font(.caption).foregroundStyle(.secondary)
                        }
                    }
                }
            }
            .padding(.vertical, 4)
        }
    }
}

/// 按 10 个百分点分档的直方图（0–100）
struct PctHistogram: View {
    let values: [Double]
    var marker: Double? = nil
    var body: some View {
        let counts: [Int] = (0..<10).map { k in values.filter { min(9, max(0, Int($0 / 10))) == k }.count }
        Chart {
            ForEach(0..<10, id: \.self) { k in
                BarMark(xStart: .value("下限", Double(k * 10) + 0.8), xEnd: .value("上限", Double(k * 10 + 10) - 0.8), y: .value("人数", counts[k]))
                    .foregroundStyle(SC.forPct(Double(k * 10 + 5)))
                    .annotation(position: .top) { if counts[k] > 0 { Text("\(counts[k])").font(.caption2).foregroundStyle(.secondary) } }
            }
            if let m = marker {
                RuleMark(x: .value("平均", m)).foregroundStyle(Color.primary.opacity(0.6)).lineStyle(StrokeStyle(lineWidth: 1.5, dash: [5, 4]))
            }
        }
        .chartXScale(domain: 0.0...100.0)
        .chartXAxis { AxisMarks(values: Array(stride(from: 0.0, through: 100.0, by: 20.0))) }
        .frame(height: 140)
    }
}

// MARK: - 作业评分

private let gradeColors: [Color] = [SC.good, SC.blue, SC.warn, SC.bad]
private let gradeLabels = ["全部完成", "80–100%", "60–80%", "不足 60%"]

extension GradeStat {
    /// 完成度构成（0–100）：全部完成、80–100%、60–80%、不足 60%
    var mix: [Double] { [fullRate, highRate - fullRate, passRate - highRate, lowRate].map { Swift.max(0, $0 * 100) } }
}

/// 单次作业的完成度构成条
struct GradeMixStrip: View {
    let st: GradeStat
    var body: some View {
        let counts = st.mix.map { Int(($0 / 100 * Double(st.count)).rounded()) }
        ShareStrip(parts: (0..<4).map { (gradeLabels[$0], counts[$0], gradeColors[$0]) })
    }
}

private struct SCGradeRow: Identifiable { let id: Int; let key: String; let avg: Double; let full: Double; let low: Double; let mix: [Double] }

/// 作业评分汇总图：完成度走势、每次构成、同学平均完成度分布
struct GradeReportCharts: View {
    let report: GradeReport
    var body: some View {
        let rows: [SCGradeRow] = report.assignments.suffix(16).enumerated().map { i, x in
            SCGradeRow(id: i, key: "\(i + 1). \(x.0.title)", avg: x.1.avg, full: x.1.fullRate * 100, low: x.1.lowRate * 100, mix: x.1.mix)
        }
        VStack(alignment: .leading, spacing: 8) {
            if rows.count >= 2 {
                ChartCaption(text: "完成度走势")
                Chart {
                    ForEach(rows) { r in
                        LineMark(x: .value("次序", r.id), y: .value("比例", r.avg), series: .value("指标", "平均完成度")).foregroundStyle(Color.accentColor)
                        PointMark(x: .value("次序", r.id), y: .value("比例", r.avg)).foregroundStyle(Color.accentColor).symbolSize(24)
                        LineMark(x: .value("次序", r.id), y: .value("比例", r.full), series: .value("指标", "全部完成")).foregroundStyle(SC.good).lineStyle(StrokeStyle(lineWidth: 2, dash: [6, 4]))
                        LineMark(x: .value("次序", r.id), y: .value("比例", r.low), series: .value("指标", "不足 60%")).foregroundStyle(SC.bad).lineStyle(StrokeStyle(lineWidth: 2, dash: [6, 4]))
                    }
                }
                .chartYScale(domain: 0.0...100.0)
                .chartXAxis(.hidden)
                .frame(height: 170)
                SCLegend(items: [(Color.accentColor, "平均完成度"), (SC.good, "全部完成比例"), (SC.bad, "不足 60% 比例")])
            }
            ChartCaption(text: "每次完成度构成")
            Chart {
                ForEach(rows) { r in
                    ForEach(0..<4, id: \.self) { k in
                        BarMark(x: .value("作业", r.key), y: .value("占比", r.mix[k])).foregroundStyle(by: .value("档位", gradeLabels[k]))
                    }
                }
            }
            .chartForegroundStyleScale(domain: gradeLabels, range: gradeColors)
            .chartYScale(domain: 0.0...100.0)
            .chartXAxis(rows.count <= 6 ? .automatic : .hidden)
            .chartLegend(position: .bottom)
            .frame(height: 170)
            if report.students.count >= 2 {
                ChartCaption(text: "同学平均完成度分布（虚线为全班平均 \(gradeText(report.avg))）")
                PctHistogram(values: report.students.map(\.avg), marker: report.avg)
            }
        }
        .padding(.vertical, 6)
    }
}

// MARK: - 统计页：作业概况、考试走势

private struct SCHwRow: Identifiable { let id: Int; let key: String; let parts: [(String, Int)]; let rate: Double }

/// 最近 12 次作业的提交构成与交齐率
struct HomeworkOverviewChart: View {
    let c: SchoolClass
    var body: some View {
        let list = Array(c.assignments.sorted { $0.createdAt < $1.createdAt }.suffix(12))
        let rows: [SCHwRow] = list.enumerated().map { i, a in
            let s = c.summary(a)
            return SCHwRow(id: i, key: "\(i + 1). \(a.title)", parts: [("已交", s.c(.SUBMITTED) + s.c(.EXCELLENT)), ("迟交", s.c(.LATE)), ("缺交", s.c(.MISSING)), ("请假", s.c(.LEAVE))], rate: s.rate * 100)
        }
        let avg = rows.isEmpty ? 0 : rows.map(\.rate).reduce(0, +) / Double(rows.count)
        VStack(alignment: .leading, spacing: 8) {
            Text("最近 \(rows.count) 次作业 · 平均交齐率 \(SC.p0(avg))").font(.subheadline.weight(.semibold))
            Chart {
                ForEach(rows) { r in
                    ForEach(0..<4, id: \.self) { k in
                        BarMark(x: .value("作业", r.key), y: .value("人数", r.parts[k].1)).foregroundStyle(by: .value("状态", r.parts[k].0))
                    }
                }
            }
            .chartForegroundStyleScale(domain: ["已交", "迟交", "缺交", "请假"], range: [SC.good, SC.warn, SC.bad, SC.gray])
            .chartXAxis(rows.count <= 6 ? .automatic : .hidden)
            .chartLegend(position: .bottom)
            .frame(height: 170)
            if rows.count >= 2 {
                ChartCaption(text: "交齐率走势")
                Chart {
                    ForEach(rows) { r in
                        LineMark(x: .value("次序", r.id), y: .value("交齐率", r.rate)).foregroundStyle(Color.accentColor)
                        PointMark(x: .value("次序", r.id), y: .value("交齐率", r.rate)).foregroundStyle(Color.accentColor).symbolSize(24)
                    }
                    RuleMark(y: .value("平均", avg)).foregroundStyle(Color.secondary).lineStyle(StrokeStyle(lineWidth: 1, dash: [4, 4]))
                }
                .chartYScale(domain: 0.0...100.0)
                .chartXAxis(.hidden)
                .frame(height: 140)
                Text("虚线为平均交齐率；从左到右为布置时间先后").font(.caption).foregroundStyle(.secondary)
            }
        }
        .padding(.vertical, 6)
    }
}

private struct SCExamRow: Identifiable { let id: Int; let key: String; let title: String; let date: Int64; let avg: Double; let pass: Double; let excellent: Double; let mix: [Double]; let count: Int }

private let examColors: [Color] = [SC.good, SC.blue, SC.teal, SC.warn, SC.bad]
private let examLabels = ["优秀", "良好", "及格", "不及格", "低分"]

/// 各场考试的得分率走势、成绩构成与同学平均得分率分布
struct ExamOverviewCharts: View {
    let c: SchoolClass
    var body: some View {
        let ids = Set(c.students.map(\.id))
        let exams = Array(c.analysisExams.filter { $0.fullScore > 0 }.sorted { ($0.date, $0.id) < ($1.date, $1.id) }.suffix(12))
        let rows: [SCExamRow] = exams.enumerated().compactMap { i, e in
            let v = e.scores.filter { ids.contains($0.key) && $0.value.isFinite && $0.value >= 0 }.map { $0.value / e.fullScore * 100 }
            guard !v.isEmpty else { return nil }
            let n = Double(v.count)
            func share(_ f: (Double) -> Bool) -> Double { Double(v.filter(f).count) / n * 100 }
            let mix = [share { $0 >= 85 }, share { $0 >= 75 && $0 < 85 }, share { $0 >= 60 && $0 < 75 }, share { $0 >= 40 && $0 < 60 }, share { $0 < 40 }]
            return SCExamRow(id: i, key: "\(i + 1). \(e.title)", title: "\(e.subject) \(e.title)".trimmingCharacters(in: .whitespaces), date: e.date,
                           avg: v.reduce(0, +) / n, pass: share { $0 >= 60 }, excellent: share { $0 >= 85 }, mix: mix, count: v.count)
        }
        var per: [String: [Double]] = [:]
        for e in exams { for (sid, s) in e.scores where ids.contains(sid) && s.isFinite && s >= 0 { per[sid, default: []].append(s / e.fullScore * 100) } }
        let avgs = per.values.map { $0.reduce(0, +) / Double($0.count) }
        let classAvg = avgs.isEmpty ? 0 : avgs.reduce(0, +) / Double(avgs.count)
        return VStack(alignment: .leading, spacing: 8) {
            if let last = rows.last {
                Text("最近一场 \(last.title)：平均 \(SC.p0(last.avg)) · 及格 \(SC.p0(last.pass)) · 优秀 \(SC.p0(last.excellent)) · \(last.count) 人").font(.subheadline.weight(.semibold))
            }
            if rows.count >= 2 {
                ChartCaption(text: "得分率走势")
                Chart {
                    ForEach(rows) { r in
                        LineMark(x: .value("场次", r.id), y: .value("比例", r.avg), series: .value("指标", "平均得分率")).foregroundStyle(Color.accentColor)
                        PointMark(x: .value("场次", r.id), y: .value("比例", r.avg)).foregroundStyle(Color.accentColor).symbolSize(24)
                        LineMark(x: .value("场次", r.id), y: .value("比例", r.pass), series: .value("指标", "及格率")).foregroundStyle(SC.good).lineStyle(StrokeStyle(lineWidth: 2, dash: [6, 4]))
                        LineMark(x: .value("场次", r.id), y: .value("比例", r.excellent), series: .value("指标", "优秀率")).foregroundStyle(SC.teal).lineStyle(StrokeStyle(lineWidth: 2, dash: [6, 4]))
                    }
                    RuleMark(y: .value("及格线", 60)).foregroundStyle(SC.warn.opacity(0.5)).lineStyle(StrokeStyle(lineWidth: 1, dash: [3, 4]))
                }
                .chartYScale(domain: 0.0...100.0)
                .chartXAxis { AxisMarks(values: rows.map(\.id)) { v in AxisGridLine(); AxisValueLabel { Text(SC.md(rows[min(rows.count - 1, max(0, v.as(Int.self) ?? 0))].date)).font(.caption2) } } }
                .frame(height: 180)
                SCLegend(items: [(Color.accentColor, "平均得分率"), (SC.good, "及格率"), (SC.teal, "优秀率")])
            }
            if !rows.isEmpty {
                ChartCaption(text: "各场成绩构成")
                Chart {
                    ForEach(rows) { r in
                        ForEach(0..<5, id: \.self) { k in
                            BarMark(x: .value("考试", r.key), y: .value("占比", r.mix[k])).foregroundStyle(by: .value("档位", examLabels[k]))
                        }
                    }
                }
                .chartForegroundStyleScale(domain: examLabels, range: examColors)
                .chartYScale(domain: 0.0...100.0)
                .chartXAxis(rows.count <= 6 ? .automatic : .hidden)
                .chartLegend(position: .bottom)
                .frame(height: 170)
                Text("优秀 ≥85%，良好 75–85%，及格 60–75%，不及格 40–60%，低分 <40%").font(.caption).foregroundStyle(.secondary)
            }
            if avgs.count >= 2 {
                ChartCaption(text: "同学平均得分率分布（虚线为全班平均 \(SC.p0(classAvg))）")
                PctHistogram(values: avgs, marker: classAvg)
            }
        }
        .padding(.vertical, 6)
    }
}
