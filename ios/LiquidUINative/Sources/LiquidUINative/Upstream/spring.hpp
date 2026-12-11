#pragma once

#include <algorithm>
#include <cmath>

namespace liquidui {

// The closed-form solution used by Glisse's web springs. All times are seconds.
struct Spring {
    double value = 0;
    double target = 0;
    double velocity = 0;

    explicit Spring(double initial = 0) : value(initial), target(initial) {}

    void to(double next, bool immediately = false) {
        target = next;
        if (immediately) {
            value = next;
            velocity = 0;
        }
    }

    bool moving() const {
        return std::abs(value - target) >= 1e-4 || std::abs(velocity) >= 1e-3;
    }

    bool step(double dt, double stiffness, double damping) {
        if (!moving()) {
            value = target;
            velocity = 0;
            return false;
        }
        dt = std::clamp(dt, 0.0, 0.1);
        const auto x = value - target;
        const auto v = velocity;
        const auto half = damping / 2;
        const auto discriminant = half * half - stiffness;

        if (std::abs(discriminant) < 1e-4) {
            const auto decay = std::exp(-half * dt);
            const auto b = v + half * x;
            value = target + decay * (x + b * dt);
            velocity = decay * (v - half * b * dt);
        } else if (discriminant > 0) {
            const auto root = std::sqrt(discriminant);
            const auto r1 = -half + root;
            const auto r2 = -half - root;
            const auto a = (v - r2 * x) / (r1 - r2);
            const auto b = x - a;
            const auto e1 = std::exp(r1 * dt);
            const auto e2 = std::exp(r2 * dt);
            value = target + a * e1 + b * e2;
            velocity = a * r1 * e1 + b * r2 * e2;
        } else {
            const auto omega = std::sqrt(-discriminant);
            const auto decay = std::exp(-half * dt);
            const auto cosine = std::cos(omega * dt);
            const auto sine = std::sin(omega * dt);
            value = target + decay * (x * cosine + (v + half * x) / omega * sine);
            velocity = decay * (v * cosine - (half * v + stiffness * x) / omega * sine);
        }
        if (!moving()) to(target, true);
        return true;
    }
};


// A CSS timing function: cubic-bezier(x1, y1, x2, y2), or linear() through evenly spaced points.
struct Easing {
    double x1 = 0, y1 = 0, x2 = 1, y2 = 1;
    const double* points = nullptr;
    int count = 0;

    static constexpr Easing bezier(double x1, double y1, double x2, double y2) { return {x1, y1, x2, y2, nullptr, 0}; }
    template <int N> static constexpr Easing linear(const double (&stops)[N]) { return {0, 0, 1, 1, stops, N}; }

    double at(double t) const {
        t = std::clamp(t, 0.0, 1.0);
        if (points) {
            const double at = t * (count - 1);
            const int i = std::min(count - 2, static_cast<int>(at));
            return points[i] + (points[i + 1] - points[i]) * (at - i);
        }
        // Solve x(s) = t for the curve's parameter, then return y(s).
        const auto curve = [](double a, double b, double s) { return 3 * a * s * (1 - s) * (1 - s) + 3 * b * s * s * (1 - s) + s * s * s; };
        double low = 0, high = 1, s = t;
        for (int i = 0; i < 40; ++i) {
            s = (low + high) / 2;
            if (curve(x1, x2, s) < t) low = s; else high = s;
        }
        return curve(y1, y2, s);
    }
};

// CSS's own: `ease`, and the library's --lg-ease.
inline constexpr Easing ease = Easing::bezier(.25, .1, .25, 1);

// A CSS transition of one number: it runs from where it is to its target over a
// duration, and one turned back toward where it came from takes only as long as
// it has run, as a browser shortens a reversed transition.
struct Tween {
    double value = 0, from = 0, target = 0;
    double start = 0, duration = 0, shorten = 1;
    Easing easing{};

    explicit Tween(double initial = 0) : value(initial), from(initial), target(initial) {}

    void to(double next, double now, double seconds, Easing curve, bool immediately = false) {
        if (immediately || seconds <= 0) {
            value = from = target = next;
            duration = 0;
            return;
        }
        if (next == target) return;
        const bool running = duration > 0 && now < start + duration * shorten;
        double factor = 1;
        if (running && next == from) {
            // Reversing: as long as the way back is a share of the whole.
            const double progress = std::clamp((now - start) / (duration * shorten), 0.0, 1.0);
            factor = std::clamp(easing.at(progress) * shorten + (1 - shorten), 0.0, 1.0);
        }
        from = value;
        target = next;
        start = now;
        duration = seconds;
        shorten = factor;
        easing = curve;
    }

    bool step(double now) {
        if (duration <= 0) {
            value = target;
            return false;
        }
        const double span = duration * shorten;
        const double t = span <= 0 ? 1 : (now - start) / span;
        if (t >= 1) {
            value = target;
            duration = 0;
            return true;
        }
        value = from + (target - from) * easing.at(std::max(0.0, t));
        return true;
    }
};

}
