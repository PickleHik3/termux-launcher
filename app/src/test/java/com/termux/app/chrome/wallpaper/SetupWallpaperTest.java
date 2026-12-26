package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Looper;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** The first launch's wallpaper on the live screen: what is put there and who is told. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class SetupWallpaperTest {

    private final Context context = RuntimeEnvironment.getApplication();
    private final FakeWallpaperPort port = new FakeWallpaperPort();
    private int told;

    @Before
    public void setUp() {
        EditWallpaper.setProcessEngineForTest(new PendingWallpaper(port));
    }

    @After
    public void tearDown() throws InterruptedException {
        SetupWallpaper.finish(context, null, () -> { });
        settle();
        EditWallpaper.setProcessEngineForTest(null);
    }

    /** Everything asked of the worker is done, and what it posted has run. */
    private static void settle() throws InterruptedException {
        CountDownLatch done = new CountDownLatch(1);
        EditWallpaper.onWorker(done::countDown);
        assertTrue(done.await(20, TimeUnit.SECONDS));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private void wear(String pick) throws InterruptedException {
        SetupWallpaper.wear(context, pick, () -> told++);
        settle();
    }

    @Test
    public void aStartingPictureThatLandsAfterTheWaitStillTellsTheScreen() throws InterruptedException {
        SetupWallpaper.begin(context, true);
        settle();
        assertEquals("ridge.webp", port.onScreen);
        wear(TrmxWallpapers.RIDGE);
        assertEquals(1, told);
        wear(TrmxWallpapers.RIDGE);
        assertEquals("once is enough", 1, told);
    }

    /** Back before the wallpaper was read: what that read found was the next run's answer too. */
    @Test
    public void aReadTheFlowDidNotWaitForIsNotTheNextRunsAnswer() throws InterruptedException {
        CountDownLatch held = new CountDownLatch(1);
        EditWallpaper.onWorker(() -> {
            try {
                held.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
            }
        });
        SetupWallpaper.begin(context, false);
        SetupWallpaper.finish(context, null, () -> { });
        held.countDown();
        settle();
        assertNull(SetupWallpaper.now());
    }

    @Test
    public void aPickIsTriedUntilTheEndAndThePhonesAreLeftAlone() throws InterruptedException {
        SetupWallpaper.begin(context, true);
        settle();
        wear(TrmxWallpapers.DUNE);
        wear(null);
        assertEquals("what was there is back", "committed", port.onScreen);
        SetupWallpaper.finish(context, TrmxWallpapers.DUSK, () -> { });
        settle();
        assertEquals("dusk.webp", port.onScreen);
        assertEquals(1, port.appOnlySets);
        assertEquals(0, port.phoneSets);
        assertEquals("nothing is left to recover", null, port.record);
    }
}
