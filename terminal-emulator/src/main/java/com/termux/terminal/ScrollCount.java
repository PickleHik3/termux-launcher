package com.termux.terminal;

/**
 * Rows that left the top of the screen, counted once per emulator and shared by both of its
 * buffers, so the alternate screen's scrolls reach the view the way they always have.
 */
final class ScrollCount {

    /** Rows scrolled since the view last took them ({@link TerminalContent#takeScrolledRows()}). */
    int pending;

    /** Rows ever scrolled on either screen, never reset. */
    long total;

    /** How many of {@link #total} the alternate screen scrolled: those moved no row of the main one. */
    long alternate;

    void add(int rows) {
        pending += rows;
        total += rows;
    }

    void addAlternate(int rows) {
        add(rows);
        alternate += rows;
    }

    int take() {
        int rows = pending;
        pending = 0;
        return rows;
    }
}
