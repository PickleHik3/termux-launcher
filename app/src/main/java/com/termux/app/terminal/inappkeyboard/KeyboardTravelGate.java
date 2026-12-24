package com.termux.app.terminal.inappkeyboard;

import androidx.annotation.NonNull;

/**
 * Whether the keyboard's travel (the stack slid by the part of the keyboard not yet shown, the
 * wall's keyboard reveal) can take the launcher keyboard now, and if not, why. Two things ask:
 * the keyboard's one move (#490, a show or hide that already has its reason) and the wall's
 * keyboard swipe (a finger whose release still has to say what it meant). Pure, so the activity
 * only gathers the facts, and the motion log names the refusal.
 *
 * <p>Home asks the same travel as every other place: on Home the keyboard covers the dock rather
 * than lifting it ({@code place/HomeKeyboardCover}), which the keyboard's scene draws from the same
 * translation, so there is no second number to own. Only the swipe has Home rules, because there
 * a swipe up is the palette gesture and a swipe down may be the palette's collapse or meet always
 * on: those are decided on release. A move's show or hide is decided before it begins, so it
 * travels on Home like anywhere else.</p>
 *
 * <p>Under the open app drawer this travel stands aside: the drawer owns the stack's transforms and
 * freezes its geometry, so its own frame loop moves the keyboard's band on the same curve and time
 * ({@code controlbar/KeyboardMoveChannel}) and the keyboard's show or hide itself is at once.</p>
 */
public final class KeyboardTravelGate {

    /** Why the travel cannot take the keyboard; {@link #NONE} when it can. */
    public enum Why {
        NONE,
        /** A move or swipe already holds the travel. */
        TAKEN,
        /** No wall or no launcher keyboard yet. */
        NO_KEYBOARD,
        /** The wall is sliding or off its rest, or a crossing still holds the chrome. */
        CROSSING,
        REDUCED_MOTION,
        /** The app drawer owns the stack: its own reveal moves the keyboard instead. */
        DRAWER,
        /** The Appearance editor owns the stack. */
        EDITOR,
        /** The content's room is not settled. */
        NO_ROOM,
        /** A floating keyboard, the phone's keyboard or a keyboard switched off in Settings. */
        NOT_DOCKED,
        /** The keyboard is turned off from the pill or the swipe; the release turns it back on. */
        TURNED_OFF,
        /** The Display place's own keyboard routes (the phone's keyboard, mouse mode's frame). */
        DISPLAY,
        /** The keyboard already stands where the ask points. */
        ALREADY,
        /** A Home swipe whose release decides (palette gesture, palette open, always on). */
        HOME_GESTURE,
        /** Nothing was laid out to slide once the keyboard was brought up. */
        NOT_LAID_OUT
    }

    /** The facts one ask reads; reused by its owner. */
    public static final class Ask {
        /** The keyboard's one move (true) or the wall's keyboard swipe (false). */
        public boolean forMove;
        /** Up (true) or down. */
        public boolean opening;
        public boolean travelTaken;
        public boolean hasKeyboard;
        public boolean crossing;
        public boolean reducedMotion;
        public boolean drawerEngaged;
        public boolean editorActive;
        public boolean roomUnsettled;
        /** Whether the keyboard is a band of the stack that can be pre-rolled. */
        public boolean docked;
        public boolean turnedOff;
        public boolean displayRoutes;
        /** Whether the keyboard is up as the ask comes. */
        public boolean keyboardUp;
        /** Whether a Home page is the committed place. */
        public boolean home;
        public boolean homePaletteGesture;
        public boolean paletteOpen;
        public boolean homeAlwaysOn;
    }

    private KeyboardTravelGate() {}

    /** Why {@code ask} cannot take the travel, in the order the checks are cheapest to explain. */
    @NonNull
    public static Why why(@NonNull Ask ask) {
        if (ask.travelTaken) return Why.TAKEN;
        if (!ask.hasKeyboard) return Why.NO_KEYBOARD;
        if (ask.crossing) return Why.CROSSING;
        if (ask.reducedMotion) return Why.REDUCED_MOTION;
        if (ask.drawerEngaged) return Why.DRAWER;
        if (ask.editorActive) return Why.EDITOR;
        if (ask.roomUnsettled) return Why.NO_ROOM;
        if (!ask.docked) return Why.NOT_DOCKED;
        if (ask.turnedOff) return Why.TURNED_OFF;
        if (ask.displayRoutes) return Why.DISPLAY;
        if (ask.opening == ask.keyboardUp) return Why.ALREADY;
        if (!ask.forMove && ask.home && (ask.opening ? !ask.homePaletteGesture
            : ask.paletteOpen || ask.homeAlwaysOn)) return Why.HOME_GESTURE;
        return Why.NONE;
    }

    /** The motion log's word for {@code why}. */
    @NonNull
    public static String word(@NonNull Why why) {
        return why.name().toLowerCase(java.util.Locale.ROOT);
    }
}
