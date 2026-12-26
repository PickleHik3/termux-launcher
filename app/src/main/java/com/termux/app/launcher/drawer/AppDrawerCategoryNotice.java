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
    /** The phone has no AI category and has apps for one. */
    AI_CATEGORY;

    /**
     * @param proposing a model is finding moves now
     * @param sorting any sort is running, that one or another
     * @param review moves wait
     * @param asked a question has no answer yet
     * @param aiApps how many apps the AI category would take; 0 when it is not on offer
     */
    static AppDrawerCategoryNotice of(boolean proposing, boolean sorting, boolean review, boolean asked,
                                      int aiApps) {
        if (proposing) return SORTING;
        if (review) return REVIEW;
        if (asked && !sorting) return UNFINISHED;
        return aiApps > 0 ? AI_CATEGORY : NONE;
    }
}
