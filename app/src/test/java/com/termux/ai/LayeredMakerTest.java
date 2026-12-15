package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.ai.LayeredMaker.Phase;
import com.termux.ai.LayeredMaker.State;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** The runner: one make at a time, listeners that come and go without stopping it, cancel and retry. */
public class LayeredMakerTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    private File root;
    private File photo;
    private LayeredFakePorts ports;
    private LayeredMaker maker;

    @Before
    public void setUp() throws Exception {
        root = temp.newFolder("layered");
        photo = temp.newFile("p.png");
        Files.write(photo.toPath(), new byte[] {1, 2, 3});
        ports = new LayeredFakePorts();
        maker = new LayeredMaker(root, dir -> ports,
            runnable -> {
                Thread thread = new Thread(runnable, "test-make");
                thread.setDaemon(true);
                thread.start();
            }, Runnable::run, System::currentTimeMillis);
    }

    @Test
    public void aMakeKeepsTheHomeViewBesideItsPhotoInTheFolder() throws Exception {
        com.termux.app.chrome.WallCanvasRecord record = new com.termux.app.chrome.WallCanvasRecord(
            4000, 2000, new int[] {800, 400, 1300, 1400}, 4000, 2000, new int[] {0, 0, 4000, 2000});
        assertTrue(com.termux.app.chrome.WallCanvasRecord.write(photo, record));
        Hearing done = new Hearing();
        maker.addListener(done);
        LayeredMaker.Started started = maker.start(photo, null, Float.NaN, true);
        assertTrue(started.accepted);
        await(done.ended);
        File home = new File(LayeredStore.dirIn(root, started.id), LayeredStore.HOME_VIEW_FILE);
        assertTrue("the folder holds the photo's home view", com.termux.app.chrome.WallCanvasRecord.fileFor(home).isFile());
        com.termux.app.chrome.WallCanvasRecord kept = com.termux.app.chrome.WallCanvasRecord.read(home, 4000, 2000);
        assertNotNull(kept);
        assertEquals(record, kept);
    }

    @Test
    public void aPhotoWithoutAHomeViewLeavesTheFolderWithout() throws Exception {
        Hearing done = new Hearing();
        maker.addListener(done);
        LayeredMaker.Started started = maker.start(photo, null, Float.NaN, true);
        await(done.ended);
        File home = new File(LayeredStore.dirIn(root, started.id), LayeredStore.HOME_VIEW_FILE);
        assertFalse(com.termux.app.chrome.WallCanvasRecord.fileFor(home).exists());
    }

    /** Collects every state a listener hears and lets a test wait for one that ended. */
    private static final class Hearing implements LayeredMaker.Listener {
        final List<State> states = new CopyOnWriteArrayList<>();
        final CountDownLatch ended = new CountDownLatch(1);
        final CountDownLatch first = new CountDownLatch(1);

        @Override
        public void onState(@NonNull State state) {
            states.add(state);
            first.countDown();
            if (state.ended()) ended.countDown();
        }
    }

    private static void await(CountDownLatch latch) throws InterruptedException {
        assertTrue("timed out", latch.await(10, TimeUnit.SECONDS));
    }

    /** Blocks the depth step until {@code release} is counted down; {@code inside} is counted when it is reached. */
    private CountDownLatch blockDepth(CountDownLatch inside) {
        CountDownLatch release = new CountDownLatch(1);
        ports.inDepth = () -> {
            inside.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        return release;
    }

    @Test
    public void aMakeRunsToDoneAndTheStateKeepsTheResult() throws Exception {
        Hearing hearing = new Hearing();
        maker.addListener(hearing);
        LayeredMaker.Started started = maker.start(photo, null, Float.NaN, true);
        assertTrue(started.accepted);
        await(hearing.ended);
        State done = maker.state();
        assertEquals(Phase.DONE, done.phase);
        assertEquals(started.id, done.id);
        assertEquals("subject", done.front);
        assertEquals(TaiModelCatalog.ORMBG_ID, done.model);
        assertEquals(100, done.percent);
        assertTrue(LayeredStore.isMade(LayeredStore.dirIn(root, started.id)));
        JSONObject json = done.toJson();
        assertTrue(json.getBoolean("ok"));
        assertEquals(started.id, json.getString("id"));
        assertEquals(LayeredStore.dirIn(root, started.id).getPath(), json.getString("folder"));
        assertEquals("subject", json.getString("front"));
        assertTrue(json.getJSONObject("ms").has("download"));
        assertTrue(json.getJSONObject("ms").has("save"));
        // The steps arrived in order and the percent only grew.
        int last = -1;
        for (State s : hearing.states) {
            assertTrue(s.percent >= last);
            last = s.percent;
        }
    }

    @Test
    public void aSecondMakeWhileOneRunsIsRefusedAsBusy() throws Exception {
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch release = blockDepth(inside);
        Hearing hearing = new Hearing();
        maker.addListener(hearing);
        assertTrue(maker.start(photo, null, Float.NaN, true).accepted);
        await(inside);
        LayeredMaker.Started second = maker.start(photo, null, Float.NaN, true);
        assertFalse(second.accepted);
        assertEquals("make_busy", second.code);
        assertTrue(maker.isRunning());
        release.countDown();
        await(hearing.ended);
        assertTrue(maker.start(photo, null, Float.NaN, true).accepted);
    }

    @Test
    public void aListenerAttachedMidMakeIsHandedTheCurrentStepAtOnce() throws Exception {
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch release = blockDepth(inside);
        LayeredMaker.Started started = maker.start(photo, null, Float.NaN, true);
        await(inside);
        Hearing late = new Hearing();
        maker.addListener(late);
        await(late.first);
        State first = late.states.get(0);
        assertEquals(Phase.RUNNING, first.phase);
        assertEquals("depth", first.step);
        assertEquals(started.id, first.id);
        release.countDown();
        await(late.ended);
    }

    @Test
    public void aListenerThatGoesAwayDoesNotCancelTheMake() throws Exception {
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch release = blockDepth(inside);
        Hearing screen = new Hearing();
        maker.addListener(screen);
        LayeredMaker.Started started = maker.start(photo, null, Float.NaN, true);
        await(inside);
        maker.removeListener(screen);
        int heard = screen.states.size();
        release.countDown();
        // A screen that comes back sees the end.
        long until = System.currentTimeMillis() + 10_000;
        while (maker.state().phase == Phase.RUNNING && System.currentTimeMillis() < until) Thread.sleep(5);
        assertEquals(Phase.DONE, maker.state().phase);
        assertEquals(heard, screen.states.size());
        Hearing back = new Hearing();
        maker.addListener(back);
        await(back.ended);
        assertEquals(started.id, back.states.get(0).id);
        assertTrue(LayeredStore.isMade(LayeredStore.dirIn(root, started.id)));
        assertTrue(ports.cancelled.isEmpty());
    }

    @Test
    public void cancelStopsTheMakeAndLeavesNoFolder() throws Exception {
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch release = blockDepth(inside);
        Hearing hearing = new Hearing();
        maker.addListener(hearing);
        LayeredMaker.Started started = maker.start(photo, null, Float.NaN, true);
        await(inside);
        assertTrue(maker.cancel());
        release.countDown();
        await(hearing.ended);
        assertEquals(Phase.CANCELLED, maker.state().phase);
        assertFalse(LayeredStore.dirIn(root, started.id).exists());
        assertEquals(Phase.CANCELLED, hearing.states.get(hearing.states.size() - 1).phase);
        assertFalse(maker.cancel());
    }

    @Test
    public void aFailureIsToldInTheScreensWordsAndLoggedOnce() throws Exception {
        java.util.List<String> logged = new java.util.ArrayList<>();
        LayeredMaker told = new LayeredMaker(root, dir -> ports, runnable -> {
            Thread thread = new Thread(runnable, "test-make");
            thread.setDaemon(true);
            thread.start();
        }, Runnable::run, System::currentTimeMillis, new LayeredMaker.Reporter() {
            @Override public String sentence(MakeFailure failure) {
                return "words for " + failure.cause;
            }

            @Override public void failed(String step, MakeFailure failure, String detail) {
                logged.add(failure.eventReason(step, detail));
            }
        });
        ports.fillResult = LayeredMakeJob.Result.failed("run_failed", "IllegalStateException: bad");
        Hearing done = new Hearing();
        told.addListener(done);
        told.start(photo, null, Float.NaN, true);
        await(done.ended);
        assertEquals(Phase.FAILED, told.state().phase);
        assertEquals("run_failed", told.state().code);
        assertEquals("words for OTHER", told.state().message);
        assertEquals(java.util.Collections.singletonList(
            "step=fill code=run_failed cause=other IllegalStateException: bad"), logged);
    }

    @Test
    public void aFailedMakeCanBeRetriedByItsIdAndTheNextNewMakeClearsTheLeftovers() throws Exception {
        ports.depthResult = LayeredMakeJob.Result.failed("insufficient_memory", "");
        Hearing first = new Hearing();
        maker.addListener(first);
        LayeredMaker.Started started = maker.start(photo, null, Float.NaN, true);
        await(first.ended);
        State failed = maker.state();
        assertEquals(Phase.FAILED, failed.phase);
        assertEquals("insufficient_memory", failed.code);
        assertEquals("depth", failed.step);
        assertFalse(failed.message.isEmpty());
        assertTrue(LayeredStore.dirIn(root, started.id).isDirectory());
        maker.removeListener(first);

        ports.depthResult = LayeredMakeJob.Result.ok();
        Hearing retry = new Hearing();
        maker.addListener(retry);
        // The listener hears the failed state it is attached to, then the retry's.
        LayeredMaker.Started again = maker.start(null, started.id, Float.NaN, true);
        assertTrue(again.accepted);
        assertEquals(started.id, again.id);
        long until = System.currentTimeMillis() + 10_000;
        while (retry.states.isEmpty() || retry.states.get(retry.states.size() - 1).phase != Phase.DONE) {
            assertTrue("timed out", System.currentTimeMillis() < until);
            Thread.sleep(5);
        }
        assertTrue(LayeredStore.isMade(LayeredStore.dirIn(root, started.id)));

        // A failed make with another id is removed when a new make starts.
        ports.subjectResult = new LayeredMakeJob.SubjectResult(false, false, "run_failed", "", "");
        AtomicReference<String> failedId = new AtomicReference<>();
        Hearing second = new Hearing();
        maker.addListener(second);
        failedId.set(maker.start(photo, null, Float.NaN, true).id);
        long until2 = System.currentTimeMillis() + 10_000;
        while (maker.state().phase != Phase.FAILED || !maker.state().id.equals(failedId.get())) {
            assertTrue("timed out", System.currentTimeMillis() < until2);
            Thread.sleep(5);
        }
        assertTrue(LayeredStore.dirIn(root, failedId.get()).isDirectory());
        ports.subjectResult = new LayeredMakeJob.SubjectResult(true, false, "", "", "ormbg");
        LayeredMaker.Started third = maker.start(photo, null, Float.NaN, true);
        assertTrue(third.accepted);
        assertFalse(LayeredStore.dirIn(root, failedId.get()).exists());
        assertNotNull(third.id);
    }

    @Test
    public void badRequestsAreRefusedWithAPlainReason() {
        LayeredMaker.Started noPhoto = maker.start(null, null, Float.NaN, true);
        assertFalse(noPhoto.accepted);
        assertEquals("bad_request", noPhoto.code);
        LayeredMaker.Started missing = maker.start(new File(root, "nope.png"), null, Float.NaN, true);
        assertFalse(missing.accepted);
        LayeredMaker.Started noRetry = maker.start(null, "lnothing", Float.NaN, true);
        assertFalse(noRetry.accepted);
        assertEquals("bad_request", noRetry.code);
        assertFalse(maker.start(null, "../x", Float.NaN, true).accepted);
        assertEquals(Phase.IDLE, maker.state().phase);
    }
}
