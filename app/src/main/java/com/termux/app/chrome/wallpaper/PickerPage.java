package com.termux.app.chrome.wallpaper;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The wallpaper picker as its host sees it: a view with choices that Done applies. Edit mode's
 * {@link WallpaperCard} hosts one, and the first launch's {@link WallpaperPickerSurface}.
 */
public interface PickerPage {
    /** The page's view tree, added once and kept. */
    @NonNull View root();

    /** The page is on screen (or about to be): start what animates. */
    void onShown();

    /** The page has left the screen but lives on: stop what animates. */
    void onHidden();

    /**
     * The page is on its way off the screen for good: what was tried and never applied is undone
     * now, while the page still draws. Nothing by default.
     */
    default void onLeaving() {}

    /** The page's host closed: let go of everything. */
    void release();

    /** Runs {@code ready} once the page can draw what it opens on. At once by default. */
    default void whenReady(@NonNull Runnable ready) {
        ready.run();
    }

    /**
     * A row the page hands the card to place after its own rows (a switch); null for none.
     * Null by default.
     */
    @Nullable
    default View trailingRow() {
        return null;
    }

    /** Whether the page holds a choice nothing has applied yet. */
    default boolean hasPendingChanges() {
        return false;
    }

    /**
     * Applies every pending choice and runs exactly one of the callbacks on the main thread:
     * {@code done} when all of it is set, {@code failed} when something is not.
     */
    default void commit(@NonNull Runnable done, @NonNull Runnable failed) {
        done.run();
    }

    /**
     * Back, before the picker goes down: true when the page spent it going up a level (a
     * Live scene's page back to the scenes). False by default.
     */
    default boolean consumeBack() {
        return false;
    }

    /** The side the page shows (its Photo | Live tab, by name), for a relaunch; null for none. */
    @Nullable
    default String shownSide() {
        return null;
    }

    /** How far the shown side is scrolled, px, for a relaunch. 0 by default. */
    default int sideScrollY() {
        return 0;
    }

    /** How far the shown side's row is scrolled sideways, px from its leading edge. 0 by default. */
    default int sideScrollX() {
        return 0;
    }

    /**
     * Shows {@code side} (a name {@link #shownSide} gave) scrolled as given once it is laid
     * out: a relaunch's page as the last one stood. Nothing by default.
     */
    default void restoreSide(@NonNull String side, int scrollX, int scrollY) {}

    /**
     * The height the page needs at {@code widthPx}, px, measured from its own views (Photo,
     * Video); -1 when it fills the room it is given (Shader). -1 by default.
     */
    default int contentHeightPx(int widthPx) {
        return -1;
    }

    /** Whether the page shows its Photo side now (Depth effects stands with Photo only). False by default. */
    default boolean showsPhoto() {
        return false;
    }

    /**
     * Runs {@code listener} when what {@link #contentHeightPx} or {@link #showsPhoto} reports may
     * have changed: the side (Photo, Video, Shader), the picture strip's tiles or a line on Video.
     * Null stops it.
     */
    default void setContentChangedListener(@Nullable Runnable listener) {}

    /**
     * Whether a pick or framing step the page launched has not answered yet: whoever hosts it
     * keeps it up while the launcher is stopped under that step. False by default.
     */
    default boolean awaitingResult() {
        return false;
    }

    /**
     * Whether the page took a framed video as it was built: it stands on Video and importing,
     * and a carried side must not turn it away. False by default.
     */
    default boolean tookFramedVideo() {
        return false;
    }
}
