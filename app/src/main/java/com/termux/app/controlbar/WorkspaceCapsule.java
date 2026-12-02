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
        /** The Workspace in front, an index into the numbers given; -1 with none. */
        public final int front;
        /** The lit plate of the Workspace in front. */
        public final float plateStart;
        public final float plateEnd;
        /** The front Workspace's number on its plate. */
        public final float numberStart;
        public final float numberEnd;
        /** Where the pips start and the room they have (their packed length, or less when capped). */
        public final float pipsStart;
        public final float pipsRoom;
        /** The "+n" label's span; equal ends with none (none to count, or no room for it). */
        public final float moreStart;
        public final float moreEnd;
        /** How many Workspaces' numbers did not fit; the "…" cell after the last stands for them. */
        public final int hiddenNumbers;
        /** The "…" cell's span; equal ends with none. */
        public final float ellipsisStart;
        public final float ellipsisEnd;
        /** Each shown Workspace's cell, indexed from {@link #first}; the front's is its plate. */
        @NonNull private final float[] mCellStart;
        @NonNull private final float[] mCellEnd;

        Plan(float lengthPx, int first, int last, int front, float plateStart, float plateEnd, float numberStart,
             float numberEnd, float pipsStart, float pipsRoom, float moreStart, float moreEnd, int hiddenNumbers,
             float ellipsisStart, float ellipsisEnd, @NonNull float[] cellStart, @NonNull float[] cellEnd) {
            this.lengthPx = lengthPx;
            this.first = first;
            this.last = last;
            this.front = front;
            this.plateStart = plateStart;
            this.plateEnd = plateEnd;
            this.numberStart = numberStart;
            this.numberEnd = numberEnd;
            this.pipsStart = pipsStart;
            this.pipsRoom = pipsRoom;
            this.moreStart = moreStart;
            this.moreEnd = moreEnd;
            this.hiddenNumbers = hiddenNumbers;
            this.ellipsisStart = ellipsisStart;
            this.ellipsisEnd = ellipsisEnd;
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
     * @param ellipsisPx the "…" label's length, which stands for numbers that did not fit
     * @param padPx the room each side of a number (the Home pages' segment pad)
     * @param minCellPx the least a plain number's cell is
     * @param insetPx the room between the capsule's edge and the plate
     * @param maxPx the longest the capsule may be, always: plain numbers furthest from the front
     *              drop out first (a "…" cell stands for them); past that the pips narrow, "+n"
     *              goes, and the plate's pads shrink
     */
    @NonNull
    public static Plan plan(@NonNull float[] numberPx, int front, int pips, float pipCellPx, float pipGapPx,
                            float morePx, float ellipsisPx, float padPx, float minCellPx, float insetPx,
                            float maxPx) {
        int count = numberPx.length;
        int at = Math.max(0, Math.min(count - 1, front));
        int shownPips = Math.max(0, pips);
        float pipsPacked = shownPips == 0 ? 0f : shownPips * pipCellPx + (shownPips - 1) * pipGapPx;
        float more = morePx > 0f ? morePx + padPx : 0f;
        float number = count == 0 ? 0f : numberPx[at];
        float room = Math.max(0f, maxPx);
        float ellipsisCell = plainCell(ellipsisPx, padPx, minCellPx);
        // The plate: the number between its pads, the pips straight after, then "+n" and its pad.
        float used = 0f;
        boolean ellipsisOn = false;
        int first = at;
        int last = at;
        // Everything first; when some number would not fit, again with the "..." cell's room kept.
        for (int pass = 0; pass < 2 && count > 0; pass++) {
            float base = 2f * insetPx + padPx + number + padPx + more + pipsPacked;
            // The "..." cell only where the plate itself fits with it: a cap that short narrows the plate.
            float reserve = pass == 0 || base + ellipsisCell > room ? 0f : ellipsisCell;
            ellipsisOn = reserve > 0f;
            used = base + reserve;
            first = at;
            last = at;
            // Plain numbers join nearest first, the next one after the front before the one before it.
            boolean grew = true;
            while (grew) {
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
            if (last - first + 1 == count) break;
        }
        int hidden = count == 0 ? 0 : count - (last - first + 1);
        // Past the cap the pips narrow to what is left (MarkStrip narrows its cells alike), then
        // "+n" goes, then the plate's pads shrink: the capsule is never longer than the room.
        float overflow = used - room;
        float pipsRoom = pipsPacked;
        if (overflow > 0f && shownPips > 0) {
            float cut = Math.min(overflow, pipsPacked);
            pipsRoom -= cut;
            overflow -= cut;
        }
        boolean moreOn = morePx > 0f;
        if (overflow > 0f && moreOn) {
            moreOn = false;
            overflow -= more;
        }
        float pad = padPx;
        if (overflow > 0f) {
            pad = Math.max(0f, padPx - overflow / 2f);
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
                numberStart = cursor + pad;
                numberEnd = numberStart + number;
                pipsStart = numberEnd + pad;
                moreStart = pipsStart + pipsRoom;
                moreEnd = moreOn ? moreStart + morePx : moreStart;
                cursor = moreOn ? moreEnd + pad : moreStart;
                plateEnd = cursor;
            } else {
                cursor += plainCell(numberPx[i], padPx, minCellPx);
            }
            ends[i - first] = cursor;
        }
        float ellipsisStart = cursor;
        if (hidden > 0 && ellipsisOn) cursor += ellipsisCell;
        float ellipsisEnd = cursor;
        float length = count == 0 ? 0f : cursor + insetPx;
        if (count > 0 && length > room) {
            // The number alone is wider than the room: cut every part at the room's end.
            float edge = Math.max(0f, room - insetPx);
            length = room;
            plateEnd = Math.min(plateEnd, edge);
            numberEnd = Math.min(numberEnd, edge);
            pipsStart = Math.min(pipsStart, edge);
            moreStart = Math.min(moreStart, edge);
            moreEnd = Math.min(moreEnd, edge);
            ellipsisStart = Math.min(ellipsisStart, edge);
            ellipsisEnd = Math.min(ellipsisEnd, edge);
            for (int i = 0; i < shown; i++) {
                starts[i] = Math.min(starts[i], edge);
                ends[i] = Math.min(ends[i], edge);
            }
        }
        return new Plan(length, count == 0 ? 0 : first, count == 0 ? -1 : last, count == 0 ? -1 : at, plateStart,
            plateEnd, numberStart, numberEnd, pipsStart, pipsRoom, moreStart, moreEnd, hidden, ellipsisStart,
            ellipsisEnd, starts, ends);
    }

    /** A plain number's cell: the number between its pads, at least {@code minCellPx}. */
    public static float plainCell(float numberPx, float padPx, float minCellPx) {
        return Math.max(minCellPx, numberPx + 2f * padPx);
    }
}
