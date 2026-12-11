package com.termux.app.editmode;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

/**
 * A card's label and its controls (a row of option chips): on one row, the label at the start and
 * the controls at the end, where both fit the card's width ({@link #fitsOneRow}). Where they do
 * not, a row with a {@link ChoiceMenu} shows that in the chips' place, still on the label's row
 * (every row one line, decided 2026-12-11); one without stands the controls under the label at the
 * card's full width. The choice is made in measure from the children's own widths, so a longer
 * translation, a larger font or a narrower card falls back by itself and nothing is requested
 * again: the one not shown is laid out empty, so it neither draws nor takes a touch.
 */
public final class LabelRow extends ViewGroup {

    @NonNull private final View mLabel;
    @NonNull private final View mControls;
    private final int mGapPx;
    private final int mRowHeightPx;
    private final int mStackedTopPx;
    private final int mStackedGapPx;
    private boolean mOneRow;
    /** The menu standing in for the controls where they do not fit, or null. */
    @androidx.annotation.Nullable private View mMenu;
    /** Whether the menu stands on the row in the controls' place, as last measured. */
    private boolean mFolded;
    @androidx.annotation.Nullable private Natural mNatural;

    /**
     * The width controls want on the label's row, for controls that have none of their own: a
     * segment's chips share whatever width they are given, so measured freely they shrink to their
     * text. Given one, the controls get exactly that width on one row.
     */
    public interface Natural {
        int widthPx();
    }

