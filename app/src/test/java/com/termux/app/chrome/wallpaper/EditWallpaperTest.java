package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.journal.EditJournal;
import com.termux.app.journal.StepStack;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Edit mode's wallpaper over a fake engine port and hand-run threads: the visit's own copies of
 * tried photos, where Done sets them, the order of a close against a request in flight, Undo and
 * Revert against the worker, the scene a preview leaves alone, and the engine's listener.
 */
@RunWith(RobolectricTestRunner.class)
public class EditWallpaperTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    /** The worker and the main thread as two queues the test runs by hand. */
    private final class FakeEnv implements EditWallpaper.Env {
        final ArrayDeque<Runnable> worker = new ArrayDeque<>();
        final ArrayDeque<Runnable> main = new ArrayDeque<>();
        WallpaperSlots.Choice lock = WallpaperSlots.Choice.sameAsHome();
        int photoChosen;

        @Override public void onWorker(@NonNull Runnable task) {
            worker.add(task);
        }

        @Override public void onMain(@NonNull Runnable task) {
            main.add(task);
        }

        @NonNull @Override public File candidateDir() {
            return new File(tmp.getRoot(), "candidates");
        }

        @NonNull @Override public WallpaperSlotPlan.Inputs inputs() {
            return new WallpaperSlotPlan.Inputs(lock);
        }

        @Override public void photoChosen() {
            photoChosen++;
        }

        @Override public boolean recoverAfterProcessDeath() {
            return false;
        }

        void runWorkerOne() {
            worker.poll().run();
        }

        /** Runs both queues until neither has work. */
        void drain() {
            while (!worker.isEmpty() || !main.isEmpty()) {
                while (!worker.isEmpty()) worker.poll().run();
                while (!main.isEmpty()) main.poll().run();
            }
        }
    }

    /** Another domain of the journal (the looks, the Dock): each step undoes nothing. */
    private static final class OtherDomain implements EditJournal.Domain {
        final StepStack<String> steps = new StepStack<>();

        @NonNull @Override public String id() {
            return EditJournal.DOMAIN_DOCK;
        }

        @Override public boolean hasStep(long token) {
            return steps.has(token);
        }

        @Override public boolean undoLast() {
            steps.removeLast();
            return true;
        }

        @Override public boolean revertAll() {
            steps.clear();
            return true;
        }

        @Override public void forget(long token) {
            steps.forget(token);
        }

        @Override public boolean survivesRebuild() {
            return false;
        }
    }

    /** A picker that only counts what reached the phone through it. */
    private static final class InnerSlots implements WallpaperPickerPage.Slots {
        int applies;
        int appOnly;

        @NonNull @Override public WallpaperSlots.State read() {
            return new WallpaperSlots.State(WallpaperSlots.Choice.photo(), WallpaperSlots.Choice.sameAsHome());
        }

        @Override public void apply(@NonNull WallpaperSlots.Slot slot, @NonNull WallpaperSlots.Choice choice,
                                    WallpaperSlots.Callback cb) {
            applies++;
            if (cb != null) cb.onDone(true, null);
        }

        @Override public void applyAppOnly(@NonNull WallpaperSlots.Choice choice, WallpaperSlots.Callback cb) {
            appOnly++;
            if (cb != null) cb.onDone(true, null);
        }
    }

    private FakeEnv env;
    private FakeWallpaperPort port;
    private PendingWallpaper engine;
    private EditWallpaper wallpaper;
    private EditJournal journal;
    private int refreshes;

    @Before public void setUp() {
        env = new FakeEnv();
        port = new FakeWallpaperPort();
        port.requireFiles = true;
        engine = new PendingWallpaper(port);
        wallpaper = new EditWallpaper(engine, env, () -> refreshes++);
        journal = new EditJournal();
        wallpaper.attach(journal);
    }

    /** A pending photo of the picker's, as framing leaves it. */
    private File picked(String name) throws IOException {
        File dir = new File(tmp.getRoot(), "pending");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        File f = new File(dir, name);
        Files.write(f.toPath(), name.getBytes());
        return f;
    }

    private void close(boolean done) {
        wallpaper.leaving(done);
        wallpaper.attach(null);
    }

    private int copies() {
        String[] names = env.candidateDir().list();
        return names == null ? 0 : names.length;
    }

    @Test public void reopeningPickerKeepsPreviewSource() throws IOException {
        File a = picked("a.png");
        File b = picked("b.png");
        wallpaper.show(a, false, null);
        env.drain();
        wallpaper.show(b, false, null);
        env.drain();
        File copyOfA = engine.candidateFiles().get(0);
        // The picker opens again: a fresh page clears every pending photo it had.
        assertTrue(a.delete());
        assertTrue(b.delete());
        // Undo still shows the first photo...
        assertFalse(journal.undo());
        env.drain();
        assertEquals(1, journal.size());
        assertEquals(copyOfA.getName(), port.onScreen);
        // ...and Done still sets it.
        close(true);
        env.drain();
        assertEquals(copyOfA.getName(), port.phone);
        assertEquals(1, port.phoneSets);
        assertEquals(0, copies());
    }

    @Test public void donePreservesLockPhotoChosenAfterPreview() throws IOException {
        // Lock follows Home when the photo is tried...
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        // ...then a photo of its own is chosen for Lock.
        env.lock = WallpaperSlots.Choice.photo();
        close(true);
        env.drain();
        assertEquals(1, port.phoneSets);
        assertEquals("Home only: the Lock photo stays", 1, port.lastFlags);

        // Still following Home at Done: both screens take it.
        env.lock = WallpaperSlots.Choice.sameAsHome();
        wallpaper.attach(journal);
        wallpaper.show(picked("b.png"), false, null);
        env.drain();
        close(true);
        env.drain();
        assertEquals(3, port.lastFlags);
    }

    @Test public void closeDuringPlanningDoesNotPreview() throws IOException {
        InnerSlots inner = new InnerSlots();
        WallpaperPickerPage.Slots slots = wallpaper.slots(inner);
        List<String> results = new ArrayList<>();
        slots.apply(WallpaperSlots.Slot.HOME, WallpaperSlots.Choice.photo(picked("a.png")),
            (ok, error) -> results.add(ok + ":" + error));
        // The plan is made on the worker; edit mode closes before its answer reaches the main thread.
        env.runWorkerOne();
        close(false);
        env.drain();
        assertEquals("committed", port.onScreen);
        assertFalse(engine.isPending());
        assertEquals(0, inner.applies);
        assertEquals(1, results.size());
        assertEquals("false:closed", results.get(0));
        assertEquals(0, copies());
    }

    @Test public void aShowQueuedBeforeACloseIsPutBack() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        // Back is pressed while the try is still on the worker: the close runs after it.
        close(false);
        env.drain();
        assertEquals("committed", port.onScreen);
        assertFalse(engine.isPending());
        assertEquals(0, copies());
    }

    @Test public void revertRestoresPhotoAfterOtherDomainsEvictItsEntry() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        OtherDomain other = new OtherDomain();
        journal.register(other);
        for (int i = 0; i < EditJournal.MAX_ENTRIES; i++) journal.recorded(other, other.steps.push("move"));
        // The photo's entry left the bounded history; its picture is still on screen.
        assertTrue(engine.isPending());
        assertEquals(EditJournal.RevertResult.DONE, journal.revert());
        env.drain();
        assertEquals("committed", port.onScreen);
        assertFalse(engine.isPending());
        close(true);
        env.drain();
        assertEquals(0, port.phoneSets);
        assertEquals("committed", port.phone);
    }

    @Test public void failedUndoKeepsJournalEntry() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        port.failRestore = true;
        assertFalse(journal.undo());
        // A second press while the first is on the worker does not queue another.
        assertFalse(journal.undo());
        assertEquals(1, env.worker.size());
        env.drain();
        assertEquals(1, journal.size());
        assertTrue(engine.isPending());
        // Once the restore works, Undo takes the step.
        port.failRestore = false;
        assertFalse(journal.undo());
        env.drain();
        assertEquals(0, journal.size());
        assertEquals("committed", port.onScreen);
    }

    @Test public void launcherOnlyPhotoCanBeReverted() throws IOException {
        InnerSlots inner = new InnerSlots();
        WallpaperPickerPage.Slots slots = wallpaper.slots(inner);
        slots.applyAppOnly(WallpaperSlots.Choice.photo(picked("a.png")), null);
        env.drain();
        assertEquals(0, inner.appOnly);
        assertEquals(0, port.appOnlySets);
        assertTrue(engine.isPending());
        assertEquals(1, journal.size());
        assertEquals(EditJournal.RevertResult.DONE, journal.revert());
        env.drain();
        assertEquals("committed", port.onScreen);
        close(true);
        env.drain();
        assertEquals(0, port.appOnlySets);

        // Kept until Done, it is set for the launcher alone: the phone keeps its wallpaper.
        wallpaper.attach(journal);
        slots.applyAppOnly(WallpaperSlots.Choice.photo(picked("b.png")), null);
        env.drain();
        close(true);
        env.drain();
        assertEquals(1, port.appOnlySets);
        assertEquals(0, port.phoneSets);
        assertEquals("committed", port.phone);
    }

    @Test public void discardPhotoRestoresActiveScene() throws IOException {
        WallpaperPickerPage.Slots slots = wallpaper.slots(new InnerSlots());
        List<Boolean> reported = new ArrayList<>();
        slots.apply(WallpaperSlots.Slot.HOME, WallpaperSlots.Choice.photo(picked("a.png")),
            (ok, error) -> reported.add(ok && wallpaper.reportingPreview()));
        env.drain();
        // The picker's host hears a preview, so a running scene is left alone...
        assertEquals(1, reported.size());
        assertTrue(reported.get(0));
        assertFalse(wallpaper.reportingPreview());
        assertEquals(0, env.photoChosen);
        // ...and Back keeps it: the still comes back and nothing ended the scene.
        close(false);
        env.drain();
        assertEquals("committed", port.onScreen);
        assertEquals(0, env.photoChosen);

        // Done sets the photo, and only then does the scene end.
        wallpaper.attach(journal);
        slots.apply(WallpaperSlots.Slot.HOME, WallpaperSlots.Choice.photo(picked("b.png")), null);
        env.drain();
        close(true);
        env.drain();
        assertEquals(1, env.photoChosen);
    }

    @Test public void activityTeardownDetachesListener() {
        assertSame(engine.listener(), wallpaperListener());
        wallpaper.release();
        assertNull(engine.listener());

        // Leaving edit mode lets go too; a newer activity's listener is not taken by an older one.
        EditWallpaper newer = new EditWallpaper(engine, env, () -> { });
        wallpaper.attach(new EditJournal());
        newer.attach(new EditJournal());
        PendingWallpaper.Listener installed = engine.listener();
        assertNotNull(installed);
        wallpaper.release();
        assertSame(installed, engine.listener());
        newer.leaving(false);
        assertNull(engine.listener());
    }

    private PendingWallpaper.Listener wallpaperListener() {
        PendingWallpaper.Listener l = engine.listener();
        assertNotNull(l);
        return l;
    }
}
