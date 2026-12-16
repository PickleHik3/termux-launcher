package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.LayeredStore;
import com.termux.app.chrome.wallpaper.LayeredFrameComposer;
import com.termux.app.chrome.wallpaper.LayeredPhotoPictures;
import com.termux.app.chrome.wallpaper.WallpaperClockArt;
import com.termux.app.chrome.wallpaper.WallpaperClockScene;
import com.termux.app.wall.LayeredGlassFrame;
import com.termux.app.wall.LayeredPhotoLayers;
import com.termux.app.wall.WallpaperClockPolicy;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.List;

/**
 * The wallpaper clock between a Layered photo's layers (ticket 471): in the wallpaper's own view it
 * draws after the background and before the subject, on top with no subject, not at all when off;
 * the view and glass's composer place it from one answer; and in the composed frame the subject
 * hides the part of the clock it covers.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.Q, application = Application.class)
public class WallpaperClockLayersTest {

    private static final Rect FRAME = new Rect(0, 0, 300, 400);
    /** The home view inside the frame: the frame less 60 px of reach to its right. */
    private static final float[] HOME = {0f, 0f, 240f, 400f};
    private static final LayeredStore.Clock CLOCK =
        new LayeredStore.Clock(true, "minimal", 0.8f, 0.3f, 0xFFFFFFFF, 0, true);
    private static final long WALL = 1_784_779_506_000L;

    private Application app;
    private WallpaperBackdropView backdrop;
    private Bitmap frame;

    @Before
    public void setUp() {
        app = (Application) RuntimeEnvironment.getApplication();
        backdrop = new WallpaperBackdropView(app);
        backdrop.measure(View.MeasureSpec.makeMeasureSpec(240, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
        backdrop.layout(0, 0, 240, 400);
        frame = Bitmap.createBitmap(FRAME.width(), FRAME.height(), Bitmap.Config.ARGB_8888);
    }

    private static WallpaperClockScene scene() {
        return new WallpaperClockScene(CLOCK, 0xFFFFFFFF, HOME, FRAME.width(), FRAME.height());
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

    /** Names the view's draws: the frame, the patch, the subject's rect, and the clock's strokes. */
    private static final class Recorder extends Canvas {
        final List<String> ops = new ArrayList<>();
        @Nullable private Bitmap mFrame;

        Recorder(@NonNull Bitmap frame) {
            // A real target, so the saves, translations and clips the faces make have somewhere to go.
            super(Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888));
            mFrame = frame;
        }

        private void clock() {
            if (ops.isEmpty() || !ops.get(ops.size() - 1).equals("clock")) ops.add("clock");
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

        @Override public void drawRect(@NonNull RectF rect, @NonNull Paint paint) { clock(); }
        @Override public void drawRect(float l, float t, float r, float b, @NonNull Paint paint) { clock(); }
        @Override public void drawRoundRect(@NonNull RectF rect, float rx, float ry, @NonNull Paint paint) { clock(); }
        @Override public void drawRoundRect(float l, float t, float r, float b, float rx, float ry,
                                            @NonNull Paint paint) { clock(); }
        @Override public void drawPath(@NonNull Path path, @NonNull Paint paint) { clock(); }
        @Override public void drawCircle(float cx, float cy, float radius, @NonNull Paint paint) { clock(); }
        @Override public void drawLine(float a, float b, float c, float d, @NonNull Paint paint) { clock(); }
        @Override public void drawText(@NonNull String text, float x, float y, @NonNull Paint paint) { clock(); }
        @Override public void drawText(@NonNull char[] text, int index, int count, float x, float y,
                                       @NonNull Paint paint) { clock(); }
        @Override public void drawText(@NonNull String text, int start, int end, float x, float y,
                                       @NonNull Paint paint) { clock(); }
        @Override public void drawText(@NonNull CharSequence text, int start, int end, float x, float y,
                                       @NonNull Paint paint) { clock(); }
    }

    private List<String> draw() {
        Recorder canvas = new Recorder(frame);
        backdrop.onDraw(canvas);
        return canvas.ops;
    }

    private void showClock() {
        backdrop.showFrame(frame, FRAME, 0x80000000);
        backdrop.setWallpaperClock(scene());
        backdrop.setClockTime(WALL, true);
    }

    @Test
    public void atRestTheClockDrawsBetweenTheBackgroundAndTheSubject() {
        showClock();
        backdrop.setLayeredPictures(pictures());
        assertEquals(java.util.Arrays.asList("frame", "patch", "clock", "subject", "dim"), draw());
    }

    @Test
    public void withNoSubjectTheClockDrawsOnTop() {
        showClock();
        assertEquals(java.util.Arrays.asList("frame", "clock", "dim"), draw());
    }

    @Test
    public void withTheClockOffNothingMoreIsDrawn() {
        backdrop.showFrame(frame, FRAME, 0x80000000);
        backdrop.setLayeredPictures(pictures());
        backdrop.setWallpaperClock(null);
        assertEquals(java.util.Arrays.asList("frame", "dim"), draw());
    }

    /**
     * The empty Home page's hint asks this each frame. The entrance fades the clock in from alpha
     * 0, and a hint let through for those frames flashed on every unlock.
     */
    @Test
    public void theClockCountsAsShowingThroughTheEntrance() {
        showClock();
        assertTrue(backdrop.clockShowing());
        backdrop.setClockPlacement(0f, 0f, 0f);
        assertTrue("the entrance's first frame", backdrop.clockShowing());
    }

    @Test
    public void theClockDoesNotShowWhenOffOrWhenTheViewIsHidden() {
        showClock();
        backdrop.setVisibility(View.INVISIBLE);
        assertFalse(backdrop.clockShowing());
        backdrop.setVisibility(View.VISIBLE);
        backdrop.setWallpaperClock(null);
        assertFalse(backdrop.clockShowing());
    }

    @Test
    public void theViewAndGlassPlaceTheClockFromOneAnswer() {
        showClock();
        float[] frameBoxes = new float[WallpaperClockPolicy.OUT_SIZE];
        // Glass's composer: the frame at its own size, origin 0.
        scene().boxesInto(0f, 0f, 1f, 1f, frameBoxes);
        float[] policy = new float[WallpaperClockPolicy.OUT_SIZE];
        WallpaperClockPolicy.boxesInto(HOME[0], HOME[1], HOME[2], HOME[3], CLOCK.size, CLOCK.height,
            CLOCK.date, policy);
        float[] view = backdrop.clockBoxes();
        for (int i = 0; i < WallpaperClockPolicy.OUT_SIZE; i++) {
            assertEquals("policy slot " + i, policy[i], frameBoxes[i], 1e-3f);
            // The view draws the frame at its own rect (the view's origin is the screen's).
            assertEquals("view slot " + i, frameBoxes[i], view[i], 1e-3f);
        }
        // Centred on Home page 1's screen, not on the wider frame.
        assertEquals(120f, (view[0] + view[2]) / 2f, 1e-3f);
    }

    @Test
    public void theWallpaperClockOffersTheWidgetsEightFacesAndKeepsSavedIds() {
        assertEquals(com.termux.app.launcher.widget.builtin.ClockFace.values().length,
            WallpaperClockArt.FACES.length);
        assertEquals(8, WallpaperClockArt.FACES.length);
        for (String old : new String[] {"minimal", "slab", "flip", "lcd", "led", "tape"}) {
            assertEquals(old, WallpaperClockArt.faceOf(old).key);
        }
        assertEquals(com.termux.app.launcher.widget.builtin.ClockFace.MINIMAL,
            WallpaperClockArt.faceOf("sundial"));
        assertEquals(com.termux.app.launcher.widget.builtin.ClockFace.MINIMAL,
            WallpaperClockArt.faceOf(null));
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void everyFaceDrawsIntoTheWallpaperBox() {
        float[] boxes = new float[WallpaperClockPolicy.OUT_SIZE];
        WallpaperClockPolicy.boxesInto(0f, 0f, 1080f, 2412f, 0.8f, 0.3f, false, boxes);
        for (com.termux.app.launcher.widget.builtin.ClockFace face : WallpaperClockArt.FACES) {
            WallpaperClockArt art = new WallpaperClockArt(app);
            art.configure(new LayeredStore.Clock(true, face.key, 0.8f, 0.3f, Color.WHITE, 0, false),
                Color.WHITE, Color.rgb(30, 40, 60), true);
            art.setTime(WALL);
            art.setBoxes(boxes);
            assertTrue(face + " is ready", art.ready());
            assertEquals(face, art.face());
            Bitmap out = Bitmap.createBitmap(1080, 1200, Bitmap.Config.ARGB_8888);
            art.draw(new Canvas(out));
            int inked = 0;
            for (int y = 0; y < out.getHeight(); y += 4) {
                for (int x = 0; x < out.getWidth(); x += 4) {
                    if (Color.alpha(out.getPixel(x, y)) != 0) inked++;
                }
            }
            assertTrue(face + " paints the box", inked > 0);
        }
    }

    @Test
    public void theFacesGroundIsThePhotoVeiledAwayFromTheInk() {
        int photo = Color.rgb(120, 140, 160);
        int ground = WallpaperClockPolicy.groundFor(photo, Color.WHITE);
        assertTrue("darker under a light ink",
            WallpaperClockPolicy.luminance(ground) < WallpaperClockPolicy.luminance(photo));
        ground = WallpaperClockPolicy.groundFor(photo, Color.BLACK);
        assertTrue("lighter under a dark ink",
            WallpaperClockPolicy.luminance(ground) > WallpaperClockPolicy.luminance(photo));
    }

    @Test
    public void theClockOnlyAsksForADrawWhenTheMinuteChanges() {
        WallpaperClockArt art = new WallpaperClockArt(app);
        art.configure(CLOCK, 0xFFFFFFFF, 0xFF000000, true);
        assertTrue(art.setTime(WALL));
        assertFalse(art.setTime(WALL + 10_000L));
        assertTrue(art.setTime(WALL + 60_000L));
        assertFalse(art.configure(CLOCK, 0xFFFFFFFF, 0xFF000000, true));
        assertTrue("the hour format follows the system", art.configure(CLOCK, 0xFFFFFFFF, 0xFF000000, false));
        assertFalse(art.dateLine().isEmpty());
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void inTheComposedFrameTheSubjectHidesTheClock() {
        int ground = Color.rgb(20, 30, 200);
        int subjectColour = Color.rgb(200, 20, 20);
        Bitmap photo = Bitmap.createBitmap(FRAME.width(), FRAME.height(), Bitmap.Config.ARGB_8888);
        photo.eraseColor(ground);
        // The subject stands over the left half of the clock's box.
        float[] boxes = new float[WallpaperClockPolicy.OUT_SIZE];
        scene().boxesInto(0f, 0f, 1f, 1f, boxes);
        Rect subject = new Rect(0, Math.round(boxes[1]) - 10, 120, Math.round(boxes[3]) + 10);
        new Canvas(photo).drawRect(subject, paint(subjectColour));
        Bitmap mask = Bitmap.createBitmap(subject.width(), subject.height(), Bitmap.Config.ALPHA_8);
        mask.eraseColor(Color.BLACK);
        Bitmap patch = Bitmap.createBitmap(subject.width(), subject.height(), Bitmap.Config.ARGB_8888);
        patch.eraseColor(ground);
        LayeredPhotoPictures layers = new LayeredPhotoPictures("l1", patch, mask,
            translate(subject.left, subject.top), new Rect(subject), FRAME.width(), FRAME.height());

        WallpaperClockArt art = new WallpaperClockArt(app);
        art.configure(CLOCK, Color.WHITE, Color.BLACK, true);
        art.setTime(WALL);
        art.setBoxes(boxes);
        float[] rest = new float[LayeredPhotoLayers.OUT_SIZE];
        LayeredPhotoLayers.writeRest(rest);
        long key = LayeredGlassFrame.keyFor(rest, true, WallpaperClockPolicy.stamp(true, WALL));

        Bitmap composed = LayeredFrameComposer.compose(photo.copy(Bitmap.Config.ARGB_8888, true), FRAME,
            layers, art, key);
        assertNotNull(composed);
        int whiteInSubject = 0;
        int whiteBeside = 0;
        for (int y = Math.round(boxes[1]); y < Math.round(boxes[3]); y++) {
            for (int x = Math.round(boxes[0]); x < Math.round(boxes[2]); x++) {
                boolean white = Color.red(composed.getPixel(x, y)) > 240
                    && Color.blue(composed.getPixel(x, y)) > 240;
                if (x < subject.right) whiteInSubject += white ? 1 : 0;
                else whiteBeside += white ? 1 : 0;
            }
        }
        assertTrue("the clock shows beside the subject", whiteBeside > 0);
        assertEquals("the subject hides the clock it covers", 0, whiteInSubject);

        // With an empty mask (no pictures) the clock is on top everywhere.
        Bitmap onTop = LayeredFrameComposer.compose(photo.copy(Bitmap.Config.ARGB_8888, true), FRAME,
            null, art, key);
        assertNotNull(onTop);
        boolean whiteOverSubject = false;
        for (int y = Math.round(boxes[1]); y < Math.round(boxes[3]) && !whiteOverSubject; y++) {
            for (int x = Math.round(boxes[0]); x < subject.right && !whiteOverSubject; x++) {
                int c = onTop.getPixel(x, y);
                whiteOverSubject = Color.red(c) > 240 && Color.blue(c) > 240;
            }
        }
        assertTrue("on top, the clock crosses the subject's place", whiteOverSubject);
        // Without a clock or pictures there is nothing to compose.
        assertEquals(null, LayeredFrameComposer.compose(photo.copy(Bitmap.Config.ARGB_8888, true),
            FRAME, null, null, key));
    }

    private static Paint paint(int colour) {
        Paint paint = new Paint();
        paint.setColor(colour);
        return paint;
    }
}
