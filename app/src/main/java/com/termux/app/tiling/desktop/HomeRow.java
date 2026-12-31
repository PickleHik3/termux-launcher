package com.termux.app.tiling.desktop;

import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.StackStep;

import java.util.Collections;
import java.util.List;

/** Home's row as the tiling desktop needs it: its pages, their Floats, the Assistant's page, and how it makes way for a Workspace. */
public interface HomeRow {
    /** A launcher without Home's pages. */
    HomeRow NONE = new HomeRow() {};

    /**
     * Home's own float layer, pinned to Home's pages over their grid, where a Home page's
     * Floats stand (#421); null when there is none.
     */
    @Nullable
    default ViewGroup homeFloatLayer() {
        return null;
    }

    /**
     * Home's pages by their own ids, in order (v1's page ids, as v1's floats keep them); empty
     * when that is not known yet. A Home page's Floats follow its id wherever it moves.
     */
    @NonNull
    default List<Integer> homePageIds() {
        return Collections.emptyList();
    }

    /** The Home page in front (or last in front), counting from 0. */
    default int homePageInFront() {
        return 0;
    }

    /**
     * v1's Home (its pages and whatever stands with them) rides above Workspace 1: it has gone
     * {@code travel} of its own size out along {@code step} (0 at rest, 1 wholly off the screen). A Workspace's
     * air is see-through, so Home must never stand behind it. Called as the stack slides, so
     * only a translation is set, and the visibility once it is away or back.
     */
    default void moveHome(float travel, @NonNull StackStep step) {}

    /** The place in front has come to rest: nothing of the one before it shows. */
    default void atRest() {}

    /** Whether the row has the Assistant's page. */
    default boolean assistantShows() { return false; }

    /** Whether the row stands on the Assistant's page, in front or behind a Workspace. */
    default boolean rowOnAssistant() { return false; }

    /** The row stands on the Assistant's page at once: it is out of sight. */
    default void turnToAssistant() {}

    /** The row goes from the Assistant's page to the Home page left last, sliding when {@code slide}. */
    default void turnToHome(boolean slide) {}
}
