import SwiftUI

struct ScoreRequest: Identifiable {
    let id = newId()
    let classId: String
    let studentIds: [String]
}

private struct ScoreValueRequest: Identifiable {
    let id = newId()
    let classId: String?
    let studentIds: [String]
    var startMode = 0
    var startsToday = false
}

struct ScoresView: View {
    @EnvironmentObject var store: Store
    @Environment(\.liquidAppearance) private var appearance
    @State private var scoreRequest: ScoreRequest? = nil
    @State private var selecting = false
    @State private var selected: Set<String> = []
    @State private var exportURL: URL? = nil
    @State private var scoreValueRequest: ScoreValueRequest? = nil
    @State private var showRecharges = false
    @State private var showReset = false
    @AppStorage("scoresSortByNo") private var byNumber = false

    var body: some View {
        Group {
            if let c = store.data.currentClass, !c.students.isEmpty {
                let ranked = c.stats(store.data.rules).sorted { $0.score > $1.score }
                let stats = byNumber ? ranked.sorted { compareStudentNumbers($0.student.no, $1.student.no) < 0 } : ranked
                let ranks = Dictionary(uniqueKeysWithValues: ranked.enumerated().map { ($0.element.id, $0.offset + 1) })
                let picked = c.students.filter { selected.contains($0.id) }
                AppList {
                    Section {
                        podium(Array(ranked.prefix(3)))
                        Text("基准分：\(fmtNum(store.data.rules.initial))").font(.caption).foregroundStyle(.secondary)
                    }
                    Section {
                        AppSegmented("积分排序", selection: $byNumber, options: [(false, "按积分"), (true, "按学号")])
                    }
                    Section(selecting ? "点击学生选择或取消" : byNumber ? "学号升序（行首为积分名次）" : "排行（点学生加减分）") {
                        ForEach(Array(stats.enumerated()), id: \.element.id) { i, st in
                            Button {
                                if selecting {
                                    if selected.contains(st.id) { selected.remove(st.id) } else { selected.insert(st.id) }
                                } else { scoreRequest = ScoreRequest(classId: c.id, studentIds: [st.id]) }
                            } label: { row(ranks[st.id] ?? i + 1, st) }
                            .appButton(.row)
                            .listRowBackground(selecting && selected.contains(st.id) ? Color.accentColor.opacity(0.12) : appearance.enabled ? appearance.panel : Color(uiColor: .secondarySystemGroupedBackground))
                            .accessibilityValue(selecting ? (selected.contains(st.id) ? "已选" : "未选") : fmtNum(st.score))
                        }
                    }
                }
                .toolbar {
                    ToolbarItem(placement: .primaryAction) {
                        HStack {
                            if !store.readOnly {
                                Button(selecting ? "退出多选" : "多选") { selecting.toggle(); selected.removeAll() }
                                AppMenu {
                                    Button("修改基准分") { scoreValueRequest = ScoreValueRequest(classId: nil, studentIds: []) }
                                    Button("积分重置") { showReset = true }
                                        .disabled(selecting)
                                    Button("重置记录（\(c.recharges.count)）") { showRecharges = true }
                                        .disabled(c.recharges.isEmpty)
                                } label: { Label("分数设置", systemImage: "ellipsis.circle") }
                            }
                            Button { exportURL = Exporter.classCSV(c, store.data.rules) } label: { Label("导出统计表", systemImage: "tablecells") }
                        }
                    }
                }
                .safeAreaInset(edge: .bottom) {
                    if selecting && !store.readOnly {
                        VStack(spacing: 8) {
                            HStack {
                                Text("已选 \(picked.count) 人").font(.headline)
                                Spacer()
                                Button("全选") { selected = Set(c.students.map(\.id)) }
                                Button("清空") { selected.removeAll() }
                                Button("取消") { cancelSelection() }
                            }
                            Button {
                                scoreRequest = ScoreRequest(classId: c.id, studentIds: picked.map(\.id))
                            } label: { Text("批量加减分").frame(maxWidth: .infinity) }
                            .appButton(.filled)
                            .disabled(picked.isEmpty)
                            Button("积分重置") { scoreValueRequest = ScoreValueRequest(classId: c.id, studentIds: picked.map(\.id)) }
                                .disabled(picked.isEmpty)
                        }
                        .padding().appBarSurface()
                    }
                }
            } else {
                EmptyHint(emoji: "⭐️", title: "还没有学生", detail: "导入名单后，交作业情况会自动换算成积分")
            }
        }
        .liquidPage()
        .navigationTitle("积分")
        .navigationDestination(isPresented: $showReset) { PointsResetView() }
        .sheet(item: $scoreRequest) { request in
            let students = store.data.classes.first(where: { $0.id == request.classId })?.students.filter { request.studentIds.contains($0.id) } ?? []
            ScoreSheet(students: students, classId: request.classId) { cancelSelection() }
        }
        .sheet(item: Binding(get: { exportURL.map { ShareFile(url: $0) } }, set: { exportURL = $0?.url })) { f in ShareSheet(items: [f.url]) }
        .sheet(item: $scoreValueRequest) { request in
            ScoreValueSheet(request: request, initial: store.data.rules.initial) { cancelSelection() }
        }
        .sheet(isPresented: $showRecharges) { RechargeHistorySheet() }
        .onChange(of: store.data.currentClass?.id) { _ in cancelSelection(); scoreRequest = nil; scoreValueRequest = nil; showReset = false }
        .onChange(of: store.readOnly) { _ in cancelSelection(); scoreRequest = nil; scoreValueRequest = nil }
    }

