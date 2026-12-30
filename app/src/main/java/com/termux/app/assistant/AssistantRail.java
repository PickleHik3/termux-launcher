package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

/**
 * Lines of words under each other on a thin line, each with a circle on it and none with a box: the steps an
 * answer took, and what an empty chat offers. Both stand at the same place across the page.
 */
class AssistantRail extends LinearLayout {

    /** An answer's text stands this far in from the thread's edge, dp. */
    static final int TEXT_INSET_DP = 8;
    /** Where the thin line is, its width and the room after it, dp. */
    static final int RULE_START_DP = TEXT_INSET_DP + 5, RULE_DP = 2, AFTER_RULE_DP = 12;
    /** How far in that puts a row whose words have {@link #TEXT_INSET_DP} of their own, dp. */
    static final int ROW_INSET_DP = RULE_START_DP + RULE_DP + AFTER_RULE_DP - TEXT_INSET_DP;
    /** Where the words of every such line begin, whether a circle or an icon stands before them, dp. */
    static final int WORDS_DP = ROW_INSET_DP + TEXT_INSET_DP;
    /** The icon of a line that stands alone, and where it begins: its edge under the words', or its middle over the thin line, dp. */
    static final int ICON_DP = 16, ICON_START_DP = TEXT_INSET_DP - 1, ICON_ON_RULE_DP = RULE_START_DP + (RULE_DP - ICON_DP) / 2;
    private static final float MARK_DP = 3.5f;

    private final Paint rule = new Paint();
    private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean marks;
    private boolean ruled;

    AssistantRail(@NonNull Context context) {
        super(context);
        setOrientation(VERTICAL);
        setWillNotDraw(false);
    }

    /** With the circles and the thin line itself, or without. */
    final void dress(boolean marks, boolean ruled, @NonNull AssistantUi.Palette p) {
        this.marks = marks;
        this.ruled = ruled;
        rule.setColor(ruleColor(p));
        mark.setColor(p.onSurfaceVariant);
        setPaddingRelative(marks ? AssistantUi.dp(getContext(), ROW_INSET_DP) : 0, 0, 0, 0);
        invalidate();
    }

    /** How far down in {@code row} its circle is: the middle, where a row is one line. */
    float markIn(@NonNull View row) {
        return row.getHeight() / 2f;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (!marks) return;
        if (ruled) drawRule(canvas, rule, this, 0, getWidth(), 0, getHeight());
        float in = AssistantUi.dp(getContext(), RULE_START_DP) + AssistantUi.dp(getContext(), RULE_DP) / 2f;
        float x = isRtl(this) ? getWidth() - in : in, r = MARK_DP * getResources().getDisplayMetrics().density;
        for (int i = 0; i < getChildCount(); i++) {
            View row = getChildAt(i);
            if (row.getVisibility() == GONE) continue;
            canvas.drawCircle(x, row.getTop() + markIn(row), r, mark);
        }
    }

    static boolean isRtl(@NonNull View view) {
        return view.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    /** The words' own colour, fainter: an outline's is lost on light glass. */
    static int ruleColor(@NonNull AssistantUi.Palette p) {
        return ColorUtils.setAlphaComponent(p.onSurfaceVariant, 0x59);
    }

    /** The thin line alone, in {@code in}'s width from {@code left} to {@code right}. */
    static void drawRule(@NonNull Canvas canvas, @NonNull Paint paint, @NonNull View in,
                         int left, int right, int top, int bottom) {
        int start = AssistantUi.dp(in.getContext(), RULE_START_DP), wide = AssistantUi.dp(in.getContext(), RULE_DP);
        int x = isRtl(in) ? right - start - wide : left + start;
        canvas.drawRect(x, top, x + wide, bottom, paint);
    }
}
