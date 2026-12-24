package com.termux.app.place;

import androidx.annotation.NonNull;

import com.termux.app.chrome.ChromePolicy;
import com.termux.app.page.PageKind;

/**
 * The keyboard's container as a pure function of one snapshot (ADR 0011): how tall it is, the
 * margin under it, how far the content reaches under it, what a slide holds, and what Home's
 * floats are told. The activity gathers the {@link Input}, calls {@link #layout} once per geometry
 * pass and writes the {@link Result}; it does no arithmetic of its own.
 *
 * <p>Travel asks the same module for a page's rest ({@link #restReservationPx}).
 */
public final class KeyboardRoom {

    private KeyboardRoom() {}

    /** The gap a Floating card keeps from the screen's bottom edge, dp. */
    private static final float FLOATING_EDGE_GAP_DP = 6f;

    /** The gap under the container: the Floating card's, none while it is Docked, flush with the edge. */
    public static int edgeGapPx(boolean floating, float density) {
        return ChromePolicy.bottomEdgeGapPx(floating, Math.round(density * FLOATING_EDGE_GAP_DP));
    }

    /** Everything one pass is a function of. Filled once, then read. */
    public static final class Input {
        /** {@link #edgeGapPx} in the Style of the page the container is dressed for. */
        public final int edgeGapPx;
        /** The page the container is dressed for. */
        @NonNull public final PageKind page;
        public boolean keyboardShown;
        /** The in-app keyboard's reserved height, 0 while it is down. */
        public int keyboardHeightPx;
        /** The system keyboard's lift while it stands under the container. */
        public int imeLiftPx;
        /** An open keyboard floats over the place instead of shrinking it. */
        public boolean keyboardOverlays;
        /** The committed page is Home: everything at the bottom floats over its grid. */
        public boolean overHome;
        /** Home's keyboard is always on ({@link HomeKeyboardCover#liftsRows(PageKind, boolean)}). */
        public boolean homeKeyboardAlwaysOn;
        public int systemImeTakePx;
        /** A slide holds the content, and the reservation it was committed with. */
        public boolean travelHoldsContent;
        public int heldReservationPx;

        public Input(int edgeGapPx, @NonNull PageKind page) {
            this.edgeGapPx = edgeGapPx;
            this.page = page;
        }
    }

    /** The container for one pass. Worked out once, at construction, then read. */
    public static final class Result {
        /** The margin under the container: the edge gap plus the IME's lift. */
        public final int bottomMarginPx;
        /** The container's height; Home's floats are told this too. */
        public final int heightPx;
        public final boolean shown;
        /** How far the content reaches past the container's top, after Home and a slide's hold. */
        public final int contentOverlapPx;
        /** The same for a side rail on Home: what stands at the bottom and its margin. */
        public final int sideOverlapPx;
        /** How much of the system keyboard's take the content reaches past (Home only). */
        public final int homeImeReachPx;
        /** The room the container takes from the content. */
        public final int contentReservationPx;
        /** What Home's floats are told of the IME's push. */
        public final int homeFloatImePushPx;

        private Result(@NonNull Input in) {
            bottomMarginPx = marginPx(in.edgeGapPx, in.page, in.keyboardShown, in.imeLiftPx,
                in.homeKeyboardAlwaysOn);
            heightPx = Math.max(0, in.keyboardHeightPx);
            shown = in.keyboardShown;
            homeFloatImePushPx = in.systemImeTakePx
                + (in.keyboardShown ? Math.max(0, in.imeLiftPx) : 0);
            // On Home the keyboard, either one, floats over the grid, which keeps its whole height.
            int imeReachPx = in.overHome ? in.systemImeTakePx : 0;
            int overlapPx = KeyboardOverlayPolicy.overlapPx(in.overHome, heightPx,
                bottomMarginPx, KeyboardOverlayPolicy.contentOverlapPx(in.keyboardOverlays,
                    in.keyboardShown, in.keyboardHeightPx), imeReachPx);
            // A side rail on Home keeps its length under a keyboard that covers it.
            sideOverlapPx = KeyboardOverlayPolicy.overlapPx(true,
                HomeKeyboardCover.sideRailKeyboardPx(
                    HomeKeyboardCover.liftsRows(in.page, in.homeKeyboardAlwaysOn), heightPx),
                bottomMarginPx, 0, imeReachPx);
            // While the wall travels, the content keeps exactly the room it was committed with:
            // whatever the container grew by for the slide, the content reaches under it.
            if (in.travelHoldsContent) {
                overlapPx = PlaceChromeTravel.heldOverlapPx(heightPx, bottomMarginPx,
                    in.heldReservationPx);
                imeReachPx = 0;
            }
            contentOverlapPx = overlapPx;
            homeImeReachPx = imeReachPx;
            contentReservationPx = KeyboardOverlayPolicy.contentReservationPx(
                heightPx, bottomMarginPx, overlapPx);
        }
    }

    /**
     * The margin under the container: the edge gap, and the IME's lift while a keyboard is up on a
     * page whose bottom a keyboard lifts ({@link HomeKeyboardCover}).
     */
    private static int marginPx(int edgeGapPx, @NonNull PageKind page, boolean keyboardShown,
                                int imeLiftPx, boolean homeKeyboardAlwaysOn) {
        return (keyboardShown && HomeKeyboardCover.liftsRows(page, homeKeyboardAlwaysOn)
            ? imeLiftPx : 0) + edgeGapPx;
    }

    /** One pass of the keyboard's container. */
    @NonNull
    public static Result layout(@NonNull Input in) {
        return new Result(in);
    }

    /** What a page's rest reservation is read from. The Style is the page's own. */
    public static final class RestInput {
        /** {@link #edgeGapPx} in the page's own Style. */
        public final int edgeGapPx;
        /** The page whose rest it is. */
        @NonNull public final PageKind page;
        public int imeLiftPx;
        /** Whether the page wants its keyboard up, and how tall it stands. */
        public boolean keyboardShown;
        public int keyboardHeightPx;
        public boolean keyboardOverlays;
        /** Home's keyboard is always on ({@link HomeKeyboardCover#liftsRows(PageKind, boolean)}). */
        public boolean homeKeyboardAlwaysOn;

        public RestInput(int edgeGapPx, @NonNull PageKind page) {
            this.edgeGapPx = edgeGapPx;
            this.page = page;
        }
    }

    /**
     * The room {@code page}'s keyboard leaves the content at rest, built the way {@link #layout}
     * builds it: the keyboard when it is up and the margin under it. On Home it takes none.
     */
    public static int restReservationPx(@NonNull RestInput in) {
        return KeyboardOverlayPolicy.restReservationPx(in.page == PageKind.HOME, 0, 0,
            in.keyboardShown, in.keyboardOverlays, Math.max(0, in.keyboardHeightPx),
            marginPx(in.edgeGapPx, in.page, in.keyboardShown, in.imeLiftPx,
                in.homeKeyboardAlwaysOn));
    }
}
