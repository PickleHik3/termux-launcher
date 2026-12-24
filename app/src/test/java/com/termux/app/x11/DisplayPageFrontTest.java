package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * The display's window coming to the front and leaving: it is attached and focused once, and on
 * leaving the view is let go and the keys are handed back with no retry.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DisplayPageFrontTest {

    static final class FakeLink implements DisplayPages.Link {
        int attaches, detaches, entered, left, backs;
        @Nullable DisplayTextFocusPolicy.State textFocus;
        @Override public void attachView(@NonNull View view) { attaches++; }
        @Override public void detachView() { detaches++; }
        @Override public void placeEntered(boolean keyboardRaisedOnEnter) { entered++; }
        @Override public void placeLeft() { left++; }
        @Override public void sendBack() { backs++; }
        @Nullable @Override public DisplayTextFocusPolicy.State textFocus() { return textFocus; }
    }

    static final class FocusCountingView extends View {
        int focusAsks;
        FocusCountingView() { super(RuntimeEnvironment.getApplication()); }
        @Override public boolean requestFocus(int direction, @Nullable Rect previouslyFocusedRect) {
            focusAsks++;
            return super.requestFocus(direction, previouslyFocusedRect);
        }
    }

    static class FakeHost implements DisplayPageHost {
        final FocusCountingView view = new FocusCountingView();
        final FakeLink link = new FakeLink();
        boolean showing = true;
        boolean layerOpen;
        boolean running = true;
        DisplayFrameContentPolicy.Content content = DisplayFrameContentPolicy.Content.PAD;
        int handBacks, keyboardsLowered, routeSyncs, systemKeyboardsHidden;
        @Nullable @Override public View displayView() { return view; }
        @Nullable @Override public DisplayPages.Link link() { return link; }
        @Override public boolean isRunning() { return running; }
        @Override public boolean isDisplayShowing() { return showing; }
        @Override public boolean isLayerOpen() { return layerOpen; }
        @Override public boolean wantsKeyboardOnEnter() { return false; }
        @Override public void refreshEmptyState() { }
        @Override public void restoreTypingClaim() { }
        @Override public void syncKeyboardRoute() { routeSyncs++; }
        @Override public void hideSystemKeyboard() { systemKeyboardsHidden++; }
        @Override public boolean handKeysToTerminal() { handBacks++; return true; }
        @NonNull @Override public DisplayFrameContentPolicy.Content frameContent() { return content; }
        @Override public void lowerKeyboard() { keyboardsLowered++; }
    }

    private FakeHost host;
    private DisplayPages display;

    @Before
    public void setUp() {
        host = new FakeHost();
        display = new DisplayPages(host);
    }

    @Test
    public void theDisplayInFrontIsAttachedAndFocusedOnce() {
        display.attach();
        assertEquals(1, host.link.attaches);
        assertEquals(1, host.link.entered);
        assertEquals(1, host.view.focusAsks);
        assertTrue(host.view.isFocusable());
    }

    @Test
    public void leavingLetsTheViewGoAndHandsTheKeysBackWithNoRetry() {
        display.attach();
        display.leave();
        assertEquals(1, host.link.left);
        assertEquals(1, host.link.detaches);
        assertEquals(1, host.systemKeyboardsHidden);
        assertFalse("the view can no longer take the keys", host.view.isFocusable());
        int handBacks = host.handBacks;
        assertTrue(handBacks > 0);
        // Later layouts ask nothing again: there is no retry.
        host.view.getViewTreeObserver().dispatchOnGlobalLayout();
        assertEquals(handBacks, host.handBacks);
    }

    /** The launcher's stop let the view go, and no landing follows its return. */
    @Test
    public void backFromAnotherAppTheDisplayInFrontIsAttachedAndHasTheKeys() {
        display.resume();
        assertEquals(1, host.link.attaches);
        assertEquals(1, host.view.focusAsks);
    }

    @Test
    public void backFromAnotherAppADisplayBesideTheWindowInFrontIsAttachedWithoutTheKeys() {
        host.showing = false;
        display.resume();
        assertEquals("a display standing in no window has no picture to take up", 0, host.link.attaches);

        android.app.Activity window = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        window.setContentView(host.view);
        host.view.focusAsks = 0;
        display.resume();
        assertEquals(1, host.link.attaches);
        assertEquals("the window in front keeps the keys", 0, host.view.focusAsks);
    }
}
