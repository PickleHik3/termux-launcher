package com.termux.app.controlbar;

/**
 * A Workspace's bottom row (control bar refinement, "Workspace bar"), pure: two capsules of one
 * height on one centre line, the left around the window's tools and the right around move and
 * search. The row holds 48 dp targets, 44 dp when the pair does not fit at 48; below that the left
 * capsule gives up tools. Positions are along the row, in pixels.
 */
public final class WorkspaceRow {

    private WorkspaceRow() {}

    public static final float TARGET_DP = 48f;
    public static final float TARGET_TIGHT_DP = 44f;
    /** The room inside a capsule before its first and after its last target, in dp. */
    public static final float PAD_DP = 2f;
    /** The air between the two capsules, in dp. */
    public static final float GAP_DP = 6f;

    /** Where the capsules and their targets stand. */
    public static final class Plan {
        /** A target's width, and the capsules' height. */
        public final float targetPx;
        /** How many targets each capsule holds. */
        public final int leftCount;
        public final int rightCount;
        public final float leftStart;
        public final float leftEnd;
        public final float rightStart;
        public final float rightEnd;
        private final float mPad;

        Plan(float targetPx, int leftCount, int rightCount, float start, float end, float padPx) {
            this.targetPx = targetPx;
            this.leftCount = leftCount;
            this.rightCount = rightCount;
            mPad = padPx;
            leftStart = start;
            leftEnd = leftCount == 0 ? start : start + capsulePx(leftCount, targetPx, padPx);
            rightEnd = end;
            rightStart = rightCount == 0 ? end : end - capsulePx(rightCount, targetPx, padPx);
        }

        /** The left capsule's {@code index}th target starts here. */
        public float leftCellStart(int index) {
            return leftStart + mPad + index * targetPx;
        }

        /** The right capsule's {@code index}th target starts here. */
        public float rightCellStart(int index) {
            return rightStart + mPad + index * targetPx;
        }
    }

    private static float capsulePx(int count, float targetPx, float padPx) {
        return count <= 0 ? 0f : count * targetPx + 2f * padPx;
    }

    /**
     * The row from {@code start} to {@code end} with {@code left} and {@code right} targets wanted:
     * 48 dp targets, else 44 dp, else 44 dp with the left capsule holding fewer.
     */
    public static Plan plan(float start, float end, int left, int right, float density) {
        float room = Math.max(0f, end - start);
        float pad = PAD_DP * density;
        float gap = GAP_DP * density;
        int wantLeft = Math.max(0, left);
        int wantRight = Math.max(0, right);
        float target = TARGET_DP * density;
        if (needed(wantLeft, wantRight, target, pad, gap) > room) target = TARGET_TIGHT_DP * density;
        while (wantLeft > 0 && needed(wantLeft, wantRight, target, pad, gap) > room) wantLeft--;
        return new Plan(target, wantLeft, wantRight, start, end, pad);
    }

    private static float needed(int left, int right, float target, float pad, float gap) {
        return capsulePx(left, target, pad) + capsulePx(right, target, pad)
            + (left > 0 && right > 0 ? gap : 0f);
    }
}
