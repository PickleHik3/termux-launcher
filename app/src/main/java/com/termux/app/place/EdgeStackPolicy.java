package com.termux.app.place;

import androidx.annotation.NonNull;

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

}
