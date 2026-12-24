package com.termux.app.x11;

import androidx.annotation.NonNull;

/** Prefix Linux apps for tests outside this package, whose constructors are package-private. */
public final class LinuxAppsForTest {
    private LinuxAppsForTest() {}

    @NonNull
    public static LinuxAppCatalog.LinuxApp app(@NonNull String desktopFile, @NonNull String name) {
        return new LinuxAppCatalog.LinuxApp(desktopFile, name, desktopFile, "", "");
    }
}
