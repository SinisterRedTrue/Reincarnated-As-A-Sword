package com.intelligentevolution.client.vfx.timeline;

import net.minecraft.util.Mth;

/** Easing functions on [0, 1]. Includes a CSS-style cubic bezier for hand-tuned curves. */
@FunctionalInterface
public interface Ease {
    float apply(float t);

    Ease LINEAR = t -> t;
    Ease QUAD_IN = t -> t * t;
    Ease QUAD_OUT = t -> 1f - (1f - t) * (1f - t);
    Ease QUAD_IN_OUT = t -> t < 0.5f ? 2f * t * t : 1f - (float) Math.pow(-2f * t + 2f, 2) / 2f;
    Ease CUBIC_IN = t -> t * t * t;
    Ease CUBIC_OUT = t -> 1f - (float) Math.pow(1f - t, 3);
    Ease CUBIC_IN_OUT = t -> t < 0.5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;
    Ease EXPO_IN = t -> t <= 0f ? 0f : (float) Math.pow(2, 10 * t - 10);
    Ease EXPO_OUT = t -> t >= 1f ? 1f : 1f - (float) Math.pow(2, -10 * t);
    Ease EXPO_IN_OUT = t -> t <= 0f ? 0f : t >= 1f ? 1f
            : t < 0.5f ? (float) Math.pow(2, 20 * t - 10) / 2f : (2f - (float) Math.pow(2, -20 * t + 10)) / 2f;
    Ease BACK_OUT = t -> {
        float c1 = 1.70158f, c3 = c1 + 1f, u = t - 1f;
        return 1f + c3 * u * u * u + c1 * u * u;
    };
    Ease ELASTIC_OUT = t -> t <= 0f ? 0f : t >= 1f ? 1f
            : (float) (Math.pow(2, -10 * t) * Math.sin((t * 10 - 0.75) * (2 * Math.PI / 3)) + 1);

    /** Cubic bezier through (0,0), (x1,y1), (x2,y2), (1,1); solves x(s) = t by Newton iterations then bisection. */
    static Ease bezier(float x1, float y1, float x2, float y2) {
        return t -> {
            if (t <= 0f) return 0f;
            if (t >= 1f) return 1f;
            float s = t;
            for (int i = 0; i < 6; i++) {
                float x = bez(s, x1, x2) - t;
                float dx = bezDerivative(s, x1, x2);
                if (Math.abs(x) < 1.0e-5f) break;
                if (Math.abs(dx) < 1.0e-6f) break;
                s = Mth.clamp(s - x / dx, 0f, 1f);
            }
            float lo = 0f, hi = 1f;
            for (int i = 0; i < 20 && Math.abs(bez(s, x1, x2) - t) > 1.0e-4f; i++) {
                if (bez(s, x1, x2) < t) lo = s; else hi = s;
                s = (lo + hi) / 2f;
            }
            return bez(s, y1, y2);
        };
    }

    private static float bez(float s, float p1, float p2) {
        float u = 1f - s;
        return 3f * u * u * s * p1 + 3f * u * s * s * p2 + s * s * s;
    }

    private static float bezDerivative(float s, float p1, float p2) {
        float u = 1f - s;
        return 3f * u * u * p1 + 6f * u * s * (p2 - p1) + 3f * s * s * (1f - p2);
    }
}
