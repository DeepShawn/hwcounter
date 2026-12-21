import SwiftUI

/// 作业评分：给同学打完成度（0–100%），统计参考考试，但只看完成度（不排名次、不加减积分）
struct GradingView: View {
    @EnvironmentObject var store: Store
    @Environment(\.dismiss) var dismiss
    let assignmentId: String
    @State private var mode = 0

    var body: some View {
        if let c = store.data.currentClass, let a = c.assignments.first(where: { $0.id == assignmentId }) {
            let g = a.gradeStat(c.students)
            let sorted = c.students.sorted { compareStudentNumbers($0.no, $1.no) < 0 }
            let rows = sorted.compactMap { s in a.gradeOf(s.id).map { (s, $0) } }.sorted { $0.1 > $1.1 }
            let leave = sorted.filter { a.status($0.id) == .LEAVE }
            let none = sorted.filter { a.status($0.id) != .LEAVE && a.gradeOf($0.id) == nil }
            let pending = sorted.filter { [.SUBMITTED, .EXCELLENT, .LATE].contains(a.status($0.id)) && a.gradeOf($0.id) == nil }.map(\.id)
            AppList {
                Section {
                    HStack {
                        stat("平均完成度", g.count == 0 ? "—" : gradeText(g.avg))
                        stat("中位数", g.count == 0 ? "—" : gradeText(g.median))
                        stat("最高", g.count == 0 ? "—" : gradeText(g.max))
                        stat("最低", g.count == 0 ? "—" : gradeText(g.min))
                    }
                    HStack {
                        stat("全部完成", pctText(g.fullRate))
                        stat("完成≥80%", pctText(g.highRate))
                        stat("完成≥60%", pctText(g.passRate))
                        stat("不足60%", pctText(g.lowRate))
                    }
                } header: {
                    Text("\(a.title)\(a.subject.isEmpty ? "" : " · \(a.subject)") · 只看完成度，不加减积分")
                } footer: {
                    Text("已评 \(g.count) 人\(g.ungraded > 0 ? " · 未评 \(g.ungraded) 人" : "")\(g.leave > 0 ? " · 请假 \(g.leave) 人不计" : "") · 标准差 \(fmtNum(g.std))")
                }
                if g.count > 0 {
                    let first = max(0, (g.bins.firstIndex { $0.1 > 0 } ?? 0) - 1)
                    Section("完成度构成与分布") { GradeMixStrip(st: g); GradeBars(bins: Array(g.bins[first...])) }
                }
                if !store.readOnly {
                    AppSegmented("评分视图", selection: $mode, options: [(0, "完成度统计"), (1, "录入完成度")])
                }
                if mode == 1 && !store.readOnly {
                    Section {
                        if !pending.isEmpty {
                            Button("已交未评分的记为 100%（\(pending.count) 人）") { store.setGrades(a.id, pending, 100); store.say("已把 \(pending.count) 人记为完成 100%") }
                        }
                        ForEach(sorted) { s in GradeRow(assignment: a, student: s) }
                    } header: { Text("录入完成度 0–100%（输入后按回车保存）") }
                    Section {
                        if !a.grades.isEmpty {
                            Button("清除全部评分", role: .destructive) { store.setGrades(a.id, Array(a.grades.keys), nil); store.say("已清除全部评分") }
                        }
                        Button("关闭作业评分") {
                            store.editAssignment(a.id) { $0.graded = false }; store.say("已关闭「\(a.title)」的作业评分"); dismiss()
                        }
                    } footer: { Text("关闭后评分记录会保留，重新开启即可恢复") }
                } else {
                    Section("完成度 · \(rows.count) 人") {
                        if rows.isEmpty { Text(store.readOnly ? "还没有评分" : "还没有评分：切到“录入完成度”给同学打分").foregroundStyle(.secondary) }
                        ForEach(rows, id: \.0.id) { r in
                            HStack {
                                VStack(alignment: .leading) {
                                    Text(r.0.name)
                                    Text("\(r.0.no) · \(a.status(r.0.id).label)").font(.caption).foregroundStyle(.secondary)
                                }
                                Spacer()
                                Text(gradeText(r.1)).font(.headline).foregroundStyle(r.1 >= 85 ? Color.green : r.1 < 60 ? Color.red : Color.primary)
                            }
                        }
                    }
                    if !none.isEmpty { Section("未评分 · \(none.count) 人") { Text(none.map(\.name).joined(separator: "、")).foregroundStyle(.secondary) } }
                    if !leave.isEmpty { Section("请假不计 · \(leave.count) 人") { Text(leave.map(\.name).joined(separator: "、")).foregroundStyle(.secondary) } }
                }
            }
            .navigationTitle("作业评分")
        } else {
            EmptyHint(emoji: "🗂️", title: "这次作业已被删除", detail: "")
        }
    }

