package com.termux.app.chrome;

import android.graphics.Bitmap;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.ColorSpace;
import android.graphics.HardwareRenderer;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.hardware.HardwareBuffer;
import android.media.Image;
import android.media.ImageReader;
import android.os.SystemClock;
import android.os.Trace;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.termux.shared.logger.Logger;

/**
 * The {@link FrameBake}'s GPU route (Android 12+): the source is drawn scaled into a
 * {@link RenderNode} carrying the blur and, when the frame bakes colour, a colour matrix after it,
 * rendered by a one-off {@link HardwareRenderer} into an {@link ImageReader}'s buffer. That buffer
 * is the stored frame as it comes off the GPU, wrapped as a {@code HARDWARE} bitmap: nothing is
 * read back but its {@link HardwareFrame} sample, an eighth each way, rendered from it by a second
 * pass. A caller that wants a software frame gets the buffer copied out instead.
 *
 * <p>Runs on any thread (the blur cache's worker, or the main thread when it has none). Nothing is
 * kept between bakes but the frame handed back: every renderer, reader, image and node is released
 * before it returns, on every path. The wrapped frame holds its own reference to the buffer, so it
 * outlives the reader that made it.</p>
 */
@RequiresApi(31)
final class WallpaperGpuBlur {

    /** How long a frame may take to reach the reader before the bake counts as failed. */
    private static final long IMAGE_WAIT_MS = 2000L;
    private static final long IMAGE_POLL_MS = 2L;

    private static final String LOG_TAG = "ChromeRenderer";

    /** Set once a sample pass failed and was logged; it is not logged again in the process. */
    private static volatile boolean sSampleFailLogged;

    private WallpaperGpuBlur() {}

    /** Thrown for a bake the GPU did not deliver; the caller falls back to RenderScript. */
    static final class GpuBlurException extends Exception {
        GpuBlurException(String message) {
            super(message);
        }
    }

    /**
     * {@code source} blurred at {@code blurRadius} (a RenderEffect radius) on a {@code width} x
     * {@code height} frame, through {@code colour} (a 4x5 colour matrix) when it is not null: as a
     * {@code HARDWARE} frame with its sample registered when {@code hardware}, else as a mutable
     * software ARGB_8888 bitmap.
     *
     * @return null only when the thread was interrupted (the worker shutting down)
     * @throws GpuBlurException or any runtime exception when the GPU did not deliver the frame
     */
    @Nullable
    static Bitmap bake(@NonNull Bitmap source, int width, int height, float blurRadius,
                       @Nullable float[] colour, boolean hardware) throws GpuBlurException {
        return bake(new Content() {
            @Override public boolean opaque() { return !source.hasAlpha(); }

            @Override public void draw(@NonNull RecordingCanvas canvas, int w, int h) {
                canvas.drawBitmap(source, null, new Rect(0, 0, w, h),
                    new Paint(Paint.FILTER_BITMAP_FLAG));
            }
        }, width, height, blurRadius, colour, hardware);
    }

    /** What a bake draws before the blur, scaled to the frame it is baked at. */
    interface Content {
        /** True when it covers every pixel with opaque colour. */
        boolean opaque();

        /** Records it onto {@code canvas}, filling {@code width} x {@code height}. */
        void draw(@NonNull RecordingCanvas canvas, int width, int height);
    }

