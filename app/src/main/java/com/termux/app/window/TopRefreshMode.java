package com.termux.app.window;

import android.os.Build;
import android.view.Display;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The display mode an animating Linux window asks the activity window for: the fastest refresh, up
 * to 120 Hz, at the resolution the display runs now and only where Android says the switch is
 * seamless (Android 12 and later say; before it nothing is asked). A Linux app draws once per
 * refresh it is offered (its frame callbacks follow the display), so on a phone whose system holds
 * apps at 90 Hz of 120 a window gets the faster rate only by asking: a frame that takes a little
 * over one 90 Hz refresh shows at 45 a second, the same frame at 120 Hz at 60. Above 120 Hz a Linux
 * app gains little for the battery it costs.
 */
public final class TopRefreshMode {

    /** 120 Hz, with room for a panel that reports a little more or less. */
    private static final int MAX_MILLI_HZ = 121_000;
    private static final int FULL_MILLI_HZ = 119_000;

    /**
     * {@code Display.DISPLAY_MODE_ID_FOR_FRAME_RATE_OVERRIDE}: the made-up mode Android 14 and later
     * show an app that is drawn at a fraction of the panel's rate. The system knows no such mode.
     */
    private static final int FRACTION_MODE_ID = 0xFF;

    private TopRefreshMode() {}

    /** One of the display's modes, its rates in millihertz. */
    static final class Mode {
        final int id;
        final int width;
        final int height;
        final int milliHz;
        /** The rates it is switched to and from without the panel blanking. */
        @NonNull final int[] seamless;

        Mode(int id, int width, int height, int milliHz, @NonNull int... seamless) {
            this.id = id;
            this.width = width;
            this.height = height;
            this.milliHz = milliHz;
            this.seamless = seamless;
        }

        private boolean switchesSeamlesslyWith(@NonNull Mode other) {
            if (other.milliHz == milliHz) return true;
            for (int rate : seamless) if (rate == other.milliHz) return true;
            return false;
        }

        /** Whether an app on a panel in this mode can be told it runs at {@code shown}. */
        private boolean canShowAs(int shown) {
            if (shown <= 0) return false;
            float times = (float) milliHz / shown;
            return times > 0.99f && Math.abs(times - Math.round(times)) < 0.01f;
        }
    }

    /**
     * The id of the mode to ask for among {@code modes}: the fastest at {@code width} x
     * {@code height} within 120 Hz that the panel reaches seamlessly from every mode it may be in.
     * Which one it is in is not told: {@code shownMilliHz}, the rate the app sees, can be a whole
     * fraction of it. An {@code adaptive} panel changes its rate without a mode switch. 0, no
     * preference, when there is none, or when the panel's fastest mode is over the limit and
     * nothing near 120 Hz stands in for it: asking for 60 of 60 and 144 would only hold it down.
     */
    static int pick(int width, int height, int shownMilliHz, boolean adaptive, @NonNull List<Mode> modes) {
        List<Mode> same = new ArrayList<>();
        List<Mode> now = new ArrayList<>();
        for (Mode m : modes) {
            if (m.width != width || m.height != height || m.id == FRACTION_MODE_ID) continue;
            same.add(m);
            if (m.canShowAs(shownMilliHz)) now.add(m);
        }
        if (now.isEmpty()) now = same;
        Mode best = null;
        boolean fasterExists = false;
        for (Mode m : same) {
            if (m.milliHz > MAX_MILLI_HZ) fasterExists = true;
            else if ((best == null || m.milliHz > best.milliHz) && (adaptive || reached(m, now))) best = m;
        }
        if (best == null || (fasterExists && best.milliHz < FULL_MILLI_HZ)) return 0;
        return best.id;
    }

    private static boolean reached(@NonNull Mode target, @NonNull List<Mode> from) {
        for (Mode m : from) if (!target.switchesSeamlesslyWith(m)) return false;
        return true;
    }

    /** {@link #pick} for {@code display}'s modes now; 0 when the display is unknown. */
    public static int of(@Nullable Display display) {
        if (display == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 0;
        Display.Mode shown = display.getMode();
        List<Mode> modes = new ArrayList<>();
        for (Display.Mode m : display.getSupportedModes()) {
            float[] rates = m.getAlternativeRefreshRates();
            int[] seamless = new int[rates.length];
            for (int i = 0; i < rates.length; i++) seamless[i] = milliHz(rates[i]);
            modes.add(new Mode(m.getModeId(), m.getPhysicalWidth(), m.getPhysicalHeight(),
                milliHz(m.getRefreshRate()), seamless));
        }
        boolean adaptive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && display.hasArrSupport();
        return pick(shown.getPhysicalWidth(), shown.getPhysicalHeight(), milliHz(shown.getRefreshRate()),
            adaptive, modes);
    }

    private static int milliHz(float hz) {
        return Math.round(hz * 1000f);
    }
}
