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

/** The kept originals: one current, one kept for undo, nothing older. */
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

        // Undo brings the first original back, and its identity with it.
        assertTrue(store().restorePrevious());
        assertEquals(a, store().identity());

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
        assertNull(store().previous());
    }

    @Test public void adoptKeepsACopyAsCurrent() throws IOException {
        PhotoOriginals o = store();
        File src = pic("one", "1");
        assertTrue(o.adopt(src));
        assertEquals("1", text(o.current()));
        assertTrue(src.delete());
        assertEquals("1", text(o.current()));
    }

    @Test public void theNextPhotoMovesTheCurrentToUndoAndDeletesTheOlder() throws IOException {
        PhotoOriginals o = store();
        o.adopt(pic("one", "1"));
        o.adopt(pic("two", "2"));
        assertEquals("2", text(o.current()));
        assertEquals("1", text(o.previous()));
        o.adopt(pic("three", "3"));
        assertEquals("3", text(o.current()));
        assertEquals("2", text(o.previous()));
        // Two originals and their two identities, nothing older.
        String[] names = new File(tmp.getRoot(), "originals").list();
        java.util.Arrays.sort(names);
        assertEquals(Arrays.asList("current", "current.id", "previous", "previous.id"), Arrays.asList(names));
    }

    @Test public void restorePreviousMakesItCurrent() throws IOException {
        PhotoOriginals o = store();
        o.adopt(pic("one", "1"));
        o.adopt(pic("two", "2"));
        assertTrue(o.restorePrevious());
        assertEquals("1", text(o.current()));
        assertNull(o.previous());
        assertFalse(o.restorePrevious());
    }

    @Test public void failedUndoRenameKeepsCurrentOriginal() throws IOException {
        PhotoOriginals o = store();
        o.adopt(pic("one", "1"));
        o.adopt(pic("two", "2"));
        String identity = o.identity();
        PhotoOriginals failing = new PhotoOriginals(new File(tmp.getRoot(), "originals"), (from, to) -> false);
        assertFalse(failing.restorePrevious());
        assertEquals("the current original stays", "2", text(o.current()));
        assertEquals("with its identity", identity, o.identity());
        assertEquals("and the kept one stays for another try", "1", text(o.previous()));
        assertTrue(o.restorePrevious());
        assertEquals("1", text(o.current()));
    }

    @Test public void aMissingSourceChangesNothing() throws IOException {
        PhotoOriginals o = store();
        o.adopt(pic("one", "1"));
        assertFalse(o.adopt(new File(tmp.getRoot(), "nope")));
        assertEquals("1", text(o.current()));
    }

    @Test public void clearDeletesBoth() throws IOException {
        PhotoOriginals o = store();
        o.adopt(pic("one", "1"));
        o.adopt(pic("two", "2"));
        o.clear();
        assertNull(o.current());
        assertNull(o.previous());
        assertEquals(0, new File(tmp.getRoot(), "originals").list().length);
    }
}
