package com.termux.app.tiling;

import androidx.annotation.NonNull;

/**
 * A pane's own colour: the colour a Home Float's titlebar pill wears and, while it is minimised,
 * the pill above the Dock that brings it back. One of the terminal scheme's six hues, so it follows
 * the user's colours in light and dark.
 *
 * <p>A pane takes its colour once, the first time it is asked, and keeps it (saved with it): the
 * hue its id names, else the next one no other pane of its place holds. Pure.
 */
public final class PaneHues {

    /** How many hues there are. */
    public static final int COUNT = 6;

    /** The terminal's ANSI colour each hue reads, in the order ids hand them out. */
    private static final int[] ANSI = {4, 1, 2, 5, 3, 6};

    private PaneHues() {}

    /** The hue pane {@code id} wants when no other pane of its place holds it. */
    public static int wanted(long id) {
        return (int) Math.floorMod(id - 1, (long) COUNT);
    }

    /**
     * The hue for pane {@code id} as it first takes one: the hue its id wants, else the next one
     * no other pane of its place holds ({@code taken}, by hue); its wanted hue when all are held.
     * The pane keeps the answer for its life ({@code TilingStack#hueOf}).
     */
    public static int pick(long id, @NonNull boolean[] taken) {
        int hue = wanted(id);
        for (int step = 0; step < COUNT; step++) {
            int at = (hue + step) % COUNT;
            if (at >= taken.length || !taken[at]) return at;
        }
        return hue;
    }

    /** The terminal colour index ({@code TextStyle}'s 0–15) hue {@code hue} reads. */
    public static int ansiIndex(int hue) {
        return ANSI[Math.floorMod(hue, COUNT)];
    }
}
