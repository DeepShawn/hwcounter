import SwiftUI

enum AppButtonKind: Equatable { case row, quiet, glass, filled }

struct LiquidControlStyles: ViewModifier {
    let enabled: Bool
    func body(content: Content) -> some View {
        if enabled {
            content
                .toggleStyle(LiquidSwitchStyle())
                .textFieldStyle(LiquidTextFieldStyle())
        } else {
            content
        }
    }
}

private struct AppButtonModifier: ViewModifier {
    @Environment(\.liquidAppearance) private var theme
    let kind: AppButtonKind
    @ViewBuilder func body(content: Content) -> some View {
        if theme.enabled {
            #if compiler(>=6.2)
            if #available(iOS 26.0, *), theme.usesNativeGlass {
                switch kind {
                case .glass: content.buttonStyle(.glass)
                case .filled: content.buttonStyle(.glassProminent)
                case .row, .quiet: content.buttonStyle(LiquidButtonStyle(kind: kind))
                }
            } else {
                content.buttonStyle(LiquidButtonStyle(kind: kind))
            }
            #else
            content.buttonStyle(LiquidButtonStyle(kind: kind))
            #endif
        } else {
            switch kind {
            case .row: content.buttonStyle(.plain)
            case .quiet: content.buttonStyle(.automatic)
            case .glass: content.buttonStyle(.bordered)
            case .filled: content.buttonStyle(.borderedProminent)
            }
        }
    }
}

extension View {
    func appButton(_ kind: AppButtonKind) -> some View { modifier(AppButtonModifier(kind: kind)) }
}

private struct LiquidButtonStyle: ButtonStyle {
    @Environment(\.liquidAppearance) private var theme
    @Environment(\.isEnabled) private var enabled
    let kind: AppButtonKind

    func makeBody(configuration: Configuration) -> some View {
        let destructive = configuration.role == .destructive
        let ink = destructive ? theme.destructive : theme.accent
        let foreground: Color
        if kind == .filled {
            foreground = destructive ? (theme.dark ? .black : .white) : theme.onAccent
        } else {
            foreground = destructive || kind == .quiet ? ink : theme.foreground
        }
        return configuration.label
            .padding(.horizontal, kind == .row ? 0 : kind == .quiet ? 9 : 14)
            .padding(.vertical, kind == .row ? 0 : 6)
            .frame(minHeight: kind == .row ? nil : 44)
            .foregroundStyle(foreground)
            .background {
                switch kind {
                case .filled:
                    Capsule().fill(ink)
                case .glass:
                    LiquidSurface(shape: Capsule(), kind: .bar)
                case .quiet, .row:
                    Color.clear
                }
            }
            .overlay {
                Capsule().fill(configuration.isPressed ? theme.foreground.opacity(kind == .filled ? 0.16 : 0.08) : .clear)
                    .allowsHitTesting(false)
            }
            .contentShape(Rectangle())
            .opacity(enabled ? 1 : 0.46)
            .scaleEffect(theme.motion && configuration.isPressed && kind != .row ? 1.035 : 1)
            .animation(theme.motion ? (configuration.isPressed ? LiquidMotion.press.animation : LiquidMotion.release.animation) : nil,
                       value: configuration.isPressed)
    }
}

private struct LiquidTextFieldStyle: TextFieldStyle {
    func _body(configuration: TextField<_Label>) -> some View {
        configuration
            .padding(.horizontal, 13)
            .padding(.vertical, 9)
            .background { LiquidSurface(shape: RoundedRectangle(cornerRadius: 13), kind: .field) }
    }
}

private struct LiquidEditorModifier: ViewModifier {
    @Environment(\.liquidAppearance) private var theme
    func body(content: Content) -> some View {
        if theme.enabled {
            content.scrollContentBackground(.hidden)
                .padding(6)
                .background { LiquidSurface(shape: RoundedRectangle(cornerRadius: 14), kind: .field) }
        } else {
            content
        }
    }
}

extension View {
    func liquidEditor() -> some View { modifier(LiquidEditorModifier()) }
    func appRoundedField() -> some View { modifier(AppRoundedField()) }
    func appToggleButton() -> some View { modifier(AppToggleButton()) }

    func appSearch(_ title: String, text: Binding<String>) -> some View {
        modifier(AppSearch(title: title, text: text))
    }
}

struct LiquidSearchField: View {
    @FocusState private var focused: Bool
    let title: String
    @Binding var text: String
    var autofocus = false

