package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;

import java.util.Arrays;

/**
 * Which window and which part of it lie under the Workspace cursor (Workspace Trackpad mode), in
 * the order a finger's press finds them: Floats first (the last added is drawn on top) with their
 * strip, edges and corner, then the tiles' pills and tab bars, then the gaps between windows, then
 * the tiles. The view fills a {@link Scene} with what is on screen, in its own px, from the same
 * rules its touch uses (a Float's {@link #floatPartAt}, a tab strip's touch rectangles, the edges'
 * strips); the press and the cursor's shape both read the answer from here. Nothing is allocated
 * per look-up.
 */
final class CursorTarget {

    static final long NO_WINDOW = -1L;

    enum Part {
        /** Nothing: the air round the windows, the ground between them. */
        NONE,
        /** A window's content. */
        BODY,
        /** A window's pill or tab bar, where its tab strip takes the press. */
        HEADER,
        /** A gap between side-by-side windows: dragging it resizes sideways. */
        GAP_EW,
        /** A gap between stacked windows: dragging it resizes up and down. */
        GAP_NS,
        /** A Float's name strip or edge band: dragging it moves the Float. */
        FLOAT_EDGE,
        /** A Float's sizing corner (bottom right): dragging it resizes the Float. */
        FLOAT_CORNER
    }

    /** What is on screen, reused between look-ups. */
    static final class Scene {
        int windows;
        long[] ids = new long[8];
        float[] lefts = new float[8];
        float[] tops = new float[8];
        float[] rights = new float[8];
        float[] bottoms = new float[8];
        int floats;
        long[] floatIds = new long[4];
        float[] floatRects = new float[16];
        int headers;
        long[] headerIds = new long[8];
        float[] headerRects = new float[32];
        /** Each header rectangle's window's top-left corner, for the window-local answer. */
        float[] headerOrigins = new float[16];
        int gaps;
        float[] gapRects = new float[16];
        boolean[] gapSideways = new boolean[4];
        /** A Float's name strip height, edge band and sizing corner, in px. */
        float floatStripPx;
        /** Whether the strip lies along a Float's bottom edge (the titlebar's side). */
        boolean floatStripAtBottom;
        float floatEdgePx;
        float floatCornerPx;

        void clear() {
            windows = 0;
            floats = 0;
            headers = 0;
            gaps = 0;
        }

        /** A tile at {@code l, t, r, b}. */
        void addWindow(long id, float l, float t, float r, float b) {
            if (windows == ids.length) growWindows();
            int i = windows++;
            ids[i] = id;
            lefts[i] = l;
            tops[i] = t;
            rights[i] = r;
            bottoms[i] = b;
        }

        /** A Float's whole frame (strip, edges and content) at {@code l, t, r, b}, over every Float added before. */
        void addFloat(long id, float l, float t, float r, float b) {
            if (floats == floatIds.length) {
                floatIds = Arrays.copyOf(floatIds, floats * 2);
                floatRects = Arrays.copyOf(floatRects, floats * 8);
            }
            int i = floats++;
            floatIds[i] = id;
            put(floatRects, i, l, t, r, b);
        }

        /** Where window {@code id}'s tab strip takes a press, its frame's top-left at ({@code ox}, {@code oy}). */
        void addHeader(long id, float l, float t, float r, float b, float ox, float oy) {
            if (headers == headerIds.length) {
                headerIds = Arrays.copyOf(headerIds, headers * 2);
                headerRects = Arrays.copyOf(headerRects, headers * 8);
                headerOrigins = Arrays.copyOf(headerOrigins, headers * 4);
            }
            int i = headers++;
            headerIds[i] = id;
            put(headerRects, i, l, t, r, b);
            headerOrigins[i * 2] = ox;
            headerOrigins[i * 2 + 1] = oy;
        }

        /** A gap's strip; {@code sideways} for a gap between side-by-side windows. */
        void addGap(float l, float t, float r, float b, boolean sideways) {
            if (gaps == gapSideways.length) {
                gapRects = Arrays.copyOf(gapRects, gapRects.length * 2);
                gapSideways = Arrays.copyOf(gapSideways, gapSideways.length * 2);
            }
            int i = gaps++;
            put(gapRects, i, l, t, r, b);
            gapSideways[i] = sideways;
        }

        private static void put(@NonNull float[] rects, int i, float l, float t, float r, float b) {
            rects[i * 4] = l;
            rects[i * 4 + 1] = t;
            rects[i * 4 + 2] = r;
            rects[i * 4 + 3] = b;
        }

