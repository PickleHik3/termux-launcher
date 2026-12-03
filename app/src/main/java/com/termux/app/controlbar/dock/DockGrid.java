package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;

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
    }

    /** The size of one cell along the axis, px. */
    public float cellSize() {
        return mCellSize;
    }

    /** Where {@code cell} (0-based) starts. */
    public float from(int cell) {
        return mStart + cell * (mCellSize + mGap);
    }

    /** Where an item of {@code width} cells starting at {@code cell} ends: the gaps inside it are its own. */
    public float to(int cell, int width) {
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

    /**
     * One run per pill of a page's {@code items} (sorted, as {@link DockRow#pages()} keeps them): from
     * its first item's start to its last item's end, in order along the axis. Items under no pill give
     * none.
     */
    @NonNull
    public List<Span> pills(@NonNull List<DockItem> items) {
        List<Span> runs = new ArrayList<>();
        int i = 0;
        while (i < items.size()) {
            DockItem head = items.get(i);
            if (head.pill() == DockItem.NO_PILL) {
                i++;
                continue;
            }
            int last = i;
            while (last + 1 < items.size() && items.get(last + 1).pill() == head.pill()) last++;
            runs.add(new Span(from(head.first()), to(items.get(last).first(), items.get(last).width())));
            i = last + 1;
        }
        return runs.isEmpty() ? Collections.<Span>emptyList() : runs;
    }
}
