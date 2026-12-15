package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

/** The kept original: one at most, replaced by every photo set. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner.class)
public class PhotoOriginalsTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private File pic(String name, String content) throws IOException {
        File f = new File(tmp.getRoot(), name);
        Files.write(f.toPath(), content.getBytes(StandardCharsets.UTF_8));
        return f;
    }

    private static String text(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private PhotoOriginals store() {
        return new PhotoOriginals(new File(tmp.getRoot(), "originals"));
    }

    private static com.termux.app.chrome.WallCanvasRecord framing() {
        return new com.termux.app.chrome.WallCanvasRecord(
            4000, 2000, new int[] {800, 400, 1300, 1400}, 4000, 2000, new int[] {0, 0, 4000, 2000});
    }

    private File keptHomeView() {
        return com.termux.app.chrome.WallCanvasRecord.fileFor(
            new File(new File(tmp.getRoot(), "originals"), PhotoOriginals.CURRENT));
    }

    @Test public void adoptKeepsThePhotosHomeViewBesideTheOriginal() throws IOException {
        File photo = pic("framed.jpg", "AAA");
        assertTrue(com.termux.app.chrome.WallCanvasRecord.write(photo, framing()));
        assertTrue(store().adopt(photo));
        assertEquals(framing(), com.termux.app.chrome.WallCanvasRecord.read(store().current(), 4000, 2000));
    }

    @Test public void anOriginalWithNoHomeViewDropsTheOldOnes() throws IOException {
        File framed = pic("framed.jpg", "AAA");
        assertTrue(com.termux.app.chrome.WallCanvasRecord.write(framed, framing()));
        assertTrue(store().adopt(framed));
        assertTrue(store().adopt(pic("plain.jpg", "BBB")));
        assertFalse("never another photo's framing", keptHomeView().exists());
    }

    @Test public void clearRemovesTheHomeView() throws IOException {
        File photo = pic("framed.jpg", "AAA");
        assertTrue(com.termux.app.chrome.WallCanvasRecord.write(photo, framing()));
        assertTrue(store().adopt(photo));
        store().clear();
        assertFalse(keptHomeView().exists());
    }

    @Test public void sourceIdentitySurvivesRestart() throws IOException {
        assertEquals("none kept, no identity", "", store().identity());
        assertTrue(store().adopt(pic("a.jpg", "AAA")));
        String a = store().identity();
        assertFalse(a.isEmpty());
        // A new process reads the same folder: the same original, the same identity.
        assertEquals(a, store().identity());

        // Another original of the same size, in the same second: another identity.
        assertTrue(store().adopt(pic("b.jpg", "BBB")));
        String b = store().identity();
        assertFalse(b.isEmpty());
        assertFalse(a.equals(b));
        assertEquals(b, store().identity());

        store().clear();
        assertEquals("", store().identity());
    }

    @Test public void anOriginalKeptBeforeIdentitiesGetsOneThatStays() throws IOException {
        File dir = new File(tmp.getRoot(), "originals");
        assertTrue(dir.mkdirs());
        Files.write(new File(dir, PhotoOriginals.CURRENT).toPath(), new byte[] {1});
        String made = store().identity();
        assertFalse(made.isEmpty());
        assertEquals(made, store().identity());
    }

    @Test public void nothingKeptAtFirst() {
        assertNull(store().current());
    }

    @Test public void adoptKeepsACopyAsCurrent() throws IOException {
        PhotoOriginals o = store();
        File src = pic("one", "1");
        assertTrue(o.adopt(src));
        assertEquals("1", text(o.current()));
        assertTrue(src.delete());
        assertEquals("1", text(o.current()));
    }

    @Test public void theNextPhotoReplacesTheKeptOne() throws IOException {
        PhotoOriginals o = store();
        o.adopt(pic("one", "1"));
        o.adopt(pic("two", "2"));
        assertEquals("2", text(o.current()));
        // One original and its identity, nothing older.
        String[] names = new File(tmp.getRoot(), "originals").list();
        java.util.Arrays.sort(names);
        assertEquals(Arrays.asList("current", "current.id"), Arrays.asList(names));
    }

    @Test public void anOlderBuildsUndoSlotGoesOnTheNextKeep() throws IOException {
        File dir = new File(tmp.getRoot(), "originals");
        assertTrue(dir.mkdirs());
        Files.write(new File(dir, PhotoOriginals.PREVIOUS).toPath(), new byte[] {1});
        Files.write(new File(dir, PhotoOriginals.PREVIOUS + PhotoOriginals.ID).toPath(), new byte[] {2});
        assertTrue(store().adopt(pic("one", "1")));
        String[] names = dir.list();
        java.util.Arrays.sort(names);
        assertEquals(Arrays.asList("current", "current.id"), Arrays.asList(names));
    }

    @Test public void aPhotoSetOnHomeIsKeptAndALockOnlySetChangesNothing() throws IOException {
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        PhotoOriginals o = PhotoOriginals.of(app);
        o.clear();
        PhotoOriginals.keepSet(app, pic("dunes", "D"), true);
        assertEquals("the photo on screen is the one Depth effects reads", "D", text(o.current()));
        PhotoOriginals.keepSet(app, pic("lock", "L"), false);
        assertEquals("a Lock-only set leaves Home's original", "D", text(o.current()));
        PhotoOriginals.keepSet(app, new File(tmp.getRoot(), "missing"), true);
        assertNull("a photo that cannot be kept never leaves another photo's", o.current());
    }

    @Test public void aMissingSourceChangesNothing() throws IOException {
        PhotoOriginals o = store();
        o.adopt(pic("one", "1"));
        assertFalse(o.adopt(new File(tmp.getRoot(), "nope")));
        assertEquals("1", text(o.current()));
    }

    @Test public void clearDeletesIt() throws IOException {
        PhotoOriginals o = store();
        o.adopt(pic("one", "1"));
        o.clear();
        assertNull(o.current());
        assertEquals(0, new File(tmp.getRoot(), "originals").list().length);
    }
}
