package com.termux.app;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.fonts.FontInstallCoordinator;
import com.termux.app.setup.FirstFont;
import com.termux.app.theme.LauncherSchemeTheme;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * Lets what is picked in Termux:Styling show. The styling app writes {@code colors.properties} or
 * {@code font.ttf} and broadcasts which; the launcher's own wallpaper colours and managed font
 * outrank those files, so without this a pick changes nothing and says nothing about why.
 *
 * <p>Only the styling app sends {@code EXTRA_RELOAD_STYLE}: the in-app reload carries
 * {@code EXTRA_RECREATE_ACTIVITY} alone, so this cannot fire on our own restyles.
 */
final class StylingAppPicks {

    private static final String LOG_TAG = "StylingAppPicks";

    private StylingAppPicks() {}

    /** Hears every broadcast the activity gets; {@code onScheme} runs when a colour scheme was picked. */
    static void heed(@NonNull Context context, @NonNull Intent intent,
                     @Nullable TermuxAppSharedPreferences preferences, @NonNull Runnable onScheme) {
        if (!TERMUX_ACTIVITY.ACTION_RELOAD_STYLE.equals(intent.getAction())) return;
        String picked = intent.getStringExtra(TERMUX_ACTIVITY.EXTRA_RELOAD_STYLE);
        if ("colors".equals(picked)) {
            schemePicked(preferences);
            onScheme.run();
        } else if ("font".equals(picked)) {
            fontPicked(context);
        }
    }

    /**
     * Wallpaper colours give way to the scheme. Turning them back on hands the palette back to the
     * wallpaper, which is what the hint under that switch says.
     */
    private static void schemePicked(@Nullable TermuxAppSharedPreferences preferences) {
        if (preferences != null && preferences.isTerminalDynamicColorsEnabled()
                && TermuxConstants.TERMUX_COLOR_PROPERTIES_FILE.isFile()) {
            Logger.logInfo(LOG_TAG, "Termux:Styling wrote a colour scheme; disabling wallpaper colours");
            preferences.setTerminalDynamicColorsEnabled(false);
        }
        // Whether or not the chrome follows the scheme now: the cache is keyed on the file, the
        // user may switch the source later without touching the file again, and the recreate this
        // broadcast triggers must theme from the new answer.
        LauncherSchemeTheme.invalidate();
    }

    /** The managed font gives way; its family stays on disk, one tap away on Terminal fonts. */
    private static void fontPicked(@NonNull Context context) {
        FontInstallCoordinator.getInstance(context).yieldToFontFile();
        // The first launch's font gave way to a choice; it did not fail to arrive.
        FirstFont.told(context);
    }
}
