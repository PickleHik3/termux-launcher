package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * The bar's Workspaces capsule (spec terl-tiling-rework, decision 6), pure: one capsule at the
 * bar's start holding every Workspace that exists, in number order. The one in front stands
 * expanded on a lit plate: its number, then its window pips (at most {@link #MOST_PIPS}, then
 * "+n"); every other Workspace is its number alone. The capsule's corners are concentric with the
 * bar's ({@link #innerRadiusPx}), and the plate's with the capsule's.
 *
 * <p>Positions run along the capsule's line from its start, x along a row and y down the rail, so
 * one answer serves both. Worked out when the rows or the bar's size change, never per draw.</p>
 */
public final class WorkspaceCapsule {

    private WorkspaceCapsule() {}

    /** The most window pips the Workspace in front shows; the rest are counted as "+n". */
    public static final int MOST_PIPS = 4;

    /** How many pips show for {@code windows} windows. */
    public static int shownPips(int windows) {
        return Math.max(0, Math.min(MOST_PIPS, windows));
    }

    /** How many windows the "+n" counts: those past the pips shown; 0 for none. */
    public static int hiddenPips(int windows) {
        return Math.max(0, windows - MOST_PIPS);
    }

    /**
     * The first window whose pip shows, of {@code windows} with window {@code lit} focused (-1
     * for none): the pips run from the first window and slide only as far as needed to keep the
     * focused one's pip in view.
     */
    public static int firstPip(int windows, int lit) {
        int shown = shownPips(windows);
        if (shown <= 0 || lit < shown) return 0;
        return Math.min(windows - shown, lit - shown + 1);
    }

    /**
     * A corner nested in another: the inner radius is the outer's less the inset between them,
     * so both arcs share one centre. With unequal insets along and across, the nearer edge sets
     * it. Never negative (no concave corner) and never past a capsule's half its breadth.
     *
     * @param outerPx the outer shape's corner radius
     * @param insetAlongPx the room between the outer edge and this one along the line
     * @param insetAcrossPx the room between them across the line
     * @param acrossPx this shape's breadth across the line
     */
    public static float innerRadiusPx(float outerPx, float insetAlongPx, float insetAcrossPx, float acrossPx) {
        float inset = Math.max(0f, Math.min(insetAlongPx, insetAcrossPx));
        float radius = Math.max(0f, outerPx - inset);
        return Math.min(radius, Math.max(0f, acrossPx) / 2f);
    }

    /** Where the capsule's parts stand, from its start along its line. */
    public static final class Plan {
        /** The capsule's length. */
        public final float lengthPx;
        /** The Workspaces shown, by index into the numbers given: {@link #first} to {@link #last}. */
        public final int first;
        public final int last;
        /** The lit plate of the Workspace in front. */
        public final float plateStart;
        public final float plateEnd;
        /** The front Workspace's number on its plate. */
        public final float numberStart;
        public final float numberEnd;
        /** Where the pips start and the room they have (their packed length, or less when capped). */
        public final float pipsStart;
        public final float pipsRoom;
        /** The "+n" label's span; equal ends with none. */
        public final float moreStart;
        public final float moreEnd;
        /** Each shown Workspace's cell, indexed from {@link #first}; the front's is its plate. */
        @NonNull private final float[] mCellStart;
        @NonNull private final float[] mCellEnd;

        Plan(float lengthPx, int first, int last, float plateStart, float plateEnd, float numberStart,
             float numberEnd, float pipsStart, float pipsRoom, float moreStart, float moreEnd,
             @NonNull float[] cellStart, @NonNull float[] cellEnd) {
            this.lengthPx = lengthPx;
            this.first = first;
            this.last = last;
            this.plateStart = plateStart;
            this.plateEnd = plateEnd;
            this.numberStart = numberStart;
            this.numberEnd = numberEnd;
            this.pipsStart = pipsStart;
            this.pipsRoom = pipsRoom;
            this.moreStart = moreStart;
            this.moreEnd = moreEnd;
            mCellStart = cellStart;
            mCellEnd = cellEnd;
        }

        /** Workspace {@code index}'s cell start (an index of the numbers given, shown ones only). */
        public float cellStart(int index) {
            return mCellStart[index - first];
        }

        public float cellEnd(int index) {
            return mCellEnd[index - first];
        }

        public boolean shows(int index) {
            return index >= first && index <= last;
        }
    }

    /**
     * Lays the capsule out.
     *
     * @param numberPx each Workspace's number's length along the line, in number order
     * @param front the Workspace in front, an index of {@code numberPx}
     * @param pips how many pips the front shows ({@link #shownPips})
     * @param pipCellPx a pip's cell
     * @param pipGapPx the gap between two pips
     * @param morePx the "+n" label's length; 0 with nothing hidden
     * @param padPx the room each side of a number (the Home pages' segment pad)
     * @param minCellPx the least a plain number's cell is
     * @param insetPx the room between the capsule's edge and the plate
     * @param maxPx the longest the capsule may be: plain numbers furthest from the front drop out
     *              first; the plate stays whole while it fits, and past that its pips narrow
     */
    @NonNull
    public static Plan plan(@NonNull float[] numberPx, int front, int pips, float pipCellPx, float pipGapPx,
                            float morePx, float padPx, float minCellPx, float insetPx, float maxPx) {
        int count = numberPx.length;
        int at = Math.max(0, Math.min(count - 1, front));
        int shownPips = Math.max(0, pips);
        float pipsPacked = shownPips == 0 ? 0f : shownPips * pipCellPx + (shownPips - 1) * pipGapPx;
        float more = morePx > 0f ? morePx + padPx : 0f;
        float number = count == 0 ? 0f : numberPx[at];
        // The plate: the number between its pads, the pips straight after, then "+n" and its pad.
        float plateFixed = padPx + number + padPx + more;
        float plate = plateFixed + pipsPacked;
        float room = Math.max(0f, maxPx);
        float used = 2f * insetPx + plate;
        int first = at;
        int last = at;
        // Plain numbers join nearest first, the next one after the front before the one before it.
        boolean grew = true;
        while (grew && count > 0) {
            grew = false;
            if (last + 1 < count) {
                float cell = plainCell(numberPx[last + 1], padPx, minCellPx);
                if (used + cell <= room) {
                    used += cell;
                    last++;
                    grew = true;
                }
            }
            if (first - 1 >= 0) {
                float cell = plainCell(numberPx[first - 1], padPx, minCellPx);
                if (used + cell <= room) {
                    used += cell;
                    first--;
                    grew = true;
                }
            }
        }
        // Past the cap the pips narrow to what is left (MarkStrip narrows its cells alike).
        float pipsRoom = pipsPacked;
        if (used > room && shownPips > 0) {
            pipsRoom = Math.max(0f, pipsPacked - (used - room));
            used = room;
        }
        int shown = count == 0 ? 0 : last - first + 1;
        float[] starts = new float[shown];
        float[] ends = new float[shown];
        float cursor = insetPx;
        float plateStart = cursor;
        float plateEnd = cursor;
        float numberStart = cursor;
        float numberEnd = cursor;
        float pipsStart = cursor;
        float moreStart = cursor;
        float moreEnd = cursor;
        for (int i = first; i <= last && count > 0; i++) {
            starts[i - first] = cursor;
            if (i == at) {
                plateStart = cursor;
                numberStart = cursor + padPx;
                numberEnd = numberStart + number;
                pipsStart = numberEnd + padPx;
                moreStart = pipsStart + pipsRoom;
                moreEnd = morePx > 0f ? moreStart + morePx : moreStart;
                cursor = morePx > 0f ? moreEnd + padPx : moreStart;
                plateEnd = cursor;
            } else {
                cursor += plainCell(numberPx[i], padPx, minCellPx);
            }
            ends[i - first] = cursor;
        }
        float length = count == 0 ? 0f : cursor + insetPx;
        return new Plan(length, count == 0 ? 0 : first, count == 0 ? -1 : last, plateStart, plateEnd,
            numberStart, numberEnd, pipsStart, pipsRoom, moreStart, moreEnd, starts, ends);
    }

    /** A plain number's cell: the number between its pads, at least {@code minCellPx}. */
    public static float plainCell(float numberPx, float padPx, float minCellPx) {
        return Math.max(minCellPx, numberPx + 2f * padPx);
    }
}
