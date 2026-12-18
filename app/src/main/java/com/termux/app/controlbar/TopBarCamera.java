package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.CameraHoleGeometry;

/**
 * How the Floating top bar meets the camera in Full screen, pure. With Android's status bar hidden
 * the bar rises to the screen's top and gives way to the camera's keep-out box ({@link
 * CameraHoleGeometry}): two cards with the camera between them, or one card on the side with room
 * when the camera stands near an end. A Docked bar already wears the band behind the camera, and a
 * bar too narrow beside the camera stays where it stood, under it.
 */
public final class TopBarCamera {

    private TopBarCamera() {}

    /** Whether the bar rises, and the camera's gap across it in the bar's own x. */
    public static final class Answer {
        /** The bar stands where it always stood, under the camera. */
        public static final Answer STAYS = new Answer(false, 0, 0);
        /** The bar rises and nothing stands in its way. */
        public static final Answer CLEAR = new Answer(true, 0, 0);

        /** Whether the bar stands at the screen's top rather than under the camera. */
        public final boolean rises;
        /** The gap's start and end in the bar's own x; equal when there is none. */
        public final int gapFromPx;
        public final int gapToPx;

        Answer(boolean rises, int gapFromPx, int gapToPx) {
            this.rises = rises;
            this.gapFromPx = gapFromPx;
            this.gapToPx = gapToPx;
        }

        /** Whether the camera stands across the risen bar. */
        public boolean hasGap() {
            return gapToPx > gapFromPx;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Answer)) return false;
            Answer a = (Answer) other;
            return rises == a.rises && gapFromPx == a.gapFromPx && gapToPx == a.gapToPx;
        }

        @Override
        public int hashCode() {
            return ((rises ? 1 : 0) * 31 + gapFromPx) * 31 + gapToPx;
        }

        @NonNull
        @Override
        public String toString() {
            return "Answer{" + (rises ? "rises" : "stays") + ", " + gapFromPx + ".." + gapToPx + "}";
        }
    }

    /**
     * How the bar from {@code barLeftPx} to {@code barRightPx} (window px), risen to stand from
     * {@code risenTopPx} to {@code risenBottomPx}, meets the camera's {@code box} (window px, null
     * outside Full screen or with no camera). Docked, or with no box, it stays: nothing to rise
     * past. Beside the box, or below it, it rises clear; across it, it rises with the box as its
     * gap, the whole bar on one side when the other is narrower than {@code minSidePx}; covered,
     * with no side wide enough, it stays.
     */
    @NonNull
    public static Answer answer(@Nullable int[] box, boolean docked, int barLeftPx, int barRightPx,
                                int risenTopPx, int risenBottomPx, int minSidePx) {
        if (box == null || docked || barRightPx <= barLeftPx) return Answer.STAYS;
        CameraHoleGeometry.Split split = CameraHoleGeometry.split(box, barLeftPx, risenTopPx,
            barRightPx, risenBottomPx, minSidePx);
        int width = barRightPx - barLeftPx;
        switch (split.kind) {
            case NONE:
                return Answer.CLEAR;
            case TWO:
                return new Answer(true, split.leftCardRightPx - barLeftPx, split.rightCardLeftPx - barLeftPx);
            case TRIM_LEFT:
                return new Answer(true, 0, split.rightCardLeftPx - barLeftPx);
            case TRIM_RIGHT:
                return new Answer(true, split.leftCardRightPx - barLeftPx, width);
            default:
                return Answer.STAYS;
        }
    }

    /** The cutout the bar stands under, px: none once it has risen past the camera. */
    public static int cutoutUnderPx(boolean rises, int cutoutPx) {
        return rises ? 0 : Math.max(0, cutoutPx);
    }

    /**
     * The cell where the row's part after the gap starts, given what stands in the row: the
     * {@code count} runs {@code firsts[i]} to {@code ends[i]} (items and their groups' plates) of a
     * row {@code cells} long, with {@code beforePx} of room before the gap and {@code afterPx}
     * after it. The split never cuts a run: it is the cell nearest the rooms' own proportion where
     * no run is cut, so the row's cells keep their sizes as nearly as they can. With no room on a
     * side every cell goes to the other.
     */
    public static int splitCell(@NonNull int[] firsts, @NonNull int[] ends, int count, int cells,
                                float beforePx, float afterPx) {
        if (beforePx <= 0f) return 0;
        if (afterPx <= 0f) return cells;
        int wanted = Math.round(cells * beforePx / (beforePx + afterPx));
        int best = -1;
        // Candidates: the proportion itself, the row's ends and every run's ends; the nearest
        // uncut one wins (the row's ends never cut).
        for (int i = -3; i < 2 * count; i++) {
            int at = i == -3 ? wanted : i == -2 ? 0 : i == -1 ? cells
                : (i % 2 == 0 ? firsts[i / 2] : ends[i / 2]);
            if (at < 0 || at > cells || cuts(firsts, ends, count, at)) continue;
            if (best < 0 || Math.abs(at - wanted) < Math.abs(best - wanted)
                || (Math.abs(at - wanted) == Math.abs(best - wanted) && at < best)) {
                best = at;
            }
        }
        return best;
    }

    /** Whether a split at {@code at} would cut one of the runs. */
    private static boolean cuts(@NonNull int[] firsts, @NonNull int[] ends, int count, int at) {
        for (int i = 0; i < count; i++) {
            if (firsts[i] < at && at < ends[i]) return true;
        }
        return false;
    }

    /** Whether any of the runs stands before the split at {@code split}. */
    public static boolean holdsBefore(@NonNull int[] firsts, int count, int split) {
        for (int i = 0; i < count; i++) {
            if (firsts[i] < split) return true;
        }
        return false;
    }

    /** Whether any of the runs stands after the split at {@code split}. */
    public static boolean holdsAfter(@NonNull int[] ends, int count, int split) {
        for (int i = 0; i < count; i++) {
            if (ends[i] > split) return true;
        }
        return false;
    }
}
