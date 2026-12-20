import SwiftUI
import PhotosUI

struct AssignmentDetailView: View {
    @EnvironmentObject var store: Store
    let assignmentId: String
    @State private var filter: HwStatus? = nil
    @State private var picked: Student? = nil
    @State private var showVoice = false
    @State private var showPhoto = false
    @State private var exportURL: URL? = nil
    @State private var seatMode: Bool? = nil
    @State private var pick: Set<String> = []
    @State private var selecting = false
    @State private var scoreFor: ScoreRequest? = nil
    @State private var typed = ""
    @State private var typedAs: HwStatus = .SUBMITTED
    @State private var ambiguous: [VoiceMatch] = []
    @State private var openDraft: IdBox? = nil
    @State private var plagFor: PlagRequest? = nil
    @State private var showIntensity = false
    @State private var showGrading = false
    @State private var searching = false
    @State private var studentQuery = ""
    @AppStorage("liquidAssignmentLayout") private var selectedLayout = AssignmentLayout.list
    @Environment(\.liquidAppearance) private var appearance

    private enum AssignmentLayout: String, CaseIterable {
        case grid, list, seat, group

        var title: String { ["卡片", "列表", "座位", "分组"][Self.allCases.firstIndex(of: self)!] }
        var icon: String { ["square.grid.3x2", "rectangle.grid.1x2", "square.grid.2x2", "person.3"][Self.allCases.firstIndex(of: self)!] }
    }

    var body: some View {
        if let c = store.data.currentClass, let a = c.assignments.first(where: { $0.id == assignmentId }) {
            content(c, a)
        } else {
            EmptyHint(emoji: "🗂️", title: "作业不存在", detail: "可能已在其它设备上删除")
        }
    }

