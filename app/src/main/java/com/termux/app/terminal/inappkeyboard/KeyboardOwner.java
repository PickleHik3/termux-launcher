package com.termux.app.terminal.inappkeyboard;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Who raised the launcher's keyboard, and so who lowers it (the keyboard model,
 * {@code project-docs/active/keyboard-model-2026-12-03.md}), pure. One rule: whoever raised the
 * keyboard lowers it.
 *
 * <ul>
 *   <li>Raised by you ({@link Raiser#USER}: a pull-up on the peek card or handle, a tap on a
 *   terminal, the keyboard key): it stays up through window closes, {@code exit}, focus moving,
 *   a Wayland app in front, a trip to Home, the drawer, screen off and on, leaving and coming
 *   back, and a restart. Only you lower it.</li>
 *   <li>Raised by something else (a Linux or page field, {@link Raiser#FIELD}; the palette or
 *   another field that opened for typing, {@link Raiser#ENTRY}; the drawer's search,
 *   {@link Raiser#DRAWER_SEARCH}): it goes down when that thing {@link Event ends}, unless you
 *   raised it yourself meanwhile.</li>
 *   <li>Down by you is "away for now": a terminal tap or a field taking focus brings it back.
 *   Nothing locks it down.</li>
 * </ul>
 *
 * <p>Some places put a keyboard you raised out of sight for a while and give it back
 * ({@link Away}): Home arriving in front of a Workspace, and the drawer's list scrolling. The
 * owner stays while it is away, so the place's return brings it back as you left it.</p>
 *
 * <p>Two invariants hold everywhere, so no case table is needed:</p>
 * <ul>
 *   <li><b>A.</b> The owner is set exactly while the keyboard is up or parked ({@link Away}). A
 *   show that names no raiser is yours (a parked keyboard coming back keeps its raiser); every
 *   hide but a park clears the owner. A hardware keyboard, the setting off and the places above
 *   are parks (they come back by themselves); the wall's page change, a person's hide and the
 *   teardown are ends (what comes next is a show of its own).</li>
 *   <li><b>B.</b> Only a keyboard you raised outlives the activity ({@link #restoreState},
 *   {@link #restore}): a field, an entry or the drawer's search died with it, and its own focus
 *   event raises the keyboard again.</li>
 * </ul>
 *
 * <p>The keyboard tells this owner of every show and hide it runs ({@link #shown},
 * {@link #hidden}), so raises nobody routes here (a tool, a rename's field) still have an owner;
 * the activity asks {@link #on} at the moments the model names and applies the answer.</p>
 */
public final class KeyboardOwner {

    /** Who raised the keyboard now up. */
    public enum Raiser {
        /** You: a pull-up, a terminal tap, the keyboard key, a tool or chord you used. */
        USER,
        /** A text field took focus: a Linux app's, a page's (the assistant's composer), the Display's. */
        FIELD,
        /** Something opened for typing: the command palette, a rename, a find strip, a new float. */
        ENTRY,
        /** The app drawer's search. */
        DRAWER_SEARCH
    }

    /** Where a keyboard you left up is out of sight for now, to come back when the place does. */
    public enum Away {
        NONE, HOME, DRAWER,
        /** Down for an attached hardware keyboard; back when it goes. */
        HARDWARE,
        /** Down because the keyboard is switched off; back when it is on. */
        OFF
    }

    /** What happened, as the model names it. */
    public enum Event {
        /** A tap on a terminal (a tap, not a scroll: the terminal view decides). */
        TERMINAL_TAP,
        /** A pull-up or tap on the peek card or the handle, or the keyboard key raising it. */
        PULL_UP,
        /** You put it away: the handle's swipe or tap, Back, the hide key, the handle popup's close. */
        PUT_AWAY,
        /** A text field took focus (a Linux app's, a page's). */
        FIELD_FOCUSED,
        /** That field lost focus, its window lost focus or went. */
        FIELD_LEFT,
        /** The command palette (or another field opened for typing) opened. */
        ENTRY_OPENED,
        /** The palette closed. */
        ENTRY_CLOSED,
        /** The drawer's search asked for the keyboard. */
        DRAWER_SEARCH_OPENED,
        /** The drawer closed: what its search raised goes. */
        DRAWER_SEARCH_ENDED,
        /** The drawer's list scrolled the keyboard away. */
        DRAWER_SCROLLED,
        /** The drawer closed: a keyboard its scroll put away comes back. */
        DRAWER_CLOSED,
        /** Home came in front of a Workspace (and does not want the keyboard itself). */
        HOME_ARRIVED,
        /** A Workspace came back in front of Home. */
        HOME_LEFT,
        /** A window closed, whatever comes next. */
        WINDOW_CLOSED,
        /** The focused terminal's shell exited. */
        SHELL_EXITED,
        /** Focus moved between windows (a terminal, a Wayland app, the Display). */
        FOCUS_MOVED,
        /** The screen went off, or you left the launcher. */
        LEFT_LAUNCHER,
        /** The screen came on, or you came back. */
        RETURNED
    }

    /** What the activity does for an {@link Event}. */
    public enum Do { NOTHING, SHOW, HIDE }

    /** What a restart brings back. */
    public enum Memory {
        DOWN,
        UP,
        /** Up, but away for Home: down on Home, back when a Workspace comes in front. */
        UP_AWAY_HOME
    }

    /** Where the {@link Memory} is kept between launcher starts. */
    public interface Store {
        /** What was last written, or null when nothing ever was. */
        @Nullable Memory read();

        void write(@NonNull Memory memory);
    }

    @Nullable private Raiser mOwner;
    @NonNull private Away mAway = Away.NONE;

    /** Who raised the keyboard up now (or away for now); null when it is down by you or nobody. */
    @Nullable
    public Raiser owner() {
        return mOwner;
    }

    @NonNull
    public Away away() {
        return mAway;
    }

    /** Whether {@code raiser} raised the keyboard and nobody claimed it since. */
    public boolean owns(@NonNull Raiser raiser) {
        return mOwner == raiser;
    }

    /**
     * What to do for {@code event}, the keyboard up ({@code up}: up, or heading up) or not; the
     * owner changes with it.
     */
    @NonNull
    public Do on(@NonNull Event event, boolean up) {
        switch (event) {
            case TERMINAL_TAP:
            case PULL_UP:
                mOwner = Raiser.USER;
                mAway = Away.NONE;
                return up ? Do.NOTHING : Do.SHOW;
            case PUT_AWAY:
                mOwner = null;
                mAway = Away.NONE;
                return up ? Do.HIDE : Do.NOTHING;
            case FIELD_FOCUSED:
                return raise(Raiser.FIELD, up);
            case ENTRY_OPENED:
                return raise(Raiser.ENTRY, up);
            case DRAWER_SEARCH_OPENED:
                return raise(Raiser.DRAWER_SEARCH, up);
            case FIELD_LEFT:
                return end(Raiser.FIELD, up);
            case ENTRY_CLOSED:
                return end(Raiser.ENTRY, up);
            case DRAWER_SEARCH_ENDED:
                return end(Raiser.DRAWER_SEARCH, up);
            case HOME_ARRIVED:
                return park(Away.HOME, up);
            case HOME_LEFT:
                return unpark(Away.HOME, up);
            case DRAWER_SCROLLED:
                return park(Away.DRAWER, up);
            case DRAWER_CLOSED:
                return unpark(Away.DRAWER, up);
            case WINDOW_CLOSED:
            case SHELL_EXITED:
            case FOCUS_MOVED:
            case LEFT_LAUNCHER:
            case RETURNED:
            default:
                // Nobody lowered it: it stays as it is, whoever raised it.
                return Do.NOTHING;
        }
    }

    /** {@code raiser} asks for the keyboard: it raises a keyboard that is down, and owns it. */
    @NonNull
    private Do raise(@NonNull Raiser raiser, boolean up) {
        if (up) return Do.NOTHING;
        mOwner = raiser;
        mAway = Away.NONE;
        return Do.SHOW;
    }

    /** {@code raiser}'s thing ended: what it raised goes, unless somebody else claimed it since. */
    @NonNull
    private Do end(@NonNull Raiser raiser, boolean up) {
        if (mOwner != raiser) return Do.NOTHING;
        mOwner = null;
        // Away already: forgotten, so the place's return brings nothing back.
        mAway = Away.NONE;
        return up ? Do.HIDE : Do.NOTHING;
    }

    /**
     * A place puts the keyboard out of sight for now: whoever's it is, the owner stays, so the
     * place's return brings it back unless its raiser ends meanwhile ({@link #end} forgets it).
     */
    @NonNull
    private Do park(@NonNull Away place, boolean up) {
        if (!up) return Do.NOTHING;
        // An up keyboard always has an owner (see the class's invariant); a stray one is yours.
        if (mOwner == null) mOwner = Raiser.USER;
        mAway = place;
        return Do.HIDE;
    }

    @NonNull
    private Do unpark(@NonNull Away place, boolean up) {
        if (mAway != place) return Do.NOTHING;
        mAway = Away.NONE;
        return up || mOwner == null ? Do.NOTHING : Do.SHOW;
    }

    /**
     * The keyboard ran a show for {@code reason}, up already ({@code wasUp}) or not. A show of a
     * keyboard down takes the raiser the reason names; a tap or the keyboard key on one already up
     * is you claiming it, so its raiser's end no longer lowers it.
     */
    public void shown(@NonNull TermuxInAppKeyboard.ShowReason reason, boolean wasUp) {
        if (wasUp) {
            if (claims(reason)) mOwner = Raiser.USER;
            if (mOwner == null) mOwner = Raiser.USER;
            mAway = Away.NONE;
            return;
        }
        Raiser raiser = raiserFor(reason);
        // A show that names nobody (a first enable, a return from a hide, the height editor) is
        // yours; only a parked keyboard coming back keeps its raiser.
        boolean comesBack = mOwner != null && (mAway != Away.NONE || reason == TermuxInAppKeyboard.ShowReason.RETURN);
        mOwner = raiser != null ? raiser : comesBack ? mOwner : Raiser.USER;
        mAway = Away.NONE;
    }

    /**
     * The keyboard ran a hide for {@code reason}. The hide a place ordered
     * ({@link TermuxInAppKeyboard.HideReason#PARKED}) keeps the owner; a hardware keyboard or the
     * setting off park it for when they go; every other hide, a person's included, clears it
     * and whatever it was parked for.
     */
    public void hidden(@NonNull TermuxInAppKeyboard.HideReason reason) {
        switch (reason) {
            case PARKED:
                return;
            case HARDWARE_KEYBOARD:
                parkUntilBack(Away.HARDWARE);
                return;
            case PREFERENCE_DISABLED:
                parkUntilBack(Away.OFF);
                return;
            default:
                mOwner = null;
                mAway = Away.NONE;
        }
    }

    /** Down for {@code place}, which gives it back by itself: the owner stays, as a park. */
    private void parkUntilBack(@NonNull Away place) {
        if (mOwner == null) mAway = Away.NONE;
        else if (mAway == Away.NONE) mAway = place;
    }

    /**
     * The keyboard is down as an instance starts or its setting comes back: for {@code place}
     * ({@link Away#HARDWARE}, {@link Away#OFF}) it is parked, else nobody owns it.
     */
    public void downAtStart(@NonNull Away place) {
        if (mAway != Away.NONE) return;
        if (mOwner == null || place == Away.NONE) {
            mOwner = null;
            return;
        }
        mAway = place;
    }

    /** The keyboard's setting came back on, up or down for {@code downFor}: what was parked is given back. */
    public void enabledAgain(boolean up, @NonNull Away downFor) {
        if (up) {
            if (mOwner == null) mOwner = Raiser.USER;
            mAway = Away.NONE;
            return;
        }
        mAway = Away.NONE;
        downAtStart(downFor);
    }

    /** Whether a show for {@code reason} on a keyboard already up is you claiming it. */
    static boolean claims(@NonNull TermuxInAppKeyboard.ShowReason reason) {
        return reason == TermuxInAppKeyboard.ShowReason.TERMINAL_TAP
            || reason == TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION;
    }

    /** The raiser a show for {@code reason} names; null for one that names nobody. */
    @Nullable
    static Raiser raiserFor(@NonNull TermuxInAppKeyboard.ShowReason reason) {
        switch (reason) {
            case TERMINAL_TAP:
            case KEYBOARD_ACTION:
            case TOOL:
                return Raiser.USER;
            case FOCUS:
                return Raiser.FIELD;
            case TEXT_ENTRY:
                return Raiser.ENTRY;
            case DRAWER_SEARCH:
                return Raiser.DRAWER_SEARCH;
            default:
                return null;
        }
    }

    /**
     * What a restart should bring back, the keyboard up now ({@code up}) or not: a keyboard you
     * raised (up, or away for Home); one something else raised (a field, the palette or another
     * entry, the drawer's search) has ended by the time of a restart, so down.
     */
    @NonNull
    public Memory memory(boolean up) {
        if (mOwner != Raiser.USER) return Memory.DOWN;
        if (mAway == Away.HOME) return Memory.UP_AWAY_HOME;
        // The drawer is gone after a restart, and a hardware keyboard or the setting is
        // looked at again: what they put away is up, and is put away again if they still say so.
        if (mAway != Away.NONE) return Memory.UP;
        return up ? Memory.UP : Memory.DOWN;
    }

    /** Takes {@code memory} back after a restart; true when the keyboard starts up. */
    public boolean restore(@NonNull Memory memory) {
        switch (memory) {
            case UP:
                mOwner = Raiser.USER;
                mAway = Away.NONE;
                return true;
            case UP_AWAY_HOME:
                mOwner = Raiser.USER;
                mAway = Away.HOME;
                return false;
            case DOWN:
            default:
                mOwner = null;
                mAway = Away.NONE;
                return false;
        }
    }

    /**
     * Takes back what {@link #owner()} and {@link #away()} were before the activity went, in a
     * recreate or a restart: only a keyboard you raised outlives it (a field, an entry or the
     * drawer's search died with the activity: its own focus event raises it again). Returns
     * whether the keyboard starts up; yours away for Home starts down, away; every other place
     * (the drawer, a hardware keyboard, the setting) is looked at again, so it is up.
     */
    public boolean restoreState(@Nullable Raiser owner, @NonNull Away away) {
        mAway = Away.NONE;
        if (owner != Raiser.USER) {
            mOwner = null;
            return false;
        }
        mOwner = Raiser.USER;
        if (away == Away.HOME) {
            mAway = Away.HOME;
            return false;
        }
        return true;
    }
}
