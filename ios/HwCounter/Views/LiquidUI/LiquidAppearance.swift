import SwiftUI
import LiquidUINative

enum LiquidPreferences {
    static let enabled = "liquidUIEnabled"
    static let enabledByDefault = true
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
    let onAccent: Color

    init(enabled: Bool, dark: Bool, glass: Bool, motion: Bool, theme: Palette) {
        self.enabled = enabled
        self.dark = dark
        self.glass = glass
        self.motion = motion
        let native = LUIThemeForAppearance(dark ? 1 : 0).accent
        let source = theme.id == "hyper"
            ? [native.red, native.green, native.blue]
            : [Double((theme.a >> 16) & 255), Double((theme.a >> 8) & 255), Double(theme.a & 255)].map { $0 / 255 }
        let adjusted = source.map { dark ? $0 * 0.83 + 0.17 : $0 * 0.76 }
        accent = enabled ? Color(red: adjusted[0], green: adjusted[1], blue: adjusted[2]) : theme.primary
        let linear = adjusted.map { $0 <= 0.04045 ? $0 / 12.92 : pow(($0 + 0.055) / 1.055, 2.4) }
        let luminance = 0.2126 * linear[0] + 0.7152 * linear[1] + 0.0722 * linear[2]
        onAccent = luminance > 0.179 ? .black : .white
    }

    var usesNativeGlass: Bool {
        #if compiler(>=6.2)
        if #available(iOS 26.0, *) { return enabled && glass }
        #endif
        return false
    }

    var page: Color { Color(hex: dark ? 0x111721 : 0xF2F5F9) }
    var foreground: Color { Color(hex: dark ? 0xF0F4FA : 0x172332) }
    var muted: Color { Color(hex: dark ? 0xA8B5C6 : 0x54657A) }
    var panel: Color { Color(hex: dark ? 0x1C2431 : 0xFFFFFF) }
    var edge: Color { foreground.opacity(dark ? 0.16 : 0.10) }
    var line: Color { foreground.opacity(dark ? 0.12 : 0.08) }
    var track: Color { Color(hex: dark ? 0x333F50 : 0xE1E8F0) }
    var field: Color { Color(hex: dark ? 0x242F3F : 0xEBF0F6) }
    var lens: Color { Color(hex: dark ? 0x46566C : 0xFFFFFF) }
    var destructive: Color { Color(hex: dark ? 0xFF9295 : 0xBA2636) }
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
    @AppStorage(LiquidPreferences.enabled) private var enabled = LiquidPreferences.enabledByDefault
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

enum LiquidSurfaceKind { case card, bar, field, overlay }

struct LiquidSurface<Outline: InsettableShape>: View {
    @Environment(\.liquidAppearance) private var theme
    let shape: Outline
    var kind: LiquidSurfaceKind = .card

    var body: some View {
        surface
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    @ViewBuilder private var surface: some View {
        switch kind {
        case .bar where theme.glass:
            #if compiler(>=6.2)
            if #available(iOS 26.0, *), theme.usesNativeGlass {
                shape.fill(Color.clear).glassEffect(.regular, in: shape)
            } else {
                material
            }
            #else
            material
            #endif
        case .field:
            shape.fill(theme.field).overlay { shape.strokeBorder(theme.line, lineWidth: 1) }
        case .card, .bar, .overlay:
            shape.fill(theme.panel).overlay { shape.strokeBorder(theme.line, lineWidth: 1) }
        }
    }

    private var material: some View {
        shape.fill(.regularMaterial).overlay { shape.strokeBorder(theme.edge, lineWidth: 1) }
    }
}

struct LiquidBackdrop: View {
    @Environment(\.liquidAppearance) private var theme
    var body: some View {
        ZStack {
            theme.page
            if theme.glass {
                RadialGradient(colors: [theme.accent.opacity(theme.dark ? 0.12 : 0.08), .clear], center: .topLeading, startRadius: 12, endRadius: 560)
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
        if theme.usesNativeGlass {
            content.background { LiquidBackdrop() }
        } else if theme.enabled {
            content
                .background { LiquidBackdrop() }
                .toolbarBackground(theme.page, for: .navigationBar)
                .toolbarBackground(.visible, for: .navigationBar)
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

struct LiquidGlassGroup<Content: View>: View {
    @Environment(\.liquidAppearance) private var theme
    @ViewBuilder var content: () -> Content

    var body: some View {
        #if compiler(>=6.2)
        if #available(iOS 26.0, *), theme.usesNativeGlass {
            GlassEffectContainer(spacing: 6) { content() }
        } else {
            content()
        }
        #else
        content()
        #endif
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
