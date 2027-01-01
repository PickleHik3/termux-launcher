package com.termux.view;

import android.os.Build;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.termux.terminal.KittyUnicodePlaceholder;
import com.termux.terminal.TerminalRow;
import com.termux.terminal.TextStyle;

import java.util.Arrays;

/**
 * Which of the visible rows have to be drawn again this frame.
 *
 * <p>A TUI streaming into the pane changes a handful of rows per frame and leaves the rest exactly
 * as they were, but the render loop has no way to know that: it walks every visible row twice per
 * draw, shaping and measuring text that is already on screen. This is the memory that makes the
 * difference visible — everything one row is drawn from, retained and compared as values, so an
 * unchanged row can be replayed instead of re-derived.
 *
 * <p>The comparison is exact rather than hashed. A hash collision here is a cell that silently
 * stops updating, and the inputs are small: a row's used text, its widths, one style long per
 * column, the two side tables, and the slice of screen-wide state that lands on this row — where
 * the cursor is, what the selection covers. Anything wider than one row (the emulator itself, the
 * geometry, the palette) invalidates every row at once, which is what {@link #beginFrame} decides.
 *
 * <p>A scroll is not one of those. Each row is recorded in its own coordinates and placed at its
 * index when drawn, so a row that is still on screen after the top row moved by {@code k} keeps
 * its recording: {@link #beginFrame} moves every row's state {@code k} places along
 * (each state keeps its recording slot, {@link #nodeOf}), and only the rows that came into view
 * — which have no state — are recorded. Rows carrying a text sizing record are the exception: the
 * first visible row draws a block anchored above the screen, so which row that is decides what
 * such a row draws, and they are all recorded again after a shift.
 *
 * <p>Text can also move inside the screen while the top row holds still: {@code cat} pushing lines
 * up, or nvim scrolling a region above its status line. Row {@code i} then holds what {@code i + k}
 * held. A row whose own state no longer matches looks for another row's state from the last frame
 * that matches its inputs exactly — the same values, compared the same way, never a hash — and
 * takes that state and its recording ({@link #nodeOf}) instead of being recorded again. Only rows
 * that carry no text sizing record, no image and no URL underline move this way; the rest are
 * recorded again, as they were before. On the Java core a scrolled row is the same object with the
 * same stamp, so the match is the identity check below; the Ghostty core copies rows into fixed
 * objects, so there the match is the full value compare.
 *
 * <p>Two kinds of row draw from image state this class cannot see: a row carrying a bitmap, and a
 * row carrying a kitty placeholder, whose text is stable while the image under it is replaced.
 * Those rows are reported by {@link #rowCarriesAnImage} rather than by {@link #rowChanged}, so the
 * frame that redraws their pixels does not also re-shape their text — the two answers are recorded
 * into different nodes.
 *
 * <p>What those rows draw from is still comparable, one step removed: the emulator stamps each
 * stored image with a generation that moves when its pixels do. A row remembers the images it was
 * last recorded from and their stamps ({@link #noteRowImage}), and {@link #rowImagesMoved} asks
 * whether any of them has moved since — so an animation costs a row's image node once per frame
 * of the animation rather than once per frame of the display.
 *
 * <p>The value compare is skipped for a row that is the same object as last frame with the same
 * {@link TerminalRow#getStamp stamp}: the stamp moves on every change to a row, so the captured
 * values still hold. A row whose stamp moved is compared exactly as before, so a row rewritten with
 * what it already held (the Ghostty core rewrites every row it marks dirty) is still not recorded.
 *
 * <p>This class knows nothing about how a row is drawn or what it is drawn into — see
 * {@link TerminalRowNodes} for that half.
 */
final class RowRenderCache {

    /** The kitty placeholder as it is stored in a row's char[]: it is a supplementary code point. */
    private static final char PLACEHOLDER_HIGH =
        Character.highSurrogate(KittyUnicodePlaceholder.CODE_POINT);
    private static final char PLACEHOLDER_LOW =
        Character.lowSurrogate(KittyUnicodePlaceholder.CODE_POINT);

    private static final char[] NO_CHARS = new char[0];
    private static final byte[] NO_BYTES = new byte[0];
    private static final long[] NO_LONGS = new long[0];
    private static final int[] NO_INTS = new int[0];
    private static final Row[] NO_ROWS = new Row[0];

