package com.termux.privileged;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/**
 * Centralized storage for privileged backend and endpoint policy toggles.
 */
public final class PrivilegedPolicyStore {

    public static final String PREFS_NAME = "termux_privileged_policy";

    /** auto, shizuku, root or off; see {@link PrivilegedChoice}. */
    public static final String KEY_BACKEND = "priv_backend";
    /** The three switches the choice replaced; read once to migrate and never written. */
    public static final String KEY_MASTER_ENABLED = "priv_master_enabled";
    public static final String KEY_PREFER_SHIZUKU = "priv_prefer_shizuku";
    public static final String KEY_ALLOW_SHELL_FALLBACK = "priv_allow_shell_fallback";
    /** The privileged lane: catalog tools marked {@code priv=shizuku} may run as shell (see {@code com.termux.privileged.lane}). */
    public static final String KEY_LANE_ENABLED = "priv_lane_enabled";
    private static final String KEY_LANE_NEEDED = "priv_lane_needed";

    private PrivilegedPolicyStore() {
    }

    /** True when the master switch and the lane's own switch are both on; the lane refuses every request otherwise. */
    public static boolean isLaneEnabled(Context context) {
        return isMasterEnabled(context) && isLaneSwitchOn(context);
    }

    /** Whether the lane's process may run: for the catalogue's tools, or for what else said it needs it. */
    public static boolean isLaneWanted(Context context) {
        return isMasterEnabled(context) && (isLaneSwitchOn(context) || getPrefs(context).getBoolean(KEY_LANE_NEEDED, false));
    }

    /** The Assistant's Phone control, which has a switch of its own, needs the process or no longer does. */
    public static void setLaneNeeded(Context context, boolean needed) {
        getPrefs(context).edit().putBoolean(KEY_LANE_NEEDED, needed).apply();
    }

    /** The lane's own switch alone, for the settings row, which shows it even while the master switch is off. */
    public static boolean isLaneSwitchOn(Context context) {
        return getPrefs(context).getBoolean(KEY_LANE_ENABLED, true);
    }

    public static void setLaneEnabled(Context context, boolean enabled) {
        getPrefs(context).edit().putBoolean(KEY_LANE_ENABLED, enabled).apply();
    }

    /**
     * The backend the user allows. A phone that still holds only the old three switches is moved
     * across once, on this first read; the old keys are never written again.
     */
    @NonNull
    public static PrivilegedChoice getChoice(Context context) {
        SharedPreferences prefs = getPrefs(context);
        PrivilegedChoice stored = PrivilegedChoice.fromStored(prefs.getString(KEY_BACKEND, null));
        if (stored != null) return stored;
        PrivilegedChoice migrated = PrivilegedChoice.migrate(
            prefs.getBoolean(KEY_MASTER_ENABLED, true),
            prefs.getBoolean(KEY_PREFER_SHIZUKU, true),
            prefs.getBoolean(KEY_ALLOW_SHELL_FALLBACK, true));
        prefs.edit().putString(KEY_BACKEND, migrated.stored).apply();
        return migrated;
    }

    public static void setChoice(Context context, @NonNull PrivilegedChoice choice) {
        getPrefs(context).edit().putString(KEY_BACKEND, choice.stored).apply();
    }

    public static boolean isMasterEnabled(Context context) {
        return getChoice(context) != PrivilegedChoice.OFF;
    }

    private static SharedPreferences getPrefs(Context context) {
        if (context == null) {
            throw new IllegalStateException("Context is required for privileged policy access");
        }
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
