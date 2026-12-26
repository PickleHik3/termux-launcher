package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Back on the display's window: a layer open over it is the layer's; a keyboard it raised goes
 * down; a running display gets Back for its app; a stopped one with nothing raised leaves Back to
 * the launcher.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DisplayPageBackTest {

    private DisplayPageFrontTest.FakeHost host;
    private DisplayPages display;

    @Before
    public void setUp() {
        host = new DisplayPageFrontTest.FakeHost();
        display = new DisplayPages(host);
    }

    @Test
    public void aLayerOpenOverThePageIsTheLayers() {
        host.layerOpen = true;
        assertFalse(display.onBack());
        assertEquals(0, host.link.backs);
        assertEquals(0, host.keyboardsLowered);
    }

    @Test
    public void aKeyboardThePageRaisedGoesDownFirst() {
        host.link.textFocus = DisplayTextFocusPolicy.State.AUTO_OPEN;
        assertTrue(display.onBack());
        assertEquals(1, host.keyboardsLowered);
        assertEquals(0, host.link.backs);
    }

    @Test
    public void theKeyboardInTheFrameGoesDownEvenWithTheDisplayStopped() {
        host.running = false;
        host.content = DisplayFrameContentPolicy.Content.KEYBOARD;
        assertTrue(display.onBack());
        assertEquals(1, host.keyboardsLowered);
    }

    @Test
    public void aRunningDisplayGetsBackForItsApp() {
        assertTrue(display.onBack());
        assertEquals(1, host.link.backs);
    }

    @Test
    public void aStoppedDisplayWithNothingRaisedLeavesBackToTheLauncher() {
        host.running = false;
        assertFalse(display.onBack());
        assertEquals(0, host.link.backs);
    }
}
