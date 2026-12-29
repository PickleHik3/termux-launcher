package com.termux.app.assistant;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Buttons side by side, all as wide, as many to a row as their words fit: all of them on a wide
 * page, else the last under the others, else each on its own row.
 */
final class AssistantAnswerRow extends ViewGroup {

    private static final int GAP_DP = 8;
    /** The least room beside a button's words. A button is wider than that; it counts where large words must fit. */
    private static final int SIDE_DP = 8;

    private final int gap;
    private int first;
    /** The last of three has a row of its own under the other two, whatever the room. */
    private boolean lastApart;

    AssistantAnswerRow(@NonNull Context context) {
        super(context);
        gap = AssistantUi.dp(context, GAP_DP);
    }

    @Override
    public void onViewAdded(View child) {
        super.onViewAdded(child);
        int side = AssistantUi.dp(child, SIDE_DP);
        child.setPadding(side, child.getPaddingTop(), side, child.getPaddingBottom());
    }

    /** The buttons this question has: not each may be answered for the whole chat. */
    private List<View> shown() {
        List<View> shown = new ArrayList<>(getChildCount());
        for (int i = 0; i < getChildCount(); i++) if (getChildAt(i).getVisibility() != GONE) shown.add(getChildAt(i));
        return shown;
    }

    void setLastApart(boolean apart) {
        if (lastApart == apart) return;
        lastApart = apart;
        requestLayout();
    }

    /** Buttons in the first row, by the widest of them. */
    private int inFirstRow(List<View> shown, int width) {
        int none = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        for (int count = lastApart ? Math.min(2, shown.size()) : shown.size(); count > 1; count--) {
            boolean fits = true;
            for (int i = 0; i < count && fits; i++) {
                shown.get(i).measure(none, none);
                fits = shown.get(i).getMeasuredWidth() <= widthOf(width, count);
            }
            if (fits) return count;
        }
        return 1;
    }

    private int widthOf(int width, int count) {
        return (width - (count - 1) * gap) / count;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec), height = 0;
        List<View> shown = shown();
        first = inFirstRow(shown, width);
        for (int i = 0; i < shown.size(); i++) {
            View child = shown.get(i);
            child.measure(MeasureSpec.makeMeasureSpec(i < first ? widthOf(width, first) : width, MeasureSpec.EXACTLY),
                getChildMeasureSpec(heightSpec, 0, child.getLayoutParams().height));
            if (i == 0 || i >= first) height += (i == 0 ? 0 : gap) + child.getMeasuredHeight();
        }
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int x = 0, y = 0;
        List<View> shown = shown();
        for (int i = 0; i < shown.size(); i++) {
            View child = shown.get(i);
            if (i >= first) x = 0;
            child.layout(x, y, x + child.getMeasuredWidth(), y + child.getMeasuredHeight());
            x += child.getMeasuredWidth() + gap;
            if (i >= first - 1) y += child.getMeasuredHeight() + gap;
        }
    }
}
