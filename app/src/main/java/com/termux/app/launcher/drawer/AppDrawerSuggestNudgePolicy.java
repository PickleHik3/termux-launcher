package com.termux.app.launcher.drawer;

import androidx.annotation.NonNull;

import java.util.Collection;

/**
 * When the drawer offers "Suggest categories", once ever: a default this phone has not taken yet
 * (the AI category on an existing install), or one category holding more than a fifth of the apps,
 * which is the sign the shipped categories do not fit how this person's apps group.
 */
public final class AppDrawerSuggestNudgePolicy {

    /** Below this many sorted apps, a large share is a few apps and says nothing. */
    static final int MIN_APPS = 20;

    private AppDrawerSuggestNudgePolicy() {}

    /**
     * @param counts the number of apps in each category a suggestion may change, Other included;
     *     not the Suggestions or Recently added views, and not the Linux groups
     */
    static boolean shouldOffer(@NonNull Collection<Integer> counts, boolean defaultWaiting, boolean offeredBefore) {
        if (offeredBefore) return false;
        if (defaultWaiting) return true;
        int total = 0;
        int largest = 0;
        for (int count : counts) {
            total += count;
            largest = Math.max(largest, count);
        }
        return total >= MIN_APPS && largest * 5 > total;
    }
}
