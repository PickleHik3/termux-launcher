package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;

/**
 * The layers a Layered photo draws, made from its photo and front: the background filled only
 * behind the matte, and a photo made before the matte brought up to date once, on its files.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LayeredLayersTest {
    private static final int W = 64;
    private static final int H = 64;
    private static final int SUBJECT = 0xFF204020;
    private static final int SKY = 0xFF80C0F0;

    private Context app;

    @Before public void setUp() {
        app = ApplicationProvider.getApplicationContext();
    }

    /** Subject colour inside the square [16, 48), sky round it. */
    private static int[] photo() {
        int[] out = new int[W * H];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                out[y * W + x] = x >= 16 && x < 48 && y >= 16 && y < 48 ? SUBJECT : SKY;
            }
        }
        return out;
    }

    private static byte[] squareMatte() {
        byte[] out = new byte[W * H];
        for (int y = 16; y < 48; y++) {
            for (int x = 16; x < 48; x++) out[y * W + x] = (byte) 255;
        }
        return out;
    }

    @Test public void theBackgroundIsFilledOnlyJustPastTheMatte() {
        int[] photo = photo();
        int[] background = LayeredLayers.behind(photo, squareMatte(), W, H);
        // The subject's place takes the sky round it.
        assertEquals(SKY, background[32 * W + 32] | 0xFF000000);
        int reach = LayeredLayers.holeGrowPx(W, H) + LayeredLayers.FEATHER_PX;
        // Past the hole and its feather the photo is kept as it was, to the pixel.
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                boolean far = x < 16 - reach - 1 || x >= 48 + reach + 1 || y < 16 - reach - 1 || y >= 48 + reach + 1;
                if (far) assertEquals("pixel " + x + "," + y, photo[y * W + x], background[y * W + x]);
            }
        }
    }

    @Test public void anEmptyMatteLeavesThePhoto() {
        int[] photo = photo();
        int[] background = LayeredLayers.behind(photo, new byte[W * H], W, H);
        assertTrue(Arrays.equals(photo, background));
        LayeredLayers.Made made = LayeredLayers.make(photo, W, H, null, 0, 0);
        assertTrue(Arrays.equals(photo, made.background));
        assertEquals(0, made.matte[32 * W + 32]);
    }

    @Test public void thePatchReachesAsFarAsEitherFillDiffersFromThePhoto() {
        for (int side : new int[] {64, 512, 1024, 2048}) {
            int patch = LayeredLayers.patchGrowPx(side, side / 2);
            assertTrue(patch > LayeredFill.growPx(side, side / 2));
            assertTrue(patch > LayeredLayers.holeGrowPx(side, side / 2) + LayeredLayers.FEATHER_PX);
        }
    }

    /** A made Layered photo as one was before the matte: a photo, a front, a background, no matte. */
    private File madeBeforeTheMatte(String id) throws IOException {
        File dir = LayeredStore.dir(app, id);
        LayeredStore.deleteDir(dir);
        assertTrue(dir.mkdirs());
        int[] photo = photo();
        LayeredImages.writeRgb(new File(dir, "photo.png"), photo, W, H);
        LayeredImages.writeGray(new File(dir, LayeredStore.DEPTH_FILE), new byte[W * H], W, H);
        // The front a quarter the size, as a model gives it.
        byte[] front = new byte[16 * 16];
        for (int y = 4; y < 12; y++) for (int x = 4; x < 12; x++) front[y * 16 + x] = (byte) 255;
        LayeredImages.writeGray(new File(dir, LayeredStore.SUBJECT_FILE), front, 16, 16);
        LayeredImages.writeRgb(new File(dir, LayeredStore.BACKGROUND_FILE), photo, W, H);
        LayeredStore.writeChoices(dir, new LayeredStore.Choices(LayeredStore.Front.SUBJECT, "", Float.NaN, false,
            true, 1L, true, LayeredStore.Clock.NEW_MAKE.withOn(true), true, false,
            Collections.<LayeredTaps.Tap>emptyList()));
        assertTrue(LayeredStore.isMade(dir));
        return dir;
    }

    @Test public void layersThatCannotBeWrittenAreASaveFailureNotAnUnreadablePhoto() throws IOException {
        File dir = new File(app.getCacheDir(), "write-failed");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        File photo = new File(dir, "photo.png");
        LayeredImages.writeRgb(photo, photo(), W, H);
        // The background's folder does not exist: the photo reads, the write cannot happen.
        File background = new File(dir, "no-such-folder/background.png");
        try {
            LayeredLayers.writeIn(photo, null, background, new File(dir, "matte.png"));
            throw new AssertionError("the write should have failed");
        } catch (LayeredLayers.WriteFailed expected) {
            // A save failure: Try again can help.
        }
        try {
            LayeredLayers.writeIn(new File(dir, "missing.png"), null, new File(dir, "bg.png"), new File(dir, "m.png"));
            throw new AssertionError("an unreadable photo should fail");
        } catch (LayeredLayers.WriteFailed e) {
            throw new AssertionError("an unreadable photo is not a save failure");
        } catch (IOException expected) {
            // The photo itself could not be read.
        }
    }

    @Test public void aPhotoMadeBeforeTheMatteIsBroughtUpToDateOnce() throws IOException {
        File dir = madeBeforeTheMatte("llayers1");
        File matte = new File(dir, LayeredStore.MATTE_FILE);
        assertFalse(matte.exists());

        assertTrue(LayeredLayers.ensureCurrent(dir));

        assertTrue(matte.isFile());
        LayeredImages.Gray gray = LayeredImages.decodeGray(matte);
        assertEquals("the matte is at the photo's size", W, gray.width);
        assertEquals(255, gray.pixels[32 * W + 32] & 0xFF);
        assertEquals(0, gray.pixels[2 * W + 2] & 0xFF);
        LayeredStore.Choices after = LayeredStore.readChoices(dir);
        assertNotNull(after);
        assertEquals(LayeredLayers.EDGES, after.edges);
        assertTrue("the clock is kept", after.clock.on);
        assertTrue("tilt is kept", after.tilt);
        LayeredImages.Argb background = LayeredImages.decodeArgb(new File(dir, LayeredStore.BACKGROUND_FILE));
        assertNotEquals("the subject's place is filled", SUBJECT, background.pixels[32 * W + 32] | 0xFF000000);
        assertFalse(new File(dir, LayeredStore.MATTE_FILE + ".part").exists());
        assertFalse(new File(dir, LayeredStore.BACKGROUND_FILE + ".part").exists());

        long made = matte.lastModified();
        assertTrue("current layers are left alone", LayeredLayers.ensureCurrent(dir));
        assertEquals(made, matte.lastModified());
    }

    @Test public void aFolderThatIsNotAMadePhotoIsLeftAlone() throws IOException {
        File dir = LayeredStore.dir(app, "llayers2");
        LayeredStore.deleteDir(dir);
        assertTrue(dir.mkdirs());
        assertFalse(LayeredLayers.ensureCurrent(dir));
        assertFalse(new File(dir, LayeredStore.MATTE_FILE).exists());
    }

    @Test public void anEmptyFrontNeedsNoMatte() throws IOException {
        File dir = madeBeforeTheMatte("llayers3");
        LayeredStore.Choices choices = LayeredStore.readChoices(dir);
        LayeredStore.writeChoices(dir, choices.withFront(LayeredStore.Front.SUBJECT, Float.NaN, true,
            Collections.<LayeredTaps.Tap>emptyList()));
        assertTrue(LayeredLayers.ensureCurrent(dir));
        assertFalse(new File(dir, LayeredStore.MATTE_FILE).exists());
        assertTrue(LayeredLayers.isCurrent(LayeredStore.readChoices(dir), new File(dir, LayeredStore.MATTE_FILE)));
    }
}
