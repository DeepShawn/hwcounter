#ifndef HWCOUNTER_LIQUID_UI_NATIVE_H
#define HWCOUNTER_LIQUID_UI_NATIVE_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct {
    double red, green, blue, alpha;
} LUIColor;

typedef struct {
    LUIColor page, foreground, muted, line, panel, glass, edge, accent, track, field, lens;
} LUITheme;

typedef struct {
    double stiffness, damping;
} LUISpring;

LUITheme LUIThemeForAppearance(int32_t dark);
LUISpring LUISpringForControl(int32_t control);
double LUISpringProgress(int32_t control, double seconds);

#ifdef __cplusplus
}
#endif

#endif
