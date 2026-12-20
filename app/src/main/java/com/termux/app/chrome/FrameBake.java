package com.termux.app.chrome;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Trace;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.github.mmin18.widget.AndroidStockBlurImpl;
import com.termux.shared.logger.Logger;
import com.termux.shared.view.ViewUtils;

/**
 * The frame bake: turns a captured wallpaper frame into the stored frame every glass surface
 * samples, blurred and, for the plain draw, coloured with the glass's Vibrancy and frame tint, in
 * the form it is handed out in (a {@code HARDWARE} frame with its {@link HardwareFrame} sample, or
 * a software bitmap).
 *
 * <p>The frame comes back at the resolution it was blurred at — the capture downsampled by the
 * factor below, a quarter of the screen at the usual radii — and every surface scales it up as it
 * draws ({@link SharedFrameDrawable}, the pane slabs). Bilinear up on draw is the resample an
 * upscale here would be, so the picture is the one it was.</p>
 *
 * <p>On Android 12+ it is one GPU pass ({@link WallpaperGpuBlur}): blur and colour together, and
 * the GPU's result is the stored frame, with nothing read back but its sample. Below Android 12,
 * and for the rest of the process once a GPU bake fails, RenderScript blurs it and the rest
 * ({@link #finish}) runs on the CPU. Both share {@link WallpaperBlurSizing}, so the frame's size
 * and softness are the same either way.</p>
 */
final class FrameBake {

    private static final String LOG_TAG = "ChromeRenderer";

    /** Set once a GPU bake failed; RenderScript bakes every frame for the rest of the process. */
    private static volatile boolean sGpuFailed;

    private FrameBake() {}

    /**
     * {@code source} baked at {@code blurRadiusDp}, with {@code vibrancy} and {@code frameTint}
     * when they bake ({@link GlassVibrancy#bakes}, {@link GlassFrameTint#bakes}), published as a
     * {@code HARDWARE} frame when {@code hardware} and one can be made. Radius 0 is the source
     * itself, or its twin. Never recycles {@code source}; null for a bake that failed.
     */
    @Nullable
    static Bitmap bake(@NonNull Context context, @NonNull Bitmap sourceBitmap, int blurRadiusDp,
                       int vibrancy, int frameTint, boolean hardware) {
        Trace.beginSection("Blur.bake");
        try {
            return doBake(context, sourceBitmap, blurRadiusDp, vibrancy, frameTint, hardware);
        } finally {
            Trace.endSection();
        }
    }

    /**
     * {@link #bake} for a frame that is drawn rather than captured (a Layered photo's composed
     * frame): on the GPU it is drawn straight into the pass at the size it is baked at, so no
     * full-size bitmap of it is made; below Android 12, or once a GPU bake failed, it is drawn
     * into a software bitmap first and baked as one. Null for a bake that failed or a drawing that
     * can no longer be drawn.
     */
    @Nullable
    static Bitmap bakeDrawing(@NonNull Context context,
                              @NonNull WallpaperBlurCache.FrameDrawing drawing, int blurRadiusDp,
                              int vibrancy, int frameTint, boolean hardware) {
        Trace.beginSection("Blur.bakeDrawing");
        try {
            float blurRadiusPx = ViewUtils.dpToPx(context, Math.max(0, blurRadiusDp));
            if (blurRadiusPx > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !sGpuFailed) {
                float downsampleFactor = WallpaperBlurSizing.downsampleFactor(blurRadiusPx);
                float scriptRadius = WallpaperBlurSizing.scriptRadius(blurRadiusPx, downsampleFactor);
                int width = Math.max(1, drawing.width());
                int height = Math.max(1, drawing.height());
                int scaledWidth = WallpaperBlurSizing.scaledSide(width, downsampleFactor);
                int scaledHeight = WallpaperBlurSizing.scaledSide(height, downsampleFactor);
                float[] colour = bakesColour(blurRadiusDp, vibrancy, frameTint)
                    ? GlassVibrancy.bakeMatrix(vibrancy, frameTint) : null;
                Bitmap[] baked = {null};
                Throwable[] failed = {null};
                // The drawing's own failure is not the GPU's: it does not turn GPU bakes off.
                boolean[] drawFailed = {false};
                WallpaperGpuBlur.Content content = new WallpaperGpuBlur.Content() {
                    @Override public boolean opaque() { return false; }

                    @Override public void draw(@NonNull android.graphics.RecordingCanvas canvas,
                                               int w, int h) {
                        canvas.scale((float) w / width, (float) h / height);
                        try {
                            drawing.draw(canvas);
                        } catch (RuntimeException e) {
                            drawFailed[0] = true;
                        }
                    }
                };
                // Held through the render: the layers it reads are recycled under the same hold.
                boolean ran = drawing.whileHeld(() -> {
                    try {
                        baked[0] = WallpaperGpuBlur.bake(content, scaledWidth, scaledHeight,
                            WallpaperBlurSizing.gpuBlurRadius(scriptRadius), colour, hardware);
                    } catch (Throwable e) {
                        failed[0] = e;
                    }
                });
                if (!ran) return null;
                if (drawFailed[0]) {
                    if (baked[0] != null) baked[0].recycle();
                    return null;
                }
                if (failed[0] == null) return baked[0];
                sGpuFailed = true;
                Logger.logStackTraceWithMessage(LOG_TAG,
                    "GPU wallpaper blur failed, using RenderScript from now on", failed[0]);
            }
            Bitmap drawn = WallpaperBlurCache.drawnInSoftware(drawing);
            if (drawn == null) return null;
            Bitmap baked = doBake(context, drawn, blurRadiusDp, vibrancy, frameTint, hardware);
            if (baked != drawn) drawn.recycle();
            return baked;
        } finally {
            Trace.endSection();
        }
    }

