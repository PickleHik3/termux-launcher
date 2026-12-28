package com.termux.app.controlbar;

/**
 * The pinned apps' run where Home has no App deck (one row over the keyboard, the landscape rail):
 * pages of what fits, so no pin is out of reach. With more pins than cells, the last cell is the
 * next-apps cell and each page holds one fewer pin; a tap on it turns to the next page, and from
 * the last back to the first. Pure.
 *
 * <p>Why a cell and not the deck's swipe and rail: the one row and the rail have no room for a
 * rail under the icons, a sideways swipe on the one row is already the bar's own, and a cell that
 * says there is more is seen and works the same down the rail.
 */
public final class RunPages {

    private RunPages() {}

    /** Whether {@code pins} need pages in a run with {@code fit} cells: more than fit, and room for a pin and the cell. */
    public static boolean paged(int fit, int pins) {
        return pins > fit && fit >= 2;
    }

    /** How many pins a page shows. */
    public static int perPage(int fit, int pins) {
        if (fit <= 0) return 0;
        return paged(fit, pins) ? fit - 1 : fit;
    }

    /** How many pages the run has: at least one. */
    public static int pageCount(int fit, int pins) {
        return paged(fit, pins) ? AppDeckLayout.pageCount(pins, fit - 1) : 1;
    }

    /**
     * How many pins a page shows where a page of the frequent apps follows them: the next-apps cell
     * always stands, so one fewer than fit. With no pins, or no room for one and the cell, there is no
     * page to turn to.
     */
    public static int perPageBeforeFrequent(int fit, int pins) {
        return pins > 0 && fit >= 2 ? fit - 1 : Math.max(0, fit);
    }

    /** How many pages the run has with the frequent apps' the last; with no pins theirs is the only one. */
    public static int pageCountWithFrequent(int fit, int pins) {
        return pins > 0 && fit >= 2 ? AppDeckLayout.pageCount(pins, fit - 1) + 1 : 1;
    }

    /** The page {@code step} from {@code page}, held to the first and last: a swipe's, which never wraps. */
    public static int stepped(int page, int step, int pages) {
        return Math.max(0, Math.min(Math.max(1, pages) - 1, page + Integer.signum(step)));
    }

    /** The page after {@code page}, the first after the last. */
    public static int next(int page, int pages) {
        return pages <= 1 ? 0 : (page + 1) % pages;
    }
}