    private func cancelSelection() { selecting = false; selected.removeAll() }

    private func podium(_ top: [SchoolClass.Stat]) -> some View {
        HStack(alignment: .bottom, spacing: 16) {
            ForEach(Array(top.enumerated()), id: \.element.id) { i, st in
                VStack(spacing: 6) {
                    Image(systemName: "medal").font(.system(size: 34)).foregroundStyle([Color(red: 0.91, green: 0.64, blue: 0), Color(red: 0.6, green: 0.64, blue: 0.7), Color(red: 0.75, green: 0.48, blue: 0.23)][i])
                    Text(st.student.name).font(.headline)
                    Text(fmtNum(st.score)).font(.title2.bold().monospacedDigit()).foregroundStyle(Color.accentColor)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 10)
            }
        }
    }

    private func row(_ rank: Int, _ st: SchoolClass.Stat) -> some View {
        HStack(spacing: 12) {
            if selecting {
                Image(systemName: selected.contains(st.id) ? "checkmark.circle.fill" : "circle")
                    .foregroundStyle(selected.contains(st.id) ? Color.accentColor : Color.secondary).frame(width: 28)
            } else {
                Text("\(rank)").font(.callout.monospacedDigit()).foregroundStyle(.secondary).frame(width: 28)
            }
            VStack(alignment: .leading, spacing: 2) {
                Text("\(st.student.name)").font(.headline)
                Text("\(st.student.no) · 交 \(st.submitted) · 迟 \(st.late) · 缺 \(st.missing)").font(.caption).foregroundStyle(.secondary)
            }
            Spacer()
            Text(fmtNum(st.score)).font(.title3.bold().monospacedDigit())
        }
        .contentShape(Rectangle())
    }
}

private struct PointsResetView: View {
    @EnvironmentObject private var store: Store
    @State private var timing = ResetTiming.today
    @State private var request: ScoreValueRequest?
    @State private var history = false
    @State private var editingSchedule = false

    private enum ResetTiming: Int, CaseIterable {
        case today, assignment, monthly

        var label: String { ["从今天", "按作业或日期", "每月"][rawValue] }
        var action: String { ["立即重置", "选择作业或日期", "设置每月重置"][rawValue] }
    }

