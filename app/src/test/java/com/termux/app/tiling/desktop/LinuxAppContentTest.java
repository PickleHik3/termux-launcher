package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;

import android.view.View;

import androidx.annotation.Nullable;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Which Linux window on the Trmx desktop holds the keys: the typing claim reads it, so the
 * launcher's keyboard and a hardware keyboard type into the focused Linux window.
 */
public class LinuxAppContentTest {

    private static final class Recorder implements LinuxAppContent.Host {
        LinuxAppContent content;
        /** What the claim read when the host heard of each focus change. */
        final List<Long> seenAtFocus = new ArrayList<>();

        @Nullable @Override public View take(long linuxId) { return null; }
        @Override public void release(long linuxId) {}
        @Override public void focus(long linuxId, boolean focused) {
            seenAtFocus.add(content.focusedLinuxId());
        }
        @Override public void askClose(long linuxId) {}
        @Override public boolean toggleKeyboard(long linuxId) { return false; }
        final List<Long> settingsOpened = new ArrayList<>();
        @Override public void openSettings(long linuxId) { settingsOpened.add(linuxId); }
    }

    private static Recorder recorder() {
        Recorder r = new Recorder();
        r.content = new LinuxAppContent(r);
        return r;
    }

    @Test
    public void noLinuxWindowHoldsTheKeysAtFirst() {
        assertEquals(LinuxAppContent.NO_FOCUS, recorder().content.focusedLinuxId());
    }

    @Test
    public void theFocusedWindowHoldsTheKeysBeforeTheHostSettlesTheClaim() {
        Recorder r = recorder();
        r.content.focus(1L, 42L, true);
        assertEquals(42L, r.content.focusedLinuxId());
        // The host restores the typing claim from inside focus: it must already read the new owner.
        assertEquals(Long.valueOf(42L), r.seenAtFocus.get(0));
        r.content.focus(1L, 42L, false);
        assertEquals(LinuxAppContent.NO_FOCUS, r.content.focusedLinuxId());
        assertEquals(Long.valueOf(LinuxAppContent.NO_FOCUS), r.seenAtFocus.get(1));
    }

    @Test
    public void aLateUnfocusOfAnotherWindowKeepsTheNewOne() {
        Recorder r = recorder();
        r.content.focus(1L, 42L, true);
        r.content.focus(2L, 43L, true);
        r.content.focus(1L, 42L, false);
        assertEquals(43L, r.content.focusedLinuxId());
    }

    @Test
    public void aParkedWindowGivesUpTheKeys() {
        Recorder r = recorder();
        r.content.focus(1L, 42L, true);
        r.content.park(2L, 43L);
        assertEquals(42L, r.content.focusedLinuxId());
        r.content.park(1L, 42L);
        assertEquals(LinuxAppContent.NO_FOCUS, r.content.focusedLinuxId());
    }

    @Test
    public void thePillsSettingsOpensTheWindowsOwnApp() {
        Recorder r = recorder();
        assertEquals(true, r.content.openSettings(1L, 42L));
        assertEquals(java.util.Collections.singletonList(42L), r.settingsOpened);
    }
}
