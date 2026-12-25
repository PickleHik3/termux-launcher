package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.terminal.extrakeys.ExtraKeyPressPolicy;

/**
 * What a swipe that starts on the Dock, or on its top row, does while "Swipe on the Dock to move" is
 * on, pure. The finger's way decides, as soon as it is clear ({@link #intentOf}), and once: the view
 * applies the answer to the rest of that finger.
 *
 * <p>The rules (spec dock-drag-navigation-2026-12-23): a swipe from anywhere on the Dock moves the
 * screen, however the Dock is laid out, except where the thing it began on has a swipe of its own that
 * way. An app icon with a notification waiting keeps up for the quick reply, a key with a secondary
 * action and Search with the A-Z keep up for theirs; a row or deck with more than one page keeps
 * sideways for turning them; the window marks keep the swipe along them. The four-arrow button and
 * the turning Workspaces reel keep their finger whole. Edit mode never moves the screen.
 */
public final class DockSwipePolicy {

    private DockSwipePolicy() {}

    /**
     * How far the finger goes before a swipe that points ({@link #step} not following) takes its one
     * step: a key's own swipe-up fires at this distance ({@link ExtraKeyPressPolicy#SWIPE_FIRE_DP}),
     * so a key never feels two thresholds.
     */
    public static final float FIRE_DP = ExtraKeyPressPolicy.SWIPE_FIRE_DP;

    /** Where the swipe started. */
    enum Start {
        /** An app icon, a gap between two, or the next-apps cell. */
        APPS_ROW,
        /** The window marks: a swipe along them goes from window to window under the finger. */
        MARKS,
        /** The four-arrow button: its own touch whole. */
        OWN_TOUCH,
        /** The Search tool: swipe-up is the A-Z rail, when it can rise. */
        SEARCH,
        /** A Dock button; whether it has a secondary action is {@code keyHasSwipeUp}. */
        KEY,
        /** Anything else on the Dock: an empty cell, a gap, the status row, a tool, free room. */
        OPEN
    }

    /** What the swipe does. */
    enum Answer {
        /** Today's behaviour, untouched. */
        TODAY,
        /** The swipe-up of what it started on: today's path runs it. */
        KEY_SWIPE,
        /** The screen moves. */
        NAVIGATE
    }

    /**
     * A press on the pins' run (an icon or the gap between two) is the apps row's; the empty room
     * after the last pin is the Dock's, as every item's empty room is (developer, 12-11).
     */
    @NonNull
    static Start inAppsRow(@NonNull Start start, boolean onPins) {
        return onPins && start == Start.OPEN ? Start.APPS_ROW : start;
    }

    /**
     * Which way a finger ({@code dx}, {@code dy}) from its press means to go: NONE inside the touch
     * slop, and while it sets off so nearly diagonal that it could still be either ({@link #undecided}).
     */
    @NonNull
    static JoystickSteps.Dir intentOf(float dx, float dy, float slopPx) {
        return com.termux.app.tiling.ScreenDragPolicy.wayClear(dx, dy, slopPx) ? JoystickSteps.dirOf(dx, dy)
            : JoystickSteps.Dir.NONE;
    }

    /** Whether the finger has left the touch slop with its way not clear yet: nothing claims it meanwhile. */
    static boolean undecided(float dx, float dy, float slopPx) {
        return Math.hypot(dx, dy) > slopPx && intentOf(dx, dy, slopPx) == JoystickSteps.Dir.NONE;
    }

    /**
     * The step a travel of ({@code dx}, {@code dy}) takes once it has gone {@code firePx} along its
     * longer axis, else NONE; the longer axis names the way, as a flick's does.
     */
    @NonNull
    public static JoystickSteps.Dir wayOf(float dx, float dy, float firePx) {
        if (Math.max(Math.abs(dx), Math.abs(dy)) < firePx) return JoystickSteps.Dir.NONE;
        return JoystickSteps.dirOf(dx, dy);
    }

    /**
     * What a swipe going {@code way} does.
     *
     * @param on         the setting
     * @param start      where the finger went down
     * @param ownSwipeUp what it went down on has a swipe-up of its own now: an app's quick reply, a
     *                   key's secondary action, Search's A-Z rail
     * @param pagedRow   it went down on a row or deck with more than one page
     * @param alongMarks {@code way} runs along the window marks' strip
     */
    @NonNull
    static Answer decide(boolean on, @NonNull Start start, boolean ownSwipeUp,
                         boolean pagedRow, boolean alongMarks, @NonNull JoystickSteps.Dir way) {
        if (!on || way == JoystickSteps.Dir.NONE || start == Start.OWN_TOUCH) return Answer.TODAY;
        if (start == Start.MARKS && alongMarks) return Answer.TODAY;
        if (way == JoystickSteps.Dir.UP && ownSwipeUp) return Answer.KEY_SWIPE;
        return pagedRow && sideways(way) ? Answer.TODAY : Answer.NAVIGATE;
    }

    /**
     * Whether a swipe going {@code way} scrolls a side Dock with more buttons than it has room for
     * ({@link RailScroll}). Up and down it does, wherever it starts, and never moves the screen: not
     * from the four-arrow button or the window marks either, which fill a short Dock whole as they pass.
     * Only Home's page numbers with more past an end ({@code onNumbers}) slide themselves. A button's own
     * swipe-up waits until nothing is left past the bottom ({@code moreBelow}): a Dock full of keys that
     * have one could not be scrolled at all.
     */
    static boolean scrolls(boolean onNumbers, boolean ownSwipeUp, boolean moreBelow,
                           @NonNull JoystickSteps.Dir way) {
        if (way == JoystickSteps.Dir.NONE || sideways(way) || onNumbers) return false;
        return way != JoystickSteps.Dir.UP || !ownSwipeUp || moreBelow;
    }

    static boolean sideways(@NonNull JoystickSteps.Dir way) {
        return way == JoystickSteps.Dir.LEFT || way == JoystickSteps.Dir.RIGHT;
    }

    /**
     * The step a swipe going {@code way} takes. Following the finger, the screen moves with it as
     * Home's pages turn: a swipe left brings the window on the right, a swipe up the Workspace
     * below. Otherwise the step goes the way the finger points, as the four-arrow button's flick.
     */
    @NonNull
    public static JoystickSteps.Dir step(@NonNull JoystickSteps.Dir way, boolean followsFinger) {
        if (!followsFinger) return way;
        switch (way) {
            case LEFT: return JoystickSteps.Dir.RIGHT;
            case RIGHT: return JoystickSteps.Dir.LEFT;
            case UP: return JoystickSteps.Dir.DOWN;
            case DOWN: return JoystickSteps.Dir.UP;
            default: return way;
        }
    }
}
