package com.termux.app.things;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;

/**
 * A thing's card: the sheet edit mode raises low on the screen when the thing is selected.
 * Registered by thing id or kind ({@code EditModeController.registerCard}) or handed out by the
 * thing's provider ({@link ThingProvider#card}). Edit mode builds it the first time it shows in a
 * visit, dresses it in the sheets' glass, places it above the bar and lets it go when edit mode
 * closes; the card only fills itself.
 */
public interface ThingCard {

    /** Makes the card's content; called once per visit, the first time the card shows. */
    @NonNull
    View build(@NonNull Context context, @NonNull Thing thing);

    /** The card came up for {@code thing} (it may be another thing of the same kind than last time). */
    default void shown(@NonNull Thing thing) {
    }

    /**
     * Edit mode showed its values again (a step, Undo, Revert) while the card is up: it reads what
     * it shows again, setting only what changed.
     */
    default void refresh() {
    }

    /**
     * Whether the card may stand taller than the ordinary cap (the Wallpaper card); false while it
     * leaves the live screen to be touched (a framing in progress). Asked at each measure.
     */
    default boolean tallRoom() {
        return true;
    }

    /** The card went down. */
    default void hidden() {
    }

    /** Edit mode closed: let go of anything held for the visit. */
    default void released() {
    }
}
