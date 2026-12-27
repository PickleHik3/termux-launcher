package com.termux.app.tiling.desktop;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

/**
 * The handles on the gaps between panes (spec "The tiling wall", Handles). Each stands between two
 * panes, on the middle of the stretch they face each other over, and moves only as they do. Those of
 * the gap a finger is on light up where they stand, growing into the accent, and dim back when let
 * go: they are all that the drag moves. One gap is lit at a time. The page's strip draws them, so
 * they slide with the panes; a stretch too short to hold its handle shows none.
 */
final class GapHandles {

    /** At rest, in dp. */
    static final float REST_LENGTH_DP = 32f;
    static final float REST_BREADTH_DP = 2f;
    /** Touched or dragged, in dp. */
    static final float LIT_LENGTH_DP = 40f;
    static final float LIT_BREADTH_DP = 4f;
    private static final int REST_COLOUR = Color.argb(0x99, 0xFF, 0xFF, 0xFF);
    /** How long a handle takes to light and to dim, in ms. */
    static final long LIGHT_MS = 120L;
    static final long DIM_MS = 180L;

    private final float mDensity;
    @NonNull private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** The strip whose handles are lit (it draws them), and which of its gaps they are on. */
    @Nullable private View mStrip;
    private int mGap = -1;
    private float mLit;
    /** The handle is on its way to lit, or there; else to rest. */
    private boolean mLighting;
    private int mLitColour = Color.WHITE;
    @Nullable private ValueAnimator mMotion;

    GapHandles(float density) {
        mDensity = density;
    }

    /** A finger is on gap {@code gap} of {@code strip}: its handle lights in {@code colour}. */
    void light(@NonNull View strip, int gap, int colour, boolean animate) {
        if (mStrip != strip || mGap != gap) forget();
        mStrip = strip;
        mGap = gap;
        mLitColour = colour;
        go(1f, LIGHT_MS, animate);
    }

    /** The lit handle's colour from now on: a drag says with it whether the gap stands at home. */
    void setColour(int colour) {
        if (mLitColour == colour || mStrip == null) return;
        mLitColour = colour;
        mStrip.invalidate();
    }

    /** The finger is off the gap: the lit handle goes back to rest where it stands. */
    void dim(boolean animate) {
        if (mStrip != null) go(0f, DIM_MS, animate);
    }

    /** Nothing is lit, at once: the gaps may be others now. */
    void forget() {
        ValueAnimator motion = mMotion;
        mMotion = null;
        if (motion != null) motion.cancel();
        View strip = mStrip;
        mStrip = null;
        mGap = -1;
        mLit = 0f;
        if (strip != null) strip.invalidate();
    }

    /** {@link #forget()} when the lit handle is on {@code strip}: its gaps are others now. */
    void forget(@NonNull View strip) {
        if (mStrip == strip) forget();
    }

    /** How lit gap {@code gap} of {@code strip} is, 0 to 1. */
    float litOf(@NonNull View strip, int gap) {
        return strip == mStrip && gap == mGap ? mLit : 0f;
    }

    private void go(float to, long ms, boolean animate) {
        ValueAnimator before = mMotion;
        mMotion = null;
        if (before != null) before.cancel();
        mLighting = to > 0f;
        if (!animate || mLit == to) {
            step(to);
            return;
        }
        ValueAnimator motion = ValueAnimator.ofFloat(mLit, to);
        motion.setDuration(ms);
        motion.addUpdateListener(a -> {
            if (mMotion == a) step((float) a.getAnimatedValue());
        });
        mMotion = motion;
        motion.start();
    }

    private void step(float lit) {
        mLit = lit;
        View strip = mStrip;
        if (strip != null) strip.invalidate();
        // Dimmed: the strip is let go, or it would be kept after its page has gone.
        if (lit == 0f && !mLighting) {
            mMotion = null;
            mStrip = null;
            mGap = -1;
        }
    }

    /**
     * A handle of gap {@code gap} on {@code strip}, its middle at ({@code x}, {@code y}), lying along
     * a {@code horizontal} gap or standing along an upright one, with {@code roomPx} to stand in. At
     * rest it lies on whole pixels, so the upright and the flat ones look the same.
     */
    void draw(@NonNull Canvas canvas, @NonNull View strip, int gap, float x, float y, boolean horizontal,
              float roomPx) {
        float lit = litOf(strip, gap);
        float length = (REST_LENGTH_DP + (LIT_LENGTH_DP - REST_LENGTH_DP) * lit) * mDensity;
        if (roomPx < REST_LENGTH_DP * mDensity) return;
        length = Math.min(length, roomPx);
        float breadth = (REST_BREADTH_DP + (LIT_BREADTH_DP - REST_BREADTH_DP) * lit) * mDensity;
        mPaint.setColor(lit <= 0f ? REST_COLOUR : ColorUtils.blendARGB(REST_COLOUR, mLitColour, Math.min(1f, lit)));
        if (lit <= 0f) {
            length = Math.round(length);
            breadth = Math.max(1, Math.round(breadth));
        }
        float w = horizontal ? length : breadth;
        float h = horizontal ? breadth : length;
        float left = lit <= 0f ? Math.round(x - w / 2f) : x - w / 2f;
        float top = lit <= 0f ? Math.round(y - h / 2f) : y - h / 2f;
        canvas.drawRoundRect(left, top, left + w, top + h, breadth / 2f, breadth / 2f, mPaint);
    }
}
