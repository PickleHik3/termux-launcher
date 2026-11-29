package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * Keeps the morphing reading pill off its neighbours at every progress value, pure. The pill's width
 * and spread move on their own curve while the bar's other parts fade and slide on theirs, so the
 * interpolated rect can cross a part that stands beside or below it. Each part it crosses either
 * trims the pill's near edge (the part is level with it) or moves it clear along the column (the part
 * is above or below). Nothing here allocates: rects are four floats (left, top, right, bottom).
 */
public final class ReadingMorphClamp {

    public static final int L = 0;
    public static final int T = 1;
    public static final int R = 2;
    public static final int B = 3;

    private ReadingMorphClamp() {}

    /**
     * Moves {@code pill} (4 floats) clear of the first {@code count} rects of {@code others} (4 floats
     * each, in the pill's coordinates), leaving {@code gap} between them.
     */
    public static void clamp(@NonNull float[] pill, @NonNull float[] others, int count, float gap) {
        // A shift for one part can bring it onto another: a couple of passes settle it.
        for (int pass = 0; pass < 2; pass++) {
            boolean moved = false;
            for (int i = 0; i < count; i++) {
                int o = i * 4;
                if (!overlaps(pill, others, o, gap)) continue;
                float centreY = (others[o + T] + others[o + B]) / 2f;
                float centreX = (others[o + L] + others[o + R]) / 2f;
                if (centreY >= pill[T] && centreY <= pill[B]) {
                    if (centreX < (pill[L] + pill[R]) / 2f) pill[L] = Math.max(pill[L], others[o + R] + gap);
                    else pill[R] = Math.min(pill[R], others[o + L] - gap);
                } else if (centreY > pill[B]) {
                    float dy = others[o + T] - gap - pill[B];
                    pill[T] += dy;
                    pill[B] += dy;
                } else {
                    float dy = others[o + B] + gap - pill[T];
                    pill[T] += dy;
                    pill[B] += dy;
                }
                moved = true;
            }
            if (!moved) return;
        }
    }

    private static boolean overlaps(@NonNull float[] pill, @NonNull float[] others, int o, float gap) {
        return pill[L] < others[o + R] + gap && pill[R] > others[o + L] - gap
            && pill[T] < others[o + B] + gap && pill[B] > others[o + T] - gap;
    }
}
