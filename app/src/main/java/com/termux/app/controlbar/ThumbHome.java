package com.termux.app.controlbar;

/**
 * Home's side of the thumb switcher (Terl spec B), pure. Home has pages: the AI page to the left
 * of Home 1 while it is on (ADR 0043), then Home's own pages. The AI page is a page of Home, never
 * a place of its own (#495): the navigator's map draws it left of Home 1 ({@link SwitcherMap}),
 * and a left or right flick on Home steps along the pages the way it steps a Workspace's windows,
 * stopping at the ends.
 *
 * <p>A page is named by an int: {@link #AI}, or Home's page index from 0.
 */
public final class ThumbHome {

    /** The AI page, left of Home 1. */
    public static final int AI = -1;

    private ThumbHome() {
    }

    /** Whether the AI page stands in Home's row: it is on, and the first row is Home. */
    public static boolean offered(boolean aiOn, boolean firstRowIsHome) {
        return aiOn && firstRowIsHome;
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
