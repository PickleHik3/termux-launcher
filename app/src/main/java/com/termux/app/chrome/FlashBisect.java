package com.termux.app.chrome;

import androidx.annotation.NonNull;

import com.termux.terminal.DebugChoice;
import com.termux.terminal.DebugSwitch;

/**
 * DIAG(scene-flash2): {@code debug.tl.flash_bisect} turns off one path the live scene frame takes
 * into the window at a time, read again every {@link DebugSwitch#REREAD_MS} with no restart, so
 * the corner flash can be bisected on a phone. Unset: nothing is skipped. Several names may be
 * given, comma-separated: {@code live}, {@code capture}, {@code pages}, {@code ground},
 * {@code beneath}, {@code shared}, {@code pane}. Reverted before merge.
 */
public final class FlashBisect {

    private static final DebugChoice CHOICE = new DebugChoice("debug.tl.flash_bisect", "",
        DebugSwitch.SYSTEM_PROPERTIES);

    private FlashBisect() {}

    /** Whether {@code path} is turned off now. A field read between property reads. */
    public static boolean skips(@NonNull String path) {
        String value = CHOICE.get(System.nanoTime() / 1_000_000L);
        return !value.isEmpty() && value.contains(path);
    }
}
