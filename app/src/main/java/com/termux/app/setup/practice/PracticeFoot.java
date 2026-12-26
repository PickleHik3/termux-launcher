package com.termux.app.setup.practice;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

/**
 * The practice card's last row: how far along it is at the start, its buttons at the end. Where long
 * words or large text leave no room for all of it, the count takes a line of its own above the
 * buttons, and then each button does, so nothing is squeezed.
 */
final class PracticeFoot extends ViewGroup {

    /** The air over a count on its own line, so it is not read as one more line of the words above. */
    private static final float APART_DP = 6f;

    private final int mApart;
    /** The first child stands on a line of its own. */
    private boolean mCountApart;
    /** Every button stands on a line of its own. */
    private boolean mStacked;

    PracticeFoot(@NonNull Context context) {
        super(context);
        mApart = Math.round(APART_DP * context.getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int room = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        int count = 0, buttons = 0, tallest = 0, stack = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            LayoutParams params = child.getLayoutParams();
            child.measure(getChildMeasureSpec(MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST), 0, params.width),
                getChildMeasureSpec(MeasureSpec.UNSPECIFIED, 0, params.height));
            if (i == 0) {
                count = child.getMeasuredWidth();
                continue;
            }
            buttons += child.getMeasuredWidth();
            tallest = Math.max(tallest, child.getMeasuredHeight());
            stack += child.getMeasuredHeight();
        }
        mStacked = buttons > room;
        mCountApart = count > 0 && count + buttons > room;
        int first = count == 0 ? 0 : getChildAt(0).getMeasuredHeight();
        int rest = mStacked ? stack : tallest;
        setMeasuredDimension(MeasureSpec.getSize(widthSpec),
            getPaddingTop() + getPaddingBottom() + (mCountApart ? mApart + first + rest : Math.max(first, rest)));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int start = getPaddingLeft(), end = r - l - getPaddingRight();
        int top = getPaddingTop(), bottom = b - t - getPaddingBottom();
        View count = getChildAt(0);
        if (count != null && count.getVisibility() != GONE) {
            int height = count.getMeasuredHeight();
            if (mCountApart) top += mApart;
            put(count, Gravity.START, start, end, mCountApart ? top : top + (bottom - top - height) / 2);
            if (mCountApart) top += height;
        }
        int after = 0;
        for (int i = getChildCount() - 1; i > 0; i--) {
            View button = getChildAt(i);
            if (button.getVisibility() == GONE) continue;
            int height = button.getMeasuredHeight();
            if (mStacked) {
                bottom -= height;
                put(button, Gravity.END, start, end, bottom);
                continue;
            }
            boolean mirrored = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            put(button, Gravity.END, mirrored ? start + after : start, mirrored ? end : end - after,
                top + (bottom - top - height) / 2);
            after += button.getMeasuredWidth();
        }
    }

    private void put(@NonNull View child, int side, int start, int end, int top) {
        int width = child.getMeasuredWidth();
        boolean left = (side == Gravity.START) == (getLayoutDirection() != LAYOUT_DIRECTION_RTL);
        int x = left ? start : end - width;
        child.layout(x, top, x + width, top + child.getMeasuredHeight());
    }

    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }
}
