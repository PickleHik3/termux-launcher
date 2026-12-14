package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.wallpaper.LayeredPhotoPictures;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * A Layered photo in the wallpaper's own view: at rest it draws exactly what a plain photo draws;
 * off its rest, the background (the frame with the patch over the subject's place), then the
 * subject through the mask, each at its offset, then the dim.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WallpaperBackdropViewLayersTest {

    private static final Rect FRAME = new Rect(0, 0, 150, 200);
    private static final int DIM = 0x80000000;

    private WallpaperBackdropView backdrop;
    private Bitmap frame;
    private LayeredPhotoPictures layers;
    private final WallpaperParallax parallax = new WallpaperParallax();

    @Before
    public void setUp() {
        backdrop = new WallpaperBackdropView((Application) RuntimeEnvironment.getApplication());
        backdrop.measure(View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY));
        backdrop.layout(0, 0, 100, 200);
        frame = Bitmap.createBitmap(FRAME.width(), FRAME.height(), Bitmap.Config.ARGB_8888);
        layers = new LayeredPhotoPictures("l1",
            Bitmap.createBitmap(FRAME.width(), FRAME.height(), Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(75, 100, Bitmap.Config.ALPHA_8), scale(2f),
            new Rect(40, 60, 90, 180), FRAME.width(), FRAME.height());
        backdrop.setParallax(parallax);
        parallax.setOffsetPx(30f);
    }

    private static Matrix scale(float s) {
        Matrix m = new Matrix();
        m.setScale(s, s);
        return m;
    }

    /** Records the draws, each with the translation it was made at. */
    private static final class Recorder extends Canvas {
        final List<String> ops = new ArrayList<>();
        final List<Paint> paints = new ArrayList<>();
        private final boolean mHardware;
        private final Deque<float[]> mStack = new ArrayDeque<>();
        private float mX, mY;
        @Nullable private Bitmap mFrame, mBackground;

        Recorder(boolean hardware) {
            mHardware = hardware;
        }

        Recorder naming(@NonNull Bitmap frame, @NonNull Bitmap background) {
            mFrame = frame;
            mBackground = background;
            return this;
        }

        private String name(Bitmap bitmap) {
            return bitmap == mFrame ? "frame" : bitmap == mBackground ? "patch" : "bitmap";
        }

        @Override public boolean isHardwareAccelerated() { return mHardware; }

        @Override public int save() {
            mStack.push(new float[] {mX, mY});
            return mStack.size();
        }

        @Override public void restoreToCount(int count) {
            while (mStack.size() >= count && !mStack.isEmpty()) {
                float[] at = mStack.pop();
                mX = at[0];
                mY = at[1];
            }
        }

        @Override public void translate(float dx, float dy) {
            mX += dx;
            mY += dy;
        }

        @Override public void drawBitmap(@NonNull Bitmap bitmap, float left, float top,
                                         @Nullable Paint paint) {
            ops.add(name(bitmap) + " at " + (mX + left) + "," + (mY + top));
            paints.add(paint);
        }

        @Override public void drawBitmap(@NonNull Bitmap bitmap, @Nullable Rect src,
                                         @NonNull Rect dst, @Nullable Paint paint) {
            ops.add(name(bitmap) + " into " + dst.toShortString() + " at " + mX + "," + mY);
            paints.add(paint);
        }

        @Override public void drawRect(@NonNull Rect rect, @NonNull Paint paint) {
            ops.add("rect " + rect.toShortString() + " at " + mX + "," + mY);
            paints.add(paint);
        }
    }

    private Recorder draw(boolean hardware) {
        Recorder canvas = new Recorder(hardware).naming(frame, layers.patch);
        backdrop.onDraw(canvas);
        return canvas;
    }

    private List<String> plainDraw() {
        WallpaperBackdropView plain = new WallpaperBackdropView((Application) RuntimeEnvironment.getApplication());
        plain.measure(View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY));
        plain.layout(0, 0, 100, 200);
        plain.setParallax(parallax);
        plain.showFrame(frame, FRAME, DIM);
        Recorder canvas = new Recorder(true).naming(frame, layers.patch);
        plain.onDraw(canvas);
        return canvas.ops;
    }

    @Test
    public void atRestTheLayeredPhotoDrawsWhatThePhotoDraws() {
        backdrop.showFrame(frame, FRAME, DIM);
        backdrop.setLayeredPictures(layers);
        backdrop.setLayerOffsets(0f, 0f, 0f, 0f);
        List<String> ops = draw(true).ops;
        assertEquals(plainDraw(), ops);
        assertEquals(2, ops.size());
        assertEquals("frame at -30.0,0.0", ops.get(0));
    }

    @Test
    public void offItsRestTheBackgroundThenTheSubjectThenTheDim() {
        backdrop.showFrame(frame, FRAME, DIM);
        backdrop.setLayeredPictures(layers);
        backdrop.setLayerOffsets(0f, 0f, 12f, 0f);
        Recorder canvas = draw(true);
        assertEquals(4, canvas.ops.size());
        // The background at the pan alone (its offset is 0 while the row slides): the frame, then
        // the patch over the subject's place, never a second full picture.
        assertEquals("frame at -30.0,0.0", canvas.ops.get(0));
        assertEquals("patch into [40,60][90,180] at -30.0,0.0", canvas.ops.get(1));
        // The subject: the frame through the mask over its bounds, 12 px further along the pan.
        assertEquals("rect [40,60][90,180] at -42.0,0.0", canvas.ops.get(2));
        assertNotNull(canvas.paints.get(2).getShader());
        assertSame(ComposeShader.class, canvas.paints.get(2).getShader().getClass());
        // The dim, unpanned, last.
        assertEquals("rect [0,0][150,200] at 0.0,0.0", canvas.ops.get(3));
    }

    @Test
    public void theBackgroundsOwnOffsetMovesOnlyTheBackground() {
        backdrop.showFrame(frame, FRAME, DIM);
        backdrop.setLayeredPictures(layers);
        backdrop.setLayerOffsets(5f, 7f, 12f, -3f);
        Recorder canvas = draw(true);
        assertEquals("frame at -35.0,7.0", canvas.ops.get(0));
        assertEquals("patch into [40,60][90,180] at -35.0,7.0", canvas.ops.get(1));
        assertEquals("rect [40,60][90,180] at -42.0,-3.0", canvas.ops.get(2));
    }

    @Test
    public void aSoftwarePictureOfThePageGetsThePlainFrame() {
        backdrop.showFrame(frame, FRAME, DIM);
        backdrop.setLayeredPictures(layers);
        backdrop.setLayerOffsets(0f, 0f, 12f, 0f);
        List<String> ops = draw(false).ops;
        assertEquals("frame at -30.0,0.0", ops.get(0));
        assertEquals(2, ops.size());
    }

    @Test
    public void layersMadeForAnotherFrameAreNotDrawn() {
        Bitmap other = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        backdrop.showFrame(other, new Rect(0, 0, 100, 200), DIM);
        backdrop.setLayeredPictures(layers);
        backdrop.setLayerOffsets(0f, 0f, 12f, 0f);
        Recorder canvas = new Recorder(true).naming(other, layers.patch);
        backdrop.onDraw(canvas);
        assertEquals("frame at -30.0,0.0", canvas.ops.get(0));
        assertEquals(2, canvas.ops.size());
    }

    @Test
    public void takingThePicturesAwayGoesBackToThePlainFrame() {
        backdrop.showFrame(frame, FRAME, DIM);
        backdrop.setLayeredPictures(layers);
        backdrop.setLayerOffsets(0f, 0f, 12f, 0f);
        backdrop.setLayeredPictures(null);
        assertEquals(plainDraw(), draw(true).ops);
    }
}
