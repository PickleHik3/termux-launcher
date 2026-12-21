package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Queue;

/** The re-fit of a stored home view: what it writes, and when it holds back. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WallCanvasRefitTest {

    private static final int SCREEN_W = 1080;
    private static final int SCREEN_H = 2412;

    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void aRefitHeldBackForALayeredPhotoIsMadeWhenThePhotoTurnsPlainAgain() throws Exception {
        File picture = temporary.newFile("exact.png");
        Files.write(picture.toPath(), new byte[] {1, 2, 3});
        // A cut with no reach below its home view: a plain photo is re-fitted, a Layered one is not.
        WallCanvasRecord framed = new WallCanvasRecord(SCREEN_W, SCREEN_H,
            new int[] {0, 0, SCREEN_W, SCREEN_H}, 0, 0, null);
        assertTrue(WallCanvasRecord.write(picture, framed));
        Queue<Runnable> worker = new ArrayDeque<>();
        WallCanvasRefit refit = new WallCanvasRefit(worker::add);
        HomeViewPolicy.Kind[] kind = {HomeViewPolicy.Kind.PLAIN_PHOTO};

        // Read mid-set as a plain photo; by the write the Layered photo's id is recorded.
        refit.request(picture, SCREEN_W, SCREEN_H, framed, () -> kind[0], true, SCREEN_W, SCREEN_H,
            new float[4], () -> { });
        kind[0] = HomeViewPolicy.Kind.LAYERED_PHOTO;
        while (!worker.isEmpty()) worker.poll().run();
        assertEquals(framed, WallCanvasRecord.read(picture, SCREEN_W, SCREEN_H));

        // Depth effects goes off: the same picture is a plain photo now, and is re-fitted.
        kind[0] = HomeViewPolicy.Kind.PLAIN_PHOTO;
        refit.request(picture, SCREEN_W, SCREEN_H, framed, () -> kind[0], true, SCREEN_W, SCREEN_H,
            new float[4], () -> { });
        while (!worker.isEmpty()) worker.poll().run();
        WallCanvasRecord now = WallCanvasRecord.read(picture, SCREEN_W, SCREEN_H);
        assertNotNull(now);
        assertNotEquals(framed.format(), now.format());
    }
}
