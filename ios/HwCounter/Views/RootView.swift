import SwiftUI

@main
struct HwCounterApp: App {
    @StateObject private var store = Store()
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            LiquidAppearanceHost(theme: Palette.of(store.data.theme)) {
                RootView().environmentObject(store)
            }
        }
        .onChange(of: phase) { p in
            if p == .active { store.onActive() }
            else if p == .background { LocalJSONFile.flush() }
        }
    }
}

enum Pane: String, CaseIterable, Identifiable {
    case homework, heatmap, plagiarism, scores, exams, roster, settings, stats
    var id: String { rawValue }
    var title: String { ["作业", "热力图", "抄袭关系", "积分", "考试", "名单", "设置", "统计"][Pane.allCases.firstIndex(of: self)!] }
    var icon: String { ["house", "square.grid.3x3.fill", "arrow.triangle.branch", "star.circle", "doc.text", "person.3", "gearshape", "chart.bar"][Pane.allCases.firstIndex(of: self)!] }
    static let tabs: [Self] = [.homework, .roster, .scores, .stats, .settings]
}

struct RootView: View {
    @EnvironmentObject var store: Store
    @Environment(\.liquidAppearance) private var appearance
    @AppStorage("onboarded") private var onboarded = false
    @State private var section: Pane? = .homework
    @State private var showClasses = false

    var body: some View {
        navigation
            .overlay(alignment: .top) {
                ZStack { toast }.animation(.spring(response: 0.3, dampingFraction: 0.8), value: store.toast)
            }
            .sheet(isPresented: $showClasses) { ClassesSheet() }
            .sheet(isPresented: Binding(get: { !onboarded }, set: { if !$0 { onboarded = true } })) {
                OnboardingView { onboarded = true }
            }
            .sheet(isPresented: Binding(get: { store.sync.conflict != nil }, set: { _ in })) { ConflictSheet() }
    }

    private var current: Pane {
        if store.readOnly && section == .roster { return .homework }
        if !appearance.enabled && section == .stats { return .heatmap }
        return section ?? .homework
    }

    @ViewBuilder private var navigation: some View {
        if appearance.enabled {
            liquidTabs
        } else {
            originalNavigation
                .safeAreaInset(edge: .bottom) {
                    if store.readOnly { PreviewBanner { section = .settings } }
                }
        }
    }

    private var originalNavigation: some View {
        NavigationSplitView {
            List(selection: $section) {
                Section {
                    Button { showClasses = true } label: { classHeader }
                        .appButton(.row)
                }
                Section {
                    // 预览模式不显示名单（热力图照常显示）
                    ForEach(Pane.allCases.filter { $0 != .stats && !(store.readOnly && $0 == .roster) }) { s in
                        NavigationLink(value: s) { Label(s.title, systemImage: s == .homework ? "checklist" : s.icon) }
                    }
                }
                if let c = store.data.currentClass, !c.assignments.isEmpty {
                    Section("今日概况") { TodayCard(c: c) }
                }
            }
            .navigationTitle("作业通")
            .safeAreaInset(edge: .bottom) { syncFooter }
        } detail: {
            NavigationStack { page(current) }
        }
    }

    @ViewBuilder private func page(_ pane: Pane) -> some View {
        switch pane {
        case .homework: AssignmentsView()
        case .heatmap: HeatmapView()
        case .plagiarism: PlagiarismView()
        case .scores: ScoresView()
        case .exams: ExamsView()
        case .roster: RosterView()
        case .settings: SettingsView()
        case .stats: StatisticsView()
        }
    }

