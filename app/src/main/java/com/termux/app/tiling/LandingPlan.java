package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.navigation.NavigationDrop;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where a carried window lands if it is let go now: the landing frame (spec
 * {@code project-docs/active/landing-frame-2026-12-07.md}). The drop is run by {@link WindowDrop},
 * the code the real drop runs, on a copy of the stack and its bays, and the copy is laid out by
 * {@link Bays#arrange} as the desktop lays out its pages, so the frame shown and the frame the drop
 * gives are one number. Worked out once per change of landing place, never per move.
 *
 * <p>Rectangles are in the landing Workspace's strip coordinates, as its layout places frames.
 * Keyboard folding, a maximised window and full screen change the frames the desktop shows after
 * the layout; the plan gives the row's frames.
 *
 * <p>Pure: no Android views.
 */
public final class LandingPlan {

    private LandingPlan() {}

    /** One window's frame after the drop, in strip coordinates. */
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

    /** The answer: home, or the frame the carried window takes on Workspace {@link #level}. */
    public static final class Landing {
        /** Nothing lands: the carried window stays on its own slot. */
        public static final Landing HOME = new Landing(true, 0, null, -1, 0, new ArrayList<Frame>());

        public final boolean home;
        public final int level;
        /**
         * The tile the carried window stands in after the drop: its own frame, or for a tab join the
         * whole group's, which keeps its size. Null for home.
         */
        @Nullable public final Frame frame;
        /** Joined as a tab: its place in the group's tabs and their count after the drop; -1 otherwise. */
        public final int tabIndex;
        public final int tabCount;
        /** The windows that shrink or move for it, at their new frames; the carried tile not among them. */
        @NonNull public final List<Frame> giving;

        Landing(boolean home, int level, @Nullable Frame frame, int tabIndex, int tabCount, @NonNull List<Frame> giving) {
            this.home = home;
            this.level = level;
            this.frame = frame;
            this.tabIndex = tabIndex;
            this.tabCount = tabCount;
            this.giving = giving;
        }

        /** Whether it joins a tab group: the frame is the group's and a tab shape shows where it sits. */
        public boolean isTab() {
            return tabIndex >= 0;
        }
    }

    /**
     * Where {@code carried} lands when let go as {@code drop} on the page of Workspace {@code level}
     * of {@code stack}, whose Workspaces were last laid out as {@code book} says in {@code metrics}.
     * {@code fromHeader}: the carry began on a header ({@link WindowDrop#dropFromHeader}, a whole
     * window when {@code wholeGroup}, a tab going in before {@code slot}); otherwise the navigation
     * drop ({@link WindowDrop#dropWindow}, then the window takes focus as the desktop gives it).
     * Neither {@code stack} nor {@code book} is changed.
     */
    @NonNull
    public static Landing plan(@NonNull TilingStack stack, @NonNull Map<TilingWorkspace, Bays.State> book,
                               @NonNull Bays.Metrics metrics, long carried, boolean fromHeader, boolean wholeGroup,
                               int level, @Nullable NavigationDrop.Drop drop, int slot) {
        if (drop == null || drop.type == NavigationDrop.Type.NONE || stack.window(carried) == null) return Landing.HOME;
        TilingStack copy;
        try {
            copy = TilingStack.fromJson(stack.toJson());
        } catch (TilingStack.SavedFormException | RuntimeException e) {
            return Landing.HOME;
        }
        Map<TilingWorkspace, Bays.State> copyBook = new IdentityHashMap<>();
        for (int n = 1; n <= stack.workspaceCount(); n++) {
            TilingWorkspace own = stack.workspace(n);
            TilingWorkspace twin = copy.workspace(n);
            Bays.State state = own == null ? null : book.get(own);
            if (twin != null && state != null) copyBook.put(twin, state);
        }
        boolean changed = fromHeader
            ? WindowDrop.dropFromHeader(copy, copyBook, metrics, carried, wholeGroup, level, drop, slot)
            : WindowDrop.dropWindow(copy, copyBook, metrics, carried, level, drop);
        if (!changed) return Landing.HOME;
        if (!fromHeader && copy.window(carried) != null) copy.focusWindow(carried);
        return landingIn(stack, book, copy, copyBook, metrics, carried);
    }

    /** The carried window's frame and the frames that changed, {@code copy} being the stack after the drop. */
    @NonNull
    private static Landing landingIn(@NonNull TilingStack stack, @NonNull Map<TilingWorkspace, Bays.State> book,
                                     @NonNull TilingStack copy, @NonNull Map<TilingWorkspace, Bays.State> copyBook,
                                     @NonNull Bays.Metrics metrics, long carried) {
        Place place = copy.placeOf(carried);
        TilingWindow window = copy.window(carried);
        if (place == null || place.isHome() || window == null || window.isFloat() || window.isMinimised()) {
            return Landing.HOME;
        }
        int number = place.workspaceNumber();
        TilingWorkspace after = copy.workspace(number);
        if (after == null) return Landing.HOME;
        List<Frame> now = frames(after, copyBook, metrics);
        TilingWorkspace before = stack.workspace(number);
        List<Frame> was = before == null ? new ArrayList<Frame>() : frames(before, book, metrics);
        long tile = WindowDrop.shownTabOf(copy, carried);
        List<TilingWindow> group = WindowDrop.groupOf(copy, carried);
        Frame own = null;
        List<Frame> giving = new ArrayList<>();
        for (Frame f : now) {
            if (f.id == tile) {
                own = f;
                continue;
            }
            Frame old = find(was, f.id);
            if (old == null || !old.sameBox(f)) giving.add(f);
        }
        if (own == null) return Landing.HOME;
        int index = -1;
        int count = 0;
        if (group.size() > 1) {
            count = group.size();
            for (int i = 0; i < count; i++) if (group.get(i).id() == carried) index = i;
        }
        return new Landing(false, number, own, index, index < 0 ? 0 : count, giving);
    }

    /** {@code workspace}'s windows as the desktop lays them out: one frame per tile, by its shown window. */
    @NonNull
    static List<Frame> frames(@NonNull TilingWorkspace workspace, @NonNull Map<TilingWorkspace, Bays.State> book,
                              @NonNull Bays.Metrics metrics) {
        Bays.Arranged arranged = Bays.arrange(WindowDrop.baysOf(workspace, book, metrics), metrics);
        List<Frame> out = new ArrayList<>(arranged.placed.size());
        for (Bays.Placed p : arranged.placed) out.add(new Frame(p.id, p.left, p.top, p.right, p.bottom));
        return out;
    }

    @Nullable
    private static Frame find(@NonNull List<Frame> frames, long id) {
        for (Frame f : frames) if (f.id == id) return f;
        return null;
    }
}
