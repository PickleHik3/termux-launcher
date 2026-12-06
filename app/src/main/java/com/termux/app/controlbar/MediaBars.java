package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.chrome.LazyCadence;

/**
 * The Media tab's bars, pure: an FFT capture of the output mix ({@code Visualizer}) bucketed into
 * {@link #COUNT} bars on a log scale, each a level from 0 (resting) to 1, and how a shown bar eases
 * toward its next level (it jumps up and falls back slowly). Allocates nothing.
 */
public final class MediaBars {

    /** How many bars stand across the tab. */
    public static final int COUNT = 24;
    /**
     * How much of the spectrum the bars cover, from the lowest band up: the top half of a capture
     * (above about 11 kHz) holds little of the music.
     */
    static final float TOP_FRACTION = 0.5f;
    /** The largest magnitude one 8-bit bin can carry, about hypot(128, 128). */
    private static final double FULL = Math.log1p(181.0);
    /** How much of the way back down a falling bar goes per capture. */
    static final float FALL = 0.35f;

    /** The most captures a second the bars take, in the Visualizer's millihertz. */
    static final int RATE_MILLIHZ = 20_000;
    /** The fewest the bars still move on: one a second. */
    static final int MIN_RATE_MILLIHZ = 1_000;

    private MediaBars() {}

    /**
     * The capture rate to ask for: {@link #RATE_MILLIHZ}, cut by the lazy-mode stretch, never above
     * what the device offers ({@code deviceMax}) or below {@link #MIN_RATE_MILLIHZ}.
     */
    public static int captureRateMilliHz(boolean lazy, int deviceMax) {
        int wanted = lazy ? (int) (RATE_MILLIHZ / LazyCadence.MULTIPLIER) : RATE_MILLIHZ;
        return Math.max(MIN_RATE_MILLIHZ, Math.min(wanted, deviceMax));
    }

    /** Whether the capture should run: live, attached, in a visible window, and the bars shown. */
    public static boolean captures(boolean live, boolean attached, boolean windowVisible, boolean shown) {
        return live && attached && windowVisible && shown;
    }

    /**
     * Fills {@code out} with one level per bar from {@code fft}, a capture of {@code length} bytes in
     * the {@code Visualizer} layout ({@code fft[0]} and {@code fft[1]} the DC and Nyquist reals, then
     * a real and an imaginary byte per bin). Each bar takes the loudest bin of its band; bands widen
     * up the spectrum so each octave gets about as many bars. A silent or zeroed capture gives
     * zeros.
     */
    public static void levels(@NonNull byte[] fft, int length, @NonNull float[] out) {
        int bars = out.length;
        int bins = Math.min(length, fft.length) / 2;
        int top = Math.max(bars + 1, (int) (bins * TOP_FRACTION));
        int lo = 1;
        for (int b = 0; b < bars; b++) {
            int edge = (int) Math.round(Math.pow(top, (b + 1) / (double) bars));
            int hi = Math.max(lo + 1, edge);
            int peak = 0;
            for (int k = lo; k < hi && k < bins; k++) {
                int re = fft[2 * k];
                int im = fft[2 * k + 1];
                int square = re * re + im * im;
                if (square > peak) peak = square;
            }
            out[b] = peak <= 0 ? 0f
                : (float) Math.max(0.0, Math.min(1.0, Math.log1p(Math.sqrt(peak)) / FULL));
            lo = hi;
        }
    }

    /** The level a bar shows after one capture: up at once to {@code target}, down by {@link #FALL}. */
    public static float ease(float shown, float target) {
        if (target >= shown) return target;
        return shown + (target - shown) * FALL;
    }
}
