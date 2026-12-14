package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The scene's running program ({@link SceneController#runningSource}), which the Starfield panes
 * follow: set when a layer's program builds, kept through a passed edit and through a stop that
 * puts the same wallpaper back, cleared when no program runs or another wallpaper goes up.
 */
public class SceneControllerRunningSourceTest {

    private final SceneController.Running mRunning = new SceneController.Running();
    private final List<String> mTold = new ArrayList<>();

    {
        mRunning.setListener(mTold::add);
    }

    @Test
    public void passedEditKeepsRunningSourceUntilReplacementBuilds() {
        Object layer = new Object();
        mRunning.installing("stars");
        mRunning.built(layer, layer, "a", "stars");
        // The edit passed: removeLayer(false) publishes nothing, and the replacement goes up.
        mRunning.installing("stars");
        assertEquals("a", mRunning.source());
        Object replacement = new Object();
        mRunning.built(replacement, replacement, "b", "stars");
        assertEquals("b", mRunning.source());
        assertEquals(Arrays.asList("a", "b"), mTold);
    }

    @Test
    public void staleLayerOnBuiltIsIgnored() {
        Object old = new Object();
        Object current = new Object();
        mRunning.built(old, current, "a", "stars");
        assertNull(mRunning.source());
        mRunning.built(old, null, "a", "stars");
        assertNull("a layer already gone publishes nothing", mRunning.source());
        assertEquals(0, mTold.size());
    }

    /** Replaces detachPublishesNull: onStop keeps the program for the start that puts it back. */
    @Test
    public void stopKeepsRunningSourceForTheSameWallpaper() {
        Object layer = new Object();
        mRunning.installing("stars");
        mRunning.built(layer, layer, "a", "stars");
        // onStop: removeLayer(false). onStart: the same wallpaper's layer goes up again.
        mRunning.installing("stars");
        assertEquals("no flip on the way back", "a", mRunning.source());
        Object again = new Object();
        mRunning.built(again, again, "a", "stars");
        assertEquals("told once", 1, mTold.size());
    }

    @Test
    public void anotherWallpaperAfterAStopClearsTheRunningSource() {
        Object layer = new Object();
        mRunning.built(layer, layer, "a", "stars");
        mRunning.installing("waves");
        assertNull(mRunning.source());
        assertEquals(Arrays.asList("a", null), mTold);
    }

    @Test
    public void noLayerAfterAStopClearsTheRunningSource() {
        Object layer = new Object();
        mRunning.built(layer, layer, "a", "stars");
        mRunning.publish(null, null);   // poll found no layer to put up: a photo now
        assertNull(mRunning.source());
        // A later layer of the same key starts from nothing, not from a kept source.
        mRunning.installing("stars");
        assertNull(mRunning.source());
    }
}