    /** Everything one row's drawing was last derived from. */
    private static final class Row {
        boolean recorded;
        @Nullable TerminalRow line;
        /** {@link TerminalRow#getStamp} of {@link #line} when its content was last captured. */
        long stamp;
        int spaceUsed;
        char[] text = NO_CHARS;
        byte[] widths = NO_BYTES;
        int textLength;
        long[] style = NO_LONGS;
        int styleLength;
        boolean hasDecorationColors;
        int[] decorationColors = NO_INTS;
        boolean hasHyperlinks;
        int[] hyperlinkIds = NO_INTS;
        /** Summary of the URL underlines drawn over the row; see {@link UrlUnderlines#keyFor}. */
        int urlKey;
        /** Drawn from image state this class cannot compare directly; see {@link #imageIds}. */
        boolean carriesAnImage;
        /** Holds a sixel, iTerm or kitty-placement cell, whose pixels the emulator swaps in place. */
        boolean carriesABitmapCell;
        /** The images this row's image node was last recorded from, and their stamps then. */
        long[] imageIds = NO_LONGS;
        long[] imageGenerations = NO_LONGS;
        int imageCount;
        /** More distinct images on one row than are tracked: such a row is never reported clean. */
        boolean imagesUntracked = true;
        /** The placement stamp when this row's bitmap cells were last recorded. */
        long placementGeneration;
        /** The column the cursor is drawn at on this row, or -1 when it is not drawn here. */
        int cursorColumn = -1;
        /** How many columns the cursor covers here: a block's whole width when it stands on one. */
        int cursorColumns = 1;
        /** Whether this is the last row the cursor covers, the one an underline is drawn on. */
        boolean cursorLastRow = true;
        int cursorShape;
        int cursorColor;
        int selectionStart = -1;
        int selectionEnd = -1;
        /** Whether the row carries any kitty text sizing record; see {@link #captureTextSizes}. */
        boolean hasTextSizes;
        /** One comparable summary per column of the size record it carries. */
        int[] textSizes = NO_INTS;
        /** How far above this row the head of the block group it belongs to sits. */
        int blockRowsAbove;
        /** How far below this row a block anchored on it reaches. */
        int blockRowsBelow;
    }

    /** This frame's row states, by visible index; filled by {@link #rowChanged}. */
    /** One row's inputs, kept from {@link #rowChanged} until {@link #settleRows}. */
    private static final class Pending {
        @Nullable TerminalRow line;
        int columns;
        int cursorColumn;
        int cursorColumns;
        boolean cursorLastRow;
        int cursorShape;
        int cursorColor;
        int selectionStart;
        int selectionEnd;
        int urlKey;
    }

    private Row[] mRows = NO_ROWS;
    /** Which recording ({@link TerminalRowNodes} slot) each visible row of this frame replays. */
    private int[] mNode = NO_INTS;
    /** The last frame's states and slots, by the index they were drawn at, while a frame is open. */
    private Row[] mPrev = NO_ROWS;
    private int[] mPrevNode = NO_INTS;
    /** Whether a row of this frame has taken the last frame's state at that index. */
    private boolean[] mClaimed = new boolean[0];
    /**
     * States not standing for any row, which a row with no matching state is captured into. As many
     * as there are visible rows, so a frame never allocates: the last frame's states nobody took
     * come back here when the frame is settled.
     */
    private Row[] mSpare = NO_ROWS;
    private int mSpareCount;
    /** Whether the open frame has handed every row a state and a slot; see {@link #settle}. */
    private boolean mSettled = true;
    /** The inputs of the rows {@link #rowChanged} left for {@link #settleRows}, by visible index. */
    private Pending[] mPending = new Pending[0];
    /** How far the last content move reached, tried first for the next row: a scroll moves many. */
    private int mMoveDelta;
    /**
     * Full-loop searches this frame that found nothing, and whether one found a row. Once
     * FULL_SEARCH_MISS_LIMIT misses pile up with no hit, the frame is rewriting every row (relative
     * line numbers), so the rest skip the O(rows) loop; a hit keeps it on for a scroll whose top
     * rows changed in place.
     */
    private int mFullSearchMisses;
    private boolean mFullSearchHit;
    /** Test hook: full-loop searches run since construction. */
    int mFullSearchCount;
    static final int FULL_SEARCH_MISS_LIMIT = 4;
    /** How many rows the open frame moved rather than recorded; see {@link #movedRows}. */
    private int mMovedRows;
    private int mVisibleRows;

    /** Whether any row of the frame being compared carries a text sizing record at all. */
    private boolean mAnyTextBlocks;

    /** Scratch for {@link #spreadTextBlockGroups}, grown to the visible row count and reused. */
    private int[] mGroupEnd = NO_INTS;

    /** Raised from outside, and consumed by the next frame. */
    private boolean mInvalidated = true;

    /** Whether the frame {@link #beginFrame} opened has to record every row. */
    private boolean mAllDirty = true;

    /** How many places the last {@link #beginFrame} moved every row's state; see {@link #lastShift}. */
    private int mLastShift;

    @Nullable private Object mEmulator;
    private int mEmulatorRows = -1;
    private int mColumns = -1;
    private int mTopRow = Integer.MIN_VALUE;
    private int mExtraRows = -1;
    private float mHorizontalOffset = Float.NaN;
    private boolean mTransparentBackground;
    private int mTransparentOverlayColor;
    private boolean mReverseVideo;
    private boolean mBoldWithBright;
    private int mViewWidth = -1;
    private int mViewHeight = -1;
    /**
     * A copy of the palette, because {@code mColors.mCurrentColors} is mutated in place: an OSC 4
     * from the shell repaints the screen without replacing the array.
     */
    private int[] mPalette = NO_INTS;

    /**
     * How many distinct images one row's clean answer is worth tracking. A row is a strip of one
     * image in every case that matters — a logo, a plot, an image grid one row tall — and the cost
     * of the check is linear in this, so a row that somehow references more images than this is
     * left redrawing every frame instead.
     */
    private static final int MAX_TRACKED_IMAGES = 8;

    /** Answers the current generation of a stored image; see {@link #rowImagesMoved}. */
    interface ImageGenerations {
        long generationOf(long imageId);
    }

    /** Force every row to be recorded again on the next frame. */
    void invalidate() {
        mInvalidated = true;
    }

