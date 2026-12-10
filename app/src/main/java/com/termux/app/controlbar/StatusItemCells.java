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
        @NonNull final RectF rect = new RectF();
        /** The item's size in the Dock's grid, which picks its form ({@link DockItemForm}). */
        int cells = 1;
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
        return block != null && block.isStatus() && block != DockBlock.PLACE && block != DockBlock.MARKS;
    }

    /** The popover page a tap on {@code block} opens; null for an item with none. */
    @Nullable
    static ReadingKind kindOf(@NonNull DockBlock block) {
        switch (block) {
            case CPU:
            case GPU: return ReadingKind.CPU;
            case MEMORY: return ReadingKind.RAM;
            case BATTERY: return ReadingKind.BATTERY;
            case WEATHER: return ReadingKind.WEATHER;
            case MEDIA: return ReadingKind.MEDIA;
            default: return null;
        }
    }

    void clear() {
        mCount = 0;
    }

    void add(@NonNull DockBlock block, float left, float top, float right, float bottom) {
        if (mCount == mCells.size()) mCells.add(new Cell());
        Cell cell = mCells.get(mCount++);
        cell.block = block;
        cell.rect.set(left, top, right, bottom);
        cell.cells = 1;
        cell.lines = 1;
    }

    /** The last cell added stands {@code cells} wide and {@code lines} tall in the grid, when it holds {@code block}. */
    void sizeLast(@NonNull DockBlock block, int cells, int lines) {
        if (mCount == 0) return;
        Cell cell = mCells.get(mCount - 1);
        if (cell.block != block) return;
        cell.cells = Math.max(1, cells);
        cell.lines = Math.max(1, lines);
    }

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
