package com.termux.app.terminal;

import androidx.annotation.NonNull;

import java.util.Collections;
import java.util.List;

/**
 * What the palette's place rows ({@link CommandPalettePlaceRows}) ask of the place in front: whether
 * Home is in front, Home's actions, the open windows the jump rows name, and the place's own rows
 * the palette stands clear of. Every method defaults
 * to doing nothing; {@link CommandPaletteTerlHost} carries it with the rest of the palette's host.
 */
public interface CommandPalettePlaceHost {

    /** Whether Home is the place in front: Home's own rows are offered ({@link CommandPalettePlaceRows}). */
    default boolean homeInFront() {
        return false;
    }

    /** Opens a terminal floating over the Home page in view (v1's wall). */
    default void openTerminalHere() { }

    /** Slides v1's wall to the Terminal. */
    default void goToTerminal() { }

    /** Minimises every Home float into its chip (v1's wall). */
    default void minimiseAllFloats() { }

    /** Restores every minimised Home float (v1's wall). */
    default void restoreFloats() { }

    /** Starts adding a widget to the Home page in view. */
    default void addWidget() { }

    /** The open windows, for the jump rows: the desktop's under Terl, the current session's on v1's wall. */
    @NonNull
    default List<Window> windows() {
        return Collections.emptyList();
    }

    /** Focuses window {@code id}, going to its Workspace. */
    default void focusWindow(long id) { }

    /** Pages Home to the float's page and restores it there (v1's wall). */
    default void restoreFloat(long id) { }

    /**
     * The top, in screen px, of the place's own rows standing over the bar and the keyboard (a
     * Workspace's folded window tabs while the keyboard is up); NaN when none shows. The palette
     * ends above it ({@link CommandPaletteBarRoom}). Read on every placement check: no allocation.
     */
    default float rowsOverBarTopOnScreen() {
        return Float.NaN;
    }

    /** One open window as its jump row names it. */
    final class Window {
        /** A Terl window, a v1 window, or a v1 Home float: what the jump row runs. */
        enum Kind { TERL, SESSION, HOME_FLOAT }

        public final long id;
        @NonNull public final String title;
        /** The Workspace it is in, counted from 1; for a v1 window, its place in the row counted from 1. */
        public final int workspace;
        /** Whether it is the focused window of the Workspace in front. */
        public final boolean focused;
        @NonNull final Kind kind;
        /** A v1 window's place in the row for {@code window.select}; a float's zero-based Home page or -1. */
        final int place;

        public Window(long id, @NonNull String title, int workspace, boolean focused) {
            this(Kind.TERL, id, title, workspace, focused, -1);
        }

        private Window(@NonNull Kind kind, long id, @NonNull String title, int workspace,
                       boolean focused, int place) {
            this.kind = kind;
            this.id = id;
            this.title = title;
            this.workspace = workspace;
            this.focused = focused;
            this.place = place;
        }

        /** A v1 window of the current session; {@code place} is its row index for window.select. */
        public static Window ofSession(long id, @NonNull String title, int number, boolean current,
                                       int place) {
            return new Window(Kind.SESSION, id, title, number, current, place);
        }

        /** A v1 Home float; {@code page} is its zero-based Home page or -1 when unknown. */
        public static Window ofHomeFloat(long id, @NonNull String title, int page) {
            return new Window(Kind.HOME_FLOAT, id, title, 0, false, page);
        }
    }
}
