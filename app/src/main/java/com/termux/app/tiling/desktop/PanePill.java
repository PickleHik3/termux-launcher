package com.termux.app.tiling.desktop;

import android.graphics.Canvas;
import android.graphics.Paint;

import androidx.annotation.NonNull;

import com.termux.app.chrome.surface.PhysicalSurface;

/**
 * A pane's pill: the short capsule on its titlebar, and the same capsule above the Dock while the
 * pane is minimised. One size and one drawing for both, so a minimised pane's pill is the one it
 * wore on its bar.
 */
public final class PanePill {

    /** The pill's size, in dp. */
    public static final float WIDTH_DP = 24f;
    public static final float HEIGHT_DP = 6f;

    private static final float LAMP_RIM_DP = 1f;

    private PanePill() {}

    /**
     * Draws the pill in {@code left, top, right, bottom}: {@code fill} with the raised surface's
     * rim and lit top edge, and its contact shadow while {@code lifted} (pressed or in use).
     * With a {@code lampRim} it is a lamp set in plastic, in that rim and with no lit edge of its own; 0 for none.
     * {@code paint} is the caller's scratch paint; it is left filling.
     */
    public static void draw(@NonNull Canvas canvas, float left, float top, float right, float bottom,
                            int fill, int lampRim, boolean lifted, @NonNull PhysicalSurface.Spec spec, float density,
                            @NonNull Paint paint) {
        float r = (bottom - top) / 2f;
        paint.setStyle(Paint.Style.FILL);
        if (lifted) {
            float shadow = spec.near.offsetYDp * density;
            paint.setColor(spec.near.color);
            canvas.drawRoundRect(left, top + shadow, right, bottom + shadow, r, r, paint);
        }
        if (lampRim != 0) {
            float rim = LAMP_RIM_DP * density;
            paint.setColor(lampRim);
            canvas.drawRoundRect(left - rim, top - rim, right + rim, bottom + rim, r + rim, r + rim, paint);
        }
        paint.setColor(fill);
        canvas.drawRoundRect(left, top, right, bottom, r, r, paint);
        if (lampRim != 0) return;
        float stroke = Math.max(1f, PhysicalSurface.RIM_DP * density * 0.5f);
        float s2 = stroke / 2f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setColor(spec.rim);
        canvas.drawRoundRect(left + s2, top + s2, right - s2, bottom - s2, r - s2, r - s2, paint);
        // The lit edge along its top half.
        canvas.save();
        canvas.clipRect(left, top, right, (top + bottom) / 2f);
        paint.setColor(spec.edge);
        canvas.drawRoundRect(left + s2, top + s2, right - s2, bottom - s2, r - s2, r - s2, paint);
        canvas.restore();
        paint.setStyle(Paint.Style.FILL);
    }
}