    private func content(_ c: SchoolClass, _ a: Assignment) -> some View {
        let s = c.summary(a)
        let penalties = c.leaderPenaltyPoints(store.data.rules).compactMapValues { $0[a.id] }
        let query = studentQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        let students = c.students.filter { student in
            let matchesStatus = filter == nil || a.status(student.id) == filter
            let matchesQuery = !appearance.enabled || query.isEmpty || student.name.localizedCaseInsensitiveContains(query) || student.no.contains(query)
            return matchesStatus && matchesQuery
        }
        return ScrollView {
            LazyVStack(alignment: .leading, spacing: 18) {
                header(a, s)
                if a.graded {
                    let g = a.gradeStat(c.students)
                    Button { showGrading = true } label: {
                        HStack {
                            Image(systemName: "checklist")
                            Text(gradeLine(g))
                            Spacer(minLength: 0)
                            Image(systemName: "chevron.right").foregroundStyle(.tertiary)
                        }
                        .font(.callout).frame(maxWidth: .infinity, alignment: .leading).padding(12)
                        .background(Color.accentColor.opacity(0.12), in: RoundedRectangle(cornerRadius: 12))
                    }.appButton(.row)
                }
                if !store.readOnly, let dr = store.drafts.first(where: { $0.assignmentId == a.id }) {
                    Button { openDraft = IdBox(id: dr.id) } label: {
                        Text("这次作业有一份未上传的草稿（改动 \(StatTable.changes(dr).count) 人），上传后才会写进这里 · 打开 ›").font(.callout)
                            .frame(maxWidth: .infinity, alignment: .leading).padding(12)
                            .background(Color.yellow.opacity(0.18), in: RoundedRectangle(cornerRadius: 12))
                    }.appButton(.row)
                }
                if !store.readOnly { actions(a); typedBar(c, a) }
                if appearance.enabled && searching { LiquidSearchField("搜索姓名或学号", text: $studentQuery, autofocus: true) }
                if !a.plagiarism.isEmpty {
                    let pr = c.plagiarismReport(store.data.rules, only: a.id)
                    if !pr.cases.isEmpty {
                        AssignmentPlagiarismSection(r: pr).padding(12)
                            .background(plagiarismColor.opacity(0.06), in: RoundedRectangle(cornerRadius: 14))
                    }
                }
                if appearance.enabled {
                    filterBar(s)
                    ViewThatFits(in: .horizontal) {
                        HStack { selectionControls(c); layoutPicker(c) }
                        VStack(alignment: .leading, spacing: 9) { selectionControls(c); layoutPicker(c) }
                    }
                    if students.isEmpty && !c.students.isEmpty {
                        Text("没有符合条件的学生").font(.callout).foregroundStyle(.secondary)
                    } else {
                        liquidStudents(c, a, students, penalties: penalties)
                    }
                } else {
                    selectionControls(c)
                    HStack {
                        if c.seating != nil {
                            Toggle(isOn: Binding(get: { seatMode ?? true }, set: { seatMode = $0; pick = [] })) {
                                Label("座位表", systemImage: "rectangle.grid.3x2")
                            }
                            .appToggleButton()
                        }
                        filterBar(s)
                    }
                    if let seating = c.seating, seatMode ?? true { seatView(c, a, seating) }
                    else { studentGrid(c, a, students, rows: false) }
                }
                if c.students.isEmpty {
                    EmptyHint(emoji: "👥", title: "班级里还没有学生", detail: "到「名单」导入学生名单（JSON / CSV / 直接粘贴）")
                }
            }
            .frame(maxWidth: appearance.enabled ? 1080 : .infinity)
            .padding()
            .frame(maxWidth: .infinity)
        }
        .liquidPage()
        .navigationTitle(appearance.enabled ? "" : a.title)
        .navigationBarTitleDisplayMode(.inline)
        .safeAreaInset(edge: .bottom) {
            if !store.readOnly && (selecting || !pick.isEmpty) { selectionBar(c, a, students) }
        }
        .toolbar {
            if appearance.enabled {
                ToolbarItem(placement: .primaryAction) {
                    Button {
                        searching.toggle()
                        if !searching { studentQuery = "" }
                    } label: {
                        Label(searching ? "关闭搜索" : "搜索学生", systemImage: searching ? "xmark" : "magnifyingglass")
                    }
                }
            }
            ToolbarItem(placement: .primaryAction) {
                AppMenu {
                    if appearance.enabled && !store.readOnly {
                        Button { showIntensity = true } label: { Label("惩戒强度", systemImage: "slider.horizontal.below.rectangle") }
                    }
                    if !store.readOnly {
                        Button {
                            let on = !a.graded
                            store.editAssignment(a.id) { $0.graded = on }
                            store.say(on ? "已开启作业评分：给同学打完成度，不加减积分" : "已关闭作业评分，评分记录保留")
                            if on { showGrading = true }
                        } label: { Label(a.graded ? "关闭作业评分" : "开启作业评分", systemImage: "checklist") }
                    }
                    Button { exportURL = Xlsx.file("\(a.subject)_\(a.title)_统计名单", Xlsx.statListSheets(c, title: a.title, subject: a.subject, date: a.date, statuses: a.statuses, comments: a.comments)) } label: { Label("统计名单 Excel", systemImage: "list.bullet.rectangle") }
                    Button { exportURL = Xlsx.file("\(c.name)_各次作业统计名单", [Xlsx.classStatSheet(c)]) } label: { Label("全班各次统计名单 Excel", systemImage: "tablecells") }
                    Button { exportURL = Exporter.assignmentCSV(c, a) } label: { Label("本次 CSV", systemImage: "doc.text") }
                } label: { Label(appearance.enabled ? "更多" : "导出", systemImage: appearance.enabled ? "ellipsis.circle" : "square.and.arrow.up") }
            }
        }
        .navigationDestination(isPresented: $showIntensity) { HomeworkIntensityView() }
        .navigationDestination(isPresented: $showGrading) { GradingView(assignmentId: a.id) }
        .sheet(item: $picked) { st in StudentStatusSheet(assignmentId: a.id, student: st) }
        .sheet(item: $scoreFor) { request in
            let targets = store.data.classes.first(where: { $0.id == request.classId })?.students.filter { request.studentIds.contains($0.id) } ?? []
            ScoreSheet(students: targets, classId: request.classId, onSaved: { cancelSelection() }, initialReason: "作业：\(a.title)")
        }
        .sheet(item: $plagFor) { r in ProviderPickerSheet(assignmentId: a.id, receivers: r.ids) { cancelSelection() } }
        .sheet(isPresented: $showVoice) { VoiceSheet(assignmentId: a.id) }
        .sheet(isPresented: $showPhoto) { PhotoRecognizeSheet(assignmentId: a.id) }
        .sheet(item: $openDraft) { b in NavigationStack { DraftDetailView(draftId: b.id) } }
        .sheet(item: Binding(get: { exportURL.map { ShareFile(url: $0) } }, set: { exportURL = $0?.url })) { f in ShareSheet(items: [f.url]) }
        .onChange(of: c.id) { _ in cancelSelection(); scoreFor = nil }
        .onChange(of: assignmentId) { _ in cancelSelection(); scoreFor = nil }
        .onChange(of: store.readOnly) { _ in cancelSelection(); scoreFor = nil }
        .onChange(of: filter) { _ in pick.removeAll() }
    }

    private func cancelSelection() { selecting = false; pick.removeAll() }

