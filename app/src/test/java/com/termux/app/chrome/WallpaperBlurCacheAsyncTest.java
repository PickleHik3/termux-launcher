package com.termux.app.chrome;

import android.app.Application;
import android.graphics.Bitmap;
import android.os.Build;
import android.view.View;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayDeque;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** With a worker, a miss answers null now and files the frame when the worker is done. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WallpaperBlurCacheAsyncTest {

    private FakeWallpaperBlurSource source;
    private final ArrayDeque<Runnable> worker = new ArrayDeque<>();
    private int framesReady;
    private WallpaperBlurCache cache;
    private View wallpaperFrame;

    @Before
    public void setUp() {
        source = new FakeWallpaperBlurSource();
        cache = new WallpaperBlurCache(source, null,
            WallpaperBlurCache.DEFAULT_MAX_CACHED_WALLPAPER_BLUR_BYTES, worker::add,
            Runnable::run, () -> framesReady++);
        wallpaperFrame = new View(RuntimeEnvironment.getApplication());
    }

    private void runWorker() {
        while (!worker.isEmpty()) worker.poll().run();
    }

    /**
     * The crash a night-mode flip produced on the phone: the renderer's onDestroy had shut the
     * worker down, and a commit it had booked before that still landed afterwards and asked for a
     * fresh nav-bar crop. A terminated executor rejects the job; the miss must read as a miss.
     */
    @Test
    public void aMissAgainstAShutDownWorkerAnswersNullInsteadOfThrowing() {
        cache = new WallpaperBlurCache(source, null,
            WallpaperBlurCache.DEFAULT_MAX_CACHED_WALLPAPER_BLUR_BYTES,
            job -> { throw new java.util.concurrent.RejectedExecutionException("terminated"); },
            Runnable::run, () -> framesReady++);

        assertNull(cache.obtain(12, wallpaperFrame));

        assertFalse("nothing is left pending on a job that never started", cache.isPending(12));
        assertEquals(0, cache.residentRadiiCount());
        assertEquals(0, framesReady);
    }

    @Test
    public void aMissAnswersNullAndTheFrameLandsWhenTheWorkerIsDone() {
        assertFalse("nothing was asked for", cache.allLanded());
        assertNull(cache.obtain(12, wallpaperFrame));
        assertTrue(cache.isPending(12));
        assertFalse(cache.allLanded());
        assertEquals("the capture is handed to the worker, not run here", 1, source.captureCount);
        assertEquals(0, cache.residentRadiiCount());
        assertEquals(0, framesReady);

        runWorker();

        assertFalse(cache.isPending(12));
        assertTrue(cache.allLanded());
        assertEquals(1, cache.residentRadiiCount());
        assertEquals(1, framesReady);
        Bitmap frame = cache.obtain(12, wallpaperFrame);
        assertNotNull(frame);
        assertSame("a resident frame is answered inline", frame, cache.obtain(12, wallpaperFrame));
        assertEquals(1, source.captureCount);
    }

    @Test
    public void aSecondRequestForAPendingRadiusDoesNotQueueAnotherJob() {
        assertNull(cache.obtain(12, wallpaperFrame));
        assertNull(cache.obtain(12, wallpaperFrame));
        assertNull(cache.obtain(12, wallpaperFrame));

        assertEquals(1, worker.size());
        assertEquals(1, source.captureCount);
        runWorker();
        assertEquals(1, cache.residentRadiiCount());
        assertEquals(1, framesReady);
    }

    @Test
    public void distinctRadiiEachGetTheirOwnJob() {
        assertNull(cache.obtain(8, wallpaperFrame));
        assertNull(cache.obtain(0, wallpaperFrame));
        assertEquals(2, worker.size());
        runWorker();
        assertTrue(cache.hasRadius(8));
        assertTrue(cache.hasRadius(0));
        assertEquals(2, framesReady);
    }

    @Test
    public void aFrameFromBeforeAClearIsDroppedNotFiled() {
        assertNull(cache.obtain(12, wallpaperFrame));
        cache.clear();
        assertFalse("a clear forgets what was pending", cache.isPending(12));

        runWorker();

        assertEquals(0, cache.residentRadiiCount());
        assertEquals("nothing landed, so nothing asked for a render", 0, framesReady);
        assertTrue("the stale result was recycled", source.captured.get(0).isRecycled());
    }

    @Test
    public void aMovedFrameRectWhileInFlightDropsTheResult() {
        assertNull(cache.obtain(12, wallpaperFrame));
        source.frameRect.set(0, 0, 200, 100);
        // The next request notices the moved source, clears, and queues a fresh capture.
        assertNull(cache.obtain(12, wallpaperFrame));
        assertEquals(2, worker.size());

        runWorker();

        assertEquals(1, cache.residentRadiiCount());
        assertEquals(200, cache.frameRectWidth());
        assertEquals(1, framesReady);
    }

    // ---- from one launcher to the next (a change between light and dark) -------------------------

    /** The frames of a launcher at rest, handed to a cache with {@link #source}, which asked for nothing yet. */
    private Bitmap[] handOver() {
        cache.obtain(12, wallpaperFrame);
        cache.obtain(0, wallpaperFrame);
        runWorker();
        Bitmap[] frames = {cache.obtain(12, wallpaperFrame), cache.obtain(0, wallpaperFrame)};
        WallpaperBlurCache.HandOver handed = cache.handOver();
        assertNotNull(handed);
        // As the old launcher's onDestroy does next.
        cache.clear();
        cache = new WallpaperBlurCache(source, null,
            WallpaperBlurCache.DEFAULT_MAX_CACHED_WALLPAPER_BLUR_BYTES, worker::add,
            Runnable::run, () -> framesReady++);
        cache.takeOver(handed);
        source.captureCount = 0;
        framesReady = 0;
        return frames;
    }

    @Test
    public void theNextLauncherWearsTheBlurOfTheLastInItsFirstPicture() {
        Bitmap[] frames = handOver();
        int[] settled = {0};
        cache.setOnSettled(() -> settled[0]++);

        assertSame(frames[0], cache.obtain(12, wallpaperFrame));
        assertSame(frames[1], cache.obtain(0, wallpaperFrame));
        assertEquals("a level nobody wants any more may go", 1, settled[0]);
        assertTrue(cache.allLanded());
        assertFalse(frames[0].isRecycled());
        assertEquals("nothing is made again", 0, source.captureCount);
        // A radius the last one had not is made, and lands beside them.
        assertNull(cache.obtain(20, wallpaperFrame));
        runWorker();
        assertEquals(3, cache.residentRadiiCount());
    }

    /** A start asks before its window has its rect; what it was handed waits for the right one. */
    @Test
    public void aFirstRequestForAnotherRectLeavesThemForTheRightOne() {
        Bitmap[] frames = handOver();
        source.frameRect.set(0, 0, 90, 90);
        assertNull(cache.obtain(12, wallpaperFrame));
        source.frameRect.set(0, 0, 100, 200);

        assertSame(frames[0], cache.obtain(12, wallpaperFrame));

        runWorker();
        assertSame("the one made for the other rect is not filed", frames[0], cache.obtain(12, wallpaperFrame));
    }

    @Test
    public void whatTheyWereCutFromHasToBeTheSame() {
        Runnable[] moves = {() -> source.systemWallpaperId = 8, () -> source.managedSource = true,
            () -> source.orientation = android.content.res.Configuration.ORIENTATION_LANDSCAPE,
            () -> source.vibrancyPercent = 140, () -> source.cut = "another framing, or density",
            () -> cache.clear(), () -> cache.clearForWallpaperChange()};
        for (int move = 0; move < moves.length; move++) {
            setUp();
            Bitmap[] frames = handOver();
            moves[move].run();
            assertNull("move " + move, cache.obtain(12, wallpaperFrame));
            runWorker();
            assertEquals("move " + move, 1, cache.residentRadiiCount());
            org.junit.Assert.assertNotSame("move " + move, frames[0], cache.obtain(12, wallpaperFrame));
        }
    }

    /** A radius the last one had not finished makes the next one read the file; the rest are not made again for it. */
    @Test
    public void theFileReadForAMissingRadiusLeavesTheOnesOfThatFile() {
        Bitmap[] frames = handOver();
        assertSame(frames[0], cache.obtain(12, wallpaperFrame));
        cache.pictureLanded();
        assertSame(frames[0], cache.obtain(12, wallpaperFrame));

        source.cut = "another framing";
        cache.pictureLanded();
        assertNull("framed anew in the meantime", cache.obtain(12, wallpaperFrame));
        runWorker();
        cache.pictureLanded();
        assertNull("frames of its own go, as ever", cache.obtain(12, wallpaperFrame));
    }

    @Test
    public void oncePicturesOfItsOwnLandWhatItWasHandedIsLetGo() {
        handOver();
        source.systemWallpaperId = 8;
        cache.obtain(12, wallpaperFrame);
        runWorker();
        source.systemWallpaperId = 7;
        assertNull("the wallpaper went back: it is made again", cache.obtain(12, wallpaperFrame));
    }

    @Test
    public void aCacheWithoutFramesHandsNothingOn() {
        assertNull(cache.handOver());
        cache.obtain(12, wallpaperFrame);
        assertNull("still being made", cache.handOver());
        cache.takeOver(null);
        assertNull(cache.obtain(12, wallpaperFrame));
    }
}
