package com.termux.view;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Android wakes the scrollbar of every view that comes on screen, and its fade paints the whole
 * terminal again for a quarter of a second. A terminal shows its bar only as it is scrolled.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class TerminalViewScrollBarWakeTest {

    @Test
    public void onlyAScrollShowsTheScrollBar() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TerminalView view = new TerminalView(activity, null);
        activity.setContentView(view);
        view.setVerticalScrollBarEnabled(true);
        view.setScrollbarFadingEnabled(true);
        view.mEmulator = new TerminalEmulator(new TerminalOutput() {
            @Override public void write(byte[] data, int offset, int count) {}
            @Override public void titleChanged(String oldTitle, String newTitle) {}
            @Override public void onCopyTextToClipboard(String text) {}
            @Override public void onPasteTextFromClipboard() {}
            @Override public void onBell() {}
            @Override public void onColorsChanged() {}
        }, false, 80, 24, 10, 20, 2000, null);
        assertFalse("nothing to scroll", view.wakeScrollBar(true));

        byte[] lines = new String(new char[60]).replace("\0", "line\r\n").getBytes();
        view.mEmulator.append(lines, lines.length);
        assertFalse("coming on screen, as Android wakes it", view.awakenScrollBars(1200, true));
        assertTrue("scrolled", view.wakeScrollBar(true));
    }
}
