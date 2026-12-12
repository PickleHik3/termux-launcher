package com.termux.app.controlbar;

import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockBlock;

import java.util.ArrayList;
import java.util.List;

/**
 * The status items a bar draws each in its own cell (spec "Status", 2026-12-08): a reading, the
 * notifications mark, the text size and the clock. The bar's placing fills it, its drawing and
 * its touch read it; the cells are reused, so placing again allocates nothing once it has grown.
 */
final class StatusItemCells {

    /** One item and where it stands. */
    static final class Cell {
        @NonNull DockBlock block = DockBlock.CPU;
        /** The item's cells: what a touch, the editor's ring and the popover read. */
        @NonNull final RectF rect = new RectF();
        /**
         * Where the item draws: its cells, kept clear of a group plate's round end where it stands at
         * the plate's start or end ({@link #padOnPlates}), as far as its room allows ({@link #takePad}).
         */
        @NonNull final RectF drawn = new RectF();
        /** How far in from a plate's round end the item would rather start and end, px; 0 off a plate's ends. */
        float padStart;
        float padEnd;
        /**
         * Draws {@code share} (0 to 1) of the item's plate pads: an item whose line has spare room
         * steps clear of the plate's round end with it, a full one keeps its size and its cells.
         */
        void takePad(float share) {
            float k = Math.max(0f, Math.min(1f, share));
            drawn.set(rect.left + padStart * k, rect.top, rect.right - padEnd * k, rect.bottom);
            if (drawn.right < drawn.left) drawn.left = drawn.right = rect.centerX();
        }

        /** The item's width in dp and its height in lines, which pick its form ({@link DockItemForm}). */
        float widthDp;
        int lines = 1;
        /** The size the item's line shares, when it draws a glyph-and-number line ({@link ReadingDrawer#fitLines}). */
        @NonNull final GlyphLineFit.Line line = new GlyphLineFit.Line();
        boolean paired;
        boolean fitted;
    }

    @NonNull private final List<Cell> mCells = new ArrayList<>();
    private int mCount;

    /** Whether {@code block} is drawn here: a status item that is neither the place chip nor the marks. */
    static boolean holds(@Nullable DockBlock block) {
        return block != null && block.isItem();
    }

    /** The popover page a tap on {@code block} opens; null for an item with none. */
    @Nullable
    static ReadingKind kindOf(@NonNull DockBlock block) {
        return block.page();
    }

    void clear() {
        mCount = 0;
    }

    void add(@NonNull DockBlock block, float left, float top, float right, float bottom) {
        if (mCount == mCells.size()) mCells.add(new Cell());
        Cell cell = mCells.get(mCount++);
        cell.block = block;
        cell.rect.set(left, top, right, bottom);
        cell.drawn.set(cell.rect);
        cell.padStart = 0f;
        cell.padEnd = 0f;
        cell.widthDp = 0f;
        cell.lines = 1;
    }

    /** The last cell added stands {@code lines} tall and as wide as it was placed, when it holds {@code block}; {@code density} is px per dp. */
    void sizeLast(@NonNull DockBlock block, float density, int lines) {
        if (mCount == 0) return;
        Cell cell = mCells.get(mCount - 1);
        if (cell.block != block) return;
        cell.widthDp = density <= 0f ? 0f : cell.rect.width() / density;
        cell.lines = Math.max(1, lines);
    }

    /**
     * The cells from {@code from} on that stand at the start or the end of one of {@code pills}
     * (from {@code pillsFrom}) draw that far in from the plate's round end ({@link DockPlate#endPadPx}),
     * the plate's corner as {@link DockButtonDrawer#pillShape} draws it at {@code plateHeightPx}.
     * Their cells keep the whole span for touch. Runs on placement, after the plates know their corner.
     */
    void padOnPlates(int from, @NonNull List<RectF> pills, int pillsFrom, float plateHeightPx) {
        for (int i = Math.max(0, from); i < mCount; i++) {
            Cell cell = mCells.get(i);
            for (int p = Math.max(0, pillsFrom); p < pills.size(); p++) {
                RectF pill = pills.get(p);
                if (!pill.contains(cell.rect.centerX(), cell.rect.centerY())) continue;
                float pad = DockPlate.endPadPx(DockButtonDrawer.pillShape(pill, plateHeightPx, mShape));
                cell.padStart = Math.abs(cell.rect.left - pill.left) < EDGE_SLOP_PX ? pad : 0f;
                cell.padEnd = Math.abs(cell.rect.right - pill.right) < EDGE_SLOP_PX ? pad : 0f;
                cell.takePad(1f);
                break;
            }
        }
    }

    /** How near a cell's side stands to a plate's end to count as at it, px. */
    private static final float EDGE_SLOP_PX = 0.5f;
    @NonNull private final RectF mShape = new RectF();

    int count() {
        return mCount;
    }

    @NonNull
    Cell get(int index) {
        return mCells.get(index);
    }

    /** Whether a cell holds {@code block}. */
    boolean has(@NonNull DockBlock block) {
        for (int i = 0; i < mCount; i++) if (mCells.get(i).block == block) return true;
        return false;
    }

    /** The cell under {@code (x, y)}, or null. */
    @Nullable
    Cell at(float x, float y) {
        for (int i = 0; i < mCount; i++) {
            Cell cell = mCells.get(i);
            if (cell.rect.contains(x, y)) return cell;
        }
        return null;
    }
}
