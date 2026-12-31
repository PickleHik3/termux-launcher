package com.termux.app.assistant;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;

/** The row over the field, which scrolls. Where not all of it fits, the folder's path is cut first: the model at its end stays in sight. */
final class AssistantChipRow extends LinearLayout {
    /** What is left of the folder: its icon and the end of the path, dp. */
    private static final int LEAST_DP = 104;

    private final View folder;
    private int most = Integer.MAX_VALUE;

    AssistantChipRow(@NonNull Context context, @NonNull View folder) {
        super(context);
        this.folder = folder;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        // What scrolls it asks how wide it would be, and says how wide it is itself. A second time it gives it all of that.
        boolean asks = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED;
        if (asks) most = Integer.MAX_VALUE;
        super.onMeasure(widthSpec, heightSpec);
        int room = MeasureSpec.getSize(widthSpec), wide = folder.getMeasuredWidth();
        if (!asks || room == 0 || folder.getVisibility() == GONE || getMeasuredWidth() <= room) return;
        most = Math.min(wide, Math.max(AssistantUi.dp(getContext(), LEAST_DP), wide - (getMeasuredWidth() - room)));
        if (most < wide) super.onMeasure(widthSpec, heightSpec);
    }

    @Override
    protected void measureChildWithMargins(View child, int widthSpec, int widthUsed, int heightSpec, int heightUsed) {
        if (child != folder || most == Integer.MAX_VALUE) {
            super.measureChildWithMargins(child, widthSpec, widthUsed, heightSpec, heightUsed);
            return;
        }
        MarginLayoutParams at = (MarginLayoutParams) child.getLayoutParams();
        child.measure(MeasureSpec.makeMeasureSpec(most, MeasureSpec.AT_MOST), ViewGroup.getChildMeasureSpec(heightSpec,
            getPaddingTop() + getPaddingBottom() + at.topMargin + at.bottomMargin + heightUsed, at.height));
    }
}
