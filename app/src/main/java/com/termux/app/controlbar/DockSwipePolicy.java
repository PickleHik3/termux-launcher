package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.terminal.extrakeys.ExtraKeyPressPolicy;

/**
 * What a swipe that starts on the Dock does while "Swipe on the Dock to move" is on, pure. The
 * view asks once the finger has travelled {@link #FIRE_DP} and applies the answer: navigate (one
 * step, which way set by {@link #step}), leave the swipe to the key it started on, or leave
 * everything as it is today.
 *
 * <p>The rules: a swipe from anywhere on the Dock moves between places, except from the apps row
 * (quick reply on swipe-up, page flips sideways) and from the bar's own touches (the marks, the
 * Workspaces capsule, folded tabs, the four-arrow button itself), which keep theirs. A key that
 * has a secondary action keeps swipe-up for it; Search keeps swipe-up only while the A-Z rail can rise; every other
 * direction, and a key with only a primary action, navigates. A Dock whose rows turn pages keeps
 * its sideways swipe for turning them. Edit mode never navigates.
 */
public final class DockSwipePolicy {

    private DockSwipePolicy() {}

    /**
     * How far the finger goes before the swipe is decided: a key's own swipe-up fires at this
     * distance ({@link ExtraKeyPressPolicy#SWIPE_FIRE_DP}), so navigating and the key's swipe
     * trigger at the same distance and a key never feels two thresholds.
     */
    public static final float FIRE_DP = ExtraKeyPressPolicy.SWIPE_FIRE_DP;

    /** Where the swipe started. */
    enum Start {
        /** A pinned app icon, or the apps row's next-apps cell: quick reply and page flips. */
        APPS_ROW,
        /** The marks, the Workspaces capsule, a folded tab or the four-arrow button: their own touch. */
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
        /** The key's (or Search's) own swipe-up: today's path runs it. */
        KEY_SWIPE,
        /** One step, the way {@link #step} turns the swipe into. */
        NAVIGATE
    }

    /**
     * A press on the pins' run (an icon or the gap between two) is the apps row too, so it never
     * navigates; the empty room after the last pin is the Dock's, as every item's empty room is
     * (developer, 12-11). The bar's own touches keep theirs.
     */
    @NonNull
    static Start inAppsRow(@NonNull Start start, boolean onPins) {
        return onPins && start == Start.OPEN ? Start.APPS_ROW : start;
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
     * @param on            the setting
     * @param editing       edit mode is open
     * @param start         where the finger went down
     * @param keyHasSwipeUp the key it went down on has a secondary action (for {@link Start#KEY}), or the A-Z rail can rise (for {@link Start#SEARCH})
     * @param pagedRow      it went down on a Dock row that turns pages
     */
    @NonNull
    static Answer decide(boolean on, boolean editing, @NonNull Start start, boolean keyHasSwipeUp,
                         boolean pagedRow, @NonNull JoystickSteps.Dir way) {
        if (!on || editing || way == JoystickSteps.Dir.NONE) return Answer.TODAY;
        if (start == Start.APPS_ROW || start == Start.OWN_TOUCH) return Answer.TODAY;
        boolean up = way == JoystickSteps.Dir.UP;
        if (up && (start == Start.SEARCH || start == Start.KEY) && keyHasSwipeUp) return Answer.KEY_SWIPE;
        boolean sideways = way == JoystickSteps.Dir.LEFT || way == JoystickSteps.Dir.RIGHT;
        if (pagedRow && sideways) return Answer.TODAY;
        return Answer.NAVIGATE;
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