    @ViewBuilder private var liquidTabs: some View {
        let tabs = Pane.tabs.filter { !(store.readOnly && $0 == .roster) }
        let active = Binding<Pane>(get: { tabs.contains(current) ? current : .stats }, set: { section = $0 })
        if #available(iOS 18.0, *) {
            TabView(selection: active) {
                ForEach(tabs) { pane in
                    Tab(pane == .homework ? "首页" : pane.title, systemImage: pane.icon, value: pane) {
                        tabPage(pane)
                    }
                }
            }
            .tabViewStyle(.sidebarAdaptable)
        } else {
            TabView(selection: active) {
                ForEach(tabs) { pane in
                    tabPage(pane)
                        .tabItem { Label(pane == .homework ? "首页" : pane.title, systemImage: pane.icon) }
                        .tag(pane)
                }
            }
        }
    }

    private func tabPage(_ pane: Pane) -> some View {
        NavigationStack {
            page(pane)
                .navigationBarTitleDisplayMode(.large)
                .toolbar {
                    ToolbarItem(placement: .navigationBarLeading) {
                        Button { showClasses = true } label: {
                            Label("切换班级", systemImage: "rectangle.3.group")
                        }
                    }
                }
                .liquidPage()
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if store.readOnly && pane != .settings {
                PreviewBanner { section = .settings }
            }
        }
    }

    private var classHeader: some View {
        let c = store.data.currentClass
        return HStack(spacing: 12) {
            Image(systemName: lineSymbol(c?.emoji ?? "🎒")).font(.system(size: 28)).foregroundStyle(Color.accentColor)
                .frame(width: 54, height: 54)
                .background(Palette.of(store.data.theme).gradient.opacity(0.25), in: RoundedRectangle(cornerRadius: 14))
            VStack(alignment: .leading, spacing: 2) {
                Text(c?.name ?? "还没有班级").font(.headline)
                Text(c.map { "\($0.students.count) 名学生 · \($0.assignments.count) 次作业" } ?? (store.readOnly ? "等待老师公开数据" : "点这里新建班级"))
                    .font(.caption).foregroundStyle(.secondary)
            }
            Spacer()
            Image(systemName: "chevron.up.chevron.down").foregroundStyle(.secondary)
        }
        .contentShape(Rectangle())
    }

    @ViewBuilder private var syncFooter: some View {
        if store.sync.email != nil && !store.isMember {
            HStack(spacing: 6) {
                if store.sync.busy { ProgressView().controlSize(.small) }
                else { Image(systemName: store.sync.error ? "exclamationmark.icloud" : "checkmark.icloud").foregroundStyle(store.sync.error ? .red : .green) }
                Text(store.sync.message.isEmpty ? "云同步已开启" : store.sync.message).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                Spacer()
            }
            .padding(.horizontal).padding(.vertical, 8)
            .background(.bar)
        }
    }

    @ViewBuilder private var toast: some View {
        if let t = store.toast {
            HStack(spacing: 12) {
                Text(t).font(.callout.weight(.medium))
                if store.canUndo && !store.readOnly {
                    Button("撤销") { store.undo(); store.toast = nil }.font(.callout.bold())
                }
            }
            .padding(.horizontal, 18).padding(.vertical, 12)
            .background {
                if appearance.enabled { LiquidSurface(shape: Capsule(), kind: .overlay) }
                else { Capsule().fill(.regularMaterial) }
            }
            .shadow(radius: 8, y: 3)
            .padding(.top, 8)
            .transition(.move(edge: .top).combined(with: .opacity))
        }
    }
}

private struct StatisticsView: View {
    @EnvironmentObject var store: Store
    var body: some View {
        AppList {
            if let c = store.data.currentClass, !c.assignments.isEmpty { Section("作业概况") { HomeworkOverviewChart(c: c) } }
            if let r = store.data.currentClass?.gradeReport() { GradeReportSection(report: r) }
            if let c = store.data.currentClass, c.analysisExams.contains(where: { !$0.scores.isEmpty }) { Section("考试走势") { ExamOverviewCharts(c: c) } }
            Section("作业分析") {
                NavigationLink { HeatmapView() } label: { Label("提交热力图", systemImage: "square.grid.3x3.fill") }
                NavigationLink { PlagiarismView() } label: { Label("抄袭关系", systemImage: "arrow.triangle.branch") }
            }
            Section("考试") {
                NavigationLink { ExamsView() } label: { Label("考试与排名", systemImage: "doc.text") }
            }
        }
        .navigationTitle("统计")
    }
}

struct TodayCard: View {
    let c: SchoolClass
    var body: some View {
        let a = c.assignments.sorted { $0.createdAt > $1.createdAt }.first!
        let s = c.summary(a)
        HStack(spacing: 12) {
            Ring(value: s.rate, color: .accentColor).frame(width: 46, height: 46)
            VStack(alignment: .leading, spacing: 3) {
                Text(a.title).font(.subheadline.bold()).lineLimit(1)
                Text("已交 \(s.handedIn)/\(s.expected) · 未交 \(s.c(.MISSING))").font(.caption).foregroundStyle(.secondary)
            }
        }
        .padding(.vertical, 4)
    }
}

