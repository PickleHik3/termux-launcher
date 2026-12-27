package com.termux.app.tiling;

import androidx.annotation.NonNull;

/**
 * Where along a gap one pane faces another: each such stretch carries a handle on its middle, so a
 * handle always stands between two panes and never on a crossing, whichever way the window was split
 * first. A gap that parts whole columns has one beside each of their rows, and moves them together.
 *
 * <p>Pure: rectangles are four numbers in a row (left, top, right, bottom), what shows of a pane.
 */
final class GapFaces {

    /** How far from its side's edge a pane may stand and still lie on the gap, px: less than any pane is wide. */
    private static final float TOUCH_PX = 2f;

    private GapFaces() {}

    /**
     * For each pane of {@code first} (left of the gap or above it) by each of {@code second}, the
     * stretch between {@code from} and {@code to} they face each other over, into {@code out} as
     * (from, to); an empty one where they don't.
     */
    static void between(boolean horizontal, @NonNull float[] first, @NonNull float[] second, float from, float to,
                        @NonNull float[] out) {
        int near = horizontal ? 3 : 2;
        int far = horizontal ? 1 : 0;
        int along = horizontal ? 0 : 1;
        float firstEdge = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < first.length; i += 4) firstEdge = Math.max(firstEdge, first[i + near]);
        float secondEdge = Float.POSITIVE_INFINITY;
        for (int j = 0; j < second.length; j += 4) secondEdge = Math.min(secondEdge, second[j + far]);
        int at = 0;
        for (int i = 0; i < first.length; i += 4) {
            boolean lies = first[i + near] >= firstEdge - TOUCH_PX;
            for (int j = 0; j < second.length; j += 4) {
                boolean faces = lies && second[j + far] <= secondEdge + TOUCH_PX;
                float start = Math.max(from, Math.max(first[i + along], second[j + along]));
                float end = Math.min(to, Math.min(first[i + along + 2], second[j + along + 2]));
                out[at++] = start;
                out[at++] = faces ? Math.max(start, end) : start;
            }
        }
    }
}
