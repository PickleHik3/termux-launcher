package com.termux.app.terminal;

import android.content.Context;
import android.os.PowerManager;

import androidx.annotation.NonNull;

import com.termux.app.ReducedMotion;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.properties.TermuxSharedProperties;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.view.CursorAnimation;
import com.termux.view.TerminalView;

/**
 * What the user's settings make of any terminal view, whichever activity it is in. A view has no
 * opinion of its own; these are read again on resume, as each can change while it is stopped.
 */
final class TerminalViewLook {

    private static final String LOG_TAG = "TerminalViewLook";

    private TerminalViewLook() { }

    /** The cursor's trail: the setting, and never while the phone saves power. */
    static void trail(@NonNull Context context, @NonNull TermuxAppSharedPreferences preferences, @NonNull TerminalView view) {
        boolean enabled = preferences.isTerminalCursorTrailEnabled();
        if (enabled) {
            PowerManager powerManager = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (powerManager != null && powerManager.isPowerSaveMode()) enabled = false;
        }
        view.setCursorTrailEnabled(enabled);
    }

    /**
     * Whether the empty band around the text grid takes the background colour of the nearest edge
     * cell (Ghostty's {@code window-padding-color = extend}). It follows the Wallpaper colors
     * switch and nothing else, unlike the trail: saving power does not turn it off.
     */
    static void paddingFill(@NonNull TermuxAppSharedPreferences preferences, @NonNull TerminalView view) {
        view.setPaddingFillEnabled(preferences.isTerminalDynamicColorsEnabled());
    }

    /**
     * Marks the addresses a tap would open. Touch has no hover, so the mark is the tap target's
     * only affordance; it follows the same setting as the tap, and takes the theme's accent so it
     * reads as interactive against any text colour.
     */
    static void links(@NonNull Context context, @NonNull TermuxSharedProperties properties, @NonNull TerminalView view) {
        int color = 0;
        if (properties.shouldOpenTerminalTranscriptURLOnClick()) {
            color = com.google.android.material.color.MaterialColors.getColor(context,
                androidx.appcompat.R.attr.colorPrimary, 0);
        }
        view.setUrlUnderlineColor(color);
        view.setUrlTapEnabled(color != 0);
    }

    /** Starts the cursor's animation and blink as the settings have them, or stops both. */
    static void blink(@NonNull Context context, @NonNull TermuxSharedProperties properties,
                      @NonNull TerminalView view, boolean start) {
        if (!start) {
            view.setTerminalCursorBlinkerState(false);
            return;
        }
        CursorAnimation animation = CursorAnimation.fromId(properties.getTerminalCursorAnimation());
        int rate = properties.getTerminalCursorBlinkRate();
        // An animation moves with the blink off too; over a character it then blinks at the usual rate.
        // With the phone's animations turned down it stands still, and says nothing of commands.
        boolean still = ReducedMotion.isEnabled(context);
        if (animation != null) rate = still ? 0 : rate > 0 ? rate : SettingDeclarations.CURSOR_BLINK_ON_RATE;
        view.setCursorAnimation(animation);
        view.setCursorShowsCommands(!still && properties.isTerminalCursorShowingCommands());
        // If set/update the cursor blinking rate is successful, then enable cursor blinker
        if (view.setTerminalCursorBlinkerRate(rate)) view.setTerminalCursorBlinkerState(true);
        else Logger.logError(LOG_TAG, "Failed to start cursor blinker");
    }
}