    @ViewBuilder private func selectionControls(_ c: SchoolClass) -> some View {
        if !store.readOnly {
            HStack {
                Text(selecting ? "已选 \(pick.count) 人 · 点击选择" : "点击切换已交和未登记 · 长按更多")
                    .font(.caption).foregroundStyle(.secondary)
                Spacer(minLength: 6)
                Button(selecting ? "退出多选" : "多选") { selecting.toggle(); pick.removeAll() }
                    .appButton(.glass).disabled(c.students.isEmpty)
            }
        }
    }

    private func currentLayout(_ c: SchoolClass) -> AssignmentLayout {
        selectedLayout == .seat && c.seating == nil ? .grid : selectedLayout
    }

    private func layoutPicker(_ c: SchoolClass) -> some View {
        let layouts = AssignmentLayout.allCases.filter { $0 != .seat || c.seating != nil }
        return AppSegmented("登记布局", selection: Binding(
            get: { currentLayout(c) }, set: { selectedLayout = $0 }
        ), options: layouts.map { ($0, $0.title) }, icons: layouts.map(\.icon))
        .frame(maxWidth: 260)
    }

    @ViewBuilder private func liquidStudents(_ c: SchoolClass, _ a: Assignment, _ students: [Student], penalties: [String: Double]) -> some View {
        switch currentLayout(c) {
        case .seat:
            if let seating = c.seating { seatView(c, a, seating, visible: Set(students.map(\.id))) }
        case .list:
            studentGrid(c, a, students, rows: true, penalties: penalties)
        case .grid:
            studentGrid(c, a, students, rows: false)
        case .group:
            let groups = Dictionary(grouping: students, by: \.group)
            let names = groups.keys.filter { !$0.isEmpty }.sorted { $0.localizedStandardCompare($1) == .orderedAscending }
                + (groups[""] == nil ? [] : [""])
            ForEach(names, id: \.self) { group in
                VStack(alignment: .leading, spacing: 8) {
                    Text(group.isEmpty ? "未分组" : group).font(.headline)
                    studentGrid(c, a, groups[group] ?? [], rows: true, penalties: penalties)
                }
            }
        }
    }

    private func studentGrid(_ c: SchoolClass, _ a: Assignment, _ students: [Student], rows: Bool, penalties: [String: Double] = [:]) -> some View {
        let columns = [GridItem(.adaptive(minimum: rows ? 290 : 104), spacing: 12)]
        return LazyVGrid(columns: columns, spacing: 12) {
            ForEach(students) { student in
                Button { tap(a, student) } label: {
                    if rows { studentRow(c, a, student, penalty: penalties[student.id] ?? 0) }
                    else {
                        StudentTile(st: student, status: a.status(student.id), comment: a.comments[student.id],
                                    selecting: selecting, selected: pick.contains(student.id), plagiarized: a.plagiarized(student.id), madeUp: a.madeUp(student.id))
                    }
                }
                .appButton(.row)
                .contextMenu { if !store.readOnly && !selecting { statusMenu(a, student) } }
            }
        }
    }

