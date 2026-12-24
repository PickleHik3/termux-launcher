package com.termux.app.setup;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

/** One page of the first-launch flow: a step, or a page opened from one to change something. */
interface SetupSection {

    /** The page's name in plain words, for a screen reader's announcement. */
    @StringRes int nameRes();

    /** The page's content, built fresh each time it is shown. It is at least as tall as its room. */
    @NonNull View createView(@NonNull Context context, @NonNull SetupState state);

    /** Called after the page is on screen. */
    default void onShown() { }

    /** Called when another page replaces this one or the flow closes: stop anything playing. */
    default void onHidden() { }

    /** The activity is in front again (a system page or a permission box was left). */
    default void onResumed() { }

    /** Whether the wallpaper carries the page: it shows through the middle, and words keep to the ends. */
    default boolean onWallpaper() { return false; }

    /** The words of the quiet button beside the main one, or null for none. */
    @Nullable default CharSequence secondary(@NonNull Context context, @NonNull SetupState state) { return null; }

    /** The quiet button was tapped. Return false to stay on the page. */
    default boolean onSecondary(@NonNull SetupState state) { return true; }

    /** The main button's words, or null for Continue on a step and Done on a page opened from one. */
    @Nullable default CharSequence primary(@NonNull Context context, @NonNull SetupState state) { return null; }

    /** Whether the main button can be tapped now. */
    default boolean primaryEnabled(@NonNull SetupState state) { return true; }

    /**
     * The main button was tapped. Return false to stay on the page (it did its own work, or
     * something is still to do).
     */
    default boolean onContinue(@NonNull SetupState state) { return true; }

    /** Back was pressed. True when the page took a step back within itself. */
    default boolean onBack(@NonNull SetupState state) { return false; }

    /**
     * A key on a hardware keyboard, before anything under the flow sees it. True when the page
     * took it.
     */
    default boolean onKey(@NonNull android.view.KeyEvent event) { return false; }
}
