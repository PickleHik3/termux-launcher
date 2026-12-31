package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Build;

import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.LayeredStore;
import com.termux.app.chrome.HomeViewPolicy;
import com.termux.app.chrome.WallCanvasRecord;
import com.termux.app.wall.LayeredPhotoLayers;
import com.termux.app.wall.WallCanvas;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * A Layered photo framed with no room around its home view (the photo is the screen's own shape):
 * the numbers seen on pong (1080 x 2412). It still loads its layers; the layers
 * simply do not part.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LayeredPhotoNoRoomTest {

    private static final int PHOTO_W = 736;
    private static final int PHOTO_H = 1641;
    private static final int SCREEN_W = 1080;
    private static final int SCREEN_H = 2412;

    /** How far down the photo the subject begins, of its height, and how far from its sides, of its width. */
    private static float sTop = 0.35f, sSide = 0.2f;

    private static void png(File file, int w, int h, boolean subject) throws IOException {
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(subject ? Color.BLACK : Color.rgb(90, 120, 160));
        if (subject) {
            Paint white = new Paint();
            white.setColor(Color.WHITE);
            canvas.drawRect(w * sSide, h * sTop, w * (1f - sSide), h, white);
        }
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        bitmap.recycle();
    }

    /** The made folder as found on pong, home view record included. */
    private static File madeFolder() throws IOException {
        Application app = ApplicationProvider.getApplicationContext();
        File dir = LayeredStore.dirIn(LayeredStore.rootIn(app.getFilesDir()), "lnoroom");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        png(new File(dir, LayeredStore.PHOTO_BASE + ".png"), PHOTO_W, PHOTO_H, false);
        png(new File(dir, LayeredStore.BACKGROUND_FILE), PHOTO_W, PHOTO_H, false);
        png(new File(dir, LayeredStore.SUBJECT_FILE), PHOTO_W, PHOTO_H, true);
        png(new File(dir, LayeredStore.DEPTH_FILE), PHOTO_W, PHOTO_H, true);
        LayeredStore.writeChoices(dir, new LayeredStore.Choices(
            LayeredStore.Front.parse("subject"), "ormbg", 0.5f, false, true, 1L, false));
        assertTrue(WallCanvasRecord.write(new File(dir, LayeredPhotoWallpaper.HOME_VIEW_NAME),
            new WallCanvasRecord(PHOTO_W, PHOTO_H, new int[] {0, 0, 735, 1641}, PHOTO_W, PHOTO_H,
                new int[] {0, 0, PHOTO_W, PHOTO_H})));
        assertTrue(LayeredStore.isMade(dir));
        return dir;
    }

    /**
     * The placement the activity builds for a picture as large as the screen, framed whole while it moved
     * ({@code chosen}: Home shows it so; else with the room every place needs), panning, with the layers' margin rule:
     * as {@code layeredPlacement}.
     */
    private static LayeredPhotoPictures.Placement placement(int screenW, int screenH, boolean chosen) {
        WallCanvasRecord record = HomeViewPolicy.shown(HomeViewPolicy.Kind.LAYERED_PHOTO, true,
            new WallCanvasRecord(screenW, screenH, new int[] {0, 0, screenW, screenH}, 0, 0, null, chosen),
            screenW, screenH, screenW, screenH);
        int[] home = record.home;
        WallCanvas.Layout layout = new WallCanvas.Layout();
        WallCanvas.layout(screenW, screenH, home, screenW, screenH, LayeredPhotoLayers::marginsInto,
            new float[4], layout);
        int[] extents = new int[4];
        WallCanvas.frameExtentsInto(layout, true, extents);
        float[] part = new float[4];
        WallCanvas.frameSourceInto(home, screenH, extents, part);
        int frameW = screenW + extents[WallCanvas.LEFT] + extents[WallCanvas.RIGHT];
        int frameH = screenH + extents[WallCanvas.TOP] + extents[WallCanvas.BOTTOM];
        int[] homeInFrame = {extents[WallCanvas.LEFT], extents[WallCanvas.TOP],
            frameW - extents[WallCanvas.RIGHT], frameH - extents[WallCanvas.BOTTOM]};
        return new LayeredPhotoPictures.Placement(frameW, frameH, screenW, screenH, PHOTO_W, PHOTO_H,
            new int[] {0, 0, PHOTO_W, PHOTO_H}, part, homeInFrame);
    }

    @After
    public void theUsualSubject() {
        sTop = 0.35f;
        sSide = 0.2f;
    }

    /**
     * A subject that fills nearly the whole photo, as a portrait does, on the largest screen and on a phone with
     * little memory: the layers stay, within the budget, with a smaller patch where it takes that.
     */
    @Test
    public void aLargeSubjectKeepsItsLayersWithinTheBudget() throws IOException {
        sTop = 0.03f;
        sSide = 0.03f;
        File dir = madeFolder();
        long full = LayeredPhotoPictureStore.BUDGET_BYTES;
        long[][] phones = {{1080, 2400, full}, {1080, 2400, full * 3 / 4}, {1080, 2400, full / 2}, {1440, 3120, full},
            {1440, 3120, full * 3 / 4}};
        for (long[] phone : phones) {
            String why = java.util.Arrays.toString(phone);
            LayeredPhotoPictures.Placement placement = placement((int) phone[0], (int) phone[1], false);
            LayeredPhotoPictures.Load load = LayeredPhotoPictures.load("lnoroom", dir, placement, phone[2]);
            assertEquals(why, LayeredPhotoPictures.Status.MADE, load.status);
            assertTrue(why, load.pictures.heldBytes() <= phone[2]);
            assertTrue("it stands where the subject is: " + why, load.pictures.subjectBounds.width() > phone[0]);
            boolean smaller = load.pictures.patch.getWidth() < load.pictures.subjectBounds.width();
            if (smaller) {
                Bitmap patch = load.pictures.patch.copy(Bitmap.Config.ARGB_8888, false);
                assertEquals("whole behind the subject: " + why, 255,
                    Color.alpha(patch.getPixel(patch.getWidth() / 2, patch.getHeight() / 2)));
            }
            assertEquals("only where it takes that: " + why, phone[2] < full || phone[0] > 1080, smaller);
            load.pictures.recycle();
        }
    }

    @Test
    public void aPhotoWithNoRoomFramesToItsHomeView() throws IOException {
        File dir = madeFolder();
        File framed = new File(dir.getParentFile(), "framed.png");
        assertTrue(LayeredPhotoWallpaper.frame(LayeredStore.photoIn(dir), framed, SCREEN_W,
            SCREEN_H, new File(dir, LayeredPhotoWallpaper.HOME_VIEW_NAME)));
        WallCanvasRecord record = WallCanvasRecord.read(framed, PHOTO_W, PHOTO_H);
        assertNotNull(record);
        assertEquals(0, record.source[WallCanvas.LEFT]);
        assertEquals(PHOTO_W, record.source[WallCanvas.RIGHT]);
    }

    @Test
    public void aMadeLayeredPhotoWithNoRoomLoadsItsLayers() throws IOException {
        File dir = madeFolder();
        LayeredPhotoPictures.Placement placement = placement(SCREEN_W, SCREEN_H, true);
        LayeredPhotoPictures.Load load = LayeredPhotoPictures.load("lnoroom", dir, placement,
            LayeredPhotoPictureStore.BUDGET_BYTES);
        assertEquals(LayeredPhotoPictures.Status.MADE, load.status);
        load.pictures.recycle();
    }
}
