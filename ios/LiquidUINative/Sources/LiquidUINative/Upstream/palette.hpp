#pragma once

// Palette, color representation and constants extracted from LiquidUI native/core.
namespace liquidui {

struct Color {
    float r, g, b, a;
    Color alpha(float opacity) const { return {r, g, b, opacity}; }
};
constexpr Color rgb(unsigned value, float a = 1) {
    return {float((value >> 16) & 255), float((value >> 8) & 255), float(value & 255), a};
}

struct Palette {
    Color background, foreground, muted, line, subtle, glass, clear, edge, fill, track, selected, code;
    // Glisse's own --lg-* colours, which its controls take, as against the site's.
    Color text, quiet, placeholder, field, fieldEdge, within, highlight, selection, sidebar, sidebarField;
};

inline Palette palette(bool dark) {
    return dark
        ? Palette{rgb(0x0a0a0a), rgb(0xfafafa), rgb(0xa1a1a6), rgb(0x232326), rgb(0x141416),
                  rgb(0x282828, .62f), rgb(0xffffff, .12f), rgb(0xffffff, .12f),
                  rgb(0x0091ff), rgb(0xebebf5, .3f), rgb(0xffffff, .145f), rgb(0x111113),
                  rgb(0xffffff), rgb(0xebebf5, .6f), rgb(0xffffff, .66f), rgb(0x6e6e6e, .35f), rgb(0, .2f),
                  rgb(0xffffff, .09f), rgb(0xebebf5, .13f), rgb(0xffffff, .145f), rgb(0x2f2e2d, .62f), rgb(0x282828, .62f)}
        : Palette{rgb(0xffffff), rgb(0x0a0a0a), rgb(0x6b6b70), rgb(0xe7e7ea), rgb(0xf6f6f7),
                  rgb(0xffffff, .55f), rgb(0xffffff, .36f), rgb(0x000000, .105f),
                  rgb(0x0088ff), rgb(0x787880, .28f), rgb(0, .08f), rgb(0xf6f6f7),
                  rgb(0, .88f), rgb(0x3c3c43, .6f), rgb(0, .5f), rgb(0xfcfcfc, .5f), rgb(0, .06f),
                  rgb(0, .06f), rgb(0x3c3c43, .09f), rgb(0, .1f), rgb(0xecebea, .6f), rgb(0xefeeed, .6f)};
}

}
