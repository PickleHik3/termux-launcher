package com.termux.view;

import androidx.annotation.Nullable;

import com.termux.terminal.TerminalContent;
import com.termux.terminal.TerminalRow;
import com.termux.terminal.UrlDetector;

import java.util.Arrays;
import java.util.List;

/**
 * Which cells of the visible rows hold a plain-text URL, for the renderer to underline.
 *
 * <p>Touch has no hover, so the addresses a tap would open are marked all the time — which means
 * the question is asked every frame. The answer only changes when the text does, so the rows the
 * detector would read are remembered by object and stamp and the last answer is kept while they
 * match; an unchanged frame costs a walk over its rows, not their chars. When the text did change, the detector's cache keeps the
 * answer for every group of joined lines whose text is the same, wherever it has scrolled to, so
 * a command streaming output pays the regex for its new lines only.
 */
final class UrlUnderlines {

    /** Rows past the visible edge that can carry an address into or out of view. */
    private static final int CONTEXT_ROWS = 3;

    private static final int[] NONE = new int[0];

    private boolean mValid;
    /** The rows the last answer was computed from, and their stamps: unchanged while both match. */
    private TerminalRow[] mSeenRows = new TerminalRow[0];
    private long[] mSeenStamps = new long[0];
    private int mSeenFirst;
    private int mSeenCount;
    private int mTopRow;
    private int mEndRow;
    private int mColumns;

    /** Per visible row: pairs of {@code firstColumn, endColumnExclusive}, or null when the row has none. */
    private int[][] mSegments = new int[0][];

    /** Per visible row: a summary of its segments, folded into the row cache's change detection. */
    private int[] mKeys = new int[0];

    /** The detector's per-group answers, dropped while underlines are off. */
    @Nullable
    private UrlDetector.Cache mDetectorCache;

    /**
     * Compute — or confirm — the underlines for rows {@code [topRow, endRow)}. Must run once per
     * frame before any row is drawn or its cache consulted.
     */
    void prepare(TerminalContent screen, int topRow, int endRow, int columns, int screenRows,
                 boolean enabled) {
        final int visible = Math.max(0, endRow - topRow);
        if (mSegments.length < visible) {
            mSegments = new int[visible][];
            mKeys = new int[visible];
            mValid = false;
        }
        if (!enabled) {
            if (mValid) {
                Arrays.fill(mSegments, null);
                Arrays.fill(mKeys, 0);
            }
            mValid = false;
            mDetectorCache = null;
            return;
        }
        if (mValid && topRow == mTopRow && endRow == mEndRow && columns == mColumns && rowsUnchanged(screen))
            return;
        recordRows(screen, screenRows, topRow - CONTEXT_ROWS, endRow + CONTEXT_ROWS);
        Arrays.fill(mSegments, null);
        Arrays.fill(mKeys, 0);
        if (mDetectorCache == null) mDetectorCache = new UrlDetector.Cache();
        mDetections++;
        List<UrlDetector.UrlSpan> spans = UrlDetector.find(screen, topRow, endRow - 1, mDetectorCache);
        for (UrlDetector.UrlSpan span : spans) {
            for (int s = 0; s < span.segmentCount(); s++) {
                int index = span.segmentRow(s) - topRow;
                if (index < 0 || index >= visible) continue;
                int start = span.segmentStartColumn(s);
                int end = span.segmentEndColumn(s);
                int[] existing = mSegments[index];
                int n = existing == null ? 0 : existing.length;
                int[] grown = Arrays.copyOf(existing == null ? NONE : existing, n + 2);
                grown[n] = start;
                grown[n + 1] = end;
                mSegments[index] = grown;
                mKeys[index] = (mKeys[index] * 31 + start) * 31 + end + 1;
            }
        }
        mValid = true;
        mTopRow = topRow;
        mEndRow = endRow;
        mColumns = columns;
    }

    /** The URL cells of the visible row at {@code index}, as column pairs, or null. */
    @Nullable
    int[] segmentsFor(int index) {
        return index >= 0 && index < mSegments.length ? mSegments[index] : null;
    }

    /** Zero for a row without URL cells. */
    int keyFor(int index) {
        return index >= 0 && index < mKeys.length ? mKeys[index] : 0;
    }

    /** Whether every row recorded by {@link #recordRows} is the same object with the same stamp. */
    private boolean rowsUnchanged(TerminalContent screen) {
        final int minRow = -screen.historyRows();
        for (int i = 0; i < mSeenCount; i++) {
            final int row = mSeenFirst + i;
            if (row < minRow) return false;
            TerminalRow line = screen.row(row);
            if (line != mSeenRows[i] || line.getStamp() != mSeenStamps[i]) return false;
        }
        return true;
    }

    private void recordRows(TerminalContent screen, int screenRows, int firstRow, int lastRowExclusive) {
        firstRow = Math.max(-screen.historyRows(), firstRow);
        lastRowExclusive = Math.min(screenRows, lastRowExclusive);
        final int count = Math.max(0, lastRowExclusive - firstRow);
        if (mSeenRows.length < count) {
            mSeenRows = new TerminalRow[count];
            mSeenStamps = new long[count];
        }
        for (int i = 0; i < count; i++) {
            TerminalRow line = screen.row(firstRow + i);
            mSeenRows[i] = line;
            mSeenStamps[i] = line.getStamp();
        }
        mSeenFirst = firstRow;
        mSeenCount = count;
    }

    /** Times the detector ran, for tests. */
    private int mDetections;

    int detections() {
        return mDetections;
    }

    /** Rows the detector read from the screen on the last call that ran it, for tests. */
    int detectorRowsRead() {
        return mDetectorCache == null ? 0 : mDetectorCache.rowsRead();
    }
}
