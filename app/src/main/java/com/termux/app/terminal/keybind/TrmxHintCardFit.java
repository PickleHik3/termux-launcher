package com.termux.app.terminal.keybind;

/**
 * How the Trmx key's hint strip fits its room. Each group of bindings is a capsule of key-and-word
 * pairs; pairs run along a capsule and capsules along the strip, breaking onto a new line where
 * the next does not fit ({@link #lineStarts}). The strip steps its rows and type down to a floor,
 * and only one that still does not fit scrolls, with a cue that it does.
 *
 * <p>Pure: widths and the strip's height at each step come in measured by the view.
 */
public final class TrmxHintCardFit {

    private TrmxHintCardFit() {}

    /** The rows' and type's sizes against their roomiest, largest first; the last is the floor. */
    static final float[] STEPS = {1f, 0.9f, 0.8f};

    /** The smallest any word on the card is drawn, in sp, whatever the step. */
    public static final float TYPE_FLOOR_SP = 10f;

    /** A size of {@code sp} at {@code step}, never under {@link #TYPE_FLOOR_SP}. */
    public static float typeSp(float sp, float step) {
        return Math.max(TYPE_FLOOR_SP, sp * step);
    }

    /**
     * Where each line starts, as an index into items {@code widths} px wide set {@code gap} px
     * apart in a line {@code room} px long, in order: an item goes on the line while it fits, and
     * one wider than the line has a line to itself.
     */
    public static int[] lineStarts(int[] widths, int gap, int room) {
        int[] starts = new int[widths.length];
        int lines = 0;
        int used = 0;
        for (int i = 0; i < widths.length; i++) {
            if (i == 0 || used + gap + widths[i] > room) {
                starts[lines++] = i;
                used = widths[i];
            } else {
                used += gap + widths[i];
            }
        }
        return java.util.Arrays.copyOf(starts, lines);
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
