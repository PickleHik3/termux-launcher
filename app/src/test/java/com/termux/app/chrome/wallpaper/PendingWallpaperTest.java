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
import java.util.ArrayList;
import java.util.List;

/** The pending picture's state machine against a fake system: what is on screen, what was set on the phone, what is on disk. */
public class PendingWallpaperTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    /** A fake screen and phone: the shown name, the committed one, the kept previous. */
    private static final class FakePort implements PendingWallpaper.Port {
        String onScreen = "committed";
        String phone = "committed";
        String previous;
        boolean marker;
        boolean failShow;
        boolean failKeep;
        String commitError;
        int phoneSets;
        final List<File> originals = new ArrayList<>();

        @Override public boolean keepPrevious() {
            if (failKeep) return false;
            previous = onScreen;
            return true;
        }
        @Override public boolean showInApp(File picture) {
            if (failShow) return false;
            onScreen = picture.getName();
            return true;
        }
        @Override public boolean restorePrevious() {
            if (previous == null) return false;
            onScreen = previous;
            return true;
        }
        @Override public void dropPrevious() {
            previous = null;
        }
        @Override public String commitOnPhone(File picture, int flags, String recordLock) {
            if (commitError != null) return commitError;
            phone = picture.getName();
            onScreen = phone;
            phoneSets++;
            return null;
        }
        @Override public void keepOriginal(File original) {
            originals.add(original);
        }
        @Override public void markPending(boolean pending) {
            marker = pending;
        }
        @Override public boolean markerPresent() {
            return marker;
        }
        @Override public boolean commitLanded() {
            return phone.equals(onScreen) && !"committed".equals(phone);
        }
    }

    private File pic(String name) throws IOException {
        File f = new File(tmp.getRoot(), name);
        assertTrue(f.createNewFile() || f.isFile());
        return f;
    }

    @Test public void showTriesOnScreenWithoutTouchingThePhone() throws IOException {
        FakePort port = new FakePort();
        PendingWallpaper p = new PendingWallpaper(port);
        assertNull(p.show(pic("a"), null));
        assertEquals("a", port.onScreen);
        assertEquals("committed", port.phone);
        assertEquals(0, port.phoneSets);
        assertTrue(p.isPending());
        assertTrue(port.marker);
        assertEquals("committed", port.previous);
    }

    @Test public void showAgainKeepsTheFirstPreviousAndSetsNothing() throws IOException {
        FakePort port = new FakePort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        p.show(pic("b"), null);
        assertEquals("b", port.onScreen);
        assertEquals("committed", port.previous);
        assertEquals(0, port.phoneSets);
    }

    @Test public void undoWalksBackInAppOnlyToTheCommittedPicture() throws IOException {
        FakePort port = new FakePort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        p.show(pic("b"), null);
        assertTrue(p.undo());
        assertEquals("a", port.onScreen);
        assertTrue(p.isPending());
        assertTrue(p.undo());
        assertEquals("committed", port.onScreen);
        assertFalse(p.isPending());
        assertFalse(port.marker);
        assertNull(port.previous);
        assertFalse(p.undo());
        assertEquals(0, port.phoneSets);
    }

    @Test public void redoShowsTheUndoneCandidateAgainEvenFromCommitted() throws IOException {
        FakePort port = new FakePort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        p.undo();
        assertTrue(p.canRedo());
        assertTrue(p.redo());
        assertEquals("a", port.onScreen);
        assertTrue(port.marker);
        assertEquals("committed", port.previous);
        assertFalse(p.canRedo());
    }

    @Test public void aNewShowAfterUndoForgetsTheRedoTail() throws IOException {
        FakePort port = new FakePort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        p.show(pic("b"), null);
        p.undo();
        p.show(pic("c"), null);
        assertFalse(p.canRedo());
        p.undo();
        assertEquals("a", port.onScreen);
    }

    @Test public void commitSetsThePhoneOnceAndKeepsTheOriginal() throws IOException {
        FakePort port = new FakePort();
        PendingWallpaper p = new PendingWallpaper(port);
        File original = pic("orig");
        p.show(pic("a"), null);
        p.show(pic("b"), original);
        assertNull(p.commit(1, null));
        assertEquals(1, port.phoneSets);
        assertEquals("b", port.phone);
        assertEquals(1, port.originals.size());
        assertEquals(original, port.originals.get(0));
        assertFalse(p.isPending());
        assertFalse(port.marker);
        assertNull(port.previous);
        assertNull(p.commit(1, null));
        assertEquals(1, port.phoneSets);
    }

    @Test public void aFailedCommitKeepsTheCandidatePending() throws IOException {
        FakePort port = new FakePort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        port.commitError = "wallpaper_failed";
        assertEquals("wallpaper_failed", p.commit(1, null));
        assertTrue(p.isPending());
        assertTrue(port.marker);
        port.commitError = null;
        assertNull(p.commit(1, null));
        assertEquals("a", port.phone);
    }

    @Test public void discardPutsTheCommittedPictureBackAndSetsNothing() throws IOException {
        FakePort port = new FakePort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        p.show(pic("b"), null);
        assertTrue(p.discard());
        assertEquals("committed", port.onScreen);
        assertEquals("committed", port.phone);
        assertEquals(0, port.phoneSets);
        assertFalse(p.isPending());
        assertFalse(p.canRedo());
        assertFalse(port.marker);
        assertTrue(p.discard());
    }

    @Test public void aShowThatCannotBeKeptOrShownChangesNothing() throws IOException {
        FakePort port = new FakePort();
        PendingWallpaper p = new PendingWallpaper(port);
        port.failKeep = true;
        assertEquals("preview_failed", p.show(pic("a"), null));
        assertFalse(port.marker);
        assertFalse(p.isPending());
        port.failKeep = false;
        port.failShow = true;
        assertEquals("preview_failed", p.show(pic("a"), null));
        assertFalse(port.marker);
        assertNull(port.previous);
        assertEquals("committed", port.onScreen);
        port.failShow = false;
        p.show(pic("a"), null);
        port.failShow = true;
        assertEquals("preview_failed", p.show(pic("b"), null));
        assertEquals("a", p.candidate().getName());
        assertTrue(port.marker);
    }

    @Test public void nullAndMissingPicturesAreNotFound() {
        PendingWallpaper p = new PendingWallpaper(new FakePort());
        assertEquals("not_found", p.show(null, null));
        assertEquals("not_found", p.show(new File(tmp.getRoot(), "nope"), null));
        assertFalse(p.isPending());
        assertFalse(p.undo());
        assertFalse(p.redo());
        assertNull(p.candidate());
    }

    @Test public void eachShowAndUndoIsOneStepWithItsInverse() throws IOException {
        FakePort port = new FakePort();
        PendingWallpaper p = new PendingWallpaper(port);
        List<PendingWallpaper.Step> steps = new ArrayList<>();
        p.setListener(steps::add);
        File a = pic("a");
        File b = pic("b");
        p.show(a, null);
        p.show(b, null);
        assertEquals(2, steps.size());
        assertNull(steps.get(0).from);
        assertEquals(a, steps.get(0).to);
        assertEquals(a, steps.get(1).from);
        assertEquals(b, steps.get(1).to);
        p.undo();
        assertEquals(b, steps.get(2).from);
        assertEquals(a, steps.get(2).to);
    }

    @Test public void pastTheLimitTheOldestStopsBeingAnUndoTarget() throws IOException {
        FakePort port = new FakePort();
        PendingWallpaper p = new PendingWallpaper(port);
        for (int i = 0; i < PendingWallpaper.MAX_CANDIDATES + 3; i++) p.show(pic("p" + i), null);
        int undone = 0;
        while (p.undo()) undone++;
        assertEquals(PendingWallpaper.MAX_CANDIDATES, undone);
        assertEquals("committed", port.onScreen);
    }

    @Test public void aProcessThatDiedPendingComesBackOnTheCommittedPicture() throws IOException {
        FakePort port = new FakePort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        // The process dies here: the phone still holds the committed picture, the screen the candidate.
        assertEquals("committed", port.phone);
        assertEquals("a", port.onScreen);
        assertTrue(PendingWallpaper.recoverAfterProcessDeath(port));
        assertEquals("committed", port.onScreen);
        assertFalse(port.marker);
        assertNull(port.previous);
        assertFalse(PendingWallpaper.recoverAfterProcessDeath(port));
    }

    @Test public void aDeathAfterTheCommitLandedKeepsTheCommittedCandidate() throws IOException {
        FakePort port = new FakePort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        port.commitOnPhone(pic("a"), 1, null);
        assertTrue(PendingWallpaper.recoverAfterProcessDeath(port));
        assertEquals("a", port.onScreen);
        assertFalse(port.marker);
    }

    @Test public void aRecoveryThatCannotRestoreKeepsTheMarker() {
        FakePort port = new FakePort();
        port.marker = true;
        port.previous = null;
        assertTrue(PendingWallpaper.recoverAfterProcessDeath(port));
        assertTrue(port.marker);
    }
}