    /**
     * How many places the last {@link #beginFrame} moved every row: the row at index {@code i} now
     * holds what index {@code i + shift} held before. Zero when nothing moved, or when every row is
     * being recorded again anyway.
     */
    int lastShift() {
        return mLastShift;
    }

    /**
     * Where the row now at {@code index} was before a shift, or -1 when it was not on screen.
     * The recording slots move with the states.
     */
    static int shiftedSource(int index, int shift, int previousRows) {
        final int source = index + shift;
        return source >= 0 && source < previousRows ? source : -1;
    }

    /**
     * Whether the row that was at {@code index} before a shift is still on screen after it, so its
     * recording is still drawn and must not be thrown away.
     */
    static boolean survivesShift(int index, int shift, int rows) {
        final int target = index - shift;
        return target >= 0 && target < rows;
    }

    /**
     * The recording slot the row at this visible index replays and is recorded into: the slot of
     * the state it took, which after a content move is the slot of the row it moved from. Every
     * slot below {@link #visibleRows} belongs to exactly one row.
     */
    int nodeOf(int index) {
        if (!mSettled) settleRows(null);
        return mNode[index];
    }

    /** How many rows of the open frame took another row's state instead of being recorded. */
    int movedRows() {
        return mMovedRows;
    }

    /** How many visible rows the last {@link #beginFrame} was told about. */
    int visibleRows() {
        return mVisibleRows;
    }

    /**
     * Take in the state every row of this frame shares, and report whether it moved. Anything that
     * changes how the whole screen draws is settled here so the per-row comparison stays local.
     *
     * @return true when every row has to be recorded again.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    boolean beginFrame(Object emulator, int emulatorRows, int columns, int topRow, int extraRows,
                       float horizontalOffset, boolean transparentBackground,
                       int transparentOverlayColor, boolean reverseVideo, boolean boldWithBright,
                       int[] palette, int viewWidth, int viewHeight, int visibleRows) {
        if (!mSettled) settleRows(null);
        boolean dirty = mInvalidated
            || mEmulator != emulator
            || mEmulatorRows != emulatorRows
            || mColumns != columns
            || mExtraRows != extraRows
            // Compared bitwise, so that a NaN offset is only equal to the NaN before it.
            || Float.floatToRawIntBits(mHorizontalOffset)
                != Float.floatToRawIntBits(horizontalOffset)
            || mTransparentBackground != transparentBackground
            || mTransparentOverlayColor != transparentOverlayColor
            || mReverseVideo != reverseVideo
            || mBoldWithBright != boldWithBright
            || mViewWidth != viewWidth
            || mViewHeight != viewHeight
            || mVisibleRows != visibleRows;
        if (paletteMoved(palette)) dirty = true;
        if (dirty && android.os.Trace.isEnabled()) {
            // Which shared input moved, for a trace: a frame that records every row says why.
            android.os.Trace.beginSection("Terminal.rows.all:" + (mInvalidated ? "invalidated"
                : mEmulator != emulator ? "emulator" : mEmulatorRows != emulatorRows ? "rows"
                : mColumns != columns ? "columns" : mExtraRows != extraRows ? "extra"
                : Float.floatToRawIntBits(mHorizontalOffset) != Float.floatToRawIntBits(horizontalOffset) ? "offset"
                : mTransparentBackground != transparentBackground ? "transparent"
                : mTransparentOverlayColor != transparentOverlayColor ? "overlay"
                : mReverseVideo != reverseVideo ? "reverse" : mBoldWithBright != boldWithBright ? "bold"
                : mViewWidth != viewWidth || mViewHeight != viewHeight ? "size " + mViewWidth + "x" + mViewHeight
                    + ">" + viewWidth + "x" + viewHeight
                : mVisibleRows != visibleRows ? "visible" : "palette"));
            android.os.Trace.endSection();
        }
        // A scroll by fewer rows than are visible keeps the rows still on screen; any other top row
        // change, or one that comes with anything above, records every row.
        final int shift = mTopRow == Integer.MIN_VALUE ? 0 : topRow - mTopRow;
        if (shift != 0 && (dirty || Math.abs(shift) >= mRows.length)) dirty = true;
        mLastShift = dirty ? 0 : shift;
        if (mLastShift != 0) shiftRows(mLastShift);
        mInvalidated = false;
        mEmulator = emulator;
        mEmulatorRows = emulatorRows;
        mColumns = columns;
        mTopRow = topRow;
        mExtraRows = extraRows;
        mHorizontalOffset = horizontalOffset;
        mTransparentBackground = transparentBackground;
        mTransparentOverlayColor = transparentOverlayColor;
        mReverseVideo = reverseVideo;
        mBoldWithBright = boldWithBright;
        mViewWidth = viewWidth;
        mViewHeight = viewHeight;
        mVisibleRows = visibleRows;
        resize(visibleRows);
        mAllDirty = dirty;
        mAnyTextBlocks = false;
        openFrame();
        return dirty;
    }

    /** The last frame's states become candidates; this frame's are taken from them row by row. */
    private void openFrame() {
        final Row[] rows = mPrev;
        mPrev = mRows;
        mRows = rows;
        final int[] nodes = mPrevNode;
        mPrevNode = mNode;
        mNode = nodes;
        Arrays.fill(mRows, null);
        Arrays.fill(mNode, -1);
        Arrays.fill(mClaimed, false);
        mMovedRows = 0;
        mSettled = false;
    }

