package com.termux.app.chrome.wallpaper;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import com.termux.app.wall.SubjectUnmix;

/**
 * The subject's edge unmixed in software ({@link SubjectUnmix}), for the pictures drawn off the
 * live screen: glass's composed frame and the shader wallpaper's front. The live screen does the
 * same in its shader ({@link SubjectPaint}).
 */
public final class SubjectEdges {
    private SubjectEdges() {}

    /**
     * Rows unmixed at a time: the work's pictures are one strip tall, so a frame redrawn every
     * minute (glass's, while the clock runs) allocates about 17 bytes per pixel of one strip,
     * not of the whole subject.
     */
    static final int STRIP_ROWS = 64;

    /**
     * Turns {@code subject} (the photo, opaque, over {@code bounds} in the frame's pixels) into the
     * subject's own colour, straight, so drawn through the matte afterwards its edge carries none
     * of the old background: the matte ({@code mask}, placed by {@code maskToFrame}) says how much
     * of each pixel is the subject, and the plate ({@code plate}, a software picture over
     * {@code plateBounds} at the frame's scale) what stood behind it. Worked a strip of rows at a
     * time; a strip with no edge in it (every pixel wholly the subject or wholly not) is left as
     * it is.
     */
    @WorkerThread
    public static void unmix(@NonNull Bitmap subject, @NonNull Rect bounds, @NonNull Bitmap plate,
                             @NonNull Rect plateBounds, @NonNull Bitmap mask, @NonNull Matrix maskToFrame) {
        int w = subject.getWidth();
        int h = subject.getHeight();
        if (w <= 0 || h <= 0) return;
        int rows = Math.min(h, STRIP_ROWS);
        int n = w * rows;
        Bitmap matte = Bitmap.createBitmap(w, rows, Bitmap.Config.ALPHA_8);
        Bitmap placed = Bitmap.createBitmap(w, rows, Bitmap.Config.ARGB_8888);
        try {
            Canvas matteCanvas = new Canvas(matte);
            Canvas placedCanvas = new Canvas(placed);
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
            Matrix toStrip = new Matrix();
            Rect plateAt = new Rect();
            int[] alpha = new int[n];
            int[] behind = new int[n];
            int[] image = new int[n];
            for (int top = 0; top < h; top += rows) {
                int strip = Math.min(rows, h - top);
                int count = w * strip;
                // The matte over this strip's pixels.
                matte.eraseColor(0);
                toStrip.set(maskToFrame);
                toStrip.postTranslate(-bounds.left, -bounds.top - top);
                matteCanvas.drawBitmap(mask, toStrip, paint);
                matte.getPixels(alpha, 0, w, 0, 0, w, strip);
                boolean edge = false;
                for (int i = 0; i < count; i++) {
                    int a = alpha[i] >>> 24;
                    alpha[i] = a;
                    edge |= a > 0 && a < 255;
                }
                if (!edge) continue;
                // The plate over the strip's pixels, one to one where they overlap; nothing elsewhere.
                placed.eraseColor(0);
                plateAt.set(plateBounds.left - bounds.left, plateBounds.top - bounds.top - top,
                    plateBounds.right - bounds.left, plateBounds.bottom - bounds.top - top);
                placedCanvas.drawBitmap(plate, null, plateAt, paint);
                placed.getPixels(behind, 0, w, 0, 0, w, strip);
                // getPixels answers straight colour; the formula takes the plate premultiplied.
                for (int i = 0; i < count; i++) {
                    int c = behind[i];
                    int a = c >>> 24;
                    if (a == 255) continue;
                    behind[i] = (a << 24) | ((((c >> 16) & 0xFF) * a / 255) << 16)
                        | ((((c >> 8) & 0xFF) * a / 255) << 8) | ((c & 0xFF) * a / 255);
                }
                subject.getPixels(image, 0, w, 0, top, w, strip);
                SubjectUnmix.toStraight(image, behind, alpha, count);
                subject.setPixels(image, 0, w, 0, top, w, strip);
            }
        } finally {
            matte.recycle();
            placed.recycle();
        }
    }
}