    private func studentRow(_ c: SchoolClass, _ a: Assignment, _ student: Student, penalty: Double) -> some View {
        let status = a.status(student.id)
        let points = (c.autoPoints(store.data.rules, student.id)[a.id] ?? 0) + penalty
        let statusColor = a.plagiarized(student.id) ? plagiarismColor : a.madeUp(student.id) ? makeupColor : status.color
        return HStack(spacing: 10) {
            Capsule().fill(statusColor).frame(width: 4, height: 33)
            if selecting {
                Image(systemName: pick.contains(student.id) ? "checkmark.circle.fill" : "circle")
                    .foregroundStyle(appearance.accent).frame(width: 34)
            } else {
                Text(String(student.name.suffix(2)))
                    .font(.caption.bold())
                    .foregroundStyle(appearance.accent)
                    .frame(width: 38, height: 38)
                    .background(appearance.accent.opacity(0.18), in: Circle())
            }
            VStack(alignment: .leading, spacing: 4) {
                Text(student.name).font(.headline).lineLimit(1)
                Text(student.group.isEmpty ? student.no : "\(student.no) · \(student.group)")
                    .font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer(minLength: 5)
            if a.comments[student.id]?.isEmpty == false { Image(systemName: "text.bubble").foregroundStyle(.secondary) }
            if points != 0 {
                Text(signed(points)).font(.callout.bold().monospacedDigit())
                    .foregroundStyle(points > 0 ? HwStatus.SUBMITTED.color : HwStatus.MISSING.color)
            }
            Chip(text: a.plagiarized(student.id) ? "抄袭" : a.madeUp(student.id) ? "补交" : status.label, color: statusColor)
        }
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .appSurface(radius: 16)
        .overlay { if pick.contains(student.id) { RoundedRectangle(cornerRadius: 16).strokeBorder(appearance.accent, lineWidth: 2).allowsHitTesting(false) } }
        .accessibilityAddTraits(pick.contains(student.id) ? .isSelected : [])
    }

    private func selectionBar(_ c: SchoolClass, _ a: Assignment, _ visible: [Student]) -> some View {
        let targets = c.students.filter { pick.contains($0.id) }
        return VStack(spacing: 8) {
            HStack {
                Text("已选 \(targets.count) 人").font(.headline)
                Spacer()
                Button("全选当前筛选") { pick = Set(visible.map(\.id)) }
                Button("清空") { pick.removeAll() }
                Button("取消") { cancelSelection() }
            }.font(.callout)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack {
                    ForEach([HwStatus.SUBMITTED, .EXCELLENT, .LATE, .MISSING, .LEAVE, .NONE]) { status in
                        Button(status.label) {
                            store.setStatus(a.id, targets.map(\.id), status)
                            store.say("已将 \(targets.count) 人设为“\(status.label)”")
                            pick.removeAll()
                        }
                        .appButton(.glass).tint(status.color).disabled(targets.isEmpty)
                    }
                    if store.data.rules.review.enabled {
                        Button("复审不合格") {
                            store.markReviewFailed(a.id, targets.map(\.id))
                            store.say("已将 \(targets.count) 人记为复审不合格（扣分翻倍）")
                            pick.removeAll()
                        }
                        .appButton(.glass).tint(.purple).disabled(targets.isEmpty)
                    }
                    Button("补交") {
                        store.markMakeup(a.id, targets.map(\.id))
                        store.say("已将 \(targets.count) 人记为补交（仍记未交，扣分减半）")
                        pick.removeAll()
                    }
                    .appButton(.glass).tint(makeupColor).disabled(targets.isEmpty)
                    Button("抄袭…") { plagFor = PlagRequest(ids: targets.map(\.id)) }
                        .appButton(.glass).tint(plagiarismColor).disabled(targets.isEmpty)
                }
            }
            Button {
                scoreFor = ScoreRequest(classId: c.id, studentIds: targets.map(\.id))
            } label: { Text("批量加减分").frame(maxWidth: .infinity) }
            .appButton(.filled).disabled(targets.isEmpty)
        }
        .padding().appBarSurface()
    }

    private func gradeLine(_ g: GradeStat) -> String {
        if g.count == 0 { return store.readOnly ? "作业评分 · 还没有评分" : "作业评分 · 还没有评分，点这里给同学打完成度" }
        var t = "作业评分 · 平均完成度 \(gradeText(g.avg)) · 已评 \(g.count) 人"
        if g.ungraded > 0 { t += " · 未评 \(g.ungraded) 人" }
        return t
    }

    @ViewBuilder private func header(_ a: Assignment, _ s: Summary) -> some View {
        if appearance.enabled {
            liquidHeader(a, s)
        } else {
            HStack(spacing: 20) {
                Ring(value: s.rate, color: s.rate >= 0.999 ? .green : .accentColor, line: 10).frame(width: 92, height: 92)
                VStack(alignment: .leading, spacing: 8) {
                    HStack(spacing: 8) {
                        if !a.subject.isEmpty { Chip(text: a.subject, color: .accentColor) }
                        Text(fmtDate(a.date)).foregroundStyle(.secondary)
                    }
                    Text("已交 \(s.handedIn) / 应交 \(s.expected)").font(.title2.bold())
                    HStack(spacing: 12) {
                        Text("优秀 \(s.c(.EXCELLENT))"); Text("迟交 \(s.c(.LATE))"); Text("未交 \(s.c(.MISSING))"); Text("请假 \(s.c(.LEAVE))")
                    }
                    .font(.callout).foregroundStyle(.secondary)
                    if let n = a.countedBooks { Text("实物本数：\(n)").font(.callout) }
                }
                Spacer()
            }
            .padding(18)
            .background(Palette.of(store.data.theme).gradient.opacity(0.12), in: RoundedRectangle(cornerRadius: 22))
        }
    }

