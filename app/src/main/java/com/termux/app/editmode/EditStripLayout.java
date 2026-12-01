package com.termux.app.editmode;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Edit mode's strip row: the cards' chips, then the Undo, Revert and Done glyph buttons, stood as
 * {@link EditStripChips#flow} says: every chip whole, the first line ending before the chip named
 * in {@link #bind}, the buttons at the end of the last line (or on one of their own). Children
 * are the chips in order, then the buttons named in {@link #bind}.
 */
final class EditStripLayout extends ViewGroup {

    @Nullable private View mBreakBefore;
    @NonNull private final List<View> mButtons = new ArrayList<>();
    @NonNull private final List<View> mChips = new ArrayList<>();
    @Nullable private EditStripChips.Flow mFlow;
    @NonNull private int[] mLineTop = new int[0];
    @NonNull private int[] mLineHeight = new int[0];

    EditStripLayout(@NonNull Context context) {
        super(context);
    }

    /**
     * Undo/Revert/Done in order, and the chip that starts the second line; every other child is a
     * chip.
     */
    void bind(@NonNull List<View> buttons, @Nullable View breakBefore) {
        mButtons.clear();
        mButtons.addAll(buttons);
        mBreakBefore = breakBefore;
    }

    private boolean isChip(@NonNull View child) {
        return !mButtons.contains(child);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
            ? Integer.MAX_VALUE / 4 : MeasureSpec.getSize(widthMeasureSpec);
        int inner = Math.max(0, width - getPaddingLeft() - getPaddingRight());
        int loose = MeasureSpec.makeMeasureSpec(inner, MeasureSpec.AT_MOST);
        int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        mChips.clear();
        List<Integer> chipWidths = new ArrayList<>();
        int breakIndex = -1;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE || !isChip(child)) continue;
            child.measure(loose, free);
            if (child == mBreakBefore) breakIndex = mChips.size();
            mChips.add(child);
            chipWidths.add(child.getMeasuredWidth());
        }
        int buttons = 0;
        for (View button : mButtons) {
            if (button.getVisibility() == GONE) continue;
            button.measure(free, free);
            buttons += button.getMeasuredWidth();
        }
        int[] chips = new int[chipWidths.size()];
        for (int i = 0; i < chips.length; i++) chips[i] = chipWidths.get(i);
        EditStripChips.Flow flow = EditStripChips.flow(inner, chips, buttons, breakIndex);
        mFlow = flow;
        // Each chip at the width the flow gives it (only a chip wider than the row is narrowed).
        for (int i = 0; i < mChips.size(); i++) {
            View chip = mChips.get(i);
            if (chip.getMeasuredWidth() != flow.chipWidth[i]) {
                chip.measure(MeasureSpec.makeMeasureSpec(flow.chipWidth[i], MeasureSpec.EXACTLY), free);
            }
        }
        int lines = flow.lines();
        mLineHeight = new int[lines];
        mLineTop = new int[lines];
        for (int i = 0; i < mChips.size(); i++) {
            int line = flow.chipLine[i];
            mLineHeight[line] = Math.max(mLineHeight[line], mChips.get(i).getMeasuredHeight());
        }
        int last = flow.actionsLine;
        for (View button : mButtons) {
            if (button.getVisibility() == GONE) continue;
            mLineHeight[last] = Math.max(mLineHeight[last], button.getMeasuredHeight());
        }
        int height = getPaddingTop();
        for (int line = 0; line < lines; line++) {
            mLineTop[line] = height;
            height += mLineHeight[line];
        }
        height += getPaddingBottom();
        setMeasuredDimension(resolveSize(width == Integer.MAX_VALUE / 4 ? getPaddingLeft()
                + getPaddingRight() + buttons : width,
                widthMeasureSpec),
            resolveSize(Math.max(height, getSuggestedMinimumHeight()), heightMeasureSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        EditStripChips.Flow flow = mFlow;
        if (flow == null) return;
        int start = getPaddingLeft();
        int end = r - l - getPaddingRight();
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < mChips.size() && i < flow.chipX.length; i++) {
            place(mChips.get(i), start + flow.chipX[i], flow.chipLine[i], rtl);
        }
        int last = flow.actionsLine;
        // The buttons stand at the line's end, Done last.
        int x = end;
        for (int i = mButtons.size() - 1; i >= 0; i--) {
            View button = mButtons.get(i);
            if (button.getVisibility() == GONE) continue;
            x -= button.getMeasuredWidth();
            place(button, x, last, rtl);
        }
    }

    /** Lays {@code child} out at {@code x}, centred on {@code line}; mirrored right to left. */
    private void place(@NonNull View child, int x, int line, boolean rtl) {
        int w = child.getMeasuredWidth();
        int h = child.getMeasuredHeight();
        int left = rtl ? getWidth() - x - w : x;
        int top = mLineTop[line] + (mLineHeight[line] - h) / 2;
        child.layout(left, top, left + w, top + h);
    }
}
