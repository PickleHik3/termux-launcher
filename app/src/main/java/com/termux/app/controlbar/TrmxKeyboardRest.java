package com.termux.app.controlbar;

/**
 * When the launcher's keyboard goes down under Trmx for something other than its own key (pong,
 * 11-28), pure. The keyboard is one for every place; these are the moments its being up would
 * leave a room nobody asked for.
 *
 * <ul>
 *   <li>The drawer scrolled it away: the drawer only slides it out of sight, so its state stayed
 *   up, the bar kept riding where it stood and the drawer kept the room above it. Under the bar it
 *   goes down for real, and the drawer's close brings back a keyboard you raised.</li>
 *   <li>Home is committed in front: Home arrives without the keyboard, unless Home asks for it (the
 *   Home keyboard always on, or the page in front left with it up: v1's Home keyboard memory). A
 *   keyboard you raised is only away for Home: the Workspace coming back brings it back.</li>
 * </ul>
 */
public final class TrmxKeyboardRest {

    private TrmxKeyboardRest() {}

    /** Whether the keyboard the drawer scrolled away goes down for real: under the bar, while up. */
    public static boolean downOnDrawerScroll(boolean underBar, boolean keyboardUp) {
        return underBar && keyboardUp;
    }

    /**
     * Whether a Workspace committed in front of Home ({@code wasHome} true, {@code home} false)
     * asks for a keyboard Home's arrival put away: it comes back as you left it (the keyboard
     * model, 2026-12-03). The keyboard's owner decides whether there is one to bring back.
     */
    public static boolean backOnHomeLeft(boolean wasHome, boolean home) {
        return wasHome && !home;
    }

    /**
     * Whether Home committed in front puts the keyboard down: the tiling desktop's place in front
     * became Home ({@code wasHome} false, {@code home} true; a drag toward Home that is let go back
     * commits nothing, so the Workspace keeps its keyboard), the keyboard is up (or parked for a
     * hardware keyboard, which Home's arrival makes away for Home instead), and Home does not
     * ask for it ({@code homeWantsKeyboard}: always on, or the page left with it up).
     */
    public static boolean downOnHomeCommitted(boolean wasHome, boolean home, boolean keyboardUp,
                                              boolean homeWantsKeyboard) {
        return !wasHome && home && keyboardUp && !homeWantsKeyboard;
    }
}
