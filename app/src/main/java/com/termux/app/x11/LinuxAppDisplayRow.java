package com.termux.app.x11;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wayland.LinuxDisplayBackend;
import com.termux.app.wayland.WaylandSupport;

/**
 * The Display row on a Linux app's page (Default, X11 Display or Wayland Display), in the values
 * the page's list stores: what the settings page reads and writes, so the page needs nothing from
 * the Wayland side ({@link LinuxDisplayBackend} answers every question here).
 */
public final class LinuxAppDisplayRow {

    /** The entry values of X11 Display and Wayland Display; Default has its own on the page. */
    public static final String VALUE_X11 = LinuxDisplayBackend.VALUE_X11;
    public static final String VALUE_WAYLAND = LinuxDisplayBackend.VALUE_WAYLAND;

    /** The entry values of Run through X11's On and Off; Automatic has its own on the page. */
    public static final String VIA_X11_ON = com.termux.app.wayland.LinuxAppX11Route.Stored.ON.value;
    public static final String VIA_X11_OFF = com.termux.app.wayland.LinuxAppX11Route.Stored.OFF.value;

    private LinuxAppDisplayRow() {}

    /** The app's Run through X11 choice as an entry value, or null for Automatic. */
    @Nullable
    public static String viaX11Value(@NonNull X11AppSettingsStore store, @NonNull String appId) {
        return store.viaX11(appId).value;
    }

    /** Stores {@code value}; anything but {@link #VIA_X11_ON} or {@link #VIA_X11_OFF} is Automatic. */
    public static void setViaX11(@NonNull X11AppSettingsStore store, @NonNull String appId,
                                 @Nullable String value) {
        store.setViaX11(appId, com.termux.app.wayland.LinuxAppX11Route.Stored.parse(value));
    }

    /** Whether the app's page has the row: where the choice can change a launch, in this build. */
    public static boolean offered(boolean desktop, boolean waylandDesktop, boolean inContainer) {
        return LinuxDisplayBackend.choosable(WaylandSupport.available(), desktop, waylandDesktop,
            inContainer);
    }

    /**
     * Whether the app's page has the Run through X11 row: an ordinary app, which can open in
     * Windows at all in this build (not a desktop, and a container's app carries the lines too).
     */
    public static boolean viaX11Offered(boolean desktop, boolean waylandDesktop) {
        return WaylandSupport.available() && !desktop && !waylandDesktop;
    }

    /** Whether the app opens in Windows now, Default resolved: the only place Run through X11 means anything. */
    public static boolean opensInWindows(@NonNull Context context, @NonNull X11AppSettingsStore store,
                                         @NonNull String appId, boolean inContainer) {
        return LinuxDisplayBackend.forApp(WaylandSupport.available(), LinuxDisplayBackend.current(context),
            store.display(appId), false, false, inContainer) == LinuxDisplayBackend.WAYLAND;
    }

    /** Whether Default means Wayland Display now (the main setting, in this build). */
    public static boolean defaultIsWayland(@NonNull Context context) {
        return LinuxDisplayBackend.current(context) == LinuxDisplayBackend.WAYLAND;
    }

    /** The app's stored choice as an entry value, or null for Default. */
    @Nullable
    public static String value(@NonNull X11AppSettingsStore store, @NonNull String appId) {
        return store.display(appId).value;
    }

    /** Stores {@code value}; anything but {@link #VALUE_X11} or {@link #VALUE_WAYLAND} is Default. */
    public static void set(@NonNull X11AppSettingsStore store, @NonNull String appId,
                           @Nullable String value) {
        store.setDisplay(appId, LinuxDisplayBackend.Choice.parse(value));
    }
}
