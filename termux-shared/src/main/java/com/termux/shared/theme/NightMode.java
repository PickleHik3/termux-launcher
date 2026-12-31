package com.termux.shared.theme;

import android.content.Context;
import android.content.res.Configuration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;
import com.termux.shared.logger.Logger;

/**
 * The modes used by to decide night mode for themes, and the one answer to whether it is day or night: nothing else
 * reads or writes the night bits of a {@link Configuration}.
 */
public enum NightMode {

    /**
     * Night theme should be enabled.
     */
    TRUE("true", AppCompatDelegate.MODE_NIGHT_YES),
    /**
     * Dark theme should be enabled.
     */
    FALSE("false", AppCompatDelegate.MODE_NIGHT_NO),
    /**
     * Use night or dark theme depending on system night mode.
     * https://developer.android.com/guide/topics/resources/providing-resources#NightQualifier
     */
    SYSTEM("system", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM),
    /**
     * Night theme with true-black surfaces (sheets, bars, cards, the terminal's ground) wherever
     * the dark theme applies; the accent still comes from the wallpaper.
     */
    BLACK("black", AppCompatDelegate.MODE_NIGHT_YES);

    /**
     * The current app wide night mode used by various libraries. Defaults to {@link #SYSTEM}.
     */
    private static NightMode APP_NIGHT_MODE;

    private static final String LOG_TAG = "NightMode";

    private final String name;

    @AppCompatDelegate.NightMode
    private final int mode;

    NightMode(final String name, int mode) {
        this.name = name;
        this.mode = mode;
    }

    public String getName() {
        return name;
    }

    public int getMode() {
        return mode;
    }

    /** Whether this mode wears the night theme whatever the system says (Dark and Black). */
    public boolean forcesNight() {
        return this == TRUE || this == BLACK;
    }

    /**
     * Whether what {@code context} draws wears the night theme. Ask with an activity's or a view's context: the
     * application's and a service's have the phone's mode, which an app pinned to one mode does not wear (see
     * {@link #worn}).
     */
    public static boolean isNight(@NonNull Context context) {
        return isNight(context.getResources().getConfiguration());
    }

    public static boolean isNight(@NonNull Configuration configuration) {
        return (configuration.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    /** {@code configuration} in night or in day, whichever it was; a copy. */
    @NonNull
    public static Configuration forced(@NonNull Configuration configuration, boolean night) {
        Configuration forced = new Configuration(configuration);
        forced.uiMode = (forced.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
            | (night ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        return forced;
    }

    /**
     * The phone's {@code configuration} with the day or night the app wears.
     *
     * <p>{@code termux.properties}' {@code night-mode} can pin the app to day or night, and an activity pins it with
     * {@code setLocalNightMode}, so a flip of the phone moves the application's configuration without moving a single
     * colour the app displays. What is derived with no activity to ask has to be derived from this instead.
     */
    @NonNull
    public static Configuration worn(@NonNull Configuration configuration) {
        NightMode mode = getAppNightMode();
        return mode == SYSTEM ? configuration : forced(configuration, mode.forcesNight());
    }

    /**
     * Only the day or night of {@link #worn}, to lay over a context that goes on following the phone in all else, a
     * turned screen too ({@code applyOverrideConfiguration}). Null while the app follows the phone in this as well.
     */
    @Nullable
    public static Configuration pinned(@NonNull Configuration phone) {
        if (getAppNightMode() == SYSTEM) return null;
        Configuration only = new Configuration();
        only.fontScale = 0f;
        only.uiMode = worn(phone).uiMode;
        return only;
    }

    /**
     * Get {@link NightMode} for {@code name} if found, otherwise {@code null}.
     */
    @Nullable
    public static NightMode modeOf(String name) {
        for (NightMode v : NightMode.values()) {
            if (v.name.equals(name)) {
                return v;
            }
        }
        return null;
    }

    /**
     * Get {@link NightMode} for {@code name} if found, otherwise {@code def}.
     */
    @NonNull
    public static NightMode modeOf(@Nullable String name, @NonNull NightMode def) {
        NightMode nightMode = modeOf(name);
        return nightMode != null ? nightMode : def;
    }

    /**
     * Set {@link #APP_NIGHT_MODE}.
     */
    public static void setAppNightMode(@Nullable String name) {
        if (name == null || name.isEmpty()) {
            APP_NIGHT_MODE = SYSTEM;
        } else {
            NightMode nightMode = NightMode.modeOf(name);
            if (nightMode == null) {
                Logger.logError(LOG_TAG, "Invalid APP_NIGHT_MODE \"" + name + "\"");
                return;
            }
            APP_NIGHT_MODE = nightMode;
        }
        Logger.logVerbose(LOG_TAG, "Set APP_NIGHT_MODE to \"" + APP_NIGHT_MODE.getName() + "\"");
    }

    /**
     * Get {@link #APP_NIGHT_MODE}.
     */
    @NonNull
    public static NightMode getAppNightMode() {
        if (APP_NIGHT_MODE == null)
            APP_NIGHT_MODE = SYSTEM;
        return APP_NIGHT_MODE;
    }
}
