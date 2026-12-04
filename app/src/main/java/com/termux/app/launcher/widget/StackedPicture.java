package com.termux.app.launcher.widget;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The picture a lifted Home icon wears in the window's overlay ({@link LiftOverlay}), with a
 * multi-pick's stack on it ({@link HomeMultiPick}): up to two of the other picked items fanned
 * behind the picture and the count of all of them badged on its top end corner. The overlay is
 * where the carried icon is drawn while a drag has its targets up, so the fan and badge are drawn
 * here too; {@link WidgetDragLayerView} draws the same ones with the same geometry for a picture
 * of its own.
 *
 * <p>The drawable's bounds are the picture's inflated by the fan's and badge's reach, so they
 * invalidate with it; {@link #place} takes the picture's own rectangle. Nothing here allocates
 * per frame.
 */
final class StackedPicture extends Drawable {
    /** The fan's step down and to the side, per slot, in dp. */
    static final float FAN_STEP_DP = 6f;
    /** The fan's turn, per slot, in degrees: the first leans one way, the second the other. */
    static final float FAN_ANGLE = 6f;
    static final float BADGE_RADIUS_DP = 10f;
    static final float BADGE_TEXT_DP = 11f;
    /** How many pictures the fan holds. */
    static final int FAN_SLOTS = 2;

    @NonNull private final Drawable picture;
    private final int padPx;
    private final Rect inner = new Rect();
    private final Rect scratch = new Rect();
    private final Bitmap[] fan = new Bitmap[FAN_SLOTS];
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgeTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private int count = 1;

    StackedPicture(@NonNull Drawable picture, float density) {
        this.picture = picture;
        this.density = density;
        padPx = Math.round(FAN_STEP_DP * FAN_SLOTS * density + BADGE_RADIUS_DP * density);
        styleBadge(badgePaint, badgeTextPaint, density);
    }

    /** The badge's two paints, shared by every view that draws one. */
    static void styleBadge(@NonNull Paint circle, @NonNull Paint text, float density) {
        circle.setStyle(Paint.Style.FILL);
        circle.setColor(0xFFFFFFFF);
        text.setColor(0xFF000000);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(BADGE_TEXT_DP * density);
        text.setFakeBoldText(true);
    }

    /** Fan slot {@code slot}'s place: the picture's own size, a step down and to one side. */
    static void fanSlotBounds(@NonNull Rect picture, int slot, float density, @NonNull Rect out) {
        int step = Math.round(FAN_STEP_DP * density) * (slot + 1);
        out.set(picture);
        out.offset(slot == 0 ? step : -step, step);
    }

    /** The turn of fan slot {@code slot}, in degrees. */
    static float fanAngle(int slot) {
        return slot == 0 ? FAN_ANGLE : -FAN_ANGLE;
    }

    /** The count in a small round badge on the corner of a picture whose top end is ({@code right}, {@code top}). */
    static void drawBadge(@NonNull Canvas canvas, int right, int top, int count, float density,
                          @NonNull Paint circle, @NonNull Paint text) {
        float radius = BADGE_RADIUS_DP * density;
        float cx = right - radius * 0.6f;
        float cy = top + radius * 0.6f;
        canvas.drawCircle(cx, cy, radius, circle);
        String label = count > 99 ? "99+" : Integer.toString(count);
        float baseline = cy - (text.descent() + text.ascent()) / 2f;
        canvas.drawText(label, cx, baseline, text);
    }

    /** The count and the fanned pictures (null for none); the bitmaps are the caller's. */
    void setStack(int count, @Nullable Bitmap first, @Nullable Bitmap second) {
        this.count = Math.max(1, count);
        fan[0] = first;
        fan[1] = second;
        invalidateSelf();
    }

    /** Puts the picture at ({@code left}, {@code top}, {@code right}, {@code bottom}). */
    void place(int left, int top, int right, int bottom) {
        inner.set(left, top, right, bottom);
        setBounds(left - padPx, top - padPx, right + padPx, bottom + padPx);
    }

    /** The picture's own rectangle. */
    void inner(@NonNull Rect out) {
        out.set(inner);
    }

    @Override public void draw(@NonNull Canvas canvas) {
        for (int slot = FAN_SLOTS - 1; slot >= 0; slot--) {
            Bitmap behind = fan[slot];
            if (behind == null || behind.isRecycled()) continue;
            fanSlotBounds(inner, slot, density, scratch);
            int save = canvas.save();
            canvas.rotate(fanAngle(slot), scratch.exactCenterX(), scratch.exactCenterY());
            canvas.drawBitmap(behind, null, scratch, null);
            canvas.restoreToCount(save);
        }
        picture.setBounds(inner);
        picture.draw(canvas);
        if (count > 1) drawBadge(canvas, inner.right, inner.top, count, density, badgePaint,
            badgeTextPaint);
    }

    @Override public void setAlpha(int alpha) { picture.setAlpha(alpha); }

    @Override public void setColorFilter(@Nullable ColorFilter filter) {
        picture.setColorFilter(filter);
    }

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