    init(_ title: String, text: Binding<String>, autofocus: Bool = false) {
        self.title = title
        _text = text
        self.autofocus = autofocus
    }

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: "magnifyingglass").foregroundStyle(.secondary).accessibilityHidden(true)
            TextField(title, text: $text)
                .textFieldStyle(.plain)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .focused($focused)
                .submitLabel(.search)
            if !text.isEmpty {
                Button { text = "" } label: {
                    Image(systemName: "xmark.circle.fill").accessibilityLabel("清除搜索")
                }.appButton(.quiet)
            }
        }
        .padding(.horizontal, 14)
        .frame(minHeight: 44)
        .background { LiquidSurface(shape: Capsule(), kind: .field) }
        .onAppear { if autofocus { focused = true } }
    }
}

private struct AppSearch: ViewModifier {
    @Environment(\.liquidAppearance) private var theme
    let title: String
    @Binding var text: String

    func body(content: Content) -> some View {
        if theme.enabled && !theme.usesNativeGlass {
            content
                .scrollDismissesKeyboard(.interactively)
                .safeAreaInset(edge: .top, spacing: 0) {
                    LiquidSearchField(title, text: $text)
                        .frame(maxWidth: 640)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 6)
                }
        } else {
            content.searchable(text: $text, prompt: Text(title))
        }
    }
}

private struct AppRoundedField: ViewModifier {
    @Environment(\.liquidAppearance) private var theme
    func body(content: Content) -> some View {
        if theme.enabled { content.textFieldStyle(LiquidTextFieldStyle()) }
        else { content.textFieldStyle(.roundedBorder) }
    }
}

private struct AppToggleButton: ViewModifier {
    @Environment(\.liquidAppearance) private var theme
    func body(content: Content) -> some View {
        if theme.enabled { content.toggleStyle(LiquidToggleButtonStyle()) }
        else { content.toggleStyle(.button) }
    }
}

private struct LiquidToggleButtonStyle: ToggleStyle {
    func makeBody(configuration: Configuration) -> some View {
        Button { configuration.isOn.toggle() } label: { configuration.label }
            .appButton(configuration.isOn ? .filled : .glass)
            .accessibilityAddTraits(configuration.isOn ? .isSelected : [])
    }
}

private struct LiquidSwitchStyle: ToggleStyle {
    @Environment(\.liquidAppearance) private var theme

    @ViewBuilder
    func makeBody(configuration: Configuration) -> some View {
        let isOn = Binding(get: { configuration.isOn }, set: { configuration.isOn = $0 })
        if theme.usesNativeGlass {
            Toggle(isOn: isOn) { configuration.label }.toggleStyle(.switch)
        } else {
            LiquidSwitch(isOn: isOn, label: configuration.label)
        }
    }
}

private struct LiquidSwitch<Label: View>: View {
    @Environment(\.liquidAppearance) private var theme
    @Environment(\.layoutDirection) private var direction
    @GestureState private var drag: CGFloat? = nil
    @Binding var isOn: Bool
    let label: Label

    var body: some View {
        let sign: CGFloat = direction == .rightToLeft ? -1 : 1
        let value: CGFloat = isOn ? 1 : 0
        let position = drag ?? value
        Button {
            isOn.toggle()
        } label: {
            HStack(spacing: 12) {
                label
                Spacer(minLength: 8)
                ZStack {
                    Capsule().fill(theme.track)
                    Capsule().fill(Color(hex: theme.dark ? 0x30D158 : 0x34C759).opacity(position))
                    Capsule()
                        .fill(theme.dark ? Color(hex: 0xF5F5FA) : .white)
                        .frame(width: drag == nil ? 32 : 36, height: drag == nil ? 20 : 24)
                        .shadow(color: .black.opacity(0.16), radius: 2, y: 1)
                        .offset(x: (position - 0.5) * 23 * sign)
                }
                .frame(width: 62, height: 26)
                .padding(.vertical, 8)
                .contentShape(Rectangle())
                .simultaneousGesture(
                    DragGesture(minimumDistance: 8)
                        .updating($drag) { event, state, _ in
                            guard abs(event.translation.width) > abs(event.translation.height) else { return }
                            state = min(1, max(0, value + sign * event.translation.width / 23))
                        }
                        .onEnded { event in
                            guard abs(event.translation.width) > abs(event.translation.height) else { return }
                            isOn = value + sign * event.translation.width / 23 >= 0.5
                        }
                )
            }
            .foregroundStyle(theme.foreground)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityValue(isOn ? "开启" : "关闭")
        .accessibilityAdjustableAction { adjustment in
            switch adjustment {
            case .increment: isOn = true
            case .decrement: isOn = false
            @unknown default: break
            }
        }
        .animation(theme.motion && drag == nil ? LiquidMotion.toggle.animation : nil, value: isOn)
    }
}

struct AppSegmented<Value: Hashable>: View {
    @Environment(\.liquidAppearance) private var theme
    @Environment(\.layoutDirection) private var direction
    @Namespace private var segments
    @GestureState private var dragging: Int? = nil
    let title: String
    @Binding var selection: Value
    let options: [(Value, String)]
    let icons: [String]?