    private func liquidHeader(_ a: Assignment, _ s: Summary) -> some View {
        VStack(alignment: .leading, spacing: 16) {
            VStack(alignment: .leading, spacing: 4) {
                Text([a.subject, fmtDate(a.date)].filter { !$0.isEmpty }.joined(separator: " · "))
                    .font(.subheadline).foregroundStyle(appearance.muted)
                Text(a.title).font(.title.bold()).accessibilityAddTraits(.isHeader)
            }
            HStack(spacing: 14) {
                Ring(value: s.rate, color: appearance.accent, line: 5).frame(width: 52, height: 52).accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text("已交 \(s.handedIn) / \(s.expected)").font(.title3.bold().monospacedDigit())
                    if let n = a.countedBooks { Text("实物本数 \(n)").font(.caption).foregroundStyle(appearance.muted) }
                }
            }
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 100), spacing: 8)], spacing: 8) {
                ForEach([HwStatus.SUBMITTED, .MISSING, .NONE, .LATE, .LEAVE, .EXCELLENT]) { status in
                    HStack(spacing: 6) {
                        Circle().fill(status == .NONE ? appearance.muted : status.color).frame(width: 7, height: 7)
                        Text(status.label).font(.caption).foregroundStyle(appearance.muted)
                        Spacer(minLength: 1)
                        Text("\(s.c(status))").font(.caption.weight(.semibold).monospacedDigit())
                    }
                    .padding(.horizontal, 10).padding(.vertical, 8)
                    .background(appearance.field, in: RoundedRectangle(cornerRadius: 10))
                    .accessibilityElement(children: .combine)
                }
            }
        }
        .foregroundStyle(appearance.foreground)
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .appSurface(radius: 24)
    }

    private func actions(_ a: Assignment) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 10) {
                ActionButton(icon: "camera.viewfinder", title: "拍照识别") { showPhoto = true }
                ActionButton(icon: "waveform", title: "语音登记") { showVoice = true }
                ActionButton(icon: "square.and.pencil", title: store.drafts.contains { $0.assignmentId == a.id } ? "打开草稿" : "草稿登记") {
                    if let dr = store.drafts.first(where: { $0.assignmentId == a.id }) { openDraft = IdBox(id: dr.id) }
                    else if let c = store.data.currentClass { let d = StatTable.newDraft(c, a); store.addDraft(d); openDraft = IdBox(id: d.id) }
                }
                ActionButton(icon: "xmark.circle", title: "其余记未交") { store.fillRemaining(a.id, .MISSING); store.say("其余学生已记为未交") }
                ActionButton(icon: "checkmark.circle", title: "其余记已交") { store.fillRemaining(a.id, .SUBMITTED); store.say("其余学生已记为已交") }
            }
        }
    }

    // ---------- 按座位表登记 ----------
    private func seatView(_ c: SchoolClass, _ a: Assignment, _ seating: Seating, visible: Set<String>? = nil) -> some View {
        let grid = SeatingLogic.toGrid(seating, c.students)
        let unseated = c.students.filter { seating.seats[$0.id] == nil && (visible?.contains($0.id) ?? true) }
        func toggle(_ ids: [String]) {
            if store.readOnly { return }
            let targets = ids.filter { visible?.contains($0) ?? true }
            guard !targets.isEmpty else { return }
            selecting = true
            if targets.allSatisfy({ pick.contains($0) }) { pick.subtract(targets) } else { pick.formUnion(targets) }
        }
        return VStack(alignment: .leading, spacing: 10) {
            if !store.readOnly { Text("点座位切换 已交/未登记；点“排”“列”可整排/整列选中后一起登记；长按看详情").font(.caption).foregroundStyle(.secondary) }
            SeatChart(seating: seating, students: c.students, selected: { _, st in st.map { pick.contains($0.id) } ?? false },
                      onCell: { _, st in
                          guard let st, visible?.contains(st.id) ?? true else { return }
                          if selecting || !pick.isEmpty { toggle([st.id]) } else { tap(a, st) }
                      },
                      onLong: { st in if visible?.contains(st.id) ?? true { picked = st } },
                      onRow: { r in toggle(grid[r].compactMap { $0 }) },
                      onCol: { col in toggle(grid.compactMap { $0.indices.contains(col) ? $0[col] : nil }) }) { st in
                let x = st.map { a.status($0.id) } ?? .NONE
                let made = st.map { a.madeUp($0.id) } ?? false
                VStack(spacing: 2) {
                    if let st {
                        Text(st.name).font(.subheadline.bold()).lineLimit(1).minimumScaleFactor(0.7)
                        Text(made ? "补交" : "\(x.label)").font(.caption2.weight(.semibold)).foregroundStyle(made ? makeupColor : x.color)
                    }
                }
                .opacity(st.map { visible?.contains($0.id) ?? true } == false ? 0.35 : 1)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(st == nil ? Color.clear : (x == .NONE ? Color(.secondarySystemGroupedBackground) : x.color.opacity(0.16)), in: RoundedRectangle(cornerRadius: 12))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(st == nil ? Color.secondary.opacity(0.2) : (x == .NONE ? Color.primary.opacity(0.08) : x.color.opacity(0.6)), lineWidth: 1.5))
            }
            if !unseated.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack {
                        Text("未入座").font(.caption).foregroundStyle(.secondary)
                        ForEach(unseated) { st in
                            let x = a.status(st.id)
                            Button("\(st.name) · \(x.label)") { tap(a, st) }.appButton(.glass).tint(x == .NONE ? Color.gray : x.color)
                        }
                    }
                }
            }
        }
    }

    // ---------- 输入拼音首字母登记 ----------
    private func typedBar(_ c: SchoolClass, _ a: Assignment) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Image(systemName: "keyboard").foregroundStyle(.secondary)
                TextField("输入拼音首字母登记：zjy lzh wf（也可写学号、姓名）", text: $typed)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                    .onSubmit { submitTyped(c, a) }
                AppChoices("登记为", selection: $typedAs,
                           options: [HwStatus.SUBMITTED, .EXCELLENT, .LATE, .MISSING, .LEAVE].map { ($0, $0.label) })
                Button("登记") { submitTyped(c, a) }.appButton(.filled).disabled(typed.trimmingCharacters(in: .whitespaces).isEmpty)
            }
            .padding(10)
            .appSurface(radius: 14)
            ForEach(ambiguous) { m in
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack {
                        Text("“\(m.heard)”是谁？").font(.caption)
                        ForEach(m.ids, id: \.self) { id in
                            if let st = c.students.first(where: { $0.id == id }) {
                                Button("\(st.name) \(st.no)") {
                                    store.setStatus(a.id, [id], typedAs); ambiguous.removeAll { $0.id == m.id }; store.say("已登记 \(st.name)")
                                }.appButton(.glass)
                            }
                        }
                    }
                }
            }
        }
    }

    private func submitTyped(_ c: SchoolClass, _ a: Assignment) {
        let t = typed.trimmingCharacters(in: .whitespaces)
        guard !t.isEmpty else { return }
        let tol = [0.6, 1.0, 1.4][max(0, min(2, store.data.voiceFuzzy))]
        let r = VoiceParser(roster: c.students, tolerance: tol, initials: true).parse(t)
        var sure: [String] = []
        for m in r.matches where m.ids.count == 1 && !sure.contains(m.ids[0]) { sure.append(m.ids[0]) }
        ambiguous = r.matches.filter { $0.ids.count > 1 }
        if !sure.isEmpty {
            store.setStatus(a.id, sure, typedAs)
            let names = sure.compactMap { id in c.students.first { $0.id == id }?.name }
            store.say("已登记 \(sure.count) 人为“\(typedAs.label)”：" + names.joined(separator: "、") + (r.leftover.isEmpty ? "" : "；没认出：\(r.leftover)"))
        } else if ambiguous.isEmpty {
            store.say("没有认出名单里的同学" + (r.leftover.isEmpty ? "" : "：\(r.leftover)"))
        }
        typed = ""
    }

    private func filterBar(_ s: Summary) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                FilterChip(title: "全部 \(s.total)", on: filter == nil) { filter = nil }
                ForEach(HwStatus.allCases) { st in
                    FilterChip(title: "\(st.label) \(s.c(st))", on: filter == st) { filter = filter == st ? nil : st }
                }
            }
        }
    }

    @ViewBuilder private func statusMenu(_ a: Assignment, _ st: Student) -> some View {
        ForEach(HwStatus.allCases) { s in
            Button { store.setStatus(a.id, [st.id], s) } label: { Text("\(s.label)") }
        }
        if store.data.rules.review.enabled {
            Button { store.markReviewFailed(a.id, [st.id]) } label: { Text("复审不合格（扣分×\(fmtNum(store.data.rules.review.multiplier))）") }
        }
        if a.madeUp(st.id) { Button { store.clearMakeup(a.id, [st.id]) } label: { Text("取消补交") } }
        else { Button { store.markMakeup(a.id, [st.id]) } label: { Text("补交（仍记未交，扣分减半）") } }
        Button { plagFor = PlagRequest(ids: [st.id]) } label: { Text("抄袭…（选出抄了谁的）") }
        if a.plagiarized(st.id) { Button { store.clearPlagiarism(a.id, [st.id]) } label: { Text("取消抄袭标记") } }
    }

    /// 点一下：未登记 → 已交 → 未登记；其它状态打开详情
    private func tap(_ a: Assignment, _ st: Student) {
        if store.readOnly { picked = st; return }
        if selecting || !pick.isEmpty {
            if pick.contains(st.id) { pick.remove(st.id) } else { pick.insert(st.id) }
            return
        }
        switch a.status(st.id) {
        case .NONE: store.setStatus(a.id, [st.id], .SUBMITTED)
        case .SUBMITTED: store.setStatus(a.id, [st.id], .NONE)
        default: picked = st
        }
    }
}

