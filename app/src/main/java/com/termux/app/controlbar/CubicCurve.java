package com.termux.app.controlbar;

/**
 * A timing curve as CSS's {@code cubic-bezier(x1, y1, x2, y2)} writes it, pure: {@link #at} maps
 * a fraction of the time to a fraction of the way, allocating nothing.
 */
public final class CubicCurve {

    /** Material 3's emphasized curve, {@code cubic-bezier(0.2, 0, 0, 1)}: the indicator thumb's. */
    public static final CubicCurve EMPHASIZED = new CubicCurve(0.2f, 0f, 0f, 1f);
    /** Emphasized decelerate, {@code cubic-bezier(0.05, 0.7, 0.1, 1)}: a page settling. */
    public static final CubicCurve EMPHASIZED_DECELERATE = new CubicCurve(0.05f, 0.7f, 0.1f, 1f);

    private final float mX1;
    private final float mY1;
    private final float mX2;
    private final float mY2;

    public CubicCurve(float x1, float y1, float x2, float y2) {
        mX1 = x1;
        mY1 = y1;
        mX2 = x2;
        mY2 = y2;
    }

    /** The curve's control points, as CSS writes them, for an Android interpolator. */
    public float x1() {
        return mX1;
    }

    public float y1() {
        return mY1;
    }

    public float x2() {
        return mX2;
    }

    public float y2() {
        return mY2;
    }

    /** The way travelled at time fraction {@code t} (held inside 0..1). */
    public float at(float t) {
        if (!(t > 0f)) return 0f;
        if (t >= 1f) return 1f;
        // Solve x(s) = t for the curve's parameter s, then read y(s): Newton, then halving.
        float s = t;
        for (int i = 0; i < 8; i++) {
            float x = bezier(s, mX1, mX2) - t;
            if (Math.abs(x) < 1e-6f) return bezier(s, mY1, mY2);
            float slope = slope(s, mX1, mX2);
            if (Math.abs(slope) < 1e-6f) break;
            s -= x / slope;
        }
        float lo = 0f;
        float hi = 1f;
        s = t;
        for (int i = 0; i < 32; i++) {
            float x = bezier(s, mX1, mX2);
            if (Math.abs(x - t) < 1e-6f) break;
            if (x < t) lo = s;
            else hi = s;
            s = (lo + hi) / 2f;
        }
        return bezier(s, mY1, mY2);
    }

    private static float bezier(float s, float p1, float p2) {
        float u = 1f - s;
        return 3f * u * u * s * p1 + 3f * u * s * s * p2 + s * s * s;
    }

    private static float slope(float s, float p1, float p2) {
        float u = 1f - s;
        return 3f * u * u * p1 + 6f * u * s * (p2 - p1) + 3f * s * s * (1f - p2);
    }
}
