package com.termux.app.controlbar;

import androidx.annotation.ColorInt;

/** The Assistant's colours that mean the same everywhere: what waits for the user, and what cannot be taken back or went wrong. */
public final class AskInk {

    private AskInk() {}

    /** {@code dark}: it stands on something dark. */
    @ColorInt
    public static int waits(boolean dark) {
        return dark ? 0xFFF5C36C : 0xFF6B4700;
    }

    /** Of the sign and of the button. */
    @ColorInt
    public static int loses(boolean dark) {
        return dark ? 0xFFFFB4AB : 0xFF9C1C17;
    }

    /** The words on that button. */
    @ColorInt
    public static int onLoses(boolean dark) {
        return dark ? 0xFF561E19 : 0xFFFFFFFF;
    }
}