    var body: some View {
        AppForm {
            if let classroom = store.data.currentClass {
                let schedule = classroom.autoReset.flatMap { $0.enabled ? $0 : nil }
                let target = schedule?.target ?? store.data.rules.initial
                Section("本轮积分") {
                    TimelineView(.periodic(from: .now, by: 60)) { context in
                        round(classroom, schedule: schedule, date: context.date)
                    }
                }
                Section {
                    EffortRail(title: "重置方式", labels: ResetTiming.allCases.map(\.label), index: Binding(
                        get: { timing.rawValue }, set: { if let mode = ResetTiming(rawValue: $0) { timing = mode } }
                    ))
                    Text(detail(target: target, schedule: schedule)).font(.callout).foregroundStyle(.secondary)
                    if !store.readOnly {
                        Button(timing.action) { choose(classroom) }
                            .appButton(.filled)
                            .disabled(timing != .monthly && classroom.students.isEmpty)
                    }
                } header: {
                    Text("重置方式")
                } footer: {
                    Text("作业状态、加减分、未交次数和备注保留。可在重置记录中撤销。")
                }
                Section("重置记录") {
                    let recent = classroom.recharges.sorted { ($0.start, $0.time) > ($1.start, $1.time) }.prefix(4)
                    if recent.isEmpty { Text("还没有重置记录").foregroundStyle(.secondary) }
                    ForEach(Array(recent)) { reset in
                        Button { history = true } label: {
                            VStack(alignment: .leading, spacing: 4) {
                                Text("重置为 \(fmtNum(reset.target)) 分" + (reset.id.hasPrefix("auto-") ? " · 每月定期" : ""))
                                Text("\(reset.startLabel) · \(reset.studentIds.count) 人").font(.caption).foregroundStyle(.secondary)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                        }.appButton(.row)
                    }
                    if !recent.isEmpty { Button("查看全部 \(classroom.recharges.count) 次") { history = true } }
                }
            }
        }
        .navigationTitle("积分重置")
        .sheet(item: $request) { request in
            let reset = store.data.currentClass?.autoReset
            ScoreValueSheet(request: request, initial: reset?.enabled == true ? reset?.target ?? store.data.rules.initial : store.data.rules.initial) {}
        }
        .sheet(isPresented: $history) { RechargeHistorySheet() }
        .sheet(isPresented: $editingSchedule) {
            if let classroom = store.data.currentClass {
                MonthlyResetSheet(classroom: classroom, initial: store.data.rules.initial)
            }
        }
    }

    private func choose(_ classroom: SchoolClass) {
        guard !store.readOnly else { return }
        if timing == .monthly {
            editingSchedule = true
        } else {
            let mode = classroom.assignments.isEmpty ? 2 : 1
            request = ScoreValueRequest(classId: classroom.id, studentIds: classroom.students.map(\.id),
                                        startMode: timing == .today ? 0 : mode, startsToday: timing == .today)
        }
    }

    private func detail(target: Double, schedule: AutoReset?) -> String {
        switch timing {
        case .today: "从今天 0 点起重新计分，全班起始分为 \(fmtNum(target)) 分。"
        case .assignment: "从指定作业（含）或某天 0 点起重新计分，可先预览分数。"
        case .monthly:
            if let schedule { "每月 \(schedule.day) 日 0 点将全班重置为 \(fmtNum(schedule.target)) 分。" }
            else { "每月指定日期 0 点自动重置全班积分。" }
        }
    }

    private func round(_ classroom: SchoolClass, schedule: AutoReset?, date: Date) -> some View {
        let now = Int64(date.timeIntervalSince1970 * 1000)
        let last = classroom.recharges.filter { $0.studentIds.count * 2 >= max(1, classroom.students.count) && $0.start <= now }
            .max { ($0.start, $0.time) < ($1.start, $1.time) }
        let start = last?.start ?? classroom.assignments.map(\.createdAt).min() ?? schedule?.since ?? now
        let startDate = Date(timeIntervalSince1970: Double(start) / 1000)
        let calendar = Calendar.current
        let today = calendar.startOfDay(for: date)
        let elapsed = calendar.dateComponents([.day], from: calendar.startOfDay(for: startDate), to: today).day ?? 0
        return VStack(alignment: .leading, spacing: 9) {
            HStack {
                Text("已进行 \(max(0, elapsed) + 1) 天").font(.headline)
                Spacer()
                if let last { Text("起始分 \(fmtNum(last.target))").foregroundStyle(.secondary) }
            }
            if let schedule, let next = schedule.next(after: now, calendar: calendar) {
                let nextDate = Date(timeIntervalSince1970: Double(next) / 1000)
                let remaining = calendar.dateComponents([.day], from: today, to: calendar.startOfDay(for: nextDate)).day ?? 0
                let progress = min(1, max(0, Double(now - start) / Double(max(1, next - start))))
                ProgressView(value: progress).tint(progress >= 0.85 ? Color.red : Color.accentColor)
                    .accessibilityLabel("本轮积分进度")
                Text("\(remaining) 天后重置 · \(fmtDate(nextDate)) 0:00 · \(fmtNum(schedule.target)) 分")
                    .font(.callout).foregroundStyle(.secondary)
            } else {
                Text("未开启每月重置").font(.callout).foregroundStyle(.secondary)
            }
            Text("从 \(fmtDate(startDate)) 起").font(.caption).foregroundStyle(.secondary)
        }
        .padding(.vertical, 5)
    }
}

private struct MonthlyResetSheet: View {
    @EnvironmentObject private var store: Store
    @Environment(\.dismiss) private var dismiss
    let classId: String
    @State private var enabled: Bool
    @State private var target: String
    @State private var day: Int
    @State private var note: String

