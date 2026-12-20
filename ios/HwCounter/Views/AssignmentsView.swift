import SwiftUI

struct AssignmentsView: View {
    @EnvironmentObject var store: Store
    @Environment(\.liquidAppearance) private var appearance
    @State private var creating = false
    @State private var query = ""
    @State private var showDrafts = false
    @State private var showStatTable = false
    @State private var openDraft: IdBox? = nil

    var body: some View {
        Group {
            if let c = store.data.currentClass {
                let list = c.assignments
                    .filter { query.isEmpty || $0.title.contains(query) || $0.subject.contains(query) }
                    .sorted { (x: Assignment, y: Assignment) -> Bool in x.pinned != y.pinned ? x.pinned : x.createdAt > y.createdAt }
                if c.assignments.isEmpty {
                    EmptyHint(emoji: "📝", title: "还没有作业", detail: store.readOnly ? "老师还没有布置作业" : "点右上角 ＋ 布置第一次作业，然后拍照或语音登记谁交了")
                } else {
                    assignmentFeed(c, list: list)
                }
            } else {
                EmptyHint(emoji: "🎒", title: store.readOnly ? "暂无可预览的数据" : "先建一个班级", detail: store.readOnly ? (Store.loginUnlocked ? "登录后可以创建自己的班级" : "老师公开数据后会显示在这里") : "点左上角班级卡片新建班级，再到「名单」导入学生")
            }
        }
        .navigationTitle("作业")
        .navigationDestination(for: String.self) { id in AssignmentDetailView(assignmentId: id) }
        .toolbar {
            if !store.readOnly && store.data.currentClass != nil {
                ToolbarItem(placement: .primaryAction) {
                    Button { creating = true } label: { Label("布置作业", systemImage: "plus") }
                }
                ToolbarItem(placement: .primaryAction) {
                    Button { showStatTable = true } label: { Label("统计表识别", systemImage: "tablecells") }
                }
                ToolbarItem(placement: .primaryAction) {
                    Button { showDrafts = true } label: { Label(store.drafts.isEmpty ? "草稿箱" : "草稿箱 \(store.drafts.count)", systemImage: "tray.full") }
                }
            }
        }
        .safeAreaInset(edge: .top) {
            if !store.readOnly, let c = store.data.currentClass, store.drafts.contains(where: { $0.classId == c.id }) {
                Button { showDrafts = true } label: {
                    Text("有 \(store.drafts.filter { $0.classId == c.id }.count) 份草稿只保存在本机，还没上传 · 查看 ›").font(.callout)
                        .frame(maxWidth: .infinity).padding(10)
                        .background(Color.yellow.opacity(0.18), in: RoundedRectangle(cornerRadius: 12))
                }
                .appButton(.row).padding(.horizontal)
            }
        }
        .sheet(isPresented: $creating) { NewAssignmentSheet { id in openDraft = IdBox(id: id) } }
        .sheet(isPresented: $showDrafts) { DraftListView() }
        .sheet(isPresented: $showStatTable) { StatTableView { id in openDraft = IdBox(id: id) } }
        .sheet(item: $openDraft) { b in NavigationStack { DraftDetailView(draftId: b.id) } }
        .refreshable { if store.readOnly { await store.refreshPreview() } else { await store.runSync() } }
    }

    private func assignmentFeed(_ c: SchoolClass, list: [Assignment]) -> some View {
        let latest = appearance.enabled && query.isEmpty ? list.max { $0.createdAt < $1.createdAt } : nil
        return ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                if let latest {
                    cardLink(latest) { AssignmentOverview(c: c, assignment: latest) }
                }
                if list.isEmpty {
                    EmptyHint(emoji: "🔎", title: "没有匹配的作业", detail: "试试其他标题或科目")
                }
                LazyVGrid(columns: [GridItem(.adaptive(minimum: appearance.enabled ? 290 : 300), spacing: 16)], spacing: 16) {
                    ForEach(list.filter { $0.id != latest?.id }) { a in
                        cardLink(a) { AssignmentCard(c: c, a: a) }
                    }
                }
            }
            .frame(maxWidth: appearance.enabled ? 1080 : .infinity)
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .frame(maxWidth: .infinity)
        }
        .appSearch("搜索作业", text: $query)
    }

    private func cardLink<Content: View>(_ a: Assignment, @ViewBuilder content: () -> Content) -> some View {
        NavigationLink(value: a.id, label: content)
            .appButton(.row)
            .contextMenu {
                if !store.readOnly {
                    Button { store.editAssignment(a.id) { $0.pinned.toggle() } } label: { Label(a.pinned ? "取消置顶" : "置顶", systemImage: "pin") }
                    Button(role: .destructive) { store.deleteAssignment(a.id); store.say("已删除「\(a.title)」") } label: { Label("删除", systemImage: "trash") }
                }
            }
    }
}

private struct AssignmentOverview: View {
    @Environment(\.liquidAppearance) private var appearance
    let c: SchoolClass
    let assignment: Assignment

