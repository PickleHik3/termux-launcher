package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.navigation.NavigationDrop;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where a carried pane lands if it is let go now: the landing frame (spec
 * {@code project-docs/active/landing-frame-2026-12-07.md}). The drop is run by {@link PaneDrop},
 * the code the real drop runs, on a copy of the stack and its windows, and the copy is laid out by
 * {@link Windows#arrange} as the desktop lays out its pages, so the frame shown and the frame the drop
 * gives are one number. Worked out once per change of landing place, never per move.
 *
 * <p>Rectangles are in the landing Workspace's strip coordinates, as its layout places frames.
 * The frames are the ones the page shows ({@link ShownLayout}): with the keyboard up (shortened or
 * folded), a pane maximised or full screen, as the render places them, the strip at the scroll
 * the drop's render gives it.
 *
 * <p>Pure: no Android views.
 */
public final class LandingPlan {

    private LandingPlan() {}

    /** One pane's frame after the drop, in strip coordinates. */
    public static final class Frame {
        public final long id;
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;

        Frame(long id, float left, float top, float right, float bottom) {
            this.id = id;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        boolean sameBox(@NonNull Frame other) {
            return left == other.left && top == other.top && right == other.right && bottom == other.bottom;
        }
    }

    /**
     * The answer: home, or the frame the carried pane takes. It is drawn on the page of
     * Workspace {@link #page} as numbered before the drop, and the pane is on Workspace
     * {@link #level} after it: they differ when the drop empties a Workspace before it.
     */
    public static final class Landing {
        /** Nothing lands: the carried pane stays on its own slot. */
        public static final Landing HOME = new Landing(true, 0, 0, null, -1, 0, 0, -1, new ArrayList<Frame>());
        /**
         * The drop does change something but the plan cannot show it (the carried tile folded away
         * under the keyboard, a Float or minimised pane, a copy that failed): the frame shows
         * nothing, and the real drop runs without the flight home.
         */
        public static final Landing UNSHOWN = new Landing(true, 0, 0, null, -1, 0, 0, -1, new ArrayList<Frame>());

        public final boolean home;
        /** The Workspace it lands on, numbered as before the drop: the page the frame is drawn on. */
        public final int page;
        /** The same Workspace numbered as after the drop: the page its pane is on once let go. */
        public final int level;
        /**
         * The tile the carried pane stands in after the drop: its own frame, or for a tab join the
         * whole group's, which keeps its size. Null for home.
         */
        @Nullable public final Frame frame;
        /**
         * Joined as tabs (a centre or a tab row): where the first carried tab sits in the group after
         * the drop, how many carried tabs sit there in a run, the group's tab count, and which tab is
         * shown; -1 (and 0) otherwise. A whole group let go beside a tile lands as a tile, not a tab.
         */
        public final int tabIndex;
        public final int tabSpan;
        public final int tabCount;
        public final int tabSelected;
        /** The panes that shrink or move for it, at their new frames; the carried tile not among them. */
        @NonNull public final List<Frame> giving;

        Landing(boolean home, int page, int level, @Nullable Frame frame, int tabIndex, int tabSpan, int tabCount,
                int tabSelected, @NonNull List<Frame> giving) {
            this.home = home;
            this.page = page;
            this.level = level;
            this.frame = frame;
            this.tabIndex = tabIndex;
            this.tabSpan = tabSpan;
            this.tabCount = tabCount;
            this.tabSelected = tabSelected;
            this.giving = giving;
        }

        /** Whether the drop changes nothing: the carried pane stays on its own slot and the pill flies home. */
        public boolean isNoChange() {
            return this == HOME;
        }

        /** Whether it joins a tab group: the frame is the group's and a tab shape shows where it sits. */
        public boolean isTab() {
            return tabIndex >= 0;
        }
    }

    /** {@link #plan(TilingStack, Map, Windows.Metrics, ShownLayout.Room, long, boolean, boolean, int, NavigationDrop.Drop, int)} with the keyboard down. */
    @NonNull
    public static Landing plan(@NonNull TilingStack stack, @NonNull Map<TilingWorkspace, Windows.State> book,
                               @NonNull Windows.Metrics metrics, long carried, boolean fromHeader, boolean wholeGroup,
                               int level, @Nullable NavigationDrop.Drop drop, int slot) {
        return plan(stack, book, metrics, ShownLayout.Room.down(metrics), carried, fromHeader, wholeGroup, level, drop,
            slot);
    }

    /**
     * Where {@code carried} lands when let go as {@code drop} on the page of Workspace {@code level}
     * of {@code stack}, whose Workspaces were last laid out as {@code book} says in {@code metrics}
     * and are shown in {@code room} ({@link ShownLayout}: keyboard, maximised, full screen).
     * {@code fromHeader}: the carry began on a header ({@link PaneDrop#dropFromHeader}, a whole
     * pane when {@code wholeGroup}, a tab going in before {@code slot}); otherwise the navigation
     * drop ({@link PaneDrop#dropPane}, then the pane takes focus as the desktop gives it).
     * Neither {@code stack} nor {@code book} is changed.
     */
    @NonNull
    public static Landing plan(@NonNull TilingStack stack, @NonNull Map<TilingWorkspace, Windows.State> book,
                               @NonNull Windows.Metrics metrics, @NonNull ShownLayout.Room room, long carried,
                               boolean fromHeader, boolean wholeGroup, int level, @Nullable NavigationDrop.Drop drop,
                               int slot) {
        if (drop == null || drop.type == NavigationDrop.Type.NONE || stack.pane(carried) == null) return Landing.HOME;
        TilingStack copy;
        try {
            copy = TilingStack.fromJson(stack.toJson());
        } catch (TilingStack.SavedFormException | RuntimeException e) {
            return Landing.UNSHOWN;
        }
        Map<TilingWorkspace, Windows.State> copyBook = new IdentityHashMap<>();
        // Each Workspace's number before the drop: one the drop empties goes, and those after it move up.
        // The copy keeps each Workspace's uid, which the saved form carries, so the two are matched by it.
        Map<TilingWorkspace, Integer> numberBefore = new IdentityHashMap<>();
        Map<Long, Integer> numberOfUid = new HashMap<>();
        for (int n = 1; n <= stack.workspaceCount(); n++) {
            TilingWorkspace own = stack.workspace(n);
            if (own != null) numberOfUid.put(own.uid(), n);
        }
        for (int c = 1; c <= copy.workspaceCount(); c++) {
            TilingWorkspace twin = copy.workspace(c);
            if (twin == null) continue;
            Integer n = numberOfUid.get(twin.uid());
            if (n == null) continue;
            numberBefore.put(twin, n);
            TilingWorkspace own = stack.workspace(n);
            Windows.State state = own == null ? null : book.get(own);
            if (state != null) copyBook.put(twin, state);
        }
        // The panes that travel: a whole group carried by its header, else the pane alone.
        List<Long> travelling = new ArrayList<>();
        if (fromHeader && wholeGroup) for (TilingPane w : PaneDrop.groupOf(stack, carried)) travelling.add(w.id());
        if (travelling.isEmpty()) travelling.add(carried);
        boolean changed = fromHeader
            ? PaneDrop.dropFromHeader(copy, copyBook, metrics, carried, wholeGroup, level, drop, slot)
            : PaneDrop.dropPane(copy, copyBook, metrics, carried, level, drop);
        if (!changed) return Landing.HOME;
        if (!fromHeader && copy.pane(carried) != null) copy.focusPane(carried);
        return landingIn(stack, book, copy, copyBook, metrics, room, carried, level, numberBefore, travelling,
            drop.type == NavigationDrop.Type.TAB);
    }

    /** The carried pane's frame and the frames that changed, {@code copy} being the stack after the drop. */
    @NonNull
    private static Landing landingIn(@NonNull TilingStack stack, @NonNull Map<TilingWorkspace, Windows.State> book,
                                     @NonNull TilingStack copy, @NonNull Map<TilingWorkspace, Windows.State> copyBook,
                                     @NonNull Windows.Metrics metrics, @NonNull ShownLayout.Room room, long carried,
                                     int level, @NonNull Map<TilingWorkspace, Integer> numberBefore,
                                     @NonNull List<Long> travelling, boolean tab) {
        Place place = copy.placeOf(carried);
        TilingPane pane = copy.pane(carried);
        if (place == null || place.isHome() || pane == null || pane.isFloat() || pane.isMinimised()) {
            return Landing.UNSHOWN;
        }
        int number = place.workspaceNumber();
        TilingWorkspace after = copy.workspace(number);
        if (after == null) return Landing.UNSHOWN;
        Integer before = numberBefore.get(after);
        int page = before != null ? before : level;
        List<Frame> now = frames(copy, number, copyBook, metrics, room);
        // The giving edges are against the destination as it stands now, under its number before the drop.
        TilingWorkspace was = stack.workspace(page);
        List<Frame> then = was == null ? new ArrayList<Frame>() : frames(stack, page, book, metrics, room);
        long tile = PaneDrop.shownTabOf(copy, carried);
        Frame own = null;
        List<Frame> giving = new ArrayList<>();
        for (Frame f : now) {
            if (f.id == tile) {
                own = f;
                continue;
            }
            Frame old = find(then, f.id);
            if (old == null || !old.sameBox(f)) giving.add(f);
        }
        if (own == null) return Landing.UNSHOWN;
        int index = -1;
        int span = 0;
        int count = 0;
        int selected = -1;
        if (tab) {
            List<TilingPane> group = PaneDrop.groupOf(copy, carried);
            count = group.size();
            for (int i = 0; i < count; i++) {
                long id = group.get(i).id();
                if (travelling.contains(id)) {
                    if (index < 0) index = i;
                    span++;
                }
                if (id == tile) selected = i;
            }
            if (index < 0) count = 0;
        }
        return new Landing(false, page, number, own, index, span, count, selected, giving);
    }

    /**
     * Workspace {@code number} of {@code stack} as its page shows it ({@link ShownLayout}): one frame
     * per tile, by its shown pane, leaving out the panes folded away under the keyboard.
     */
    @NonNull
    static List<Frame> frames(@NonNull TilingStack stack, int number, @NonNull Map<TilingWorkspace, Windows.State> book,
                              @NonNull Windows.Metrics metrics, @NonNull ShownLayout.Room room) {
        TilingWorkspace workspace = stack.workspace(number);
        if (workspace == null) return new ArrayList<>();
        Windows.State state = PaneDrop.windowsOf(workspace, book, metrics);
        Windows.Arranged arranged = Windows.arrange(state, metrics);
        TilingPane full = stack.fullScreenPane(number);
        ShownLayout.Shown shown = ShownLayout.of(arranged, arranged.scroll, state.focused,
            state.front(metrics), ShownLayout.maximisedOf(workspace),
            full == null ? TilingStack.NO_PANE : full.id(), room);
        // Bare windows over the keyboard stand as the page draws them.
        ScrollingLayoutPolicy.Layout layout = full != null ? shown.layout
            : shown.overBare(Windows.bareWindows(state, metrics), metrics);
        // What of each pane shows: a pushed one is cut at its part's edge, as the page cuts it. One alone over
        // the room (full screen, maximised, over the keyboard) shows whole.
        boolean whole = full != null || shown.maxed != shown.row || (shown.covered != null && shown.covered.folded());
        Map<Long, Windows.Box> clips = whole ? new java.util.HashMap<Long, Windows.Box>()
            : shown.covered == null ? arranged.clips() : shown.covered.clips(arranged.clips());
        List<Frame> out = new ArrayList<>(layout.placements.size());
        for (ScrollingLayoutPolicy.Placement p : layout.frames().placements) {
            if (!shown.shows(p.paneId)) continue;
            Windows.Box clip = clips.get(p.paneId);
            float left = clip == null ? p.left : Math.max(p.left, clip.left);
            float top = clip == null ? p.top : Math.max(p.top, clip.top);
            float right = clip == null ? p.right : Math.min(p.right, clip.right);
            float bottom = clip == null ? p.bottom : Math.min(p.bottom, clip.bottom);
            if (left >= right || top >= bottom) continue;
            out.add(new Frame(p.paneId, left, top, right, bottom));
        }
        return out;
    }

    @Nullable
    private static Frame find(@NonNull List<Frame> frames, long id) {
        for (Frame f : frames) if (f.id == id) return f;
        return null;
    }
}
