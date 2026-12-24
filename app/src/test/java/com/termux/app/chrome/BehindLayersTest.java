package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Picture;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.wallpaper.BehindScene;
import com.termux.app.chrome.wallpaper.BehindWidget;
import com.termux.app.chrome.wallpaper.LayeredFrameComposer;
import com.termux.app.chrome.wallpaper.LayeredPhotoPictures;
import com.termux.app.wall.BehindBox;
import com.termux.app.wall.LayeredGlassFrame;
import com.termux.app.wall.LayeredPhotoLayers;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The widget behind a Layered photo's subject (ADR 0064): in the wallpaper's own view its picture
 * draws after the background and before the subject, on top with no subject, not at all with none;
 * the view and glass's composer place it from one answer; and in the composed frame the subject
 * hides the part of the widget it covers.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.Q, application = Application.class)
public class BehindLayersTest {

    private static final Rect FRAME = new Rect(0, 0, 300, 400);
    /** The home view inside the frame: the frame less 60 px of reach to its right. */
    private static final float[] HOME = {0f, 0f, 240f, 400f};
    private static final BehindWidget WIDGET = BehindWidget.builtin("clock",
        Collections.<String, String>emptyMap(), 0.5f, 0.3f, 0.8f, 0.5f);

    private WallpaperBackdropView backdrop;
    private Bitmap frame;

    @Before
    public void setUp() {
        Application app = (Application) RuntimeEnvironment.getApplication();
        backdrop = new WallpaperBackdropView(app);
        backdrop.measure(View.MeasureSpec.makeMeasureSpec(240, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
        backdrop.layout(0, 0, 240, 400);
        frame = Bitmap.createBitmap(FRAME.width(), FRAME.height(), Bitmap.Config.ARGB_8888);
    }

    private static BehindScene scene() {
        return new BehindScene(WIDGET, HOME, FRAME.width(), FRAME.height());
    }

    /** A white picture of the widget, as the stage records it. */
    private static Picture white() {
        Picture picture = new Picture();
        Canvas canvas = picture.beginRecording(100, 50);
        canvas.drawColor(Color.WHITE);
        picture.endRecording();
        return picture;
    }

    private LayeredPhotoPictures pictures() {
        Bitmap mask = Bitmap.createBitmap(100, 200, Bitmap.Config.ALPHA_8);
        return new LayeredPhotoPictures("l1",
            Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888), mask, translate(70f, 100f),
            new Rect(70, 100, 170, 300), FRAME.width(), FRAME.height());
    }

    private static Matrix translate(float x, float y) {
        Matrix m = new Matrix();
        m.setTranslate(x, y);
        return m;
    }

    /** Names the view's draws: the frame, the patch, the widget's picture, the subject's rect. */
    private static final class Recorder extends Canvas {
        final List<String> ops = new ArrayList<>();
        @Nullable private final Bitmap mFrame;

        Recorder(@NonNull Bitmap frame) {
            super(Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888));
            mFrame = frame;
        }

        @Override public boolean isHardwareAccelerated() { return true; }

        @Override public void drawBitmap(@NonNull Bitmap bitmap, float left, float top,
                                         @Nullable Paint paint) {
            ops.add(bitmap == mFrame ? "frame" : "bitmap");
        }

        @Override public void drawBitmap(@NonNull Bitmap bitmap, @Nullable Rect src,
                                         @NonNull Rect dst, @Nullable Paint paint) {
            ops.add(bitmap == mFrame ? "frame" : "patch");
        }

        @Override public void drawRect(@NonNull Rect rect, @NonNull Paint paint) {
            ops.add(paint.getShader() != null ? "subject" : "dim");
        }

        @Override public void drawPicture(@NonNull Picture picture, @NonNull RectF dst) {
            ops.add("widget");
        }
    }

    private List<String> draw() {
        Recorder canvas = new Recorder(frame);
        backdrop.onDraw(canvas);
        return canvas.ops;
    }

    private void showWidget() {
        backdrop.showFrame(frame, FRAME, 0x80000000);
        backdrop.setBehind(scene(), white());
    }

    @Test
    public void atRestTheWidgetDrawsBetweenTheBackgroundAndTheSubject() {
        showWidget();
        backdrop.setLayeredPictures(pictures());
        assertEquals(java.util.Arrays.asList("frame", "patch", "widget", "subject", "dim"), draw());
    }

    @Test
    public void withNoSubjectTheWidgetDrawsOnTop() {
        showWidget();
        assertEquals(java.util.Arrays.asList("frame", "widget", "dim"), draw());
    }

    @Test
    public void withNothingBehindNothingMoreIsDrawn() {
        backdrop.showFrame(frame, FRAME, 0x80000000);
        backdrop.setLayeredPictures(pictures());
        backdrop.setBehind(null, null);
        assertEquals(java.util.Arrays.asList("frame", "dim"), draw());
    }

