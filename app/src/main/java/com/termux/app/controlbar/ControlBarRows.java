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
     * A Workspace's one row (spec "The tiling wall"), and its rail with the same stacked: the chip,
     * the bays' miniatures right after it, the tools, navigation and search; no readings (Android's
     * own bar shows them).
     */
    private static final List<List<Zone>> WORKSPACE_ROW_LINES = Collections.singletonList(
        Collections.unmodifiableList(Arrays.asList(Zone.PLACE, Zone.MARKS, Zone.TOOLS, Zone.NAVIGATION,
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

    /**
     * {@link #lines(ControlBarForm, boolean)} for the place in front: a Workspace's one row is its
     * chip, miniatures, tools, navigation and search, with no readings, and its rail holds the same
     * from top to bottom. A Workspace is never in two rows ({@link ControlBarForm#of(boolean,
     * boolean, boolean, boolean, boolean)}).
     */
    @NonNull
    public static List<List<Zone>> lines(@NonNull ControlBarForm form, boolean reading, boolean home) {
        if (home || form == ControlBarForm.TWO_ROWS) return lines(form, reading);
        return WORKSPACE_ROW_LINES;
    }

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
        /** The bay its miniature stands in, or -1 (Home's dots, a front without bays). */
        public final int bay;
        /** Its pane in that bay, as fractions (left, top, right, bottom); null without a bay. */
        @Nullable final float[] pane;

        Mark(long target, @Nullable WindowKind kind, boolean lit, @Nullable String name) {
            this(target, kind, lit, name, false);
        }

        Mark(long target, @Nullable WindowKind kind, boolean lit, @Nullable String name, boolean dim) {
            this(target, kind, lit, name, dim, -1, null);
        }

        Mark(long target, @Nullable WindowKind kind, boolean lit, @Nullable String name, boolean dim, int bay,
             @Nullable float[] pane) {
            this.target = target;
            this.kind = kind;
            this.lit = lit;
            this.name = name;
            this.dim = dim;
            this.bay = bay;
            this.pane = pane;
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
                && Objects.equals(name, that.name) && dim == that.dim && bay == that.bay
                && Arrays.equals(pane, that.pane);
        }

        @Override
        public int hashCode() {
            return Objects.hash(target, kind, lit, name, dim, bay) * 31 + Arrays.hashCode(pane);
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
    /** Each bay's width over its height, the marks' {@link Mark#bay} its index; null without bays. */
    @Nullable public final float[] bayAspects;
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
                           @Nullable String placeName, @NonNull List<Mark> marks, @Nullable float[] bayAspects,
                           @NonNull List<ControlBarTool> tools) {
        this.bayAspects = bayAspects;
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
        return new ControlBarRows(home, workspaceNumber, badgeKind, placeName, marks, bayAspects,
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
        float[] aspects = null;
        if (front.bays.isEmpty()) {
            for (ControlBarFront.Window window : front.windows) {
                marks.add(new Mark(window.id, window.kind, window.id == front.focusedId, window.name, window.minimised));
            }
        } else {
            // The bays' miniatures (ADR 0048): each window's pane in its bay, in fill order; a window
            // in no bay (minimised) stands after them as a dimmed bay of its own.
            java.util.Map<Long, ControlBarFront.Window> byId = new java.util.HashMap<>();
            for (ControlBarFront.Window window : front.windows) byId.put(window.id, window);
            List<Float> ratios = new ArrayList<>();
            java.util.Set<Long> placed = new java.util.HashSet<>();
            for (com.termux.app.tiling.Bays.Shape shape : front.bays) {
                int bay = ratios.size();
                boolean any = false;
                for (int i = 0; i < shape.ids.length; i++) {
                    ControlBarFront.Window window = byId.get(shape.ids[i]);
                    if (window == null) continue;
                    any = true;
                    placed.add(window.id);
                    marks.add(new Mark(window.id, window.kind, window.id == front.focusedId, window.name,
                        window.minimised, bay, Arrays.copyOfRange(shape.panes, i * 4, i * 4 + 4)));
                }
                if (any) ratios.add(shape.aspect);
            }
            float alone = front.bays.isEmpty() ? 0.5f : front.bays.get(0).aspect;
            for (ControlBarFront.Window window : front.windows) {
                if (placed.contains(window.id)) continue;
                marks.add(new Mark(window.id, window.kind, window.id == front.focusedId, window.name,
                    window.minimised, ratios.size(), new float[] {0f, 0f, 1f, 1f}));
                ratios.add(alone);
            }
            aspects = new float[ratios.size()];
            for (int i = 0; i < aspects.length; i++) aspects[i] = ratios.get(i);
        }
        // With no window focused the first one's tools stand, as focus falls there.
        if (focusedKind == null && !front.windows.isEmpty()) focusedKind = front.windows.get(0).kind;
        return new ControlBarRows(false, front.workspaceNumber, front.mainKind, front.workspaceName,
            marks, aspects, toolsFor(focusedKind, stored));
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
            && marks.equals(that.marks) && tools.equals(that.tools) && Arrays.equals(bayAspects, that.bayAspects);
    }

    @Override
    public int hashCode() {
        return Objects.hash(home, workspaceNumber, badgeKind, placeName, marks, tools);
    }
}