    var body: some View {
        let summary = c.summary(assignment)
        VStack(alignment: .leading, spacing: 12) {
            Text(c.name).font(.subheadline.weight(.medium)).foregroundStyle(appearance.accent)
            Text(assignment.title).font(.title2.bold()).multilineTextAlignment(.leading)
            Text([assignment.subject, fmtDate(assignment.date)].filter { !$0.isEmpty }.joined(separator: " · "))
                .font(.subheadline).foregroundStyle(.secondary)
            Divider()
            HStack(spacing: 12) {
                Ring(value: summary.rate, color: appearance.accent).frame(width: 42, height: 42).accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 3) {
                    Text("已交 \(summary.handedIn) / \(summary.expected)").font(.headline.monospacedDigit())
                    Text("未交 \(summary.c(.MISSING)) · 未登记 \(summary.c(.NONE))").font(.caption).foregroundStyle(.secondary)
                }
                Spacer(minLength: 0)
                Image(systemName: "chevron.forward").font(.footnote.weight(.semibold)).foregroundStyle(.secondary)
            }
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .appSurface(radius: 24)
        .contentShape(RoundedRectangle(cornerRadius: 24))
        .accessibilityElement(children: .combine)
    }
}

struct AssignmentCard: View {
    @Environment(\.liquidAppearance) private var appearance
    let c: SchoolClass
    let a: Assignment
    var body: some View {
        let s = c.summary(a)
        HStack(spacing: 14) {
            Ring(value: s.rate, color: s.rate >= 0.999 ? .green : .accentColor, line: 7).frame(width: 58, height: 58)
            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    if a.pinned { Image(systemName: "pin.fill").font(.caption).foregroundStyle(.orange) }
                    Text(a.title).font(.headline).lineLimit(1)
                }
                HStack(spacing: 6) {
                    if !a.subject.isEmpty { Chip(text: a.subject, color: .accentColor) }
                    Text(fmtDate(a.date)).font(.caption).foregroundStyle(.secondary)
                }
                HStack(spacing: 10) {
                    Label("\(s.handedIn)", systemImage: lineSymbol("✅")).font(.caption).foregroundStyle(HwStatus.SUBMITTED.color)
                    Label("\(s.c(.MISSING))", systemImage: lineSymbol("❌")).font(.caption).foregroundStyle(HwStatus.MISSING.color)
                    Label("\(s.c(.LEAVE))", systemImage: lineSymbol("🏖️")).font(.caption).foregroundStyle(HwStatus.LEAVE.color)
                    Label("\(s.c(.NONE))", systemImage: lineSymbol("⏳")).font(.caption).foregroundStyle(.secondary)
                }
            }
            Spacer(minLength: 0)
            Image(systemName: "chevron.right").foregroundStyle(.tertiary)
        }
        .padding(16)
        .appSurface(radius: 20)
        .overlay {
            if !appearance.enabled { RoundedRectangle(cornerRadius: 20).stroke(Color.primary.opacity(0.06)) }
        }
    }
}

struct NewAssignmentSheet: View {
    @EnvironmentObject var store: Store
    @Environment(\.dismiss) var dismiss
    /// 存为草稿后打开它
    var onDraft: ((String) -> Void)? = nil
    @State private var title = ""
    @State private var subject = ""
    @State private var asDraft = false
    @State private var graded = false

    var body: some View {
        NavigationStack {
            AppForm {
                TextField("作业名称，如 数学练习册 P12", text: $title)
                Section {
                    Toggle(isOn: $graded) {
                        VStack(alignment: .leading) {
                            Text("开启作业评分")
                            Text("给每位同学打完成度（0–100%），像考试一样统计，但只看完成度、不加减积分").font(.caption).foregroundStyle(.secondary)
                        }
                    }
                    Toggle(isOn: $asDraft) {
                        VStack(alignment: .leading) {
                            Text("先存为草稿")
                            Text("登记只保存在本机，确认后再手动上传或定时上传").font(.caption).foregroundStyle(.secondary)
                        }
                    }
                }
                Section("科目") {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack {
                            ForEach(store.data.subjects, id: \.self) { s in
                                Button(s) { subject = subject == s ? "" : s }
                                    .appButton(.glass)
                                    .tint(subject == s ? .accentColor : .gray)
                            }
                        }
                    }
                }
                Section {
                    Text("日期：\(fmtDate(Date()))").foregroundStyle(.secondary)
                }
            }
            .navigationTitle("布置作业")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(asDraft ? "创建草稿" : "创建") {
                        let t = title.trimmingCharacters(in: .whitespaces)
                        let name = t.isEmpty ? "\(subject.isEmpty ? "" : subject)作业 \(fmtDate(Date()))" : t
                        if asDraft, let c = store.data.currentClass {
                            var d = StatTable.newDraft(c, nil, title: name, subject: subject)
                            if graded { d.graded = true }
                            store.addDraft(d); dismiss()
                            store.say("已建草稿：只保存在本机，登记完再上传")
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { onDraft?(d.id) }
                        } else {
                            store.createAssignment(title: name, subject: subject, graded: graded)
                            dismiss()
                        }
                    }
                }
            }
        }
        .presentationDetents([.medium])
    }
}
