package com.termux.app.launcher.paging;

/**
 * Pure page arithmetic for a letter's matches: how many pages they take, where each page starts
 * and how a page index wraps. No Android types: every method is a function of its arguments only.
 */
public final class DockPagingModel {

    private DockPagingModel() {}

    // ------------------------------------------------------------------ A–Z rows

    /**
     * Start offsets of every A–Z preview page. Pages advance a full row at a time, except the last,
     * which is pulled back so it renders a full row instead of a short tail.
     */
    public static int[] azPageStarts(int totalEntries, int slots) {
        int total = Math.max(0, totalEntries);
        int perPage = Math.max(1, slots);
        if (total <= 0) return new int[]{0};
        int maxStart = Math.max(0, total - perPage);
        int[] scratch = new int[(maxStart / perPage) + 2];
        int count = 0;
        scratch[count++] = 0;
        int start = 0;
        while (start < maxStart) {
            start = Math.min(start + perPage, maxStart);
            if (scratch[count - 1] != start) {
                scratch[count++] = start;
            }
        }
        if (count == scratch.length) return scratch;
        int[] starts = new int[count];
        System.arraycopy(scratch, 0, starts, 0, count);
        return starts;
    }

    /** Number of A–Z preview pages. Always at least one. */
    public static int azPageCount(int totalEntries, int slots) {
        return Math.max(1, azPageStarts(totalEntries, slots).length);
    }

    /** First entry index rendered by A–Z page {@code pageIndex} (index clamped into range). */
    public static int azPageStart(int totalEntries, int pageIndex, int slots) {
        int[] starts = azPageStarts(totalEntries, slots);
        return starts[clampPage(pageIndex, starts.length)];
    }

    /** Last entry index (exclusive) rendered by A–Z page {@code pageIndex}. */
    public static int azPageEnd(int totalEntries, int pageIndex, int slots) {
        int perPage = Math.max(1, slots);
        return Math.min(Math.max(0, totalEntries), azPageStart(totalEntries, pageIndex, slots) + perPage);
    }

    // ------------------------------------------------------------ index handling

    /** Wraps a page index into {@code [0, totalPages)}; a page-less row stays on page zero. */
    public static int wrap(int targetPage, int totalPages) {
        if (totalPages <= 0) {
            return 0;
        }
        int wrapped = targetPage % totalPages;
        if (wrapped < 0) {
            wrapped += totalPages;
        }
        return wrapped;
    }

    /** Clamps a page index into {@code [0, pageCount - 1]}. */
    public static int clampPage(int pageIndex, int pageCount) {
        return Math.max(0, Math.min(pageIndex, Math.max(0, pageCount - 1)));
    }

}