    /** Row {@code index} takes the last frame's state from {@code source}, recording slot and all. */
    private Row take(int index, int source) {
        mClaimed[source] = true;
        final Row state = mPrev[source];
        mRows[index] = state;
        mNode[index] = mPrevNode[source];
        return state;
    }

    /**
     * Settle the open frame: every row {@link #rowChanged} could not match to its own state looks
     * for another state from the last frame that it matches exactly, and takes it — recording slot
     * and all — instead of being recorded; {@code changed}, when given, is cleared for those rows.
     * A row nothing matches is captured into a spare and keeps the slot of a state no row took, to
     * be recorded over. A row {@link #rowChanged} never saw keeps its own state, as before.
     *
     * <p>Every row's own unchanged state is claimed before any row looks elsewhere, so a row whose
     * content moved never takes the state of a row that held still. Call once per frame, after
     * {@link #rowChanged} for every row and before anything is recorded; {@link #nodeOf} and
     * {@link #spreadTextBlockGroups} call it themselves when it has not run.
     */
    void settleRows(@Nullable boolean[] changed) {
        if (mSettled) return;
        final int rows = mRows.length;
        mFullSearchMisses = 0;
        mFullSearchHit = false;
        for (int i = 0; i < rows; i++) {
            final Pending pending = mPending[i];
            final TerminalRow line = pending.line;
            if (line == null) continue;
            pending.line = null;
            final int source = findMatch(i, line, line.getStamp(), pending.columns,
                pending.cursorColumn, pending.cursorColumns, pending.cursorLastRow,
                pending.cursorShape, pending.cursorColor, pending.selectionStart,
                pending.selectionEnd, pending.urlKey);
            if (source >= 0) {
                // Equal in every value this row is drawn from, so that state's recording is this
                // row's: only where it is drawn moves, and every node is placed at its index anyway.
                final Row moved = take(i, source);
                moved.line = line;
                moved.stamp = line.getStamp();
                moved.cursorShape = pending.cursorShape;
                moved.cursorColor = pending.cursorColor;
                if (source != i) {
                    mMoveDelta = source - i;
                    mMovedRows++;
                }
                if (changed != null && i < changed.length) changed[i] = false;
                continue;
            }
            final Row fresh = mSpare[--mSpareCount];
            fresh.recorded = false;
            fresh.imagesUntracked = true;
            fresh.imageCount = 0;
            mRows[i] = fresh;
            capture(fresh, line, pending.columns, pending.cursorColumn, pending.cursorColumns,
                pending.cursorLastRow, pending.cursorShape, pending.cursorColor,
                pending.selectionStart, pending.selectionEnd, pending.urlKey);
        }
        for (int i = 0; i < rows; i++) {
            if (mRows[i] != null) continue;
            if (!mClaimed[i]) {
                take(i, i);
                continue;
            }
            final Row spare = mSpare[--mSpareCount];
            spare.recorded = false;
            mRows[i] = spare;
        }
        int source = 0;
        for (int i = 0; i < rows; i++) {
            if (mNode[i] >= 0) continue;
            while (mClaimed[source]) source++;
            mNode[i] = mPrevNode[source];
            mSpare[mSpareCount++] = mPrev[source];
            mClaimed[source] = true;
        }
        for (int j = source; j < rows; j++)
            if (!mClaimed[j]) mSpare[mSpareCount++] = mPrev[j];
        mSettled = true;
    }

    /**
     * Whether the text, style, cursor or selection of the row at this visible index moved, so that
     * its glyphs have to be recorded again — remembering what they will be recorded from either
     * way. Says nothing about the row's images: ask {@link #rowCarriesAnImage} for those. Must be
     * called once per visible row, in order, after {@link #beginFrame}.
     *
     * <p>A row that no longer matches its own state answers true here, and is cleared by
     * {@link #settleRows} when its content is found at another index of the last frame.
     */
    boolean rowChanged(int index, TerminalRow line, int columns, int cursorColumn,
                       int cursorColumns, boolean cursorLastRow, int cursorShape,
                       int cursorColor, int selectionStart, int selectionEnd, int urlKey) {
        final Row own = mPrev[index];
        final long stamp = line.getStamp();
        // Unchanged — the same object at the same index with the same stamp, or rewritten with
        // what it already held — or a frame that records everything: compared and captured in
        // place, exactly as it always was.
        if (mAllDirty
            || (own.line == line
                && ((own.recorded && own.stamp == stamp && own.styleLength == columns)
                    || matches(own, line, stamp, columns, cursorColumn, cursorColumns,
                        cursorLastRow, cursorShape, cursorColor, selectionStart, selectionEnd,
                        urlKey))))
            return capture(take(index, index), line, columns, cursorColumn, cursorColumns,
                cursorLastRow, cursorShape, cursorColor, selectionStart, selectionEnd, urlKey);
        // Its content may have moved here from another row: settleRows() decides, once every row
        // that held still has claimed its own state.
        final Pending pending = mPending[index];
        pending.line = line;
        pending.columns = columns;
        pending.cursorColumn = cursorColumn;
        pending.cursorColumns = cursorColumns;
        pending.cursorLastRow = cursorLastRow;
        pending.cursorShape = cursorShape;
        pending.cursorColor = cursorColor;
        pending.selectionStart = selectionStart;
        pending.selectionEnd = selectionEnd;
        pending.urlKey = urlKey;
        if (line.hasTextSizes()) mAnyTextBlocks = true;
        return true;
    }

