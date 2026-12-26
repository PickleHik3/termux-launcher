package com.termux.app.place;

import androidx.annotation.NonNull;

import com.termux.app.page.PageKind;
import com.termux.app.wall.PaneWallPolicy;

/**
 * The one owner of "does the keyboard lift what stands on this page", and of the numbers that
 * follow from it (#309). On Home the keyboard, the in-app one in any form or the system's, covers
 * what it reaches and moves nothing. On every other page the page's bottom rides it.
 *
 * <p>Pure, so the answers are tested without a window.
 */
public final class HomeKeyboardCover {

    private HomeKeyboardCover() {}

    /**
     * Whether a keyboard lifts the rows {@code page} stands, for a Home whose keyboard is raised
     * on demand: every page but Home. Same as {@link #liftsRows(PageKind, boolean)} with
     * {@code false}.
     */
    public static boolean liftsRows(@NonNull PageKind page) {
        return liftsRows(page, false);
    }

    /**
     * Whether a keyboard lifts the rows {@code page} stands. Every page but Home does. A Home
     * whose keyboard is always on ({@code homeKeyboardAlwaysOn}) keeps the dock riding it, as
     * before #309: the cover applies only when Home's keyboard is raised on demand.
     */
    public static boolean liftsRows(@NonNull PageKind page, boolean homeKeyboardAlwaysOn) {
        return homeKeyboardAlwaysOn || !PaneWallPolicy.isHomePlace(page);
    }

    /**
     * How much of a keyboard {@code keyboardPx} tall the rails on Home's side edges end above: all
     * of it where the keyboard lifts the rows, none where it covers them. On Home the keyboard is
     * an overlay owned by its page (the 2026-11-25 decision on the crossing rule's Q1): it covers
     * the dock and what stands under it and changes no other element's rest, so a side A–Z bar
     * keeps its length under it.
     */
    public static int sideRailKeyboardPx(boolean lifts, int keyboardPx) {
        return lifts ? Math.max(0, keyboardPx) : 0;
    }

    /**
     * How far the container is drawn back down on Home so the system keyboard does not raise it:
     * the root's padding by the keyboard ({@code systemImeTakePx}), the stack's margin lift
     * ({@code marginImeLiftPx}) and the ride's animated offset ({@code rideOffsetPx}), which
     * together are what raises it. 0 for a page whose rows the keyboard lifts.
     */
    public static float imeStandPx(boolean lifts, int systemImeTakePx, int marginImeLiftPx,
                                   float rideOffsetPx) {
        if (lifts) return 0f;
        return Math.max(0f, systemImeTakePx + marginImeLiftPx + rideOffsetPx);
    }
}
