import SwiftUI
import LiquidUINative

enum LiquidPreferences {
    static let enabled = "liquidUIEnabled"
    static let glass = "liquidUIGlass"
    static let motion = "liquidUIMotion"
    static let lowPerformance = "liquidUILowPerformance"
    static let darkMode = "liquidUIDarkMode"
}

struct LiquidAppearance {
    let enabled: Bool
    let dark: Bool
    let glass: Bool
    let motion: Bool
    let accent: Color
    private let colors: LUITheme

    init(enabled: Bool, dark: Bool, glass: Bool, motion: Bool, theme: Palette) {
        self.enabled = enabled
        self.dark = dark
        self.glass = glass
        self.motion = motion
        let tokens = LUIThemeForAppearance(dark ? 1 : 0)
        colors = tokens
        accent = enabled && theme.id == "hyper" ? Color(liquid: tokens.accent) : theme.primary
    }

    var page: Color { Color(liquid: colors.page) }
    var foreground: Color { Color(liquid: colors.foreground) }
    var muted: Color { Color(liquid: colors.muted) }
    var panel: Color { Color(liquid: colors.panel) }
    var tint: Color { Color(liquid: colors.glass) }
    var edge: Color { Color(liquid: colors.edge) }
    var line: Color { Color(liquid: colors.line) }
    var track: Color { Color(liquid: colors.track) }
    var field: Color { Color(liquid: colors.field) }
    var lens: Color { Color(liquid: colors.lens) }
    var destructive: Color { Color(hex: dark ? 0xFF4245 : 0xFF383C) }
}

private extension Color {
    init(liquid: LUIColor) {
        self.init(red: liquid.red, green: liquid.green, blue: liquid.blue, opacity: liquid.alpha)
    }
}

private struct LiquidAppearanceKey: EnvironmentKey {
    static let defaultValue = LiquidAppearance(enabled: false, dark: false, glass: false, motion: false, theme: Palette.of("hyper"))
}

extension EnvironmentValues {
    var liquidAppearance: LiquidAppearance {
        get { self[LiquidAppearanceKey.self] }
        set { self[LiquidAppearanceKey.self] = newValue }
    }
}

enum LiquidMotion: Int32, Hashable, Sendable {
    case press, release, settle, lift, toggle

    var animation: Animation {
        if #available(iOS 17, *) { return Animation(LiquidSpringAnimation(motion: self)) }
        let parameters = LUISpringForControl(rawValue)
        return .interpolatingSpring(stiffness: parameters.stiffness, damping: parameters.damping)
    }
}

@available(iOS 17, *)
private struct LiquidSpringAnimation: CustomAnimation {
    let motion: LiquidMotion

    func animate<Value: VectorArithmetic>(value: Value, time: TimeInterval, context: inout AnimationContext<Value>) -> Value? {
        guard time < 0.85 else { return nil }
        var result = value
        result.scale(by: LUISpringProgress(motion.rawValue, time))
        return result
    }
}

struct LiquidAppearanceHost<Content: View>: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
    @AppStorage(LiquidPreferences.enabled) private var enabled = false
    @AppStorage(LiquidPreferences.glass) private var glass = true
    @AppStorage(LiquidPreferences.motion) private var motion = false
    @AppStorage(LiquidPreferences.lowPerformance) private var lowPerformance = false
    @AppStorage(LiquidPreferences.darkMode) private var darkMode = 0
    let theme: Palette
    @ViewBuilder var content: () -> Content

    var body: some View {
        let scheme: ColorScheme? = enabled ? (darkMode == 1 ? .light : darkMode == 2 ? .dark : nil) : nil
        let appearance = LiquidAppearance(
            enabled: enabled, dark: (scheme ?? colorScheme) == .dark,
            glass: glass && !lowPerformance && !reduceTransparency,
            motion: motion && !lowPerformance && !reduceMotion, theme: theme
        )
        content()
            .modifier(LiquidControlStyles(enabled: enabled))
            .environment(\.liquidAppearance, appearance)
            .tint(appearance.accent)
            .preferredColorScheme(scheme)
    }
}

