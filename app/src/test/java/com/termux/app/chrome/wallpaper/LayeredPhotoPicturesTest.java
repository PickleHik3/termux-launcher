package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Rect;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;

/**
 * The Layered photo's pictures: the made files map into the frame through the framing, and only a
 * patch over the subject's bounds is kept.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LayeredPhotoPicturesTest {

    private static final long BUDGET = LayeredPhotoPictureStore.BUDGET_BYTES;

    /** A 3000 x 4000 photo framed as a 1800 x 2472 stored picture from its part (120,300)-(2880,4090). */
    private static LayeredPhotoPictures.Placement framed(float[] frameSource, int frameW, int frameH) {
        return new LayeredPhotoPictures.Placement(frameW, frameH, 1800, 2472, 3000, 4000,
            new int[] {120, 300, 2880, 4090}, frameSource);
    }

    @Test
    public void thePhotoMapsIntoTheFrameThroughTheRecordsRectangle() {
        float[] m = new float[4];
        assertTrue(LayeredPhotoPictures.photoToFrame(
            framed(new float[] {0f, 0f, 1800f, 2472f}, 1800, 2472), 3000, 4000, m));
        // The record's corner lands on the frame's corner, its far corner on the far corner.
        assertEquals(0f, 120 * m[0] + m[2], 1e-2f);
        assertEquals(0f, 300 * m[1] + m[3], 1e-2f);
        assertEquals(1800f, 2880 * m[0] + m[2], 1e-2f);
        assertEquals(2472f, 4090 * m[1] + m[3], 1e-2f);
    }

    @Test
    public void framingAgainMovesTheLayersWithTheFrameWithoutMakingThemAgain() {
        float[] whole = new float[4];
        float[] part = new float[4];
        LayeredPhotoPictures.photoToFrame(
            framed(new float[] {0f, 0f, 1800f, 2472f}, 1800, 2472), 3000, 4000, whole);
        // The home view alone, (54,36)-(1134,2436), on a 1080 x 2400 frame.
        LayeredPhotoPictures.photoToFrame(
            framed(new float[] {54f, 36f, 1134f, 2436f}, 1080, 2400), 3000, 4000, part);
        float x = 1500f;
        assertEquals((x * whole[0] + whole[2]) - 54f, x * part[0] + part[2], 1e-2f);
    }

    @Test
    public void aPhotoStoredWholeRegistersOnlyByItsShape() {
        float[] m = new float[4];
        LayeredPhotoPictures.Placement plain = new LayeredPhotoPictures.Placement(1080, 2400,
            1620, 2160, 0, 0, null, new float[] {270f, 0f, 1350f, 2160f});
        assertTrue(LayeredPhotoPictures.photoToFrame(plain, 3000, 4000, m));
        assertFalse("a stored picture of another shape",
            LayeredPhotoPictures.photoToFrame(plain, 4000, 3000, m));
        assertFalse("a record of another photo",
            LayeredPhotoPictures.photoToFrame(framed(new float[] {0f, 0f, 1800f, 2472f}, 1800,
                2472), 3000, 4001, m));
    }

    @Test
    public void thePatchIsTheMaskBoundsWidenedByTheFillsGrowth() {
        float[] m = new float[4];
        // The photo at one frame pixel each, unframed.
        LayeredPhotoPictures.photoToFrame(new LayeredPhotoPictures.Placement(3000, 4000, 3000,
            4000, 0, 0, null, new float[] {0f, 0f, 3000f, 4000f}), 3000, 4000, m);
        Rect crop = new Rect();
        Rect frame = new Rect();
        // A 750 x 1000 mask (a quarter of the photo), a 1500 x 2000 background.
        LayeredPhotoPictures.patchBounds(new Rect(100, 200, 300, 600), 750, 1000, 1500, 3000, 4000,
            m, 3000, 4000, crop, frame);
        // The fill widens by its own rule for a 1500 x 2000 background; the patch by one more.
        int grow = (int) Math.ceil(LayeredPhotoPictures.patchGrowPx(1500, 2000) * 750.0 / 1500);
        assertEquals(com.termux.ai.LayeredFill.growPx(1500, 2000) + 1, LayeredPhotoPictures.patchGrowPx(1500, 2000));
        assertEquals(new Rect(100 - grow, 200 - grow, 300 + grow, 600 + grow), crop);
        assertEquals(new Rect(crop.left * 4, crop.top * 4, crop.right * 4, crop.bottom * 4), frame);
        // Held inside the mask and the frame.
        LayeredPhotoPictures.patchBounds(new Rect(0, 0, 10, 10), 750, 1000, 1500, 3000, 4000,
            m, 3000, 4000, crop, frame);
        assertEquals(0, crop.left);
        assertEquals(0, frame.top);
        LayeredPhotoPictures.patchBounds(new Rect(), 750, 1000, 1500, 3000, 4000, m, 3000, 4000,
            crop, frame);
        assertTrue(frame.isEmpty());
    }

    @Test
    public void onlyThePhotosShapeRegisters() {
        assertTrue(LayeredPhotoPictures.registers(3000, 4000, 1536, 2048));
        assertTrue(LayeredPhotoPictures.registers(4000, 3001, 1024, 768));
        assertFalse(LayeredPhotoPictures.registers(3000, 4000, 2048, 1536));
        assertFalse(LayeredPhotoPictures.registers(3000, 4000, 1024, 1024));
        assertFalse(LayeredPhotoPictures.registers(0, 4000, 1024, 1024));
    }

    @Test
    public void theExpectedBytesFollowTheSubjectNotTheFrame() {
        assertEquals(4L * 400 * 900 + 110L * 240,
            LayeredPhotoPictures.expectedBytes(400, 900, 110, 240));
    }

    @Test
    public void aFolderThatIsGoneIsMissing() {
        LayeredPhotoPictures.Load load = LayeredPhotoPictures.load("lgone",
            new File("/nonexistent/layered/lgone"),
            framed(new float[] {0f, 0f, 1800f, 2472f}, 1800, 2472), BUDGET);
        assertEquals(LayeredPhotoPictures.Status.MISSING, load.status);
        assertNull(load.pictures);
    }

    @Test
    public void widenTakesTheLargestValueWithinTheRadius() {
        // 5 x 3 at a stride of 6, one pixel in front in the middle.
        byte[] in = new byte[6 * 3];
        in[6 + 2] = (byte) 200;
        byte[] out = LayeredPhotoPictures.widen(in, 5, 3, 6, 1);
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 5; x++) {
                int want = x >= 1 && x <= 3 ? 200 : 0;
                assertEquals(x + "," + y, want, out[y * 6 + x] & 0xFF);
            }
            assertEquals("the padding stays empty", 0, out[y * 6 + 5]);
        }
    }

    private static void writePng(File file, android.graphics.Bitmap bitmap) throws java.io.IOException {
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(file)) {
            assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out));
        }
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void anEditedFrontKeepsThePlateOnlyWhereItIs() throws java.io.IOException {
        int size = 200;
        File dir = java.nio.file.Files.createTempDirectory("layered-front").toFile();
        android.graphics.Bitmap photo = android.graphics.Bitmap.createBitmap(size, size,
            android.graphics.Bitmap.Config.ARGB_8888);
        photo.eraseColor(0xFFFF0000);
        android.graphics.Bitmap plate = android.graphics.Bitmap.createBitmap(size, size,
            android.graphics.Bitmap.Config.ARGB_8888);
        plate.eraseColor(0xFF0000FF);
        android.graphics.Bitmap stored = android.graphics.Bitmap.createBitmap(size, size,
            android.graphics.Bitmap.Config.ARGB_8888);
        stored.eraseColor(0xFF000000);
        writePng(new File(dir, "photo.png"), photo);
        writePng(new File(dir, com.termux.ai.LayeredStore.BACKGROUND_FILE), plate);
        writePng(new File(dir, com.termux.ai.LayeredStore.SUBJECT_FILE), stored);
        writePng(new File(dir, com.termux.ai.LayeredStore.DEPTH_FILE), stored);
        com.termux.ai.LayeredStore.writeChoices(dir, new com.termux.ai.LayeredStore.Choices(
            // Nothing stored in front (the stored subject is black), so no matte is wanted.
            com.termux.ai.LayeredStore.Front.SUBJECT, "m", Float.NaN, true, true, 1L, true,
            com.termux.ai.LayeredStore.Clock.NEW_MAKE, false, true,
            java.util.Collections.<com.termux.ai.LayeredTaps.Tap>emptyList())
            // Layers made the current way: the load reads them as they are.
            .withEdges(com.termux.ai.LayeredLayers.EDGES));
        // An L in front: (60..140, 60..80) and (60..80, 60..140).
        byte[] plane = new byte[size * size];
        for (int y = 60; y < 140; y++) {
            for (int x = 60; x < 140; x++) {
                if (y < 80 || x < 80) plane[y * size + x] = (byte) 255;
            }
        }
        LayeredPhotoPictures.Placement whole = new LayeredPhotoPictures.Placement(size, size, size, size,
            size, size, null, new float[] {0f, 0f, size, size});

        LayeredPhotoPictures.Load load = LayeredPhotoPictures.load("lfront", dir, whole, BUDGET,
            new LayeredPhotoPictures.Front(plane, size, size));

        assertEquals(LayeredPhotoPictures.Status.MADE, load.status);
        LayeredPhotoPictures pictures = load.pictures;
        Rect bounds = pictures.subjectBounds;
        assertTrue(bounds.toShortString(), bounds.contains(60, 60, 140, 140));
        assertTrue("the stored subject (none) is not what is drawn", bounds.width() < size);
        android.graphics.Bitmap patch = pictures.patch.getConfig() == android.graphics.Bitmap.Config.HARDWARE
            ? pictures.patch.copy(android.graphics.Bitmap.Config.ARGB_8888, false) : pictures.patch;
        int onTheL = patch.getPixel(70 - bounds.left, 100 - bounds.top);
        assertEquals("the plate is kept where the front is", 0xFF0000FF, onTheL);
        int inTheCorner = patch.getPixel(130 - bounds.left, 130 - bounds.top);
        assertEquals("out of the front the photo shows through", 0,
            android.graphics.Color.alpha(inTheCorner));
        pictures.recycle();
    }

    @Test
    public void aPictureIsDecodedNoFinerThanTheFrameShowsIt() {
        assertEquals(1, LayeredPhotoPictures.frameSample(1f));
        assertEquals(1, LayeredPhotoPictures.frameSample(0.6f));
        assertEquals(2, LayeredPhotoPictures.frameSample(0.5f));
        assertEquals(4, LayeredPhotoPictures.frameSample(0.2f));
        assertEquals(1, LayeredPhotoPictures.frameSample(0f));
        assertEquals(1, LayeredPhotoPictures.frameSample(Float.NaN));
    }

    /** A made folder over a {@code size} square photo whose stored front and matte differ. */
    private static File withMatte(int size) throws java.io.IOException {
        File dir = java.nio.file.Files.createTempDirectory("layered-matte").toFile();
        android.graphics.Bitmap photo = android.graphics.Bitmap.createBitmap(size, size,
            android.graphics.Bitmap.Config.ARGB_8888);
        photo.eraseColor(0xFFFF0000);
        writePng(new File(dir, "photo.png"), photo);
        writePng(new File(dir, com.termux.ai.LayeredStore.BACKGROUND_FILE), photo);
        writePng(new File(dir, com.termux.ai.LayeredStore.DEPTH_FILE), photo);
        // The stored front: the left half, a quarter the size.
        android.graphics.Bitmap front = android.graphics.Bitmap.createBitmap(size / 4, size / 4,
            android.graphics.Bitmap.Config.ARGB_8888);
        front.eraseColor(0xFF000000);
        new android.graphics.Canvas(front).drawRect(0, 0, size / 8f, size / 4f, white());
        writePng(new File(dir, com.termux.ai.LayeredStore.SUBJECT_FILE), front);
        // The matte: the top half, at the photo's size.
        android.graphics.Bitmap matte = android.graphics.Bitmap.createBitmap(size, size,
            android.graphics.Bitmap.Config.ARGB_8888);
        matte.eraseColor(0xFF000000);
        new android.graphics.Canvas(matte).drawRect(0, 0, size, size / 2f, white());
        writePng(new File(dir, com.termux.ai.LayeredStore.MATTE_FILE), matte);
        com.termux.ai.LayeredStore.writeChoices(dir, new com.termux.ai.LayeredStore.Choices(
            com.termux.ai.LayeredStore.Front.SUBJECT, "m", Float.NaN, false, true, 1L, true,
            com.termux.ai.LayeredStore.Clock.NEW_MAKE, false, false,
            java.util.Collections.<com.termux.ai.LayeredTaps.Tap>emptyList())
            .withEdges(com.termux.ai.LayeredLayers.EDGES));
        return dir;
    }

    private static android.graphics.Paint white() {
        android.graphics.Paint paint = new android.graphics.Paint();
        paint.setColor(0xFFFFFFFF);
        return paint;
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void theStoredMatteIsDrawnInPlaceOfTheFrontAtTheFramesScale() throws java.io.IOException {
        int size = 400;
        File dir = withMatte(size);
        // A frame half the photo's size: the matte is decoded at half its size.
        LayeredPhotoPictures.Placement half = new LayeredPhotoPictures.Placement(size / 2, size / 2, size,
            size, size, size, null, new float[] {0f, 0f, size, size});
        LayeredPhotoPictures.Load load = LayeredPhotoPictures.load("lmatte", dir, half, BUDGET);
        assertEquals(LayeredPhotoPictures.Status.MADE, load.status);
        LayeredPhotoPictures pictures = load.pictures;
        // The top half, across the whole width: the matte's bounds, not the front's left half.
        assertEquals(0, pictures.subjectBounds.left);
        assertEquals(size / 2, pictures.subjectBounds.right);
        assertTrue("the subject ends near the frame's middle", pictures.subjectBounds.bottom <= size / 4 + 4);
        assertEquals("one matte pixel a frame pixel", size / 2, pictures.mask.getWidth());
        pictures.recycle();
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void aLiveMatteLandsWhereTheFrontIsInTheFrame() throws java.io.IOException {
        int size = 400;
        File dir = withMatte(size);
        LayeredPhotoPictures.Placement half = new LayeredPhotoPictures.Placement(size / 2, size / 2, size,
            size, size, size, null, new float[] {0f, 0f, size, size});
        LayeredPhotoPictures pictures = LayeredPhotoPictures.load("llive", dir, half, BUDGET).pictures;
        // A front 100 x 100 over the photo with only (50..75, 20..40) in it.
        byte[] plane = new byte[100 * 100];
        for (int y = 20; y < 40; y++) for (int x = 50; x < 75; x++) plane[y * 100 + x] = (byte) 255;
        LayeredPhotoPictures.LiveMatte live = pictures.liveMatte(LayeredPhotoPictures.Front.of(plane, 100, 100));
        assertNotNull(live);
        assertEquals(android.graphics.Bitmap.Config.ALPHA_8, live.matte.getConfig());
        assertEquals(25, live.matte.getWidth());
        // The frame is half the photo, the front a quarter: one front pixel is two frame pixels.
        assertEquals(new android.graphics.Rect(100, 40, 150, 80), live.frameBounds);
        assertTrue("the front's crop, one byte a pixel", live.bytes() >= 25L * 20L);
        pictures.recycle();
    }
}
