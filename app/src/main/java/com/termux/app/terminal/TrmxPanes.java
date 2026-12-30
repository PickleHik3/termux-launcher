package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.terminal.TerminalSession;

import java.util.Collections;
import java.util.List;

/**
 * The Workspaces, their windows and their panes as the local API speaks of them ({@code launcherctl
 * workspace}, {@code window} and {@code pane}; ADR 0083), in the words the launcher uses (ADR 0054): a
 * Workspace is a numbered screen, a window one phone-sized group of panes in it, a pane one terminal or
 * Linux app. Plain types only, so the terminal package names nothing of the tiling desktop.
 */
public interface TrmxPanes {

    /** No panes: the desktop is not built yet. */
    TrmxPanes NONE = new TrmxPanes() {
        @NonNull @Override public List<Window> windows() { return Collections.emptyList(); }
        @NonNull @Override public List<Workspace> workspaces() { return Collections.emptyList(); }
        @NonNull @Override public String front() { return ""; }
        @Nullable @Override public TerminalSession open(@NonNull PaneRequest request) { return null; }
        @Override public boolean focus(long pane) { return false; }
        @Override public boolean close(long pane) { return false; }
        @NonNull @Override public Sized size(long pane, float share, int columns, int rows) { return Sized.NOT_TILED; }
        @Override public boolean goTo(long workspace) { return false; }
        @Override public boolean rename(long workspace, @Nullable String name) { return false; }
    };

    /** One pane. */
    final class Pane {
        /** Its number, which no other pane has while the launcher keeps its Workspaces. */
        public final long id;
        /** What its title bar calls it. */
        @Nullable public final String name;
        /** Its kind: shell, linux_app, display. */
        @NonNull public final String kind;
        /** It is the focused pane of the place in front. */
        public final boolean current;
        /** It is a Float; a tile is not. */
        public final boolean floating;
        /** It is on screen: in the place in front (or pinned), neither minimised nor a tab behind. */
        public final boolean onScreen;
        /** Its shell, for a terminal whose shell runs; null otherwise. */
        @Nullable public final TerminalSession shell;
        /** Left, top, columns and rows in its window, in cells; null when it stands in no window or none was laid out. */
        @Nullable public final int[] geometry;

        public Pane(long id, @Nullable String name, @NonNull String kind, boolean current, boolean floating,
                    boolean onScreen, @Nullable TerminalSession shell, @Nullable int[] geometry) {
            this.id = id;
            this.name = name;
            this.kind = kind;
            this.current = current;
            this.floating = floating;
            this.onScreen = onScreen;
            this.shell = shell;
            this.geometry = geometry;
        }
    }

    /** One window with its panes, left to right and top to bottom; a Float or a minimised pane is one by itself. */
    final class Window {
        /** The lowest number of its panes. */
        public final long id;
        /** The number of its Workspace as the user sees it; 0 on Home and for the Display place. */
        public final int workspace;
        /** Where it stands: "Workspace 2", "Home page 1", "Display". */
        @NonNull public final String place;
        /** What it is called: the name it was given, else that of {@link #lead}. */
        @Nullable public final String name;
        /** The pane a move into it lands on: the one focused there last. */
        public final long lead;
        /** Its tabs behind another are among them. */
        @NonNull public final List<Pane> panes;

        public Window(int workspace, @NonNull String place, @Nullable String name, long lead, @NonNull List<Pane> panes) {
            this.workspace = workspace;
            this.place = place;
            this.name = name;
            this.lead = lead;
            this.panes = panes;
            long lowest = Long.MAX_VALUE;
            for (Pane pane : panes) lowest = Math.min(lowest, pane.id);
            this.id = lowest;
        }

        /** Whether the focused pane of the place in front is in it. */
        public boolean current() {
            for (Pane pane : panes) if (pane.current) return true;
            return false;
        }

        public boolean floating() {
            for (Pane pane : panes) if (pane.floating) return true;
            return false;
        }
    }

    /** One Workspace that exists; the empty one waiting after the last does not. */
    final class Workspace {
        /** What {@link PaneRequest#workspace}, {@link #goTo} and {@link #rename} take. */
        public final long uid;
        /** Its number as the user sees it. */
        public final int number;
        @Nullable public final String name;
        /** It is in front. */
        public final boolean current;

        public Workspace(long uid, int number, @Nullable String name, boolean current) {
            this.uid = uid;
            this.number = number;
            this.name = name;
            this.current = current;
        }
    }

    /** What became of {@link #size}. */
    enum Sized {
        DONE,
        /** It floats, is minimised, or fills the Display place. */
        NOT_TILED,
        /** No pane beside it, or above and below it, to give or take the room. */
        ALONE
    }

    /** Every window: each Workspace's in order, its Floats after them, then Home's. */
    @NonNull List<Window> windows();

    /** The Workspaces in order. */
    @NonNull List<Workspace> workspaces();

    /** The place in front: "Home page 1", "Workspace 2", "Display", "Assistant". */
    @NonNull String front();

    /** Opens the terminal {@code request} asks for; null, with nothing opened, when none could start. */
    @Nullable TerminalSession open(@NonNull PaneRequest request);

    /** Focuses pane {@code pane}, going to its place; false when there is none. */
    boolean focus(long pane);

    /**
     * Closes shell pane {@code pane} at once and kills its shell (it may have no process yet);
     * true only when the pane has left the stack.
     */
    boolean close(long pane);

    /** Gives {@code pane} a share of the room it splits with its neighbour, or with 0 so many columns, else rows. */
    @NonNull Sized size(long pane, float share, int columns, int rows);

    /** Goes to a Workspace by its uid; false when it is gone. */
    boolean goTo(long workspace);

    /** Names a Workspace by its uid, null to take its name away; false when it is gone. */
    boolean rename(long workspace, @Nullable String name);
}
