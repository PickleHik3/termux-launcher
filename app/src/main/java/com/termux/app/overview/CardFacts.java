package com.termux.app.overview;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * What a card of Overview is drawn from: the layout of its panes, never a view or a bitmap. Pure
 * data, filled once when Overview opens and dropped when it closes.
 */
public final class CardFacts {

    private CardFacts() { }

    /** A node of a pane's pane tree: a {@link Pane} or a {@link Split}. */
    public abstract static class Node { }

    /** One pane of a Workspace window. */
    public static final class Pane extends Node {
        /** The focused pane of its window. */
        public final boolean active;

        public Pane(boolean active) {
            this.active = active;
        }
    }

    /** Two children side by side or stacked, sharing the room by weight. */
    public static final class Split extends Node {
        /** Side by side (the first child on the left) when true, else stacked (first on top). */
        public final boolean sideBySide;
        public final float weightA;
        public final float weightB;
        @NonNull public final Node a;
        @NonNull public final Node b;

        public Split(boolean sideBySide, float weightA, float weightB, @NonNull Node a,
                     @NonNull Node b) {
            this.sideBySide = sideBySide;
            this.weightA = weightA;
            this.weightB = weightB;
            this.a = a;
            this.b = b;
        }
    }

    /** A pane floating over the tiles, by fractions (0..1) of the window. */
    public static final class Floating {
        @NonNull public final Pane pane;
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;

        public Floating(@NonNull Pane pane, float left, float top, float right, float bottom) {
            this.pane = pane;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }
    }

    /** A Workspace window: its tiled tree and its floats. A null root is a window with no panes. */
    public static final class Workspace {
        @Nullable public final Node root;
        @NonNull public final List<Floating> floats;

        public Workspace(@Nullable Node root, @Nullable List<Floating> floats) {
            this.root = root;
            this.floats = floats == null ? Collections.emptyList() : floats;
        }

        /** The tiles and floats drawn. */
        int paneCount() {
            return floats.size() + (root == null ? 0 : count(root));
        }

        private static int count(@NonNull Node node) {
            return node instanceof Split ? count(((Split) node).a) + count(((Split) node).b) : 1;
        }
    }

    /** Whether {@code a} and {@code b} draw the same Workspace. */
    static boolean alike(@Nullable Workspace a, @Nullable Workspace b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (!alike(a.root, b.root) || a.floats.size() != b.floats.size()) return false;
        for (int i = 0; i < a.floats.size(); i++) {
            Floating f = a.floats.get(i);
            Floating g = b.floats.get(i);
            if (f.left != g.left || f.top != g.top || f.right != g.right || f.bottom != g.bottom
                || !alike(f.pane, g.pane)) return false;
        }
        return true;
    }

    private static boolean alike(@Nullable Node a, @Nullable Node b) {
        if (a == b) return true;
        if (a instanceof Pane && b instanceof Pane) return ((Pane) a).active == ((Pane) b).active;
        if (!(a instanceof Split) || !(b instanceof Split)) return false;
        Split one = (Split) a;
        Split two = (Split) b;
        return one.sideBySide == two.sideBySide && one.weightA == two.weightA && one.weightB == two.weightB
            && alike(one.a, two.a) && alike(one.b, two.b);
    }
}
