package com.termux.app.wayland;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.termux.BuildConfig;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

/**
 * Whether Wayland Display is offered here: a build with the host, on Android 10 or later. On an
 * older Android every Linux app opens on X11 Display, whatever was stored.
 */
public final class WaylandSupport {
    /** Android 10. */
    static final int MIN_SDK = 29;

    private WaylandSupport() {}

    public static boolean available() {
        return available(BuildConfig.WAYLAND_DISPLAY, Build.VERSION.SDK_INT);
    }

    static boolean available(boolean built, int sdk) {
        return built && sdk >= MIN_SDK;
    }

    /**
     * Where Wayland Display is not offered: drops what an earlier version that offered it left
     * behind. The stored choice, which a settings file with it is refused for, and the socket, which
     * a distro's shell would take for a display. Main thread.
     */
    public static void clearLeftovers(@NonNull Context context) {
        if (available()) return;
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(context);
        if (preferences != null && LinuxDisplayBackend.resolve(preferences.getLinuxDisplayBackend(), true)
            == LinuxDisplayBackend.WAYLAND) {
            preferences.getSharedPreferences().edit().remove(TERMUX_APP.KEY_LINUX_DISPLAY_BACKEND).apply();
        }
        new WaylandSocketOwner(WaylandAppRunner.socketPath(), new Handler(Looper.getMainLooper()), () -> {})
            .close();
    }
}
