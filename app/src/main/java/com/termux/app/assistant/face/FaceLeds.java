package com.termux.app.assistant.face;

/**
 * LED persistence. Each cell has an accent and a white channel; each follows its target with a
 * first-order response, quick on the way up (24 ms half-life) and slower on the way down (74 ms).
 * Arrays are caller-owned and updated in place.
 */
public final class FaceLeds {
    public static final double RISE_HALF_LIFE = .024;
    public static final double FALL_HALF_LIFE = .074;

    private FaceLeds() {
    }

    public static float gain(double dt, double halfLife) {
        return (float) (1 - Math.pow(2, -dt / halfLife));
    }

    /** Moves {@code a}/{@code w} toward {@code ta}/{@code tw} by {@code dt} seconds of response. */
    public static void respond(float[] a, float[] w, float[] ta, float[] tw, double dt) {
        float rise = gain(dt, RISE_HALF_LIFE);
        float fall = gain(dt, FALL_HALF_LIFE);
        int n = a.length;
        for (int i = 0; i < n; i++) {
            a[i] += (ta[i] > a[i] ? rise : fall) * (ta[i] - a[i]);
            w[i] += (tw[i] > w[i] ? rise : fall) * (tw[i] - w[i]);
        }
    }

    /**
     * One LED cannot show more than full light: where accent plus white exceeds 1, scale both so
     * the sum is 1 and the hue is kept.
     */
    public static void clamp(float[] a, float[] w) {
        int n = a.length;
        for (int i = 0; i < n; i++) {
            float s = a[i] + w[i];
            if (s > 1f) {
                a[i] /= s;
                w[i] /= s;
            }
        }
    }
}