    init(classroom: SchoolClass, initial: Double) {
        classId = classroom.id
        let schedule = classroom.autoReset
        _enabled = State(initialValue: schedule?.enabled ?? false)
        _target = State(initialValue: fmtNum(schedule?.target ?? initial))
        _day = State(initialValue: min(28, max(1, schedule?.day ?? 1)))
        _note = State(initialValue: schedule?.note ?? "每月定期重置")
    }

    var body: some View {
        let value = Double(target.trimmingCharacters(in: .whitespacesAndNewlines))
        NavigationStack {
            AppForm {
                Section {
                    Toggle("开启每月重置", isOn: $enabled)
                    if enabled {
                        AppStepper("每月 \(day) 日", value: $day, in: 1...28)
                        TextField("重置分数", text: $target).keyboardType(.numbersAndPunctuation).appRoundedField()
                        TextField("备注", text: $note).appRoundedField()
                    }
                }
                Section {
                    Button("保存计划") {
                        guard !store.readOnly, store.data.classes.contains(where: { $0.id == classId }) else { return }
                        let message = note.trimmingCharacters(in: .whitespacesAndNewlines)
                        store.updateClass(classId) { classroom in
                            let previous = classroom.autoReset
                            var schedule = AutoReset(enabled: enabled, target: value ?? previous?.target ?? store.data.rules.initial,
                                                     day: day, note: message.isEmpty ? "每月定期重置" : message)
                            if let previous {
                                schedule.skipped = previous.skipped
                                if previous.enabled && enabled && previous.day == day { schedule.since = previous.since }
                            }
                            classroom.autoReset = schedule
                        }
                        store.applyAutoResets()
                        store.say(enabled ? "已设置每月 \(day) 日重置" : "已关闭每月定期重置")
                        dismiss()
                    }
                    .appButton(.filled)
                    .disabled(store.readOnly || (enabled && value?.isFinite != true))
                }
            }
            .navigationTitle("每月定期重置")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
    }
}

private struct ScoreValueSheet: View {
    @EnvironmentObject var store: Store
    @Environment(\.dismiss) var dismiss
    let request: ScoreValueRequest
    let onSaved: () -> Void
    @State private var text: String
    @State private var note = ""
    @State private var startMode = 0
    @State private var startAssignment = ""
    @State private var startDay = Calendar.current.startOfDay(for: Date())
    @State private var preview: [SchoolClass.Stat] = []

