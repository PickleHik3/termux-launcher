package com.termux.app.surfaces.rows;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.widget.TextView;

import androidx.annotation.AttrRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;

/**
 * What every row kind of the editor's cards shares (editor-redesign §1 and §8): the Settings row's
 * measures (a 16dp gutter, a 24dp outline glyph in a 56dp lead column, a 56dp least height), its
 * 16 sp title, and the glyph whose name shows on long-press. Cards keep no summaries.
 */
public final class RowKit {

    private RowKit() {}

    /** The side gutter, as Settings' {@code settings_gutter}. */
    public static final int EDGE_DP = 16;
    /** The lead column: the glyph and the gap after it; the title starts here. */
    public static final int ICON_COLUMN_DP = 56;
    /** A row's least height. */
    public static final int ROW_MIN_DP = 56;
    /** A glyph's size, as Settings' {@code settings_row_icon}. */
    public static final int GLYPH_DP = 24;
    /** A touch target's least size. */
    public static final int TOUCH_DP = 48;

    public static int dp(@NonNull Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    /** A colour role of {@code context}'s theme. */
    public static int color(@NonNull Context context, @AttrRes int attr) {
        return MaterialColors.getColor(context, attr, 0);
    }

    /** Gives a text view the theme's text appearance behind {@code attr}. */
    public static void textAppearance(@NonNull TextView view, @AttrRes int attr) {
        TypedValue value = new TypedValue();
        if (view.getContext().getTheme().resolveAttribute(attr, value, true)
            && value.resourceId != 0)
            view.setTextAppearance(value.resourceId);
    }

    /** A small caption: a value under a strip, a section's note, a preview tile's word. */
    @NonNull
    public static TextView caption(@NonNull Context context, @Nullable CharSequence text) {
        TextView caption = new TextView(context);
        textAppearance(caption, com.google.android.material.R.attr.textAppearanceLabelMedium);
        caption.setTextColor(color(context,
            com.google.android.material.R.attr.colorOnSurfaceVariant));
        caption.setText(text);
        caption.setMaxLines(1);
        caption.setEllipsize(TextUtils.TruncateAt.END);
        return caption;
    }

}
