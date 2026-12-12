package com.termux.app.x11;

/**
 * The keyboard across a focus change between Trmx's windows when the Display takes the phone's
 * keyboard ("Use Android keyboard"): a keyboard that was up stays up and types into the window
 * now focused, through that window's route, and a keyboard that was down stays down.
 */
public final class DisplayKeyboardCarry {

    private DisplayKeyboardCarry() {}

    /**
     * Focus came to the Display: the phone's keyboard comes up in place of the launcher's.
     *
     * @param launcherTypingUp the launcher's keyboard is up to type (not standing as mouse mode's
     *                         touchpad frame)
     * @param displayTakesPhone the Display in front takes the phone's keyboard
     */
    public static boolean phoneTakesOver(boolean launcherTypingUp, boolean displayTakesPhone) {
        return launcherTypingUp && displayTakesPhone;
    }

    /**
     * Focus left the Display for another window: the launcher's keyboard comes up in place of the
     * phone's, which belonged to the Display. A window that types with the phone's keyboard too
     * (the launcher's keyboard is off) keeps it.
     *
     * @param phoneUpOverDisplay the phone's keyboard was up over the Display
     * @param anotherWindowFocused a window of the desktop now holds the focus (not Home)
     * @param launcherEnabled the launcher's keyboard is the one windows type with
     */
    public static boolean launcherTakesOver(boolean phoneUpOverDisplay, boolean anotherWindowFocused,
                                            boolean launcherEnabled) {
        return phoneUpOverDisplay && anotherWindowFocused && launcherEnabled;
    }
}
