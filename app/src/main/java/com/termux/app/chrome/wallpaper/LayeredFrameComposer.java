package com.termux.app.chrome.wallpaper;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.Shader;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.wall.LayeredGlassFrame;

/**
 * Draws a Layered photo's layers, parted as a {@link LayeredGlassFrame} key says, onto a capture
 * of the photo: the picture glass's shared frame is re-cut from on a page where they part (ticket
 * 473), and, while the wallpaper clock is on, on every page once a minute (ticket 471). The same
 * draws the wallpaper's own view makes ({@code WallpaperBackdropView#drawLayers}), made once, off
 * the main thread: the background (the photo with the patch over the subject's place) at its
 * offset, the wallpaper clock at the background's, then the subject (the photo through the mask)
 * at its own. With no subject (an empty mask) the clock is drawn on top.
 */
public final class LayeredFrameComposer {

    private LayeredFrameComposer() {}

    /**
     * {@link #compose(Bitmap, Rect, LayeredPhotoPictures, WallpaperClockArt, long)} without a
     * clock.
     */
    @WorkerThread
    @Nullable
    public static Bitmap compose(@NonNull Bitmap frame, @NonNull Rect frameRect,
                                 @NonNull LayeredPhotoPictures pictures, long key) {
        return compose(frame, frameRect, pictures, null, key);
    }

    /**
     * Worker thread. Composes onto {@code frame}, a fresh mutable capture of {@code frameRect} at
     * the frame's size, and returns it (or a new bitmap when the background itself moves); null
     * when there is nothing to draw, the pictures are gone, made for another frame, or cannot be
     * read, and glass keeps the frame it has.
     *
     * @param pictures the subject's pictures, or null when the mask is empty
     * @param clock    the wallpaper clock, configured, timed and boxed in {@code frame}'s pixels;
     *                 null without one
     */
    @WorkerThread
    @Nullable
    public static Bitmap compose(@NonNull Bitmap frame, @NonNull Rect frameRect,
                                 @Nullable LayeredPhotoPictures pictures,
                                 @Nullable WallpaperClockArt clock, long key) {
        if (key == LayeredGlassFrame.FLAT || !frame.isMutable()) return null;
        if (pictures == null && clock == null) return null;
        int width = frame.getWidth();
        int height = frame.getHeight();
        Rect bounds = null;
        if (pictures != null) {
            if (!pictures.fitsFrame(width, height)) return null;
            bounds = new Rect(pictures.subjectBounds);
            if (!bounds.intersect(0, 0, width, height)) return null;
        }
        // The offsets are screen pixels; the capture is the frame rect at its own size.
        float scaleX = frameRect.width() > 0 ? (float) width / frameRect.width() : 1f;
        float scaleY = frameRect.height() > 0 ? (float) height / frameRect.height() : 1f;
        float backgroundX = LayeredGlassFrame.backgroundX(key) * scaleX;
        float backgroundY = LayeredGlassFrame.backgroundY(key) * scaleY;
        float subjectX = LayeredGlassFrame.subjectX(key) * scaleX;
        float subjectY = LayeredGlassFrame.subjectY(key) * scaleY;

        Bitmap patch = null;
        Bitmap mask = null;
        Bitmap subject = null;
        Bitmap out = null;
        boolean done = false;
        try {
            if (pictures != null) {
                // Copied under the pictures' lock: the main thread recycles them under the same
                // lock when the wallpaper changes, so it never recycles one this is reading.
                synchronized (pictures) {
                    if (!pictures.usable()) return null;
                    patch = readable(pictures.patch);
                    mask = readable(pictures.mask);
                }
                if (patch == null || mask == null) return null;
                // The subject's pixels, before the patch covers their place, with the old
                // background taken out of their edge (SubjectUnmix, as the live screen draws it).
                subject = Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888);
                new Canvas(subject).drawBitmap(frame, -bounds.left, -bounds.top, null);
                SubjectEdges.unmix(subject, bounds, patch, pictures.subjectBounds, mask, pictures.maskToFrame);
            }

            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
            if (backgroundX == 0f && backgroundY == 0f) {
                out = frame;
            } else {
                // Drawing a bitmap onto itself shifted is undefined: the background moves into a
                // new one. Tilt and the entrance (later tickets) are the only ways it moves at rest.
                out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                Canvas moved = new Canvas(out);
                moved.drawBitmap(frame, -backgroundX, backgroundY, paint);
            }
            Canvas canvas = new Canvas(out);
            int save = canvas.save();
            canvas.translate(-backgroundX, backgroundY);
            if (pictures != null) canvas.drawBitmap(patch, null, pictures.subjectBounds, paint);
            // The clock rides with the background: the layer policy's clock offset at rest.
            if (clock != null) clock.draw(canvas);
            canvas.restoreToCount(save);

            if (pictures != null) {
                Matrix subjectMatrix = new Matrix();
                subjectMatrix.setTranslate(bounds.left, bounds.top);
                BitmapShader subjectShader = new BitmapShader(subject, Shader.TileMode.CLAMP,
                    Shader.TileMode.CLAMP);
                subjectShader.setLocalMatrix(subjectMatrix);
                BitmapShader maskShader = new BitmapShader(mask, Shader.TileMode.CLAMP,
                    Shader.TileMode.CLAMP);
                maskShader.setLocalMatrix(pictures.maskToFrame);
                Paint subjectPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
                subjectPaint.setShader(new ComposeShader(subjectShader, maskShader,
                    PorterDuff.Mode.DST_IN));
                canvas.translate(-subjectX, subjectY);
                canvas.drawRect(bounds, subjectPaint);
            }
            done = true;
            return out;
        } finally {
            if (pictures != null) {
                if (patch != null && patch != pictures.patch) patch.recycle();
                if (mask != null && mask != pictures.mask) mask.recycle();
            }
            if (subject != null) subject.recycle();
            if (!done && out != null && out != frame) out.recycle();
        }
    }

    /**
     * A software copy of {@code bitmap} this job owns: a software canvas cannot draw a HARDWARE
     * bitmap, and the pictures' own may be recycled once the lock is let go.
     */
    @Nullable
    private static Bitmap readable(@NonNull Bitmap bitmap) {
        if (bitmap.isRecycled()) return null;
        Bitmap.Config config = bitmap.getConfig() == Bitmap.Config.HARDWARE
            || bitmap.getConfig() == null ? Bitmap.Config.ARGB_8888 : bitmap.getConfig();
        return bitmap.copy(config, false);
    }
}
