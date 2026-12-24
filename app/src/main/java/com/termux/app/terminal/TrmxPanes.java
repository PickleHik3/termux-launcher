package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.terminal.TerminalSession;

import java.util.Collections;
import java.util.List;

/**
 * The stack's panes as the local API's window routes read them: {@code window list},
 * {@code window focus} and {@code window open}'s answer speak of these ids. Plain types only, so
 * the terminal package names nothing of the tiling desktop.
 */
public interface TrmxPanes {

    /** No panes: the desktop is not built yet. */
    TrmxPanes NONE = new TrmxPanes() {
        @NonNull @Override public List<Pane> panes() { return Collections.emptyList(); }
        @Override public boolean focus(long id) { return false; }
        @Override public boolean close(long id) { return false; }
    };

    /** One pane of the stack. */
    final class Pane {
        /** The stack's pane id: what {@code window focus} takes. */
        public final long id;
        /** Where it stands: "Workspace 2", "Home page 1". */
        @NonNull public final String place;
        /** What its strip calls it. */
        @Nullable public final String name;
        /** Its kind: shell, linux_app, display, assistant. */
        @NonNull public final String kind;
        /** It is the focused pane of the place in front. */
        public final boolean current;
        /** It is a Float; a tile is not. */
        public final boolean floating;
        /** It is on screen: in the place in front (or pinned), neither minimised nor a tab behind. */
        public final boolean onScreen;
        /** Its shell, for a terminal whose shell runs; null otherwise. */
        @Nullable public final TerminalSession shell;

        public Pane(long id, @NonNull String place, @Nullable String name, @NonNull String kind,
                      boolean current, boolean floating, boolean onScreen,
                      @Nullable TerminalSession shell) {
            this.id = id;
            this.place = place;
            this.name = name;
            this.kind = kind;
            this.current = current;
            this.floating = floating;
            this.onScreen = onScreen;
            this.shell = shell;
        }
    }

    /** Every pane of the stack, in stack order. */
    @NonNull List<Pane> panes();

    /** Focuses pane {@code id}, going to its place; false when there is none. */
    boolean focus(long id);

    /**
     * Closes shell pane {@code id} at once and kills its shell (it may have no process yet);
     * true only when the pane has left the stack.
     */
    boolean close(long id);
}
