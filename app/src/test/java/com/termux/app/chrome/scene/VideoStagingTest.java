package com.termux.app.chrome.scene;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.SharedPreferences;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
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
    public void failedChoiceCommitKeepsBothFolders() throws IOException {
        File root = new File(tmp.getRoot(), "video");
        File old = put(new File(root, "v1-1"), "a.mp4", "old");
        File stagedDir = new File(tmp.getRoot(), "video-staging/visit/1");
        put(stagedDir, "b.mp4", "new");
        Store store = new Store();
        store.lands = false;
        AtomicReference<File> moved = new AtomicReference<>();
        assertNull(VideoStaging.promote(root, stagedDir, "v1-1", store, moved::set));
        assertTrue("the old folder is kept", old.isFile());
        assertNotNull(moved.get());
        assertEquals(root, moved.get().getParentFile());
        assertTrue("the promoted folder stays where the preview looks", new File(moved.get(), "b.mp4").isFile());

        // The next start keeps whichever the stored choice names, and only that one.
        VideoStaging.sweep(new File(tmp.getRoot(), "video-staging"), root, "v1-1");
        assertTrue(old.isFile());
        assertFalse(moved.get().exists());
    }

    @Test
    public void failedDoneThenReleaseDeletesNothingUnderVideo() throws IOException {
        File root = new File(tmp.getRoot(), "video");
        File old = put(new File(root, "v1-1"), "a.mp4", "old");
        File visit = new File(tmp.getRoot(), "video-staging/visit");
        File stagedDir = new File(visit, "1");
        put(stagedDir, "b.mp4", "new");
        Store store = new Store();
        store.lands = false;
        AtomicReference<File> moved = new AtomicReference<>();
        assertNull(VideoStaging.promote(root, stagedDir, "v1-1", store, moved::set));
        // Release: the card drops its visit's staging folder and nothing else.
        VideoStaging.drop(visit);
        assertTrue("the old folder is kept", old.isFile());
        assertTrue("the stranded folder is kept until the next start", new File(moved.get(), "b.mp4").isFile());
        // The next start's sweep reads the choice the disk holds and deletes the stranded folder.
        VideoStaging.sweep(new File(tmp.getRoot(), "video-staging"), root, "v1-1");
        assertTrue(old.isFile());
        assertFalse(moved.get().exists());
    }

    @Test
    public void undoOfARetriedTryDeletesNothingUnderVideo() throws IOException {
        File root = new File(tmp.getRoot(), "video");
        put(new File(root, "v1-1"), "a.mp4", "old");
        File visit = new File(tmp.getRoot(), "video-staging/visit");
        File stagedDir = new File(visit, "1");
        put(stagedDir, "b.mp4", "new");
        Store store = new Store();
        store.lands = false;
        AtomicReference<File> moved = new AtomicReference<>();
        assertNull(VideoStaging.promote(root, stagedDir, "v1-1", store, moved::set));
        // The host drops a try only when it lies inside the visit: the rebound one does not.
        assertFalse(VideoStaging.inside(visit, moved.get()));
        assertTrue(VideoStaging.inside(visit, new File(visit, "2")));
        assertFalse("a sibling sharing the name prefix is not inside", VideoStaging.inside(visit, new File(visit.getPath() + "2")));
        assertTrue(new File(moved.get(), "b.mp4").isFile());
    }

    /** Every {@code deleteTree(} call site in VideoStaging is in {@code drop}, {@code dropOld}, {@code sweep} or itself. */
    @Test
    public void onlyDropOldAfterTrueCommitDeletesUnderVideo() throws IOException {
        File src = new File("src/main/java/com/termux/app/chrome/scene/VideoStaging.java");
        if (!src.isFile()) src = new File("app/" + src.getPath());
        java.util.List<String> lines = Files.readAllLines(src.toPath());
        java.util.regex.Pattern decl = java.util.regex.Pattern.compile("^    [\\w<>\\[\\], @.]*\\b(\\w+)\\(.*\\{\\s*$");
        Set<String> callers = new HashSet<>();
        String current = null;
        for (String line : lines) {
            java.util.regex.Matcher m = decl.matcher(line);
            if (m.matches() && !line.trim().startsWith("if") && !line.trim().startsWith("for")) current = m.group(1);
            if (line.contains("deleteTree(") && !line.contains("static void deleteTree(")) callers.add(current);
            if (line.contains("dropUnnamed")) fail("the release-time delete is gone");
        }
        Set<String> expected = new HashSet<>(java.util.Arrays.asList("drop", "dropOld", "sweep", "deleteTree"));
        assertEquals(expected, callers);

        // dropOld runs after the commit's true answer only, and promote is its one caller.
        String text = new String(Files.readAllBytes(src.toPath()), java.nio.charset.StandardCharsets.UTF_8);
        int commit = text.indexOf("if (!choice.commit(id)) return null;");
        int dropOld = text.indexOf("dropOld(videoRoot, oldId, id);");
        assertTrue(commit > 0 && dropOld > commit);
        assertEquals(1, text.split("dropOld\\(videoRoot", -1).length - 1);
    }

    @Test
    public void aSweepWaitsForAPromoteBetweenItsRenameAndItsCommit() throws Exception {
        File root = new File(tmp.getRoot(), "video");
        File staging = new File(tmp.getRoot(), "video-staging");
        File old = put(new File(root, "v1-1"), "a.mp4", "old").getParentFile();
        File stagedDir = new File(staging, "visit/1");
        put(stagedDir, "b.mp4", "new");
        FakePrefs prefs = new FakePrefs();
        prefs.map.put(VideoImport.KEY_VIDEO_FOLDER, "v1-1");
        AtomicReference<Thread> sweeper = new AtomicReference<>();
        java.util.concurrent.CountDownLatch sweepDone = new java.util.concurrent.CountDownLatch(1);
        VideoStaging.Choice choice = id -> {
            Thread t = new Thread(() -> {
                VideoStaging.sweepIfReadable(staging, root, prefs);
                sweepDone.countDown();
            });
            sweeper.set(t);
            t.start();
            try {
                // The sweep is held by the promote's lock: it cannot finish before the commit returns.
                assertFalse(sweepDone.await(200, java.util.concurrent.TimeUnit.MILLISECONDS));
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
            prefs.map.put(VideoImport.KEY_VIDEO_FOLDER, id);
            return true;
        };
        String id = VideoStaging.promote(root, stagedDir, "v1-1", choice, null);
        assertNotNull(id);
        sweeper.get().join(5000);
        assertTrue("the folder the commit named survives the sweep", new File(root, id).isDirectory());
        assertFalse(old.exists());
    }

    @Test
    public void aFailedDoneCanBeRetriedFromTheMovedFolder() throws IOException {
        File root = new File(tmp.getRoot(), "video");
        put(new File(root, "v1-1"), "a.mp4", "old");
        File stagedDir = new File(tmp.getRoot(), "video-staging/visit/1");
        put(stagedDir, "b.mp4", "new");
        Store store = new Store();
        store.lands = false;
        AtomicReference<File> moved = new AtomicReference<>();
        assertNull(VideoStaging.promote(root, stagedDir, "v1-1", store, moved::set));
        store.lands = true;
        String id = VideoStaging.promote(root, moved.get(), "v1-1", store, null);
        assertNotNull(id);
        assertEquals(id, store.named.get());
        assertTrue(new File(new File(root, id), "b.mp4").isFile());
        assertFalse(new File(root, "v1-1").exists());
    }

    @Test
    public void emptyFolderKeySkipsSweep() throws IOException {
        File root = new File(tmp.getRoot(), "video");
        File staging = new File(tmp.getRoot(), "video-staging");
        File chosen = put(new File(root, "v1-1"), "a.mp4", "mine").getParentFile();
        put(new File(staging, "dead/1"), "t.mp4", "t");
        FakePrefs empty = new FakePrefs();
        empty.map.put(VideoImport.KEY_VIDEO_FOLDER, "");
        assertFalse(VideoStaging.sweepIfReadable(staging, root, empty));
        assertTrue(chosen.isDirectory());
        assertTrue(new File(staging, "dead/1").isDirectory());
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

    private static final String HINT_KEY = "wallpaper_video_hint";

    /** In-memory preferences; a commit that does not land has still updated memory, as Android's does. */
    private static final class FakePrefs implements SharedPreferences {
        final Map<String, Object> map = new HashMap<>();
        boolean lands = true;
        int commits;

        @Override public Map<String, ?> getAll() { return new HashMap<>(map); }
        @Override public String getString(String k, String d) { return map.containsKey(k) ? (String) map.get(k) : d; }
        @Override public Set<String> getStringSet(String k, Set<String> d) { return d; }
        @Override public int getInt(String k, int d) { return map.containsKey(k) ? (Integer) map.get(k) : d; }
        @Override public long getLong(String k, long d) { return map.containsKey(k) ? (Long) map.get(k) : d; }
        @Override public float getFloat(String k, float d) { return d; }
        @Override public boolean getBoolean(String k, boolean d) { return d; }
        @Override public boolean contains(String k) { return map.containsKey(k); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}

        @Override public Editor edit() {
            return new Editor() {
                final Map<String, Object> put = new HashMap<>();
                final Set<String> gone = new HashSet<>();

                @Override public Editor putString(String k, String v) { put.put(k, v); gone.remove(k); return this; }
                @Override public Editor putStringSet(String k, Set<String> v) { return this; }
                @Override public Editor putInt(String k, int v) { put.put(k, v); gone.remove(k); return this; }
                @Override public Editor putLong(String k, long v) { put.put(k, v); gone.remove(k); return this; }
                @Override public Editor putFloat(String k, float v) { return this; }
                @Override public Editor putBoolean(String k, boolean v) { return this; }
                @Override public Editor remove(String k) { gone.add(k); put.remove(k); return this; }
                @Override public Editor clear() { return this; }
                @Override public boolean commit() {
                    for (String k : gone) map.remove(k);
                    map.putAll(put);
                    commits++;
                    return lands;
                }
                @Override public void apply() { commit(); }
            };
        }
    }

    private static FakePrefs storedVideoPrefs() {
        FakePrefs prefs = new FakePrefs();
        prefs.map.put(TERMUX_APP.KEY_WALLPAPER_MOTION, "video:a.mp4");
        prefs.map.put(VideoImport.KEY_VIDEO_FOLDER, "v1-1");
        prefs.map.put(HINT_KEY, "old hint");
        prefs.map.put(ShaderStore.KEY_VIDEO_RATE, 60);
        return prefs;
    }

    @Test
    public void sweepSkipsWhenPrefsUnreadable() throws IOException {
        File root = new File(tmp.getRoot(), "video");
        File staging = new File(tmp.getRoot(), "video-staging");
        File chosen = put(new File(root, "v1-1"), "a.mp4", "mine").getParentFile();
        put(new File(staging, "dead/1"), "t.mp4", "t");

        // No preferences: nothing says which folder is chosen, so nothing goes.
        assertFalse(VideoStaging.sweepIfReadable(staging, root, null));
        // A key that is not a valid id is not "absent" either.
        FakePrefs odd = new FakePrefs();
        odd.map.put(VideoImport.KEY_VIDEO_FOLDER, "../x");
        assertFalse(VideoStaging.sweepIfReadable(staging, root, odd));
        assertEquals("mine", new String(bytes(new File(chosen, "a.mp4"))));
        assertTrue(new File(staging, "dead/1").isDirectory());

        // Readable and naming the folder: it stays, the rest goes.
        File other = put(new File(root, "v0-0"), "z.mp4", "z");
        assertTrue(VideoStaging.sweepIfReadable(staging, root, storedVideoPrefs()));
        assertTrue(chosen.isDirectory());
        assertFalse(other.getParentFile().exists());
        assertFalse(staging.exists());
    }

    @Test
    public void aFailedWriteIsNotRolledBack() throws IOException {
        FakePrefs prefs = storedVideoPrefs();
        prefs.lands = false;
        VideoStaging.Write write = new VideoStaging.Write(prefs, "video:b.mp4", HINT_KEY, "new hint", 30);
        assertFalse(write.commit("v2-2"));
        // Memory names the new folder (as Android's does); no second commit follows.
        assertEquals("v2-2", prefs.getString(VideoImport.KEY_VIDEO_FOLDER, null));
        assertEquals(1, prefs.commits);
    }

    @Test
    public void stagedRateWrittenOnlyOnDone() throws IOException {
        FakePrefs prefs = storedVideoPrefs();
        File staged = new File(tmp.getRoot(), "video-staging/visit/1");
        put(staged, "b.mp4", "new");
        assertTrue(new VideoVariants.Meta("b.mp4", "video/mp4", 100, 100, 30f, 1000L, 3L, false, false,
            null, "hint").write(staged));

        assertEquals(60, prefs.getInt(ShaderStore.KEY_VIDEO_RATE, 30));

        // Done computes the rate the video allows and stores it with the choice, in the one write.
        int rate = VideoImport.rateAfterImport(staged, ShaderStore.readVideoRate(prefs));
        assertEquals(30, rate);
        assertEquals(60, prefs.getInt(ShaderStore.KEY_VIDEO_RATE, 30));
        assertTrue(new VideoStaging.Write(prefs, "video:b.mp4", HINT_KEY, "hint", rate).commit("v2-2"));
        assertEquals(30, prefs.getInt(ShaderStore.KEY_VIDEO_RATE, 30));
        assertEquals("v2-2", prefs.getString(VideoImport.KEY_VIDEO_FOLDER, null));
    }

    @Test
    public void aPreferencesReadSeesTheLatestWrite() {
        FakePrefs prefs = storedVideoPrefs();
        assertEquals("v1-1", VideoImport.readId(prefs));
        assertTrue(new VideoStaging.Write(prefs, "video:b.mp4", HINT_KEY, "h", 0).commit("v2-2"));
        assertEquals("a read never lags the write", "v2-2", VideoImport.readId(prefs));
        prefs.map.put(VideoImport.KEY_VIDEO_FOLDER, "");
        assertNull(VideoImport.readId(prefs));
    }

    private static final class ProcessDied extends RuntimeException {}
}
