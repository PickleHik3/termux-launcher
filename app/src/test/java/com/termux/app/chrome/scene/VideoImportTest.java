package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class VideoImportTest {

    private static void assertSafe(String name) {
        assertFalse(name.isEmpty());
        assertTrue(name, WallpaperMotion.safeName(name));
        assertEquals(WallpaperMotion.Kind.VIDEO, WallpaperMotion.video(name).kind);
    }

    @Test
    public void plainNamesStay() {
        assertEquals("loop.mp4", VideoImport.safeName("loop.mp4", "video/mp4"));
        assertEquals("my loop-1_a.mkv", VideoImport.safeName("my loop-1_a.mkv", "video/x-matroska"));
    }

    @Test
    public void unsafeCharactersBecomeUnderscores() {
        assertEquals("b_c.mp4", VideoImport.safeName("a/b:c.mp4", "video/mp4"));
        String name = VideoImport.safeName("..//etc\\pass:wd\n.mp4", "video/mp4");
        assertSafe(name);
        assertFalse(name.startsWith("."));
        assertFalse(name.contains("/"));
        assertFalse(name.contains(":"));
    }

    @Test
    public void emptyAndDotNamesGetADefault() {
        assertSafe(VideoImport.safeName(null, null));
        assertSafe(VideoImport.safeName("", "video/mp4"));
        assertSafe(VideoImport.safeName("..", "video/mp4"));
        assertSafe(VideoImport.safeName("   ", null));
    }

    @Test
    public void gifGetsItsExtension() {
        assertEquals("anim.gif", VideoImport.safeName("anim", "image/gif"));
        assertEquals("anim.GIF", VideoImport.safeName("anim.GIF", "image/gif"));
        assertTrue(VideoImport.isGif("anim.GIF"));
        assertFalse(VideoImport.isGif("anim.mp4"));
        assertFalse(VideoImport.isGif(null));
    }

    @Test
    public void convertedNameIsMp4() {
        assertEquals("anim.mp4", VideoImport.mp4Name("anim.gif"));
        assertEquals("a b.mp4", VideoImport.mp4Name("a b.GIF"));
        assertEquals("video.mp4", VideoImport.mp4Name(".gif"));
    }

    @Test
    public void longNamesAreCutKeepingTheExtension() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 300; i++) sb.append('x');
        String name = VideoImport.safeName(sb + ".mp4", "video/mp4");
        assertTrue(name.length() <= 100);
        assertTrue(name.endsWith(".mp4"));
        assertSafe(name);
    }

    @org.junit.Rule public final org.junit.rules.TemporaryFolder tmp = new org.junit.rules.TemporaryFolder();

    private java.io.File put(java.io.File dir, String name, String body) throws java.io.IOException {
        assertTrue(dir.isDirectory() || dir.mkdirs());
        java.io.File f = new java.io.File(dir, name);
        java.nio.file.Files.write(f.toPath(), body.getBytes());
        return f;
    }

    @Test
    public void aKeepThatCannotMoveEverythingPutsWhatMovedBack() throws java.io.IOException {
        java.io.File video = new java.io.File(tmp.getRoot(), "video");
        java.io.File keep = new java.io.File(tmp.getRoot(), "video-kept/1-1");
        put(video, "a.mp4", "a");
        put(video, "b.mp4", "b");
        // A non-empty folder under one name makes that file's rename fail.
        put(new java.io.File(keep, "a.mp4"), "x", "x");
        put(new java.io.File(keep, "b.mp4"), "x", "x");
        assertFalse(VideoImport.keepAside(video, keep));
        assertTrue(new java.io.File(video, "a.mp4").isFile());
        assertTrue(new java.io.File(video, "b.mp4").isFile());
    }

    @Test
    public void aKeepMovesTheStoredVideoAndPutBackReturnsIt() throws java.io.IOException {
        java.io.File video = new java.io.File(tmp.getRoot(), "video");
        java.io.File keep = new java.io.File(tmp.getRoot(), "video-kept/1-1");
        put(video, "a.mp4", "a");
        assertTrue(VideoImport.keepAside(video, keep));
        assertFalse(new java.io.File(video, "a.mp4").exists());
        put(video, "new.mp4", "n");
        VideoImport.putBack(video, keep);
        assertTrue(new java.io.File(video, "a.mp4").isFile());
        assertFalse(new java.io.File(video, "new.mp4").exists());
        assertFalse(keep.exists());
    }

    @Test
    public void staleKeepsRestoreTheOldestVideoAndDropTheRest() throws java.io.IOException {
        java.io.File video = new java.io.File(tmp.getRoot(), "video");
        java.io.File root = new java.io.File(tmp.getRoot(), "video-kept");
        put(video, "preview.mp4", "p");
        put(new java.io.File(root, "100-2"), "second.mp4", "2");
        put(new java.io.File(root, "100-1"), "mine.mp4", "1");
        java.io.File alive = new java.io.File(root, "200-3");
        put(alive, "live.mp4", "l");
        String name = VideoImport.restoreStale(video, java.util.Collections.singleton(alive));
        assertEquals("mine.mp4", name);
        assertTrue(new java.io.File(video, "mine.mp4").isFile());
        assertFalse("the unconfirmed preview is gone", new java.io.File(video, "preview.mp4").exists());
        assertFalse(new java.io.File(root, "100-1").exists());
        assertFalse(new java.io.File(root, "100-2").exists());
        assertTrue("a live visit's keep is left alone", new java.io.File(alive, "live.mp4").isFile());
    }

    @Test
    public void nothingStaleRestoresNothing() throws java.io.IOException {
        java.io.File video = new java.io.File(tmp.getRoot(), "video");
        put(video, "a.mp4", "a");
        assertEquals(null, VideoImport.restoreStale(video, java.util.Collections.emptySet()));
        assertTrue(new java.io.File(video, "a.mp4").isFile());
    }

    @Test
    public void aConfirmedKeepIsDroppedNotRestoredAfterADeath() throws java.io.IOException {
        java.io.File video = new java.io.File(tmp.getRoot(), "video");
        java.io.File root = new java.io.File(tmp.getRoot(), "video-kept");
        put(video, "confirmed.mp4", "c");
        java.io.File keep = new java.io.File(root, "100-1");
        put(keep, "old.mp4", "o");
        VideoImport.markCommitted(java.util.Collections.singletonList(keep));
        assertEquals(null, VideoImport.restoreStale(video, java.util.Collections.emptySet()));
        assertTrue("the confirmed video stays", new java.io.File(video, "confirmed.mp4").isFile());
        assertFalse(new java.io.File(video, "old.mp4").exists());
        assertFalse(keep.exists());
    }

    @Test
    public void aConfirmedKeepsMarkerNeverBecomesTheStoredVideo() throws java.io.IOException {
        java.io.File video = new java.io.File(tmp.getRoot(), "video");
        java.io.File keep = new java.io.File(tmp.getRoot(), "video-kept/1-1");
        put(video, "a.mp4", "a");
        assertTrue(VideoImport.keepAside(video, keep));
        VideoImport.markCommitted(java.util.Collections.singletonList(keep));
        VideoImport.putBack(video, keep);
        assertTrue(new java.io.File(video, "a.mp4").isFile());
        assertFalse(new java.io.File(video, VideoImport.COMMITTED_MARKER).exists());
    }

    @Test
    public void aKeepThatCannotBeMadeIsNotLiveAnyMore() throws java.io.IOException {
        java.io.File video = new java.io.File(tmp.getRoot(), "video");
        put(video, "a.mp4", "a");
        // A file where the kept root should be: mkdirs fails.
        java.io.File blocker = new java.io.File(tmp.getRoot(), "video-kept");
        assertTrue(blocker.createNewFile());
        java.io.File keep = new java.io.File(blocker, "1-1");
        VideoImport.ACTIVE_KEEPS.add(keep);
        assertFalse(VideoImport.keepAside(video, keep));
        assertFalse(VideoImport.ACTIVE_KEEPS.contains(keep));
        assertTrue(new java.io.File(video, "a.mp4").isFile());
    }
}
