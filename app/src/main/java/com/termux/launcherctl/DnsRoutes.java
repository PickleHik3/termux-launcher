package com.termux.launcherctl;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.app.network.AndroidDnsMirror;

/**
 * The routes {@code launcherctl dns} and {@code launcherctl dns sync} sit on: what the Linux
 * programs' resolver file follows, and a re-read of Android's active network by hand. Plain text,
 * a few lines.
 */
final class DnsRoutes {

    private DnsRoutes() {
    }

    static boolean handles(@NonNull String method, @NonNull String path) {
        if ("/v1/dns".equals(path)) return "GET".equals(method);
        if ("/v1/dns/sync".equals(path)) return "POST".equals(method);
        return false;
    }

    @NonNull
    static LinuxAppsRoutes.Result handle(@NonNull Context context, @NonNull String path) {
        try {
            AndroidDnsMirror mirror = AndroidDnsMirror.get(context);
            String body = "/v1/dns/sync".equals(path) ? mirror.syncNow() : mirror.status();
            return new LinuxAppsRoutes.Result(200, "text/plain; charset=utf-8", body);
        } catch (RuntimeException e) {
            return new LinuxAppsRoutes.Result(500, "text/plain; charset=utf-8", "dns: failed");
        }
    }
}
