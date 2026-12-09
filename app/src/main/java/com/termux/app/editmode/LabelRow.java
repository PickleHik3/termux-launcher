package com.termux.app.editmode;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

/**
 * A card's label and its controls (a row of option chips): on one row, the label at the start and
 * the controls at the end, where both fit the card's width; the controls under the label, at the
 * card's full width, where they do not ({@link #fitsOneRow}). The choice is made in measure from
 * the two children's own widths, so a longer translation, a larger font or a narrower card falls
 * back by itself and nothing is requested again.
 */
public final class LabelRow extends ViewGroup {

    @NonNull private final View mLabel;
    @NonNull private final View mControls;
    private final int mGapPx;
    private final int mRowHeightPx;
    private final int mStackedTopPx;
    private final int mStackedGapPx;
    private boolean mOneRow;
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

    /** Gives the controls the width {@code natural} names on one row (see {@link Natural}). */
    public void setNatural(@androidx.annotation.Nullable Natural natural) {
        mNatural = natural;
        requestLayout();
    }

    /** Whether a label {@code labelPx} wide and controls {@code controlsPx} wide share a row of {@code widthPx}. */
    public static boolean fitsOneRow(int labelPx, int controlsPx, int gapPx, int widthPx) {
        return widthPx > 0 && (long) labelPx + gapPx + controlsPx <= widthPx;
    }

    /** Whether the controls stand on the label's row, as last measured. */
    public boolean oneRow() {
        return mOneRow;
    }

    @NonNull
    public View label() {
        return mLabel;
    }

    @NonNull
    public View controls() {
        return mControls;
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
        int width;
        int height;
        if (mOneRow) {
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
        if (!mOneRow) {
            int y = top + mStackedTopPx;
            mLabel.layout(left, y, right, y + mLabel.getMeasuredHeight());
            y += mLabel.getMeasuredHeight() + mStackedGapPx;
            mControls.layout(left, y, right, y + mControls.getMeasuredHeight());
            return;
        }
        int height = b - t - top - getPaddingBottom();
        int labelTop = top + (height - mLabel.getMeasuredHeight()) / 2;
        int controlsTop = top + (height - mControls.getMeasuredHeight()) / 2;
        int labelWidth = mLabel.getMeasuredWidth();
        int controlsWidth = mControls.getMeasuredWidth();
        if (rtl) {
            mControls.layout(left, controlsTop, left + controlsWidth, controlsTop + mControls.getMeasuredHeight());
            mLabel.layout(right - labelWidth, labelTop, right, labelTop + mLabel.getMeasuredHeight());
        } else {
            mLabel.layout(left, labelTop, left + labelWidth, labelTop + mLabel.getMeasuredHeight());
            mControls.layout(right - controlsWidth, controlsTop, right, controlsTop + mControls.getMeasuredHeight());
        }
    }
}
