package com.termux.app.tiling;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

/**
 * Draws a pushed window's cut sides ({@link PushedEdge}): a short fade of {@code ground} into the
 * cut and a chevron in {@code ink} on it, pointing the way the hidden part lies. One painter per
 * frame; its shader and path are rebuilt only when the colour or the density changes, so a draw
 * allocates nothing. Main thread only.
 */
public final class PushedEdgePainter {

    private static final float CHEVRON_HALF_DP = 5f;
    private static final float STROKE_DP = 2f;
    private static final int GROUND_ALPHA = 0xE0;
    private static final int INK_ALPHA = 0xC0;

    private final Paint mFade = new Paint();
    private final Paint mInk = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mChevron = new Path();
    private int mGround;
    private float mReach = -1f;

    public PushedEdgePainter() {
        mInk.setStyle(Paint.Style.STROKE);
        mInk.setStrokeCap(Paint.Cap.ROUND);
        mInk.setStrokeJoin(Paint.Join.ROUND);
    }

    /**
     * Draws the cut {@code sides} of the visible part {@code left..right} x {@code top..bottom}
     * (the frame's clip, in the canvas's coordinates). Nothing when no side is cut or the visible
     * part is too narrow to wear the feather.
     */
    public void draw(@NonNull Canvas canvas, int sides, float left, float top, float right, float bottom,
                     int ground, int ink, float density) {
        float reach = PushedEdge.FEATHER_DP * density;
        if (!PushedEdge.fits(right - left, sides, reach) || !(bottom > top)) return;
        int fade = ColorUtils.setAlphaComponent(ground, GROUND_ALPHA);
        if (mGround != fade || mReach != reach) {
            mGround = fade;
            mReach = reach;
            mFade.setShader(new LinearGradient(0f, 0f, reach, 0f, fade, ColorUtils.setAlphaComponent(fade, 0),
                Shader.TileMode.CLAMP));
            float half = CHEVRON_HALF_DP * density;
            mChevron.rewind();
            mChevron.moveTo(reach * 0.5f + half * 0.5f, -half);
            mChevron.lineTo(reach * 0.5f - half * 0.5f, 0f);
            mChevron.lineTo(reach * 0.5f + half * 0.5f, half);
            mInk.setStrokeWidth(STROKE_DP * density);
        }
        mInk.setColor(ColorUtils.setAlphaComponent(ink, INK_ALPHA));
        float mid = (top + bottom) / 2f;
        for (int side = 0; side < 2; side++) {
            if ((sides & (side == 0 ? PushedEdge.LEFT : PushedEdge.RIGHT)) == 0) continue;
            int save = canvas.save();
            // The right side is the left's mirror: move to the cut and flip.
            canvas.translate(side == 0 ? left : right, 0f);
            if (side == 1) canvas.scale(-1f, 1f);
            canvas.drawRect(0f, top, reach, bottom, mFade);
            canvas.translate(0f, mid);
            canvas.drawPath(mChevron, mInk);
            canvas.restoreToCount(save);
        }
    }
}
