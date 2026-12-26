package com.termux.app.launcher.icon;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Renders one app's artwork into the App deck's icon and its reflection (see {@link AppDeckArt}).
 * Allocates freely, so it runs on the icon thread, once per app and density; whatever draws the
 * result pays a bitmap blit.
 *
 * <p>An adaptive icon is composed from its own layers: the background fills the circle and the
 * foreground is sized by its visual mass ({@link AppDeckGeometry#opticalScale}); the platform's
 * mask is not used, the circle is; one flattened through that mask already ({@link
 * MaskedArtwork}) is cut to it. Any other icon (an icon pack's, a Linux app's, an old app's) is
 * a finished picture in a shape of its own: it is drawn the way {@link DockIconCache#normalize}
 * draws every icon, at the same 3.5% inset footprint, and keeps that shape, as on Home.
 */
public final class AppDeckArtRenderer {

    /** The pixels a foreground is measured at; its visible window, not the 108 dp layer. */
    private static final int MEASURE_PX = 72;
    /** The launcher's own legacy footprint, see {@link DockIconCache#normalize}. */
    private static final float LEGACY_INSET = 0.035f;
    /** An adaptive layer is 108 dp for a 72 dp window. */
    private static final float LAYER_TO_WINDOW = 1.5f;

    private AppDeckArtRenderer() {
    }

    /** The art for {@code src} at {@code density} on a screen of {@code screenDensity}, or null when it cannot be drawn. */
    @Nullable
    public static AppDeckArt render(@NonNull Resources resources, @Nullable Drawable src,
                                    float density, float screenDensity) {
        if (src == null || !(density > 0f)) return null;
        try {
            int d = AppDeckGeometry.diameterPx(density);
            Bitmap icon = Bitmap.createBitmap(d, d, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(icon);
            Drawable copy = drawingCopy(resources, src);
            boolean circle = isCircle(src);
            if (copy instanceof AdaptiveIconDrawable) drawAdaptive(canvas, (AdaptiveIconDrawable) copy, d);
            else drawLegacy(canvas, copy, d);
            if (circle) {
                cutToCircle(canvas, d);
                drawEdgeHighlight(canvas, d, density);
            }
            Bitmap ownShadow = circle ? null : renderOwnShadow(icon, density);
            return new AppDeckArt(icon, renderReflection(icon, density, screenDensity), ownShadow);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /** Whether {@code icon} is drawn as a circle: an adaptive one, flattened or not, whose shape is the phone's. */
    public static boolean isCircle(@Nullable Drawable icon) {
        return icon instanceof AdaptiveIconDrawable || MaskedArtwork.is(icon);
    }

    private static void drawAdaptive(@NonNull Canvas canvas, @NonNull AdaptiveIconDrawable icon,
                                     int d) {
        Drawable background = icon.getBackground();
        Drawable foreground = icon.getForeground();
        float centre = d * 0.5f;
        if (background != null) {
            placeCentred(background, centre, d * LAYER_TO_WINDOW);
            background.draw(canvas);
        }
        if (foreground != null) {
            float scale = foregroundScale(foreground);
            placeCentred(foreground, centre, d * LAYER_TO_WINDOW * scale);
            foreground.draw(canvas);
        }
    }

    private static void placeCentred(@NonNull Drawable layer, float centre, float size) {
        float half = size * 0.5f;
        layer.setBounds(Math.round(centre - half), Math.round(centre - half),
            Math.round(centre + half), Math.round(centre + half));
    }

    /** The optical scale of {@code foreground}: drawn over the visible window, measured, mapped. */
    private static float foregroundScale(@NonNull Drawable foreground) {
        Bitmap scratch = null;
        try {
            scratch = Bitmap.createBitmap(MEASURE_PX, MEASURE_PX, Bitmap.Config.ARGB_8888);
            Rect previous = new Rect(foreground.getBounds());
            placeCentred(foreground, MEASURE_PX * 0.5f, MEASURE_PX * LAYER_TO_WINDOW);
            foreground.draw(new Canvas(scratch));
            foreground.setBounds(previous);
            int[] pixels = new int[MEASURE_PX * MEASURE_PX];
            scratch.getPixels(pixels, 0, MEASURE_PX, 0, 0, MEASURE_PX, MEASURE_PX);
            int[] bounds = ArtworkFootprint.visibleBounds(pixels, MEASURE_PX, MEASURE_PX);
            float extent = bounds == null ? 0f
                : ArtworkFootprint.extent(bounds, MEASURE_PX, MEASURE_PX);
            return AppDeckGeometry.opticalScale(
                AppDeckGeometry.massOf(pixels, pixels.length), extent);
        } catch (RuntimeException | OutOfMemoryError e) {
            return 1f;
        } finally {
            if (scratch != null) scratch.recycle();
        }
    }

    private static void drawLegacy(@NonNull Canvas canvas, @NonNull Drawable icon, int d) {
        int inset = insetPx(icon, d);
        icon.setBounds(inset, inset, Math.max(inset + 1, d - inset), Math.max(inset + 1, d - inset));
        icon.draw(canvas);
    }

    /** How far {@code icon} stands in from the edges of its {@code d} px box; none for one made of layers. */
    public static int insetPx(@NonNull Drawable icon, int d) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && icon instanceof AdaptiveIconDrawable
            ? 0 : Math.round(d * LEGACY_INSET);
    }

    /** Clears everything outside the inscribed circle, antialiased. */
    private static void cutToCircle(@NonNull Canvas canvas, int d) {
        Path outside = new Path();
        outside.addCircle(d * 0.5f, d * 0.5f, d * 0.5f, Path.Direction.CW);
        outside.setFillType(Path.FillType.INVERSE_WINDING);
        Paint clear = new Paint(Paint.ANTI_ALIAS_FLAG);
        clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        canvas.drawPath(outside, clear);
    }

    /** A 0.6 dp rim, 25% white at the upper left, fading round to nothing at the lower right. */
    private static void drawEdgeHighlight(@NonNull Canvas canvas, int d, float density) {
        float stroke = Math.max(1f, AppDeckGeometry.HIGHLIGHT_STROKE_DP * density);
        int peak = Color.argb(Math.round(255 * AppDeckGeometry.HIGHLIGHT_ALPHA), 255, 255, 255);
        int mid = Color.argb(Math.round(255 * AppDeckGeometry.HIGHLIGHT_ALPHA * 0.25f), 255, 255, 255);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setShader(new LinearGradient(0f, 0f, d, d, new int[] {peak, mid, 0x00FFFFFF},
            new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(d * 0.5f, d * 0.5f, d * 0.5f - stroke * 0.5f, paint);
    }

    /**
     * {@code icon} mirrored vertically, squashed to {@link AppDeckGeometry#REFLECTION_HEIGHT},
     * blurred by {@link AppDeckGeometry#REFLECTION_BLUR_DP}, and as much of it as shows
     * ({@link AppDeckGeometry#reflectionHeightPx}) faded to transparent down its length. Not dimmed:
     * the reflection's opacity is the caller's draw-time alpha.
     */
    @NonNull
    static Bitmap renderReflection(@NonNull Bitmap icon, float density, float screenDensity) {
        int w = icon.getWidth();
        int full = AppDeckGeometry.fullReflectionPx(icon.getHeight());
        int h = AppDeckGeometry.reflectionHeightPx(icon.getHeight(), screenDensity);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        canvas.translate(0f, full);
        canvas.scale(1f, -(full / (float) icon.getHeight()));
        canvas.drawBitmap(icon, 0f, 0f, new Paint(Paint.FILTER_BITMAP_FLAG));
        applyBlurAndFade(out, AppDeckGeometry.REFLECTION_BLUR_DP * density, 0f, 1f);
        return out;
    }

    /**
     * Blurs {@code bitmap} and multiplies its rows by the reflection fade, the fade running from
     * {@code fadeFrom} at the top row to {@code fadeTo} at the bottom (0..1 down the reflection).
     */
    static void applyBlurAndFade(@NonNull Bitmap bitmap, float sigmaPx, float fadeFrom,
                                 float fadeTo) {
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int[] pixels = new int[w * h];
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h);
        AppDeckBlur.blur(pixels, w, h, sigmaPx);
        for (int y = 0; y < h; y++) {
            float t = fadeFrom + (fadeTo - fadeFrom) * (y + 0.5f) / h;
            float k = AppDeckGeometry.fade(t);
            for (int x = 0; x < w; x++) {
                int p = pixels[y * w + x];
                int alpha = Math.round((p >>> 24) * k);
                pixels[y * w + x] = (alpha << 24) | (p & 0x00FFFFFF);
            }
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h);
    }

    /** Transparent margin of {@link #renderShadow}, enough for the blur and the offset. */
    public static int shadowPadPx(float density) {
        return (int) Math.ceil(AppDeckGeometry.SHADOW_BLUR_DP * density
            + AppDeckGeometry.SHADOW_OFFSET_DP * density) + 1;
    }

    /**
     * The contact shadow every circle shares, as one bitmap per density: the circle's silhouette,
     * offset {@link AppDeckGeometry#SHADOW_OFFSET_DP} down and blurred. It is a separate draw
     * step on purpose: baking it into the icon would grow each cached bitmap past the 34 dp
     * circle for a picture that is identical for every app. Draw it with its top-left at the icon
     * box's top-left minus {@link #shadowPadPx}.
     */
    @NonNull
    public static Bitmap renderShadow(float density) {
        int d = AppDeckGeometry.diameterPx(density);
        int pad = shadowPadPx(density);
        Bitmap shadow = Bitmap.createBitmap(d + 2 * pad, d + 2 * pad, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.argb(Math.round(255 * AppDeckGeometry.SHADOW_ALPHA), 0, 0, 0));
        paint.setMaskFilter(new BlurMaskFilter(
            Math.max(1f, AppDeckGeometry.SHADOW_BLUR_DP * density), BlurMaskFilter.Blur.NORMAL));
        new Canvas(shadow).drawCircle(pad + d * 0.5f,
            pad + d * 0.5f + AppDeckGeometry.SHADOW_OFFSET_DP * density, d * 0.5f, paint);
        return shadow;
    }

    /** The side of {@link #renderOwnShadow}'s bitmap: half the room {@link #renderShadow}'s takes. */
    static int ownShadowPx(float density) {
        return (AppDeckGeometry.diameterPx(density) + 2 * shadowPadPx(density) + 1) / 2;
    }

    /**
     * {@link #renderShadow} for an icon in its own shape: the same blur and drop, cast by
     * {@code icon}'s silhouette. One is held per app, so it holds only alpha and half the size.
     */
    @NonNull
    private static Bitmap renderOwnShadow(@NonNull Bitmap icon, float density) {
        int side = ownShadowPx(density);
        float pad = shadowPadPx(density);
        float scale = side / (icon.getWidth() + 2f * pad);
        Bitmap half = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(half);
        canvas.scale(scale, scale);
        canvas.drawBitmap(icon, pad, pad + AppDeckGeometry.SHADOW_OFFSET_DP * density,
            new Paint(Paint.FILTER_BITMAP_FLAG));
        Paint blur = new Paint(Paint.ANTI_ALIAS_FLAG);
        blur.setMaskFilter(new BlurMaskFilter(Math.max(1f, AppDeckGeometry.SHADOW_BLUR_DP * density * scale),
            BlurMaskFilter.Blur.NORMAL));
        int[] offset = new int[2];
        Bitmap cast = half.extractAlpha(blur, offset);
        Bitmap shadow = Bitmap.createBitmap(side, side, Bitmap.Config.ALPHA_8);
        Paint faint = new Paint();
        faint.setAlpha(Math.round(255 * AppDeckGeometry.SHADOW_ALPHA));
        new Canvas(shadow).drawBitmap(cast, offset[0], offset[1], faint);
        cast.recycle();
        half.recycle();
        return shadow;
    }

    /** A second instance over the same pixels, so drawing it never disturbs the shared original. */
    @NonNull
    private static Drawable drawingCopy(@NonNull Resources resources, @NonNull Drawable src) {
        Drawable.ConstantState state = src.getConstantState();
        if (state == null) return src;
        try {
            Drawable copy = state.newDrawable(resources);
            return copy != null ? copy.mutate() : src;
        } catch (RuntimeException e) {
            return src;
        }
    }
}