    init(request: ScoreValueRequest, initial: Double, onSaved: @escaping () -> Void) {
        self.request = request; self.onSaved = onSaved
        _text = State(initialValue: fmtNum(initial))
        _startMode = State(initialValue: request.startMode)
    }

    var body: some View {
        let editingBase = request.classId == nil
        let targets = store.data.classes.first(where: { $0.id == request.classId })?.students.filter { request.studentIds.contains($0.id) } ?? []
        let value = Double(text.trimmingCharacters(in: .whitespacesAndNewlines))
        NavigationStack {
            AppForm {
                Section {
                    Text(editingBase ? "适用于所有班级。历史加减分继续计入。" : "作业与加减分从所选时间起按新的基准分累计。重置记录可以撤销。")
                        .font(.callout).foregroundStyle(.secondary)
                    TextField(editingBase ? "基准分" : "重置为", text: $text)
                        .keyboardType(.numbersAndPunctuation)
                    if !editingBase { TextField("备注（可选，如：期中重新计分）", text: $note) }
                }
                if request.startsToday {
                    Text("今天 0 点起，全班重新计分").foregroundStyle(.secondary)
                } else if !editingBase, let cls = store.data.classes.first(where: { $0.id == request.classId }) {
                    let assigns = cls.assignments.sorted { $0.createdAt > $1.createdAt }
                    Section("从什么时候起重新计分") {
                        AppSegmented("生效时间", selection: $startMode,
                                     options: [(0, "立即")] + (assigns.isEmpty ? [] : [(1, "从某次作业起")]) + [(2, "从某一天起")])
                        if startMode == 1 {
                            AppChoices("选择作业（含该作业）", selection: $startAssignment,
                                       options: assigns.map { ($0.id, "\(fmtDate($0.date)) \($0.subject) \($0.title)") })
                        } else if startMode == 2 {
                            AppDateField("选择日期（当天 0 点起）", selection: $startDay, displayedComponents: .date)
                        }
                    }
                }
                if !editingBase {
                    Section("已选 \(targets.count) 人") { Text(targets.map { "\($0.no) \($0.name)" }.joined(separator: "、")) }
                    Section {
                        Button("预览重置后的积分") {
                            guard let value, value.isFinite,
                                  let classroom = store.data.classes.first(where: { $0.id == request.classId }), canReset(classroom) else { return }
                            let ids = Set(targets.map(\.id))
                            let rules = store.data.rules
                            preview = classroom.recharging(rules, ids: Array(ids), target: value, note: note,
                                                           effectiveAt: effectiveDay, assignmentId: selectedAssignment)
                                .stats(rules).filter { ids.contains($0.id) }
                        }.appButton(.glass)
                            .disabled(value?.isFinite != true || targets.isEmpty || !validTiming)
                    }
                    if !preview.isEmpty {
                        Section("重置后") {
                            ForEach(preview) { row in
                                HStack { Text(row.student.name); Spacer(); Text(fmtNum(row.score)).monospacedDigit() }
                            }
                        }
                    }
                }
                Section {
                    Button(editingBase ? "保存" : "确认重置") {
                        guard !store.readOnly, let value, value.isFinite else { return }
                        if let classId = request.classId {
                            guard !targets.isEmpty, let classroom = store.data.classes.first(where: { $0.id == classId }), canReset(classroom) else { return }
                            store.rechargeScores(targets.map(\.id), target: value, note: note, classId: classId,
                                                 effectiveAt: effectiveDay, assignmentId: selectedAssignment)
                            store.say("已为 \(targets.count) 人重置为 \(fmtNum(value)) 分，历史记录已保留")
                        } else {
                            store.update { var rules = $0.rules; rules.initial = value; $0.rules = rules }
                            store.say("基准分已改为 \(fmtNum(value))，历史记录已保留")
                        }
                        onSaved(); dismiss()
                    }
                    .appButton(.filled)
                    .disabled(store.readOnly || value?.isFinite != true || (!editingBase && (targets.isEmpty || !validTiming)))
                }
            }
            .navigationTitle(editingBase ? "修改基准分" : request.startsToday ? "从今天开始重置" : "积分重置")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
        .onChange(of: text) { _ in preview = [] }
        .onChange(of: startMode) { _ in preview = [] }
        .onChange(of: startAssignment) { _ in preview = [] }
        .onChange(of: startDay) { _ in preview = [] }
        .onChange(of: store.data.currentClass?.assignments.map(\.id)) { _ in selectAvailableAssignment() }
        .onAppear { selectAvailableAssignment() }
    }

    private var selectedAssignment: String? { startMode == 1 ? startAssignment : nil }
    private var validTiming: Bool { startMode != 1 || !startAssignment.isEmpty }

    private var effectiveDay: Int64? {
        guard startMode == 2 || request.startsToday else { return nil }
        let date = request.startsToday ? Date() : startDay
        return Int64(Calendar.current.startOfDay(for: date).timeIntervalSince1970 * 1000)
    }

    private func canReset(_ classroom: SchoolClass) -> Bool {
        guard let selectedAssignment else { return true }
        return classroom.assignments.contains { $0.id == selectedAssignment }
    }

    private func selectAvailableAssignment() {
        let assignments = store.data.classes.first(where: { $0.id == request.classId })?.assignments ?? []
        if !assignments.contains(where: { $0.id == startAssignment }) {
            startAssignment = assignments.max(by: { $0.createdAt < $1.createdAt })?.id ?? ""
        }
        if assignments.isEmpty && startMode == 1 { startMode = 2 }
    }
}

struct ScoreSheet: View {
    @EnvironmentObject var store: Store
    @Environment(\.dismiss) var dismiss
    let students: [Student]
    let classId: String
    var onSaved: () -> Void = {}
    var initialReason: String = ""
    @State private var delta = 1.0
    @State private var reason = ""

