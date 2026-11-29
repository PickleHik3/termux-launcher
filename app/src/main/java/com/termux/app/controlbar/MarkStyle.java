package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

/**
 * How a lit item is marked among its row: the bar's window marks and a tab group's tabs wear the
 * same look. Every item has a short foot along its bottom, faint at rest and the accent when lit;
 * the lit one also stands on a faint accent cell, and its icon and name wear the accent.
 * Allocation-free.
 */
public final class MarkStyle {

    /** The lit cell's corner, in dp (half the cell's height at most). */
    public static final float CORNER_DP = 12f;
    /** The lit cell's accent alpha. */
    public static final int LIT_FILL_ALPHA = 61;
    /** An icon's (and a name's) ink alpha at rest. */
    public static final int REST_INK_ALPHA = 170;
    /** The foot's ink alpha at rest. */
    public static final int REST_FOOT_ALPHA = 51;
    /** The foot's inset from each side of its cell, in dp (a third of the cell at most). */
    public static final float FOOT_INSET_DP = 10f;
    /** The foot's top and bottom, measured up from its cell's bottom, in dp. */
    public static final float FOOT_TOP_DP = 6f;
    public static final float FOOT_BOTTOM_DP = 3f;
    /** The foot's corner, in dp. */
    public static final float FOOT_CORNER_DP = 2f;

    private MarkStyle() {}

    /** The ink an item's icon and name wear: the accent when lit, else {@code ink} at rest. */
    public static int ink(boolean lit, int ink, int accent) {
        return lit ? accent : ColorUtils.setAlphaComponent(ink, REST_INK_ALPHA);
    }

    /** The lit cell over {@code cell}, in {@code accent} at {@code alpha}. */
    public static void drawCell(@NonNull Canvas canvas, @NonNull RectF cell, int accent, int alpha,
                                float density, @NonNull Paint fill) {
        float radius = Math.min(CORNER_DP * density, cell.height() / 2f);
        fill.setColor(ColorUtils.setAlphaComponent(accent, alpha));
        canvas.drawRoundRect(cell, radius, radius, fill);
    }

    /** The foot along {@code cell}'s bottom: the accent when lit, else {@code ink} at rest. */
    public static void drawFoot(@NonNull Canvas canvas, @NonNull RectF cell, boolean lit, int ink, int accent,
                                float density, @NonNull Paint fill) {
        float inset = Math.min(FOOT_INSET_DP * density, cell.width() / 3f);
        float corner = FOOT_CORNER_DP * density;
        fill.setColor(lit ? accent : ColorUtils.setAlphaComponent(ink, REST_FOOT_ALPHA));
        canvas.drawRoundRect(cell.left + inset, cell.bottom - FOOT_TOP_DP * density,
            cell.right - inset, cell.bottom - FOOT_BOTTOM_DP * density, corner, corner, fill);
    }

    /** Where an item's icon and name centre, between its cell's top and its foot. */
    public static float contentCentreY(@NonNull RectF cell, float density) {
        return (cell.top + cell.bottom - FOOT_TOP_DP * density) / 2f;
    }
}
