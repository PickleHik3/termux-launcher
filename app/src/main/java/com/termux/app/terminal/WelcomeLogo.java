package com.termux.app.terminal;

import android.os.Handler;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

/** The logo a new terminal's welcome draws ({@code motd.sh}, {@code scripts/welcome-motion.py}). */
public final class WelcomeLogo {

    /** The picture's id in the terminal, and how many frames it arrives with. */
    @VisibleForTesting public static final int IMAGE = 0x74726D78, FRAMES = 31;

    /** It has long stood still by then: it plays for a second and a quarter. */
    private static final long REST_MILLIS = 3000;
    /** A slow start or a busy program gets this many looks; a shell that prints no welcome has none to find. */
    private static final int LOOKS = 10;

    private WelcomeLogo() {}

    /** Once the logo in {@code session} stands still, lets go of every frame but the one it stands on. */
    public static void rest(@NonNull TerminalSession session, @NonNull Handler handler) {
        look(session, handler, LOOKS);
    }

    private static void look(TerminalSession session, Handler handler, int looks) {
        handler.postDelayed(() -> {
            TerminalEmulator emulator = session.getEmulator();
            if (emulator != null && emulator.keepLastFrame(IMAGE, FRAMES)) return;
            if (looks > 1 && session.isRunning()) look(session, handler, looks - 1);
        }, REST_MILLIS);
    }
}