    var body: some View {
        let classroom = store.data.classes.first { $0.id == classId }
        let studentId = students.count == 1 ? students.first?.id : nil
        let entries = (classroom?.scores ?? []).filter { $0.studentId == studentId }.sorted { $0.time > $1.time }
        NavigationStack {
            AppForm {
                if students.count > 1 {
                    Section("已选 \(students.count) 人（每人应用相同分值）") {
                        Text(students.map { "\($0.no) \($0.name)" }.joined(separator: "、"))
                    }
                }
                if !store.readOnly {
                    Section("加减分") {
                        HStack {
                            ForEach([-2.0, -1, 1, 2, 5], id: \.self) { d in
                                Button(signed(d)) { delta = d }
                                    .appButton(.glass)
                                    .tint(delta == d ? (d > 0 ? Color.green : Color.red) : Color.gray)
                            }
                        }
                        AppStepper("分值 \(signed(delta))", value: $delta, in: -20...20, step: 0.5)
                        TextField("原因", text: $reason)
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack {
                                ForEach(store.data.quickReasons, id: \.self) { r in
                                    Button(r) { reason = r }.appButton(.glass).font(.caption)
                                }
                            }
                        }
                        Button {
                            guard !store.readOnly, !students.isEmpty, delta.isFinite, delta != 0 else { return }
                            let trimmed = reason.trimmingCharacters(in: .whitespacesAndNewlines)
                            store.addScore(students.map(\.id), delta, trimmed.isEmpty ? (delta > 0 ? "加分" : "扣分") : trimmed, classId: classId)
                            store.say("\(students.count == 1 ? students[0].name : "\(students.count) 人") \(signed(delta))")
                            onSaved()
                            dismiss()
                        } label: { Text("确定 \(signed(delta))").frame(maxWidth: .infinity) }
                        .appButton(.filled)
                        .disabled(delta == 0 || students.isEmpty)
                    }
                }
                if students.count == 1 { Section("记录") {
                    if entries.isEmpty { Text("还没有手动加减分").foregroundStyle(.secondary) }
                    ForEach(entries) { e in
                        HStack {
                            Text(e.reason)
                            Spacer()
                            Text(fmtDate(Date(timeIntervalSince1970: Double(e.time) / 1000))).font(.caption).foregroundStyle(.secondary)
                            Text(signed(e.delta)).bold().foregroundStyle(e.delta >= 0 ? .green : .red)
                        }
                        .swipeActions { if !store.readOnly { Button(role: .destructive) { store.removeScore(e.id) } label: { Label("删除", systemImage: "trash") } } }
                    }
                } }
                if let classroom, let studentId { leaderPenaltyHistory(classroom, studentId: studentId) }
            }
            .navigationTitle(students.count == 1 ? "\(students[0].no) \(students[0].name)" : "给 \(students.count) 人加减分")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("关闭") { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
        .onAppear { reason = initialReason }
    }

    @ViewBuilder private func leaderPenaltyHistory(_ classroom: SchoolClass, studentId: String) -> some View {
        let sources = classroom.leaderPenaltySources(store.data.rules)[studentId] ?? [:]
        let deductions = sources.mapValues { xs in xs.reduce(0.0) { $0 + $1.points } }
        if !deductions.isEmpty {
            let latestReset = classroom.latestRecharges()[studentId]
            let assignments = classroom.assignments.filter { deductions[$0.id] != nil }.sorted { $0.createdAt > $1.createdAt }
            Section("组长惩罚积分") {
                ForEach(assignments) { assignment in
                    let counts = latestReset?.counts(assignment.createdAt) ?? true
                    HStack {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(assignment.title)
                            Text(fmtDate(assignment.date) + (counts ? "" : " · 重置前")).font(.caption).foregroundStyle(.secondary)
                            Text(classroom.leaderPenaltyNote(sources[assignment.id] ?? [])).font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                        Text(signed(deductions[assignment.id] ?? 0)).font(.callout.bold().monospacedDigit()).foregroundStyle(.red)
                    }
                    .opacity(counts ? 1 : 0.6)
                }
            }
        }
    }
}

/// 积分重置记录：查看每次重置（时间、分数、人员与重置前分数），可撤销
private struct RechargeHistorySheet: View {
    @EnvironmentObject var store: Store
    @Environment(\.dismiss) var dismiss

