package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;

import com.termux.app.wall.SubjectUnmix;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.GraphicsMode;

/**
 * The software edge unmix ({@link SubjectEdges#unmix}) worked a strip of rows at a time gives
 * the same picture as the whole subject worked at once.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SubjectEdgesTest {

    private static final int W = 41;
    /** Taller than two strips, so the edge crosses strip boundaries. */
    private static final int H = SubjectEdges.STRIP_ROWS * 2 + 23;

    /** A photo of varied colour over the subject's bounds. */
    private static Bitmap photo() {
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                b.setPixel(x, y, 0xFF000000 | ((x * 6) << 16) | ((y * 255 / H) << 8) | ((x + y) * 3 & 0xFF));
            }
        }
        return b;
    }

    /** A matte at half the frame's scale: a soft-edged disc, so most strips hold an edge and some none. */
    private static Bitmap mask() {
        int w = W / 2 + 1;
        int h = H / 2 + 1;
        Bitmap m = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8);
        float cx = w / 2f;
        float cy = h * 0.55f;
        float r = Math.min(w, h) * 0.4f;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float d = (float) Math.hypot(x - cx, (y - cy) * 0.5f);
                int a = Math.max(0, Math.min(255, Math.round((r - d) * 40f + 128f)));
                m.setPixel(x, y, a << 24);
            }
        }
        return m;
    }

    /** A plate narrower than the subject, half see-through in part, over part of its bounds. */
    private static Bitmap plate() {
        Bitmap p = Bitmap.createBitmap(30, 90, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < p.getHeight(); y++) {
            for (int x = 0; x < p.getWidth(); x++) {
                int a = y < 30 ? 128 : 255;
                p.setPixel(x, y, (a << 24) | (200 << 16) | ((x * 8) << 8) | (y * 2));
            }
        }
        return p;
    }

    /** The whole subject at once, as {@link SubjectEdges#unmix} did before it worked in strips. */
    private static void wholeAtOnce(Bitmap subject, Rect bounds, Bitmap plate, Rect plateBounds,
                                    Bitmap mask, Matrix maskToFrame) {
        int w = subject.getWidth();
        int h = subject.getHeight();
        int n = w * h;
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        Bitmap matte = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8);
        Matrix toSubject = new Matrix(maskToFrame);
        toSubject.postTranslate(-bounds.left, -bounds.top);
        new Canvas(matte).drawBitmap(mask, toSubject, paint);
        int[] alpha = new int[n];
        matte.getPixels(alpha, 0, w, 0, 0, w, h);
        for (int i = 0; i < n; i++) alpha[i] >>>= 24;
        Bitmap placed = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        new Canvas(placed).drawBitmap(plate, null, new Rect(plateBounds.left - bounds.left,
            plateBounds.top - bounds.top, plateBounds.right - bounds.left,
            plateBounds.bottom - bounds.top), paint);
        int[] behind = new int[n];
        placed.getPixels(behind, 0, w, 0, 0, w, h);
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
    }

    @Test public void stripsGiveTheWholePicturesAnswer() {
        Rect bounds = new Rect(7, 11, 7 + W, 11 + H);
        Rect plateBounds = new Rect(12, 20, 12 + 30, 20 + 90);
        Matrix maskToFrame = new Matrix();
        maskToFrame.setScale(2f, 2f);
        maskToFrame.postTranslate(bounds.left, bounds.top);
        Bitmap mask = mask();
        Bitmap plate = plate();

        Bitmap strips = photo();
        Bitmap whole = photo();
        SubjectEdges.unmix(strips, bounds, plate, plateBounds, mask, maskToFrame);
        wholeAtOnce(whole, bounds, plate, plateBounds, mask, maskToFrame);

        int[] a = new int[W * H];
        int[] b = new int[W * H];
        strips.getPixels(a, 0, W, 0, 0, W, H);
        whole.getPixels(b, 0, W, 0, 0, W, H);
        int[] untouched = new int[W * H];
        photo().getPixels(untouched, 0, W, 0, 0, W, H);
        int changed = 0;
        for (int i = 0; i < a.length; i++) if (b[i] != untouched[i]) changed++;
        // The case must hold edge pixels for the comparison to mean anything.
        assertEquals("the edge changes pixels", true, changed > W);
        assertArrayEquals(b, a);
    }

    /**
     * A matte placed by a fractional scale and offset, as a real one is: each strip samples it
     * where the whole picture does, so no channel differs by more than rounding's one step.
     */
    @Test public void stripsMatchUnderAFractionalMaskTransform() {
        Rect bounds = new Rect(3, 5, 3 + W, 5 + H);
        Rect plateBounds = new Rect(10, 17, 10 + 31, 17 + 93);
        Matrix maskToFrame = new Matrix();
        maskToFrame.setScale(1.937f, 2.113f);
        maskToFrame.postTranslate(bounds.left + 0.37f, bounds.top - 0.61f);
        Bitmap strips = photo();
        Bitmap whole = photo();
        SubjectEdges.unmix(strips, bounds, plate(), plateBounds, mask(), maskToFrame);
        wholeAtOnce(whole, bounds, plate(), plateBounds, mask(), maskToFrame);
        int[] a = new int[W * H];
        int[] b = new int[W * H];
        strips.getPixels(a, 0, W, 0, 0, W, H);
        whole.getPixels(b, 0, W, 0, 0, W, H);
        int worst = 0;
        for (int i = 0; i < a.length; i++) {
            for (int shift = 0; shift <= 24; shift += 8) {
                worst = Math.max(worst, Math.abs(((a[i] >>> shift) & 0xFF) - ((b[i] >>> shift) & 0xFF)));
            }
        }
        assertEquals("the most any channel differs", true, worst <= 1);
    }

    @Test public void aSubjectShorterThanAStripIsWorkedWhole() {
        Rect bounds = new Rect(0, 0, W, 20);
        Rect plateBounds = new Rect(0, 0, W, 20);
        Matrix maskToFrame = new Matrix();
        maskToFrame.setScale(2f, 0.4f);
        Bitmap strips = Bitmap.createBitmap(photo(), 0, 0, W, 20);
        Bitmap whole = Bitmap.createBitmap(photo(), 0, 0, W, 20);
        SubjectEdges.unmix(strips, bounds, plate(), plateBounds, mask(), maskToFrame);
        wholeAtOnce(whole, bounds, plate(), plateBounds, mask(), maskToFrame);
        int[] a = new int[W * 20];
        int[] b = new int[W * 20];
        strips.getPixels(a, 0, W, 0, 0, W, 20);
        whole.getPixels(b, 0, W, 0, 0, W, 20);
        assertArrayEquals(b, a);
    }
}