    /** Radius 0: the source as it is handed out, its twin when {@code hardware} and one is made. */
    @NonNull
    static Bitmap sharp(@NonNull Bitmap source, boolean hardware) {
        if (!hardware) return source;
        Bitmap twin = HardwareFrame.publish(source);
        return twin != null ? twin : source;
    }

    /**
     * The software route after the blur: {@code blurred} coloured when it bakes colour, then
     * published as a twin when {@code hardware}. {@code blurred} is the bake's own: it is recycled
     * once something else stands for it. Null when the colour copy could not be made.
     */
    @Nullable
    static Bitmap finish(@NonNull Bitmap blurred, int blurRadiusDp, int vibrancy, int frameTint,
                         boolean hardware) {
        Bitmap frame = blurred;
        if (bakesColour(blurRadiusDp, vibrancy, frameTint)) {
            frame = GlassVibrancy.baked(frame, vibrancy, frameTint);
            if (frame == null) return null;
        }
        if (!hardware) return frame;
        Bitmap twin = HardwareFrame.publish(frame);
        if (twin == null) return frame;
        if (twin != frame) frame.recycle();
        return twin;
    }

    private static boolean bakesColour(int blurRadiusDp, int vibrancy, int frameTint) {
        return GlassVibrancy.bakes(blurRadiusDp, vibrancy) || GlassFrameTint.bakes(blurRadiusDp, frameTint);
    }

    @Nullable
    private static Bitmap doBake(@NonNull Context context, @NonNull Bitmap sourceBitmap,
                                 int blurRadiusDp, int vibrancy, int frameTint, boolean hardware) {
        float blurRadiusPx = ViewUtils.dpToPx(context, Math.max(0, blurRadiusDp));
        if (blurRadiusPx <= 0f) {
            return sharp(sourceBitmap, hardware);
        }

        float downsampleFactor = WallpaperBlurSizing.downsampleFactor(blurRadiusPx);
        float scriptRadius = WallpaperBlurSizing.scriptRadius(blurRadiusPx, downsampleFactor);
        int scaledWidth = WallpaperBlurSizing.scaledSide(sourceBitmap.getWidth(), downsampleFactor);
        int scaledHeight = WallpaperBlurSizing.scaledSide(sourceBitmap.getHeight(), downsampleFactor);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !sGpuFailed) {
            try {
                // Null only for an interrupted worker; RenderScript would be wasted on it too.
                float[] colour = bakesColour(blurRadiusDp, vibrancy, frameTint)
                    ? GlassVibrancy.bakeMatrix(vibrancy, frameTint) : null;
                return WallpaperGpuBlur.bake(sourceBitmap, scaledWidth, scaledHeight,
                    WallpaperBlurSizing.gpuBlurRadius(scriptRadius), colour, hardware);
            } catch (Throwable e) {
                // Once is enough: a GPU that failed a bake leaves RenderScript the process's blur.
                sGpuFailed = true;
                Logger.logStackTraceWithMessage(LOG_TAG,
                    "GPU wallpaper blur failed, using RenderScript from now on", e);
            }
        }
        Bitmap blurred = renderScriptBlur(context, sourceBitmap, scaledWidth, scaledHeight, scriptRadius);
        return blurred == null ? null : finish(blurred, blurRadiusDp, vibrancy, frameTint, hardware);
    }

    /** RenderScript's intrinsic, below Android 12 and after a GPU bake failed. */
    @Nullable
    private static Bitmap renderScriptBlur(@NonNull Context context, @NonNull Bitmap sourceBitmap,
                                           int scaledWidth, int scaledHeight, float scriptRadius) {
        Bitmap blurInput = null;
        Bitmap blurOutput = null;
        AndroidStockBlurImpl blurImpl = new AndroidStockBlurImpl();
        try {
            blurInput = Bitmap.createScaledBitmap(sourceBitmap, scaledWidth, scaledHeight, true);
            blurOutput = Bitmap.createBitmap(scaledWidth, scaledHeight, Bitmap.Config.ARGB_8888);
            if (!blurImpl.prepare(context, blurInput, scriptRadius)) {
                return null;
            }
            blurImpl.blur(blurInput, blurOutput);
            // The blurred frame is the result, at the size it was blurred at.
            Bitmap result = blurOutput;
            blurOutput = null;
            return result;
        } catch (Throwable e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to create cached accessory wallpaper blur", e);
            return null;
        } finally {
            blurImpl.release();
            if (blurInput != null && blurInput != sourceBitmap) {
                blurInput.recycle();
            }
            if (blurOutput != null) {
                blurOutput.recycle();
            }
        }
    }
}