    init(_ title: String, selection: Binding<Value>, options: [(Value, String)], icons: [String]? = nil) {
        self.title = title
        _selection = selection
        self.options = options
        self.icons = icons
    }

    var body: some View {
        if theme.enabled && !options.isEmpty {
            GeometryReader { proxy in
                HStack(spacing: 0) {
                    ForEach(options.indices, id: \.self) { index in
                        let option = options[index]
                        let selected = dragging.map { $0 == index } ?? (option.0 == selection)
                        Button { selection = option.0 } label: {
                            VStack(spacing: 3) {
                                if let icons, icons.indices.contains(index) {
                                    Image(systemName: icons[index]).font(.system(size: 18, weight: selected ? .semibold : .regular))
                                }
                                Text(option.1).font((icons == nil ? Font.subheadline : .caption).weight(selected ? .semibold : .regular))
                            }
                                .lineLimit(2)
                                .multilineTextAlignment(.center)
                                .frame(maxWidth: .infinity, maxHeight: .infinity)
                                .foregroundStyle(selected ? theme.foreground : theme.muted)
                                .background {
                                    if selected {
                                        Capsule().fill(theme.dark ? theme.lens : .white)
                                            .matchedGeometryEffect(id: "selection", in: segments)
                                    }
                                }
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(option.0 == selection ? .isSelected : [])
                    }
                }
                .padding(3)
                .background { LiquidSurface(shape: Capsule(), kind: .bar) }
                .simultaneousGesture(
                    DragGesture(minimumDistance: 8)
                        .updating($dragging) { event, state, _ in
                            if abs(event.translation.width) > abs(event.translation.height) {
                                state = index(at: event.location.x, width: proxy.size.width)
                            }
                        }
                        .onEnded { event in
                            if abs(event.translation.width) > abs(event.translation.height) {
                                selection = options[index(at: event.location.x, width: proxy.size.width)].0
                            }
                        }
                )
                .animation(theme.motion ? LiquidMotion.settle.animation : nil, value: selection)
                .animation(theme.motion ? LiquidMotion.lift.animation : nil, value: dragging)
            }
            .frame(height: icons == nil ? 44 : 56)
            .accessibilityElement(children: .contain)
            .accessibilityLabel(title)
        } else {
            Picker(title, selection: $selection) {
                ForEach(options.indices, id: \.self) { Text(options[$0].1).tag(options[$0].0) }
            }
            .pickerStyle(.segmented)
        }
    }

    private func index(at x: CGFloat, width: CGFloat) -> Int {
        let ratio = min(1, max(0, x / max(1, width)))
        let progress = direction == .rightToLeft ? 1 - ratio : ratio
        return min(options.count - 1, Int(progress * CGFloat(options.count)))
    }
}

struct AppMenu<Actions: View, MenuLabel: View>: View {
    @Environment(\.liquidAppearance) private var theme
    @State private var showing = false
    @State private var pendingAction: (() -> Void)?
    @ViewBuilder var actions: () -> Actions
    @ViewBuilder var label: () -> MenuLabel

    var body: some View {
        if theme.enabled && !theme.usesNativeGlass {
            Button { showing = true } label: { label() }
                .appButton(.glass)
                .popover(isPresented: $showing, arrowEdge: .top) {
                    ViewThatFits(in: .vertical) {
                        menuContent
                        ScrollView { menuContent }
                    }
                    .frame(width: 288)
                    .frame(maxHeight: 440)
                    .background(theme.panel)
                    .modifier(LiquidPopoverBackground(color: theme.panel))
                    .onDisappear {
                        guard let action = pendingAction else { return }
                        pendingAction = nil
                        DispatchQueue.main.async { action() }
                    }
                }
        } else {
            Menu(content: actions, label: label)
        }
    }

