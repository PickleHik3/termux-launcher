package com.termux.app.terminal;

import androidx.annotation.NonNull;

/**
 * Where the palette stands when the Terl control bar's search opens it: in what the bar and the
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
        float top = roomTop + insetPx;
        float anchor = Math.max(top + 1f, freeBottom - stripReservePx);
        return new CommandPaletteBarRoom(left, right, anchor, top, freeLeft, freeRight, freeBottom);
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
