package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What lies past an edge of the screen: the place a swipe, a key or a drag goes to from the one in front, and the
 * {@link StackStep} the screen goes there on. The one answer for all of them.
 *
 * <p>The Workspaces stand one below the other, with Home above Workspace 1 or beside it ({@link StackAxis}). The
 * Assistant stands left of Home's pages and left of every Workspace that has no Home there; from it, right leads back to
 * that Workspace, and up and down to its neighbours (the developer, 2026-12-31). Going between Home's own pages, the
 * Assistant's included, is the wall's and none of this. Pure.
 */
public final class Beyond {

    /** The step to go there on; for a place that is not there, the one the screen gives a little along. */
    @NonNull public final StackStep step;
    /** The Workspace it leads to, or 0 for Home's row. */
    public final int level;
    /** Whether it leads to the Assistant, beside the Workspace in front. */
    public final boolean assistant;
    /** Whether the stack's position grows on the way there. */
    public final boolean grows;
    /** Whether there is a place there at all. */
    public final boolean exists;
    /** Whether it comes in under the finger. Not Home from the Assistant beside Workspace 1: both are pages of one row. */
    public final boolean follows;

    private Beyond(@NonNull StackStep step, int level, boolean assistant, boolean grows, boolean exists, boolean follows) {
        this.step = step;
        this.level = level;
        this.assistant = assistant;
        this.grows = grows;
        this.exists = exists;
        this.follows = exists && follows;
    }

    /**
     * What lies {@code direction} ({@link Windows#LEFT} to {@link Windows#DOWN}) of the place in front; null where the
     * stack does not move that way at all.
     *
     * @param level the place in front: a Workspace, or 0 for Home's row
     * @param assistantBy with the Assistant in front, the Workspace it stands beside; else 0
     * @param assistantShows whether there is an Assistant's page to go to
     * @param first the stack's first level: 0 with a Home, else 1
     * @param last the last Workspace to go to
     */
    @Nullable
    public static Beyond of(int direction, int level, int assistantBy, boolean assistantShows, @NonNull StackAxis axis,
                            int first, int last) {
        if (level == 0 && assistantBy > 0) return ofAssistant(direction, assistantBy, first, last);
        int step = axis.stepOf(direction, level);
        if (step != 0) {
            int to = level + step;
            return new Beyond(StackStep.ofHome(axis), to, false, step > 0, to >= first && to <= last, true);
        }
        if (direction == Windows.LEFT && level > 0 && assistantShows) {
            return new Beyond(new StackStep(StackStep.Side.RIGHT, level), 0, true, false, true, true);
        }
        return null;
    }

    @Nullable
    private static Beyond ofAssistant(int direction, int by, int first, int last) {
        switch (direction) {
            case Windows.RIGHT:
                return new Beyond(new StackStep(StackStep.Side.RIGHT, by), by, false, true, by <= last, true);
            case Windows.LEFT:
                return new Beyond(new StackStep(StackStep.Side.RIGHT, by), 0, false, false, false, false);
            case Windows.DOWN:
                return new Beyond(new StackStep(StackStep.Side.BELOW, by + 1), by + 1, false, true, by + 1 <= last, true);
            case Windows.UP:
                return new Beyond(new StackStep(StackStep.Side.ABOVE, by - 1), by - 1, false, true, by - 1 >= first,
                    by - 1 > 0);
            default:
                return null;
        }
    }

    /**
     * The step from the place in front to the one at {@code to}, wherever it was asked for: a swipe's, a key's or a
     * tap's. Null where no way between the two shows, so the screen fades: from the Assistant to a Workspace further off.
     */
    @Nullable
    public static StackStep wayTo(int to, int level, int assistantBy, @NonNull StackAxis axis) {
        if (level != 0 || assistantBy <= 0 || to <= 0) return StackStep.ofHome(axis);
        if (to == assistantBy) return new StackStep(StackStep.Side.RIGHT, to);
        if (to == assistantBy + 1) return new StackStep(StackStep.Side.BELOW, to);
        if (to == assistantBy - 1) return new StackStep(StackStep.Side.ABOVE, to);
        return null;
    }
}
