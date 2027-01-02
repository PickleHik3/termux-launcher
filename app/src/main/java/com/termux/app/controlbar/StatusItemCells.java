package com.termux.app.controlbar;

import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.MediaLook;
import com.termux.app.controlbar.dock.model.ReadingKind;

import java.util.ArrayList;
import java.util.List;

/**
 * The status items a bar draws each in its own cell: a reading, the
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
         * the plate's start or end ({@link #padOnPlates}). The pad comes first: the item shrinks to
         * fit what is left ({@link ReadingDrawer#fitLines}).
         */
        @NonNull final RectF drawn = new RectF();
        /** How far in from a plate's round end the item starts and ends, px; 0 off a plate's ends. */
        float padStart;
        float padEnd;
        /** It stands on a plate with others, or alone on a group's. */
        boolean onPlate;
        /** The display of its own it glows on, and its corner; empty for none ({@link #placeWindows}). */
        @Nullable private DockPlate plate;
        @NonNull final RectF window = new RectF();
        float windowCorner;

        /** Draws the item clear of its plate pads. */
        void takePads() {
            drawn.set(rect.left + padStart, rect.top, rect.right - padEnd, rect.bottom);
            if (drawn.right < drawn.left) drawn.left = drawn.right = rect.centerX();
        }

        /** The item's width in dp and its height in lines, which pick its form ({@link DockItemForm}). */
        float widthDp;
        int lines = 1;
        /** How it looks when it is Now playing. */
        @NonNull MediaLook media = MediaLook.BUTTONS;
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
        cell.onPlate = false;
        cell.plate = null;
        cell.window.setEmpty();
        cell.widthDp = 0f;
        cell.lines = 1;
        cell.media = MediaLook.BUTTONS;
    }

    /** The last cell added is {@code item}'s, when it holds its block: as wide as it was placed; {@code density} is px per dp. */
    void sizeLast(@NonNull DockItem item, float density) {
        if (mCount == 0) return;
        Cell cell = mCells.get(mCount - 1);
        if (cell.block != item.block()) return;
        cell.media = item.media();
        cell.widthDp = density <= 0f ? 0f : cell.rect.width() / density;
        cell.lines = Math.max(1, item.height());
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
                cell.onPlate = true;
                float pad = DockPlate.endPadPx(DockButtonDrawer.pillShape(pill, plateHeightPx, mShape));
                cell.padStart = DockPlate.padAtEnd(pill.left - cell.rect.left, pad);
                cell.padEnd = DockPlate.padAtEnd(cell.rect.right - pill.right, pad);
                cell.takePads();
                break;
            }
        }
    }

    /**
     * Each cell from {@code from} on that stands on none of {@code pills} gets a display of its own,
     * where the plate of a group of one would stand: the grid's lines are {@code gapPx} apart and
     * {@code airPx} past the cell. {@code down} a rail, or across. {@link #shapeWindows} gives them their shape.
     */
    void placeWindows(int from, @NonNull List<RectF> pills, int pillsFrom, float airPx, float gapPx, boolean down) {
        for (int i = Math.max(0, from); i < mCount; i++) {
            Cell cell = mCells.get(i);
            boolean onPlate = false;
            for (int p = Math.max(0, pillsFrom); p < pills.size() && !onPlate; p++) {
                onPlate = pills.get(p).contains(cell.rect.centerX(), cell.rect.centerY());
            }
            if (onPlate || cell.rect.isEmpty()) continue;
            cell.plate = new DockPlate(cell.rect.left, cell.rect.top - airPx, cell.rect.right,
                cell.rect.bottom + airPx, cell.lines, gapPx, down);
            cell.plate.fillsColumn = down;
        }
    }

    /** The displays wear {@code cornerPx}, and what they show keeps clear of it and {@code edgePx} from their edge; whether that changed any. */
    boolean shapeWindows(float plateHeightPx, float cornerPx, float edgePx) {
        boolean changed = false;
        for (int i = 0; i < mCount; i++) {
            Cell cell = mCells.get(i);
            DockPlate plate = cell.plate;
            if (plate == null || plate.cornerPx == cornerPx) continue;
            plate.cornerPx = cornerPx;
            cell.windowCorner = DockButtonDrawer.pillShape(plate, plateHeightPx, cell.window);
            changed = true;
            if (plate.down) {
                if (cell.lines > 1) {
                    cell.drawn.left = cell.window.left + edgePx;
                    cell.drawn.right = cell.window.right - edgePx;
                }
                continue;
            }
            cell.padStart = cell.padEnd = DockPlate.endPadPx(cell.windowCorner);
            cell.takePads();
            // A line keeps to its middle; what fills several (a cover, a ring) stands in from the glass's edge.
            if (cell.lines > 1) {
                cell.drawn.top = cell.window.top + edgePx;
                cell.drawn.bottom = cell.window.bottom - edgePx;
            }
        }
        return changed;
    }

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
