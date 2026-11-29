package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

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
    private static final List<ControlBarTool> TERMINAL_TOOLS = Collections.unmodifiableList(
        Arrays.asList(ControlBarTool.KEYBOARD, ControlBarTool.SPLIT, ControlBarTool.NEW_TERMINAL,
            ControlBarTool.MOUSE_MODE, ControlBarTool.WINDOW_MENU));
    private static final List<ControlBarTool> LINUX_APP_TOOLS = Collections.unmodifiableList(
        Arrays.asList(ControlBarTool.MOUSE_MODE, ControlBarTool.KEYBOARD, ControlBarTool.WINDOW_MENU));
    private static final List<ControlBarTool> ASSISTANT_TOOLS = Collections.unmodifiableList(
        Arrays.asList(ControlBarTool.KEYBOARD, ControlBarTool.WINDOW_MENU));
    private static final List<ControlBarTool> EMPTY_TOOLS =
        Collections.singletonList(ControlBarTool.NEW_TERMINAL);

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
        SEARCH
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
     * The zones {@code form} holds, a line each, in order: a row's from left to right, the rail's
     * from top to bottom. Two rows: place, marks and the reading slot above the tools, navigation
     * and search. One row and the rail: place, tools, the reading slot, navigation, search.
     */
    @NonNull
    public static List<List<Zone>> lines(@NonNull ControlBarForm form) {
        return lines(form, true);
    }

    /** {@link #lines(ControlBarForm)}, without the reading slot when {@code reading} is false. */
    @NonNull
    public static List<List<Zone>> lines(@NonNull ControlBarForm form, boolean reading) {
        if (form == ControlBarForm.TWO_ROWS) return reading ? TWO_ROW_LINES : TWO_ROW_LINES_NO_READING;
        return reading ? ONE_ROW_LINES : ONE_ROW_LINES_NO_READING;
    }

    /** One mark of the top row. */
    public static final class Mark {
        /** The window's id on a Workspace; the Home page's index on Home. */
        public final long target;
        /** The window's kind; null for a Home page's dot. */
        @Nullable public final WindowKind kind;
        /** The focused window, or the Home page in front. */
        public final boolean lit;
        /** The window's name, for its spoken label; null for a dot or a window with none. */
        @Nullable public final String name;
        /** A minimised window's mark, drawn dimmed (#425). */
        public final boolean dim;

        Mark(long target, @Nullable WindowKind kind, boolean lit, @Nullable String name) {
            this(target, kind, lit, name, false);
        }

        Mark(long target, @Nullable WindowKind kind, boolean lit, @Nullable String name, boolean dim) {
            this.target = target;
            this.kind = kind;
            this.lit = lit;
            this.name = name;
            this.dim = dim;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Mark)) return false;
            Mark that = (Mark) other;
            return target == that.target && kind == that.kind && lit == that.lit
                && Objects.equals(name, that.name) && dim == that.dim;
        }

        @Override
        public int hashCode() {
            return Objects.hash(target, kind, lit, name, dim);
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
        return new ControlBarRows(home, workspaceNumber, badgeKind, placeName, marks,
            Collections.unmodifiableList(first));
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
            List<Mark> dots = new ArrayList<>(count);
            for (int i = 0; i < count; i++) dots.add(new Mark(i, null, i == page, null));
            List<ControlBarTool> tools = stored == null
                ? (drawerTool ? HOME_TOOLS_WITH_DRAWER : HOME_TOOLS)
                : ControlBarToolOrder.resolve(ControlBarToolOrder.Place.HOME, stored.home, drawerTool);
            return new ControlBarRows(true, 0, null, dots, tools);
        }
        List<Mark> marks = new ArrayList<>(front.windows.size());
        WindowKind focusedKind = null;
        for (ControlBarFront.Window window : front.windows) {
            boolean lit = window.id == front.focusedId;
            if (lit) focusedKind = window.kind;
            marks.add(new Mark(window.id, window.kind, lit, window.name, window.minimised));
        }
        // With no window focused the first one's tools stand, as focus falls there.
        if (focusedKind == null && !front.windows.isEmpty()) focusedKind = front.windows.get(0).kind;
        return new ControlBarRows(false, front.workspaceNumber, front.mainKind, front.workspaceName,
            marks, toolsFor(focusedKind, stored));
    }

    /** The tools for a window of {@code kind} in front; an empty Workspace offers a new terminal. */
    @NonNull
    private static List<ControlBarTool> toolsFor(@Nullable WindowKind kind,
                                                 @Nullable StoredTools stored) {
        if (kind == null) return EMPTY_TOOLS;
        switch (kind) {
            case SHELL:
                return stored == null ? TERMINAL_TOOLS : ControlBarToolOrder.resolve(
                    ControlBarToolOrder.Place.TERMINAL, stored.terminal, false);
            case LINUX_APP:
            case DISPLAY:
                return stored == null ? LINUX_APP_TOOLS : ControlBarToolOrder.resolve(
                    ControlBarToolOrder.Place.LINUX_APP, stored.linux, false);
            case ASSISTANT: return ASSISTANT_TOOLS;
            default: return EMPTY_TOOLS;
        }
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
            && marks.equals(that.marks) && tools.equals(that.tools);
    }

    @Override
    public int hashCode() {
        return Objects.hash(home, workspaceNumber, badgeKind, placeName, marks, tools);
    }
}
