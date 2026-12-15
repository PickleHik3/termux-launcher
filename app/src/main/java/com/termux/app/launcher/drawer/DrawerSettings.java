package com.termux.app.launcher.drawer;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.home.HomeSettings;

/**
 * The Settings › Dock rows added with the settings restructure's third wave, stored in
 * the app's default preferences beside Home's and read only through here. Every default is the
 * drawer as it was, so an install that never opens the rows sees no change and nothing is pinned.
 *
 * <p>Settings writes them through its page store, which hands every key {@link #owns} to
 * {@link HomeSettings}' generic accessors; the drawer reads them once per open, never per frame.
 */
public final class DrawerSettings {

    private DrawerSettings() {}

    /** App search › Open the only match. Off: Enter opens it, as it always did. */
    public static final String KEY_OPEN_ONLY_MATCH = "app_launcher_drawer_open_only_match";

    /**
     * Drawer › Bottom search bar. On: the bar (and the Apps / Categories switch with it) stands at
     * the sheet's bottom, in thumb reach; off: at the top. On until chosen: the sheet has stood at
     * the bottom since 2.0.0-pre.8, so an install that never touched the row keeps what it sees.
     * Earlier builds' row wrote {@code false} on attach; start-up forgets that once
     * ({@code TermuxAppSharedPreferences.forgetDrawerSearchBottom}).
     */
    public static final String KEY_SEARCH_BOTTOM =
        com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
            .KEY_APP_LAUNCHER_DRAWER_SEARCH_BOTTOM;
    public static final boolean SEARCH_BOTTOM_DEFAULT = true;

    /** Drawer › A–Z strip: an {@link AppDrawerAzSide} value. Right, as the drawer was drawn. */
    public static final String KEY_AZ_SIDE = "app_launcher_drawer_az_side";

    /**
     * App search › Glance in search: the command palette's Glance line, shown before anything is
     * typed. On at first; a hold on the line turns it off through {@link #setPaletteGlance}.
     */
    public static final String KEY_PALETTE_GLANCE = "app_launcher_palette_glance";

    public static boolean owns(@Nullable String key) {
        return KEY_OPEN_ONLY_MATCH.equals(key) || KEY_SEARCH_BOTTOM.equals(key)
            || KEY_AZ_SIDE.equals(key) || KEY_PALETTE_GLANCE.equals(key);
    }

    public static boolean paletteGlance(@NonNull Context context) {
        return HomeSettings.getBoolean(context, KEY_PALETTE_GLANCE, true);
    }

    public static void setPaletteGlance(@NonNull Context context, boolean shown) {
        HomeSettings.putBoolean(context, KEY_PALETTE_GLANCE, shown);
    }

    @NonNull
    public static AppDrawerAzSide azSide(@NonNull Context context) {
        return AppDrawerAzSide.fromValue(HomeSettings.getString(context, KEY_AZ_SIDE, null));
    }

    public static boolean searchBottom(@NonNull Context context) {
        return HomeSettings.getBoolean(context, KEY_SEARCH_BOTTOM, SEARCH_BOTTOM_DEFAULT);
    }

    public static boolean openOnlyMatch(@NonNull Context context) {
        return HomeSettings.getBoolean(context, KEY_OPEN_ONLY_MATCH, false);
    }
}