struct ActionButton: View {
    var icon: String
    var title: String
    var action: () -> Void
    var body: some View {
        Button(action: action) {
            Label(title, systemImage: icon).font(.callout.weight(.semibold))
                .padding(.horizontal, 14).padding(.vertical, 10)
                .background(Color.accentColor.opacity(0.12), in: Capsule())
        }
        .appButton(.row)
        .foregroundStyle(Color.accentColor)
    }
}

struct FilterChip: View {
    @Environment(\.liquidAppearance) private var appearance
    var title: String
    var on: Bool
    var action: () -> Void
    var body: some View {
        if appearance.enabled {
            Button(title, action: action).appButton(on ? .filled : .glass)
                .accessibilityAddTraits(on ? .isSelected : [])
        } else {
            Button(action: action) {
                Text(title).font(.subheadline)
                    .padding(.horizontal, 12).padding(.vertical, 7)
                    .background(on ? Color.accentColor : Color(.tertiarySystemFill), in: Capsule())
                    .foregroundStyle(on ? Color.white : Color.primary)
            }.appButton(.row)
        }
    }
}

struct StudentTile: View {
    let st: Student
    let status: HwStatus
    var comment: String? = nil
    var selecting = false
    var selected = false
    var plagiarized = false
    var madeUp = false
    var body: some View {
        VStack(spacing: 4) {
            Text(st.no).font(.caption2.monospacedDigit()).foregroundStyle(.secondary)
            Text(st.name).font(.headline).lineLimit(1).minimumScaleFactor(0.7)
            if plagiarized { Text("抄袭").font(.caption.weight(.semibold)).foregroundStyle(plagiarismColor) }
            else if madeUp { Text("补交").font(.caption.weight(.semibold)).foregroundStyle(makeupColor) }
            else { Text("\(status.label)").font(.caption.weight(.semibold)).foregroundStyle(status.color) }
        }
        .frame(maxWidth: .infinity, minHeight: 84)
        .padding(6)
        .background(status == .NONE ? Color(.secondarySystemGroupedBackground) : status.color.opacity(0.14), in: RoundedRectangle(cornerRadius: 16))
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(status == .NONE ? Color.primary.opacity(0.08) : status.color.opacity(0.5), lineWidth: 1.5))
        .overlay(alignment: .topTrailing) {
            if let comment, !comment.isEmpty { Image(systemName: "text.bubble.fill").font(.caption2).foregroundStyle(.orange).padding(6) }
        }
        .overlay(alignment: .topLeading) {
            if selecting { Image(systemName: selected ? "checkmark.circle.fill" : "circle").foregroundStyle(selected ? Color.accentColor : Color.secondary).padding(6) }
        }
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(selected ? Color.accentColor : Color.clear, lineWidth: 3))
        .accessibilityValue(selecting ? (selected ? "已选" : "未选") : status.label)
        .contentShape(Rectangle())
        .animation(.easeOut(duration: 0.15), value: status)
    }
}

