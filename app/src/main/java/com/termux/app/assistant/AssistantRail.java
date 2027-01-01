package com.termux.app.assistant;

import android.view.View;

import androidx.annotation.NonNull;

/**
 * Where the lines of words that have no box begin across the page: the steps an answer took, and what an empty chat
 * offers. An icon before them stands with its middle over the thin line the steps hang on.
 */
final class AssistantRail {

    /** An answer's text stands this far in from the thread's edge, dp. */
    static final int TEXT_INSET_DP = 8;
    /** Where the thin line is, its width and the room after it, dp. */
    private static final int RULE_START_DP = TEXT_INSET_DP + 5, RULE_DP = 2, AFTER_RULE_DP = 12;
    /** Where the words of every such line begin, dp. */
    static final int WORDS_DP = RULE_START_DP + RULE_DP + AFTER_RULE_DP;
    /** The icon of a line that stands alone, and where it begins: its edge under the words', or its middle over the thin line, dp. */
    static final int ICON_DP = 16, ICON_START_DP = TEXT_INSET_DP - 1, ICON_ON_RULE_DP = RULE_START_DP + (RULE_DP - ICON_DP) / 2;

    private AssistantRail() {}

    static boolean isRtl(@NonNull View view) {
        return view.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }
}
