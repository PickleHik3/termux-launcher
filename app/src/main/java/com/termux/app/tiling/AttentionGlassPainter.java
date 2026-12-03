package com.termux.app.tiling;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

/**
 * Paints {@link AttentionGlass} into any pill: given its rect and corner radius it lays the amber
 * rest look (a wash and a thin lit rim, brightest along the top) over the pill's own glass, and
 * while an arrival runs the light swelling from a point on its badge side and the beam running
 * round its outline. It knows nothing of where the pill sits. One per view that draws such pills;
 * nothing is allocated per frame (the two gradients are unit-sized and moved by their matrix).
 */
public final class AttentionGlassPainter {

    @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final RectF mBox = new RectF();
    @NonNull private final Matrix mMatrix = new Matrix();
    @NonNull private final float[] mFrom = new float[2];
    @NonNull private final float[] mTo = new float[2];
    @NonNull private final Shader mSwell;
    @NonNull private final Shader mRimShader;
    private static final int SEGMENTS = 10;

    public AttentionGlassPainter() {
        int amber = AttentionGlass.AMBER;
        mSwell = new RadialGradient(0f, 0f, 1f,
            new int[] {ColorUtils.setAlphaComponent(AttentionGlass.CORE, 0xFF),
                ColorUtils.setAlphaComponent(amber, 0x90), ColorUtils.setAlphaComponent(amber, 0)},
            new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        mRimShader = new LinearGradient(0f, 0f, 0f, 1f,
            ColorUtils.setAlphaComponent(AttentionGlass.CORE, Math.round(255 * AttentionGlass.REST_RIM_TOP)),
            ColorUtils.setAlphaComponent(amber, Math.round(255 * AttentionGlass.REST_RIM_BOTTOM)),
            Shader.TileMode.CLAMP);
        mRim.setStyle(Paint.Style.STROKE);
        mLine.setStyle(Paint.Style.STROKE);
        mLine.setStrokeCap(Paint.Cap.ROUND);
    }

    /**
     * The rest look in {@code pill} with corner {@code corner}, {@code in} (0..1) of the way
     * arrived: an amber wash and a lit rim over the pill's glass.
     */
    public void drawRest(@NonNull Canvas canvas, @NonNull RectF pill, float corner, float density, float in) {
        if (in <= 0f || pill.width() <= 0f || pill.height() <= 0f) return;
        mFill.setShader(null);
        mFill.setStyle(Paint.Style.FILL);
        mFill.setColor(ColorUtils.setAlphaComponent(AttentionGlass.AMBER,
            Math.round(255 * AttentionGlass.REST_WASH * in)));
        canvas.drawRoundRect(pill, corner, corner, mFill);
        float stroke = Math.max(1f, AttentionGlass.RIM_DP * density);
        float half = stroke / 2f;
        mBox.set(pill.left + half, pill.top + half, pill.right - half, pill.bottom - half);
        mMatrix.setScale(1f, pill.height());
        mMatrix.postTranslate(0f, pill.top);
        mRimShader.setLocalMatrix(mMatrix);
        mRim.setShader(mRimShader);
        mRim.setAlpha(Math.round(255 * in));
        mRim.setStrokeWidth(stroke);
        float r = Math.max(0f, corner - half);
        canvas.drawRoundRect(mBox, r, r, mRim);
    }

    /**
     * The arrival at {@code t} (0..1) in {@code pill}: light swelling from ({@code originX}, the
     * pill's middle height) over its glass, then the beam round its outline. Draw the rest look
     * with {@link AttentionGlass#restIn} first.
     */
    public void drawArrival(@NonNull Canvas canvas, @NonNull RectF pill, float corner, float density, float t,
                            float originX) {
        float w = pill.width();
        float h = pill.height();
        if (w <= 0f || h <= 0f) return;
        float glow = AttentionGlass.glowAlpha(t);
        if (glow > 0f) {
            float reach = Math.max(originX - pill.left, pill.right - originX) + h;
            float radius = Math.max(1f, reach * AttentionGlass.swellRadius(t));
            mMatrix.setScale(radius, radius);
            mMatrix.postTranslate(originX, pill.centerY());
            mSwell.setLocalMatrix(mMatrix);
            mFill.setShader(mSwell);
            mFill.setStyle(Paint.Style.FILL);
            mFill.setColor(Color.BLACK);
            mFill.setAlpha(Math.round(255 * Math.min(1f, glow / AttentionGlass.GLOW_PEAK)));
            canvas.drawRoundRect(pill, corner, corner, mFill);
            mFill.setShader(null);
        }
        float beam = AttentionGlass.beamAlpha(t);
        if (beam <= 0f) return;
        float perimeter = AttentionGlass.perimeter(w, h, corner);
        float length = AttentionGlass.beamFraction(perimeter, density);
        float head = AttentionGlass.beamHeadLaps(t) + AttentionGlass.rightMid(w, h, corner);
        float step = length / SEGMENTS;
        for (int i = 0; i < SEGMENTS; i++) {
            float tail = (i + 1f) / SEGMENTS;
            float lit = beam * tail * tail;
            AttentionGlass.boundaryPoint(head - length + i * step, w, h, corner, mFrom);
            AttentionGlass.boundaryPoint(head - length + (i + 1) * step, w, h, corner, mTo);
            line(canvas, pill, AttentionGlass.HALO_DP * density, AttentionGlass.AMBER, 0.35f * lit);
            line(canvas, pill, AttentionGlass.CORE_DP * density, AttentionGlass.CORE, lit);
        }
    }

    private void line(@NonNull Canvas canvas, @NonNull RectF pill, float width, int colour, float alpha) {
        mLine.setStrokeWidth(width);
        mLine.setColor(ColorUtils.setAlphaComponent(colour, Math.round(255 * Math.min(1f, alpha))));
        canvas.drawLine(pill.left + mFrom[0], pill.top + mFrom[1], pill.left + mTo[0], pill.top + mTo[1], mLine);
    }
}