    private func pctText(_ x: Double) -> String { "\(Int((x * 100).rounded()))%" }

    private func stat(_ label: String, _ value: String) -> some View {
        VStack(spacing: 2) { Text(value).font(.title3.bold()).lineLimit(1).minimumScaleFactor(0.7); Text(label).font(.caption).foregroundStyle(.secondary).lineLimit(1) }.frame(maxWidth: .infinity)
    }
}

/// 完成度分布柱状图
private struct GradeBars: View {
    let bins: [(String, Int)]
    var body: some View {
        let top = max(1, bins.map(\.1).max() ?? 1)
        HStack(alignment: .bottom, spacing: 6) {
            ForEach(Array(bins.enumerated()), id: \.offset) { _, b in
                VStack(spacing: 4) {
                    Text(b.1 > 0 ? "\(b.1)" : "").font(.caption2).foregroundStyle(.secondary)
                    RoundedRectangle(cornerRadius: 4).fill(Color.accentColor.opacity(0.85))
                        .frame(height: max(2, CGFloat(b.1) / CGFloat(top) * 90))
                    Text(b.0.components(separatedBy: "–").first ?? b.0).font(.caption2).foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity)
            }
        }
        .frame(height: 130, alignment: .bottom)
        .padding(.vertical, 6)
    }
}

/// 一位同学的完成度：输入后回车保存；请假的同学不评分
struct GradeRow: View {
    @EnvironmentObject var store: Store
    let assignment: Assignment
    let student: Student
    @State private var text = ""
    @FocusState private var focused: Bool

    var body: some View {
        let leave = assignment.status(student.id) == .LEAVE
        let cur = assignment.grades[student.id]
        HStack {
            VStack(alignment: .leading) {
                Text(student.name)
                Text("\(student.no) · \(assignment.status(student.id).label)").font(.caption).foregroundStyle(.secondary)
            }
            Spacer()
            if leave {
                Text("请假不计").font(.caption.weight(.semibold)).padding(.horizontal, 8).padding(.vertical, 4).background(Color.gray.opacity(0.15), in: Capsule()).foregroundStyle(.secondary)
            } else {
                TextField("—", text: $text).keyboardType(.decimalPad).multilineTextAlignment(.trailing).frame(width: 80).appRoundedField()
                    .focused($focused).onSubmit(commit)
                    .onChange(of: focused) { f in if !f { commit() } }
                Button("100%") { store.setGrades(assignment.id, [student.id], 100) }.appButton(.glass).controlSize(.small)
            }
        }
        .onAppear { text = cur.map(fmtNum) ?? "" }
        .onChange(of: cur) { v in if !focused { text = v.map(fmtNum) ?? "" } }
    }

    private func commit() {
        let t = text.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: "，", with: ".").replacingOccurrences(of: "%", with: "")
        let cur = assignment.grades[student.id]
        if t.isEmpty { if cur != nil { store.setGrades(assignment.id, [student.id], nil) }; return }
        guard let x = Double(t), x >= 0, x <= 100 else { text = cur.map(fmtNum) ?? ""; return }
        if x != cur { store.setGrades(assignment.id, [student.id], x) }
    }
}

/// 统计页的作业评分汇总
struct GradeReportSection: View {
    let report: GradeReport
    var body: some View {
        Section {
            GradeReportCharts(report: report)
            ForEach(Array(report.assignments.suffix(8).reversed().enumerated()), id: \.offset) { _, x in
                HStack {
                    Text(x.0.title).lineLimit(1)
                    Spacer()
                    Text("\(x.1.count) 人 · ").font(.caption).foregroundStyle(.secondary)
                    Text(gradeText(x.1.avg)).font(.headline).foregroundStyle(x.1.avg >= 85 ? Color.green : x.1.avg < 60 ? Color.red : Color.primary)
                }
            }
            if !report.low.isEmpty {
                Text("平均完成度不足 60%：" + report.low.prefix(20).map { "\($0.student.name) \(gradeText($0.avg))" }.joined(separator: "、")).font(.callout)
            }
            if !report.top.isEmpty {
                Text("平均完成度 ≥95%：" + report.top.prefix(30).map(\.student.name).joined(separator: "、")).font(.callout).foregroundStyle(.secondary)
            }
        } header: {
            Text("作业评分 · \(report.assignments.count) 次 · 平均完成度 \(gradeText(report.avg))")
        } footer: { Text("评分只看完成度，不加减积分") }
    }
}
