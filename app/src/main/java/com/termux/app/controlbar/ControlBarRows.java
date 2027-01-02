package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.ControlBarToolOrder;
import com.termux.app.page.PaneKind;
import com.termux.app.page.WindowStateMark;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * What the control bar holds for the place in front (#424): the place
 * badge (Home, or the Workspace's number and its main window's icon), a mark per window with the
 * focused one lit (on Home a dot per Home page, the one in front lit), and the tools for what is
 * in front, which the Dock layout's blocks place on its grid. Pure; the view only draws the answer and builds it again only when the answer changes.
 */
public final class ControlBarRows {

    /** Navigation mode and search: the end of the bottom row in every place. */
    public static final List<ControlBarTool> TRAILING = Collections.unmodifiableList(
        Arrays.asList(ControlBarTool.NAVIGATION, ControlBarTool.SEARCH));

    private static final List<ControlBarTool> HOME_TOOLS =
        Collections.singletonList(ControlBarTool.PINNED_APPS);
    private static final List<ControlBarTool> HOME_TOOLS_WITH_DRAWER = Collections.unmodifiableList(
        Arrays.asList(ControlBarTool.DRAWER, ControlBarTool.PINNED_APPS));
    /**
     * A Workspace's tools: New window, and Mouse mode
     * while a Linux window has focus. The keyboard has its own pill, the pane its pill and menu.
     */
    private static final List<ControlBarTool> TERMINAL_TOOLS =
        Collections.singletonList(ControlBarTool.NEW_TERMINAL);
    private static final List<ControlBarTool> LINUX_APP_TOOLS = Collections.unmodifiableList(
        Arrays.asList(ControlBarTool.NEW_TERMINAL, ControlBarTool.MOUSE_MODE));

    /** The tools each place has stored (#452); a null part is that place's own list. */
    public static final class StoredTools {
        @Nullable public final String home;
        @Nullable public final String terminal;
        @Nullable public final String linux;

        public StoredTools(@Nullable String home, @Nullable String terminal, @Nullable String linux) {
            this.home = home;
            this.terminal = terminal;
            this.linux = linux;
        }
    }

    /** One part of the bar, as a rail column or a Workspace's capsule places it. */
    public enum Zone {
        /** The place badge: Home, or the Workspace's number and its main pane's icon. */
        PLACE,
        /** A mark per window, a Workspace's window (a dot per Home page on Home). */
        MARKS,
        /** The tools for what is in front ({@link #tools}); on Home the pinned apps. */
        TOOLS,
        /** Navigation mode. */
        NAVIGATION,
        /** Search. */
        SEARCH
    }

    /** The Assistant mark's {@link Mark#target}: the AI page, left of Home 1 (ADR 0043). */
    public static final long ASSISTANT = -2L;

    /**
     * One mark of the top row. On a Workspace with windows a mark stands for a window: it
     * goes to the pane focused there last, and draws the window's own split
     * with that pane lit (the developer, 2026-12-12: the panes are on the screen, no mark each).
     */
    public static final class Mark {
        /**
         * The pane a tap focuses: the focused one in the window in front, else the window's lead
         * (focused there last); the Home page's index on Home, or {@link #ASSISTANT}.
         */
        public final long target;
        /** The kind of {@link #target}'s pane, whose glyph a window of one pane wears; null for a Home page's dot. */
        @Nullable public final PaneKind kind;
        /** The window holding the focused pane, or the Home page in front. */
        public final boolean lit;
        /** The name of {@link #target}'s pane, for the spoken label; null for a dot or a pane with none. */
        @Nullable public final String name;
        /** A minimised pane's mark, drawn dimmed (#425); only on a Workspace without windows. */
        public final boolean dim;
        /** The window's own split, which the mark draws; null for a dot, a window of one pane, or a front without windows. */
        @Nullable public final TileMiniature picture;
        /** {@link #target}'s tile in {@link #picture}, drawn filled; -1 with no picture. */
        public final int tile;
        /** The window's place among the Workspace's windows; -1 for a dot or a front without windows. */
        public final int window;
        /** The pane's state (#488), drawn on its pip's top right; none for a Home page's dot. */
        @NonNull public final WindowStateMark state;
        /**
         * What the mark's tab reads beside its picture: the name the user gave the window, else its
         * number among the Workspace's windows ("1", "2", …), with a lone Linux app's name after it
         * ("1:herdr", {@link #windowLabel}); null for a Home page's dot.
         */
        @Nullable public final String label;

        Mark(long target, @Nullable PaneKind kind, boolean lit, @Nullable String name) {
            this(target, kind, lit, name, false);
        }

        Mark(long target, @Nullable PaneKind kind, boolean lit, @Nullable String name, boolean dim) {
            this(target, kind, lit, name, dim, -1);
        }

        Mark(long target, @Nullable PaneKind kind, boolean lit, @Nullable String name, boolean dim, int tile) {
            this(target, kind, lit, name, dim, tile, WindowStateMark.NONE);
        }

        Mark(long target, @Nullable PaneKind kind, boolean lit, @Nullable String name, boolean dim, int tile,
             @NonNull WindowStateMark state) {
            this(target, kind, lit, name, dim, null, tile, state, -1);
        }

        Mark(long target, @Nullable PaneKind kind, boolean lit, @Nullable String name, boolean dim,
             @Nullable TileMiniature picture, int tile, @NonNull WindowStateMark state, int window) {
            this(target, kind, lit, name, dim, picture, tile, state, window, null);
        }

        Mark(long target, @Nullable PaneKind kind, boolean lit, @Nullable String name, boolean dim,
             @Nullable TileMiniature picture, int tile, @NonNull WindowStateMark state, int window,
             @Nullable String label) {
            this.label = label;
            this.window = window;
            this.picture = picture;
            this.target = target;
            this.kind = kind;
            this.lit = lit;
            this.name = name;
            this.dim = dim;
            this.tile = tile;
            this.state = state;
        }

        /** Home's mark for the AI page: the Assistant's cursor before the page numbers. */
        public boolean isAssistant() {
            return kind == null && target == ASSISTANT;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Mark)) return false;
            Mark that = (Mark) other;
            return target == that.target && kind == that.kind && lit == that.lit
                && Objects.equals(name, that.name) && dim == that.dim && tile == that.tile
                && state == that.state && Objects.equals(picture, that.picture) && window == that.window
                && Objects.equals(label, that.label);
        }

        @Override
        public int hashCode() {
            return Objects.hash(target, kind, lit, name, dim, tile, state, picture);
        }
    }

    /** Whether Home is in front. */
    public final boolean home;
    /** The Workspace's number; 0 on Home. */
    public final int workspaceNumber;
    /** The kind of the Workspace's main pane, whose icon the badge wears; null on Home or empty. */
    @Nullable public final PaneKind badgeKind;
    /**
     * The Workspace's own name, which its badge reads beside its number in two rows; null on Home
     * (whose badge reads "Home") or while the Workspace has none (its number and icon say it).
     */
    @Nullable public final String placeName;
    @NonNull public final List<Mark> marks;
    /** Every Workspace that exists, the one in front included, in number order; empty on Home. */
    @NonNull public final List<ControlBarFront.Workspace> workspaces;
    /** The first pane whose pip shows ({@link WorkspaceCapsule#firstPip}); 0 on Home. */
    public final int pipFirst;
    /** How many pips show (at most {@link WorkspaceCapsule#MOST_PIPS}); every mark on Home. */
    public final int pipCount;
    /** The panes the "+n" counts; 0 for none. */
    public final int hiddenPips;
    /** The most urgent state among the panes the "+n" counts (#488). */
    @NonNull public final WindowStateMark hiddenState;
    /** The folded panes' tabs (#487); empty while nothing is folded and on Home. */
    @NonNull public final List<ControlBarFront.FoldTab> foldTabs;
    /** The Display place's level (ADR 0055), 0 for none or on Home. */
    public final int displayLevel;
    /** A Workspace with the AI page beside it: its icon stands before the windows' marks. Home has a mark for it. */
    public final boolean assistantFirst;
    /** The tools for what is in front, before {@link #trailing}. */
    @NonNull public final List<ControlBarTool> tools;
    /** {@link #TRAILING}. */
    @NonNull public final List<ControlBarTool> trailing = TRAILING;

    private ControlBarRows(boolean home, int workspaceNumber, @Nullable PaneKind badgeKind,
                           @NonNull List<Mark> marks, @NonNull List<ControlBarTool> tools) {
        this(home, workspaceNumber, badgeKind, null, marks, tools);
    }

    private ControlBarRows(boolean home, int workspaceNumber, @Nullable PaneKind badgeKind,
                           @Nullable String placeName, @NonNull List<Mark> marks,
                           @NonNull List<ControlBarTool> tools) {
        this(home, workspaceNumber, badgeKind, placeName, marks, tools,
            Collections.<ControlBarFront.Workspace>emptyList(), Collections.<ControlBarFront.FoldTab>emptyList());
    }

    private ControlBarRows(boolean home, int workspaceNumber, @Nullable PaneKind badgeKind,
                           @Nullable String placeName, @NonNull List<Mark> marks,
                           @NonNull List<ControlBarTool> tools, @NonNull List<ControlBarFront.Workspace> workspaces,
                           @NonNull List<ControlBarFront.FoldTab> foldTabs) {
        this(home, workspaceNumber, badgeKind, placeName, marks, tools, workspaces, foldTabs, 0, false);
    }

    private ControlBarRows(boolean home, int workspaceNumber, @Nullable PaneKind badgeKind,
                           @Nullable String placeName, @NonNull List<Mark> marks,
                           @NonNull List<ControlBarTool> tools, @NonNull List<ControlBarFront.Workspace> workspaces,
                           @NonNull List<ControlBarFront.FoldTab> foldTabs, int displayLevel,
                           boolean assistantFirst) {
        this.assistantFirst = !home && assistantFirst;
        this.displayLevel = home ? 0 : Math.max(0, displayLevel);
        this.workspaces = workspaces;
        this.foldTabs = foldTabs;
        if (home) {
            pipFirst = 0;
            pipCount = marks.size();
            hiddenPips = 0;
            hiddenState = WindowStateMark.NONE;
        } else {
            int lit = -1;
            for (int i = 0; i < marks.size(); i++) if (marks.get(i).lit) lit = i;
            pipFirst = WorkspaceCapsule.firstPip(marks.size(), lit);
            pipCount = WorkspaceCapsule.shownPips(marks.size());
            hiddenPips = WorkspaceCapsule.hiddenPips(marks.size());
            WindowStateMark hidden = WindowStateMark.NONE;
            for (int i = 0; i < marks.size(); i++) {
                if (i >= pipFirst && i < pipFirst + pipCount) continue;
                hidden = WindowStateMark.fold(hidden, marks.get(i).state);
            }
            hiddenState = hidden;
        }
        this.placeName = placeName;
        this.home = home;
        this.workspaceNumber = workspaceNumber;
        this.badgeKind = badgeKind;
        this.marks = Collections.unmodifiableList(marks);
        this.tools = tools;
    }

    /**
     * These rows with {@code tool} first among the tools (added when absent): a full-screen
     * pane's menu stays in reach even in a form whose row drops the tools that do not fit, as
     * one row with the keyboard up does (round 4: no way out of full screen but Overview).
     */
    @NonNull
    public ControlBarRows withToolFirst(@NonNull ControlBarTool tool) {
        if (home || (!tools.isEmpty() && tools.get(0) == tool)) return this;
        List<ControlBarTool> first = new ArrayList<>(tools.size() + 1);
        first.add(tool);
        for (ControlBarTool other : tools) if (other != tool) first.add(other);
        return new ControlBarRows(home, workspaceNumber, badgeKind, placeName, marks,
            Collections.unmodifiableList(first), workspaces, foldTabs, displayLevel, assistantFirst);
    }

    /** These rows with {@code tool} as the only tool: a Workspace's tools row given over to the apps. */
    @NonNull
    public ControlBarRows withToolsOnly(@NonNull ControlBarTool tool) {
        return new ControlBarRows(home, workspaceNumber, badgeKind, placeName, marks,
            Collections.singletonList(tool), workspaces, foldTabs, displayLevel, assistantFirst);
    }

    @NonNull
    public static ControlBarRows of(@NonNull ControlBarFront front) {
        return of(front, false);
    }

    /**
     * {@link #of(ControlBarFront)} with Home's row holding the Drawer item first when
     * {@code drawerTool} (an optional item).
     */
    @NonNull
    public static ControlBarRows of(@NonNull ControlBarFront front, boolean drawerTool) {
        return of(front, drawerTool, null);
    }

    /**
     * {@link #of(ControlBarFront, boolean)} with the tools each place holds as the user stored them
     * ({@link ControlBarToolOrder}); {@code stored} null leaves the bar's own lists.
     */
    @NonNull
    public static ControlBarRows of(@NonNull ControlBarFront front, boolean drawerTool,
                                    @Nullable StoredTools stored) {
        if (front.home) {
            int count = Math.max(1, front.homePageCount);
            int page = Math.max(0, Math.min(count - 1, front.homePage));
            List<Mark> dots = new ArrayList<>(count + 1);
            // The AI page stands left of Home 1 while it is on (ADR 0043), lit when in front.
            if (front.aiPage) dots.add(new Mark(ASSISTANT, null, front.aiFront, null));
            for (int i = 0; i < count; i++) dots.add(new Mark(i, null, !front.aiFront && i == page, null));
            List<ControlBarTool> tools = stored == null
                ? (drawerTool ? HOME_TOOLS_WITH_DRAWER : HOME_TOOLS)
                : ControlBarToolOrder.resolve(ControlBarToolOrder.Place.HOME, stored.home, drawerTool);
            return new ControlBarRows(true, 0, null, dots, tools);
        }
        List<Mark> marks = new ArrayList<>(front.panes.size());
        PaneKind focusedKind = null;
        for (ControlBarFront.Pane pane : front.panes) if (pane.id == front.focusedId) focusedKind = pane.kind;
        if (front.windows.isEmpty()) {
            // A Workspace without windows keeps a mark per pane, numbered in their order.
            for (ControlBarFront.Pane pane : front.panes) {
                marks.add(new Mark(pane.id, pane.kind, pane.id == front.focusedId, pane.name, pane.minimised,
                    null, -1, pane.state, -1, windowLabel(marks.size(), null, pane)));
            }
        } else {
            // A mark per window, left to right (the developer, 2026-12-12): each
            // draws its own split with its pane in front lit. Panes get no mark of their own, and
            // a pane outside the windows (minimised, floating) none here: Overview and the Switcher
            // reach those.
            java.util.Map<Long, ControlBarFront.Pane> byId = new java.util.HashMap<>();
            for (ControlBarFront.Pane pane : front.panes) byId.put(pane.id, pane);
            for (int b = 0; b < front.windows.size(); b++) {
                com.termux.app.tiling.Windows.Shape shape = front.windows.get(b);
                boolean lit = shape.holds(front.focusedId);
                long target = lit ? front.focusedId : shape.lead;
                ControlBarFront.Pane pane = byId.get(target);
                if (pane == null) {
                    for (long id : shape.ids) if (pane == null) pane = byId.get(id);
                    if (pane == null) continue;
                    target = pane.id;
                }
                WindowStateMark state = WindowStateMark.NONE;
                for (long id : shape.ids) {
                    ControlBarFront.Pane member = byId.get(id);
                    if (member != null) state = WindowStateMark.fold(state, member.state);
                }
                TileMiniature picture = TileMiniature.of(java.util.Collections.singletonList(shape));
                if (picture.alone()) picture = null;
                // The window's own name when the user gave it one, else its pane's (for the spoken label).
                marks.add(new Mark(target, pane.kind, lit, shape.name != null ? shape.name : pane.name, false,
                    picture, picture == null ? -1 : picture.tileOf(target), state, b,
                    windowLabel(b, shape.name, picture == null ? pane : null)));
            }
        }
        // With no pane focused the first one's tools stand, as focus falls there.
        if (focusedKind == null && !front.panes.isEmpty()) focusedKind = front.panes.get(0).kind;
        return new ControlBarRows(false, front.workspaceNumber, front.mainKind, front.workspaceName,
            marks, toolsFor(focusedKind, stored), front.workspaces, front.foldTabs, front.displayLevel,
            front.aiPage);
    }

    /**
     * What window {@code index}'s tab reads: the name the user gave it; else, for a window holding
     * one Linux app alone ({@code alone}), its number and the app's name ("1:herdr"), as its glyph
     * is the app's icon; else its number.
     */
    @NonNull
    static String windowLabel(int index, @Nullable String windowName, @Nullable ControlBarFront.Pane alone) {
        if (windowName != null && !windowName.trim().isEmpty()) return windowName.trim();
        String number = String.valueOf(index + 1);
        if (alone == null || alone.kind != PaneKind.LINUX_APP || alone.name == null) return number;
        String app = alone.name.trim();
        return app.isEmpty() ? number : number + ":" + app;
    }

    /**
     * The tools for a pane of {@code kind} in front: New window, and Mouse mode for a Linux
     * pane, in a stored order where there is one ({@link ControlBarToolOrder}); New window always
     * stays.
     */
    @NonNull
    private static List<ControlBarTool> toolsFor(@Nullable PaneKind kind,
                                                 @Nullable StoredTools stored) {
        boolean linux = kind == PaneKind.LINUX_APP || kind == PaneKind.DISPLAY;
        List<ControlBarTool> own = linux ? LINUX_APP_TOOLS : TERMINAL_TOOLS;
        if (stored == null || kind == null || kind == PaneKind.ASSISTANT) return own;
        List<ControlBarTool> tools = new ArrayList<>(linux
            ? ControlBarToolOrder.resolve(ControlBarToolOrder.Place.LINUX_APP, stored.linux, false)
            : ControlBarToolOrder.resolve(ControlBarToolOrder.Place.TERMINAL, stored.terminal, false));
        if (!tools.contains(ControlBarTool.NEW_TERMINAL)) tools.add(0, ControlBarTool.NEW_TERMINAL);
        return Collections.unmodifiableList(tools);
    }

    /** How many of the marks are Home pages' numbers: all of Home's but the Assistant's. */
    public int homePageMarks() {
        if (!home) return 0;
        int n = 0;
        for (Mark mark : marks) if (!mark.isAssistant()) n++;
        return n;
    }

    /** Whether the Workspace's panes are folded into tabs (#487): its row holds the tabs alone. */
    public boolean folded() {
        return !home && !foldTabs.isEmpty();
    }

    /**
     * The number the Workspace in front is shown with (ADR 0055: the Display place standing before
     * it takes none); 0 on Home and for the Display place, which the Workspaces list leaves out.
     */
    public int shownNumber() {
        return home ? 0 : shown(workspaceNumber, displayLevel);
    }

    /** Whether the place in front is the Display place. */
    public boolean isDisplayPlace() {
        return !home && displayLevel > 0 && workspaceNumber == displayLevel;
    }

    /**
     * The number the place at {@code level} is shown with when the Display place stands at
     * {@code displayLevel} (0 for none): the same before it, 0 for it, one less after it.
     */
    public static int shown(int level, int displayLevel) {
        if (displayLevel <= 0 || level < displayLevel) return level;
        return level == displayLevel ? 0 : level - 1;
    }

    /** The index in {@link #workspaces} of the Workspace in front, or -1 when it is not listed. */
    public int frontWorkspaceIndex() {
        for (int i = 0; i < workspaces.size(); i++) if (workspaces.get(i).number == workspaceNumber) return i;
        return -1;
    }

    /** The lit mark's index, or -1. */
    public int litIndex() {
        for (int i = 0; i < marks.size(); i++) if (marks.get(i).lit) return i;
        return -1;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof ControlBarRows)) return false;
        ControlBarRows that = (ControlBarRows) other;
        return home == that.home && workspaceNumber == that.workspaceNumber && displayLevel == that.displayLevel
            && assistantFirst == that.assistantFirst
            && badgeKind == that.badgeKind && java.util.Objects.equals(placeName, that.placeName)
            && marks.equals(that.marks) && tools.equals(that.tools)
            && workspaces.equals(that.workspaces) && foldTabs.equals(that.foldTabs);
    }

    @Override
    public int hashCode() {
        return Objects.hash(home, workspaceNumber, badgeKind, placeName, marks, tools, workspaces, foldTabs,
            displayLevel);
    }
}
