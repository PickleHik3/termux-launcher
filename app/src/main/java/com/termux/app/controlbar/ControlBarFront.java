package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.WindowStateMark;
import com.termux.app.tiling.WindowKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The place in front as the control bar reads it (#424): Home with its pages, or a Workspace with
 * its number, its main window's kind, its windows in order and the focused one. Immutable.
 */
public final class ControlBarFront {

    /** One window of the Workspace in front: what its mark needs. */
    public static final class Window {
        public final long id;
        @NonNull public final WindowKind kind;
        /** The window's name, for its mark's spoken label; null for none. */
        @Nullable public final String name;
        /** Minimised (#425): its mark is dimmed, and a tap on it shows the window again. */
        public final boolean minimised;
        /** Its state (#488): needs attention or finished, worn on its pip. */
        @NonNull public final WindowStateMark state;

        public Window(long id, @NonNull WindowKind kind) {
            this(id, kind, null);
        }

        public Window(long id, @NonNull WindowKind kind, @Nullable String name) {
            this(id, kind, name, false);
        }

        public Window(long id, @NonNull WindowKind kind, @Nullable String name, boolean minimised) {
            this(id, kind, name, minimised, WindowStateMark.NONE);
        }

        public Window(long id, @NonNull WindowKind kind, @Nullable String name, boolean minimised,
                      @NonNull WindowStateMark state) {
            this.id = id;
            this.kind = kind;
            this.name = name;
            this.minimised = minimised;
            this.state = state;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Window)) return false;
            Window that = (Window) other;
            return id == that.id && kind == that.kind && java.util.Objects.equals(name, that.name)
                && minimised == that.minimised && state == that.state;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, kind, name, minimised, state);
        }
    }

    /** A Workspace that exists, as the Workspaces capsule names it: its number and its windows' state. */
    public static final class Workspace {
        public final int number;
        /** The most urgent state any of its windows wears (#488); a number alone shows it. */
        @NonNull public final WindowStateMark state;
        /** The number it is shown with: the Display place standing before it takes none (ADR 0055). */
        public final int shown;

        public Workspace(int number, @NonNull WindowStateMark state) {
            this(number, state, number);
        }

        public Workspace(int number, @NonNull WindowStateMark state, int shown) {
            this.number = number;
            this.state = state;
            this.shown = shown;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Workspace)) return false;
            Workspace that = (Workspace) other;
            return number == that.number && state == that.state && shown == that.shown;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(number, state, shown);
        }
    }

    /**
     * A folded window's tab (#487) while the keyboard is up with Fold into tabs: the bar shows the
     * tabs in its row in place of its parts.
     */
    public static final class FoldTab {
        public final long windowId;
        /** Its window's place in the Workspace, from 1. */
        public final int number;
        @NonNull public final WindowKind kind;
        /** The window's header name; empty for none. */
        @NonNull public final String name;
        @NonNull public final WindowStateMark state;

        public FoldTab(long windowId, int number, @NonNull WindowKind kind, @Nullable String name,
                       @NonNull WindowStateMark state) {
            this.windowId = windowId;
            this.number = number;
            this.kind = kind;
            this.name = name == null ? "" : name;
            this.state = state;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof FoldTab)) return false;
            FoldTab that = (FoldTab) other;
            return windowId == that.windowId && number == that.number && kind == that.kind
                && name.equals(that.name) && state == that.state;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(windowId, number, kind, name, state);
        }
    }

    final boolean home;
    final int homePageCount;
    final int homePage;
    final int workspaceNumber;
    @Nullable final WindowKind mainKind;
    @NonNull final List<Window> windows;
    final long focusedId;
    /** The Workspace's own name; null on Home or while it has none. */
    @Nullable final String workspaceName;
    /** The Workspace's bays as its miniatures draw them (ADR 0048); empty on Home or unknown. */
    @NonNull final List<com.termux.app.tiling.Bays.Shape> bays;
    /** The AI page is on: it stands left of Home 1 (ADR 0043). Home only. */
    final boolean aiPage;
    /** The AI page is the page in front. Home only, and only while {@link #aiPage}. */
    final boolean aiFront;
    /** Every Workspace that exists, the one in front included, in number order; empty on Home. */
    @NonNull final List<Workspace> workspaces;
    /** The folded windows' tabs while the keyboard is up (#487); empty otherwise and on Home. */
    @NonNull final List<FoldTab> foldTabs;
    /** The Display place's level (ADR 0055), 0 for none or on Home: the bar names the others by it. */
    final int displayLevel;

    private ControlBarFront(boolean home, int homePageCount, int homePage, int workspaceNumber,
                            @Nullable WindowKind mainKind, @NonNull List<Window> windows, long focusedId) {
        this(home, homePageCount, homePage, workspaceNumber, mainKind, windows, focusedId, null);
    }

    private ControlBarFront(boolean home, int homePageCount, int homePage, int workspaceNumber,
                            @Nullable WindowKind mainKind, @NonNull List<Window> windows, long focusedId,
                            @Nullable String workspaceName) {
        this(home, homePageCount, homePage, workspaceNumber, mainKind, windows, focusedId, workspaceName,
            Collections.<com.termux.app.tiling.Bays.Shape>emptyList());
    }

    private ControlBarFront(boolean home, int homePageCount, int homePage, int workspaceNumber,
                            @Nullable WindowKind mainKind, @NonNull List<Window> windows, long focusedId,
                            @Nullable String workspaceName, @NonNull List<com.termux.app.tiling.Bays.Shape> bays) {
        this(home, homePageCount, homePage, workspaceNumber, mainKind, windows, focusedId, workspaceName, bays,
            false, false);
    }

    private ControlBarFront(boolean home, int homePageCount, int homePage, int workspaceNumber,
                            @Nullable WindowKind mainKind, @NonNull List<Window> windows, long focusedId,
                            @Nullable String workspaceName, @NonNull List<com.termux.app.tiling.Bays.Shape> bays,
                            boolean aiPage, boolean aiFront) {
        this(home, homePageCount, homePage, workspaceNumber, mainKind, windows, focusedId, workspaceName, bays,
            aiPage, aiFront, Collections.<Workspace>emptyList(), Collections.<FoldTab>emptyList());
    }

    private ControlBarFront(boolean home, int homePageCount, int homePage, int workspaceNumber,
                            @Nullable WindowKind mainKind, @NonNull List<Window> windows, long focusedId,
                            @Nullable String workspaceName, @NonNull List<com.termux.app.tiling.Bays.Shape> bays,
                            boolean aiPage, boolean aiFront, @NonNull List<Workspace> workspaces,
                            @NonNull List<FoldTab> foldTabs) {
        this(home, homePageCount, homePage, workspaceNumber, mainKind, windows, focusedId, workspaceName, bays,
            aiPage, aiFront, workspaces, foldTabs, 0);
    }

    private ControlBarFront(boolean home, int homePageCount, int homePage, int workspaceNumber,
                            @Nullable WindowKind mainKind, @NonNull List<Window> windows, long focusedId,
                            @Nullable String workspaceName, @NonNull List<com.termux.app.tiling.Bays.Shape> bays,
                            boolean aiPage, boolean aiFront, @NonNull List<Workspace> workspaces,
                            @NonNull List<FoldTab> foldTabs, int displayLevel) {
        this.displayLevel = home ? 0 : Math.max(0, displayLevel);
        this.workspaces = home ? Collections.<Workspace>emptyList()
            : Collections.unmodifiableList(new ArrayList<>(workspaces));
        this.foldTabs = home ? Collections.<FoldTab>emptyList()
            : Collections.unmodifiableList(new ArrayList<>(foldTabs));
        this.aiPage = home && aiPage;
        this.aiFront = this.aiPage && aiFront;
        this.bays = Collections.unmodifiableList(new ArrayList<>(bays));
        this.workspaceName = workspaceName == null || workspaceName.trim().isEmpty() ? null : workspaceName.trim();
        this.home = home;
        this.homePageCount = homePageCount;
        this.homePage = homePage;
        this.workspaceNumber = workspaceNumber;
        this.mainKind = mainKind;
        this.windows = windows;
        this.focusedId = focusedId;
    }

    /** Home, showing page {@code page} (from 0) of {@code pageCount}. */
    @NonNull
    public static ControlBarFront home(int pageCount, int page) {
        return home(pageCount, page, false, false);
    }

    /**
     * Home, showing page {@code page} (from 0) of {@code pageCount}, with the AI page left of
     * Home 1 while {@code aiPage} (ADR 0043), in front when {@code aiFront}.
     */
    @NonNull
    public static ControlBarFront home(int pageCount, int page, boolean aiPage, boolean aiFront) {
        return new ControlBarFront(true, pageCount, page, 0, null, Collections.emptyList(), -1, null,
            Collections.<com.termux.app.tiling.Bays.Shape>emptyList(), aiPage, aiFront);
    }

    /**
     * Workspace {@code number}: {@code mainKind} the kind of the window whose icon stands for it
     * (null when empty), {@code windows} in the order they stand, {@code focusedId} the focused one.
     */
    @NonNull
    public static ControlBarFront workspace(int number, @Nullable WindowKind mainKind,
                                            @NonNull List<Window> windows, long focusedId) {
        return new ControlBarFront(false, 0, 0, number, mainKind,
            Collections.unmodifiableList(new ArrayList<>(windows)), focusedId);
    }

    /** This Workspace front with its own name {@code name} (blank or null: none); Home keeps none. */
    @NonNull
    public ControlBarFront named(@Nullable String name) {
        if (home) return this;
        return new ControlBarFront(false, homePageCount, homePage, workspaceNumber, mainKind, windows,
            focusedId, name, bays, false, false, workspaces, foldTabs, displayLevel);
    }

    /** This Workspace front with its bays' shapes ({@link com.termux.app.tiling.Bays#shapes}); Home keeps none. */
    @NonNull
    public ControlBarFront withBays(@NonNull List<com.termux.app.tiling.Bays.Shape> shapes) {
        if (home) return this;
        return new ControlBarFront(false, homePageCount, homePage, workspaceNumber, mainKind, windows,
            focusedId, workspaceName, shapes, false, false, workspaces, foldTabs, displayLevel);
    }

    /**
     * This Workspace front with every Workspace that exists ({@code all}, in number order, the one
     * in front included), for the Workspaces capsule; Home keeps none.
     */
    @NonNull
    public ControlBarFront withWorkspaces(@NonNull List<Workspace> all) {
        if (home) return this;
        return new ControlBarFront(false, homePageCount, homePage, workspaceNumber, mainKind, windows,
            focusedId, workspaceName, bays, false, false, all, foldTabs, displayLevel);
    }

    /** This Workspace front with its folded windows' tabs (#487); Home keeps none. */
    @NonNull
    public ControlBarFront withFoldTabs(@NonNull List<FoldTab> tabs) {
        if (home) return this;
        return new ControlBarFront(false, homePageCount, homePage, workspaceNumber, mainKind, windows,
            focusedId, workspaceName, bays, false, false, workspaces, tabs, displayLevel);
    }

    /** This Workspace front told where the Display place stands ({@code level}, 0 for none); Home keeps none. */
    @NonNull
    public ControlBarFront withDisplayLevel(int level) {
        if (home) return this;
        return new ControlBarFront(false, homePageCount, homePage, workspaceNumber, mainKind, windows,
            focusedId, workspaceName, bays, false, false, workspaces, foldTabs, level);
    }
}
