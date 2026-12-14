package com.termux.app.terminal;

import androidx.annotation.NonNull;

/**
 * Where the palette stands when the Trmx control bar's search opens it: in what the bar and the
 * keyboards leave free. Above a bar in a row (and above the keyboard and the extra keys when they
 * stand over it); beside a rail, on the side it does not take. The glass grows up from just above
 * them with its keycap strip under it, no wider than the sheets' measure and centred in the room.
 * Pure: host coordinates in, the room out.
 */
final class CommandPaletteBarRoom {

    /** The open glass's sides. */
    final float left;
    final float right;
    /** Where the glass ends: its keycap strip hangs below, above the bar and the keyboard. */
    final float anchor;
    /** The highest its top may rise. */
    final float top;
    /** The free room, in which taps belong to the palette; outside it they reach the bar and keys. */
    final float freeLeft;
    final float freeRight;
    final float freeBottom;

    private CommandPaletteBarRoom(float left, float right, float anchor, float top, float freeLeft,
                                  float freeRight, float freeBottom) {
        this.left = left;
        this.right = right;
        this.anchor = anchor;
        this.top = top;
        this.freeLeft = freeLeft;
        this.freeRight = freeRight;
        this.freeBottom = freeBottom;
    }

    /**
     * The room in a host {@code hostWidth} wide whose page runs from {@code roomTop} to
     * {@code roomBottom}. The bar's {@code barLeft}, {@code barTop} and {@code barRight} are NaN when
     * it is not shown, {@code keysTop} when no keyboard or extra keys stand up.
     */
    @NonNull
    static CommandPaletteBarRoom of(float hostWidth, float roomTop, float roomBottom, float barLeft,
                                    float barTop, float barRight, float keysTop, float insetPx,
                                    float stripReservePx, float maxWidthPx) {
        return of(hostWidth, roomTop, roomBottom, barLeft, barTop, barRight, keysTop, insetPx, insetPx,
            stripReservePx, maxWidthPx);
    }

    /**
     * The same with the sides {@code sideInsetPx} in ({@link #sideInsetPx}) and the top
     * {@code topInsetPx} under the room's top.
     */
    @NonNull
    static CommandPaletteBarRoom of(float hostWidth, float roomTop, float roomBottom, float barLeft,
                                    float barTop, float barRight, float keysTop,
                                    float sideInsetPx, float topInsetPx, float stripReservePx,
                                    float maxWidthPx) {
        float insetPx = sideInsetPx;
        float freeLeft = 0f;
        float freeRight = hostWidth;
        float freeBottom = roomBottom;
        if (!Float.isNaN(barLeft) && !Float.isNaN(barRight) && !Float.isNaN(barTop)) {
            if (barRight - barLeft < hostWidth / 2f) {
                // A rail: the glass stands beside it.
                if ((barLeft + barRight) / 2f < hostWidth / 2f) freeLeft = Math.max(freeLeft, barRight);
                else freeRight = Math.min(freeRight, barLeft);
            } else {
                freeBottom = Math.min(freeBottom, barTop);
            }
        }
        if (!Float.isNaN(keysTop)) freeBottom = Math.min(freeBottom, keysTop);
        float left = freeLeft + insetPx;
        float right = freeRight - insetPx;
        if (right - left > maxWidthPx) {
            float middle = (freeLeft + freeRight) / 2f;
            left = middle - maxWidthPx / 2f;
            right = middle + maxWidthPx / 2f;
        }
        if (right <= left) right = left + 1f;
        float top = roomTop + topInsetPx;
        float anchor = Math.max(top + 1f, freeBottom - stripReservePx);
        return new CommandPaletteBarRoom(left, right, anchor, top, freeLeft, freeRight, freeBottom);
    }

    /**
     * The top of the room the glass may rise to, in the host's coordinates: under Android's status
     * bar and cutout ({@code underStatusPx}), and under the Dock's top row where it stands
     * ({@code topBarBottomPx}, NaN when it does not). A taller Dock lifts the glass's foot, so
     * without this its top reached the top row.
     */
    static float roomTopPx(float underStatusPx, float topBarBottomPx) {
        if (Float.isNaN(topBarBottomPx)) return underStatusPx;
        return Math.max(underStatusPx, topBarBottomPx);
    }

