package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Where the cells of one row land along its axis, in px: the geometry the view applies. Built from
 * the row's start and end, the gap between cells and the cell count (the layout's
 * {@link DockLayout#cells()}); no dp lives here, the caller passes px.
 *
 * <p>The same grid serves the rail: there a row becomes a column, the axis runs down, {@code start}
 * and {@code end} are the column's top and bottom, and a wide button becomes a tall one.
 *
 * <p>{@link #from} and {@link #to} allocate nothing and are for drawing; {@link #span} and
 * {@link #pills} build small values for layout passes.
 */
public final class DockGrid {

    /** A run along the axis, from its start to its end, in px. */
    public static final class Span {
        public final float from;
        public final float to;

        public Span(float from, float to) {
            this.from = from;
            this.to = to;
        }

        public float length() {
            return to - from;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Span)) return false;
            Span that = (Span) other;
            return Float.compare(from, that.from) == 0 && Float.compare(to, that.to) == 0;
        }

        @Override
        public int hashCode() {
            return Objects.hash(from, to);
        }

        @Override
        public String toString() {
            return "Span{" + from + ".." + to + "}";
        }
    }

    private final float mStart;
    private final float mGap;
    private final float mCellSize;
    /** Each cell's start, when the cells differ in length ({@link #squeezed}); null when even. */
    @Nullable private final float[] mFrom;
    /** Each cell's length, beside {@link #mFrom}. */
    @Nullable private final float[] mSize;

    /**
     * @param start the row's start along its axis, px
     * @param end   the row's end along its axis, px
     * @param gap   the space between neighbouring cells, px
     * @param cells how many cells the row has; below 1 the cells have no size
     */
    public DockGrid(float start, float end, float gap, int cells) {
        mStart = start;
        // When the gaps alone would not fit, they shrink so every span stays inside start..end.
        float axis = Math.max(0f, end - start);
        mGap = cells < 2 ? Math.max(0f, gap) : Math.min(Math.max(0f, gap), axis / (cells - 1));
        mCellSize = cells < 1 ? 0f : Math.max(0f, (axis - mGap * (cells - 1)) / cells);
        mFrom = null;
        mSize = null;
    }

    private DockGrid(float start, float gap, float cellSize, @NonNull float[] from, @NonNull float[] size) {
        mStart = start;
        mGap = gap;
        mCellSize = cellSize;
        mFrom = from;
        mSize = size;
    }

    /**
     * A rail column's grid, its cells as long as they need: {@code minPx[cell]} is the least a cell
     * takes (a glyph's room; 0 for a cell that gives, an empty one or an app deck's). Even cells when
     * every one is long enough already. Else each cell gets its least and the cells that give share
     * what is left; when the least alone does not fit, every cell is that least in proportion and
     * the cells that give get none.
     */
    @NonNull
    public static DockGrid squeezed(float start, float end, float gap, @NonNull float[] minPx) {
        int cells = minPx.length;
        DockGrid even = new DockGrid(start, end, gap, cells);
        float most = 0f;
        float least = 0f;
        int giving = 0;
        for (float min : minPx) {
            float m = Math.max(0f, min);
            most = Math.max(most, m);
            least += m;
            if (m == 0f) giving++;
        }
        if (cells < 2 || even.mCellSize >= most || least <= 0f) return even;
        float room = Math.max(0f, end - start) - even.mGap * (cells - 1);
        // What the cells that give share, or how much each least is scaled to fit.
        float share = least <= room && giving > 0 ? (room - least) / giving : 0f;
        float scale = least <= room ? (giving > 0 ? 1f : room / least) : room / least;
        float[] from = new float[cells];
        float[] size = new float[cells];
        float at = start;
        for (int cell = 0; cell < cells; cell++) {
            float m = Math.max(0f, minPx[cell]);
            from[cell] = at;
            size[cell] = m == 0f ? share : m * scale;
            at += size[cell] + even.mGap;
        }
        return new DockGrid(start, even.mGap, most * scale, from, size);
    }

    /** The size of one cell along the axis, px; a squeezed grid's cells that do not give. */
    public float cellSize() {
        return mCellSize;
    }

    /** Where {@code cell} (0-based) starts. */
    public float from(int cell) {
        if (mFrom != null && cell >= 0 && cell < mFrom.length) return mFrom[cell];
        return mStart + cell * (mCellSize + mGap);
    }

    /** Where an item of {@code width} cells starting at {@code cell} ends: the gaps inside it are its own. */
    public float to(int cell, int width) {
        int last = cell + width - 1;
        if (mFrom != null && mSize != null && width > 0 && cell >= 0 && last < mFrom.length) {
            return mFrom[last] + mSize[last];
        }
        return from(cell) + width * mCellSize + (width - 1) * mGap;
    }

    /** The run of an item of {@code width} cells starting at {@code cell}. */
    @NonNull
    public Span span(int cell, int width) {
        return new Span(from(cell), to(cell, width));
    }

    /** The run of {@code item}. */
    @NonNull
    public Span span(@NonNull DockItem item) {
        return span(item.first(), item.width());
    }
}
