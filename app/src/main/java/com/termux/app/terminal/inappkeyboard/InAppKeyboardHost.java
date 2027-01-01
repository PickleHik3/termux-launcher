package com.termux.app.terminal.inappkeyboard;

import android.view.View;

import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

/**
 * Narrow activity seam used by the in-app keyboard controller.
 *
 * <p>WP4 implements this on {@code TermuxActivity}; keeping the controller behind this interface
 * lets its lifecycle and layout policy be tested without constructing the full activity.</p>
 */
public interface InAppKeyboardHost extends HostActions {

    /** The container whose context and visibility belong to the hosted keyboard. */
    View getKeyboardContainer();

    /**
     * Applies a requested keyboard visibility change. Activity hosts may stage the visible state
     * until destination geometry and visual backing are ready; simple/test hosts remain immediate.
     */
    default void setKeyboardContainerVisible(boolean visible) {
        getKeyboardContainer().setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    void attachKeyboardView(View keyboardView);

    void detachKeyboardView();

    void requestAccessoryGeometrySync();

    /** Measures the put-away keyboard for the bounds it will be shown at; it stays out of layout. */
    default void prewarmKeyboardMeasure() {
    }

    /**
     * Coalesces high-frequency geometry previews such as slider and drag updates. Activity hosts
     * can defer this to the next display frame; simple hosts retain the synchronous behavior.
     */
    default void requestAccessoryGeometryPreviewSync() {
        invalidateKeyboardMeasurement();
        requestAccessoryGeometrySync();
    }

    /**
     * Invalidate any host-cached keyboard measurement before a geometry sync. Required when the
     * keyboard view's intrinsic size changes without a container layout pass (height scale,
     * key margin, or corner radius previews) — the host cache is keyed only on the container's
     * width and available height and would otherwise pin the stack at the stale height.
     */
    void invalidateKeyboardMeasurement();

    /** Shows or hides the activity-owned geometry sliders, drag handle, and transaction controls. */
    void setKeyboardHeightAdjustmentVisible(boolean visible);

    /** The terminal used last, maybe out of sight: keys go by way of it, and its client keeps what is not for it. */
    TerminalView getTerminalView();

    /**
     * Leaves Android's key focus with the display's window when that is the one in front, so a
     * hardware key and Back reach it while this keyboard is up; false when it is the terminal's.
     */
    default boolean keepKeysWithDisplay() { return false; }

    /** The terminal the keys are for; null where none has them. */
    TerminalSession getCurrentSession();

    /** Re-run the pre-in-app-keyboard soft-input policy exactly once after disabling the feature. */
    void restoreLegacySoftKeyboardState();

    /**
     * An activity-owned text field takes the phone's keyboard, which allows stable IME insets, or
     * is done with it, which drops any late IME snapshot.
     */
    default void onExternalTextInput(boolean active) {}

    /** Execute a view mutation on the activity main thread. */
    void runOnMain(Runnable runnable);
}
