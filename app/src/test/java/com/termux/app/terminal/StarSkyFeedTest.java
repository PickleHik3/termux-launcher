package com.termux.app.terminal;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Looper;

import com.termux.app.chrome.scene.SceneController;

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
        // The scene's side, as SceneController drives it, telling the watch.
        SceneController.Running scene = new SceneController.Running();
        scene.setListener(watch);

        Object layer = new Object();
        scene.installing("starfield");
        scene.built(layer, layer, STARFIELD, "starfield");   // the Starfield layer built
        settle(reads);
        assertTrue(StarSkyFeed.oneSky());

        // An edit saved and rejected: the layer stays, and a re-check of what runs (a return to
        // Home) still finds the Starfield.
        watch.onRunning(scene.source());
        settle(reads);
        assertTrue("a rejected edit keeps the running sky", StarSkyFeed.oneSky());

        // An edit that passes: the old layer goes without clearing the running source, the
        // replacement goes up, and nothing changes until it is built.
        scene.installing("starfield");
        Object replacement = new Object();
        settle(reads);
        assertTrue("the panes wait for the replacement", StarSkyFeed.oneSky());
        scene.built(replacement, replacement, EDITED, "starfield");   // the replacement built
        settle(reads);
        assertFalse("the replacement is not the Starfield", StarSkyFeed.oneSky());

        scene.built(replacement, replacement, STARFIELD, "starfield");
        settle(reads);
        assertTrue(StarSkyFeed.oneSky());
        scene.publish(null, null);    // the layer went: a photo or a video now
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
