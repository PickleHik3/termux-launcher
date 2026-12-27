package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import com.termux.app.statusbar.TopPaneFeed;
import com.termux.app.statusbar.TopPaneMediaState;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.TimeUnit;

/** When a Now playing item that goes away while nothing plays comes and goes. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class PlayerPresenceTest {

    private int mChanges;
    private boolean mCardOpen;
    private final PlayerPresence mPresence = new PlayerPresence(() -> mChanges++, () -> mCardOpen);

    @Before
    public void setUp() {
        TopPaneFeed.setListenerConnected(true);
        mPresence.setWanted(true);
    }

    @After
    public void tearDown() {
        mPresence.setWanted(false);
        TopPaneFeed.setListenerConnected(false);
    }

    private static void media(boolean playing) {
        TopPaneFeed.setMedia(new TopPaneMediaState("pkg", "Song", "Artist", "Player", null, 0L, 10_000L, playing));
    }

    private static void passMs(long ms) {
        ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS);
    }

    @Test
    public void itComesWithTheMusicAndStaysAMinuteAfterAPause() {
        assertFalse(mPresence.here());
        media(false);
        assertFalse("a player that is only open does not bring it", mPresence.here());
        media(true);
        assertTrue(mPresence.here());
        media(false);
        passMs(PlayerPresence.PAUSED_MS - 1_000L);
        assertTrue(mPresence.here());
        passMs(2_000L);
        assertFalse(mPresence.here());
        assertEquals("told as it came and as it went", 2, mChanges);
    }

    @Test
    public void aPlayerThatClosesTakesItAlong() {
        media(true);
        TopPaneFeed.setMedia(null);
        passMs(PlayerPresence.CLOSED_MS + 50L);
        assertFalse(mPresence.here());
        assertEquals(2, mChanges);

        media(true);
        media(false);
        passMs(10_000L);
        TopPaneFeed.setMedia(null);
        assertTrue("the next song may follow a pause too", mPresence.here());
        passMs(PlayerPresence.CLOSED_MS + 50L);
        assertFalse(mPresence.here());
    }

    @Test
    public void aStopBetweenTwoSongsIsNotLeaving() {
        media(true);
        TopPaneFeed.setMedia(null);
        passMs(PlayerPresence.CLOSED_MS / 2);
        media(true);
        passMs(PlayerPresence.CLOSED_MS * 3);
        assertTrue(mPresence.here());
        assertEquals("told only as it came", 1, mChanges);
    }

    @Test
    public void theMinuteCountsFromTheLastTimeItPlayed() {
        media(true);
        passMs(PlayerPresence.PAUSED_MS * 3);
        media(false);
        passMs(PlayerPresence.PAUSED_MS - 1_000L);
        assertTrue(mPresence.here());
    }

    @Test
    public void itStaysWhileItsCardIsOpen() {
        media(true);
        mCardOpen = true;
        media(false);
        passMs(PlayerPresence.PAUSED_MS + 1_000L);
        assertTrue(mPresence.here());
        mCardOpen = false;
        mPresence.recheck();
        assertFalse(mPresence.here());
    }
}
