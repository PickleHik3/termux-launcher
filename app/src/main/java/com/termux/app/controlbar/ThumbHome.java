package com.termux.app.controlbar;

/**
 * Home's side of the thumb switcher (Terl spec B), pure. Home has pages: the AI page to the left
 * of Home 1 while it is on (ADR 0043), then Home's own pages. In the pills the AI page is a place
 * of its own above Home; a left or right flick on Home steps along the pages the way it steps a
 * Workspace's windows, and stops at the ends.
 *
 * <p>A page is named by an int: {@link #AI}, or Home's page index from 0.
 */
public final class ThumbHome {

    /** The AI page, left of Home 1. */
    public static final int AI = -1;

    private ThumbHome() {
    }

    /** Whether the AI page is among the places: it is on, and the first row is Home. */
    public static boolean offered(boolean aiOn, boolean firstRowIsHome) {
        return aiOn && firstRowIsHome;
    }

    /** How many places the pills hold: the rows, and the AI page before them when {@code ai}. */
    public static int places(int rows, boolean ai) {
        return ai ? rows + 1 : rows;
    }

    /** Whether place {@code place} of the pills is the AI page. */
    public static boolean isAi(int place, boolean ai) {
        return ai && place == 0;
    }

    /** The stack's row that place {@code place} reads its windows and look from; the AI page reads Home's. */
    public static int rowOf(int place, boolean ai) {
        return ai ? Math.max(0, place - 1) : place;
    }

    /** The place of row {@code row}; Home's row (0) is the AI page's when {@code aiFront}. */
    public static int placeOf(int row, boolean ai, boolean aiFront) {
        if (!ai) return row;
        return row == 0 && aiFront ? 0 : row + 1;
    }

    /**
     * The page {@code delta} steps from {@code page} among Home's {@code homePages} pages (and the
     * AI page before them when {@code ai}); {@code page} at an end.
     */
    public static int step(boolean ai, int page, int homePages, int delta) {
        int lo = ai ? AI : 0;
        int hi = Math.max(lo, homePages - 1);
        int from = Math.max(lo, Math.min(page, hi));
        return Math.max(lo, Math.min(from + delta, hi));
    }
}
