package com.termux.app.terminal;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Looper;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import static org.robolectric.Shadows.shadowOf;

/**
 * One sky follows the program the wallpaper runs ({@code SceneController#runningSource}), never
 * the saved source: the scene tells the watch when a program builds and when the layer goes, and
 * says nothing about an edit that does not pass.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = android.os.Build.VERSION_CODES.P, application = Application.class)
public class StarSkyFeedTest {

    private static final String STARFIELD = "void mainImage(out vec4 c, in vec2 p) {\n    c = vec4(0.35);\n}\n";
    private static final String EDITED = STARFIELD.replace("0.35", "0.36");

    private StarSkyFeed.Watch mWatch;

    @After
    public void tearDown() {
        if (mWatch != null) mWatch.detach();
        StarSkyFeed.setOneSky(false);
    }

    private StarSkyFeed.Watch watch(List<Runnable> reads) {
        mWatch = new StarSkyFeed.Watch(RuntimeEnvironment.getApplication(), STARFIELD, reads::add);
        mWatch.attach(null);
        return mWatch;
    }

    private static void settle(List<Runnable> reads) {
        List<Runnable> run = new ArrayList<>(reads);
        reads.clear();
        for (Runnable r : run) r.run();
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void rejectedEditKeepsRunningSky() {
        List<Runnable> reads = new ArrayList<>();
        StarSkyFeed.Watch watch = watch(reads);
        settle(reads);
        assertFalse("nothing runs yet", StarSkyFeed.oneSky());

        watch.onRunning(STARFIELD);   // the Starfield layer built
        settle(reads);
        assertTrue(StarSkyFeed.oneSky());

        // An edit saved and rejected: the scene keeps the running program and tells no one.
        settle(reads);
        assertTrue("a rejected edit keeps the running sky", StarSkyFeed.oneSky());

        // An edit that passes: the old layer goes without clearing the running source, and
        // nothing changes until the replacement is built.
        assertTrue("the panes wait for the replacement", StarSkyFeed.oneSky());
        watch.onRunning(EDITED);      // the replacement built
        settle(reads);
        assertFalse("the replacement is not the Starfield", StarSkyFeed.oneSky());

        watch.onRunning(STARFIELD);
        settle(reads);
        assertTrue(StarSkyFeed.oneSky());
        watch.onRunning(null);        // the layer went: a photo or a video now
        assertFalse("no program, no one sky", StarSkyFeed.oneSky());
    }

    @Test
    public void anAnswerALaterProgramOvertookIsDropped() {
        List<Runnable> reads = new ArrayList<>();
        StarSkyFeed.Watch watch = watch(reads);
        settle(reads);
        watch.onRunning(STARFIELD);
        Runnable stale = reads.remove(0);
        watch.onRunning(EDITED);
        settle(reads);
        stale.run();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse("the Starfield's late answer does not win", StarSkyFeed.oneSky());
    }
}
