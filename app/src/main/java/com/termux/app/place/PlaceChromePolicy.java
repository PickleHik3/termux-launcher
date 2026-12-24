package com.termux.app.place;

import androidx.annotation.NonNull;

import com.termux.app.place.PlaceLayout.Edge;

/**
 * Turns a resolved {@link PlaceLayout} into the handful of booleans the chrome is built from: which
 * dock rows are shown and whether the pinned apps stand in a rail. Pure, so the derivation can be read and tested in one place instead of being spelled
 * out again at every call site.
 *
 * <p>Every answer here is read off {@link EdgeStackPolicy}, which is the whole truth about what
 * stands where. Nothing derives a placement from the old three-way row model any more, which is
 * what used to fold a bar standing on the top edge into the bottom one.
 */
public final class PlaceChromePolicy {

    private PlaceChromePolicy() {}

    /** The edge the pinned apps stand on. */
    @NonNull
    public static Edge appsEdge(@NonNull PlaceLayout layout) {
        return EdgeStackPolicy.edgeOf(layout, Element.APPS);
    }

    /**
     * The alphabets row as a band of its own on its edge. With an apps row to ride the matches
     * land in that row; without one they ride a floating strip above the letters.
     */
    public static boolean azRowShown(@NonNull PlaceLayout layout) {
        return EdgeStackPolicy.claimsBand(layout, Element.AZ);
    }

    /**
     * The alphabets index standing as its pull tab (the Dock card's A–Z Show, Pull tab): a tab
     * on the screen's edge that brings the letters out over the content while it is held. It
     * never rides the apps row, so its matches ride the floating strip.
     */
    public static boolean azTabShown(@NonNull PlaceLayout layout) {
        return EdgeStackPolicy.isShown(layout, Element.AZ) && layout.azTab;
    }

    /**
     * Whether the index is on screen in either form, a band or the pull tab, which is what keeps
     * the scrub, the catalogue and the letters' ink alive.
     */
    public static boolean azIndexShown(@NonNull PlaceLayout layout) {
        return EdgeStackPolicy.isShown(layout, Element.AZ);
    }

    /**
     * The edge the alphabets bar draws on: the one it is stored on, always. Riding the pinned apps
     * row is the two of them sharing an edge rather than the row carrying the index around, so
     * there is nothing left here to override — a row moved to another edge leaves the index where
     * the user left it, and the index joins it again by being dropped on the same edge.
     */
    @NonNull
    public static Edge azBarEdge(@NonNull PlaceLayout layout) {
        return layout.slot(Element.AZ).edge;
    }

}
