package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;

import android.view.View;

import androidx.annotation.Nullable;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** A Linux window's pane passes what is asked of it on to the window's app. */
public class LinuxAppContentTest {

    private static final class Recorder implements LinuxAppContent.Host {
        LinuxAppContent content;

        @Nullable @Override public View take(long linuxId) { return null; }
        @Override public void release(long linuxId) {}
        @Override public void focus(long linuxId, boolean focused) {}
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

    /** The panes and the Linux windows' controller know their windows: a memory in between is a second one. */
    @Test
    public void itKeepsNothingOfAWindow() {
        for (java.lang.reflect.Field field : LinuxAppContent.class.getDeclaredFields()) {
            if (field.isSynthetic()) continue;
            assertEquals(field.getName() + ": ask TilingDesktop, as focusedLinuxWindow() does",
                LinuxAppContent.Host.class, field.getType());
        }
    }

    @Test
    public void thePillsSettingsOpensTheWindowsOwnApp() {
        Recorder r = recorder();
        assertEquals(true, r.content.openSettings(1L, 42L));
        assertEquals(java.util.Collections.singletonList(42L), r.settingsOpened);
    }
}