    /**
     * The index of a state from the last frame, not yet taken, that this row's inputs match
     * exactly, or -1. Its own index comes first, then the distance the last move reached, then
     * every other. The row's own state, when it is still the same object, qualifies whatever it
     * carries: that is a row rewritten with what it already held. Any other state only qualifies
     * for a row it can be drawn for anywhere: no text sizing record, no image, no URL underline.
     */
    private int findMatch(int index, TerminalRow line, long stamp, int columns, int cursorColumn,
                          int cursorColumns, boolean cursorLastRow, int cursorShape,
                          int cursorColor, int selectionStart, int selectionEnd, int urlKey) {
        final int rows = mPrev.length;
        final boolean lineMovable = urlKey == 0 && !line.mHasBitmap && !line.hasTextSizes();
        if (!mClaimed[index] && (mPrev[index].line == line || (lineMovable && movable(index)))
            && matches(mPrev[index], line, stamp, columns, cursorColumn, cursorColumns,
                cursorLastRow, cursorShape, cursorColor, selectionStart, selectionEnd, urlKey))
            return index;
        if (!lineMovable) return -1;
        final int guess = index + mMoveDelta;
        if (guess != index && guess >= 0 && guess < rows && movable(guess)
            && matches(mPrev[guess], line, stamp, columns, cursorColumn, cursorColumns,
                cursorLastRow, cursorShape, cursorColor, selectionStart, selectionEnd, urlKey))
            return guess;
        if (!mFullSearchHit && mFullSearchMisses >= FULL_SEARCH_MISS_LIMIT) return -1;
        mFullSearchCount++;
        final int spaceUsed = line.getSpaceUsed();
        for (int j = 0; j < rows; j++) {
            if (j == index || j == guess || !movable(j)) continue;
            final Row state = mPrev[j];
            // A cheap refusal first; matches() repeats it as part of the exact compare.
            if (state.line != line && state.spaceUsed != spaceUsed) continue;
            if (matches(state, line, stamp, columns, cursorColumn, cursorColumns, cursorLastRow,
                cursorShape, cursorColor, selectionStart, selectionEnd, urlKey)) {
                mFullSearchHit = true;
                return j;
            }
        }
        mFullSearchMisses++;
        return -1;
    }

    /** Whether the last frame's state at {@code j} is free and can be drawn at another index. */
    private boolean movable(int j) {
        if (mClaimed[j]) return false;
        final Row state = mPrev[j];
        return state.recorded && !state.hasTextSizes && state.blockRowsAbove == 0
            && state.blockRowsBelow == 0 && !state.carriesAnImage && !state.carriesABitmapCell
            && state.urlKey == 0;
    }

    /**
     * Whether {@code state} holds exactly what this row would capture, without touching it: the
     * values {@link #capture} compares, compared the same way. A row that is the same object with
     * the same stamp is taken as matching, as {@link #capture} takes it.
     */
    private static boolean matches(Row state, TerminalRow line, long stamp, int columns,
                                   int cursorColumn, int cursorColumns, boolean cursorLastRow,
                                   int cursorShape, int cursorColor, int selectionStart,
                                   int selectionEnd, int urlKey) {
        if (!state.recorded || state.styleLength != columns) return false;
        if (state.cursorColumn != cursorColumn
            || (cursorColumn >= 0
                && (state.cursorShape != cursorShape || state.cursorColor != cursorColor
                    || state.cursorColumns != cursorColumns
                    || state.cursorLastRow != cursorLastRow)))
            return false;
        if (state.selectionStart != selectionStart || state.selectionEnd != selectionEnd)
            return false;
        if (state.urlKey != urlKey) return false;
        if (state.line == line && state.stamp == stamp) return true;
        final int spaceUsed = line.getSpaceUsed();
        if (state.spaceUsed != spaceUsed || state.textLength != spaceUsed) return false;
        final char[] text = line.mText;
        boolean placeholder = false;
        for (int i = 0; i < spaceUsed; i++) {
            final char c = text[i];
            if (state.text[i] != c) return false;
            if (state.widths[i] != (byte) line.getDisplayWidthAt(i)) return false;
            if (c == PLACEHOLDER_HIGH && i + 1 < spaceUsed && text[i + 1] == PLACEHOLDER_LOW)
                placeholder = true;
        }
        boolean bitmapStyle = false;
        for (int column = 0; column < columns; column++) {
            final long style = line.getStyle(column);
            if (state.style[column] != style) return false;
            if (TextStyle.isBitmap(style)) bitmapStyle = true;
        }
        // The image flags capture() would derive, so a match leaves the state exactly as it would.
        final boolean bitmapCell = line.mHasBitmap || bitmapStyle;
        if (state.carriesABitmapCell != bitmapCell) return false;
        if (state.carriesAnImage != (placeholder || bitmapCell)) return false;
        final boolean hasDecorationColors = line.hasDecorationColors();
        if (state.hasDecorationColors != hasDecorationColors) return false;
        if (hasDecorationColors) {
            for (int column = 0; column < columns; column++)
                if (state.decorationColors[column] != line.getDecorationColor(column)) return false;
        }
        final boolean hasHyperlinks = line.hasHyperlinks();
        if (state.hasHyperlinks != hasHyperlinks) return false;
        if (hasHyperlinks) {
            for (int column = 0; column < columns; column++)
                if (state.hyperlinkIds[column] != line.getHyperlinkId(column)) return false;
        }
        final boolean hasTextSizes = line.hasTextSizes();
        if (state.hasTextSizes != hasTextSizes) return false;
        int above = 0;
        int below = 0;
        if (hasTextSizes) {
            for (int column = 0; column < columns; column++) {
                final int record = line.getTextSizeRecord(column);
                if (state.textSizes[column] != record) return false;
                if (record == 0) continue;
                if (line.getTextSizeOffsetY(column) > above)
                    above = line.getTextSizeOffsetY(column);
                if (line.isTextSizeAnchor(column) && !line.isTextSizeDemoted(column)
                    && line.getTextScale(column) - 1 > below)
                    below = line.getTextScale(column) - 1;
            }
        }
        return state.blockRowsAbove == above && state.blockRowsBelow == below;
    }

