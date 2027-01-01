package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.WindowStateMark;
import com.termux.app.tiling.PaneKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The place in front as the control bar reads it (#424): Home with its pages, or a Workspace with
 * its number, its main pane's kind, its panes in order and the focused one. Immutable.
 */
public final class ControlBarFront {

    /** One pane of the Workspace in front: what its mark needs. */
    public static final class Pane {
        public final long id;
        @NonNull public final PaneKind kind;
        /** The pane's name, for its mark's spoken label; null for none. */
        @Nullable public final String name;
        /** Minimised (#425): its mark is dimmed, and a tap on it shows the pane again. */
        public final boolean minimised;
        /** Its state (#488): needs attention or finished, worn on its pip. */
        @NonNull public final WindowStateMark state;

        public Pane(long id, @NonNull PaneKind kind) {
            this(id, kind, null);
        }

        public Pane(long id, @NonNull PaneKind kind, @Nullable String name) {
            this(id, kind, name, false);
        }

        public Pane(long id, @NonNull PaneKind kind, @Nullable String name, boolean minimised) {
            this(id, kind, name, minimised, WindowStateMark.NONE);
        }

        public Pane(long id, @NonNull PaneKind kind, @Nullable String name, boolean minimised,
                      @NonNull WindowStateMark state) {
            this.id = id;
            this.kind = kind;
            this.name = name;
            this.minimised = minimised;
            this.state = state;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Pane)) return false;
            Pane that = (Pane) other;
            return id == that.id && kind == that.kind && java.util.Objects.equals(name, that.name)
                && minimised == that.minimised && state == that.state;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, kind, name, minimised, state);
        }
    }

    /** A Workspace that exists, as the Workspaces capsule names it: its number and its panes' state. */
    public static final class Workspace {
        public final int number;
        /** The most urgent state any of its panes wears (#488); a number alone shows it. */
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
     * A pane's tab (#487) while Fold panes into tabs folds the Workspace: the bar shows every
     * pane's tab as a capsule above it, the focused pane's lit.
     */
    public static final class FoldTab {
        public final long paneId;
        /** Its pane's place in the Workspace, from 1. */
        public final int number;
        @NonNull public final PaneKind kind;
        /** The pane's header name; empty for none. */
        @NonNull public final String name;
        @NonNull public final WindowStateMark state;
        /** The focused pane's tab: the pane shown, its capsule lit. */
        public final boolean focused;

        public FoldTab(long paneId, int number, @NonNull PaneKind kind, @Nullable String name,
                       @NonNull WindowStateMark state) {
            this(paneId, number, kind, name, state, false);
        }

        public FoldTab(long paneId, int number, @NonNull PaneKind kind, @Nullable String name,
                       @NonNull WindowStateMark state, boolean focused) {
            this.paneId = paneId;
            this.number = number;
            this.kind = kind;
            this.name = name == null ? "" : name;
            this.state = state;
            this.focused = focused;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof FoldTab)) return false;
            FoldTab that = (FoldTab) other;
            return paneId == that.paneId && number == that.number && kind == that.kind
                && name.equals(that.name) && state == that.state && focused == that.focused;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(paneId, number, kind, name, state, focused);
        }
    }

    final boolean home;
    final int homePageCount;
    final int homePage;
    final int workspaceNumber;
    @Nullable final PaneKind mainKind;
    @NonNull final List<Pane> panes;
    final long focusedId;
    /** The Workspace's own name; null on Home or while it has none. */
    @Nullable final String workspaceName;
    /** The Workspace's windows as its miniatures draw them (ADR 0048); empty on Home or unknown. */
    @NonNull final List<com.termux.app.tiling.Windows.Shape> windows;
    /** The AI page is on: it stands left of Home 1 (ADR 0043) and beside every Workspace. */
    final boolean aiPage;
    /** The AI page is the page in front, on Home's row; only while {@link #aiPage}. */
    final boolean aiFront;
    /** Every Workspace that exists, the one in front included, in number order; empty on Home. */
    @NonNull final List<Workspace> workspaces;
    /** The folded panes' tabs while the keyboard is up (#487); empty otherwise and on Home. */
    @NonNull final List<FoldTab> foldTabs;
    /** The Display place's level (ADR 0055), 0 for none or on Home: the bar names the others by it. */
    final int displayLevel;

    private ControlBarFront(boolean home, int homePageCount, int homePage, int workspaceNumber,
                            @Nullable PaneKind mainKind, @NonNull List<Pane> panes, long focusedId) {
        this(home, homePageCount, homePage, workspaceNumber, mainKind, panes, focusedId, null);
    }

    private ControlBarFront(boolean home, int homePageCount, int homePage, int workspaceNumber,
                            @Nullable PaneKind mainKind, @NonNull List<Pane> panes, long focusedId,
                            @Nullable String workspaceName) {
        this(home, homePageCount, homePage, workspaceNumber, mainKind, panes, focusedId, workspaceName,
            Collections.<com.termux.app.tiling.Windows.Shape>emptyList());
    }

    private ControlBarFront(boolean home, int homePageCount, int homePage, int workspaceNumber,
                            @Nullable PaneKind mainKind, @NonNull List<Pane> panes, long focusedId,
                            @Nullable String workspaceName, @NonNull List<com.termux.app.tiling.Windows.Shape> windows) {
        this(home, homePageCount, homePage, workspaceNumber, mainKind, panes, focusedId, workspaceName, windows,
            false, false);
    }

    private ControlBarFront(boolean home, int homePageCount, int homePage, int workspaceNumber,
                            @Nullable PaneKind mainKind, @NonNull List<Pane> panes, long focusedId,
                            @Nullable String workspaceName, @NonNull List<com.termux.app.tiling.Windows.Shape> windows,
                            boolean aiPage, boolean aiFront) {
        this(home, homePageCount, homePage, workspaceNumber, mainKind, panes, focusedId, workspaceName, windows,
            aiPage, aiFront, Collections.<Workspace>emptyList(), Collections.<FoldTab>emptyList());
    }

    private ControlBarFront(boolean home, int homePageCount, int homePage, int workspaceNumber,
                            @Nullable PaneKind mainKind, @NonNull List<Pane> panes, long focusedId,
                            @Nullable String workspaceName, @NonNull List<com.termux.app.tiling.Windows.Shape> windows,
                            boolean aiPage, boolean aiFront, @NonNull List<Workspace> workspaces,
                            @NonNull List<FoldTab> foldTabs) {
        this(home, homePageCount, homePage, workspaceNumber, mainKind, panes, focusedId, workspaceName, windows,
            aiPage, aiFront, workspaces, foldTabs, 0);
    }

    private ControlBarFront(boolean home, int homePageCount, int homePage, int workspaceNumber,
                            @Nullable PaneKind mainKind, @NonNull List<Pane> panes, long focusedId,
                            @Nullable String workspaceName, @NonNull List<com.termux.app.tiling.Windows.Shape> windows,
                            boolean aiPage, boolean aiFront, @NonNull List<Workspace> workspaces,
                            @NonNull List<FoldTab> foldTabs, int displayLevel) {
        this.displayLevel = home ? 0 : Math.max(0, displayLevel);
        this.workspaces = home ? Collections.<Workspace>emptyList()
            : Collections.unmodifiableList(new ArrayList<>(workspaces));
        this.foldTabs = home ? Collections.<FoldTab>emptyList()
            : Collections.unmodifiableList(new ArrayList<>(foldTabs));
        this.aiPage = aiPage;
        this.aiFront = home && aiPage && aiFront;
        this.windows = Collections.unmodifiableList(new ArrayList<>(windows));
        this.workspaceName = workspaceName == null || workspaceName.trim().isEmpty() ? null : workspaceName.trim();
        this.home = home;
        this.homePageCount = homePageCount;
        this.homePage = homePage;
        this.workspaceNumber = workspaceNumber;
        this.mainKind = mainKind;
        this.panes = panes;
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
            Collections.<com.termux.app.tiling.Windows.Shape>emptyList(), aiPage, aiFront);
    }

    /**
     * Workspace {@code number}: {@code mainKind} the kind of the pane whose icon stands for it
     * (null when empty), {@code panes} in the order they stand, {@code focusedId} the focused one.
     */
    @NonNull
    public static ControlBarFront workspace(int number, @Nullable PaneKind mainKind,
                                            @NonNull List<Pane> panes, long focusedId) {
        return new ControlBarFront(false, 0, 0, number, mainKind,
            Collections.unmodifiableList(new ArrayList<>(panes)), focusedId);
    }

    /** This Workspace front with its own name {@code name} (blank or null: none); Home keeps none. */
    @NonNull
    public ControlBarFront named(@Nullable String name) {
        if (home) return this;
        return new ControlBarFront(false, homePageCount, homePage, workspaceNumber, mainKind, panes,
            focusedId, name, windows, aiPage, false, workspaces, foldTabs, displayLevel);
    }

    /** This Workspace front with its windows' shapes ({@link com.termux.app.tiling.Windows#shapes}); Home keeps none. */
    @NonNull
    public ControlBarFront withWindows(@NonNull List<com.termux.app.tiling.Windows.Shape> shapes) {
        if (home) return this;
        return new ControlBarFront(false, homePageCount, homePage, workspaceNumber, mainKind, panes,
            focusedId, workspaceName, shapes, aiPage, false, workspaces, foldTabs, displayLevel);
    }

    /**
     * This Workspace front with every Workspace that exists ({@code all}, in number order, the one
     * in front included), for the Workspaces capsule; Home keeps none.
     */
    @NonNull
    public ControlBarFront withWorkspaces(@NonNull List<Workspace> all) {
        if (home) return this;
        return new ControlBarFront(false, homePageCount, homePage, workspaceNumber, mainKind, panes,
            focusedId, workspaceName, windows, aiPage, false, all, foldTabs, displayLevel);
    }

    /** This Workspace front with its folded panes' tabs (#487); Home keeps none. */
    @NonNull
    public ControlBarFront withFoldTabs(@NonNull List<FoldTab> tabs) {
        if (home) return this;
        return new ControlBarFront(false, homePageCount, homePage, workspaceNumber, mainKind, panes,
            focusedId, workspaceName, windows, aiPage, false, workspaces, tabs, displayLevel);
    }

    /** This Workspace front with the AI page beside it while {@code on}; Home is told by {@link #home}. */
    @NonNull
    public ControlBarFront withAiPage(boolean on) {
        if (home) return this;
        return new ControlBarFront(false, homePageCount, homePage, workspaceNumber, mainKind, panes,
            focusedId, workspaceName, windows, on, false, workspaces, foldTabs, displayLevel);
    }

    /** This Workspace front told where the Display place stands ({@code level}, 0 for none); Home keeps none. */
    @NonNull
    public ControlBarFront withDisplayLevel(int level) {
        if (home) return this;
        return new ControlBarFront(false, homePageCount, homePage, workspaceNumber, mainKind, panes,
            focusedId, workspaceName, windows, aiPage, false, workspaces, foldTabs, level);
    }
}