/// 班级切换 / 新建 / 改名 / 删除
struct ClassesSheet: View {
    @EnvironmentObject var store: Store
    @Environment(\.dismiss) var dismiss
    @State private var editing: SchoolClass? = nil
    @State private var adding = false
    @State private var name = ""
    @State private var emoji = "🎒"
    private let emojis = ["🎒", "📚", "✏️", "🧪", "🌏", "🎨", "⚽️", "🎵", "🦊", "🐼", "🚀", "🌟"]

    var body: some View {
        NavigationStack {
            AppList {
                ForEach(store.data.classes) { c in
                    Button {
                        store.switchClass(c.id); dismiss()
                    } label: {
                        HStack {
                            Image(systemName: lineSymbol(c.emoji)).font(.title2).foregroundStyle(Color.accentColor)
                            VStack(alignment: .leading) {
                                Text(c.name).font(.headline)
                                Text("\(c.students.count) 名学生 · \(c.assignments.count) 次作业").font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            if c.id == store.data.currentClass?.id { Image(systemName: "checkmark.circle.fill").foregroundStyle(Color.accentColor) }
                        }
                    }
                    .appButton(.row)
                    .swipeActions {
                        if !store.readOnly {
                            Button(role: .destructive) { store.deleteClass(c.id) } label: { Label("删除", systemImage: "trash") }
                            Button { editing = c; name = c.name; emoji = c.emoji } label: { Label("改名", systemImage: "pencil") }.tint(.orange)
                        }
                    }
                }
                if !store.readOnly {
                    Button { adding = true; name = ""; emoji = "🎒" } label: { Label("新建班级", systemImage: "plus.circle.fill") }
                }
            }
            .navigationTitle("班级")
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成") { dismiss() } } }
            .sheet(isPresented: Binding(get: { adding || editing != nil }, set: { if !$0 { adding = false; editing = nil } })) {
                NavigationStack {
                    AppForm {
                        TextField("班级名称，如 三年二班", text: $name)
                        LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 6)) {
                            ForEach(emojis, id: \.self) { e in
                                Image(systemName: lineSymbol(e)).font(.title).frame(width: 48, height: 48)
                                    .background(e == emoji ? Color.accentColor.opacity(0.2) : .clear, in: RoundedRectangle(cornerRadius: 10))
                                    .onTapGesture { emoji = e }
                            }
                        }
                    }
                    .navigationTitle(editing == nil ? "新建班级" : "修改班级")
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) { Button("取消") { adding = false; editing = nil } }
                        ToolbarItem(placement: .confirmationAction) {
                            Button("保存") {
                                let n = name.trimmingCharacters(in: .whitespaces)
                                if let e = editing { store.renameClass(e.id, name: n, emoji: emoji) } else { store.addClass(name: n, emoji: emoji) }
                                adding = false; editing = nil
                            }.disabled(name.trimmingCharacters(in: .whitespaces).isEmpty)
                        }
                    }
                }
                .presentationDetents([.medium])
            }
        }
    }
}

/// 本机和云端都改过：选择怎么处理
struct ConflictSheet: View {
    @EnvironmentObject var store: Store
    var body: some View {
        VStack(spacing: 18) {
            Image(systemName: "icloud").font(.system(size: 50, weight: .light)).foregroundStyle(Color.accentColor)
            Text("本机和云端都有改动").font(.title2.bold())
            Text("可能是在别的设备（安卓 / 网页 / 另一台 iPad）上也改过。请选择怎么处理：").foregroundStyle(.secondary).multilineTextAlignment(.center)
            VStack(spacing: 10) {
                Button { Task { await store.resolve(2) } } label: { Label("合并两边（推荐）", systemImage: "arrow.triangle.merge").frame(maxWidth: .infinity) }
                    .appButton(.filled)
                Button { Task { await store.resolve(0) } } label: { Label("使用云端的数据", systemImage: "icloud.and.arrow.down").frame(maxWidth: .infinity) }
                    .appButton(.glass)
                Button { Task { await store.resolve(1) } } label: { Label("用本机覆盖云端", systemImage: "icloud.and.arrow.up").frame(maxWidth: .infinity) }
                    .appButton(.glass).tint(.orange)
            }
            .controlSize(.large)
        }
        .padding(28)
        .interactiveDismissDisabled()
        .presentationDetents([.medium])
    }
}
