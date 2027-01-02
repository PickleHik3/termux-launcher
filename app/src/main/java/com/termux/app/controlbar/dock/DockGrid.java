package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;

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
     * A grid with a gap across it ({@link #holed}): the cells before {@link #mSplit} in {@link
     * #mBefore}, the rest in {@link #mAfter}; null and -1 for a grid without one.
     */
    @Nullable private final DockGrid mBefore;
    @Nullable private final DockGrid mAfter;
    private final int mSplit;
    private final float mEnd;
    private final float mGapFrom;
    private final float mGapTo;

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
        mBefore = null;
        mAfter = null;
        mSplit = -1;
        mEnd = end;
        mGapFrom = end;
        mGapTo = end;
    }

    private DockGrid(float start, float gap, float cellSize, @NonNull float[] from, @NonNull float[] size) {
        mStart = start;
        mGap = gap;
        mCellSize = cellSize;
        mFrom = from;
        mSize = size;
        mBefore = null;
        mAfter = null;
        mSplit = -1;
        mEnd = from.length == 0 ? start : from[from.length - 1] + size[size.length - 1];
        mGapFrom = mEnd;
        mGapTo = mEnd;
    }

    private DockGrid(float start, float end, float gapFrom, float gapTo, int split,
                     @NonNull DockGrid before, @NonNull DockGrid after) {
        mStart = start;
        mGap = before.mGap;
        mCellSize = split > 0 ? before.mCellSize : after.mCellSize;
        mFrom = null;
        mSize = null;
        mBefore = before;
        mAfter = after;
        mSplit = split;
        mEnd = end;
        mGapFrom = gapFrom;
        mGapTo = gapTo;
    }

    /**
     * A row with a gap across it, {@code gapFrom} to {@code gapTo} (the camera, where the top bar
     * meets it): cells {@code 0} to {@code split - 1} run evenly from {@code start} to {@code
     * gapFrom}, the rest from {@code gapTo} to {@code end}. A split of 0 puts every cell after the
     * gap, one of {@code cells} every cell before it. An item that runs across the split would run
     * across the gap: the split is chosen where none does ({@code TopBarCamera#splitCell}).
     */
    @NonNull
    public static DockGrid holed(float start, float end, float gap, int cells, float gapFrom, float gapTo,
                                 int split) {
        int at = Math.max(0, Math.min(cells, split));
        float from = Math.max(start, Math.min(end, gapFrom));
        float to = Math.max(from, Math.min(end, gapTo));
        return new DockGrid(start, end, from, to, at, new DockGrid(start, from, gap, at),
            new DockGrid(to, end, gap, cells - at));
    }

    /** The cell the part after the gap starts at; -1 for a grid without a gap. */
    public int splitCell() {
        return mSplit;
    }

    /**
     * Whether {@code px} is where a part of the row starts: the row's start, or the gap's end on a
     * row with one. An item there takes no air before it: its card's padding is its air.
     */
    public boolean startsPart(float px) {
        if (px <= mStart + 0.5f) return true;
        return mSplit >= 0 && Math.abs(px - mGapTo) <= 0.5f;
    }

    /** Whether {@code px} is where a part of the row ends: the row's end, or the gap's start. */
    public boolean endsPart(float px) {
        if (px >= mEnd - 0.5f) return true;
        return mSplit >= 0 && Math.abs(px - mGapFrom) <= 0.5f;
    }

    /**
     * A rail column's grid, its cells as long as they need: {@code minPx[cell]} is what a cell asks
     * (a glyph's room and its air; 0 for a cell that gives, an empty one or an app deck's), and
     * {@code leastPx[cell]} what it may be pressed to. Even cells when every one is long enough
     * already. Else each cell gets what it asks and the cells that give share what is left; when that
     * does not fit, the cells close up together toward their least and the cells that give get none.
     * Shorter than their least they are that in proportion: a rail scrolls before it comes to that.
     */
    @NonNull
    public static DockGrid squeezed(float start, float end, float gap, @NonNull float[] minPx,
                                    @NonNull float[] leastPx) {
        int cells = minPx.length;
        DockGrid even = new DockGrid(start, end, gap, cells);
        float most = 0f;
        float asked = 0f;
        float least = 0f;
        int giving = 0;
        for (int cell = 0; cell < cells; cell++) {
            float min = Math.max(0f, minPx[cell]);
            most = Math.max(most, min);
            asked += min;
            least += Math.max(0f, Math.min(min, leastPx[cell]));
            if (min == 0f) giving++;
        }
        if (cells < 2 || even.mCellSize >= most || asked <= 0f) return even;
        float room = Math.max(0f, end - start) - even.mGap * (cells - 1);
        boolean fits = asked <= room;
        float share = fits && giving > 0 ? (room - asked) / giving : 0f;
        // How far from its least toward what it asks each cell stands, and what the result is scaled by.
        float open = fits ? 1f : room > least && asked > least ? (room - least) / (asked - least) : 0f;
        float scale = fits ? (giving > 0 ? 1f : room / asked) : open > 0f || least <= 0f ? 1f : room / least;
        float[] from = new float[cells];
        float[] size = new float[cells];
        float at = start;
        float longest = 0f;
        for (int cell = 0; cell < cells; cell++) {
            float min = Math.max(0f, minPx[cell]);
            float low = Math.max(0f, Math.min(min, leastPx[cell]));
            from[cell] = at;
            size[cell] = min == 0f ? share : (low + (min - low) * open) * scale;
            longest = Math.max(longest, min == 0f ? 0f : size[cell]);
            at += size[cell] + even.mGap;
        }
        return new DockGrid(start, even.mGap, longest, from, size);
    }

    /** The size of one cell along the axis, px; a squeezed grid's cells that do not give. */
    public float cellSize() {
        return mCellSize;
    }

    /** Where {@code cell} (0-based) starts. */
    public float from(int cell) {
        if (mBefore != null && mAfter != null) {
            return cell < mSplit ? mBefore.from(cell) : mAfter.from(cell - mSplit);
        }
        if (mFrom != null && cell >= 0 && cell < mFrom.length) return mFrom[cell];
        return mStart + cell * (mCellSize + mGap);
    }

    /** Where an item of {@code width} cells starting at {@code cell} ends: the gaps inside it are its own. */
    public float to(int cell, int width) {
        int last = cell + width - 1;
        if (mBefore != null && mAfter != null) {
            // An item across the split runs on over the gap to where it ends after it.
            return last < mSplit ? mBefore.to(cell, width) : mAfter.to(Math.max(0, cell - mSplit),
                last - Math.max(cell, mSplit) + 1);
        }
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
