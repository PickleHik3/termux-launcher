package com.termux.app.tiling.desktop;

import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.List;

/** Home's row as the tiling desktop needs it: its pages, their Floats, and how it makes way for a Workspace. */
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
     * {@code travel} of its own height up (0 at rest, 1 wholly off the screen). A Workspace's
     * air is see-through, so Home must never stand behind it. Called as the stack slides, so
     * only a translation is set, and the visibility once it is away or back.
     */
    default void moveHome(float travel) {}

    /** The place in front has come to rest: nothing of the one before it shows. */
    default void atRest() {}
}