    /** Compare this row's inputs to {@code state} and capture them into it, as one pass. */
    private boolean capture(Row state, TerminalRow line, int columns, int cursorColumn,
                            int cursorColumns, boolean cursorLastRow, int cursorShape,
                            int cursorColor, int selectionStart, int selectionEnd, int urlKey) {
        // Read before the state is overwritten below: the row object and its stamp at the last capture.
        final boolean sameRow = state.recorded && state.line == line;
        final long stamp = line.getStamp();
        boolean changed = mAllDirty || !sameRow;
        // The cursor's shape and colour only reach the row it is drawn on. How far it reaches
        // across the row is its own input: over a text sizing block it covers the whole block.
        if (state.cursorColumn != cursorColumn
            || (cursorColumn >= 0
                && (state.cursorShape != cursorShape || state.cursorColor != cursorColor
                    || state.cursorColumns != cursorColumns
                    || state.cursorLastRow != cursorLastRow)))
            changed = true;
        if (state.selectionStart != selectionStart || state.selectionEnd != selectionEnd)
            changed = true;
        if (state.urlKey != urlKey) changed = true;
        state.urlKey = urlKey;
        state.line = line;
        state.cursorColumn = cursorColumn;
        state.cursorColumns = cursorColumns;
        state.cursorLastRow = cursorLastRow;
        state.cursorShape = cursorShape;
        state.cursorColor = cursorColor;
        state.selectionStart = selectionStart;
        state.selectionEnd = selectionEnd;

        // Same object, same stamp: nothing the captures below read has moved since they last ran.
        if (sameRow && state.stamp == stamp && state.styleLength == columns) {
            if (state.hasTextSizes) mAnyTextBlocks = true;
            return changed;
        }
        state.stamp = stamp;
        final int spaceUsed = line.getSpaceUsed();
        if (state.spaceUsed != spaceUsed) changed = true;
        state.spaceUsed = spaceUsed;
        if (captureText(state, line, spaceUsed)) changed = true;
        if (captureStyle(state, line, columns)) changed = true;
        if (captureDecorationColors(state, line, columns)) changed = true;
        if (captureHyperlinks(state, line, columns)) changed = true;
        if (captureTextSizes(state, line, columns)) changed = true;
        if (state.hasTextSizes) mAnyTextBlocks = true;
        state.recorded = true;
        return changed;
    }

    /**
     * Fold the rows a text sizing block spans into one answer, in place: D4 B makes an anchor row
     * and the rows under it a single cached layer, so they are recorded together or not at all.
     *
     * <p>The block's ink is recorded into the node of the row that draws it — its anchor's, or the
     * first visible row when the anchor has scrolled off the top — and reaches down over the rows
     * beneath. Without this, a change in one of those rows would re-record that row alone and
     * leave the block itself as it was drawn several frames ago.
     *
     * <p>Rows with no block, and demoted blocks, which are one row tall, are left exactly as
     * {@link #rowChanged} answered for them.
     *
     * <p>Call once per frame, after {@link #rowChanged} has been called for every visible row and
     * before any of them is recorded.
     */
    void spreadTextBlockGroups(boolean[] changed) {
        if (!mSettled) settleRows(changed);
        if (!mAnyTextBlocks) return;
        final int rows = Math.min(mVisibleRows, Math.min(changed.length, mRows.length));
        if (rows <= 1) return;
        if (mGroupEnd.length < rows) mGroupEnd = new int[rows];
        final int[] groupEnd = mGroupEnd;
        for (int i = 0; i < rows; i++) groupEnd[i] = i;
        for (int i = 0; i < rows; i++) {
            final Row state = mRows[i];
            if (state.blockRowsAbove == 0 && state.blockRowsBelow == 0) continue;
            final int head = Math.max(0, i - state.blockRowsAbove);
            final int end = Math.min(rows - 1, Math.max(i, i + state.blockRowsBelow));
            if (end > groupEnd[head]) groupEnd[head] = end;
        }
        for (int head = 0; head < rows; head++) {
            final int end = groupEnd[head];
            if (end <= head) continue;
            boolean dirty = false;
            for (int i = head; i <= end && !dirty; i++) dirty = changed[i];
            if (!dirty) continue;
            for (int i = head; i <= end; i++) changed[i] = true;
        }
    }