    @Test
    public void theViewAndGlassPlaceTheWidgetFromOneAnswer() {
        showWidget();
        float[] frameBox = new float[BehindBox.BOX_SIZE];
        // Glass's composer: the frame at its own size, origin 0.
        scene().boxInto(0f, 0f, 1f, 1f, frameBox);
        float[] policy = new float[BehindBox.BOX_SIZE];
        BehindBox.boxInto(HOME[0], HOME[1], HOME[2], HOME[3], WIDGET.across, WIDGET.height, WIDGET.width,
            WIDGET.shape, policy);
        RectF view = backdrop.behindBox();
        float[] viewBox = {view.left, view.top, view.right, view.bottom};
        for (int i = 0; i < BehindBox.BOX_SIZE; i++) {
            assertEquals("policy slot " + i, policy[i], frameBox[i], 1e-3f);
            // The view draws the frame at its own rect (the view's origin is the screen's).
            assertEquals("view slot " + i, frameBox[i], viewBox[i], 1e-3f);
        }
        // Centred on Home page 1's screen, not on the wider frame.
        assertEquals(120f, view.centerX(), 1e-3f);
    }

    /**
     * The wallpaper cut with other margins: the widget stands on the old cut as it did, whether it
     * goes as the new cut is asked for and is back before it (the app), or takes its new place at
     * once (edit mode's preview).
     */
    @Test
    public void theWidgetKeepsItsPlaceWhileTheOldCutStandsIn() {
        Rect narrow = new Rect(0, 0, 240, 400);
        BehindScene there = new BehindScene(WIDGET, HOME, narrow.width(), narrow.height());
        for (boolean goes : new boolean[] {true, false}) {
            showWidget();
            RectF stood = new RectF(backdrop.behindBox());
            backdrop.setBehind(goes ? null : there, goes ? null : white());
            backdrop.showFrame(null, narrow, 0x80000000);
            if (goes) backdrop.setBehind(there, white());
            assertEquals(stood, backdrop.behindBox());
            backdrop.showFrame(Bitmap.createBitmap(240, 400, Bitmap.Config.ARGB_8888), narrow, 0x80000000);
            assertEquals("nor does it move as the new one lands", stood, backdrop.behindBox());
            backdrop.setBehind(null, null);
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void inTheComposedFrameTheSubjectHidesTheWidget() {
        int ground = Color.rgb(20, 30, 200);
        int subjectColour = Color.rgb(200, 20, 20);
        Bitmap photo = Bitmap.createBitmap(FRAME.width(), FRAME.height(), Bitmap.Config.ARGB_8888);
        photo.eraseColor(ground);
        // The subject stands over the left half of the widget's box.
        float[] box = new float[BehindBox.BOX_SIZE];
        scene().boxInto(0f, 0f, 1f, 1f, box);
        RectF boxF = new RectF(box[0], box[1], box[2], box[3]);
        Rect subject = new Rect(0, Math.round(box[1]) - 10, Math.round(boxF.centerX()), Math.round(box[3]) + 10);
        new Canvas(photo).drawRect(subject, paint(subjectColour));
        Bitmap mask = Bitmap.createBitmap(subject.width(), subject.height(), Bitmap.Config.ALPHA_8);
        mask.eraseColor(Color.BLACK);
        Bitmap patch = Bitmap.createBitmap(subject.width(), subject.height(), Bitmap.Config.ARGB_8888);
        patch.eraseColor(ground);
        LayeredPhotoPictures layers = new LayeredPhotoPictures("l1", patch, mask,
            translate(subject.left, subject.top), new Rect(subject), FRAME.width(), FRAME.height());

        float[] rest = new float[LayeredPhotoLayers.OUT_SIZE];
        LayeredPhotoLayers.writeRest(rest);
        long key = LayeredGlassFrame.keyFor(rest, true, LayeredGlassFrame.behindStamp(true, 1));

        Bitmap composed = LayeredFrameComposer.compose(photo.copy(Bitmap.Config.ARGB_8888, true), FRAME,
            layers, white(), boxF, key);
        assertNotNull(composed);
        int whiteInSubject = 0;
        int whiteBeside = 0;
        for (int y = Math.round(box[1]) + 1; y < Math.round(box[3]) - 1; y++) {
            for (int x = Math.round(box[0]) + 1; x < Math.round(box[2]) - 1; x++) {
                boolean white = Color.red(composed.getPixel(x, y)) > 240
                    && Color.blue(composed.getPixel(x, y)) > 240;
                if (x < subject.right) whiteInSubject += white ? 1 : 0;
                else whiteBeside += white ? 1 : 0;
            }
        }
        assertTrue("the widget shows beside the subject", whiteBeside > 0);
        assertEquals("the subject hides the widget it covers", 0, whiteInSubject);

        // With an empty mask (no pictures) the widget is on top everywhere.
        Bitmap onTop = LayeredFrameComposer.compose(photo.copy(Bitmap.Config.ARGB_8888, true), FRAME,
            null, white(), boxF, key);
        assertNotNull(onTop);
        int c = onTop.getPixel(Math.round(box[0]) + 2, Math.round(boxF.centerY()));
        assertTrue("on top, the widget crosses the subject's place", Color.red(c) > 240 && Color.blue(c) > 240);
        // With nothing behind and no pictures there is nothing to compose.
        assertNull(LayeredFrameComposer.compose(photo.copy(Bitmap.Config.ARGB_8888, true), FRAME,
            null, null, null, key));
    }

    private static Paint paint(int colour) {
        Paint paint = new Paint();
        paint.setColor(colour);
        return paint;
    }
}
