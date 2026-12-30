package com.termux.app.launcher.drawer;

/**
 * What the row above the categories says, one thing at a time. The row stays until it is answered:
 * a notice that goes by itself is missed.
 */
enum AppDrawerCategoryNotice {
    NONE,
    /** A model is finding moves. */
    SORTING,
    /** A model's moves wait to be reviewed, with any newer defaults on offer. */
    REVIEW,
    /** The model was asked and nothing came back: it can be asked again. */
    UNFINISHED,
    /** The phone lacks newer defaults and has apps for them. */
    CATEGORY_OFFER;

    /**
     * @param proposing a model is finding moves now
     * @param sorting any sort is running, that one or another
     * @param review moves wait
     * @param asked a question has no answer yet
     * @param offer any app has a better place
     */
    static AppDrawerCategoryNotice of(boolean proposing, boolean sorting, boolean review, boolean asked,
                                      boolean offer) {
        if (proposing) return SORTING;
        if (review) return REVIEW;
        if (asked && !sorting) return UNFINISHED;
        return offer ? CATEGORY_OFFER : NONE;
    }
}