    /**
     * Whether the row at this visible index holds a kitty placeholder or a bitmap cell, as seen by
     * the last {@link #rowChanged} for it. Such a row's pixels can be replaced without anything
     * this class compares moving, so its image draws are re-recorded every frame — and the frame it
     * stops carrying an image is the last frame it costs anything, because the answer is read after
     * the row's state was captured.
     */
    boolean rowCarriesAnImage(int index) {
        return mRows[index].carriesAnImage;
    }

    /**
     * Whether the pixels the row at this visible index draws its images from have moved since its
     * image node was last recorded — or were never recorded at all. Call it only for a row
     * {@link #rowCarriesAnImage} reported, after that row's {@link #rowChanged}.
     *
     * <p>The set of images a row references comes out of its own text, which {@link #rowChanged}
     * compares, so a row whose text held still references the same images as when it was recorded
     * and the stamps of exactly those images are the whole answer. An image that has gone, or has
     * not arrived yet, stamps as 0 — a value no stored image has — so the cell that draws nothing
     * today is redrawn on the frame its image lands.
     */
    boolean rowImagesMoved(int index, long placementGeneration, ImageGenerations generations) {
        final Row state = mRows[index];
        if (state.imagesUntracked) return true;
        if (state.carriesABitmapCell && state.placementGeneration != placementGeneration)
            return true;
        for (int i = 0; i < state.imageCount; i++) {
            if (generations.generationOf(state.imageIds[i]) != state.imageGenerations[i])
                return true;
        }
        return false;
    }

    /**
     * Start collecting what the row at this visible index is being recorded from, forgetting what
     * it was recorded from before. Every image the recording pass draws — and every one it tried
     * to and could not — is then reported through {@link #noteRowImage}.
     */
    void beginRowImages(int index, long placementGeneration) {
        final Row state = mRows[index];
        state.imageCount = 0;
        state.imagesUntracked = false;
        state.placementGeneration = placementGeneration;
    }

    /**
     * Remember that the row being recorded draws from this image at this generation. Repeats are
     * folded, because a placeholder grid references its image once per cell.
     */
    void noteRowImage(int index, long imageId, long generation) {
        final Row state = mRows[index];
        if (state.imagesUntracked) return;
        for (int i = 0; i < state.imageCount; i++) {
            if (state.imageIds[i] == imageId) {
                state.imageGenerations[i] = generation;
                return;
            }
        }
        if (state.imageCount == MAX_TRACKED_IMAGES) {
            state.imagesUntracked = true;
            state.imageCount = 0;
            return;
        }
        if (state.imageIds.length == 0) {
            state.imageIds = new long[MAX_TRACKED_IMAGES];
            state.imageGenerations = new long[MAX_TRACKED_IMAGES];
        }
        state.imageIds[state.imageCount] = imageId;
        state.imageGenerations[state.imageCount] = generation;
        state.imageCount++;
    }

    /** True when the palette's contents moved; the copy is refreshed either way. */
    private boolean paletteMoved(int[] palette) {
        if (mPalette.length != palette.length) {
            mPalette = palette.clone();
            return true;
        }
        boolean moved = false;
        for (int i = 0; i < palette.length; i++) {
            if (mPalette[i] != palette[i]) {
                mPalette[i] = palette[i];
                moved = true;
            }
        }
        return moved;
    }

    /**
     * Move every row's state {@code shift} places, so a row still on screen finds its own state at
     * its new index. The places left empty take the states of the rows that went out of view, which
     * are reused to spare the allocation and marked unrecorded so they are recorded from scratch.
     */
    private void shiftRows(int shift) {
        final Row[] previous = mRows;
        final int[] previousNodes = mNode;
        final int rows = previous.length;
        // Between frames the other buffers hold nothing, so the moved rows are written there.
        final Row[] shifted = mPrev;
        final int[] shiftedNodes = mPrevNode;
        int spare = 0;
        for (int i = 0; i < rows; i++) {
            final int source = shiftedSource(i, shift, rows);
            if (source >= 0) {
                shifted[i] = previous[source];
                shiftedNodes[i] = previousNodes[source];
                continue;
            }
            while (survivesShift(spare, shift, rows)) spare++;
            final Row reused = previous[spare];
            shiftedNodes[i] = previousNodes[spare++];
            reused.recorded = false;
            shifted[i] = reused;
        }
        // Which row is first decides what a row carrying a text sizing record draws.
        for (Row state : shifted)
            if (state.hasTextSizes || state.blockRowsAbove != 0 || state.blockRowsBelow != 0)
                state.recorded = false;
        mRows = shifted;
        mNode = shiftedNodes;
        mPrev = previous;
        mPrevNode = previousNodes;
    }

    /**
     * Size every buffer to the visible rows. The slots start over in order, which is safe because a
     * frame whose row count moved records every row.
     */
    private void resize(int visibleRows) {
        if (mRows.length == visibleRows) return;
        Row[] resized = new Row[visibleRows];
        final int kept = Math.min(mRows.length, visibleRows);
        System.arraycopy(mRows, 0, resized, 0, kept);
        for (int i = kept; i < visibleRows; i++) resized[i] = new Row();
        mRows = resized;
        Row[] spares = new Row[visibleRows];
        final int keptSpares = Math.min(mSpareCount, visibleRows);
        System.arraycopy(mSpare, 0, spares, 0, keptSpares);
        for (int i = keptSpares; i < visibleRows; i++) spares[i] = new Row();
        mSpare = spares;
        mSpareCount = visibleRows;
        mPrev = new Row[visibleRows];
        mNode = new int[visibleRows];
        for (int i = 0; i < visibleRows; i++) mNode[i] = i;
        mPrevNode = new int[visibleRows];
        mClaimed = new boolean[visibleRows];
        mPending = new Pending[visibleRows];
        for (int i = 0; i < visibleRows; i++) mPending[i] = new Pending();
    }

