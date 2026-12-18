package com.termux.view;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Looper;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/**
 * A bare pane's band of old lines fades in or out as Live glass starts or stops (spec
 * bare-single-window 2026-12-16), rather than coming or going at once.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class HistoryBandFadeTest {

    @Test
    public void theBandFadesOutAndBackIn() throws Exception {
        // Robolectric runs animators at a duration scale of 0, as with animations off. (Its frames
        // still run a fade through in one step, so only its ends are read here.)
        float scale = org.robolectric.util.ReflectionHelpers.getStaticField(android.animation.ValueAnimator.class,
            "sDurationScale");
        org.robolectric.util.ReflectionHelpers.setStaticField(android.animation.ValueAnimator.class,
            "sDurationScale", 1f);
        try {
            fades();
        } finally {
            org.robolectric.util.ReflectionHelpers.setStaticField(android.animation.ValueAnimator.class,
                "sDurationScale", scale);
        }
    }

    /** 12-17: a bottom inset keeps the grid above the fold's capsules: fewer rows, as the top one. */
    @Test
    public void aBottomInsetTakesItsRowsFromTheGrid() throws Exception {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TerminalView view = new TerminalView(activity, null);
        activity.setContentView(view);
        view.setTextSize(20);
        view.layout(0, 0, 800, 1200);
        int rows = view.getRowsForViewSize();
        assertTrue("laid out: " + rows, rows > 4);
        int line = Math.round(view.getTerminalCellHeightPixels());
        view.setTextBottomInsetPx(line * 3);
        assertEquals(rows - 3, view.getRowsForViewSize());
        view.setTextBottomInsetPx(0);
        assertEquals(rows, view.getRowsForViewSize());
    }

    private void fades() throws Exception {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TerminalView view = new TerminalView(activity, null);
        activity.setContentView(view);
        java.lang.reflect.Field emulator = TerminalView.class.getDeclaredField("mEmulator");
        emulator.setAccessible(true);
        emulator.set(view, new TerminalEmulator(new TerminalOutput() {
            @Override public void write(byte[] data, int offset, int count) {}
            @Override public void titleChanged(String oldTitle, String newTitle) {}
            @Override public void onCopyTextToClipboard(String text) {}
            @Override public void onPasteTextFromClipboard() {}
            @Override public void onBell() {}
            @Override public void onColorsChanged() {}
        }, false, 80, 24, 10, 20, 2000, null));
        view.setTextTopInsetPx(120);
        view.setHistoryBand(true, false);
        assertEquals(1f, view.historyBandShown(), 0f);

        view.setHistoryBand(false);
        float leaving = view.historyBandShown();
        assertTrue("still drawn as it starts to fade: " + leaving, leaving > 0f);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(TerminalView.HISTORY_BAND_FADE_MS));
        assertEquals("gone once the fade ends", 0f, view.historyBandShown(), 0f);

        view.setHistoryBand(true);
        assertTrue("it fades back in", view.historyBandShown() < 1f);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(TerminalView.HISTORY_BAND_FADE_MS + 50));
        assertEquals(1f, view.historyBandShown(), 0f);
    }
}
