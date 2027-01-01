package com.termux.app.sight;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorSpace;
import android.graphics.HardwareRenderer;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.RenderNode;
import android.hardware.HardwareBuffer;
import android.media.Image;
import android.media.ImageReader;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import java.util.function.Consumer;

/**
 * A picture of a window's views as they stand at this moment, drawn off the screen: what the window would show if it drew
 * now. The views are recorded at once, on the main thread, so they may be put elsewhere again before the screen draws;
 * the graphics chip makes the picture afterwards.
 */
final class WindowPicture {
    private static final String LOG_TAG = "WindowPicture";

    private WindowPicture() {
    }

    /** Main thread. {@code done} hears the picture on a thread of its own, or null where there is none. */
    static void take(@NonNull View root, float scale, @NonNull Consumer<Bitmap> done) {
        int width = Math.max(1, Math.round(root.getWidth() * scale)), height = Math.max(1, Math.round(root.getHeight() * scale));
        HandlerThread thread = new HandlerThread("window-picture");
        thread.start();
        Handler handler = new Handler(thread.getLooper());
        Consumer<Bitmap> end = bitmap -> {
            try {
                done.accept(bitmap);
            } finally {
                thread.quitSafely();
            }
        };
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && root.isHardwareAccelerated()) {
            new OnGpu(end).take(root, scale, width, height, handler);
            return;
        }
        Bitmap bitmap = null;
        try {
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            canvas.scale(scale, scale);
            root.draw(canvas);
        } catch (RuntimeException | OutOfMemoryError e) {
            Log.w(LOG_TAG, "No picture", e);
            bitmap = null;
        }
        Bitmap drawn = bitmap;
        handler.post(() -> end.accept(drawn));
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private static final class OnGpu {
        private static final long WAIT_MS = 3000L;
        @NonNull private final Consumer<Bitmap> mDone;
        @Nullable private HardwareRenderer mRenderer;
        @Nullable private ImageReader mReader;
        private boolean mEnded;

        OnGpu(@NonNull Consumer<Bitmap> done) {
            mDone = done;
        }

        void take(@NonNull View root, float scale, int width, int height, @NonNull Handler handler) {
            RenderNode node = new RenderNode("window-picture");
            node.setPosition(0, 0, width, height);
            try {
                RecordingCanvas canvas = node.beginRecording(width, height);
                try {
                    canvas.scale(scale, scale);
                    root.draw(canvas);
                } finally {
                    node.endRecording();
                }
                mReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 1,
                    HardwareBuffer.USAGE_GPU_COLOR_OUTPUT | HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE);
                mReader.setOnImageAvailableListener(this::landed, handler);
                mRenderer = new HardwareRenderer();
                mRenderer.setOpaque(false);
                mRenderer.setContentRoot(node);
                mRenderer.setSurface(mReader.getSurface());
                mRenderer.createRenderRequest().syncAndDraw();
                handler.postDelayed(() -> end(null), WAIT_MS);
            } catch (RuntimeException e) {
                Log.w(LOG_TAG, "No picture", e);
                handler.post(() -> end(null));
            }
        }

        private void landed(@NonNull ImageReader reader) {
            if (mEnded) return;
            Bitmap copy = null;
            try (Image image = reader.acquireLatestImage()) {
                HardwareBuffer buffer = image == null ? null : image.getHardwareBuffer();
                if (buffer == null) return;
                Bitmap drawn = Bitmap.wrapHardwareBuffer(buffer, ColorSpace.get(ColorSpace.Named.SRGB));
                if (drawn != null) copy = drawn.copy(Bitmap.Config.ARGB_8888, false);
                buffer.close();
            } catch (RuntimeException | OutOfMemoryError e) {
                Log.w(LOG_TAG, "No picture", e);
            }
            end(copy);
        }

        private void end(@Nullable Bitmap bitmap) {
            if (mEnded) return;
            mEnded = true;
            if (mRenderer != null) mRenderer.destroy();
            if (mReader != null) mReader.close();
            mDone.accept(bitmap);
        }
    }
}