        private void growWindows() {
            int n = ids.length * 2;
            ids = Arrays.copyOf(ids, n);
            lefts = Arrays.copyOf(lefts, n);
            tops = Arrays.copyOf(tops, n);
            rights = Arrays.copyOf(rights, n);
            bottoms = Arrays.copyOf(bottoms, n);
        }
    }

    /** The answer, reused. */
    static final class Result {
        long windowId = NO_WINDOW;
        @NonNull Part part = Part.NONE;
        /** The cursor in the window's own px (from its frame's top-left; a Float's body from its content's). */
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

    /** Whether a press on {@code part} lands on the Workspace's chrome rather than a window's content. */
    static boolean isChrome(@NonNull Part part) {
        return part != Part.BODY;
    }

    static void at(@NonNull Scene scene, float x, float y, @NonNull Result out) {
        float[] f = scene.floatRects;
        for (int i = scene.floats - 1; i >= 0; i--) {
            float l = f[i * 4];
            float t = f[i * 4 + 1];
            float r = f[i * 4 + 2];
            float b = f[i * 4 + 3];
            if (!inside(x, y, l, t, r, b)) continue;
            Part part = floatPartAt(r - l, b - t, x - l, y - t, scene.floatStripPx, scene.floatEdgePx,
                scene.floatCornerPx, scene.floatStripAtBottom);
            // A Float's body is its content's: from the content's corner, under a top strip.
            float localY = part == Part.BODY && !scene.floatStripAtBottom ? y - t - scene.floatStripPx : y - t;
            out.set(scene.floatIds[i], part, x - l, localY);
            return;
        }
        float[] h = scene.headerRects;
        for (int i = 0; i < scene.headers; i++) {
            if (inside(x, y, h[i * 4], h[i * 4 + 1], h[i * 4 + 2], h[i * 4 + 3])) {
                out.set(scene.headerIds[i], Part.HEADER, x - scene.headerOrigins[i * 2],
                    y - scene.headerOrigins[i * 2 + 1]);
                return;
            }
        }
        float[] g = scene.gapRects;
        for (int i = 0; i < scene.gaps; i++) {
            if (inside(x, y, g[i * 4], g[i * 4 + 1], g[i * 4 + 2], g[i * 4 + 3])) {
                out.set(NO_WINDOW, scene.gapSideways[i] ? Part.GAP_EW : Part.GAP_NS, 0f, 0f);
                return;
            }
        }
        for (int i = 0; i < scene.windows; i++) {
            if (inside(x, y, scene.lefts[i], scene.tops[i], scene.rights[i], scene.bottoms[i])) {
                out.set(scene.ids[i], Part.BODY, x - scene.lefts[i], y - scene.tops[i]);
                return;
            }
        }
        out.set(NO_WINDOW, Part.NONE, 0f, 0f);
    }

    /**
     * What a press at ({@code x}, {@code y}) in a Float {@code width} × {@code height} px lands on:
     * the corner sizes it, the name strip and the edge band move it, the rest is its content.
     * The Float's own touch asks this too, so the cursor and a finger agree.
     */
    @NonNull
    static Part floatPartAt(float width, float height, float x, float y, float stripPx, float edgePx,
                            float cornerPx) {
        return floatPartAt(width, height, x, y, stripPx, edgePx, cornerPx, false);
    }

    /** As above, the name strip along the bottom edge when {@code stripAtBottom} (the titlebar's side). */
    @NonNull
    static Part floatPartAt(float width, float height, float x, float y, float stripPx, float edgePx,
                            float cornerPx, boolean stripAtBottom) {
        // The sizing corner is the bottom right of the content: above a bottom bar, which keeps its band.
        float floor = stripAtBottom ? height - stripPx : height;
        if (stripAtBottom && y >= floor) return Part.FLOAT_EDGE;
        if (x >= width - cornerPx && y >= floor - cornerPx) return Part.FLOAT_CORNER;
        if (!stripAtBottom && y < stripPx) return Part.FLOAT_EDGE;
        if (x < edgePx || x >= width - edgePx || y >= height - edgePx) return Part.FLOAT_EDGE;
        if (stripAtBottom && y < edgePx) return Part.FLOAT_EDGE;
        return Part.BODY;
    }

    private static boolean inside(float x, float y, float l, float t, float r, float b) {
        return x >= l && x < r && y >= t && y < b;
    }
}
