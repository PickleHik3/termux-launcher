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

    /** The desktop's open windows, for the jump rows; empty without the Terl desktop. */
    @NonNull
    default List<Window> windows() {
        return Collections.emptyList();
    }

    /** Focuses window {@code id}, going to its Workspace. */
    default void focusWindow(long id) { }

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
        public final long id;
        @NonNull public final String title;
        /** The Workspace it is in, counted from 1. */
        public final int workspace;
        /** Whether it is the focused window of the Workspace in front. */
        public final boolean focused;

        public Window(long id, @NonNull String title, int workspace, boolean focused) {
            this.id = id;
            this.title = title;
            this.workspace = workspace;
            this.focused = focused;
        }
    }
}
