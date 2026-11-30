package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;

import java.util.Arrays;

/**
 * Which window and which part of it lie under the Workspace cursor (Workspace Trackpad mode):
 * Floats first (the last added is drawn on top), then the gaps between tiles, then the tiles. The
 * view fills a {@link Scene} with what is on screen, in its own px, and reads the answer into a
 * {@link Result} it keeps; nothing is allocated per look-up.
 */
final class CursorTarget {

    static final long NO_WINDOW = -1L;

    enum Part {
        /** Nothing: the air round the windows. */
        NONE,
        /** A window's content. */
        BODY,
        /** A window's top bar (its name strip or tab strip), at least {@link Scene#minHeaderPx} tall. */
        HEADER,
        /** A gap between columns: dragging it resizes sideways. */
        GAP_EW,
        /** A gap between stacked windows: dragging it resizes up and down. */
        GAP_NS
    }

    /** What is on screen, reused between look-ups. */
    static final class Scene {
        int windows;
        long[] ids = new long[8];
        float[] lefts = new float[8];
        float[] tops = new float[8];
        float[] rights = new float[8];
        float[] bottoms = new float[8];
        float[] headers = new float[8];
        boolean[] floating = new boolean[8];
        int gaps;
        float[] gapRects = new float[16];
        boolean[] gapSideways = new boolean[4];
        /** The least a top bar's hit area is tall, in px. */
        float minHeaderPx;

        void clear() {
            windows = 0;
            gaps = 0;
        }

        /** A window at {@code l, t, r, b} with a top bar {@code headerPx} tall (0: none). */
        void addWindow(long id, float l, float t, float r, float b, float headerPx, boolean isFloat) {
            if (windows == ids.length) growWindows();
            int i = windows++;
            ids[i] = id;
            lefts[i] = l;
            tops[i] = t;
            rights[i] = r;
            bottoms[i] = b;
            headers[i] = headerPx;
            floating[i] = isFloat;
        }

        /** A gap's strip; {@code sideways} for a gap between columns. */
        void addGap(float l, float t, float r, float b, boolean sideways) {
            if (gaps == gapSideways.length) {
                gapRects = Arrays.copyOf(gapRects, gapRects.length * 2);
                gapSideways = Arrays.copyOf(gapSideways, gapSideways.length * 2);
            }
            int i = gaps++;
            gapRects[i * 4] = l;
            gapRects[i * 4 + 1] = t;
            gapRects[i * 4 + 2] = r;
            gapRects[i * 4 + 3] = b;
            gapSideways[i] = sideways;
        }

        private void growWindows() {
            int n = ids.length * 2;
            ids = Arrays.copyOf(ids, n);
            lefts = Arrays.copyOf(lefts, n);
            tops = Arrays.copyOf(tops, n);
            rights = Arrays.copyOf(rights, n);
            bottoms = Arrays.copyOf(bottoms, n);
            headers = Arrays.copyOf(headers, n);
            floating = Arrays.copyOf(floating, n);
        }
    }

    /** The answer, reused. */
    static final class Result {
        long windowId = NO_WINDOW;
        @NonNull Part part = Part.NONE;
        /** The cursor in the window's own px (from its top-left corner). */
        float localX;
        float localY;

        void set(long id, @NonNull Part p, float x, float y) {
            windowId = id;
            part = p;
            localX = x;
            localY = y;
        }
    }

    private CursorTarget() {}

    static void at(@NonNull Scene scene, float x, float y, @NonNull Result out) {
        for (int i = scene.windows - 1; i >= 0; i--) {
            if (scene.floating[i] && hitWindow(scene, i, x, y, out)) return;
        }
        float[] r = scene.gapRects;
        for (int i = 0; i < scene.gaps; i++) {
            if (x >= r[i * 4] && x < r[i * 4 + 2] && y >= r[i * 4 + 1] && y < r[i * 4 + 3]) {
                out.set(NO_WINDOW, scene.gapSideways[i] ? Part.GAP_EW : Part.GAP_NS, 0f, 0f);
                return;
            }
        }
        for (int i = 0; i < scene.windows; i++) {
            if (!scene.floating[i] && hitWindow(scene, i, x, y, out)) return;
        }
        out.set(NO_WINDOW, Part.NONE, 0f, 0f);
    }

    private static boolean hitWindow(@NonNull Scene s, int i, float x, float y, @NonNull Result out) {
        if (x < s.lefts[i] || x >= s.rights[i] || y < s.tops[i] || y >= s.bottoms[i]) return false;
        float lx = x - s.lefts[i];
        float ly = y - s.tops[i];
        boolean header = s.headers[i] > 0f && ly < Math.max(s.headers[i], s.minHeaderPx);
        out.set(s.ids[i], header ? Part.HEADER : Part.BODY, lx, ly);
        return true;
    }
}
