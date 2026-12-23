package com.termux.app.launcher.icon;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The notification bead: a small glass bead in the scheme accent, pre-rendered with its
 * reflection, for one accent and density. Every app's bead is the same picture at the same place
 * in its icon box, so one instance serves the whole App deck.
 *
 * <p>The reflection is rendered inside the icon's own reflection footprint
 * ({@link AppDeckGeometry#reflectionFootprint}): cropped to it, and faded with the same curve as
 * the icon's reflection at the rows it covers, so it can never reach a neighbour or read as a
 * bright smear. Both draw calls take the caller's {@link Paint}, so the caller sets the alpha (the
 * icon's opacity, times {@link AppDeckGeometry#REFLECTION_ALPHA} for the reflection) and nothing
 * allocates per frame.
 */
public final class AppDeckBead {
    @NonNull private final Bitmap bead;
    @Nullable private final Bitmap reflection;
    private final float beadLeft;
    private final float beadTop;
    private final float reflectionLeft;
    private final float reflectionTop;
    /** The diameter of the icon it was rendered for. */
    private final int iconPx;

    private AppDeckBead(int iconPx, @NonNull Bitmap bead, @Nullable Bitmap reflection, float beadLeft,
                        float beadTop, float reflectionLeft, float reflectionTop) {
        this.iconPx = iconPx;
        this.bead = bead;
        this.reflection = reflection;
        this.beadLeft = beadLeft;
        this.beadTop = beadTop;
        this.reflectionLeft = reflectionLeft;
        this.reflectionTop = reflectionTop;
    }

    /** Bytes held by both bitmaps. */
    public int bytes() {
        return bead.getAllocationByteCount()
            + (reflection == null ? 0 : reflection.getAllocationByteCount());
    }

    /**
     * Draws the bead on the upper-right edge of a circle {@code d} across; {@code iconLeft/iconTop}
     * is the icon box origin. A circle of another size than it was rendered for has it drawn to that one.
     */
    public void draw(@NonNull Canvas canvas, float iconLeft, float iconTop, int d, @Nullable Paint paint) {
        draw(canvas, bead, iconLeft, iconTop, beadLeft, beadTop, d, paint);
    }

    /** Draws the bead's reflection, already inside the icon's reflection footprint. */
    public void drawReflection(@NonNull Canvas canvas, float iconLeft, float iconTop, int d,
                               @Nullable Paint paint) {
        if (reflection == null) return;
        draw(canvas, reflection, iconLeft, iconTop, reflectionLeft, reflectionTop, d, paint);
    }

    private void draw(@NonNull Canvas canvas, @NonNull Bitmap picture, float iconLeft, float iconTop,
                      float left, float top, int d, @Nullable Paint paint) {
        if (d == iconPx) {
            canvas.drawBitmap(picture, iconLeft + left, iconTop + top, paint);
            return;
        }
        float scale = (float) d / iconPx;
        int saved = canvas.save();
        canvas.translate(iconLeft, iconTop);
        canvas.scale(scale, scale);
        canvas.drawBitmap(picture, left, top, paint);
        canvas.restoreToCount(saved);
    }

    @Nullable
    public static AppDeckBead render(int accentArgb, float density, float screenDensity) {
        if (!(density > 0f)) return null;
        try {
            int d = AppDeckGeometry.diameterPx(density);
            float radius = AppDeckGeometry.beadDiameterPx(density) * 0.5f;
            int size = (int) Math.ceil(radius * 2f) + 2;
            Bitmap bead = renderBead(accentArgb, radius, size, density);

            float[] anchor = new float[2];
            AppDeckGeometry.beadAnchor(d, anchor);
            float beadLeft = anchor[0] - size * 0.5f;
            float beadTop = anchor[1] - size * 0.5f;

            float[] footprint = new float[4];
            AppDeckGeometry.reflectionFootprint(d, density, screenDensity, footprint);
            float[] centre = new float[2];
            AppDeckGeometry.beadReflectionCentre(d, density, centre);
            float halfHeight = size * 0.5f * AppDeckGeometry.REFLECTION_HEIGHT;
            int left = (int) Math.floor(Math.max(footprint[0], centre[0] - size * 0.5f));
            int right = (int) Math.ceil(Math.min(footprint[2], centre[0] + size * 0.5f));
            int top = (int) Math.floor(Math.max(footprint[1], centre[1] - halfHeight));
            int bottom = (int) Math.ceil(Math.min(footprint[3], centre[1] + halfHeight));
            Bitmap reflection = null;
            if (right > left && bottom > top) {
                reflection = Bitmap.createBitmap(right - left, bottom - top,
                    Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(reflection);
                canvas.translate(centre[0] - left, centre[1] - top);
                canvas.scale(1f, -AppDeckGeometry.REFLECTION_HEIGHT);
                canvas.drawBitmap(bead, -size * 0.5f, -size * 0.5f,
                    new Paint(Paint.FILTER_BITMAP_FLAG));
                float footprintHeight = footprint[3] - footprint[1];
                AppDeckArtRenderer.applyBlurAndFade(reflection,
                    AppDeckGeometry.REFLECTION_BLUR_DP * density,
                    (top - footprint[1]) / footprintHeight,
                    (bottom - footprint[1]) / footprintHeight);
            }
            return new AppDeckBead(d, bead, reflection, beadLeft, beadTop, left, top);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /** The bead: accent body lit from the upper left, a soft highlight, a thin darker rim. */
    @NonNull
    private static Bitmap renderBead(int accent, float radius, int size, float density) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        float c = size * 0.5f;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new RadialGradient(c - radius * 0.3f, c - radius * 0.35f, radius * 1.5f,
            new int[] {blend(accent, Color.WHITE, 0.35f), accent, blend(accent, Color.BLACK, 0.3f)},
            new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(c, c, radius, paint);

        Paint highlight = new Paint(Paint.ANTI_ALIAS_FLAG);
        highlight.setShader(new RadialGradient(c - radius * 0.35f, c - radius * 0.4f, radius * 0.6f,
            Color.argb(150, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawCircle(c, c, radius, highlight);

        float rim = Math.max(1f, 0.6f * density);
        Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(rim);
        rimPaint.setColor(Color.argb(90, 0, 0, 0));
        canvas.drawCircle(c, c, radius - rim * 0.5f, rimPaint);
        return out;
    }

    /** {@code from} moved {@code amount} of the way to {@code to}, alpha kept from {@code from}. */
    static int blend(int from, int to, float amount) {
        int r = Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * amount);
        int g = Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * amount);
        int b = Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * amount);
        return Color.argb(Color.alpha(from), r, g, b);
    }
}
