package com.termux.app.tiling;

import androidx.annotation.NonNull;

import java.util.Arrays;

/**
 * Each pane's own colour within its place: the colour its titlebar pill wears and, while it is
 * minimised, the pill above the Dock that brings it back. One of the terminal scheme's six hues,
 * so it follows the user's colours in light and dark.
 *
 * <p>A pane keeps its colour for its life: it wants the hue its id names, and only when an older
 * pane of the same place already holds that hue does it take the next free one. Pure.
 */
public final class PaneHues {

    /** How many hues there are. */
    public static final int COUNT = 6;

    /** The terminal's ANSI colour each hue reads, in the order ids hand them out. */
    private static final int[] ANSI = {4, 1, 2, 5, 3, 6};

    private PaneHues() {}

    /** The hue pane {@code id} wants when no older pane of its place holds it. */
    public static int wanted(long id) {
        return (int) Math.floorMod(id - 1, (long) COUNT);
    }

    /**
     * The hue of each of {@code ids} (the panes of one place, in any order), at the same index:
     * the oldest pane (lowest id) chooses first. With more panes than hues the later ones share.
     */
    @NonNull
    public static int[] assign(@NonNull long[] ids) {
        int[] hues = new int[ids.length];
        Integer[] order = new Integer[ids.length];
        for (int i = 0; i < ids.length; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> Long.compare(ids[a], ids[b]));
        boolean[] taken = new boolean[COUNT];
        int held = 0;
        for (int i : order) {
            int hue = wanted(ids[i]);
            if (held < COUNT) {
                while (taken[hue]) hue = (hue + 1) % COUNT;
                taken[hue] = true;
                held++;
            }
            hues[i] = hue;
        }
        return hues;
    }

    /** The hue of pane {@code id} among {@code ids} (which holds it), or its wanted hue when absent. */
    public static int of(long id, @NonNull long[] ids) {
        int[] hues = assign(ids);
        for (int i = 0; i < ids.length; i++) if (ids[i] == id) return hues[i];
        return wanted(id);
    }

    /** The terminal colour index ({@code TextStyle}'s 0–15) hue {@code hue} reads. */
    public static int ansiIndex(int hue) {
        return ANSI[Math.floorMod(hue, COUNT)];
    }
}
