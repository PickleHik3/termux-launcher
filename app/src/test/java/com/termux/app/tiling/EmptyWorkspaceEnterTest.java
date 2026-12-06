package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;

import android.view.KeyEvent;

import org.junit.Test;

public class EmptyWorkspaceEnterTest {

    private static EmptyWorkspaceEnter.Step down(EmptyWorkspaceEnter e, int key, int repeat,
                                                 int meta, boolean terl, boolean empty,
                                                 boolean layer, boolean text) {
        return e.onKey(0, KeyEvent.ACTION_DOWN, key, repeat, meta, terl, empty, layer, text);
    }

    private static EmptyWorkspaceEnter.Step plain(EmptyWorkspaceEnter e) {
        return down(e, KeyEvent.KEYCODE_ENTER, 0, 0, true, true, false, false);
    }

    @Test public void opensOnEmptyWorkspace() {
        assertEquals(EmptyWorkspaceEnter.Step.OPEN, plain(new EmptyWorkspaceEnter()));
    }

    @Test public void numpadEnterOpens() {
        assertEquals(EmptyWorkspaceEnter.Step.OPEN, down(new EmptyWorkspaceEnter(),
            KeyEvent.KEYCODE_NUMPAD_ENTER, 0, 0, true, true, false, false));
    }

    @Test public void otherKeyPasses() {
        assertEquals(EmptyWorkspaceEnter.Step.PASS, down(new EmptyWorkspaceEnter(),
            KeyEvent.KEYCODE_A, 0, 0, true, true, false, false));
    }

    @Test public void terlOffPasses() {
        assertEquals(EmptyWorkspaceEnter.Step.PASS, down(new EmptyWorkspaceEnter(),
            KeyEvent.KEYCODE_ENTER, 0, 0, false, true, false, false));
    }

    @Test public void notEmptyWorkspacePasses() {
        assertEquals(EmptyWorkspaceEnter.Step.PASS, down(new EmptyWorkspaceEnter(),
            KeyEvent.KEYCODE_ENTER, 0, 0, true, false, false, false));
    }

    @Test public void layerOpenPasses() {
        assertEquals(EmptyWorkspaceEnter.Step.PASS, down(new EmptyWorkspaceEnter(),
            KeyEvent.KEYCODE_ENTER, 0, 0, true, true, true, false));
    }

    @Test public void textFocusPasses() {
        assertEquals(EmptyWorkspaceEnter.Step.PASS, down(new EmptyWorkspaceEnter(),
            KeyEvent.KEYCODE_ENTER, 0, 0, true, true, false, true));
    }

    @Test public void modifiersPass() {
        int[] metas = {KeyEvent.META_CTRL_ON, KeyEvent.META_ALT_ON, KeyEvent.META_META_ON,
            KeyEvent.META_SHIFT_ON};
        for (int meta : metas)
            assertEquals(EmptyWorkspaceEnter.Step.PASS, down(new EmptyWorkspaceEnter(),
                KeyEvent.KEYCODE_ENTER, 0, meta, true, true, false, false));
    }

    @Test public void repeatedPressWithoutTakenPasses() {
        assertEquals(EmptyWorkspaceEnter.Step.PASS, down(new EmptyWorkspaceEnter(),
            KeyEvent.KEYCODE_ENTER, 1, 0, true, true, false, false));
    }

    @Test public void repeatsAndReleaseOfTakenPressAreSwallowedOnce() {
        EmptyWorkspaceEnter e = new EmptyWorkspaceEnter();
        assertEquals(EmptyWorkspaceEnter.Step.OPEN, plain(e));
        assertEquals(EmptyWorkspaceEnter.Step.SWALLOW, down(e, KeyEvent.KEYCODE_ENTER, 1, 0,
            true, false, false, false));
        assertEquals(EmptyWorkspaceEnter.Step.SWALLOW, e.onKey(0, KeyEvent.ACTION_UP,
            KeyEvent.KEYCODE_ENTER, 0, 0, true, false, false, false));
        assertEquals(EmptyWorkspaceEnter.Step.PASS, e.onKey(0, KeyEvent.ACTION_UP,
            KeyEvent.KEYCODE_ENTER, 0, 0, true, false, false, false));
    }

    @Test public void releaseOfUntakenPressPasses() {
        assertEquals(EmptyWorkspaceEnter.Step.PASS, new EmptyWorkspaceEnter().onKey(
            0, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0, 0, true, true, false, false));
    }

    @Test public void overlappingEnterKeysKeepSeparateOwnership() {
        EmptyWorkspaceEnter e = new EmptyWorkspaceEnter();
        assertEquals(EmptyWorkspaceEnter.Step.OPEN, plain(e));
        // The numpad Enter did not open the terminal: its repeats and release are not ours.
        assertEquals(EmptyWorkspaceEnter.Step.PASS, down(e, KeyEvent.KEYCODE_NUMPAD_ENTER, 1, 0,
            true, false, false, false));
        assertEquals(EmptyWorkspaceEnter.Step.PASS, e.onKey(0, KeyEvent.ACTION_UP,
            KeyEvent.KEYCODE_NUMPAD_ENTER, 0, 0, true, false, false, false));
        assertEquals(EmptyWorkspaceEnter.Step.SWALLOW, e.onKey(0, KeyEvent.ACTION_UP,
            KeyEvent.KEYCODE_ENTER, 0, 0, true, false, false, false));
    }

    @Test public void sameKeyOnAnotherDeviceDoesNotClearClaim() {
        EmptyWorkspaceEnter e = new EmptyWorkspaceEnter();
        assertEquals(EmptyWorkspaceEnter.Step.OPEN, plain(e));
        assertEquals(EmptyWorkspaceEnter.Step.PASS, e.onKey(7, KeyEvent.ACTION_DOWN,
            KeyEvent.KEYCODE_ENTER, 1, 0, true, false, false, false));
        assertEquals(EmptyWorkspaceEnter.Step.PASS, e.onKey(7, KeyEvent.ACTION_UP,
            KeyEvent.KEYCODE_ENTER, 0, 0, true, false, false, false));
        assertEquals(EmptyWorkspaceEnter.Step.SWALLOW, e.onKey(0, KeyEvent.ACTION_UP,
            KeyEvent.KEYCODE_ENTER, 0, 0, true, false, false, false));
    }

    @Test public void ownsRepeatsAndReleaseOfTheClaimedPressOnly() {
        EmptyWorkspaceEnter e = new EmptyWorkspaceEnter();
        assertEquals(false, e.owns(0, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0));
        plain(e);
        assertEquals(true, e.owns(0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 2));
        assertEquals(true, e.owns(0, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0));
        assertEquals(false, e.owns(0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0));
        assertEquals(false, e.owns(3, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0));
        assertEquals(false, e.owns(0, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_NUMPAD_ENTER, 0));
    }

    @Test public void freshPressDoesNotInheritLostRelease() {
        EmptyWorkspaceEnter e = new EmptyWorkspaceEnter();
        assertEquals(EmptyWorkspaceEnter.Step.OPEN, plain(e));
        // The release never came; a fresh press on a workspace that holds windows now passes.
        assertEquals(EmptyWorkspaceEnter.Step.PASS, down(e, KeyEvent.KEYCODE_ENTER, 0, 0,
            true, false, false, false));
        assertEquals(EmptyWorkspaceEnter.Step.PASS, e.onKey(0, KeyEvent.ACTION_UP,
            KeyEvent.KEYCODE_ENTER, 0, 0, true, false, false, false));
    }
}