    var body: some View {
        NavigationStack {
            AppList {
                if let c = store.data.currentClass {
                    let names = Dictionary(uniqueKeysWithValues: c.students.map { ($0.id, $0.name) })
                    if c.recharges.isEmpty { Text("暂无重置记录").foregroundStyle(.secondary) }
                    ForEach(c.recharges.sorted { $0.start != $1.start ? $0.start > $1.start : $0.time > $1.time }) { r in
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                Text("重置为 \(fmtNum(r.target)) 分 · \(r.studentIds.count) 人").font(.headline)
                                Spacer()
                                Text(r.startLabel).font(.caption).foregroundStyle(.secondary)
                            }
                            if !r.note.isEmpty { Text(r.note).font(.subheadline) }
                            Text(r.studentIds.map { "\(names[$0] ?? "已删除")（原 \(fmtNum(r.before[$0] ?? 0))）" }.joined(separator: "、"))
                                .font(.caption).foregroundStyle(.secondary).lineLimit(4)
                            if !store.readOnly {
                                Button("撤销这次重置", role: .destructive) {
                                    store.removeRecharge(r.id, classId: c.id)
                                    store.say("已撤销该次重置")
                                }.font(.callout)
                            }
                        }.padding(.vertical, 4)
                    }
                }
            }
            .navigationTitle("积分重置记录")
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成") { dismiss() } } }
        }
    }
}
