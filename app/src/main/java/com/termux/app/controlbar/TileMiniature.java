package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.tiling.Windows;

import java.util.Arrays;
import java.util.List;

/**
 * A tiling small, pure: every tile's rect, normalised to the tiling's bounds (0 to 1 each way), in
 * the order the windows fill (window by window, top before bottom, left before right). The Dock's mark for a
 * window draws its own split this way, the pane in front filled and the others as
 * faint outlines ({@link #placeTile}); a window of one pane wears its app glyph instead ({@link #alone}). Past {@link #MOST_OUTLINED} tiles the outlines would run
 * together, so a pip drops them and draws the tiling's frame with its own tile in it, kept at
 * least a few dp a side ({@link #placeOwn}). Built only when the windows change, never per draw.
 */
public final class TileMiniature {

    /** The most tiles a miniature still draws as outlines; past it, the frame-and-tile fallback. */
    public static final int MOST_OUTLINED = 4;
    /** Within this of 0 or 1 an edge is the tiling's own, not one shared with a neighbour. */
    private static final float EDGE_EPS = 1e-3f;

    @NonNull private final long[] mIds;
    /** Per tile: left, top, right, bottom, from 0 to 1. */
    @NonNull private final float[] mRects;

    private TileMiniature(@NonNull long[] ids, @NonNull float[] rects) {
        mIds = ids;
        mRects = rects;
    }

    /**
     * The miniature of a Workspace's windows ({@link Windows#shapes}): the windows stand side by side, each
     * as wide as its aspect gives against a height of 1, every pane at its place in its window. A pane
     * with no size (a pane the tree does not place) is left out.
     */
    @NonNull
    public static TileMiniature of(@NonNull List<Windows.Shape> windows) {
        int n = 0;
        for (Windows.Shape shape : windows) n += shape.ids.length;
        long[] ids = new long[n];
        float[] rects = new float[n * 4];
        int k = 0;
        float x = 0f;
        for (Windows.Shape shape : windows) {
            float width = Math.max(0f, shape.aspect);
            for (int i = 0; i < shape.ids.length && i * 4 + 3 < shape.panes.length; i++) {
                float l = shape.panes[i * 4];
                float t = shape.panes[i * 4 + 1];
                float r = shape.panes[i * 4 + 2];
                float b = shape.panes[i * 4 + 3];
                if (r <= l || b <= t) continue;
                ids[k] = shape.ids[i];
                rects[k * 4] = x + l * width;
                rects[k * 4 + 1] = t;
                rects[k * 4 + 2] = x + r * width;
                rects[k * 4 + 3] = b;
                k++;
            }
            x += width;
        }
        return new TileMiniature(Arrays.copyOf(ids, k), normalise(Arrays.copyOf(rects, k * 4)));
    }

    /**
     * Rects in (left, top, right, bottom each, in any one unit), the same rects out normalised to
     * their joint bounds: the leftmost edge 0, the rightmost 1, and likewise top to bottom. A
     * bound with no extent leaves that axis at 0 to 1 for every rect.
     */
    @NonNull
    public static float[] normalise(@NonNull float[] rects) {
        float[] out = new float[rects.length - rects.length % 4];
        if (out.length == 0) return out;
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        for (int i = 0; i < out.length; i += 4) {
            minX = Math.min(minX, rects[i]);
            minY = Math.min(minY, rects[i + 1]);
            maxX = Math.max(maxX, rects[i + 2]);
            maxY = Math.max(maxY, rects[i + 3]);
        }
        float w = maxX - minX;
        float h = maxY - minY;
        for (int i = 0; i < out.length; i += 4) {
            out[i] = w > 0f ? (rects[i] - minX) / w : 0f;
            out[i + 1] = h > 0f ? (rects[i + 1] - minY) / h : 0f;
            out[i + 2] = w > 0f ? (rects[i + 2] - minX) / w : 1f;
            out[i + 3] = h > 0f ? (rects[i + 3] - minY) / h : 1f;
        }
        return out;
    }

    /** How many tiles. */
    public int count() {
        return mIds.length;
    }

    /** Pane {@code id}'s tile, or -1 when it has none (minimised, floating, not in a window). */
    public int tileOf(long id) {
        for (int i = 0; i < mIds.length; i++) if (mIds[i] == id) return i;
        return -1;
    }

    /** Whether one pane fills the tiling alone: its pip wears its app glyph, not a miniature. */
    public boolean alone() {
        return mIds.length == 1;
    }

    /** Whether the miniature draws every tile's outline ({@link #MOST_OUTLINED}). */
    public boolean outlined() {
        return mIds.length <= MOST_OUTLINED;
    }

    public float left(int tile) {
        return mRects[tile * 4];
    }

    public float top(int tile) {
        return mRects[tile * 4 + 1];
    }

    public float right(int tile) {
        return mRects[tile * 4 + 2];
    }

    public float bottom(int tile) {
        return mRects[tile * 4 + 3];
    }

    /**
     * Tile {@code tile} placed in a box ({@code l}, {@code t}, {@code r}, {@code b}) with
     * {@code gapPx} between two tiles: an edge shared with a neighbour stands half the gap in, an
     * edge on the tiling's border on the box's own. Written into {@code out} as left, top, right,
     * bottom.
     */
    public void placeTile(int tile, float l, float t, float r, float b, float gapPx,
                          @NonNull float[] out) {
        float w = r - l;
        float h = b - t;
        float half = Math.max(0f, gapPx) / 2f;
        float nl = left(tile);
        float nt = top(tile);
        float nr = right(tile);
        float nb = bottom(tile);
        out[0] = l + nl * w + (nl > EDGE_EPS ? half : 0f);
        out[1] = t + nt * h + (nt > EDGE_EPS ? half : 0f);
        out[2] = l + nr * w - (nr < 1f - EDGE_EPS ? half : 0f);
        out[3] = t + nb * h - (nb < 1f - EDGE_EPS ? half : 0f);
        if (out[2] < out[0]) out[0] = out[2] = (out[0] + out[2]) / 2f;
        if (out[3] < out[1]) out[1] = out[3] = (out[1] + out[3]) / 2f;
    }

    /**
     * The fallback past {@link #MOST_OUTLINED} tiles: tile {@code tile} at its place in the box with
     * no gaps, each side grown about its centre to at least {@code leastPx} (never past the box)
     * and kept inside the box, so a narrow tile among many still reads. Written into {@code out}.
     */
    public void placeOwn(int tile, float l, float t, float r, float b, float leastPx,
                         @NonNull float[] out) {
        float w = r - l;
        float h = b - t;
        grow(l + left(tile) * w, l + right(tile) * w, l, r, leastPx, out, 0);
        grow(t + top(tile) * h, t + bottom(tile) * h, t, b, leastPx, out, 1);
    }

    /** One axis of {@link #placeOwn}: {@code from}..{@code to} grown to {@code least}, kept in {@code lo}..{@code hi}. */
    private static void grow(float from, float to, float lo, float hi, float least, @NonNull float[] out,
                             int axis) {
        float span = Math.min(Math.max(to - from, least), hi - lo);
        float centre = (from + to) / 2f;
        float start = Math.max(lo, Math.min(hi - span, centre - span / 2f));
        out[axis] = start;
        out[axis + 2] = start + span;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof TileMiniature)) return false;
        TileMiniature that = (TileMiniature) other;
        return Arrays.equals(mIds, that.mIds) && Arrays.equals(mRects, that.mRects);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(mIds) * 31 + Arrays.hashCode(mRects);
    }
}
