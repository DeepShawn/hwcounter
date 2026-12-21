import SwiftUI

struct SingleExamReportView: View {
    @EnvironmentObject var store: Store
    let examId: String
    @State private var share: ShareFile?

    var body: some View {
        Group {
            if let c = store.data.currentClass, let e = c.exams.first(where: { $0.id == examId }) {
                let report = c.singleExamReport(e, store.data.rules.exam)
                AppList {
                    Text(report.subtitle).font(.subheadline).foregroundStyle(.secondary)
                    ForEach(report.tables, id: \.title) { table in
                        ReportSection(table: table)
                    }
                }
                .toolbar {
                    ToolbarItem(placement: .primaryAction) {
                        AppMenu {
                            Button { export(report, excel: true) } label: { Label("Excel 工作簿", systemImage: "tablecells") }
                            Button { export(report, excel: false) } label: { Label("可打印报告（HTML）", systemImage: "printer") }
                        } label: { Label("导出", systemImage: "square.and.arrow.up") }
                    }
                }
            } else { Text("这场考试已被删除") }
        }
        .navigationTitle("单场分析报告")
        .sheet(item: $share) { file in ShareSheet(items: [file.url]) }
    }

    private func export(_ report: SingleExamReport, excel: Bool) {
        let file = FileManager.default.temporaryDirectory.appendingPathComponent(report.fileStem).appendingPathExtension(excel ? "xlsx" : "html")
        do {
            let data = excel ? Xlsx.build(report.sheets) : Data(report.html.utf8)
            try data.write(to: file, options: .atomic)
            share = ShareFile(url: file)
        } catch { store.say("导出失败，\(error.localizedDescription)") }
    }
}

private struct ReportSection: View {
    let table: SingleExamReport.Table

    var body: some View {
        Section {
            if !table.note.isEmpty { Text(table.note).font(.footnote).foregroundStyle(.secondary) }
            if table.rows.isEmpty { Text("暂无符合条件的记录").foregroundStyle(.secondary) }
            ForEach(table.rows.indices, id: \.self) { i in
                let row = table.rows[i]
                VStack(alignment: .leading, spacing: 6) {
                    Text(SingleExamReport.display(row[0])).font(.headline)
                    Text(detail(row)).font(.subheadline).monospacedDigit().foregroundStyle(.secondary)
                    if let index = table.barColumn, let n = row[index].n {
                        ProgressView(value: n, total: max(1, table.rows.compactMap { $0[index].n }.max() ?? 0))
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
            }
        } header: { Text(table.title) }
    }

    private func detail(_ row: SingleExamReport.Row) -> String {
        row.indices.dropFirst().filter { row[$0].v != "" }.map { i in
            "\(table.columns[i]) \(SingleExamReport.display(row[i]))"
        }.joined(separator: "  ·  ")
    }
}
