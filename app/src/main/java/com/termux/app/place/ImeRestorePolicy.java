package com.termux.app.place;

/**
 * The system keyboard across a leave and a return.
 *
 * <p>Leaving: a keyboard a transient entry raised (the control bar's search, a sheet's or quick
 * reply's field) goes down with the leave and the field gives up its focus, so nothing is left for
 * Android to restore. Returning: the terminal brings its keyboard back only when the user left
 * typing in it; anything else Android restores with nobody asking is put away again.</p>
 */
public final class ImeRestorePolicy {

    /** How long after the window regains focus a restored keyboard is still the system's, not the user's. */
    public static final long WINDOW_MS = 1200L;

    private ImeRestorePolicy() {}

    /**
     * Whether the leave lowers the keyboard and takes the focus from the field that asked for it.
     *
     * @param paletteRaised the control bar's search raised the system keyboard for its palette
     * @param transientFieldFocused a sheet's or the bar's text field (not the terminal's own
     *                              toolbar input) holds the focus
     */
    public static boolean lowersOnLeave(boolean paletteRaised, boolean transientFieldFocused) {
        return paletteRaised || transientFieldFocused;
    }

    /**
     * Whether the terminal shows the system keyboard on return, as Termux does on a resume.
     *
     * @param imeUpAtLeave the system keyboard showed when the activity paused
     * @param loweredAtLeave the leave lowered it ({@link #lowersOnLeave})
     */
    public static boolean showsOnReturn(boolean imeUpAtLeave, boolean loweredAtLeave) {
        return imeUpAtLeave && !loweredAtLeave;
    }

    /**
     * @param armed a return is being watched
     * @param imeVisible the keyboard shows in the insets
     * @param rideState {@link SystemImeRide#state()}: anything but NONE means a flow asked for it
     *                  since the return
     * @param fieldFocusedSinceReturn a text field outside the terminal took the focus after the
     *                                return; one still focused from before the leave asks nothing
     */
    public static boolean shouldHide(boolean armed, boolean imeVisible, int rideState,
                                     boolean fieldFocusedSinceReturn) {
        return armed && imeVisible && rideState == SystemImeRide.NONE && !fieldFocusedSinceReturn;
    }
}