    /**
     * The glass's side gap: under Trmx ({@code marginPx} not NaN) the drawer's and the palette's
     * one {@link com.termux.app.launcher.drawer.SheetSideGap} (Margin, never less than the Dock's
     * air beside the bar at {@code barLeft}..{@code barRight}); else {@code fallbackPx}.
     */
    static float sideInsetPx(float marginPx, float hostWidth, float barLeft, float barRight,
                             float fallbackPx) {
        if (Float.isNaN(marginPx)) return fallbackPx;
        return com.termux.app.launcher.drawer.SheetSideGap.px(marginPx,
            com.termux.app.launcher.drawer.SheetSideGap.dockAirPx(hostWidth, barLeft, barRight));
    }

    /**
     * In the bar's glass, how far above the bar's row (its top at {@code barRowTop}) the palette's
     * content ends: the rows standing between them (see {@link #of}) keep their place inside the
     * bar's outline and the content stands on top of them. 0 when nothing stands between.
     */
    float liftAbove(float barRowTop) {
        if (Float.isNaN(barRowTop)) return 0f;
        return Math.max(0f, barRowTop - freeBottom);
    }

    /**
     * The height the bar's morph is asked for while the content ends {@code liftPx} above its row
     * ({@link #liftAbove}): the content's {@link #heightFor} with the lift beneath it; nothing when
     * shut.
     */
    static float morphHeightFor(boolean open, float chromePx, float wantedResultsPx, float capPx,
                                float roomPx, float liftPx) {
        if (!open) return 0f;
        return heightFor(true, chromePx, wantedResultsPx, capPx, roomPx) + Math.max(0f, liftPx);
    }

    /**
     * Where the top of a keyboard or dock view will stand once the bottom stack has settled, from
     * where it is drawn now: the stack slides in on its translation when the keyboard is raised,
     * and a layout pass cannot see that, so a reading taken mid-slide stood the glass over the
     * keys (night 2026-12-04). Only the keyboard reveal's remaining travel is taken off, never the
     * stack's whole translation (a system IME's lift is part of where it settles); with the
     * keyboard down the stack's translation is its rest (the dock stays above the sunk keys).
     */
    static float settledTopPx(float drawnTopPx, float keyboardTravelPx, boolean keyboardUp) {
        if (Float.isNaN(drawnTopPx)) return drawnTopPx;
        return keyboardUp ? drawnTopPx - Math.max(0f, keyboardTravelPx) : drawnTopPx;
    }

    /** The query line's pill radius, as the design draws it. */
    static final float QUERY_PILL_DP = 24f;

    /**
     * How far the palette's content stands inside the bar's outline on its sides and top: the bar's
     * own padding, or more when the outline's corner is rounder than the query pill's and the pill's
     * corner would poke out of it (a pill of radius {@code pillPx} in a corner of radius
     * {@code cornerPx} clears it once {@code (corner - pill) * (1 - 1/sqrt 2)} in). The bottom needs
     * none: the content ends on the bar's row, square or round.
     */
    static float contentInsetPx(float padPx, float cornerPx, float pillPx) {
        float pad = Math.max(0f, padPx);
        if (cornerPx <= pillPx) return pad;
        return Math.max(pad, (cornerPx - pillPx) * (1f - (float) Math.sqrt(0.5)));
    }

    /**
     * The height the palette hands the bar's morph ({@code ControlBar.setPalette}): nothing when
     * shut, else the query line plus the results' wanted height up to {@code cap}, never past the
     * {@code room} above the bar's row, and never less than the query line. The morph retargets to
     * it; nothing is laid out per keystroke.
     */
    static float heightFor(boolean open, float chromePx, float wantedResultsPx, float capPx,
                           float roomPx) {
        if (!open) return 0f;
        float wanted = chromePx + Math.max(0f, wantedResultsPx);
        return Math.min(Math.max(0f, roomPx), Math.max(chromePx, Math.min(capPx, wanted)));
    }
}
