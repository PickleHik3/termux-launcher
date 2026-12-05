package com.termux.app.chrome.scene;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A video tried in edit mode's card lives in staging until Done; Done moves it into the video
 * folder, names it in one write and only then deletes the old one; a start after a process death
 * keeps whichever video the stored choice names.
 */
public class VideoStagingTest {

    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    private static File put(File dir, String name, String body) throws IOException {
        assertTrue(dir.isDirectory() || dir.mkdirs());
        File f = new File(dir, name);
        Files.write(f.toPath(), body.getBytes());
        return f;
    }

    private static byte[] bytes(File f) throws IOException {
        return Files.readAllBytes(f.toPath());
    }

    /** What the stored choice names: the folder id the last landed write gave. */
    private static class Store implements VideoStaging.Choice {
        final AtomicReference<String> named = new AtomicReference<>();
        boolean lands = true;
        Runnable before;

        @Override public boolean commit(String id) {
            if (before != null) before.run();
            if (!lands) return false;
            named.set(id);
            return true;
        }
    }

    @Test
    public void doneSwapsAtomicallyAndDeletesOldAfterChoice() throws IOException {
        File root = new File(tmp.getRoot(), "video");
        File old = put(new File(root, "v1-1"), "a.mp4", "old");
        File staged = put(new File(tmp.getRoot(), "video-staging/visit/1"), "b.mp4", "new");
        Store store = new Store();
        store.named.set("v1-1");
        AtomicReference<File> moved = new AtomicReference<>();
        // At the moment the choice is written, the old video is still there and the new one in place.
        store.before = () -> {
            assertTrue("the old video stays until the choice names the new one", old.isFile());
            assertNotNull(moved.get());
            assertTrue(new File(moved.get(), "b.mp4").isFile());
        };
        String id = VideoStaging.promote(root, staged.getParentFile(), "v1-1", store, moved::set);
        assertNotNull(id);
        assertEquals(id, store.named.get());
        assertEquals(new File(root, id), moved.get());
        assertEquals("new", new String(bytes(new File(root, id + "/b.mp4"))));
        assertFalse("the old video goes after the choice", old.getParentFile().exists());
        assertFalse(staged.getParentFile().exists());
    }

    @Test
    public void aChoiceThatDoesNotLandKeepsTheOldVideoAndTheTry() throws IOException {
        File root = new File(tmp.getRoot(), "video");
        File old = put(root, "a.mp4", "old");
        File stagedDir = new File(tmp.getRoot(), "video-staging/visit/1");
        put(stagedDir, "b.mp4", "new");
        Store store = new Store();
        store.lands = false;
        AtomicReference<File> moved = new AtomicReference<>();
        assertNull(VideoStaging.promote(root, stagedDir, null, store, moved::set));
        assertTrue(old.isFile());
        assertTrue("the try is back in staging, still playing", new File(stagedDir, "b.mp4").isFile());
        assertEquals(stagedDir, moved.get());
    }

    @Test
    public void doneFromFilesBeforeFoldersDropsOnlyThoseFiles() throws IOException {
        File root = new File(tmp.getRoot(), "video");
        File old = put(root, "a.mp4", "old");
        File stagedDir = new File(tmp.getRoot(), "video-staging/visit/1");
        put(stagedDir, "b.mp4", "new");
        Store store = new Store();
        String id = VideoStaging.promote(root, stagedDir, null, store, null);
        assertNotNull(id);
        assertFalse(old.exists());
        assertTrue(new File(root, id + "/b.mp4").isFile());
    }

    @Test
    public void deathBeforeDoneLeavesOldVideo() throws IOException {
        File root = new File(tmp.getRoot(), "video");
        File staging = new File(tmp.getRoot(), "video-staging");
        File old = put(new File(root, "v1-1"), "a.mp4", "old");
        // A visit imported two tries, then the process died: nothing was named.
        put(new File(staging, "visit/1"), "b.mp4", "b");
        put(new File(staging, "visit/2"), "c.mp4", "c");
        VideoStaging.sweep(staging, root, "v1-1");
        assertEquals("old", new String(bytes(old)));
        assertFalse(staging.exists());

        // Death between Done's move and its write: the moved folder is not named and goes.
        File stagedDir = new File(staging, "visit/3");
        put(stagedDir, "d.mp4", "d");
        Store store = new Store();
        store.named.set("v1-1");
        AtomicReference<String> movedName = new AtomicReference<>();
        store.before = () -> {
            throw new ProcessDied();
        };
        try {
            VideoStaging.promote(root, stagedDir, "v1-1", store, f -> movedName.set(f.getName()));
        } catch (ProcessDied expected) {
            // The process is gone here.
        }
        assertTrue(new File(root, movedName.get()).isDirectory());
        VideoStaging.sweep(staging, root, store.named.get());
        assertEquals("old", new String(bytes(old)));
        assertFalse(new File(root, movedName.get()).exists());
    }

    @Test
    public void deathAfterSwapLeavesNewVideo() throws IOException {
        File root = new File(tmp.getRoot(), "video");
        File staging = new File(tmp.getRoot(), "video-staging");
        File old = put(new File(root, "v1-1"), "a.mp4", "old");
        File stagedDir = new File(staging, "visit/1");
        put(stagedDir, "b.mp4", "new");
        // The choice lands, then the process dies before the old folder goes.
        Store store = new Store() {
            @Override public boolean commit(String id) {
                super.commit(id);
                throw new ProcessDied();
            }
        };
        store.named.set("v1-1");
        try {
            VideoStaging.promote(root, stagedDir, "v1-1", store, null);
        } catch (ProcessDied expected) {
            // The process is gone here.
        }
        String named = store.named.get();
        assertFalse("v1-1".equals(named));
        assertTrue("the old one is still on disk", old.isFile());
        VideoStaging.sweep(staging, root, named);
        assertEquals("new", new String(bytes(new File(root, named + "/b.mp4"))));
        assertFalse(old.getParentFile().exists());
    }

    @Test
    public void startSweepsStaleStagingNeverTheChosenFolder() throws IOException {
        File root = new File(tmp.getRoot(), "video");
        File staging = new File(tmp.getRoot(), "video-staging");
        File chosen = put(new File(root, "v2-2"), "a.mp4", "mine");
        byte[] before = bytes(chosen);
        put(new File(root, "v1-1"), "old.mp4", "replaced");
        put(root, "legacy.mp4", "before folders");
        put(new File(staging, "dead/1"), "try.mp4", "t");
        VideoStaging.sweep(staging, root, "v2-2");
        assertArrayEquals(before, bytes(chosen));
        assertFalse(new File(root, "v1-1").exists());
        assertFalse(new File(root, "legacy.mp4").exists());
        assertFalse(staging.exists());

        // Nothing named yet (a video from before folders): its files stay, folders go.
        File legacy = put(root, "legacy.mp4", "before folders");
        VideoStaging.sweep(staging, root, null);
        assertTrue(legacy.isFile());
        assertFalse(new File(root, "v2-2").exists());
    }

    private static final class ProcessDied extends RuntimeException {}
}
