package com.termux.app.controlbar;

/**
 * The marks' cells along the control bar's row (#424), pure: packed from the row's start at their
 * own width with a fixed gap between, all narrowed alike when they would run past the length.
 * On a Workspace ({@link #bays}) the cells are its bays' miniatures (spec "The tiling wall", The
 * Workspace bar): a cell per bay in its real shape, each mark its window's pane in it; a tap picks
 * the pane under the finger ({@link #indexAt(float, float)}) and a slide moves between bays
 * ({@link #indexAt(float)}: a bay stands for its lit window, else its first). Positions run from
 * the strip's start along it, x on a row and y down the rail ({@link #bays(int[], float[], float[],
 * int, float, float, float, boolean)}); fractions across it are a pane's top and bottom on a row,
 * its left and right on the rail. Built only when the marks or the length change, never per draw.
 */
public final class MarkStrip {

    /** No mark: {@link #indexAt} past the marks, or no marks at all. */
    public static final int NONE = -1;

    private final int mCount;
    private final float mCell;
    private final float mGap;
    /** The bays' miniatures; null for plain cells. */
    @androidx.annotation.Nullable private final int[] mBayOf;
    @androidx.annotation.Nullable private final float[] mPanes;
    @androidx.annotation.Nullable private final float[] mBayStart;
    @androidx.annotation.Nullable private final float[] mBayEnd;
    /** The mark each bay stands for in a slide: its lit window, else its first. */
    @androidx.annotation.Nullable private final int[] mStandsFor;

    /**
     * @param count how many marks
     * @param cellPx a mark's width when they fit
     * @param gapPx the gap between two marks
     * @param lengthPx the room the strip has
     */
    public MarkStrip(int count, float cellPx, float gapPx, float lengthPx) {
        mCount = Math.max(0, count);
        mGap = Math.max(0f, gapPx);
        float cell = Math.max(0f, cellPx);
        if (mCount > 0) {
            float fit = (Math.max(0f, lengthPx) - mGap * (mCount - 1)) / mCount;
            cell = Math.max(0f, Math.min(cell, fit));
        }
        mCell = cell;
        mBayOf = null;
        mPanes = null;
        mBayStart = null;
        mBayEnd = null;
        mStandsFor = null;
    }

    private MarkStrip(@androidx.annotation.NonNull int[] bayOf, @androidx.annotation.NonNull float[] panes,
                      @androidx.annotation.NonNull float[] bayStart, @androidx.annotation.NonNull float[] bayEnd,
                      @androidx.annotation.NonNull int[] standsFor, float gap) {
        mCount = bayOf.length;
        mGap = gap;
        mCell = 0f;
        mBayOf = bayOf;
        mPanes = panes;
        mBayStart = bayStart;
        mBayEnd = bayEnd;
        mStandsFor = standsFor;
    }

    /** {@link #bays(int[], float[], float[], int, float, float, float, boolean)} along a row. */
    @androidx.annotation.NonNull
    public static MarkStrip bays(@androidx.annotation.NonNull int[] bayOf, @androidx.annotation.NonNull float[] panes,
                                 @androidx.annotation.NonNull float[] aspects, int litMark, float acrossPx,
                                 float gapPx, float lengthPx) {
        return bays(bayOf, panes, aspects, litMark, acrossPx, gapPx, lengthPx, false);
    }

    /**
     * A Workspace's miniatures: mark {@code i} stands in bay {@code bayOf[i]} at its pane
     * ({@code panes}, left, top, right, bottom per mark, as fractions of the bay); each bay is
     * {@code acrossPx} across the strip and as long along it as its {@code aspects} entry (width
     * over height) gives, {@code gapPx} apart, all shortened alike past {@code lengthPx}. Along a
     * row the height is the fixed side; down the rail ({@code rail}) the width is, so a rail's
     * strip is a row's strip of the same bays turned a quarter. {@code litMark} is the focused
     * window's mark, or -1.
     */
    @androidx.annotation.NonNull
    public static MarkStrip bays(@androidx.annotation.NonNull int[] bayOf, @androidx.annotation.NonNull float[] panes,
                                 @androidx.annotation.NonNull float[] aspects, int litMark, float acrossPx,
                                 float gapPx, float lengthPx, boolean rail) {
        int n = aspects.length;
        float gap = Math.max(0f, gapPx);
        float[] widths = new float[n];
        float sum = 0f;
        for (int b = 0; b < n; b++) {
            float along = rail ? (aspects[b] > 0f ? acrossPx / aspects[b] : 0f) : acrossPx * aspects[b];
            widths[b] = Math.max(0f, along);
            sum += widths[b];
        }
        float room = Math.max(0f, lengthPx) - gap * Math.max(0, n - 1);
        float scale = sum > room && sum > 0f ? Math.max(0f, room) / sum : 1f;
        float[] start = new float[n];
        float[] end = new float[n];
        float x = 0f;
        for (int b = 0; b < n; b++) {
            start[b] = x;
            end[b] = x + widths[b] * scale;
            x = end[b] + gap;
        }
        int[] standsFor = new int[n];
        java.util.Arrays.fill(standsFor, NONE);
        for (int i = 0; i < bayOf.length; i++) {
            int b = bayOf[i];
            if (b < 0 || b >= n) continue;
            if (standsFor[b] == NONE || i == litMark) standsFor[b] = i;
        }
        // Kept as (along start, across start, along end, across end): down the rail, turned.
        float[] along = panes.clone();
        if (rail) {
            for (int i = 0; i + 3 < along.length; i += 4) {
                along[i] = panes[i + 1];
                along[i + 1] = panes[i];
                along[i + 2] = panes[i + 3];
                along[i + 3] = panes[i + 2];
            }
        }
        return new MarkStrip(bayOf.clone(), along, start, end, standsFor, gap);
    }