    /**
     * @param gapPx        the least air between the label and the controls on one row
     * @param rowHeightPx  the least height of the one row (a touch target)
     * @param stackedTopPx the air above the label when the controls stand under it
     * @param stackedGapPx the air between the label and the controls under it
     */
    public LabelRow(@NonNull Context context, @NonNull View label, @NonNull View controls, int gapPx,
                    int rowHeightPx, int stackedTopPx, int stackedGapPx) {
        super(context);
        mLabel = label;
        mControls = controls;
        mGapPx = gapPx;
        mRowHeightPx = rowHeightPx;
        mStackedTopPx = stackedTopPx;
        mStackedGapPx = stackedGapPx;
        addView(label, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        addView(controls, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
    }

    /**
     * Gives the row {@code menu} to show on the label's row where the controls do not fit there,
     * in place of standing them under the label.
     */
    /** The row's label. */
    @NonNull
    public View label() {
        return mLabel;
    }

    public void setMenu(@NonNull View menu) {
        if (mMenu != null) removeView(mMenu);
        mMenu = menu;
        addView(menu, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        requestLayout();
    }

    /** Whether the menu stands in the controls' place, as last measured. */
    public boolean folded() {
        return mFolded;
    }

    /** Gives the controls the width {@code natural} names on one row (see {@link Natural}). */
    public void setNatural(@androidx.annotation.Nullable Natural natural) {
        mNatural = natural;
        requestLayout();
    }

    /**
     * The width a segment wants beside its label: every chip as wide as the widest chip's text at
     * {@code textPx} with {@code sidePx} on each side (at least {@code leastChipPx}), so the chips
     * stay equal and none shrinks its words. Wider than the room beside the label, the segment goes
     * under it and its chips share the full width by their words' widths. {@code paint} is the caller's, kept so a measure makes none.
     */
    public static int segmentNaturalPx(@NonNull ViewGroup segment, @NonNull android.graphics.Paint paint,
                                       float textPx, int sidePx, int leastChipPx) {
        float widest = 0f;
        int chips = 0;
        int margins = 0;
        paint.setTextSize(textPx);
        for (int i = 0; i < segment.getChildCount(); i++) {
            View child = segment.getChildAt(i);
            if (!(child instanceof android.widget.TextView) || child.getVisibility() == View.GONE) continue;
            android.widget.TextView chip = (android.widget.TextView) child;
            paint.setTypeface(chip.getTypeface());
            widest = Math.max(widest, paint.measureText(String.valueOf(chip.getText())));
            chips++;
            if (chip.getLayoutParams() instanceof MarginLayoutParams) {
                MarginLayoutParams params = (MarginLayoutParams) chip.getLayoutParams();
                margins += params.leftMargin + params.rightMargin;
            }
        }
        int each = Math.max(leastChipPx, (int) Math.ceil(widest) + 2 * sidePx);
        return chips * each + margins;
    }

    /** Whether a label {@code labelPx} wide and controls {@code controlsPx} wide share a row of {@code widthPx}. */
    public static boolean fitsOneRow(int labelPx, int controlsPx, int gapPx, int widthPx) {
        return widthPx > 0 && (long) labelPx + gapPx + controlsPx <= widthPx;
    }

    /**
     * How a segment's chips share their width: equally on the label's row (each as wide as the
     * widest, which {@link #segmentNaturalPx} gave room for), and under the label by their words'
     * widths, so a long word keeps its size beside short ones. Only weights change, read by the
     * segment's own measure that follows, so nothing is requested again.
     */
    private void shareBy(boolean words) {
        if (!(mControls instanceof android.widget.LinearLayout)) return;
        android.widget.LinearLayout segment = (android.widget.LinearLayout) mControls;
        for (int i = 0; i < segment.getChildCount(); i++) {
            View child = segment.getChildAt(i);
            if (!(child instanceof android.widget.TextView)
                || !(child.getLayoutParams() instanceof android.widget.LinearLayout.LayoutParams)) continue;
            android.widget.LinearLayout.LayoutParams params = (android.widget.LinearLayout.LayoutParams) child.getLayoutParams();
            if (params.width != 0 || params.weight <= 0f) continue;
            android.widget.TextView chip = (android.widget.TextView) child;
            params.weight = words
                ? Math.max(1f, chip.getPaint().measureText(String.valueOf(chip.getText()))
                    + chip.getPaddingLeft() + chip.getPaddingRight())
                : 1f;
        }
    }

    /** Whether the controls stand on the label's row, as last measured. */
    public boolean oneRow() {
        return mOneRow;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        mLabel.measure(free, free);
        mControls.measure(free, free);
        int controlsWidth = mNatural != null ? mNatural.widthPx() : mControls.getMeasuredWidth();
        boolean bounded = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED;
        int inner = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        mOneRow = !bounded || fitsOneRow(mLabel.getMeasuredWidth(), controlsWidth, mGapPx, inner);
        mFolded = !mOneRow && mMenu != null;
        int width;
        int height;
        if (mNatural != null) shareBy(!mOneRow && !mFolded);
        if (mMenu != null) mMenu.measure(free, free);
        if (mFolded) {
            // The menu keeps its words in the room the label leaves, and at least half the row; the
            // label takes the rest, two lines at most.
            int menuRoom = Math.max(inner / 2, inner - mGapPx - mLabel.getMeasuredWidth());
            int menuWidth = Math.max(0, Math.min(mMenu.getMeasuredWidth(), menuRoom));
            mMenu.measure(MeasureSpec.makeMeasureSpec(menuWidth, MeasureSpec.EXACTLY), free);
            mLabel.measure(MeasureSpec.makeMeasureSpec(Math.max(0, inner - mGapPx - menuWidth),
                MeasureSpec.AT_MOST), free);
            width = inner;
            height = Math.max(mRowHeightPx, Math.max(mLabel.getMeasuredHeight(), mMenu.getMeasuredHeight()));
        } else if (mOneRow) {
            if (mNatural != null) {
                mControls.measure(MeasureSpec.makeMeasureSpec(controlsWidth, MeasureSpec.EXACTLY), free);
            }
            width = bounded ? inner : mLabel.getMeasuredWidth() + mGapPx + controlsWidth;
            height = Math.max(mRowHeightPx, Math.max(mLabel.getMeasuredHeight(), mControls.getMeasuredHeight()));
        } else {
            int exact = MeasureSpec.makeMeasureSpec(Math.max(0, inner), MeasureSpec.EXACTLY);
            mLabel.measure(exact, free);
            mControls.measure(exact, free);
            width = inner;
            height = mStackedTopPx + mLabel.getMeasuredHeight() + mStackedGapPx + mControls.getMeasuredHeight();
        }
        setMeasuredDimension(resolveSize(width + getPaddingLeft() + getPaddingRight(), widthSpec),
            resolveSize(height + getPaddingTop() + getPaddingBottom(), heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int left = getPaddingLeft();
        int right = r - l - getPaddingRight();
        int top = getPaddingTop();
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        View shown = mFolded ? mMenu : mControls;
        // The one not shown is laid out empty: it draws nothing and no touch lands on it.
        View hidden = mFolded ? mControls : mMenu;
        if (hidden != null) hidden.layout(0, 0, 0, 0);
        if (!mOneRow && !mFolded) {
            int y = top + mStackedTopPx;
            mLabel.layout(left, y, right, y + mLabel.getMeasuredHeight());
            y += mLabel.getMeasuredHeight() + mStackedGapPx;
            mControls.layout(left, y, right, y + mControls.getMeasuredHeight());
            return;
        }
        int height = b - t - top - getPaddingBottom();
        int labelTop = top + (height - mLabel.getMeasuredHeight()) / 2;
        int controlsTop = top + (height - shown.getMeasuredHeight()) / 2;
        int labelWidth = mLabel.getMeasuredWidth();
        int controlsWidth = shown.getMeasuredWidth();
        if (rtl) {
            shown.layout(left, controlsTop, left + controlsWidth, controlsTop + shown.getMeasuredHeight());
            mLabel.layout(right - labelWidth, labelTop, right, labelTop + mLabel.getMeasuredHeight());
        } else {
            mLabel.layout(left, labelTop, left + labelWidth, labelTop + mLabel.getMeasuredHeight());
            shown.layout(right - controlsWidth, controlsTop, right, controlsTop + shown.getMeasuredHeight());
        }
    }
}
