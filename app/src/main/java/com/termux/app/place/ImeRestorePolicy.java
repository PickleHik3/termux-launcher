package com.termux.app.place;

/**
 * The system keyboard Android restores when the window regains focus because it was up when focus
 * left. A return with nothing asking for it puts it away again; a keyboard a live owner asked for
 * stays.
 */
public final class ImeRestorePolicy {

    /** How long after a return a restored keyboard is still the system's, not the user's. */
    public static final long WINDOW_MS = 1200L;

    private ImeRestorePolicy() {}

    /**
     * @param armed a return is being watched
     * @param imeVisible the keyboard shows in the insets
     * @param rideState {@link SystemImeRide#state()}: anything but NONE means a flow asked for it
     * @param fieldFocused a text field outside the terminal holds the focus
     */
    public static boolean shouldHide(boolean armed, boolean imeVisible, int rideState,
                                     boolean fieldFocused) {
        return armed && imeVisible && rideState == SystemImeRide.NONE && !fieldFocused;
    }
}
