package com.termux.app.chrome.wallpaper;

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
import java.util.ArrayList;
import java.util.List;

/** The pending picture's state machine against a fake system: what is on screen, what was set on the phone, what is on disk. */
public class PendingWallpaperTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private File pic(String name) throws IOException {
        File f = new File(tmp.getRoot(), name);
        assertTrue(f.createNewFile() || f.isFile());
        return f;
    }

    @Test public void showTriesOnScreenWithoutTouchingThePhone() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        assertNull(p.show(pic("a"), null));
        assertEquals("a", port.onScreen);
        assertEquals("committed", port.phone);
        assertEquals(0, port.phoneSets);
        assertTrue(p.isPending());
        assertTrue(port.record != null);
        assertEquals("committed", port.previous);
    }

    @Test public void showAgainKeepsTheFirstPreviousAndSetsNothing() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        p.show(pic("b"), null);
        assertEquals("b", port.onScreen);
        assertEquals("committed", port.previous);
        assertEquals(0, port.phoneSets);
    }

    @Test public void undoWalksBackInAppOnlyToTheCommittedPicture() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        p.show(pic("b"), null);
        assertTrue(p.undo());
        assertEquals("a", port.onScreen);
        assertTrue(p.isPending());
        assertTrue(p.undo());
        assertEquals("committed", port.onScreen);
        assertFalse(p.isPending());
        assertFalse(port.record != null);
        assertNull(port.previous);
        assertFalse(p.undo());
        assertEquals(0, port.phoneSets);
    }

    @Test public void redoShowsTheUndoneCandidateAgainEvenFromCommitted() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        p.undo();
        assertTrue(p.canRedo());
        assertTrue(p.redo());
        assertEquals("a", port.onScreen);
        assertTrue(port.record != null);
        assertEquals("committed", port.previous);
        assertFalse(p.canRedo());
    }

    @Test public void aNewShowAfterUndoForgetsTheRedoTail() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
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
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        File original = pic("orig");
        p.show(pic("a"), null);
        p.show(pic("b"), original);
        assertNull(p.commit(1, null));
        assertEquals(1, port.phoneSets);
        assertEquals("b", port.phone);
        assertEquals("orig", port.original);
        assertFalse(p.isPending());
        assertFalse(port.record != null);
        assertNull(port.previous);
        assertNull(p.commit(1, null));
        assertEquals(1, port.phoneSets);
    }

    @Test public void aFailedCommitKeepsTheCandidatePending() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        port.commitError = "wallpaper_failed";
        assertEquals("wallpaper_failed", p.commit(1, null));
        assertTrue(p.isPending());
        assertTrue(port.record != null);
        port.commitError = null;
        assertNull(p.commit(1, null));
        assertEquals("a", port.phone);
    }

    @Test public void discardPutsTheCommittedPictureBackAndSetsNothing() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        p.show(pic("b"), null);
        assertTrue(p.discard());
        assertEquals("committed", port.onScreen);
        assertEquals("committed", port.phone);
        assertEquals(0, port.phoneSets);
        assertFalse(p.isPending());
        assertFalse(p.canRedo());
        assertFalse(port.record != null);
        assertTrue(p.discard());
    }

    @Test public void aShowThatCannotBeKeptOrShownChangesNothing() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        port.failKeep = true;
        assertEquals("preview_failed", p.show(pic("a"), null));
        assertFalse(port.record != null);
        assertFalse(p.isPending());
        port.failKeep = false;
        port.failShow = true;
        assertEquals("preview_failed", p.show(pic("a"), null));
        assertFalse(port.record != null);
        assertNull(port.previous);
        assertEquals("committed", port.onScreen);
        port.failShow = false;
        p.show(pic("a"), null);
        port.failShow = true;
        assertEquals("preview_failed", p.show(pic("b"), null));
        assertEquals("a", p.candidate().getName());
        assertTrue(port.record != null);
    }

    @Test public void nullAndMissingPicturesAreNotFound() {
        PendingWallpaper p = new PendingWallpaper(new FakeWallpaperPort());
        assertEquals("not_found", p.show(null, null));
        assertEquals("not_found", p.show(new File(tmp.getRoot(), "nope"), null));
        assertFalse(p.isPending());
        assertFalse(p.undo());
        assertFalse(p.redo());
        assertNull(p.candidate());
    }

    @Test public void eachShowAndUndoIsOneStepWithItsInverse() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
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
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        for (int i = 0; i < PendingWallpaper.MAX_CANDIDATES + 3; i++) p.show(pic("p" + i), null);
        int undone = 0;
        while (p.undo()) undone++;
        assertEquals(PendingWallpaper.MAX_CANDIDATES, undone);
        assertEquals("committed", port.onScreen);
    }

    @Test public void aProcessThatDiedPendingComesBackOnTheCommittedPicture() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        // The process dies here: the phone still holds the committed picture, the screen the candidate.
        assertEquals("committed", port.phone);
        assertEquals("a", port.onScreen);
        assertTrue(PendingWallpaper.recoverAfterProcessDeath(port));
        assertEquals("committed", port.onScreen);
        assertFalse(port.record != null);
        assertNull(port.previous);
        assertFalse(PendingWallpaper.recoverAfterProcessDeath(port));
    }

    @Test public void aDeathAfterTheCommitLandedKeepsTheCommittedCandidate() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        port.commitOnPhone(pic("a"), 1, null);
        port.record = PendingWallpaper.Txn.COMMITTED;
        assertTrue(PendingWallpaper.recoverAfterProcessDeath(port));
        assertEquals("a", port.onScreen);
        assertFalse(port.record != null);
    }

    @Test public void aRecoveryThatCannotRestoreKeepsTheMarker() {
        FakeWallpaperPort port = new FakeWallpaperPort();
        port.record = PendingWallpaper.Txn.PREVIEWING;
        port.previous = null;
        assertTrue(PendingWallpaper.recoverAfterProcessDeath(port));
        assertTrue(port.record != null);
    }

    @Test public void failedPromotionPreservesCurrentWallpaper() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        port.failShow = true;
        assertEquals("preview_failed", p.show(pic("a"), null));
        assertEquals("committed", port.onScreen);
        assertNull(port.record);
        assertFalse(p.isPending());
        // And when the previous picture cannot be put back either, the snapshot and record stay.
        port.failRestore = true;
        assertEquals("preview_failed", p.show(pic("a"), null));
        assertEquals("committed", port.previous);
        assertEquals(PendingWallpaper.Txn.PREVIEWING, port.record);
        port.failShow = false;
        port.failRestore = false;
        assertTrue(p.discard());
        assertEquals("committed", port.onScreen);
        assertNull(port.record);
        assertNull(port.previous);
    }

    @Test public void markerWriteFailurePreventsPreview() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        port.failRecord = true;
        assertEquals("preview_failed", p.show(pic("a"), null));
        assertEquals("committed", port.onScreen);
        assertNull(port.previous);
        assertNull(port.record);
        assertFalse(p.isPending());
    }

    @Test public void interruptedSnapshotLeavesNoActiveTransaction() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        port.failKeep = true;
        assertEquals("preview_failed", p.show(pic("a"), null));
        assertNull(port.record);
        assertFalse(port.previousPartial);
        assertEquals("committed", port.onScreen);
        // A death mid-snapshot: no record yet, so recovery restores nothing.
        FakeWallpaperPort dying = new FakeWallpaperPort();
        dying.crashAt = 1;
        try {
            new PendingWallpaper(dying).show(pic("b"), null);
        } catch (FakeWallpaperPort.Crash expected) {
            // the snapshot was the first call; the record would have been the second
        }
        dying.crashAt = -1;
        assertNull(dying.record);
        assertFalse(PendingWallpaper.recoverAfterProcessDeath(dying));
        assertEquals("committed", dying.onScreen);
        assertNull(dying.previous);
    }

    @Test public void lockOnlyCommitRestoresHome() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), pic("orig-a"));
        assertEquals("a", port.onScreen);
        assertNull(p.commit(2, "photo"));
        assertEquals("a", port.phone);
        assertEquals("committed", port.onScreen);
        assertEquals("orig-committed", port.original);
        assertNull(port.record);
        assertNull(port.previous);
        assertFalse(p.isPending());
    }

    @Test public void commitWithoutUsableOriginalDoesNotExposeOldPhoto() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("b"), null);
        assertNull(p.commit(1, null));
        assertNull(port.original);

        FakeWallpaperPort failing = new FakeWallpaperPort();
        PendingWallpaper q = new PendingWallpaper(failing);
        failing.failKeepOriginal = true;
        q.show(pic("c"), pic("orig-c"));
        assertNull(q.commit(1, null));
        assertNull(failing.original);

        FakeWallpaperPort good = new FakeWallpaperPort();
        PendingWallpaper r = new PendingWallpaper(good);
        r.show(pic("d"), pic("orig-d"));
        assertNull(r.commit(1, null));
        assertEquals("orig-d", good.original);
    }

    @Test public void undoRetainsEveryJournalledWallpaperStep() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        List<PendingWallpaper.Step> dropped = new ArrayList<>();
        List<PendingWallpaper.Step> rebased = new ArrayList<>();
        p.setListener(new PendingWallpaper.Listener() {
            @Override public void onStep(PendingWallpaper.Step step) {
            }

            @Override public void onDropped(PendingWallpaper.Step step) {
                dropped.add(step);
            }

            @Override public void onRebased(PendingWallpaper.Step step) {
                rebased.add(step);
            }
        });
        assertEquals(50, PendingWallpaper.MAX_CANDIDATES);
        for (int i = 0; i < 50; i++) assertNull(p.show(pic("p" + i), null));
        assertTrue(dropped.isEmpty());
        int undone = 0;
        while (p.undo()) {
            undone++;
            if (undone < 50) assertEquals("p" + (49 - undone), port.onScreen);
        }
        assertEquals(50, undone);
        assertEquals("committed", port.onScreen);
        // One past the bound: the oldest is dropped and the journal is told.
        for (int i = 0; i < 50; i++) p.redo();
        assertNull(p.show(pic("extra"), null));
        assertEquals(1, dropped.size());
        assertEquals("p0", dropped.get(0).to.getName());
        assertNull(dropped.get(0).from);
        // The next oldest is rebased onto the committed picture, and undo crosses the boundary.
        assertEquals(1, rebased.size());
        assertNull(rebased.get(0).from);
        assertEquals("p1", rebased.get(0).to.getName());
        int back = 0;
        while (p.undo()) back++;
        assertEquals(50, back);
        assertEquals("committed", port.onScreen);
        assertNull(port.record);
    }

    @Test public void showAfterFailedRecoveryPreservesSnapshot() throws IOException {
        // A death left a candidate on screen, the record and the only snapshot; recovery could not restore.
        FakeWallpaperPort port = new FakeWallpaperPort();
        port.onScreen = "cand";
        port.previous = "committed";
        port.record = PendingWallpaper.Txn.PREVIEWING;
        port.failRestore = true;
        assertTrue(PendingWallpaper.recoverAfterProcessDeath(port));
        assertEquals("committed", port.previous);
        port.failRestore = false;
        // A new engine (a new process) previews: the snapshot is kept, not replaced by "cand".
        PendingWallpaper p = new PendingWallpaper(port);
        assertNull(p.show(pic("next"), null));
        assertEquals("committed", port.previous);
        assertEquals(PendingWallpaper.Txn.PREVIEWING, port.record);
        assertTrue(p.discard());
        assertEquals("committed", port.onScreen);
        assertNull(port.record);
        assertNull(port.previous);

        // A set that landed (COMMITTED) leaves a stale snapshot: a new preview takes its own.
        FakeWallpaperPort landed = new FakeWallpaperPort();
        landed.onScreen = "set";
        landed.previous = "old";
        landed.record = PendingWallpaper.Txn.COMMITTED;
        PendingWallpaper q = new PendingWallpaper(landed);
        assertNull(q.show(pic("n2"), null));
        assertEquals("set", landed.previous);
    }

    @Test public void restorePersistsPreferencesBeforeClearingRecord() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        assertTrue(p.discard());
        assertTrue(port.prefsDurableWhenRecordCleared);
        assertNull(port.record);

        // Preferences that did not reach the file: the record and the snapshot stay.
        FakeWallpaperPort failing = new FakeWallpaperPort();
        PendingWallpaper q = new PendingWallpaper(failing);
        q.show(pic("b"), null);
        failing.failRestorePrefs = true;
        assertFalse(q.discard());
        assertEquals(PendingWallpaper.Txn.PREVIEWING, failing.record);
        assertEquals("committed", failing.previous);
        failing.failRestorePrefs = false;
        assertTrue(q.discard());
        assertNull(failing.record);

        // The same through recovery after a death.
        FakeWallpaperPort dead = new FakeWallpaperPort();
        dead.onScreen = "a";
        dead.previous = "committed";
        dead.record = PendingWallpaper.Txn.PREVIEWING;
        dead.failRestorePrefs = true;
        assertTrue(PendingWallpaper.recoverAfterProcessDeath(dead));
        assertEquals(PendingWallpaper.Txn.PREVIEWING, dead.record);
        assertEquals("committed", dead.previous);
    }

    @Test public void lockCommitRetryOnlyRestoresHome() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), pic("orig-a"));
        port.failLockRestoreOnce = true;
        assertEquals("restore_failed", p.commit(2, "photo"));
        assertTrue(p.isPending());
        assertEquals(PendingWallpaper.Txn.LOCK_SET, port.record);
        assertNull(p.commit(2, "photo"));
        assertEquals(1, port.phoneSets);
        assertEquals("a", port.phone);
        assertEquals("committed", port.onScreen);
        assertNull(port.record);
        assertNull(port.previous);
        assertFalse(p.isPending());
    }

    @Test public void failedRecordRemovalKeepsSnapshot() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        port.failClearTxn = true;
        // The picture is back, so the engine says so; the record and snapshot stay for a retry.
        assertTrue(p.discard());
        assertNull(p.candidate());
        assertEquals("committed", port.onScreen);
        assertEquals("committed", port.previous);
        assertNotNull(port.record);
        port.failClearTxn = false;
        assertTrue(p.discard());
        assertNull(port.previous);

        // After a death, a record that will not go keeps its snapshot for the next start.
        FakeWallpaperPort dead = new FakeWallpaperPort();
        dead.onScreen = "a";
        dead.previous = "committed";
        dead.record = PendingWallpaper.Txn.PREVIEWING;
        dead.failClearTxn = true;
        assertTrue(PendingWallpaper.recoverAfterProcessDeath(dead));
        assertEquals("committed", dead.previous);
        dead.failClearTxn = false;
        assertTrue(PendingWallpaper.recoverAfterProcessDeath(dead));
        assertNull(dead.previous);
    }

    @Test public void applyDuringPreviewPreservesLatestCommit() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        int[] abandoned = {0};
        p.setListener(new PendingWallpaper.Listener() {
            @Override public void onStep(PendingWallpaper.Step step) {
            }

            @Override public void onAbandoned() {
                abandoned[0]++;
            }
        });
        assertNull(p.show(pic("a"), null));
        // The snapshot and the preview ran inside one transaction: no other set fits between.
        assertEquals(0, port.stepsOutsideTxn);
        assertEquals(0, port.depth);
        port.foreignHomeSet("b");
        // Undo must not put the stale snapshot back over the newer set.
        assertFalse(p.undo());
        assertEquals("b", port.onScreen);
        assertNull(p.candidate());
        assertNull(port.record);
        assertNull(port.previous);
        assertEquals(1, abandoned[0]);
        assertFalse(PendingWallpaper.recoverAfterProcessDeath(port));
        assertEquals("b", port.onScreen);

        // A new preview snapshots the newer picture, and Revert puts that one back.
        assertNull(p.show(pic("c"), null));
        assertEquals("b", port.previous);
        assertTrue(p.discard());
        assertEquals("b", port.onScreen);
        assertEquals(0, port.stepsOutsideTxn);
    }

    @Test public void aForeignSetDuringPreviewIsNotRolledBackByDiscardOrCommit() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        port.foreignHomeSet("b");
        assertTrue(p.discard());
        assertEquals("b", port.onScreen);

        p.show(pic("c"), null);
        port.foreignHomeSet("d");
        // Nothing is pending any more: the commit sets nothing.
        assertNull(p.commit(1, null));
        assertEquals("d", port.phone);
        assertEquals("d", port.onScreen);
    }

    @Test public void theEnginesOwnLockSetDoesNotLookForeign() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        port.failLockRestoreOnce = true;
        assertEquals("restore_failed", p.commit(3 & ~1, "photo"));
        // A Home+Lock commit by the engine bumps the count too; it must not drop its own hold.
        p.show(pic("b"), null);
        assertNull(p.commit(1, null));
        assertEquals("b", port.phone);
        assertNull(port.record);
    }

    @Test public void changedLockChoiceAfterRestoreFailure() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        port.failLockRestoreOnce = true;
        assertEquals("restore_failed", p.commit(2, "photo"));
        assertEquals(1, port.phoneSets);
        // The same candidate with another Lock choice is a new request: it is set again.
        port.failLockRestoreOnce = true;
        assertEquals("restore_failed", p.commit(2, "same_as_home"));
        assertEquals(2, port.phoneSets);
        assertEquals("same_as_home", port.lastRecordLock);
        assertNull(p.commit(2, "same_as_home"));
        assertEquals(2, port.phoneSets);
        assertEquals("committed", port.onScreen);
        assertFalse(p.isPending());
    }

    @Test public void aLockCleanupBlocksOtherStepsUntilHomeIsBack() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        p.show(pic("b"), null);
        port.failRestore = true;
        assertEquals("restore_failed", p.commit(2, "photo"));
        // Home cannot be put back: no undo, redo or new preview runs over the cleanup.
        assertFalse(p.undo());
        assertEquals("preview_failed", p.show(pic("c"), null));
        assertEquals("b", port.onScreen);
        port.failRestore = false;
        // The next step finishes the cleanup first: Home is back and the lock commit is done.
        assertFalse(p.undo());
        assertEquals("committed", port.onScreen);
        assertFalse(p.isPending());
        assertEquals(1, port.phoneSets);
        assertNull(port.record);
    }

    @Test public void undoWithAStuckRecordStillReportsTheRestoredPicture() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        p.show(pic("a"), null);
        port.failClearTxn = true;
        assertTrue(p.undo());
        assertNull(p.candidate());
        assertEquals("committed", port.onScreen);
        assertNotNull(port.record);
        assertEquals("committed", port.previous);
        // The hold is kept: the next preview reuses the snapshot of the committed picture.
        port.failClearTxn = false;
        assertNull(p.show(pic("b"), null));
        assertEquals("committed", port.previous);
        assertTrue(p.discard());
        assertNull(port.record);
        assertNull(port.previous);
    }

    @Test public void theCandidateBoundIsTheJournalBound() {
        assertEquals(com.termux.app.journal.EditJournal.MAX_ENTRIES, PendingWallpaper.MAX_CANDIDATES);
    }
}
