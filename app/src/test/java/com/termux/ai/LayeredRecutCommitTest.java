package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
import java.util.Collections;

/**
 * Done's write of the In front slider ({@link LayeredTapping#commit(android.content.Context, String, float, java.util.List)}) on real files: the front is cut
 * again from the stored depth map, the background filled behind it, and the level written; a
 * Layered photo whose front was the subject found keeps that subject beside the cut.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LayeredRecutCommitTest {

    private static final int W = 32;
    private static final int H = 32;

    private Context app;

    @Before public void setUp() {
        app = ApplicationProvider.getApplicationContext();
    }

    /** A made Layered photo {@code id}: a photo, a depth map rising left to right, its cut at {@code level}. */
    private File made(String id, LayeredStore.Front front, float level) throws IOException {
        File dir = LayeredStore.dir(app, id);
        LayeredStore.deleteDir(dir);
        assertTrue(dir.mkdirs());
        int[] photo = new int[W * H];
        byte[] depth = new byte[W * H];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                photo[y * W + x] = 0xFF000000 | (x * 8) << 16 | (y * 8) << 8;
                depth[y * W + x] = (byte) (x * 8);
            }
        }
        LayeredImages.writeRgb(new File(dir, "photo.png"), photo, W, H);
        LayeredImages.writeGray(new File(dir, LayeredStore.DEPTH_FILE), depth, W, H);
        LayeredImages.writeGray(new File(dir, LayeredStore.SUBJECT_FILE), LayeredRecut.cut(depth, W, H, level), W, H);
        LayeredImages.writeRgb(new File(dir, LayeredStore.BACKGROUND_FILE), photo, W, H);
        LayeredStore.writeChoices(dir, new LayeredStore.Choices(front, "", level, false, true, 1L, true,
            LayeredStore.Clock.NEW_MAKE, true, false, Collections.<LayeredTaps.Tap>emptyList()));
        assertTrue(LayeredStore.isMade(dir));
        return dir;
    }

    private static int inFront(File subject) throws IOException {
        LayeredImages.Gray gray = LayeredImages.decodeGray(subject);
        int n = 0;
        for (byte b : gray.pixels) if ((b & 0xFF) > 127) n++;
        return n;
    }

    @Test public void commitCutsTheFrontAgainAndKeepsTheOtherChoices() throws IOException {
        File dir = made("lrecut1", LayeredStore.Front.DEPTH, 0.7f);
        File subject = new File(dir, LayeredStore.SUBJECT_FILE);
        int before = inFront(subject);

        assertTrue(LayeredTapping.commit(app, "lrecut1", 0.3f, null));

        assertTrue("a lower level puts more in front", inFront(subject) > before);
        LayeredStore.Choices after = LayeredStore.readChoices(dir);
        assertNotNull(after);
        assertEquals(0.3f, after.level, 1e-4f);
        assertEquals(LayeredStore.Front.DEPTH, after.front);
        assertTrue("tilt is kept", after.tilt);
        assertFalse("the lock option is kept", after.lock);
        assertTrue("still made", LayeredStore.isMade(dir));
        assertFalse(new File(dir, LayeredStore.SUBJECT_FILE + ".part").exists());
        assertFalse(new File(dir, LayeredStore.BACKGROUND_FILE + ".part").exists());
        assertFalse(new File(dir, LayeredStore.MATTE_FILE + ".part").exists());
        assertTrue("the matte is made with the front", new File(dir, LayeredStore.MATTE_FILE).isFile());
        assertEquals(LayeredLayers.EDGES, after.edges);
        LayeredImages.Gray matte = LayeredImages.decodeGray(new File(dir, LayeredStore.MATTE_FILE));
        assertEquals("the matte is at the photo's size", W, matte.width);
    }

    @Test public void commitCutsASubjectModelFrontAndKeepsTheSubjectFound() throws IOException {
        File dir = made("lrecut2", LayeredStore.Front.SUBJECT, 0.7f);
        File subject = new File(dir, LayeredStore.SUBJECT_FILE);
        int before = inFront(subject);

        assertTrue("the slider works on every photo", LayeredTapping.commit(app, "lrecut2", 0.3f, null));

        assertTrue("a lower level puts more in front", inFront(subject) > before);
        LayeredStore.Choices after = LayeredStore.readChoices(dir);
        assertEquals(LayeredStore.Front.DEPTH, after.front);
        assertEquals(0.3f, after.level, 1e-4f);
        assertEquals("the subject found is kept for the reset arrow", before,
            inFront(new File(dir, LayeredStore.SUBJECT_AUTO_FILE)));
        assertTrue(LayeredStore.isMade(dir));
    }
}
