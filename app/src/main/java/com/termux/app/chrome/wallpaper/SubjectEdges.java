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
     * Turns {@code subject} (the photo, opaque, over {@code bounds} in the frame's pixels) into the
     * subject's own colour, straight, so drawn through the matte afterwards its edge carries none
     * of the old background: the matte ({@code mask}, placed by {@code maskToFrame}) says how much
     * of each pixel is the subject, and the plate ({@code plate}, a software picture over
     * {@code plateBounds} at the frame's scale) what stood behind it.
     */
    @WorkerThread
    public static void unmix(@NonNull Bitmap subject, @NonNull Rect bounds, @NonNull Bitmap plate,
                             @NonNull Rect plateBounds, @NonNull Bitmap mask, @NonNull Matrix maskToFrame) {
        int w = subject.getWidth();
        int h = subject.getHeight();
        int n = w * h;
        Bitmap matte = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8);
        try {
            Matrix toSubject = new Matrix(maskToFrame);
            toSubject.postTranslate(-bounds.left, -bounds.top);
            new Canvas(matte).drawBitmap(mask, toSubject, new Paint(Paint.FILTER_BITMAP_FLAG));
            int[] alpha = new int[n];
            matte.getPixels(alpha, 0, w, 0, 0, w, h);
            for (int i = 0; i < n; i++) alpha[i] >>>= 24;
            int[] behind = new int[n];
            // The plate over the subject's pixels, one to one where they overlap; nothing elsewhere.
            Bitmap placed = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            try {
                Canvas canvas = new Canvas(placed);
                canvas.drawBitmap(plate, null, new Rect(plateBounds.left - bounds.left,
                    plateBounds.top - bounds.top, plateBounds.right - bounds.left,
                    plateBounds.bottom - bounds.top), new Paint(Paint.FILTER_BITMAP_FLAG));
                placed.getPixels(behind, 0, w, 0, 0, w, h);
            } finally {
                placed.recycle();
            }
            // getPixels answers straight colour; the formula takes the plate premultiplied.
            for (int i = 0; i < n; i++) {
                int c = behind[i];
                int a = c >>> 24;
                if (a == 255) continue;
                behind[i] = (a << 24) | ((((c >> 16) & 0xFF) * a / 255) << 16)
                    | ((((c >> 8) & 0xFF) * a / 255) << 8) | ((c & 0xFF) * a / 255);
            }
            int[] image = new int[n];
            subject.getPixels(image, 0, w, 0, 0, w, h);
            SubjectUnmix.toStraight(image, behind, alpha, n);
            subject.setPixels(image, 0, w, 0, 0, w, h);
        } finally {
            matte.recycle();
        }
    }
}
