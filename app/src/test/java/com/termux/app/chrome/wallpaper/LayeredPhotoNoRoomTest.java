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
import com.termux.app.chrome.WallCanvasRecord;
import com.termux.app.wall.LayeredPhotoLayers;
import com.termux.app.wall.WallCanvas;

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
 * the numbers seen on pong (1080 x 2412). It still loads its layers and its clock; the layers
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

    private static void png(File file, int w, int h, boolean subject) throws IOException {
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(subject ? Color.BLACK : Color.rgb(90, 120, 160));
        if (subject) {
            Paint white = new Paint();
            white.setColor(Color.WHITE);
            canvas.drawRect(w * 0.2f, h * 0.35f, w * 0.8f, h, white);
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
        LayeredStore.Clock clock = new LayeredStore.Clock(true, "slab", 0.832f, 0.277f, -8062, 0,
            false);
        LayeredStore.writeChoices(dir, new LayeredStore.Choices(
            LayeredStore.Front.parse("subject"), "ormbg", 0.5f, false, true, 1L, false, clock));
        assertTrue(WallCanvasRecord.write(new File(dir, LayeredPhotoWallpaper.HOME_VIEW_NAME),
            new WallCanvasRecord(PHOTO_W, PHOTO_H, new int[] {0, 0, 735, 1641}, PHOTO_W, PHOTO_H,
                new int[] {0, 0, PHOTO_W, PHOTO_H})));
        assertTrue(LayeredStore.isMade(dir));
        return dir;
    }

    /**
     * The placement the activity builds for the managed picture pong held (1082 x 2412, home
     * 0 0 1080 2412), panning, with the layers' margin rule: as {@code layeredPlacement}.
     */
    private static LayeredPhotoPictures.Placement placementOnPong(int[] source) {
        int[] home = {0, 0, 1080, 2412};
        WallCanvas.Layout layout = new WallCanvas.Layout();
        WallCanvas.layout(1082, 2412, home, SCREEN_W, SCREEN_H, LayeredPhotoLayers::marginsInto,
            new float[4], layout);
        int[] extents = new int[4];
        WallCanvas.frameExtentsInto(layout, true, extents);
        float[] part = new float[4];
        WallCanvas.frameSourceInto(home, SCREEN_H, extents, part);
        int frameW = SCREEN_W + extents[WallCanvas.LEFT] + extents[WallCanvas.RIGHT];
        int frameH = SCREEN_H + extents[WallCanvas.TOP] + extents[WallCanvas.BOTTOM];
        int[] homeInFrame = {extents[WallCanvas.LEFT], extents[WallCanvas.TOP],
            frameW - extents[WallCanvas.RIGHT], frameH - extents[WallCanvas.BOTTOM]};
        return new LayeredPhotoPictures.Placement(frameW, frameH, 1082, 2412, PHOTO_W, PHOTO_H,
            source, part, homeInFrame);
    }

    @Test
    public void aPhotoWithNoRoomFramesToItsHomeView() throws IOException {
        File dir = madeFolder();
        File framed = new File(dir.getParentFile(), "framed.png");
        assertTrue(LayeredPhotoWallpaper.frame(LayeredStore.photoIn(dir), framed, SCREEN_W,
            SCREEN_H, false, new File(dir, LayeredPhotoWallpaper.HOME_VIEW_NAME)));
        WallCanvasRecord record = WallCanvasRecord.read(framed, PHOTO_W, PHOTO_H);
        assertNotNull(record);
        assertEquals(0, record.source[WallCanvas.LEFT]);
        assertEquals(PHOTO_W, record.source[WallCanvas.RIGHT]);
    }

    @Test
    public void aMadeLayeredPhotoWithNoRoomLoadsItsLayersAndItsClock() throws IOException {
        File dir = madeFolder();
        LayeredPhotoPictures.Placement placement =
            placementOnPong(new int[] {0, 0, PHOTO_W, PHOTO_H});
        LayeredPhotoPictures.Load load = LayeredPhotoPictures.load("lnoroom", dir, placement,
            LayeredPhotoPictureStore.BUDGET_BYTES);
        assertEquals(LayeredPhotoPictures.Status.MADE, load.status);
        assertNotNull(WallpaperClockScene.load(dir, placement));
        load.pictures.recycle();
    }
}
