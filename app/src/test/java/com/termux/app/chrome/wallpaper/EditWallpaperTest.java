package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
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
import java.util.Arrays;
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
        /** What reached the phone's lock screen through {@link #setLock}, in order. */
        final List<WallpaperSlots.Choice> lockSets = new ArrayList<>();

        @Override public void setLock(@NonNull WallpaperSlots.Choice choice, @NonNull WallpaperSlots.Callback cb) {
            lockSets.add(choice);
            cb.onDone(true, null);
        }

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

        @Override public boolean revertAsStep() {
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

    /**
     * The emulator round: a photo tried in edit mode, then the window rebuilt under it (a colour
     * or configuration change: carry parks the visit, the activity's teardown releases it, the
     * rebuilt window's instance attaches the restored journal), then a framing result delivered
     * to the rebuilt window. Both tries are live and journaled, and Done sets the newest.
     */
    @Test public void editModePhotoPickSurvivesRecreate() throws IOException {
        InnerSlots inner = new InnerSlots();
        wallpaper.slots(inner).apply(WallpaperSlots.Slot.HOME, WallpaperSlots.Choice.photo(picked("a.png")), null);
        env.drain();
        File tried = engine.candidate();
        assertNotNull(tried);

        // The window is rebuilt: carry() parks, onDestroy releases, onCreate builds a new instance.
        wallpaper.park();
        wallpaper.release();
        EditWallpaper rebuilt = new EditWallpaper(engine, env, () -> refreshes++);
        EditJournal restored = new EditJournal();
        rebuilt.attach(restored);
        env.drain();
        assertTrue("the try survives the rebuild", engine.isPending());
        assertEquals(tried.getName(), port.onScreen);
        assertEquals("its Undo step comes back", 1, restored.size());

        // The framing result reaches the rebuilt window's picker.
        List<String> results = new ArrayList<>();
        rebuilt.slots(inner).apply(WallpaperSlots.Slot.HOME, WallpaperSlots.Choice.photo(picked("b.png")),
            (ok, error) -> results.add(ok + ":" + error));
        env.drain();
        assertEquals("true:null", results.get(0));
        assertEquals(2, restored.size());
        File newest = engine.candidate();
        assertEquals(newest.getName(), port.onScreen);
        assertEquals("nothing reached the phone yet", 0, port.phoneSets);
        assertEquals(0, inner.applies);

        rebuilt.leaving(true);
        rebuilt.attach(null);
        env.drain();
        assertEquals("Done sets the newest try", newest.getName(), port.phone);
        assertEquals(1, port.phoneSets);
        assertEquals(0, copies());
    }

    /** A window that saved its state but was not rebuilt (it resumed) puts the try back on Back. */
    @Test public void aParkUndoneByResumeStillPutsTheTryBack() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        wallpaper.park();
        wallpaper.unpark();
        close(false);
        env.drain();
        assertEquals("committed", port.onScreen);
        assertFalse(engine.isPending());
        assertEquals(0, copies());
    }

    /** A Lock pick in edit mode is kept for Done: never set at pick time, set once on Done, gone on Back. */
    @Test public void editModeLockPickWaitsForDone() throws IOException {
        InnerSlots inner = new InnerSlots();
        List<String> results = new ArrayList<>();
        wallpaper.slots(inner).apply(WallpaperSlots.Slot.LOCK, WallpaperSlots.Choice.photo(picked("l.png")),
            (ok, error) -> results.add(ok + ":" + error));
        env.drain();
        assertEquals("true:null", results.get(0));
        assertEquals("the phone is untouched", 0, inner.applies);
        assertEquals(0, port.phoneSets);
        assertTrue(env.lockSets.isEmpty());
        assertEquals("one Undo step", 1, journal.size());
        assertEquals("its own copy is kept", 1, copies());

        // Back: nothing reaches the lock screen and the copy goes.
        close(false);
        env.drain();
        assertTrue(env.lockSets.isEmpty());
        assertEquals(0, inner.applies);
        assertEquals(0, copies());

        // Undo takes a Lock try back: Done then sets nothing.
        EditJournal second = new EditJournal();
        wallpaper.attach(second);
        wallpaper.slots(inner).apply(WallpaperSlots.Slot.LOCK, WallpaperSlots.Choice.photo(picked("m.png")), null);
        env.drain();
        assertTrue(second.undo());
        close(true);
        env.drain();
        assertTrue(env.lockSets.isEmpty());
        assertEquals(0, copies());

        // Done sets the newest Lock try once, after Home, and its copy then goes.
        EditJournal third = new EditJournal();
        wallpaper.attach(third);
        wallpaper.slots(inner).apply(WallpaperSlots.Slot.LOCK, WallpaperSlots.Choice.photo(picked("n.png")), null);
        wallpaper.slots(inner).apply(WallpaperSlots.Slot.LOCK, WallpaperSlots.Choice.sameAsHome(), null);
        env.drain();
        assertEquals(2, third.size());
        close(true);
        env.drain();
        assertEquals(1, env.lockSets.size());
        assertTrue(env.lockSets.get(0).sameAsHome);
        assertEquals(0, inner.applies);
        assertEquals(0, copies());
    }

    /** A Lock photo tried before a rebuild is set by the rebuilt window's Done. */
    @Test public void aLockTryRidesTheRebuild() throws IOException {
        InnerSlots inner = new InnerSlots();
        wallpaper.slots(inner).apply(WallpaperSlots.Slot.LOCK, WallpaperSlots.Choice.photo(picked("l.png")), null);
        env.drain();
        wallpaper.park();
        wallpaper.release();
        env.drain();
        assertEquals("the copy stays for the rebuilt window", 1, copies());
        EditWallpaper rebuilt = new EditWallpaper(engine, env, () -> { });
        EditJournal restored = new EditJournal();
        rebuilt.attach(restored);
        env.drain();
        assertEquals(1, restored.size());
        rebuilt.leaving(true);
        rebuilt.attach(null);
        env.drain();
        assertEquals(1, env.lockSets.size());
        assertTrue(env.lockSets.get(0).photoFile.getName().startsWith("l-"));
        assertEquals(0, inner.applies);
        assertEquals(0, copies());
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

    /** The card's scene hears each photo try and its end, so a photo after a shader stops its preview. */
    @Test public void photoTriesAreToldToTheCardsScene() throws IOException {
        List<String> told = new ArrayList<>();
        wallpaper.setPhotoTries(new EditWallpaper.PhotoTries() {
            @Override public void tried(@NonNull File photo) {
                told.add("tried");
            }

            @Override public void gone(@NonNull File photo) {
                told.add("gone");
            }
        });
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        assertEquals(java.util.Collections.singletonList("tried"), told);

        // Undo takes the try back: the scene hears it, so the shader before it plays again.
        assertFalse(journal.undo());
        env.drain();
        assertEquals(java.util.Arrays.asList("tried", "gone"), told);
    }

    /** Done tells the scene's page first, whatever it goes on to set: the page keeps its frame rate then. */
    @Test public void doneIsToldToTheCardsScene_beforeAnythingIsSet() throws IOException {
        for (boolean video : new boolean[] {false, true}) {
            for (boolean done : new boolean[] {true, false}) {
                List<String> told = new ArrayList<>();
                wallpaper.setPhotoTries(new EditWallpaper.PhotoTries() {
                    @Override public void tried(@NonNull File photo) {
                    }

                    @Override public void gone(@NonNull File photo) {
                    }

                    @Override public void done() {
                        told.add("done");
                    }
                });
                wallpaper.setMotion(new EditWallpaper.Motion() {
                    @Override public boolean pending() {
                        return video;
                    }

                    @Override public void commit(@androidx.annotation.NonNull Runnable over) {
                        told.add("set");
                    }
                });
                wallpaper.attach(new EditJournal());
                wallpaper.leaving(done);
                env.drain();
                assertEquals("video " + video + ", done " + done,
                    !done ? java.util.Collections.emptyList()
                        : video ? java.util.Arrays.asList("done", "set") : java.util.Collections.singletonList("done"), told);
            }
        }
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

    @Test public void undoAfterRevertShowsTheTriedPhotoAndLockAgain() throws IOException {
        InnerSlots inner = new InnerSlots();
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        wallpaper.show(picked("b.png"), false, null);
        wallpaper.slots(inner).apply(WallpaperSlots.Slot.LOCK, WallpaperSlots.Choice.photo(picked("l.png")), null);
        env.drain();
        String b = engine.candidate().getName();

        assertEquals(EditJournal.RevertResult.DONE, journal.revertAsStep());
        env.drain();
        assertEquals("committed", port.onScreen);
        assertFalse(engine.isPending());
        assertEquals("nothing left that Done would keep", 0, journal.changes());

        while (journal.changes() == 0) {
            journal.undo();
            env.drain();
        }
        assertEquals("the photo in view before the Revert", b, port.onScreen);
        assertEquals("both photos and the Lock are steps again", 3, journal.changes());
        close(true);
        env.drain();
        assertEquals(b, port.phone);
        assertEquals(1, env.lockSets.size());
        assertEquals(0, copies());
    }

    @Test public void theFirstPhotoLandingUnderARevertLeavesNothingToKeep() throws IOException {
        OtherDomain other = new OtherDomain();
        journal.register(other);
        journal.recorded(other, other.steps.push("move"));
        wallpaper.show(picked("a.png"), false, null);
        journal.revertAsStep();
        env.drain();

        assertEquals("committed", port.onScreen);
        assertTrue("no photo is left as a change", journal.changes() <= 1);
        close(true);
        env.drain();
        assertEquals("Done sets nothing", 0, port.phoneSets);
    }

    @Test public void aPhotoLandingUnderARevertLeavesNothingToKeep() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        // The next one's success is waiting on the main thread as Revert is pressed.
        wallpaper.show(picked("b.png"), false, null);
        env.runWorkerOne();
        assertEquals(EditJournal.RevertResult.DONE, journal.revertAsStep());
        env.drain();

        assertEquals("committed", port.onScreen);
        assertEquals(0, journal.changes());
    }

    @Test public void doneAfterRevertSetsNothing() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        journal.revertAsStep();
        env.drain();

        close(true);
        env.drain();

        assertEquals("committed", port.onScreen);
        assertEquals(0, port.phoneSets);
        assertFalse(engine.isPending());
        assertEquals("no tried copy is left behind", 0, copies());
    }

    @Test public void aPhotoTriedAfterARevertIsTheOneDoneSets() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        journal.revertAsStep();
        env.drain();
        wallpaper.show(picked("b.png"), false, null);
        env.drain();
        String b = engine.candidate().getName();
        assertEquals(1, journal.changes());

        close(true);
        env.drain();

        assertEquals(b, port.phone);
    }

    @Test public void aWindowRebuiltAfterARevertCarriesNoTry() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        journal.revertAsStep();
        env.drain();
        wallpaper.park();
        wallpaper.release();
        EditJournal restored = new EditJournal();
        new EditWallpaper(engine, env, () -> { }).attach(restored);
        env.drain();

        assertEquals(0, restored.size());
        assertEquals("committed", port.onScreen);
        assertEquals(0, copies());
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

    @Test public void releaseWithPendingPreviewRestoresCommittedPhoto() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        assertTrue(engine.isPending());
        // The activity is destroyed without edit mode leaving.
        wallpaper.release();
        env.drain();
        assertEquals("committed", port.onScreen);
        assertFalse(engine.isPending());
        assertTrue(engine.candidateFiles().isEmpty());
        assertEquals(0, copies());
        // The recreated activity's next Done has nothing of the old visit's to set.
        EditWallpaper next = new EditWallpaper(engine, env, () -> { });
        next.attach(new EditJournal());
        next.leaving(true);
        env.drain();
        assertEquals(0, port.phoneSets);
        assertEquals("committed", port.phone);
    }

    @Test public void releaseLeavesANewerActivitysPreview() throws IOException {
        EditWallpaper newer = new EditWallpaper(engine, env, () -> { });
        newer.attach(new EditJournal());
        newer.show(picked("a.png"), false, null);
        env.drain();
        wallpaper.release();
        env.drain();
        assertTrue(engine.isPending());
    }

    @Test public void donePreservesLockPhotoLandedWhileCommitWaits() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        // Lock follows Home until a Lock photo is set on the other worker, which wins the lock
        // while Done's commit waits for it.
        port.onBegin = () -> env.lock = WallpaperSlots.Choice.photo();
        close(true);
        env.drain();
        assertEquals(1, port.phoneSets);
        assertEquals("Home only: the Lock photo that landed stays", 1, port.lastFlags);
    }

    @Test public void doneAfterNewerSceneDoesNotStopIt() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        // A live scene's still replaces Home while the photo is tried.
        port.foreignHomeSet("scene");
        close(true);
        env.drain();
        assertEquals(0, port.phoneSets);
        assertEquals("scene", port.onScreen);
        assertEquals("scene", port.phone);
        assertEquals("the scene keeps running", 0, env.photoChosen);
        assertEquals(0, copies());
    }

    @Test public void undoWhileAnotherPreviewIsInFlightKeepsJournalAligned() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        File copyOfA = engine.candidate();
        // Photo b is on the worker when Undo is pressed for a.
        wallpaper.show(picked("b.png"), false, null);
        assertFalse(journal.undo());
        env.drain();
        File copyOfB = engine.candidate();
        assertNotNull(copyOfB);
        assertEquals(copyOfB.getName(), port.onScreen);
        assertEquals("both tries are steps, as both are on the chain", 2, journal.size());
        // Undo walks back through b, then a, as the screen does.
        assertFalse(journal.undo());
        env.drain();
        assertEquals(copyOfA, engine.candidate());
        assertEquals(1, journal.size());
        assertFalse(journal.undo());
        env.drain();
        assertEquals("committed", port.onScreen);
        assertEquals(0, journal.size());
    }

    @Test public void failedRevertWithTwoPhotosKeepsUndoHistory() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        wallpaper.show(picked("b.png"), false, null);
        env.drain();
        port.failRestore = true;
        journal.revert();
        env.drain();
        assertTrue(engine.isPending());
        assertEquals(2, journal.size());
        // The restore works again: Undo reaches the committed picture.
        port.failRestore = false;
        assertFalse(journal.undo());
        env.drain();
        assertFalse(journal.undo());
        env.drain();
        assertEquals("committed", port.onScreen);
        assertFalse(engine.isPending());
        assertEquals(0, journal.size());
    }

    @Test public void revertWhileAnotherPreviewIsInFlightLeavesNoPhotoStep() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        // Photo b is on the worker when Revert is pressed.
        wallpaper.show(picked("b.png"), false, null);
        journal.revert();
        env.drain();
        assertEquals("committed", port.onScreen);
        assertFalse(engine.isPending());
        assertEquals(0, journal.size());
        assertEquals(0, copies());

        // Its success already waiting on the main thread instead.
        wallpaper.show(picked("c.png"), false, null);
        env.drain();
        wallpaper.show(picked("d.png"), false, null);
        env.runWorkerOne();
        journal.revert();
        env.drain();
        assertEquals("committed", port.onScreen);
        assertEquals(0, journal.size());
    }

    @Test public void leaveAfterUndoingAllPhotosDeletesCopies() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        wallpaper.show(picked("b.png"), false, null);
        env.drain();
        assertFalse(journal.undo());
        env.drain();
        assertFalse(journal.undo());
        env.drain();
        assertFalse(engine.isPending());
        close(false);
        env.drain();
        assertTrue(engine.candidateFiles().isEmpty());
        assertEquals(0, copies());
    }

    @Test public void watcherFollowsPreviewUndoAndDone() throws IOException {
        List<String> heard = new ArrayList<>();
        wallpaper.setPhotoWatcher(new EditWallpaper.PhotoWatcher() {
            @Override public void shown(File tried) {
                heard.add("shown " + (tried == null ? null : tried.getName()));
            }

            @Override public void committed(EditWallpaper.Outcome outcome) {
                File photo = outcome.photo;
                heard.add("committed " + (photo == null ? outcome.kind : photo.getName()) + " exists="
                    + (photo != null && photo.isFile()));
            }
        });
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        String a = engine.candidate().getName();
        wallpaper.show(picked("b.png"), false, null);
        env.drain();
        String b = engine.candidate().getName();
        assertFalse(journal.undo());
        env.drain();
        close(true);
        env.drain();
        assertEquals(Arrays.asList("shown " + a, "shown " + b, "shown " + a, "committed " + a + " exists=true"), heard);
        assertEquals(a, port.phone);
        assertEquals(0, copies());

        // A visit with no photo step: Done set nothing.
        heard.clear();
        wallpaper.attach(journal);
        close(true);
        env.drain();
        assertEquals(Arrays.asList("committed KEPT exists=false"), heard);

        // Revert, then Back: the committed picture.
        heard.clear();
        wallpaper.attach(journal);
        wallpaper.show(picked("c.png"), false, null);
        env.drain();
        journal.revert();
        env.drain();
        close(false);
        env.drain();
        assertEquals(4, heard.size());
        assertEquals("shown null", heard.get(1));
        assertEquals("shown null", heard.get(2));
        assertEquals("Back reports the committed picture kept", "committed KEPT exists=false", heard.get(3));

        // A failed set: the screen goes back and Done set nothing.
        heard.clear();
        wallpaper.attach(journal);
        wallpaper.show(picked("d.png"), false, null);
        env.drain();
        port.commitError = "wallpaper_failed";
        close(true);
        env.drain();
        assertEquals("shown null", heard.get(1));
        assertEquals("committed FAILED exists=false", heard.get(2));
        assertEquals("the phone's picture is back", port.phone, port.onScreen);
    }

    private PendingWallpaper.Listener wallpaperListener() {
        PendingWallpaper.Listener l = engine.listener();
        assertNotNull(l);
        return l;
    }

    @Test public void doneAfterFailedReleaseDoesNotCommitOldPreview() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        // The activity is torn down and putting the wallpaper back fails.
        port.failRestore = true;
        wallpaper.release();
        env.drain();
        assertTrue("the failed teardown left the preview", engine.isPending());
        // The recreated activity opens edit mode and taps Done without picking anything; the
        // put-back still fails on the way.
        EditWallpaper next = new EditWallpaper(engine, env, () -> { });
        next.attach(new EditJournal());
        next.leaving(true);
        env.drain();
        assertEquals("nothing reaches the phone", 0, port.phoneSets);
        assertEquals("committed", port.phone);
        // Once the put-back works, the next visit settles it before anything else.
        port.failRestore = false;
        next.attach(new EditJournal());
        next.leaving(true);
        env.drain();
        assertEquals(0, port.phoneSets);
        assertEquals("committed", port.onScreen);
        assertFalse(engine.isPending());
    }

    @Test public void failedReleaseKeepsRecoveryWithoutRetainingActivity() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        port.failRestore = true;
        wallpaper.release();
        env.drain();
        // Recovery stays possible: the preview and its copy are kept...
        assertTrue(engine.isPending());
        assertEquals(1, engine.candidateFiles().size());
        assertTrue(engine.candidateFiles().get(0).isFile());
        // ...but the engine holds no part of the released controller.
        assertNotNull(engine.owner());
        assertNotSame(wallpaper, engine.owner());
        assertFalse(engine.owner() instanceof EditWallpaper);
        assertNull(engine.listener());
        // The next activity's visit puts it back.
        port.failRestore = false;
        EditWallpaper next = new EditWallpaper(engine, env, () -> { });
        next.attach(new EditJournal());
        env.drain();
        assertFalse(engine.isPending());
        assertEquals("committed", port.onScreen);
        assertNull(engine.owner());
        assertEquals(0, copies());
    }

    @Test public void committedCopySurvivesAnotherPreviewBeforeCallback() throws IOException {
        final File[] heard = {null};
        final boolean[] existed = {false};
        wallpaper.setPhotoWatcher(new EditWallpaper.PhotoWatcher() {
            @Override public void shown(File tried) {
            }

            @Override public void committed(EditWallpaper.Outcome outcome) {
                File photo = outcome.photo;
                if (photo == null) return;
                heard[0] = photo;
                existed[0] = photo.isFile();
            }
        });
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        close(true);
        // Done's commit ran; its callback waits on the main thread while the worker runs ahead
        // with a preview of a new visit, which prunes the copies.
        env.runWorkerOne();
        wallpaper.attach(new EditJournal());
        wallpaper.show(picked("b.png"), false, null);
        while (!env.worker.isEmpty()) env.runWorkerOne();
        env.drain();
        assertNotNull(heard[0]);
        assertTrue("the set copy exists while the watcher hears of it", existed[0]);
        assertFalse("and goes afterwards", heard[0].isFile());
        assertEquals(1, port.phoneSets);
        assertTrue("the new preview stands", engine.isPending());
    }

    @Test public void doneAfterAFailedBackDoesNotCommitThatVisitsPreview() throws IOException {
        wallpaper.show(picked("a.png"), false, null);
        env.drain();
        // Back out of edit mode, and putting the wallpaper back fails.
        port.failRestore = true;
        close(false);
        env.drain();
        assertTrue(engine.isPending());
        // The same activity's next visit: Done without a pick sets nothing of the last one.
        wallpaper.attach(new EditJournal());
        close(true);
        env.drain();
        assertEquals(0, port.phoneSets);
        assertEquals("committed", port.phone);
    }

    @Test public void aPickOlderThanTheMotionStepDoesNotWinWhileANewerOneFailed() throws IOException {
        final int[] committed = {0};
        wallpaper.setMotion(new EditWallpaper.Motion() {
            @Override public boolean pending() {
                return true;
            }

            @Override public void commit(@androidx.annotation.NonNull Runnable over) {
                committed[0]++;
            }
        });
        // A pick is asked for and stays in flight; the video step comes after it; a later pick fails.
        wallpaper.show(picked("a.png"), false, null);
        Runnable heldPick = env.worker.pollLast();
        assertNotNull(heldPick);
        wallpaper.recordMotion(() -> true);
        wallpaper.show(new File(tmp.getRoot(), "missing.png"), false, null);
        env.drain();
        close(true);
        env.drain();
        assertEquals("the video step is the newest choice that stands", 1, committed[0]);
    }
}
