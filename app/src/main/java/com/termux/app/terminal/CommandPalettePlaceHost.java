package com.termux.app.terminal;

import androidx.annotation.NonNull;

import java.util.Collections;
import java.util.List;

/**
 * What the palette's place rows ({@link CommandPalettePlaceRows}) ask of the place in front: whether
 * Home is in front, Home's actions, the open windows the jump rows name, and the place's own rows
 * the palette stands clear of. Every method defaults
 * to doing nothing; {@link CommandPaletteTrmxHost} carries it with the rest of the palette's host.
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

    /** Starts adding a widget to the Home page in view. */
    default void addWidget() { }

    /** The open windows, for the jump rows: the desktop's under Trmx, the current session's on v1's wall. */
    @NonNull
    default List<Window> windows() {
        return Collections.emptyList();
    }

    /** Focuses window {@code id}, going to its Workspace. */
    default void focusWindow(long id) { }

    /** One open window as its jump row names it. */
    final class Window {
        /** A Trmx window, or a v1 window: what the jump row runs. */
        enum Kind { TRMX, SESSION }

        public final long id;
        @NonNull public final String title;
        /** The Workspace it is in, counted from 1; for a v1 window, its place in the row counted from 1. */
        public final int workspace;
        /** Whether it is the focused window of the Workspace in front. */
        public final boolean focused;
        @NonNull final Kind kind;
        /** A v1 window's place in the row for {@code window.select}; unused (-1) for a Trmx window. */
        final int place;

        public Window(long id, @NonNull String title, int workspace, boolean focused) {
            this(Kind.TRMX, id, title, workspace, focused, -1);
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
    }
}
