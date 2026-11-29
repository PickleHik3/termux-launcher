package com.termux.app.controlbar;

import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import androidx.annotation.NonNull;

/**
 * What the control bar's drawers share: the density, the two paints and scratch objects (allocated
 * once, never per frame), and the ink, accent and form the view sets. The view owns the values; a
 * drawer only reads them.
 */
final class BarDrawKit {
    final float density;
    @NonNull final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull final Rect iconBounds = new Rect();
    @NonNull final RectF scratch = new RectF();
    int ink = 0xFFE6E1E5;
    int accent = 0xFFA8C7FA;
    @NonNull ControlBarForm form = ControlBarForm.TWO_ROWS;

    BarDrawKit(float density) {
        this.density = density;
    }

    float dp(float value) {
        return value * density;
    }

    float textHeight() {
        Paint.FontMetrics metrics = text.getFontMetrics();
        return metrics.descent - metrics.ascent;
    }
}
