package com.termux.app.terminal;

import androidx.annotation.NonNull;

/**
 * Where the palette stands when the Trmx control bar's search opens it: in what the bar and the
 * keyboards leave free. A bar in a row gives it its place (the Dock steps aside while it is open,
 * so the card stands on the keys, not on the Dock); beside a rail, on the side it does not take.
 * The card grows up from just above them, inset from the sides by the sheets' gap.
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
     * {@code roomBottom}. The bar's {@code barLeft}, {@code barTop}, {@code barRight} and
     * {@code barBottom} are NaN when it is not shown ({@code barBottom} alone when unknown: the room
     * then ends on the bar's top), {@code keysTop} when no keyboard or extra keys stand up.
     */
    @NonNull
    static CommandPaletteBarRoom of(float hostWidth, float roomTop, float roomBottom, float barLeft,
                                    float barTop, float barRight, float barBottom, float keysTop,
                                    float insetPx, float stripReservePx, float maxWidthPx) {
        return of(hostWidth, roomTop, roomBottom, barLeft, barTop, barRight, barBottom, keysTop,
            insetPx, insetPx, stripReservePx, maxWidthPx);
    }

    /**
     * The same with the sides {@code sideInsetPx} in ({@link #sideInsetPx}) and the top
     * {@code topInsetPx} under the room's top.
     */
    @NonNull
    static CommandPaletteBarRoom of(float hostWidth, float roomTop, float roomBottom, float barLeft,
                                    float barTop, float barRight, float barBottom, float keysTop,
                                    float sideInsetPx, float topInsetPx, float stripReservePx,
                                    float maxWidthPx) {
        float insetPx = sideInsetPx;
        float freeLeft = 0f;
        float freeRight = hostWidth;
        float freeBottom = roomBottom;
        if (!Float.isNaN(barLeft) && !Float.isNaN(barRight) && !Float.isNaN(barTop)) {
            if (!inARow(barRight - barLeft, hostWidth)) {
                // A rail: the glass stands beside it.
                if ((barLeft + barRight) / 2f < hostWidth / 2f) freeLeft = Math.max(freeLeft, barRight);
                else freeRight = Math.min(freeRight, barLeft);
            } else {
                // A bar in a row steps aside while the palette is open: its place is the room's.
                freeBottom = Math.min(freeBottom, Float.isNaN(barBottom) ? barTop : barBottom);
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
     * Whether a bar {@code barWidthPx} wide stands in a row across the host, rather than a rail
     * down its side: a row steps aside while the palette is open, its place the palette's.
     */
    static boolean inARow(float barWidthPx, float hostWidthPx) {
        return barWidthPx >= hostWidthPx / 2f;
    }

    /**
     * Whether the palette grows from the bar and shuts back into it: a bar in a row
     * ({@link #inARow}) the palette stands in place of, its foot the room's, with no keys standing
     * above it ({@code keysTopPx} NaN, or at or below {@code barBottomPx}). Over a keyboard floating
     * above the bar the palette stands on the keys, and a sprout from the bar would cross them.
     */
    static boolean seedsFromBar(float barWidthPx, float hostWidthPx, float barBottomPx, float keysTopPx) {
        return inARow(barWidthPx, hostWidthPx)
            && (Float.isNaN(keysTopPx) || Float.isNaN(barBottomPx) || keysTopPx >= barBottomPx - 0.5f);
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

    /**
     * Whether the card stands where the keyboard under it will settle, or on the keyboard as it is
     * drawn. The keyboard the palette raises is still coming as the card opens, and the card opens
     * for where it ends. From then on it goes where the keyboard goes: read as settled, it stood in
     * the air while the keyboard left and dropped to the bottom in one frame (pong, 12-24).
     */
    static final class KeysUnder {
        private boolean mComing;

        /** The card opens. */
        void opening() {
            mComing = true;
        }

        /**
         * How much of the keyboard's remaining {@code travelPx} the card is ahead of it:
         * {@link #settledTopPx}'s. {@code cardStands} once the card is open.
         */
        float aheadPx(float travelPx, boolean keyboardUp, boolean cardStands) {
            if (keyboardUp ? travelPx <= 0.5f : cardStands) mComing = false;
            return mComing ? travelPx : 0f;
        }

        /** Whether the card goes with the keyboard, frame for frame. */
        boolean followed() {
            return !mComing;
        }
    }

    /**
     * The card's height: nothing when shut, else its own lines ({@code chromePx}) plus the
     * results' wanted height up to {@code cap}, never past the {@code room} above the Dock and the
     * keys, and never less than its own lines.
     */
    static float heightFor(boolean open, float chromePx, float wantedResultsPx, float capPx,
                           float roomPx) {
        if (!open) return 0f;
        float wanted = chromePx + Math.max(0f, wantedResultsPx);
        return Math.min(Math.max(0f, roomPx), Math.max(chromePx, Math.min(capPx, wanted)));
    }
}
