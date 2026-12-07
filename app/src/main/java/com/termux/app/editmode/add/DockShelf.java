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

    private DockShelf() {}

    /**
     * The cells the shelf shows: {@code items} the Dock can place now, laid out as the Add sheet's
     * Dock section lays them out at {@code page} (null for the short list), with no search.
     */
    @NonNull
    public static List<DockTable.Cell> cells(@NonNull List<AddItem> items, @NonNull Predicate<AddItem> placeable,
                                             @Nullable String page, @NonNull String back) {
        List<AddItem> offered = new ArrayList<>(items.size());
        for (AddItem item : items) if (placeable.test(item)) offered.add(item);
        return DockTable.quickCells(offered, "", page, back);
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
