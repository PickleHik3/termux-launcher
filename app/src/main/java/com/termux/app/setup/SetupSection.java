package com.termux.app.setup;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

/** One step of the first-launch flow: a card on the flow's sheet. */
interface SetupSection {

    /** The step's name for the meta line, in plain words ("Permissions"). */
    @StringRes int nameRes();

    /** The step's content, built fresh each time the step is shown. */
    @NonNull View createView(@NonNull Context context, @NonNull SetupState state);

    /** Called after the step is on screen. */
    default void onShown() { }

    /** Called when another step replaces this one or the flow closes: stop anything playing. */
    default void onHidden() { }

    /** The activity is in front again (a system page or a permission box was left). */
    default void onResumed() { }

    /** Whether the miniature of the launcher stays above the sheet for this step. */
    default boolean showsMiniature() { return false; }

    /**
     * What stands over the launcher's Dock while this step is up, or null. The launcher is then
     * not a miniature: it is lifted at its real size until its Dock stands on the sheet.
     */
    @Nullable default View createStage(@NonNull Context context, @NonNull SetupState state) { return null; }

    /** The step fills the window and draws its own ground (the showcase). */
    default boolean fullScreen() { return false; }

    /** Whether Skip passes this step. The Look step has no Skip. */
    default boolean canSkip() { return true; }

    /** The main button's words, or 0 for Continue. */
    @StringRes default int continueRes() { return 0; }

    /**
     * The main button was tapped. Return false to stay on the step (it did its own work and will
     * move on by itself, or something is still to pick).
     */
    default boolean onContinue(@NonNull SetupState state) { return true; }

    /**
     * A key on a hardware keyboard, before anything under the flow sees it. True when the step
     * took it.
     */
    default boolean onKey(@NonNull android.view.KeyEvent event) { return false; }

    /** Skip passed this step: it drops whatever it would have started at the flow's end. */
    default void onSkipped(@NonNull SetupState state) {
    }
}
