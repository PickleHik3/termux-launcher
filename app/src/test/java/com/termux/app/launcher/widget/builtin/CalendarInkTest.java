package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertTrue;

import com.termux.app.chrome.OnGlass;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The Calendar's colours on whatever it stands on: a card, glass over a wallpaper, or none. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = android.app.Application.class)
public class CalendarInkTest {
    /** Dark and light cards, and wallpapers between them where a fixed colour gets lost. */
    private static final int[] GROUNDS = {0xFF000000, 0xFF211F26, 0xFF7A1F16, 0xFF6750A4, 0xFF777777,
        0xFFE07A3A, 0xFFD0BCFF, 0xFFF3EDF7, 0xFFFFFFFF};
    private static final int[] EVENTS = {0xFF7986CB, 0xFFF6BF26, 0xFF33B679, 0xFFD50000, 0xFF000000,
        0xFFFFFFFF};

    @Test public void everythingShowsOnEveryGround() {
        for (int ground : GROUNDS) {
            for (int[] accent : new int[][] {{0xFFD0BCFF, 0xFF381E72}, {0xFF6750A4, 0xFFFFFFFF}}) {
                for (boolean bare : new boolean[] {false, true}) {
                    int strong = OnGlass.inkOn(ground, 0xFFE6E0E9, OnGlass.TARGET_BODY_TEXT);
                    CalendarInk ink = new CalendarInk(ground, strong, strong, accent[0], accent[1],
                        bare);
                    String on = Integer.toHexString(ground) + " with " + Integer.toHexString(accent[0])
                        + (bare ? " bare" : "");
                    // With no card the wallpaper changes under the ink, so figures keep more in hand.
                    float large = bare ? 4.5f : 3f;
                    shows(on + ": a day that is over", ink.past, ground, large);
                    shows(on + ": today's shape, behind its number", ink.fill, ground, 2f);
                    shows(on + ": today's number", ink.onFill, ink.fill, 4.5f);
                    shows(on + ": the large date", ink.accent, ground, large);
                    shows(on + ": a name in the accent", ink.accentText, ground, 4.5f);
                    for (int event : EVENTS) {
                        shows(on + ": a mark in " + Integer.toHexString(event), ink.mark(event), ground,
                            3f);
                    }
                }
            }
        }
    }

    private static void shows(String what, int ink, int ground, float least) {
        double ratio = OnGlass.ratio(ink, ground);
        assertTrue(what + " at " + ratio, ratio >= least - 0.05);
    }
}
