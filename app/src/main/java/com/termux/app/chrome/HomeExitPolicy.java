package com.termux.app.chrome;

/**
 * What a home press does, from what is open (ADR 0034), and who moves the screen while it does it
 * (ADR 0056). Nothing open: as it always was, the home page when the launcher is in front, the
 * page left when it returns from another app. Something open: a surface holding unsaved changes
 * asks first, then everything open closes and the press stays on the page underneath; the wall
 * does not page.
 *
 * <p>Pure: the activity reads the registry, the front flag and the motion settings, and carries
 * out the step.
 */
public final class HomeExitPolicy {

    /** The one step a home press takes now. */
    public enum Step {
        /** A surface holds unsaved changes: it asks, and nothing else moves meanwhile. */
        ASK,
        /**
         * Close everything open; the wall stays on the page underneath. Under Trmx with Start in =
         * Workspace the desktop goes on to Workspace 1 ({@code HomePlacePolicy.homeAfterClose}).
         */
        CLOSE_STAY,
        /** Nothing open, launcher in front: the home page. */
        GO_HOME,
        /** Nothing open, coming back from another app: the page that was left. */
        RETURN,
        /** The answer was to keep editing: leave everything as it was. */
        NONE
    }

    /**
     * Who moves the screen for one press (ADR 0056). Exactly one owner: the launcher never plays
     * a motion of its own while, or after, the system plays one for the same press.
     */
    public enum Motion {
        /**
         * The system animates the launcher's window: a swipe home with gesture navigation, or the
         * window coming back from another app. The launcher lands at once, its final frame ready
         * for the system's fade-in.
         */
        SYSTEM,
        /** Buttons with the launcher in front: the system plays nothing, the launcher's own motion. */
        LAUNCHER,
        /** Reduce motion, or Animation speed Off, on a press the launcher owns: at once. */
        NONE
    }

    private HomeExitPolicy() { }

    /**
     * @param anyOpen a surface is open over the page
     * @param anyDraft an open surface holds unsaved changes
     * @param inFront the launcher was in front when the press came ({@code HomePress.goesHome()})
     */
    public static Step decide(boolean anyOpen, boolean anyDraft, boolean inFront) {
        if (!anyOpen) return inFront ? Step.GO_HOME : Step.RETURN;
        return anyDraft ? Step.ASK : Step.CLOSE_STAY;
    }

    /**
     * Who moves the screen for a press, read when it comes. With gesture navigation the system
     * shrinks and fades the launcher's window under the swipe and fades it back in after the
     * release, whatever the launcher draws, on a schedule the launcher is never told (the swipe's
     * speed, the phone maker's launcher, the system animator scale): no motion of the launcher's
     * can be timed into it. A window not shown is brought in by the system too.
     *
     * @param launcherVisible the window is shown (started)
     * @param gestureNavigation the system navigates by gestures
     * @param reducedMotion the phone's reduce-motion setting
     * @param animationSpeed General › Animation speed's multiplier; 0 is Off
     */
    public static Motion motion(boolean launcherVisible, boolean gestureNavigation,
                                boolean reducedMotion, float animationSpeed) {
        if (!launcherVisible || gestureNavigation) return Motion.SYSTEM;
        return launcherMotion(reducedMotion, animationSpeed);
    }

    /**
     * The motion after the unsaved-changes question: the system's motion for the press ended
     * while it asked, so the leaving is the launcher's.
     */
    public static Motion motionAfterAnswer(boolean reducedMotion, float animationSpeed) {
        return launcherMotion(reducedMotion, animationSpeed);
    }

    private static Motion launcherMotion(boolean reducedMotion, float animationSpeed) {
        return reducedMotion || animationSpeed <= 0f ? Motion.NONE : Motion.LAUNCHER;
    }

    /** Whether the open surfaces fade out as one Home exit ({@link HomeExit}) before the settle. */
    public static boolean fadesExit(Step step, Motion motion) {
        return step == Step.CLOSE_STAY && motion == Motion.LAUNCHER;
    }

    /** Whether the wall springs to the home page: only on a press whose motion is the launcher's. */
    public static boolean animatesWall(Motion motion) {
        return motion == Motion.LAUNCHER;
    }

    /**
     * Whether the press's landing is held behind a frame with no pages ({@link HomeLandingGate}).
     * The system fades the shown window in with the last frame it drew, so a landing that changes
     * what the screen shows (a page of another kind turning to Home, or surfaces closing) and
     * takes a layout to do it would show the old frame under the fade and the new one cut in
     * after it: two motions for one press.
     *
     * @param changesScreen the landing changes what the screen shows: for {@link Step#GO_HOME} the
     *     wall turns to a Home page from another kind of page, for {@link Step#CLOSE_STAY} an open
     *     surface closed (the setup guide stays on Home and changes nothing)
     */
    public static boolean holdsLanding(Step step, boolean changesScreen, boolean launcherVisible,
                                       Motion motion) {
        if (!launcherVisible || motion != Motion.SYSTEM || !changesScreen) return false;
        return step == Step.CLOSE_STAY || step == Step.GO_HOME;
    }

    /** The step after the question: continue leaves, stay changes nothing. */
    public static Step afterAnswer(boolean leave) {
        return leave ? Step.CLOSE_STAY : Step.NONE;
    }
}