    /**
     * {@link #bake(Bitmap, int, int, float, float[], boolean)} for any {@link Content}: a Layered
     * photo's composed frame is drawn straight into the pass, with no full-size bitmap of it.
     */
    @Nullable
    static Bitmap bake(@NonNull Content source, int width, int height, float blurRadius,
                       @Nullable float[] colour, boolean hardware) throws GpuBlurException {
        Trace.beginSection("Blur.bakeGpu");
        HardwareRenderer renderer = null;
        RenderNode node = null;
        Bitmap frame = null;
        boolean handedOut = false;
        try {
            node = new RenderNode("WallpaperBake");
            node.setPosition(0, 0, width, height);
            RenderEffect effect = null;
            if (blurRadius > 0f) {
                // RenderScript clamps at the edges; CLAMP keeps the rim as bright as it was.
                effect = RenderEffect.createBlurEffect(blurRadius, blurRadius, Shader.TileMode.CLAMP);
            }
            if (colour != null) {
                // The glass's Vibrancy and frame tint, after the blur, as the CPU bake applied them.
                ColorMatrixColorFilter filter = new ColorMatrixColorFilter(colour);
                effect = effect == null ? RenderEffect.createColorFilterEffect(filter)
                    : RenderEffect.createColorFilterEffect(filter, effect);
            }
            if (effect != null) node.setRenderEffect(effect);
            RecordingCanvas canvas = node.beginRecording(width, height);
            try {
                source.draw(canvas, width, height);
            } finally {
                node.endRecording();
            }

            renderer = new HardwareRenderer();
            renderer.setOpaque(source.opaque());
            frame = render(renderer, node, width, height);
            if (frame == null) return null;
            if (!hardware) {
                Bitmap software = frame.copy(Bitmap.Config.ARGB_8888, true);
                if (software == null) throw new GpuBlurException("could not copy the frame to software");
                return software;
            }
            Bitmap sample;
            try {
                sample = sampleOf(renderer, frame);
            } catch (GpuBlurException | RuntimeException noSample) {
                // The frame itself came off the GPU: copy it out and publish that as the software
                // route does, and keep the GPU route for the next bake.
                if (!sSampleFailLogged) {
                    sSampleFailLogged = true;
                    Logger.logStackTraceWithMessage(LOG_TAG,
                        "GPU frame sample failed, publishing frames from a software copy", noSample);
                }
                Bitmap software = frame.copy(Bitmap.Config.ARGB_8888, true);
                if (software == null) throw new GpuBlurException("could not copy the frame to software");
                Bitmap twin = HardwareFrame.publish(software);
                if (twin == null) return software;
                software.recycle();
                return twin;
            }
            if (sample == null) return null;
            HardwareFrame.register(frame, sample);
            handedOut = true;
            return frame;
        } finally {
            if (frame != null && !handedOut) frame.recycle();
            if (renderer != null) renderer.destroy();
            if (node != null) node.discardDisplayList();
            Trace.endSection();
        }
    }

    /** The frame's sample: the frame drawn at an eighth each way and read back, a software bitmap. */
    @Nullable
    private static Bitmap sampleOf(@NonNull HardwareRenderer renderer, @NonNull Bitmap frame)
            throws GpuBlurException {
        int width = HardwareFrame.sampleSize(frame.getWidth());
        int height = HardwareFrame.sampleSize(frame.getHeight());
        RenderNode node = new RenderNode("WallpaperBakeSample");
        Bitmap small = null;
        try {
            node.setPosition(0, 0, width, height);
            RecordingCanvas canvas = node.beginRecording(width, height);
            try {
                canvas.drawBitmap(frame, null, new Rect(0, 0, width, height),
                    new Paint(Paint.FILTER_BITMAP_FLAG));
            } finally {
                node.endRecording();
            }
            small = render(renderer, node, width, height);
            if (small == null) return null;
            Bitmap sample = small.copy(Bitmap.Config.ARGB_8888, false);
            if (sample == null) throw new GpuBlurException("could not read the frame's sample");
            return sample;
        } finally {
            if (small != null) small.recycle();
            node.discardDisplayList();
        }
    }

    /**
     * {@code node} rendered into a new {@code width} x {@code height} buffer, wrapped as a
     * {@code HARDWARE} bitmap the caller owns; null for an interrupted thread.
     */
    @Nullable
    private static Bitmap render(@NonNull HardwareRenderer renderer, @NonNull RenderNode node,
                                 int width, int height) throws GpuBlurException {
        ImageReader reader = null;
        Image image = null;
        HardwareBuffer buffer = null;
        try {
            reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 1,
                HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE | HardwareBuffer.USAGE_GPU_COLOR_OUTPUT);
            renderer.setSurface(reader.getSurface());
            renderer.setContentRoot(node);
            int sync = renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw();
            if ((sync & (HardwareRenderer.SYNC_FRAME_DROPPED
                | HardwareRenderer.SYNC_CONTEXT_IS_STOPPED
                | HardwareRenderer.SYNC_LOST_SURFACE_REWARD_IF_FOUND)) != 0) {
                throw new GpuBlurException("frame not drawn, sync result " + sync);
            }
            long deadline = SystemClock.uptimeMillis() + IMAGE_WAIT_MS;
            while ((image = reader.acquireNextImage()) == null) {
                if (SystemClock.uptimeMillis() >= deadline) {
                    throw new GpuBlurException("no frame within " + IMAGE_WAIT_MS + " ms");
                }
                try {
                    Thread.sleep(IMAGE_POLL_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return null;
                }
            }
            buffer = image.getHardwareBuffer();
            if (buffer == null) throw new GpuBlurException("frame has no hardware buffer");
            Bitmap wrapped = Bitmap.wrapHardwareBuffer(buffer, ColorSpace.get(ColorSpace.Named.SRGB));
            if (wrapped == null) throw new GpuBlurException("could not wrap the frame's buffer");
            return wrapped;
        } finally {
            // The wrapped bitmap keeps its own reference to the buffer.
            if (buffer != null) buffer.close();
            if (image != null) image.close();
            renderer.setSurface(null);
            if (reader != null) reader.close();
        }
    }
}
