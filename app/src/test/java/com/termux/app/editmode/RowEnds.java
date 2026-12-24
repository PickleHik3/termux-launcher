package com.termux.app.editmode;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import java.util.List;

/** Where the rows of an edit mode card end: a row of chips or dots has no air after its last one. */
public final class RowEnds {

    private RowEnds() { }

    /** Counts the rows of chips shown under {@code view}; {@code early} gets those that end before their row. */
    public static int under(@NonNull View view, @NonNull String where, @NonNull List<String> early) {
        if (!(view instanceof ViewGroup) || view.getVisibility() != View.VISIBLE) return 0;
        ViewGroup group = (ViewGroup) view;
        int rows = 0;
        for (int i = 0; i < group.getChildCount(); i++) {
            View controls = group.getChildAt(i);
            rows += under(controls, where, early);
            // A label, then its chips; a row that scrolls sideways or is folded into its menu has no end to line up.
            if (i != 1 || !(group.getChildAt(0) instanceof TextView) || !(controls instanceof LinearLayout)
                || controls.getWidth() == 0 || ((ViewGroup) controls).getChildCount() < 2) continue;
            View last = ((ViewGroup) controls).getChildAt(((ViewGroup) controls).getChildCount() - 1);
            if (!(last instanceof TextView) || !last.isClickable()) continue;
            rows++;
            // What is seen: a dot is drawn smaller than the touch target it stands in.
            Rect inside = new Rect();
            if (last.getBackground() != null) last.getBackground().getPadding(inside);
            int air = group.getWidth() - group.getPaddingRight() - controls.getLeft() - last.getRight() + inside.right;
            if (air != 0) {
                early.add(where + " / " + ((TextView) group.getChildAt(0)).getText() + " / "
                    + ((TextView) last).getText() + ": " + air + " px");
            }
        }
        return rows;
    }
}