struct StudentStatusSheet: View {
    @EnvironmentObject var store: Store
    @Environment(\.dismiss) var dismiss
    let assignmentId: String
    let student: Student
    @State private var comment = ""
    @State private var picking = false

    var body: some View {
        let a = store.data.currentClass?.assignments.first { $0.id == assignmentId }
        let cur = a?.status(student.id) ?? .NONE
        NavigationStack {
            AppForm {
                Section("状态") {
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 3), spacing: 10) {
                        let failed = a?.failedReview(student.id) ?? false
                        let made = a?.madeUp(student.id) ?? false
                        ForEach(HwStatus.allCases) { s in
                            Button {
                                store.setStatus(assignmentId, [student.id], s); dismiss()
                            } label: {
                                VStack { Image(systemName: lineSymbol(s.emoji)).font(.title2).foregroundStyle(s.color); Text(s.label).font(.caption) }
                                    .frame(maxWidth: .infinity).padding(.vertical, 8)
                                    .background(s == cur && !failed && !made ? s.color.opacity(0.25) : Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 12))
                            }
                            .appButton(.row)
                            .disabled(store.readOnly)
                        }
                        if store.data.rules.review.enabled {
                            Button {
                                store.markReviewFailed(assignmentId, [student.id]); dismiss()
                            } label: {
                                VStack { Image(systemName: lineSymbol("⛔")).font(.title2); Text("复审不合格").font(.caption) }
                                    .frame(maxWidth: .infinity).padding(.vertical, 8)
                                    .background(failed ? Color.purple.opacity(0.25) : Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 12))
                            }
                            .appButton(.row)
                            .disabled(store.readOnly)
                        }
                        Button {
                            if made { store.clearMakeup(assignmentId, [student.id]) } else { store.markMakeup(assignmentId, [student.id]) }
                            dismiss()
                        } label: {
                            VStack { Image(systemName: "clock.arrow.circlepath").font(.title2).foregroundStyle(makeupColor); Text(made ? "取消补交" : "补交").font(.caption) }
                                .frame(maxWidth: .infinity).padding(.vertical, 8)
                                .background(made ? makeupColor.opacity(0.25) : Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 12))
                        }
                        .appButton(.row)
                        .disabled(store.readOnly)
                        Button { picking = true } label: {
                            VStack { Image(systemName: lineSymbol("🕵️")).font(.title2); Text("抄袭").font(.caption) }
                                .frame(maxWidth: .infinity).padding(.vertical, 8)
                                .background((a?.plagiarized(student.id) ?? false) ? plagiarismColor.opacity(0.25) : Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 12))
                        }
                        .appButton(.row)
                        .disabled(store.readOnly)
                    }
                    if let c = store.data.currentClass {
                        let note = c.assignmentPointNote(store.data.rules, assignmentId, student.id)
                        if !note.isEmpty { Text(note).bold().foregroundStyle(note.contains(" -") ? Color.red : Color.accentColor) }
                    }
                    if let a, let c = store.data.currentClass, a.plagiarized(student.id) {
                        HStack {
                            Text(plagiarismLine(c, a, student.id)).foregroundStyle(plagiarismColor).bold()
                            Spacer()
                            if !store.readOnly { Button("取消抄袭") { store.clearPlagiarism(assignmentId, [student.id]) } }
                        }
                    }
                    Text("补交：仍记一次未交（组长惩罚照常），扣分减半。" + store.data.rules.plagiarism.text).font(.caption).foregroundStyle(.secondary)
                }
                Section("评语") {
                    TextField("给这次作业写一句评语", text: $comment, axis: .vertical).disabled(store.readOnly)
                }
            }
            .navigationTitle("\(student.no) \(student.name)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(store.readOnly ? "关闭" : "保存") {
                        if !store.readOnly && comment != (a?.comments[student.id] ?? "") { store.setComment(assignmentId, student.id, comment) }
                        dismiss()
                    }
                }
            }
            .onAppear { comment = a?.comments[student.id] ?? "" }
            .sheet(isPresented: $picking) { ProviderPickerSheet(assignmentId: assignmentId, receivers: [student.id]) }
        }
        .presentationDetents([.medium, .large])
    }
}

