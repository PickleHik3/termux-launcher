package com.termux.app.editmode.add;

import android.content.Context;
import android.view.MotionEvent;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.things.AddItem;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Arrange's shelf (spec "Arrange: the Dock as a board"): the Dock entries the Add sheet offers,
 * as the same tiles, in the sheet while nothing on the board is selected. One catalogue: the
 * entries are the Add sheet's Dock section, and its doors (Extra keys, Custom) turn the shelf's
 * page as they turn the sheet's.
 */
public final class DockShelf {

    /** The group of an item that is a tile of the shelf's own top level; the rest are the doors' pages. */
    public static final String GROUP = "SHELF";

    private DockShelf() {}

    /**
     * The cells the shelf shows: {@code items} the Dock can place now, laid out as the Add sheet's
     * Dock section lays them out at {@code page} (null for the short list), with no search.
     */
    @NonNull
    public static List<DockTable.Cell> cells(@NonNull List<AddItem> items, @NonNull Predicate<AddItem> placeable,
                                             @Nullable String page, @NonNull String back) {
        boolean top = false;
        for (AddItem item : items) if (GROUP.equals(item.group)) top = true;
        List<AddItem> offered = new ArrayList<>(items.size());
        for (AddItem item : items) {
            if (top && (page == null) != GROUP.equals(item.group)) continue;
            if (placeable.test(item)) offered.add(item);
        }
        if (top && page == null) {
            List<DockTable.Cell> out = new ArrayList<>(offered.size());
            for (AddItem item : offered) out.add(DockTable.cellOf(item));
            return out;
        }
        return DockTable.quickCells(offered, "", page, back);
    }

    /**
     * The size line under a tile ({@code sizes}: columns, rows, most columns, most rows): "1 × 1 to
     * 4 × 2", or the size alone when the kind cannot grow. {@code size} formats columns and rows,
     * {@code range} the two sizes.
     */
    @NonNull
    public static String sizeWords(@NonNull int[] sizes, @NonNull String size, @NonNull String range) {
        String least = String.format(java.util.Locale.ROOT, size, sizes[4], sizes[5]);
        if (sizes[2] <= sizes[4] && sizes[3] <= sizes[5]) return least;
        return String.format(java.util.Locale.ROOT, range, least,
            String.format(java.util.Locale.ROOT, size, sizes[2], sizes[3]));
    }

    /**
     * The shelf's flow: tiles left to right in rows that wrap at {@code maxWidth}, {@code hGap}
     * between tiles and {@code vGap} between rows; a tile of width {@code -1} (a heading) takes a
     * row of its own, the whole width. Each tile's left and top go into {@code out}, two per tile;
     * returns the height of all rows.
     */
    public static int flow(@NonNull int[] widths, @NonNull int[] heights, int count, int maxWidth, int hGap,
                           int vGap, @NonNull int[] out) {
        int x = 0;
        int y = 0;
        int rowHeight = 0;
        for (int i = 0; i < count; i++) {
            boolean whole = widths[i] < 0;
            int width = whole ? maxWidth : widths[i];
            if (x > 0 && (whole || x + width > maxWidth)) {
                y += rowHeight + vGap;
                x = 0;
                rowHeight = 0;
            }
            out[2 * i] = x;
            out[2 * i + 1] = y;
            rowHeight = Math.max(rowHeight, heights[i]);
            x = whole ? maxWidth : x + width + hGap;
        }
        return count == 0 ? 0 : y + rowHeight;
    }

    /**
     * The shelf's frame: while a tile is carried onto the board, every event of that finger goes to
     * the carry, not the list (the card's scroll does not take it either).
     */
    static final class Frame extends FrameLayout {
        @Nullable private Consumer<MotionEvent> mCarry;

        Frame(@NonNull Context context) {
            super(context);
        }

        /** Hands the rest of this gesture to {@code sink}; the list's own touch is cancelled. */
        void forwardCarryTo(@NonNull Consumer<MotionEvent> sink) {
            mCarry = sink;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            MotionEvent cancel = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_CANCEL, 0f, 0f, 0);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            Consumer<MotionEvent> carry = mCarry;
            if (carry == null) return super.dispatchTouchEvent(event);
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) mCarry = null;
            carry.accept(event);
            return true;
        }
    }
}
