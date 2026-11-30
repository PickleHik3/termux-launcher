package com.termux.app.wayland;

import android.content.Context;
import android.content.pm.ApplicationInfo;

import androidx.annotation.NonNull;

import com.termux.shared.termux.TermuxConstants;

/**
 * Measurement spike, not a feature: shows a Linux window on a {@code SurfaceView} instead of a
 * {@code TextureView}, to measure what the surface type costs. No UI and no registry entry; a
 * debuggable build reads one boolean from the default preferences file, set on the phone with
 * {@code run-as} before the launcher restarts. Off (absent) is today's path.
 */
final class LinuxSurfaceSpike {

    /** In {@code <package>_preferences.xml}; not a setting, so not in the settings registry. */
    static final String PREF_KEY = "debug_linux_window_surface_view";

    private LinuxSurfaceSpike() {}

    /** True on a debuggable build whose preferences hold the key set to true. Never throws. */
    static boolean enabled(@NonNull Context context) {
        try {
            ApplicationInfo info = context.getApplicationInfo();
            if (info == null || (info.flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) return false;
            return context.getSharedPreferences(
                TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
                Context.MODE_PRIVATE).getBoolean(PREF_KEY, false);
        } catch (RuntimeException e) {
            return false;
        }
    }
}
