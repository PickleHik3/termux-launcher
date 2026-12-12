package com.termux.app.terminal.keybind;

/**
 * How the Trmx key's hint card fits its room (pong round 4: in portrait it stood in one column,
 * stopped at "Next width" with no cue, and ran into the bar). Every binding shows: the card takes
 * as many columns as its width holds (two in portrait), then steps its rows and type down to a
 * floor, and only a card that still does not fit scrolls, with a cue that it does.
 *
 * <p>Pure: the card's height at each step comes in through {@link Heights}, measured by the view.
 */
public final class TrmxHintCardFit {

    private TrmxHintCardFit() {}

    /** The narrowest a column of rows may be, in dp: two fit a phone in portrait. */
    public static final float MIN_COLUMN_DP = 172f;
    /** The room between two columns, in dp. */
    public static final float COLUMN_GAP_DP = 8f;
    public static final int MAX_COLUMNS = 4;

    /** The rows' and type's sizes against their roomiest, largest first; the last is the floor. */
    static final float[] STEPS = {1f, 0.9f, 0.8f};

    /** The smallest any word on the card is drawn, in sp, whatever the step. */
    public static final float TYPE_FLOOR_SP = 10f;

    /** How many columns an inner width of {@code innerDp} holds: one to {@link #MAX_COLUMNS}. */
    public static int columnsFor(float innerDp) {
        int fit = (int) ((innerDp + COLUMN_GAP_DP) / (MIN_COLUMN_DP + COLUMN_GAP_DP));
        return Math.max(1, Math.min(MAX_COLUMNS, fit));
    }

    /** A size of {@code sp} at {@code step}, never under {@link #TYPE_FLOOR_SP}. */
    public static float typeSp(float sp, float step) {
        return Math.max(TYPE_FLOOR_SP, sp * step);
    }

    /**
     * Where each column starts, as an index into sections of {@code sizes} lines (a section's
     * title and rows), the sections whole and in order: the split whose tallest column is shortest
     * (pong round 4: a share-by-share split left one column twice the other's height). At most
     * {@code columns} columns; fewer when there are fewer sections.
     */
    public static int[] columnStarts(int[] sizes, int columns) {
        int n = sizes.length;
        int parts = Math.max(1, Math.min(columns, n));
        int[] best = new int[parts];
        int[] now = new int[parts];
        bestSplit(sizes, parts, 1, 1, now, best, new int[] {Integer.MAX_VALUE});
        return best;
    }

    /** Tries every start for column {@code column} after {@code from}; keeps the split with the shortest tallest column. */
    private static void bestSplit(int[] sizes, int parts, int column, int from, int[] now, int[] best,
                                  int[] bestTallest) {
        if (column == parts) {
            int tallest = 0;
            for (int c = 0; c < parts; c++) {
                int end = c + 1 < parts ? now[c + 1] : sizes.length;
                int lines = 0;
                for (int i = now[c]; i < end; i++) lines += sizes[i];
                tallest = Math.max(tallest, lines);
            }
            if (tallest < bestTallest[0]) {
                bestTallest[0] = tallest;
                System.arraycopy(now, 0, best, 0, parts);
            }
            return;
        }
        for (int start = from; start <= sizes.length - (parts - column); start++) {
            now[column] = start;
            bestSplit(sizes, parts, column + 1, start + 1, now, best, bestTallest);
        }
    }

    /** The card's height in px at a step. */
    public interface Heights {
        int heightAt(float step);
    }

    /** The step the card is drawn at and whether it scrolls (with a cue) at it. */
    public static final class Choice {
        public final float step;
        public final boolean scrolls;

        Choice(float step, boolean scrolls) {
            this.step = step;
            this.scrolls = scrolls;
        }
    }

    /**
     * The roomiest step whose card fits {@code roomPx}; at the floor step it scrolls when it still
     * does not.
     */
    public static Choice choose(int roomPx, Heights heights) {
        for (float step : STEPS) if (heights.heightAt(step) <= roomPx) return new Choice(step, false);
        return new Choice(STEPS[STEPS.length - 1], true);
    }

    /**
     * How far the card stands clear of a side, px, for a bar standing down that side from
     * {@code barLeft} to {@code barRight} in a host {@code hostWidth} wide (the landscape rail):
     * {@code {left, right}}, the rail's whole reach on its own side and nothing on the other.
     * A bar across the host (wider than half of it) stands under the card, not beside it: none.
     */
    public static int[] sideClearPx(int hostWidth, int barLeft, int barRight) {
        if (barRight <= barLeft || barRight - barLeft > hostWidth / 2) return new int[] {0, 0};
        boolean left = barLeft + barRight < hostWidth;
        return left ? new int[] {Math.max(0, barRight), 0} : new int[] {0, Math.max(0, hostWidth - barLeft)};
    }
}
