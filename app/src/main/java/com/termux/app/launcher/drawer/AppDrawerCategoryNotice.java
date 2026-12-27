package com.termux.app.launcher.drawer;

/**
 * What the row above the categories says, one thing at a time. The row stays until it is answered:
 * a notice that goes by itself is missed.
 */
enum AppDrawerCategoryNotice {
    NONE,
    /** A model is finding moves. */
    SORTING,
    /** Moves wait to be reviewed. */
    REVIEW,
    /** The model was asked and nothing came back: it can be asked again. */
    UNFINISHED,
    /** The phone lacks a newer default and has apps for it. */
    CATEGORY_OFFER;

    /**
     * @param proposing a model is finding moves now
     * @param sorting any sort is running, that one or another
     * @param review moves wait
     * @param asked a question has no answer yet
     * @param offeredApps how many apps the categories on offer would take; 0 when none is
     */
    static AppDrawerCategoryNotice of(boolean proposing, boolean sorting, boolean review, boolean asked,
                                      int offeredApps) {
        if (proposing) return SORTING;
        if (review) return REVIEW;
        if (asked && !sorting) return UNFINISHED;
        return offeredApps > 0 ? CATEGORY_OFFER : NONE;
    }
}