    private var menuContent: some View {
        VStack(alignment: .leading, spacing: 2) { actions() }
            .padding(8)
            .buttonStyle(LiquidMenuItemStyle { action in
                pendingAction = action
                showing = false
            })
    }
}

private struct LiquidPopoverBackground: ViewModifier {
    let color: Color
    @ViewBuilder func body(content: Content) -> some View {
        if #available(iOS 16.4, *) {
            content.presentationBackground(color).presentationCompactAdaptation(.popover)
        } else {
            content
        }
    }
}

private struct LiquidMenuItemStyle: PrimitiveButtonStyle {
    let select: (@escaping () -> Void) -> Void
    func makeBody(configuration: Configuration) -> some View {
        Button(role: configuration.role) {
            select(configuration.trigger)
        } label: {
            configuration.label.frame(maxWidth: .infinity, minHeight: 38, alignment: .leading)
                .padding(.horizontal, 10)
        }
        .buttonStyle(LiquidButtonStyle(kind: .row))
    }
}

struct AppChoices<Value: Hashable>: View {
    @Environment(\.liquidAppearance) private var theme
    let title: String
    @Binding var selection: Value
    let options: [(Value, String)]

    init(_ title: String, selection: Binding<Value>, options: [(Value, String)]) {
        self.title = title
        _selection = selection
        self.options = options
    }

    var body: some View {
        if theme.enabled {
            HStack(spacing: 10) {
                Text(title)
                Spacer(minLength: 4)
                AppMenu {
                    ForEach(options.indices, id: \.self) { index in
                        let option = options[index]
                        Button { selection = option.0 } label: {
                            if option.0 == selection { Label(option.1, systemImage: "checkmark") }
                            else { Text(option.1) }
                        }
                        .accessibilityAddTraits(option.0 == selection ? .isSelected : [])
                    }
                } label: {
                    HStack(spacing: 6) {
                        Text(options.first { $0.0 == selection }?.1 ?? "选择").lineLimit(2)
                        Image(systemName: "chevron.down").font(.caption)
                    }
                }
                .disabled(options.isEmpty)
            }
        } else {
            Picker(title, selection: $selection) {
                ForEach(options.indices, id: \.self) { Text(options[$0].1).tag(options[$0].0) }
            }
        }
    }
}

struct AppStepper<Value: Strideable>: View {
    @Environment(\.liquidAppearance) private var theme
    let title: String
    @Binding var value: Value
    let range: ClosedRange<Value>
    var step: Value.Stride = 1

    init(_ title: String, value: Binding<Value>, in range: ClosedRange<Value>, step: Value.Stride = 1) {
        self.title = title
        _value = value
        self.range = range
        self.step = step
    }

    var body: some View {
        if theme.enabled {
            HStack(spacing: 8) {
                Text(title)
                Spacer(minLength: 4)
                LiquidGlassGroup {
                    HStack(spacing: 8) {
                        Button { value = max(range.lowerBound, value.advanced(by: -step)) } label: {
                            Image(systemName: "minus").accessibilityLabel("减少 \(title)")
                        }
                        .appButton(.glass)
                        .disabled(value <= range.lowerBound)
                        Button { value = min(range.upperBound, value.advanced(by: step)) } label: {
                            Image(systemName: "plus").accessibilityLabel("增加 \(title)")
                        }
                        .appButton(.glass)
                        .disabled(value >= range.upperBound)
                    }
                }
            }
        } else {
            Stepper(title, value: $value, in: range, step: step)
        }
    }
}

struct AppDateField: View {
    @Environment(\.liquidAppearance) private var theme
    @State private var showing = false
    let title: String
    @Binding var selection: Date
    var earliest: Date?
    let components: DatePickerComponents

    init(_ title: String, selection: Binding<Date>, earliest: Date? = nil, displayedComponents: DatePickerComponents = [.date, .hourAndMinute]) {
        self.title = title
        _selection = selection
        self.earliest = earliest
        components = displayedComponents
    }

    var body: some View {
        if theme.enabled {
            HStack {
                Text(title)
                Spacer(minLength: 4)
                Button { showing = true } label: {
                    Label(selection.formatted(date: .abbreviated, time: components.contains(.hourAndMinute) ? .shortened : .omitted), systemImage: "calendar")
                        .lineLimit(2)
                }
                .appButton(.glass)
                .popover(isPresented: $showing, arrowEdge: .top) {
                    VStack(alignment: .leading, spacing: 8) {
                        if components.contains(.date) { picker(.date).datePickerStyle(.graphical) }
                        if components.contains(.hourAndMinute) { picker(.hourAndMinute) }
                        Button("完成") { showing = false }.appButton(.filled).frame(maxWidth: .infinity, alignment: .trailing)
                    }
                    .padding(12)
                    .frame(idealWidth: 320)
                    .background(theme.panel)
                    .modifier(LiquidPopoverBackground(color: theme.panel))
                }
            }
        } else {
            picker(components)
        }
    }

    @ViewBuilder private func picker(_ components: DatePickerComponents) -> some View {
        if let earliest {
            DatePicker(title, selection: $selection, in: earliest..., displayedComponents: components)
        } else {
            DatePicker(title, selection: $selection, displayedComponents: components)
        }
    }
}
