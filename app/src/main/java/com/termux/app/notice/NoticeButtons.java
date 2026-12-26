package com.termux.app.notice;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A card's buttons on one line, at its end. Where they do not fit (a long translation, large text, a
 * narrow phone) the last ones take the next line, at its end too, so every button keeps its whole name.
 */
public final class NoticeButtons extends ViewGroup {

    private boolean mFirstApart;

    public NoticeButtons(@NonNull Context context) {
        this(context, null);
    }

    public NoticeButtons(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    /** Whether the first button stands at the start of its line, apart from the others beside it. */
    public void setFirstApart(boolean apart) {
        if (mFirstApart == apart) return;
        mFirstApart = apart;
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = 0;
        for (int i = 0; i < getChildCount(); i++) {
            if (getChildAt(i).getVisibility() != GONE) {
                measureChildWithMargins(getChildAt(i), widthMeasureSpec, 0, heightMeasureSpec, 0);
            }
        }
        for (int from = 0; from < getChildCount(); from = lineEnd(from, width)) {
            height += lineHeight(from, lineEnd(from, width));
        }
        setMeasuredDimension(width, resolveSize(height, heightMeasureSpec));
    }

    /** Where the line starting at child {@code from} ends: before the first child it has no room for. */
    private int lineEnd(int from, int width) {
        int used = 0;
        for (int i = from; i < getChildCount(); i++) {
            int wide = outerWidth(getChildAt(i));
            if (used > 0 && used + wide > width) return i;
            used += wide;
        }
        return getChildCount();
    }

    private int lineHeight(int from, int to) {
        int height = 0;
        for (int i = from; i < to; i++) {
            if (getChildAt(i).getVisibility() != GONE) height = Math.max(height, getChildAt(i).getMeasuredHeight());
        }
        return height;
    }

    /** What {@code child} takes of a line: its width and margins, or nothing while it is gone. */
    private static int outerWidth(@NonNull View child) {
        if (child.getVisibility() == GONE) return 0;
        MarginLayoutParams params = (MarginLayoutParams) child.getLayoutParams();
        return params.getMarginStart() + child.getMeasuredWidth() + params.getMarginEnd();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        int top = 0;
        for (int from = 0, to; from < getChildCount(); from = to) {
            to = lineEnd(from, width);
            int height = lineHeight(from, to);
            int end = width;
            for (int i = to - 1; i >= from; i--) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                MarginLayoutParams params = (MarginLayoutParams) child.getLayoutParams();
                boolean apart = mFirstApart && i == 0 && end < width;
                int start = apart ? params.getMarginStart() : end - params.getMarginEnd() - child.getMeasuredWidth();
                int left = getLayoutDirection() == LAYOUT_DIRECTION_RTL
                    ? width - start - child.getMeasuredWidth() : start;
                int childTop = top + (height - child.getMeasuredHeight()) / 2;
                child.layout(left, childTop, left + child.getMeasuredWidth(), childTop + child.getMeasuredHeight());
                end = start - params.getMarginStart();
            }
            top += height;
        }
    }

    @Override
    public LayoutParams generateLayoutParams(AttributeSet attrs) {
        return new MarginLayoutParams(getContext(), attrs);
    }

    @Override
    protected LayoutParams generateLayoutParams(LayoutParams params) {
        return new MarginLayoutParams(params);
    }

    @Override
    protected boolean checkLayoutParams(LayoutParams params) {
        return params instanceof MarginLayoutParams;
    }
}
