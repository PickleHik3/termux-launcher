package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.WindowStateMark;
import com.termux.app.tiling.WindowKind;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * What the control bar's two rows hold for the place in front (#424, spec "The control bar"). Top
 * row: the place badge (Home, or the Workspace's number and its main window's icon), a mark per
 * window with the focused one lit (on Home a dot per Home page, the one in front lit), then the
 * reading slot. Bottom row: the tools for what is in front, then navigation mode and search.
 * Pure; the view only draws the answer and builds it again only when the answer changes.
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
     * A Workspace's tools (spec "The tiling wall", The Workspace bar): New window, and Mouse mode
     * while a Linux window has focus. The keyboard has its own pill, the window its pill and menu.
     */
    private static final List<ControlBarTool> TERMINAL_TOOLS =
        Collections.singletonList(ControlBarTool.NEW_TERMINAL);
    private static final List<ControlBarTool> LINUX_APP_TOOLS = Collections.unmodifiableList(
        Arrays.asList(ControlBarTool.NEW_TERMINAL, ControlBarTool.MOUSE_MODE));
    private static final List<ControlBarTool> ASSISTANT_TOOLS = TERMINAL_TOOLS;
    private static final List<ControlBarTool> EMPTY_TOOLS = TERMINAL_TOOLS;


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

    /** One part of the bar, as {@link #lines} places them. */
    public enum Zone {
        /** The place badge: Home, or the Workspace's number and its main window's icon. */
        PLACE,
        /** A mark per window (a dot per Home page on Home). */
        MARKS,
        /** The reading slot (#428). */
        READING,
        /** The tools for what is in front ({@link #tools}); on Home the pinned apps. */
        TOOLS,
        /** Navigation mode. */
        NAVIGATION,
        /** Search. */
        SEARCH,
        /**
         * The folded windows' tabs (#487): with the keyboard up and Fold into tabs, they take the
         * Workspace's row whole and its other parts step aside.
         */
        FOLD_TABS
    }

    private static final List<List<Zone>> TWO_ROW_LINES = Collections.unmodifiableList(Arrays.asList(
        Collections.unmodifiableList(Arrays.asList(Zone.PLACE, Zone.MARKS, Zone.READING)),
        Collections.unmodifiableList(Arrays.asList(Zone.TOOLS, Zone.NAVIGATION, Zone.SEARCH))));
    /** The marks drop out; the reading slot stays as an icon and a number (#428). */
    private static final List<List<Zone>> ONE_ROW_LINES = Collections.singletonList(
        Collections.unmodifiableList(Arrays.asList(Zone.PLACE, Zone.TOOLS, Zone.READING,
            Zone.NAVIGATION, Zone.SEARCH)));
    private static final List<List<Zone>> TWO_ROW_LINES_NO_READING = Collections.unmodifiableList(
        Arrays.asList(
            Collections.unmodifiableList(Arrays.asList(Zone.PLACE, Zone.MARKS)),
            Collections.unmodifiableList(Arrays.asList(Zone.TOOLS, Zone.NAVIGATION, Zone.SEARCH))));
    private static final List<List<Zone>> ONE_ROW_LINES_NO_READING = Collections.singletonList(
        Collections.unmodifiableList(Arrays.asList(Zone.PLACE, Zone.TOOLS, Zone.NAVIGATION,
            Zone.SEARCH)));
    /**
     * A Workspace's one row (spec "The tiling wall"), and its rail with the same stacked: the
     * Workspaces capsule (its window pips on the front's plate, {@link WorkspaceCapsule}), the
     * tools, navigation and search; no readings (Android's own bar shows them).
     */
    private static final List<List<Zone>> WORKSPACE_ROW_LINES = Collections.singletonList(
        Collections.unmodifiableList(Arrays.asList(Zone.PLACE, Zone.TOOLS, Zone.NAVIGATION, Zone.SEARCH)));
    /** A Workspace's row while its windows are folded into tabs (#487): the tabs alone. */
    private static final List<List<Zone>> FOLD_LINES = Collections.singletonList(
        Collections.singletonList(Zone.FOLD_TABS));

    /**
     * {@link #lines(ControlBarForm, boolean, boolean, boolean)} for {@code rows}: a Workspace whose
     * windows are folded into tabs (#487) holds the tabs alone down the rail; a row keeps its
     * content and the tabs float above it ({@link FoldTabRow}).
     */
    @NonNull
    public static List<List<Zone>> lines(@NonNull ControlBarRows rows, @NonNull ControlBarForm form, boolean reading,
                                         boolean statusInDock) {
        if (rows.folded() && form.isRail()) return FOLD_LINES;
        return lines(form, reading, rows.home, statusInDock);
    }

    /**
     * The zones {@code form} holds, a line each, in order: a row's from left to right, the rail's
     * from top to bottom. Two rows: place, marks and the reading slot above the tools, navigation
     * and search. One row and the rail: place, tools, the reading slot, navigation, search.
     */
    @NonNull
    public static List<List<Zone>> lines(@NonNull ControlBarForm form) {
        return lines(form, true);
    }

    /**
     * {@link #lines(ControlBarForm, boolean)} for the place in front: a Workspace's one row is its
     * chip, window pips, tools, navigation and search, with no readings, and its rail holds the same
     * from top to bottom. A Workspace is never in two rows ({@link ControlBarForm#of(boolean,
     * boolean, boolean, boolean, boolean)}).
     */
    @NonNull
    public static List<List<Zone>> lines(@NonNull ControlBarForm form, boolean reading, boolean home) {
        return lines(form, reading, home, true);
    }

    /**
     * {@link #lines(ControlBarForm, boolean, boolean)} with status's place (#492): on Home, two
     * rows without status in the dock keep only their bottom row (the app row, navigator and
     * search); the status row, Home's pages with it, stands in the top bar or nowhere. Home's one
     * row is that app row as well: the keyboard folds the top row away ({@link ControlBarFold}).
     */
    @NonNull
    public static List<List<Zone>> lines(@NonNull ControlBarForm form, boolean reading, boolean home,
                                         boolean statusInDock) {
        if (home && form == ControlBarForm.TWO_ROWS && !statusInDock) return HOME_APP_ROW_LINES;
        // Home's one row (the keyboard up): the top row has folded away, the app row stays (ControlBarFold).
        if (home && form == ControlBarForm.ONE_ROW) return HOME_APP_ROW_LINES;
        if (home || form == ControlBarForm.TWO_ROWS) return lines(form, reading);
        return WORKSPACE_ROW_LINES;
    }

    /** Home's two rows without the status row: the bottom row alone. */
    private static final List<List<Zone>> HOME_APP_ROW_LINES =
        Collections.singletonList(TWO_ROW_LINES.get(1));

    /** {@link #lines(ControlBarForm)}, without the reading slot when {@code reading} is false. */
    @NonNull
    public static List<List<Zone>> lines(@NonNull ControlBarForm form, boolean reading) {
        if (form == ControlBarForm.TWO_ROWS) return reading ? TWO_ROW_LINES : TWO_ROW_LINES_NO_READING;
        return reading ? ONE_ROW_LINES : ONE_ROW_LINES_NO_READING;
    }

    /** The Assistant mark's {@link Mark#target}: the AI page, left of Home 1 (ADR 0043). */
    public static final long ASSISTANT = -2L;

    /** One mark of the top row. */
    public static final class Mark {
        /** The window's id on a Workspace; the Home page's index on Home, or {@link #ASSISTANT}. */
        public final long target;
        /** The window's kind; null for a Home page's dot. */
        @Nullable public final WindowKind kind;
        /** The focused window, or the Home page in front. */
        public final boolean lit;
        /** The window's name, for its spoken label; null for a dot or a window with none. */
        @Nullable public final String name;
        /** A minimised window's mark, drawn dimmed (#425). */
        public final boolean dim;
        /**
         * Its tile in the rows' {@link ControlBarRows#tiles}, which its pip draws filled; -1 for a
         * window with no tile (minimised, floating, a front without bays) or a Home page's dot.
         */
        public final int tile;
        /** The window's state (#488), drawn on its pip's top right; none for a Home page's dot. */
        @NonNull public final WindowStateMark state;

        Mark(long target, @Nullable WindowKind kind, boolean lit, @Nullable String name) {
            this(target, kind, lit, name, false);
        }

        Mark(long target, @Nullable WindowKind kind, boolean lit, @Nullable String name, boolean dim) {
            this(target, kind, lit, name, dim, -1);
        }

        Mark(long target, @Nullable WindowKind kind, boolean lit, @Nullable String name, boolean dim, int tile) {
            this(target, kind, lit, name, dim, tile, WindowStateMark.NONE);
        }

        Mark(long target, @Nullable WindowKind kind, boolean lit, @Nullable String name, boolean dim, int tile,
             @NonNull WindowStateMark state) {
            this.target = target;
            this.kind = kind;
            this.lit = lit;
            this.name = name;
            this.dim = dim;
            this.tile = tile;
            this.state = state;
        }

        /** Home's mark for the AI page: the Assistant's sparkle before the page numbers. */
        public boolean isAssistant() {
            return kind == null && target == ASSISTANT;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Mark)) return false;
            Mark that = (Mark) other;
            return target == that.target && kind == that.kind && lit == that.lit
                && Objects.equals(name, that.name) && dim == that.dim && tile == that.tile
                && state == that.state;
        }

        @Override
        public int hashCode() {
            return Objects.hash(target, kind, lit, name, dim, tile, state);
        }
    }

    /** Whether Home is in front. */
    public final boolean home;
    /** The Workspace's number; 0 on Home. */
    public final int workspaceNumber;
    /** The kind of the Workspace's main window, whose icon the badge wears; null on Home or empty. */
    @Nullable public final WindowKind badgeKind;
    /**
     * The Workspace's own name, which its badge reads beside its number in two rows; null on Home
     * (whose badge reads "Home") or while the Workspace has none (its number and icon say it).
     */
    @Nullable public final String placeName;
    @NonNull public final List<Mark> marks;
    /**
     * A Workspace's whole tiling, which every window's pip draws with its own {@link Mark#tile}
     * filled (#486); null on Home or a front without bays.
     */
    @Nullable public final TileMiniature tiles;
    /** Every Workspace that exists, the one in front included, in number order; empty on Home. */
    @NonNull public final List<ControlBarFront.Workspace> workspaces;
    /** The first window whose pip shows ({@link WorkspaceCapsule#firstPip}); 0 on Home. */
    public final int pipFirst;
    /** How many pips show (at most {@link WorkspaceCapsule#MOST_PIPS}); every mark on Home. */
    public final int pipCount;
    /** The windows the "+n" counts; 0 for none. */
    public final int hiddenPips;
    /** The most urgent state among the windows the "+n" counts (#488). */
    @NonNull public final WindowStateMark hiddenState;
    /** The folded windows' tabs (#487); empty while nothing is folded and on Home. */
    @NonNull public final List<ControlBarFront.FoldTab> foldTabs;
    /** The tools for what is in front, before {@link #trailing}. */
    @NonNull public final List<ControlBarTool> tools;
    /** {@link #TRAILING}. */
    @NonNull public final List<ControlBarTool> trailing = TRAILING;

    private ControlBarRows(boolean home, int workspaceNumber, @Nullable WindowKind badgeKind,
                           @NonNull List<Mark> marks, @NonNull List<ControlBarTool> tools) {
        this(home, workspaceNumber, badgeKind, null, marks, tools);
    }

    private ControlBarRows(boolean home, int workspaceNumber, @Nullable WindowKind badgeKind,
                           @Nullable String placeName, @NonNull List<Mark> marks,
                           @NonNull List<ControlBarTool> tools) {
        this(home, workspaceNumber, badgeKind, placeName, marks, null, tools);
    }

    private ControlBarRows(boolean home, int workspaceNumber, @Nullable WindowKind badgeKind,
                           @Nullable String placeName, @NonNull List<Mark> marks, @Nullable TileMiniature tiles,
                           @NonNull List<ControlBarTool> tools) {
        this(home, workspaceNumber, badgeKind, placeName, marks, tiles, tools,
            Collections.<ControlBarFront.Workspace>emptyList(), Collections.<ControlBarFront.FoldTab>emptyList());
    }

    private ControlBarRows(boolean home, int workspaceNumber, @Nullable WindowKind badgeKind,
                           @Nullable String placeName, @NonNull List<Mark> marks, @Nullable TileMiniature tiles,
                           @NonNull List<ControlBarTool> tools, @NonNull List<ControlBarFront.Workspace> workspaces,
                           @NonNull List<ControlBarFront.FoldTab> foldTabs) {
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
        this.tiles = tiles;
        this.placeName = placeName;
        this.home = home;
        this.workspaceNumber = workspaceNumber;
        this.badgeKind = badgeKind;
        this.marks = Collections.unmodifiableList(marks);
        this.tools = tools;
    }

    /**
     * These rows with {@code tool} first among the tools (added when absent): a full-screen
     * window's menu stays in reach even in a form whose row drops the tools that do not fit, as
     * one row with the keyboard up does (round 4: no way out of full screen but Overview).
     */
    @NonNull
    public ControlBarRows withToolFirst(@NonNull ControlBarTool tool) {
        if (home || (!tools.isEmpty() && tools.get(0) == tool)) return this;
        List<ControlBarTool> first = new ArrayList<>(tools.size() + 1);
        first.add(tool);
        for (ControlBarTool other : tools) if (other != tool) first.add(other);
        return new ControlBarRows(home, workspaceNumber, badgeKind, placeName, marks, tiles,
            Collections.unmodifiableList(first), workspaces, foldTabs);
    }

    /** These rows with {@code tool} as the only tool: a Workspace's tools row given over to the apps. */
    @NonNull
    public ControlBarRows withToolsOnly(@NonNull ControlBarTool tool) {
        return new ControlBarRows(home, workspaceNumber, badgeKind, placeName, marks, tiles,
            Collections.singletonList(tool), workspaces, foldTabs);
    }

    @NonNull
    public static ControlBarRows of(@NonNull ControlBarFront front) {
        return of(front, false);
    }

    /**
     * {@link #of(ControlBarFront)} with Home's row holding the Drawer item first when
     * {@code drawerTool} (the optional item of the spec's Home row).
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
        List<Mark> marks = new ArrayList<>(front.windows.size());
        WindowKind focusedKind = null;
        for (ControlBarFront.Window window : front.windows) if (window.id == front.focusedId) focusedKind = window.kind;
        TileMiniature tiles = null;
        if (front.bays.isEmpty()) {
            for (ControlBarFront.Window window : front.windows) {
                marks.add(new Mark(window.id, window.kind, window.id == front.focusedId, window.name, window.minimised,
                    -1, window.state));
            }
        } else {
            // A pip per window (#486), in the bays' fill order: each draws the whole tiling with its
            // own tile filled; a window with no tile (minimised, floating) stands after them.
            tiles = TileMiniature.of(front.bays);
            java.util.Map<Long, ControlBarFront.Window> byId = new java.util.HashMap<>();
            for (ControlBarFront.Window window : front.windows) byId.put(window.id, window);
            java.util.Set<Long> placed = new java.util.HashSet<>();
            for (com.termux.app.tiling.Bays.Shape shape : front.bays) {
                for (long id : shape.ids) {
                    ControlBarFront.Window window = byId.get(id);
                    if (window == null || !placed.add(id)) continue;
                    marks.add(new Mark(window.id, window.kind, window.id == front.focusedId, window.name,
                        window.minimised, tiles.tileOf(window.id), window.state));
                }
            }
            for (ControlBarFront.Window window : front.windows) {
                if (placed.contains(window.id)) continue;
                marks.add(new Mark(window.id, window.kind, window.id == front.focusedId, window.name,
                    window.minimised, -1, window.state));
            }
        }
        // With no window focused the first one's tools stand, as focus falls there.
        if (focusedKind == null && !front.windows.isEmpty()) focusedKind = front.windows.get(0).kind;
        return new ControlBarRows(false, front.workspaceNumber, front.mainKind, front.workspaceName,
            marks, tiles, toolsFor(focusedKind, stored), front.workspaces, front.foldTabs);
    }

    /**
     * The tools for a window of {@code kind} in front: New window, and Mouse mode for a Linux
     * window, in a stored order where there is one ({@link ControlBarToolOrder}); New window always
     * stays.
     */
    @NonNull
    private static List<ControlBarTool> toolsFor(@Nullable WindowKind kind,
                                                 @Nullable StoredTools stored) {
        boolean linux = kind == WindowKind.LINUX_APP || kind == WindowKind.DISPLAY;
        List<ControlBarTool> own = linux ? LINUX_APP_TOOLS : TERMINAL_TOOLS;
        if (stored == null || kind == null || kind == WindowKind.ASSISTANT) return own;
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

    /** Whether the Workspace's windows are folded into tabs (#487): its row holds the tabs alone. */
    public boolean folded() {
        return !home && !foldTabs.isEmpty();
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
        return home == that.home && workspaceNumber == that.workspaceNumber
            && badgeKind == that.badgeKind && java.util.Objects.equals(placeName, that.placeName)
            && marks.equals(that.marks) && tools.equals(that.tools) && Objects.equals(tiles, that.tiles)
            && workspaces.equals(that.workspaces) && foldTabs.equals(that.foldTabs);
    }

    @Override
    public int hashCode() {
        return Objects.hash(home, workspaceNumber, badgeKind, placeName, marks, tools, workspaces, foldTabs);
    }
}
