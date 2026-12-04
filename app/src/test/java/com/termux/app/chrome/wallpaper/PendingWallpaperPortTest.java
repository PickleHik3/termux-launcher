package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.termux.app.chrome.ManagedWallpaper;

import org.junit.Rule;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.EnumSet;
import java.util.Set;

/**
 * The pending picture's recovery decisions: a process death at every port call of a preview and a
 * commit, and the record file the Android port keeps them in. The Android parts of the port (the
 * exact copy, the preferences, the system set) are not covered here; the decisions they feed are.
 */
@RunWith(RobolectricTestRunner.class)
public class PendingWallpaperPortTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private File pic(String name) throws IOException {
        File f = new File(tmp.getRoot(), name);
        assertTrue(f.createNewFile() || f.isFile());
        return f;
    }

    @Test public void previewInterleavedWithApplyKeepsSourcesSeparate() throws IOException {
        Context app = RuntimeEnvironment.getApplication();
        File previewFile = ManagedWallpaper.previewTempFile(app);
        File applyFile = ManagedWallpaper.tempFile(app);
        assertFalse(previewFile.equals(applyFile));
        File a = pic("a");
        File b = pic("b");
        Files.write(a.toPath(), new byte[] {1});
        Files.write(b.toPath(), new byte[] {2});
        // A preview stages, an apply stages in between, then the preview is read: each its own.
        assertTrue(ManagedWallpaper.stageSource(a, previewFile) != null);
        assertTrue(ManagedWallpaper.stageSource(b, applyFile) != null);
        assertEquals(1, Files.readAllBytes(previewFile.toPath())[0]);
        assertEquals(2, Files.readAllBytes(applyFile.toPath())[0]);
        // The one lock covers both, and a commit's nested apply may take it again.
        WallpaperMutationLock.lock();
        try {
            WallpaperMutationLock.lock();
            assertTrue(WallpaperMutationLock.isHeldByCurrentThread());
            WallpaperMutationLock.unlock();
        } finally {
            WallpaperMutationLock.unlock();
        }
        assertFalse(WallpaperMutationLock.isHeldByCurrentThread());
        // Unproven here: that WallpaperSlots.applyPhotoNow and the port really contend on the
        // lock on a device, and the Android file renames behind previewInApp.
    }

    @Test public void recoveryAtPreviewAndCommitBoundaries() throws IOException {
        File a = pic("a");
        File b = pic("b");
        Set<PendingWallpaper.Txn> seen = EnumSet.noneOf(PendingWallpaper.Txn.class);
        boolean sawNoRecord = false;
        boolean completed = false;
        for (int crashAt = 0; crashAt < 200 && !completed; crashAt++) {
            FakeWallpaperPort port = new FakeWallpaperPort();
            port.crashAt = crashAt;
            PendingWallpaper p = new PendingWallpaper(port);
            try {
                assertNull(p.show(a, pic("orig-a")));
                assertNull(p.show(b, pic("orig-b")));
                assertNull(p.commit(1, null));
                completed = true;
            } catch (FakeWallpaperPort.Crash crash) {
                // the process died here
            }
            PendingWallpaper.Txn atDeath = port.record;
            if (atDeath != null) seen.add(atDeath);
            else sawNoRecord = true;
            port.crashAt = -1;
            PendingWallpaper.recoverAfterProcessDeath(port);
            // Whatever the death point: nothing left to settle...
            assertNull("crashAt " + crashAt, port.record);
            assertNull("crashAt " + crashAt, port.previous);
            // ...the screen wears the picture it knew or the one that landed, never an unconfirmed one...
            if ("committed".equals(port.phone)) {
                assertEquals("crashAt " + crashAt, "committed", port.onScreen);
                assertEquals("crashAt " + crashAt, "orig-committed", port.original);
            } else {
                assertEquals("b", port.phone);
                if (atDeath == PendingWallpaper.Txn.COMMITTED || atDeath == PendingWallpaper.Txn.ORIGINAL_KEPT
                    || atDeath == null) {
                    assertEquals("crashAt " + crashAt, "b", port.onScreen);
                    assertTrue("crashAt " + crashAt,
                        port.original == null || "orig-b".equals(port.original));
                } else {
                    // COMMITTING: the set may or may not have landed; rolled back (documented).
                    assertEquals("crashAt " + crashAt, "committed", port.onScreen);
                }
            }
            // ...and a second recovery has nothing to do.
            assertFalse(PendingWallpaper.recoverAfterProcessDeath(port));
        }
        assertTrue(completed);
        assertTrue(sawNoRecord);
        EnumSet<PendingWallpaper.Txn> homeStates = EnumSet.allOf(PendingWallpaper.Txn.class);
        homeStates.remove(PendingWallpaper.Txn.LOCK_SET); // only a lock-only commit writes it
        assertEquals(homeStates, seen);
    }

    @Test public void recoveryDoesNotDependOnAnyPreference() throws IOException {
        // The record alone decides: PREVIEWING rolls back, COMMITTED keeps, whatever else is stored.
        FakeWallpaperPort rollBack = new FakeWallpaperPort();
        rollBack.onScreen = "a";
        rollBack.previous = "committed";
        rollBack.record = PendingWallpaper.Txn.PREVIEWING;
        assertTrue(PendingWallpaper.recoverAfterProcessDeath(rollBack));
        assertEquals("committed", rollBack.onScreen);

        FakeWallpaperPort keep = new FakeWallpaperPort();
        keep.onScreen = "a";
        keep.phone = "a";
        keep.previous = "committed";
        keep.record = PendingWallpaper.Txn.COMMITTED;
        assertTrue(PendingWallpaper.recoverAfterProcessDeath(keep));
        assertEquals("a", keep.onScreen);
        assertNull(keep.previous);
        assertNull(keep.record);
    }

    @Test public void recoveryAfterOriginalAdoptionKeepsOriginal() throws IOException {
        FakeWallpaperPort port = new FakeWallpaperPort();
        PendingWallpaper p = new PendingWallpaper(port);
        assertNull(p.show(pic("a"), pic("orig-a")));
        // A death after the original was adopted and recorded, before the record is dropped:
        // writeTxn, set, writeTxn, keepOriginal, writeTxn, then clearTxn (the sixth call) crashes.
        port.crashAt = port.calls + 5;
        try {
            p.commit(1, null);
        } catch (FakeWallpaperPort.Crash crash) {
            // died
        }
        assertEquals(PendingWallpaper.Txn.ORIGINAL_KEPT, port.record);
        assertEquals("orig-a", port.original);
        port.crashAt = -1;
        int sets = port.phoneSets;
        assertTrue(PendingWallpaper.recoverAfterProcessDeath(port));
        assertEquals("orig-a", port.original);
        assertEquals("a", port.onScreen);
        assertEquals(sets, port.phoneSets);
        assertNull(port.record);
        assertNull(port.previous);
    }

    @Test public void aRestoreThatFailsKeepsTheSnapshotAndRecordForTheNextStart() {
        FakeWallpaperPort port = new FakeWallpaperPort();
        port.onScreen = "a";
        port.previous = "committed";
        port.record = PendingWallpaper.Txn.COMMITTING;
        port.failRestore = true;
        assertTrue(PendingWallpaper.recoverAfterProcessDeath(port));
        assertEquals(PendingWallpaper.Txn.COMMITTING, port.record);
        assertEquals("committed", port.previous);
        port.failRestore = false;
        assertTrue(PendingWallpaper.recoverAfterProcessDeath(port));
        assertEquals("committed", port.onScreen);
        assertNull(port.record);
    }

    @Test public void recordFileRoundTripsEveryState() throws IOException {
        PendingTxnRecord record = new PendingTxnRecord(new File(tmp.getRoot(), "dir/pending"));
        assertNull(record.read());
        for (PendingWallpaper.Txn state : PendingWallpaper.Txn.values()) {
            assertTrue(record.write(state));
            assertEquals(state, record.read());
        }
        record.clear();
        assertNull(record.read());
        assertFalse(new File(tmp.getRoot(), "dir/pending.tmp").exists());
    }

    @Test public void anEmptyOrUnknownRecordReadsAsPreviewing() throws IOException {
        File file = new File(tmp.getRoot(), "pending");
        PendingTxnRecord record = new PendingTxnRecord(file);
        Files.write(file.toPath(), new byte[0]);
        assertEquals(PendingWallpaper.Txn.PREVIEWING, record.read());
        Files.write(file.toPath(), "garbage".getBytes());
        assertEquals(PendingWallpaper.Txn.PREVIEWING, record.read());
    }

    @Test public void aFailedRecordWriteLeavesTheOldState() throws IOException {
        File dir = new File(tmp.getRoot(), "rec");
        assertTrue(dir.mkdirs());
        File file = new File(dir, "pending");
        PendingTxnRecord record = new PendingTxnRecord(file);
        assertTrue(record.write(PendingWallpaper.Txn.PREVIEWING));
        // A directory where the temporary file goes makes the write fail.
        assertTrue(new File(dir, "pending.tmp").mkdir());
        assertFalse(record.write(PendingWallpaper.Txn.COMMITTING));
        assertEquals(PendingWallpaper.Txn.PREVIEWING, record.read());
    }

    @Test public void failedPreviewDeletionRetainsRecord() throws IOException {
        Context app = RuntimeEnvironment.getApplication();
        File exact = com.termux.app.chrome.WallpaperPictureReader.managedWallpaperExactFile(app);
        //noinspection ResultOfMethodCallIgnored
        exact.delete();
        PendingWallpaperPort port = new PendingWallpaperPort(app);
        // Home had no exact copy of its own when the snapshot was taken.
        assertTrue(port.keepPrevious());
        // The preview cannot be removed (a directory with something in it will not delete).
        assertTrue(exact.mkdirs());
        File inside = new File(exact, "x");
        assertTrue(inside.createNewFile());
        assertTrue(port.writeTxn(PendingWallpaper.Txn.PREVIEWING));
        assertFalse(port.restorePrevious());
        assertTrue(PendingWallpaper.recoverAfterProcessDeath(port));
        assertEquals(PendingWallpaper.Txn.PREVIEWING, port.txn());
        // Once it can go, a retry removes it and settles.
        assertTrue(inside.delete());
        assertTrue(PendingWallpaper.recoverAfterProcessDeath(port));
        assertFalse(exact.exists());
        assertNull(port.txn());
    }

    @Test public void anotherHomeSetMakesTheHoldStale() {
        PendingWallpaperPort port = new PendingWallpaperPort(RuntimeEnvironment.getApplication());
        assertTrue(port.holdCurrent());
        port.holdTaken();
        assertTrue(port.holdCurrent());
        WallpaperMutationLock.homeSetLanded();
        assertFalse(port.holdCurrent());
        port.holdTaken();
        assertTrue(port.holdCurrent());
    }

    @Test public void recoveryKeepsNewerHomeSet() throws IOException {
        Context app = RuntimeEnvironment.getApplication();
        File exact = com.termux.app.chrome.WallpaperPictureReader.managedWallpaperExactFile(app);
        assertTrue(exact.getParentFile().isDirectory() || exact.getParentFile().mkdirs());
        Files.write(exact.toPath(), "committed".getBytes());
        PendingWallpaperPort port = new PendingWallpaperPort(app);
        // A preview is pending: the committed picture is kept aside and the record is on disk...
        assertTrue(port.keepPrevious());
        assertTrue(port.writeTxn(PendingWallpaper.Txn.PREVIEWING));
        Files.write(exact.toPath(), "preview".getBytes());
        // ...when another set (launcherctl, a live scene) lands a newer Home picture.
        Files.write(exact.toPath(), "newer".getBytes());
        WallpaperMutationLock.homeSetLanded(app);
        assertNull(port.txn());
        // The process dies before the preview ends: the next start keeps the newer picture.
        assertFalse(PendingWallpaper.recoverAfterProcessDeath(new PendingWallpaperPort(app)));
        assertEquals("newer", new String(Files.readAllBytes(exact.toPath())));
    }

    @Test public void liveStillAndPhotoApplySerialize() throws Exception {
        // The live still's stage and set run under the one lock: another writer waits for it.
        WallpaperMutationLock.lock();
        boolean[] entered = {false};
        Thread other = new Thread(() -> {
            WallpaperMutationLock.lock();
            entered[0] = true;
            WallpaperMutationLock.unlock();
        });
        try {
            other.start();
            other.join(200);
            assertFalse(entered[0]);
        } finally {
            WallpaperMutationLock.unlock();
        }
        other.join(2000);
        assertTrue(entered[0]);
        String src = new String(Files.readAllBytes(new File(
            "src/main/java/com/termux/app/chrome/wallpaper/LiveWallpaperApplier.java").toPath()),
            java.nio.charset.StandardCharsets.UTF_8);
        int lock = src.indexOf("WallpaperMutationLock.lock()");
        assertTrue(lock > 0);
        assertTrue(src.indexOf("ManagedWallpaper.stageSource(app, stillFile)") > lock);
        assertTrue(src.indexOf("WallpaperMutationLock.unlock()") > src.indexOf("ManagedWallpaper.apply(app, wm, staged"));
    }
}
