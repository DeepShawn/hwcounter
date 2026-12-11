#include "LiquidUINative.h"
#include "Upstream/palette.hpp"
#include "Upstream/spring.hpp"

namespace {
LUIColor convert(liquidui::Color color) {
    return {color.r / 255.0, color.g / 255.0, color.b / 255.0, color.a};
}
}

LUITheme LUIThemeForAppearance(int32_t dark) {
    const auto p = liquidui::palette(dark != 0);
    return {
        convert(p.background), convert(p.foreground), convert(p.muted), convert(p.line), convert(p.subtle),
        convert(p.glass), convert(p.edge), convert(p.fill), convert(p.track), convert(p.field), convert(p.selected),
    };
}

LUISpring LUISpringForControl(int32_t control) {
    // Button press/release, selection settle, lens lift, and switch travel use LiquidUI timings.
    switch (control) {
        case 0: return {515, 27.3};
        case 1: return {250, 11.8};
        case 2: return {1024, 58.9};
        case 3: return {576, 44.2};
        case 4: return {1000, 80};
        default: return {1024, 58.9};
    }
}

double LUISpringProgress(int32_t control, double seconds) {
    const auto parameters = LUISpringForControl(control);
    liquidui::Spring motion;
    motion.to(1);
    double remaining = std::clamp(seconds, 0.0, 1.0);
    while (remaining > 0 && motion.moving()) {
        const double step = std::min(remaining, 0.1);
        motion.step(step, parameters.stiffness, parameters.damping);
        remaining -= step;
    }
    return motion.value;
}
