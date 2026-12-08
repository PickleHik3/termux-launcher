package com.termux.app.editmode;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

/**
 * Arrange's meter line: the meter's words at the start and the two steppers at the end. When the
 * words and the steppers do not fit one line, measured here, the steppers go to a line of their own
 * (and the two to a line each when even those do not fit), so the count is never cut and no
 * touch target shrinks. Children: the meter, the Cells group, the Rows group.
 */
@SuppressLint("ViewConstructor")
final class BoardLine extends ViewGroup {

    @NonNull private final View mMeter;
    @NonNull private final View mCells;
    @NonNull private final View mRows;
    private final int mGap;
    /** Each line is at least this tall (a target), so the count has the same room above it alone on its line as beside the steppers. */
    private final int mLeast;

    /** The line each child stands on after a measure: the meter's, the Cells group's, the Rows group's. */
    private final int[] mLine = new int[3];

    BoardLine(@NonNull Context context, @NonNull View meter, @NonNull View cells, @NonNull View rows, int gap, int least) {
        super(context);
        mMeter = meter;
        mCells = cells;
        mRows = rows;
        mGap = gap;
        mLeast = least;
        addView(meter);
        addView(cells);
        addView(rows);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        int open = MeasureSpec.makeMeasureSpec(Math.max(0, width), MeasureSpec.AT_MOST);
        int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        mMeter.measure(open, free);
        mCells.measure(open, free);
        mRows.measure(open, free);
        int meter = mMeter.getMeasuredWidth();
        int cells = mCells.getMeasuredWidth();
        int rows = mRows.getMeasuredWidth();
        mLine[0] = 0;
        if (meter + mGap + cells + mGap + rows <= width) {
            mLine[1] = 0;
            mLine[2] = 0;
        } else if (cells + mGap + rows <= width) {
            mLine[1] = 1;
            mLine[2] = 1;
        } else {
            mLine[1] = 1;
            mLine[2] = 2;
        }
        int height = 0;
        for (int line = 0; line <= mLine[2]; line++) height += lineHeight(line);
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), height + getPaddingTop() + getPaddingBottom());
    }

    private int lineHeight(int line) {
        int height = mLeast;
        if (mLine[0] == line) height = Math.max(height, mMeter.getMeasuredHeight());
        if (mLine[1] == line) height = Math.max(height, mCells.getMeasuredHeight());
        if (mLine[2] == line) height = Math.max(height, mRows.getMeasuredHeight());
        return height;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int start = getPaddingLeft();
        int end = r - l - getPaddingRight();
        int top = getPaddingTop();
        for (int line = 0; line <= mLine[2]; line++) {
            int height = lineHeight(line);
            if (mLine[0] == line) place(mMeter, start, top, height);
            // The steppers end the line; the Cells group before the Rows group.
            int right = end;
            if (mLine[2] == line) {
                right -= mRows.getMeasuredWidth();
                place(mRows, right, top, height);
                right -= mGap;
            }
            if (mLine[1] == line) place(mCells, right - mCells.getMeasuredWidth(), top, height);
            top += height;
        }
    }

    private static void place(@NonNull View child, int left, int top, int lineHeight) {
        int y = top + (lineHeight - child.getMeasuredHeight()) / 2;
        child.layout(left, y, left + child.getMeasuredWidth(), y + child.getMeasuredHeight());
    }
}
