package com.termux.app.assistant.face;

/**
 * Easing and the control-by-control blend between two parameter sets ({@code morph}, {@code ease},
 * {@code recoil} in the generator). Geometry follows a minimum-jerk quintic; energy and mood load
 * the opposite way first, then follow a spring (damping 0.73); saccades take 52 to 60 ms. Never
 * blends finished glyphs, only controls.
 */
public final class FaceMorph {
    private FaceMorph() {
    }

    public static double clamp(double x) {
        return x < 0 ? 0 : (x > 1 ? 1 : x);
    }

    /** Minimum-jerk step: zero velocity and acceleration at both ends. */
    public static double ease(double x) {
        x = clamp(x);
        return x * x * x * (10 + x * (-15 + 6 * x));
    }

    public static double window(double t, double a, double b) {
        return ease((t - a) / (b - a));
    }

    private static final double ZETA = .73;
    private static final double DAMPED = Math.sqrt(1 - ZETA * ZETA);

    /** Small preload, then an underdamped step. Reaches exactly 1 at u = 1. */
    public static double recoil(double u) {
        if (u < .14) return -.038 * ease(u / .14);
        u = clamp((u - .14) / .86);
        double phase = 9 * u;
        double response = 1 - Math.exp(-ZETA * phase)
                * (Math.cos(DAMPED * phase) + ZETA / DAMPED * Math.sin(DAMPED * phase));
        double value = -.038 + 1.038 * response;
        return value + (1 - value) * window(u, .78, 1.);
    }

    private static double mix(double a, double b, double w) {
        return a + (b - a) * w;
    }

    /**
     * Blends {@code a} into {@code b} at {@code t} seconds of a {@code duration}-second move.
     * {@code out} may be {@code a} or {@code b}. A feature that is live in {@code a} keeps its
     * score and clock through the move, so an oscillator is never pulled out of phase.
     */
    public static void morph(FaceParams a, FaceParams b, double t, double duration, FaceParams out) {
        double u = clamp(t / duration);
        double body = window(u, .04, .78);
        double sprung = recoil(clamp(u / .83));
        double eyes = window(t, .076, .132);
        double sockets = window(t, .123, .179);
        double cheekW = window(u, .20, .84);
        double lateW = window(u, .13, .78);
        int width = a.width;
        double sparkEpoch = a.spark != 0 ? a.sparkEpoch : b.sparkEpoch;
        double sleepEpoch = a.sleep != 0 ? a.sleepEpoch : b.sleepEpoch;
        FaceParams barsFrom = a.meter != 0 ? a : b;
        // Copy first: out may alias a or b, and the choice above reads their meter.
        if (barsFrom != out) System.arraycopy(barsFrom.bars, 0, out.bars, 0, FaceParams.BAR_COUNT);
        out.energy = mix(a.energy, b.energy, sprung);
        out.mood = mix(a.mood, b.mood, sprung);
        out.gazeX = mix(a.gazeX, b.gazeX, eyes);
        out.gazeY = mix(a.gazeY, b.gazeY, eyes);
        out.followX = mix(a.followX, b.followX, sockets);
        out.followY = mix(a.followY, b.followY, sockets);
        out.lidL = mix(a.lidL, b.lidL, body);
        out.lidR = mix(a.lidR, b.lidR, body);
        out.mouthWidth = mix(a.mouthWidth, b.mouthWidth, body);
        out.mouthX = mix(a.mouthX, b.mouthX, body);
        out.skew = mix(a.skew, b.skew, body);
        out.jaw = mix(a.jaw, b.jaw, body);
        out.voice = mix(a.voice, b.voice, body);
        out.meter = mix(a.meter, b.meter, body);
        out.happy = mix(a.happy, b.happy, body);
        out.cheek = mix(a.cheek, b.cheek, cheekW);
        out.spark = mix(a.spark, b.spark, lateW);
        out.brow = mix(a.brow, b.brow, lateW);
        out.sleep = mix(a.sleep, b.sleep, body);
        out.width = width;
        out.sparkEpoch = sparkEpoch;
        out.sleepEpoch = sleepEpoch;
    }
}
