package com.termux.app.assistant;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

/**
 * Buttons side by side, all as wide, as many to a row as their words fit: all of them on a wide
 * page, else the last under the others, else each on its own row.
 */
final class AssistantAnswerRow extends ViewGroup {

    private static final int GAP_DP = 8;
    /** The least room beside a button's words: large ones take this before the buttons stand under each other. */
    private static final int SIDE_DP = 8;

    private final int gap;
    private final int side;
    private int first;

    AssistantAnswerRow(@NonNull Context context) {
        super(context);
        gap = AssistantUi.dp(context, GAP_DP);
        side = AssistantUi.dp(context, SIDE_DP);
    }

    /** Buttons in the first row, by the widest of them. */
    private int inFirstRow(int width) {
        for (int count = getChildCount(); count > 1; count--) {
            boolean fits = true;
            for (int i = 0; i < count && fits; i++) fits = wordsOf(getChildAt(i)) + 2 * side <= widthOf(width, count);
            if (fits) return count;
        }
        return 1;
    }

    /** How wide a button is without the room beside its words. */
    private static int wordsOf(View button) {
        int none = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        button.measure(none, none);
        return button.getMeasuredWidth() - button.getPaddingLeft() - button.getPaddingRight();
    }

    private int widthOf(int width, int count) {
        return (width - (count - 1) * gap) / count;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec), height = 0;
        first = inFirstRow(width);
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            child.measure(MeasureSpec.makeMeasureSpec(i < first ? widthOf(width, first) : width, MeasureSpec.EXACTLY),
                getChildMeasureSpec(heightSpec, 0, child.getLayoutParams().height));
            if (i == 0 || i >= first) height += (i == 0 ? 0 : gap) + child.getMeasuredHeight();
        }
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int x = 0, y = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (i >= first) x = 0;
            child.layout(x, y, x + child.getMeasuredWidth(), y + child.getMeasuredHeight());
            x += child.getMeasuredWidth() + gap;
            if (i >= first - 1) y += child.getMeasuredHeight() + gap;
        }
    }
}