    /**
     * The used prefix of the row's text and of its stored cell widths. The widths are stored
     * rather than derived, and {@code widenCell} moves one without touching the text, so both are
     * compared. The kitty placeholder is recognised here, on the pass that is already reading
     * every char.
     */
    private static boolean captureText(Row state, TerminalRow line, int spaceUsed) {
        boolean changed = state.textLength != spaceUsed;
        if (state.text.length < spaceUsed) {
            state.text = new char[spaceUsed];
            state.widths = new byte[spaceUsed];
            changed = true;
        }
        final char[] text = line.mText;
        boolean placeholder = false;
        for (int i = 0; i < spaceUsed; i++) {
            final char c = text[i];
            if (state.text[i] != c) {
                state.text[i] = c;
                changed = true;
            }
            final byte width = (byte) line.getDisplayWidthAt(i);
            if (state.widths[i] != width) {
                state.widths[i] = width;
                changed = true;
            }
            if (c == PLACEHOLDER_HIGH && i + 1 < spaceUsed && text[i + 1] == PLACEHOLDER_LOW)
                placeholder = true;
        }
        state.textLength = spaceUsed;
        state.carriesABitmapCell = line.mHasBitmap;
        state.carriesAnImage = placeholder || line.mHasBitmap;
        return changed;
    }

    private static boolean captureStyle(Row state, TerminalRow line, int columns) {
        boolean changed = state.styleLength != columns;
        if (state.style.length < columns) {
            state.style = new long[columns];
            changed = true;
        }
        for (int column = 0; column < columns; column++) {
            final long style = line.getStyle(column);
            if (state.style[column] != style) {
                state.style[column] = style;
                changed = true;
            }
            // A sixel cell draws from a bitmap the buffer owns, which can be replaced under an
            // unchanged style. The row flag says the same thing; this does not trust it alone.
            if (TextStyle.isBitmap(style)) {
                state.carriesAnImage = true;
                state.carriesABitmapCell = true;
            }
        }
        state.styleLength = columns;
        return changed;
    }

    private static boolean captureDecorationColors(Row state, TerminalRow line, int columns) {
        final boolean has = line.hasDecorationColors();
        boolean changed = state.hasDecorationColors != has;
        state.hasDecorationColors = has;
        if (!has) return changed;
        if (state.decorationColors.length < columns) {
            state.decorationColors = new int[columns];
            Arrays.fill(state.decorationColors, TextStyle.DECORATION_COLOR_DEFAULT);
            changed = true;
        }
        for (int column = 0; column < columns; column++) {
            final int color = line.getDecorationColor(column);
            if (state.decorationColors[column] != color) {
                state.decorationColors[column] = color;
                changed = true;
            }
        }
        return changed;
    }

    /**
     * The kitty text sizing records of the row, and how far the block group it belongs to reaches
     * above and below it. Only a row that carries a record pays for the walk, exactly as the
     * decoration and hyperlink tables do.
     *
     * <p>What is compared is the packed record itself, one int per cell — the cache only has to
     * notice that it moved, never read it; the typed accessors say what a record means.
     */
    private static boolean captureTextSizes(Row state, TerminalRow line, int columns) {
        final boolean has = line.hasTextSizes();
        boolean changed = state.hasTextSizes != has;
        state.hasTextSizes = has;
        int above = 0;
        int below = 0;
        if (has) {
            if (state.textSizes.length < columns) {
                state.textSizes = new int[columns];
                changed = true;
            }
            for (int column = 0; column < columns; column++) {
                final int record = line.getTextSizeRecord(column);
                if (state.textSizes[column] != record) {
                    state.textSizes[column] = record;
                    changed = true;
                }
                if (record == 0) continue;
                if (line.getTextSizeOffsetY(column) > above)
                    above = line.getTextSizeOffsetY(column);
                if (line.isTextSizeAnchor(column) && !line.isTextSizeDemoted(column)
                    && line.getTextScale(column) - 1 > below)
                    below = line.getTextScale(column) - 1;
            }
        }
        if (state.blockRowsAbove != above || state.blockRowsBelow != below) changed = true;
        state.blockRowsAbove = above;
        state.blockRowsBelow = below;
        return changed;
    }

    private static boolean captureHyperlinks(Row state, TerminalRow line, int columns) {
        final boolean has = line.hasHyperlinks();
        boolean changed = state.hasHyperlinks != has;
        state.hasHyperlinks = has;
        if (!has) return changed;
        if (state.hyperlinkIds.length < columns) {
            state.hyperlinkIds = new int[columns];
            changed = true;
        }
        for (int column = 0; column < columns; column++) {
            final int id = line.getHyperlinkId(column);
            if (state.hyperlinkIds[column] != id) {
                state.hyperlinkIds[column] = id;
                changed = true;
            }
        }
        return changed;
    }
}
