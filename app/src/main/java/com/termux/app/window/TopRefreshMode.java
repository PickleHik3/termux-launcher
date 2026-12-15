package com.termux.app.window;

import android.view.Display;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The display mode an animating Linux window asks the activity window for: the fastest refresh
 * at the resolution the display runs now. A Linux app draws once per refresh it is offered (its
 * frame callbacks follow the display), so on a phone whose system holds apps at 90 Hz of 120 a
 * window gets the faster rate only by asking: a frame that takes a little over one 90 Hz refresh
 * shows at 45 a second, the same frame at 120 Hz at 60.
 */
public final class TopRefreshMode {

    private TopRefreshMode() {}

    /**
     * The id of the fastest mode among {@code modes} ({@code {id, width, height, refresh in
     * millihertz}} each) at {@code width} x {@code height}, the one the display may already run
     * (asking for it again changes nothing); 0, no preference, when none has that resolution.
     */
    public static int pick(int width, int height, @NonNull int[][] modes) {
        int best = 0;
        int bestMilliHz = 0;
        for (int[] m : modes) {
            if (m[1] != width || m[2] != height) continue;
            if (m[3] > bestMilliHz) {
                bestMilliHz = m[3];
                best = m[0];
            }
        }
        return best;
    }

    /** {@link #pick} for {@code display}'s modes now; 0 when the display is unknown. */
    public static int of(@Nullable Display display) {
        if (display == null) return 0;
        Display.Mode current = display.getMode();
        Display.Mode[] supported = display.getSupportedModes();
        int[][] modes = new int[supported.length][];
        for (int i = 0; i < supported.length; i++) {
            Display.Mode m = supported[i];
            modes[i] = new int[] {m.getModeId(), m.getPhysicalWidth(), m.getPhysicalHeight(),
                Math.round(m.getRefreshRate() * 1000f)};
        }
        return pick(current.getPhysicalWidth(), current.getPhysicalHeight(), modes);
    }
}
