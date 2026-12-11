import SwiftUI

struct HomeworkIntensityView: View {
    @EnvironmentObject private var store: Store
    @AppStorage("homeworkIntensityPresets") private var stored = Data()
    @State private var preview: HomeworkIntensity?
    @State private var saving = false
    @State private var reordering = false
    @State private var name = ""

    private let levels = HomeworkIntensity.allCases
    private var library: HomeworkPresetLibrary {
        (try? JSONDecoder().decode(HomeworkPresetLibrary.self, from: stored)) ?? HomeworkPresetLibrary()
    }
    private var applied: HomeworkIntensity? { library.activeLevel(for: HomeworkScoring(store.data.rules)) }
    private var level: HomeworkIntensity { preview ?? applied ?? .medium }

    var body: some View {
        AppForm {
            Section {
                VStack(spacing: 12) {
                    HStack {
                        Text(applied.map { "当前 \($0.label)" } ?? "当前 自定义")
                            .font(.caption).foregroundStyle(.secondary)
                        Spacer()
                        Button { preview = .medium } label: {
                            Image(systemName: "arrow.counterclockwise").accessibilityLabel("预览 Medium")
                        }
                        .appButton(.glass)
                        .disabled(level == .medium)
                    }
                    Text(level.label).font(.title2.weight(.semibold))
                    if library.slots.isEmpty {
                        Text("尚未保存规则").font(.subheadline).foregroundStyle(.secondary)
                    } else {
                        Button(library.slots[level]?.name ?? "尚未保存规则") { reordering = true }
                            .appButton(.quiet)
                    }
                    EffortRail(title: "惩戒强度", labels: levels.map(\.label), index: Binding(
                        get: { level.rawValue }, set: { preview = levels[$0] }
                    ), emphaticLast: true)
                }
                .padding(.vertical, 6)
                if let preset = library.slots[level] {
                    let scoring = preset.scoring
                    let missing = scoring.escalation.enabled ? scoring.escalation.describe() : signed(scoring.missing)
                    Text("已交 \(signed(scoring.submitted)) · 优秀 \(signed(scoring.excellent)) · 迟交 \(signed(scoring.late)) · 未交 \(missing) · 请假 \(signed(scoring.leave))")
                        .font(.callout).foregroundStyle(.secondary)
                    if level != applied && !store.readOnly {
                        Button("应用规则") { apply(preset, at: level) }.appButton(.filled)
                    }
                } else {
                    Text("在计分规则中调整分值，然后把当前规则保存到 \(level.label)。")
                        .font(.callout).foregroundStyle(.secondary)
                }
                if !store.readOnly {
                    Button("保存当前规则") {
                        preview = level
                        name = library.slots[level]?.name ?? level.label
                        saving = true
                    }.appButton(.glass)
                    if !library.slots.isEmpty {
                        Button("排列预设") { reordering = true }.appButton(.glass)
                    }
                }
            }
        }
        .navigationTitle("惩戒强度")
        .sheet(isPresented: $saving) { saveSheet }
        .sheet(isPresented: $reordering) { orderSheet }
    }

    private var saveSheet: some View {
        NavigationStack {
            AppForm {
                Section {
                    TextField("预设名称", text: $name)
                        .appRoundedField()
                        .onChange(of: name) { if $0.count > 24 { name = String($0.prefix(24)) } }
                    Button(library.slots[level] == nil ? "保存" : "覆盖预设") {
                        guard !store.readOnly else { return }
                        let title = name.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !title.isEmpty else { return }
                        var updated = library
                        updated.slots[level] = HomeworkPreset(name: title, scoring: HomeworkScoring(store.data.rules))
                        write(updated)
                        saving = false
                        store.say("已保存到 \(level.label)")
                    }
                    .appButton(.filled)
                    .disabled(store.readOnly || name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .navigationTitle("保存到 \(level.label)")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("取消") { saving = false } } }
        }
        .presentationDetents([.medium, .large])
    }

    private var orderSheet: some View {
        NavigationStack {
            AppList {
                Section {
                    ForEach(levels) { position in
                        HStack {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(position.label).font(.caption).foregroundStyle(.secondary)
                                Text(library.slots[position]?.name ?? "未保存")
                            }
                            Spacer()
                            if library.slots[position] != nil && !store.readOnly {
                                moveButton(position, offset: -1, icon: "arrow.up", title: "上移")
                                moveButton(position, offset: 1, icon: "arrow.down", title: "下移")
                            }
                        }
                    }
                } footer: {
                    Text("预设保存在本机。移到已有规则的档位时，两档互换。")
                }
            }
            .navigationTitle("排列预设")
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成") { reordering = false } } }
        }
    }

    private func moveButton(_ from: HomeworkIntensity, offset: Int, icon: String, title: String) -> some View {
        let destination = HomeworkIntensity(rawValue: from.rawValue + offset)
        return Button {
            guard !store.readOnly, let to = destination else { return }
            let selected = level
            var updated = library
            updated.move(from: from, to: to)
            write(updated)
            if selected == from { preview = to }
            else if selected == to { preview = from }
        } label: {
            Image(systemName: icon).accessibilityLabel("\(from.label) \(title)")
        }
        .appButton(.glass)
        .disabled(destination == nil)
    }

    private func apply(_ preset: HomeworkPreset, at intensity: HomeworkIntensity) {
        guard !store.readOnly else { return }
        store.update { $0.rules = preset.scoring.applying(to: $0.rules) }
        var updated = library
        updated.lastApplied = intensity
        write(updated)
        store.say("已应用 \(preset.name)，作业积分已重算")
    }

    private func write(_ updated: HomeworkPresetLibrary) {
        if let encoded = try? JSONEncoder().encode(updated) { stored = encoded }
    }
}