    /** Whether the cells are a Workspace's bays ({@link #bays}). */
    public boolean isBays() {
        return mBayOf != null;
    }

    public int bayCount() {
        return mBayStart == null ? 0 : mBayStart.length;
    }

    public float bayStart(int bay) {
        return mBayStart == null ? 0f : mBayStart[bay];
    }

    public float bayEnd(int bay) {
        return mBayEnd == null ? 0f : mBayEnd[bay];
    }

    /** Mark {@code index}'s bay; -1 for plain cells. */
    public int bayOf(int index) {
        return mBayOf == null ? -1 : mBayOf[index];
    }

    /**
     * Where mark {@code index}'s pane starts across the strip, as a fraction of its miniature's
     * breadth: its top on a row, its left down the rail; 0 for plain cells.
     */
    public float acrossStart(int index) {
        return mPanes == null ? 0f : mPanes[index * 4 + 1];
    }

    /** Where mark {@code index}'s pane ends across the strip ({@link #acrossStart}); 1 for plain cells. */
    public float acrossEnd(int index) {
        return mPanes == null ? 1f : mPanes[index * 4 + 3];
    }

    public int count() {
        return mCount;
    }

    public float cellWidth() {
        return mCell;
    }

    public float cellStart(int index) {
        if (mBayOf != null) {
            int b = mBayOf[index];
            return mBayStart[b] + mPanes[index * 4] * (mBayEnd[b] - mBayStart[b]);
        }
        return index * (mCell + mGap);
    }

    public float cellEnd(int index) {
        if (mBayOf != null) {
            int b = mBayOf[index];
            return mBayStart[b] + mPanes[index * 4 + 2] * (mBayEnd[b] - mBayStart[b]);
        }
        return cellStart(index) + mCell;
    }

    public float cellCentre(int index) {
        return cellStart(index) + mCell / 2f;
    }

    /** From the first cell's start to the last one's end. */
    public float packedLength() {
        if (mBayEnd != null) return mBayEnd.length == 0 ? 0f : mBayEnd[mBayEnd.length - 1];
        return mCount == 0 ? 0f : cellEnd(mCount - 1);
    }

    /**
     * The mark under {@code x}: a cell, or the gap beside it (each half goes to its own side);
     * {@link #NONE} before the first or past the last. On bays, the mark the bay stands for.
     */
    public int indexAt(float x) {
        if (mCount == 0 || x < 0f || x > packedLength()) return NONE;
        return nearestIndex(x);
    }

    /**
     * The mark under ({@code x} along the strip, {@code across} as a fraction of a miniature's
     * breadth, {@link #acrossStart}): on bays the pane there, else the mark the bay stands for; on
     * plain cells as {@link #indexAt(float)}.
     */
    public int indexAt(float x, float across) {
        int at = indexAt(x);
        if (at == NONE || mBayOf == null) return at;
        int b = mBayOf[at];
        float width = mBayEnd[b] - mBayStart[b];
        float u = width <= 0f ? 0f : (x - mBayStart[b]) / width;
        for (int i = 0; i < mCount; i++) {
            if (mBayOf[i] != b) continue;
            if (u >= mPanes[i * 4] && u <= mPanes[i * 4 + 2] && across >= mPanes[i * 4 + 1]
                && across <= mPanes[i * 4 + 3]) return i;
        }
        return at;
    }

    /** The mark nearest {@code x}, clamped to the ends; {@link #NONE} with no marks. On bays, the bay's. */
    public int nearestIndex(float x) {
        if (mCount == 0) return NONE;
        if (mBayStart != null) {
            int bays = mBayStart.length;
            int b = 0;
            while (b < bays - 1 && x > (mBayEnd[b] + mBayStart[b + 1]) / 2f) b++;
            return mStandsFor[b];
        }
        float pitch = mCell + mGap;
        if (pitch <= 0f) return 0;
        // A cell owns its own width and half the gap either side.
        int index = (int) Math.floor((x + mGap / 2f) / pitch);
        return Math.max(0, Math.min(mCount - 1, index));
    }
}