struct PlagRequest: Identifiable { let ids: [String]; var id: String { ids.joined(separator: ",") } }

// ---------- 导出 / 分享 ----------
struct ShareFile: Identifiable { let url: URL; var id: String { url.path } }

struct ShareSheet: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController { UIActivityViewController(activityItems: items, applicationActivities: nil) }
    func updateUIViewController(_ vc: UIActivityViewController, context: Context) {}
}

enum Exporter {
    private static func esc(_ s: String) -> String {
        s.contains(where: { ",\"\n".contains($0) }) ? "\"" + s.replacingOccurrences(of: "\"", with: "\"\"") + "\"" : s
    }
    private static func write(_ name: String, _ rows: [[String]]) -> URL? {
        let text = "\u{FEFF}" + rows.map { $0.map(esc).joined(separator: ",") }.joined(separator: "\n")
        let safe = name.replacingOccurrences(of: "/", with: "-")
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("\(safe).csv")
        do { try text.write(to: url, atomically: true, encoding: .utf8); return url } catch { return nil }
    }

    static func assignmentCSV(_ c: SchoolClass, _ a: Assignment) -> URL? {
        var rows: [[String]] = [["学号", "姓名", "状态", "评语"]]
        for s in c.students { rows.append([s.no, s.name, a.status(s.id).label, a.comments[s.id] ?? ""]) }
        let sm = c.summary(a)
        rows.append([])
        rows.append(["日期", fmtDate(a.date)])
        rows.append(["已交", "\(sm.handedIn)", "应交", "\(sm.expected)"])
        return write("\(c.name)-\(a.title)", rows)
    }

    static func classCSV(_ c: SchoolClass, _ rules: Rules) -> URL? {
        let asg = c.assignments.sorted { $0.createdAt < $1.createdAt }
        var rows: [[String]] = [["学号", "姓名"] + asg.map { "\($0.title)（\(fmtDate($0.date))）" } + ["已交", "迟交", "未交", "积分"]]
        let stats = Dictionary(c.stats(rules).map { ($0.student.id, $0) }, uniquingKeysWith: { a, _ in a })
        for s in c.students {
            let st = stats[s.id]
            rows.append([s.no, s.name] + asg.map { $0.status(s.id).label } + ["\(st?.submitted ?? 0)", "\(st?.late ?? 0)", "\(st?.missing ?? 0)", fmtNum(st?.score ?? 0)])
        }
        rows.append([])
        rows.append(["导出日期", fmtDate(Date())])
        return write("\(c.name)-作业统计", rows)
    }
}
