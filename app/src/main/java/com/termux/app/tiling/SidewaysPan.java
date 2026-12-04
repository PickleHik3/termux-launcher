package com.termux.app.tiling;

import androidx.annotation.NonNull;

/**
 * A sideways drag where the stack and a Workspace's strip share the axis ({@link StackAxis#BESIDE}):
 * the strip of the place the stack rests on takes the drag while it can scroll, what it cannot take
 * runs on toward the next place, and a place the drag reaches takes its share from that place on,
 * whatever the size of one touch sample. One instance is reused; read {@link #position} and
 * {@link #moved} after {@link #run}. Pure.
 */
public final class SidewaysPan {

    /** How near a whole level the stack counts as resting on it. */
    public static final float REST_EPSILON = 0.001f;

    /** The strips of the places, as the view holds them. */
    public interface Strips {
        /** How far the strip at {@code level} can scroll, px; negative when it has none to scroll. */
        float max(int level);
        /** Where the strip at {@code level} stands, px from its start. */
        float scroll(int level);
        /** Scrolls the strip at {@code level} to {@code scroll}. */
        void scrollTo(int level, float scroll);
    }

    /** The stack's position after the last {@link #run}, in places. */
    public float position;
    /** Whether the last {@link #run} moved the stack or a strip. */
    public boolean moved;

    /**
     * Takes a drag of {@code dx} px (positive toward the later columns and places) from stack
     * position {@code from}, between levels {@code first} and {@code last}, one place being
     * {@code extentPx} wide.
     */
    public void run(float from, int first, int last, int extentPx, float dx, @NonNull Strips strips) {
        position = from;
        moved = false;
        float left = dx;
        // A drag crosses a handful of places at most; the cap only guards against a loop.
        for (int guard = 0; guard < 16 && left != 0f; guard++) {
            int at = Math.round(position);
            if (Math.abs(position - at) < REST_EPSILON) {
                position = at;
                float max = strips.max(at);
                if (max >= 0f) {
                    float scroll = strips.scroll(at);
                    float target = Math.max(0f, Math.min(max, scroll + left));
                    if (target != scroll) {
                        strips.scrollTo(at, target);
                        moved = true;
                    }
                    left = StackAxis.overflowPx(scroll, max, left);
                }
            }
            if (left == 0f || extentPx <= 0) return;
            int next = left > 0f ? (int) Math.floor(position) + 1 : (int) Math.ceil(position) - 1;
            if (next < first || next > last) {
                // The end of the stack: the drag runs on only up to it.
                float bound = left > 0f ? last : first;
                float room = (bound - position) * extentPx;
                if (room * left > 0f) {
                    position = Math.abs(left) < Math.abs(room) ? position + left / extentPx : bound;
                    moved = true;
                }
                return;
            }
            float away = (next - position) * extentPx;
            if (Math.abs(left) >= Math.abs(away)) {
                position = next;
                left -= away;
                moved = true;
            } else {
                position += left / extentPx;
                moved = true;
                return;
            }
        }
    }
}