enum LiquidSurfaceKind: Equatable { case card, bar, field, overlay }

struct LiquidSurface<Outline: InsettableShape>: View {
    @Environment(\.liquidAppearance) private var theme
    let shape: Outline
    var kind: LiquidSurfaceKind = .card

    var body: some View {
        ZStack {
            if theme.glass && kind != .overlay {
                shape.fill(.ultraThinMaterial)
                shape.fill(kind == .field ? theme.field : kind == .bar ? theme.tint : theme.panel.opacity(0.66))
            } else {
                shape.fill(theme.panel)
            }
            shape.strokeBorder(theme.edge, lineWidth: 0.7)
            if theme.glass && kind != .overlay {
                shape.strokeBorder(
                    LinearGradient(colors: [.white.opacity(theme.dark ? 0.14 : 0.59), .clear], startPoint: .topLeading, endPoint: .bottomTrailing),
                    lineWidth: 1
                )
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

struct LiquidBackdrop: View {
    @Environment(\.liquidAppearance) private var theme
    var body: some View {
        ZStack {
            theme.page
            if theme.glass {
                RadialGradient(colors: [theme.accent.opacity(theme.dark ? 0.25 : 0.18), .clear], center: .topLeading, startRadius: 4, endRadius: 600)
                RadialGradient(colors: [Color(hex: 0x7A5CFF).opacity(theme.dark ? 0.18 : 0.13), .clear], center: .bottomTrailing, startRadius: 10, endRadius: 540)
            }
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

struct AppList<Content: View>: View {
    @Environment(\.liquidAppearance) private var theme
    @ViewBuilder var content: () -> Content
    var body: some View {
        if theme.enabled {
            List { content().listRowBackground(theme.panel).listRowSeparatorTint(theme.line) }
                .listStyle(.insetGrouped)
                .scrollContentBackground(.hidden)
                .liquidPage()
        } else {
            List(content: content)
        }
    }
}

struct AppForm<Content: View>: View {
    @Environment(\.liquidAppearance) private var theme
    @ViewBuilder var content: () -> Content
    var body: some View {
        if theme.enabled {
            Form { content().listRowBackground(theme.panel).listRowSeparatorTint(theme.line) }
                .scrollContentBackground(.hidden)
                .liquidPage()
        } else {
            Form(content: content)
        }
    }
}

private struct LiquidPage: ViewModifier {
    @Environment(\.liquidAppearance) private var theme
    func body(content: Content) -> some View {
        if theme.enabled {
            content
                .background { LiquidBackdrop() }
                .toolbarBackground(theme.panel, for: .navigationBar)
                .toolbarBackground(.visible, for: .navigationBar)
                .navigationBarTitleDisplayMode(.inline)
        } else {
            content
        }
    }
}

extension View {
    func liquidPage() -> some View { modifier(LiquidPage()) }

    func appSurface(radius: CGFloat = 18, fallback: Color = Color(uiColor: .secondarySystemGroupedBackground)) -> some View {
        modifier(AppSurface(radius: radius, fallback: fallback))
    }

    func appBarSurface(radius: CGFloat = 0, fallback: Material = .regular) -> some View {
        modifier(AppBarSurface(radius: radius, fallback: fallback))
    }
}

private struct AppBarSurface: ViewModifier {
    @Environment(\.liquidAppearance) private var theme
    let radius: CGFloat
    let fallback: Material

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: radius)
        content.background {
            if theme.enabled { LiquidSurface(shape: shape, kind: .bar) }
            else { shape.fill(fallback) }
        }
    }
}

private struct AppSurface: ViewModifier {
    @Environment(\.liquidAppearance) private var theme
    let radius: CGFloat
    let fallback: Color
    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: radius)
        content.background {
            if theme.enabled { LiquidSurface(shape: shape) }
            else { shape.fill(fallback) }
        }
    }
}
