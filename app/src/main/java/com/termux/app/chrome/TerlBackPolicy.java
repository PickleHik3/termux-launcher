package com.termux.app.chrome;

import androidx.annotation.NonNull;

import java.util.Set;

/**
 * What Back closes under Terl (#434): one thing per press, the topmost first, and with nothing
 * open, the window in front's own Back (a Linux app or the Display hears it; Home and a terminal
 * do nothing). The order is written in {@code project-docs/reference/launcher/back-order.md};
 * {@link #ORDER} is that list, and {@code TermuxActivity.createOverlayRegistry} registers the
 * surfaces in it. {@code TerlBackOrderSourceTest} keeps the three from drifting.
 */
public final class TerlBackPolicy {

    private TerlBackPolicy() {}

    /** The surfaces over the windows, topmost first. */
    public enum Surface {
        /**
         * The launcher's keyboard: it goes down alone, and the next press reaches what it was
         * typing into ({@link #keyboardTakesBack}). The phone's own keyboard takes Back before the
         * launcher hears it.
         */
        KEYBOARD,
        /** A popup in the layer: a menu card, a status card, the reply composer. */
        POPUP,
        /** A Linux window being carried: Back drops it where it came from. */
        CARRY,
        /**
         * The Terl key's hint card: over everything while it shows. A card raised with {@code ?}
         * after a one-shot chord has no hold to let go, so Back takes it down first.
         */
        HINT_CARD,
        /** The bar's search, typed into. */
        SEARCH,
        /** The Dock editor over edit mode: its sheet or card, then its selection, then the editor. */
        DOCK_EDITOR,
        /** Edit mode: its picker, then its card, then edit mode itself. */
        EDIT_MODE,
        /** The Workspace list. */
        LIST,
        /** The bar's quick reply card. */
        QUICK_REPLY,
        /** A reading's card, a held mark's window menu, the Home hold menu or Home's widget picker. */
        SHEET,
        /** Overview. */
        OVERVIEW,
        /** The drawer sheet. */
        DRAWER_SHEET,
        /** Navigation mode (#433). */
        NAVIGATION_MODE,
        /** A window's full screen: a state of a window. */
        FULL_SCREEN,
        /** The window in front: a Linux app or the Display hears Back; Home and a terminal do nothing. */
        PAGE
    }

    /** Topmost first. */
    public static final Surface[] ORDER = Surface.values();

    /** The surface Back closes among {@code open}, or null when none is open. */
    public static Surface topmost(@NonNull Set<Surface> open) {
        for (Surface surface : ORDER) if (open.contains(surface)) return surface;
        return null;
    }

    /**
     * Whether Back puts the launcher's keyboard down before anything else: under Terl whenever it
     * is up, except on Home with the keyboard always on. With the switch off v1's rule stands
     * (Home's keyboard goes after every layer, {@code PlaceKeyboard.backClosesKeyboard}).
     */
    public static boolean keyboardTakesBack(boolean terlOn, boolean keyboardUp, boolean onHome,
                                            boolean homeAlwaysOn) {
        return terlOn && keyboardUp && !(onHome && homeAlwaysOn);
    }

    /**
     * Whether a Back nothing took is spent anyway: under Terl yes (it does nothing); with the
     * switch off v1's page chain runs as before.
     */
    public static boolean spendsBackWhenNothingOpen(boolean terlOn) {
        return terlOn;
    }
}
