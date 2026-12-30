package com.termux.app.assistant;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.shape.ShapeAppearanceModel;

import java.util.ArrayList;
import java.util.List;

/**
 * The answers to a question, joined to one control as the Settings' segments are: round at its ends, small corners
 * where two meet. All stand in one row where their words fit, as wide as each other or else as their words need;
 * only with large words does it go on in a second and a third.
 */
final class AssistantAnswerRow extends ViewGroup {

    private static final int GAP_DP = 2, OUTER_DP = 20, INNER_DP = 8;
    /** A button is seen {@link #TALL_DP} tall, and takes a finger this much over and under that. */
    private static final int TALL_DP = 40, REACH_DP = 4;
    /** The least room beside a button's words. */
    private static final int SIDE_DP = 8;

    private final int gap, reach;
    /** Of each button that shows: its width, and how many the row it is in holds. */
    private final List<Integer> widths = new ArrayList<>();
    private int perRow = 1;

    AssistantAnswerRow(@NonNull Context context) {
        super(context);
        gap = AssistantUi.dp(context, GAP_DP);
        reach = AssistantUi.dp(context, REACH_DP);
    }

    @Override
    public void onViewAdded(View child) {
        super.onViewAdded(child);
        int side = AssistantUi.dp(child, SIDE_DP);
        child.setPadding(side, child.getPaddingTop(), side, child.getPaddingBottom());
        if (!(child instanceof MaterialButton)) return;
        MaterialButton button = (MaterialButton) child;
        button.setMinHeight(AssistantUi.dp(child, TALL_DP) + 2 * reach);
        button.setMinimumHeight(AssistantUi.dp(child, TALL_DP) + 2 * reach);
        button.setInsetTop(reach);
        button.setInsetBottom(reach);
    }

    /** The buttons this question has: not each may be answered for the whole chat. */
    private List<View> shown() {
        List<View> shown = new ArrayList<>(getChildCount());
        for (int i = 0; i < getChildCount(); i++) if (getChildAt(i).getVisibility() != GONE) shown.add(getChildAt(i));
        return shown;
    }

    /** Whether rows of {@code count} hold the words, and how wide each button is then. */
    private boolean fits(List<View> shown, int width, int count) {
        widths.clear();
        int none = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        for (int from = 0; from < shown.size(); from += count) {
            int in = Math.min(count, shown.size() - from), room = width - (in - 1) * gap, widest = 0, all = 0;
            for (int i = from; i < from + in; i++) {
                shown.get(i).measure(none, none);
                widest = Math.max(widest, shown.get(i).getMeasuredWidth());
                all += shown.get(i).getMeasuredWidth();
            }
            if (all > room && count > 1) return false;
            for (int i = 0, left = room; i < in; i++) {
                int own = i == in - 1 ? left : widest <= room / in ? room / in : shown.get(from + i).getMeasuredWidth() + (room - all) / in;
                widths.add(own);
                left -= own;
            }
        }
        return true;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec), height = 0;
        List<View> shown = shown();
        perRow = Math.max(1, shown.size());
        while (!fits(shown, width, perRow)) perRow--;
        for (int i = 0; i < shown.size(); i++) {
            View child = shown.get(i);
            child.measure(MeasureSpec.makeMeasureSpec(widths.get(i), MeasureSpec.EXACTLY),
                getChildMeasureSpec(heightSpec, 0, child.getLayoutParams().height));
            if (i % perRow == 0) height += (i == 0 ? 0 : apart(child)) + child.getMeasuredHeight();
            round(child, i, shown.size());
        }
        setMeasuredDimension(width, height);
    }

    /** From one row's end to the next one's start: what is seen of them stands {@link #gap} apart. */
    private int apart(View child) {
        return child instanceof MaterialButton ? gap - 2 * reach : gap;
    }

    private void round(View child, int at, int count) {
        if (!(child instanceof MaterialButton)) return;
        boolean top = at < perRow, foot = at / perRow == (count - 1) / perRow;
        boolean left = at % perRow == 0, right = at % perRow == perRow - 1 || at == count - 1;
        float outer = AssistantUi.dp(child, OUTER_DP), inner = AssistantUi.dp(child, INNER_DP);
        ShapeAppearanceModel shape = ShapeAppearanceModel.builder()
            .setTopLeftCornerSize(top && left ? outer : inner).setTopRightCornerSize(top && right ? outer : inner)
            .setBottomLeftCornerSize(foot && left ? outer : inner).setBottomRightCornerSize(foot && right ? outer : inner).build();
        if (!shape.equals(((MaterialButton) child).getShapeAppearanceModel())) ((MaterialButton) child).setShapeAppearanceModel(shape);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int x = 0, y = 0;
        List<View> shown = shown();
        for (int i = 0; i < shown.size(); i++) {
            View child = shown.get(i);
            if (i > 0 && i % perRow == 0) {
                x = 0;
                y += child.getMeasuredHeight() + apart(child);
            }
            child.layout(x, y, x + child.getMeasuredWidth(), y + child.getMeasuredHeight());
            x += child.getMeasuredWidth() + gap;
        }
    }
}
