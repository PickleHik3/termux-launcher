package com.termux.app.place;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.place.PlaceLayout.Edge;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What stands on each edge of a place and in what order, and where a lifted bar may be dropped.
 * Pure and view-free: an edge is a stack, and {@link #stack} lists what is on it outermost first.
 * Every element draws on the edge its own slot names, so a row moved on its own leaves the letters
 * where they stood.
 */
public final class EdgeStackPolicy {

    private EdgeStackPolicy() {}

    // ---------------------------------------------------------------- values

    /**
     * One place a lifted element may be dropped: an edge, and the position in that edge's stack
     * the drop would give it — {@code 0} outermost, {@code stack().size()} innermost.
     *
     * <p>{@code hideAllowed} is the element's own rule rather than the drop's, so it reads the
     * same on every drop of one call; it is carried here so a caller hit-testing drops has the
     * whole answer in one place.
     */
    public static final class Drop {
        @NonNull public final Edge edge;
        public final int index;
        public final boolean hideAllowed;
        /**
         * A gap among the bands under the keyboard rather than over it; {@link #index} then counts
         * within that group, 0 outermost. Only ever on the bottom edge.
         */
        public final boolean underKeyboard;

        public Drop(@NonNull Edge edge, int index, boolean hideAllowed) {
            this(edge, index, hideAllowed, false);
        }

        public Drop(@NonNull Edge edge, int index, boolean hideAllowed, boolean underKeyboard) {
            this.edge = edge;
            this.index = Math.max(0, index);
            this.hideAllowed = hideAllowed;
            this.underKeyboard = underKeyboard && edge == Edge.BOTTOM;
        }

        @Override public boolean equals(@Nullable Object other) {
            if (this == other) return true;
            if (!(other instanceof Drop)) return false;
            Drop that = (Drop) other;
            return index == that.index && hideAllowed == that.hideAllowed && edge == that.edge
                && underKeyboard == that.underKeyboard;
        }

        @Override public int hashCode() {
            return ((edge.hashCode() * 31 + index) * 31 + (hideAllowed ? 1 : 0)) * 31
                + (underKeyboard ? 1 : 0);
        }

        @NonNull @Override public String toString() {
            return "Drop{" + edge + (underKeyboard ? "(under keyboard)" : "") + "#" + index
                + (hideAllowed ? ",hideable" : "") + "}";
        }
    }

    // ---------------------------------------------------------------- the stack

    /**
     * The edge an element draws on: its own slot's, for every element. The alphabets index riding
     * the pinned apps row is the two of them holding the same edge, not the row carrying the index
     * about, so nothing is derived here any more.
     */
    @NonNull
    public static Edge edgeOf(@NonNull PlaceLayout layout, @NonNull Element element) {
        return layout.slot(element).edge;
    }

    /** Whether an element is on screen at all: hidden puts it away, and nothing else does. */
    public static boolean isShown(@NonNull PlaceLayout layout, @NonNull Element element) {
        return !layout.slot(element).hidden;
    }

    /**
     * Whether an element takes a band on its edge: shown, and not the alphabets index standing as
     * its pull tab ({@link PlaceLayout#azTab}), which is on screen but claims nothing, so it is in
     * no stack, costs the content no inset and puts nothing on the dock.
     */
    public static boolean claimsBand(@NonNull PlaceLayout layout, @NonNull Element element) {
        return isShown(layout, element) && !(element == Element.AZ && layout.azTab);
    }

    /**
     * Whether an element stands under the keyboard: on the bottom edge, on the keyboard's far side
     * from the canvas. Only the dock's own rows may ({@link Element#underKeyboardAllowed}).
     */
    public static boolean standsUnderKeyboard(@NonNull PlaceLayout layout,
                                              @NonNull Element element) {
        Slot slot = layout.slot(element);
        return slot.underKeyboard && slot.edge == Edge.BOTTOM && element.underKeyboardAllowed();
    }

    /**
     * What stands on one edge, outermost first. Ties in {@code order} — two elements can hold the
     * same number, since each keeps its own — are broken by {@link Element#defaultOrder}, so the
     * answer never depends on which element was asked about first.
     *
     * <p>Along the bottom the bands under the keyboard come first, being nearer the screen's edge,
     * each side in its own order. With the keyboard down that is simply the edge's one stack; with
     * it up, {@link #underKeyboard} and {@link #overKeyboard} are the two sides of it.
     */
    @NonNull
    public static List<Element> stack(@NonNull PlaceLayout layout, @NonNull Edge edge) {
        List<Element> on = new ArrayList<>(4);
        for (Element element : Element.values()) {
            if (!claimsBand(layout, element)) continue;
            if (edgeOf(layout, element) != edge) continue;
            on.add(element);
        }
        Collections.sort(on, (a, b) -> {
            int bySide = Boolean.compare(standsUnderKeyboard(layout, b),
                standsUnderKeyboard(layout, a));
            if (bySide != 0) return bySide;
            int byOrder = Integer.compare(orderOf(layout, a, edge), orderOf(layout, b, edge));
            if (byOrder != 0) return byOrder;
            int byDefault = Integer.compare(a.defaultOrder(edge), b.defaultOrder(edge));
            return byDefault != 0 ? byDefault : Integer.compare(a.ordinal(), b.ordinal());
        });
        return Collections.unmodifiableList(on);
    }

    /** The bottom edge's bands under the keyboard, outermost first; none in the shipped layout. */
    @NonNull
    public static List<Element> underKeyboard(@NonNull PlaceLayout layout) {
        return keyboardSide(layout, true);
    }

    /** The bottom edge's bands over the keyboard, outermost first: all of them, as shipped. */
    @NonNull
    public static List<Element> overKeyboard(@NonNull PlaceLayout layout) {
        return keyboardSide(layout, false);
    }

    @NonNull
    private static List<Element> keyboardSide(@NonNull PlaceLayout layout, boolean under) {
        List<Element> side = new ArrayList<>(4);
        for (Element element : stack(layout, Edge.BOTTOM))
            if (standsUnderKeyboard(layout, element) == under) side.add(element);
        return Collections.unmodifiableList(side);
    }

    /**
     * Where an element sits in the stack of the edge it draws on: its own slot's number. Asked
     * about an edge the element does not hold, it answers with the band it would take there, which
     * is what a caller previewing a drop reads.
     */
    public static int orderOf(@NonNull PlaceLayout layout, @NonNull Element element,
                              @NonNull Edge edge) {
        Slot slot = layout.slot(element);
        return slot.edge == edge ? slot.order : element.defaultOrder(edge);
    }

    /**
     * Where a side stack's bands end above its bottom, while the canvas reaches down under the
     * bottom stack (as on a Home page): by exactly that reach — the bottom
     * stack and the margin under it, {@code KeyboardOverlayPolicy.overlapPx} — so a side column
     * (the A&#8211;Z rail in landscape on Home) ends above the dock with the frame's own gap, as
     * it does on the Terminal, where the dock takes its own row below the canvas and every side
     * column stops above it. The dock keeps the whole width either way. 0 for an empty side and
     * wherever the dock does not overlay.
     *
     * @param bottomReachPx how far the canvas reaches under the bottom stack: its height plus the
     *     margin under it, the keyboard included while it is up on Home
     */
    public static int sideStackBottomInsetPx(@NonNull PlaceLayout layout, @NonNull Edge side,
                                             boolean dockOverlays, int bottomReachPx) {
        if (!dockOverlays || !side.isOnSide() || stack(layout, side).isEmpty()) return 0;
        return Math.max(0, bottomReachPx);
    }

    // ---------------------------------------------------------------- drop targets

    /**
     * Everywhere one element may be dropped. Every edge is offered in both orientations: a column
     * down the side of a portrait screen is allowed now, and a canvas too narrow for one is the
     * editor's to warn about rather than the model's to refuse.
     *
     * <p>{@code orientation} is part of the question by design — every arrangement value is scoped
     * to a place and an orientation, and the editor asks per orientation — even though no edge is
     * currently withheld for it.
     *
     * <p>The alphabets index riding the pinned apps row is offered the same edges as anything
     * else: riding is the two of them sharing an edge, so the drag that takes the index off the
     * row is a drop on another edge, and the drag that puts it back is a drop on the row's. An
     * element already standing on an edge does not count itself when the indices for that edge are
     * counted, since a drop there is a move within the stack.
     */
    @NonNull
    public static List<Drop> targets(@NonNull PlaceLayout layout, @NonNull Element element,
                                     @NonNull PlaceOrientation orientation) {
        List<Drop> drops = new ArrayList<>(16);
        boolean hideAllowed = element.hideAllowed();
        for (Edge edge : Edge.values()) {
            // Along the bottom these are the gaps over the keyboard. The ones under it are asked
            // for on their own (underKeyboardTargets), since the keyboard stands between them.
            List<Element> on = edge == Edge.BOTTOM ? overKeyboard(layout) : stack(layout, edge);
            int slots = on.contains(element) ? on.size() - 1 : on.size();
            for (int index = 0; index <= slots; index++) {
                drops.add(new Drop(edge, index, hideAllowed));
            }
        }
        return Collections.unmodifiableList(drops);
    }

    /**
     * The gaps under the keyboard one element may be dropped in: one outside the outermost band
     * standing there, one between each pair and one against the keyboard, or the one gap a bare
     * side has. None for an element that may not stand there.
     */
    @NonNull
    public static List<Drop> underKeyboardTargets(@NonNull PlaceLayout layout,
                                                  @NonNull Element element) {
        if (!element.underKeyboardAllowed())
            return Collections.emptyList();
        List<Element> on = underKeyboard(layout);
        int slots = on.contains(element) ? on.size() - 1 : on.size();
        List<Drop> drops = new ArrayList<>(slots + 1);
        for (int index = 0; index <= slots; index++)
            drops.add(new Drop(Edge.BOTTOM, index, element.hideAllowed(), true));
        return Collections.unmodifiableList(drops);
    }

    // ---------------------------------------------------------------- what a drop leaves behind

    /**
     * The arrangement one drop leaves: {@code element} standing on {@code edge} at {@code index},
     * and every band on that edge numbered from the screen edge inwards. The editor previews a
     * drag with this and writes the slots it changed; a caller wanting one band moved without
     * disturbing the rest asks {@link PlaceLayout#withSlot} itself.
     *
     * <p>Orders are per element and not allocated — two elements may hold the same number, and
     * {@link #stack} breaks the tie with {@link Element#defaultOrder} — so a drop that re-orders
     * an edge has to write every band on it rather than only the one that moved.
     *
     * <p>An alphabets index riding the pinned apps row is a band of that edge like any other here.
     * Re-ordering the edge they share re-numbers both, and dropping the row alone on another edge
     * leaves the index on the one it holds — it stops riding and stands there with a bar of its
     * own, which is what dragging one bar and not the other asks for. Dropping the index back on
     * the row's edge is what puts it under the row again.
     */
    @NonNull
    public static PlaceLayout withDrop(@NonNull PlaceLayout layout, @NonNull Element element,
                                       @NonNull Edge edge, int index) {
        return withDrop(layout, element, edge, index, false);
    }

    /**
     * As {@link #withDrop(PlaceLayout, Element, Edge, int)}, on either side of the keyboard. Along
     * the bottom the two sides are numbered apart, each from the screen edge inwards, so a drop
     * re-numbers only the side it landed on and the other keeps what it had. An element that may
     * not stand under the keyboard lands over it. A drop that leaves the edge's bands in the order
     * they stood in changes nothing: the numbers are kept, gaps and all (an edge that once held a
     * band the layout no longer has keeps its numbering).
     */
    @NonNull
    public static PlaceLayout withDrop(@NonNull PlaceLayout layout, @NonNull Element element,
                                       @NonNull Edge edge, int index, boolean underKeyboard) {
        boolean under = underKeyboard && edge == Edge.BOTTOM && element.underKeyboardAllowed();
        List<Element> before = edge != Edge.BOTTOM ? stack(layout, edge)
            : under ? underKeyboard(layout) : overKeyboard(layout);
        List<Element> stack = new ArrayList<>(before);
        stack.remove(element);
        stack.add(Math.max(0, Math.min(index, stack.size())), element);
        if (stack.equals(before)) return layout;
        PlaceLayout next = layout;
        for (int order = 0; order < stack.size(); order++)
            next = next.withSlot(stack.get(order), new Slot(false, edge, order, under));
        return next;
    }

    /**
     * The arrangement putting one element away leaves. It keeps the edge and the position it would
     * come back to. An element that may not hide ({@link Element#hideAllowed}) is left as it is;
     * none refuses today.
     */
    @NonNull
    public static PlaceLayout withAway(@NonNull PlaceLayout layout, @NonNull Element element) {
        if (!element.hideAllowed()) return layout;
        return layout.withSlot(element, layout.slot(element).withHidden(true));
    }
}
