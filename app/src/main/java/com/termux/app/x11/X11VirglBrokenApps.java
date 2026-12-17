package com.termux.app.x11;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Apps known to draw a broken picture through the virgl ways ("Phone's OpenGL" and its compatible
 * variant), so they draw in software there. A rule of the launcher, never written into the user's
 * own per-app list: drop an entry here when its app is fixed. Pure.
 */
public final class X11VirglBrokenApps {

    /** Desktop-file names (unqualified, no extension): Firefox's WebRender shows black and white tiles on virgl. */
    private static final Set<String> DESKTOP_FILES = Collections.unmodifiableSet(new HashSet<>(
        Arrays.asList("firefox", "firefox-esr", "org.mozilla.firefox")));

    private X11VirglBrokenApps() {}

    /** Whether the app with this unqualified desktop-file name is on the list. */
    public static boolean isListed(@Nullable String desktopFile) {
        return desktopFile != null && DESKTOP_FILES.contains(desktopFile);
    }

    /** Whether {@code profile} is one of the two virgl ways. */
    public static boolean isVirgl(@Nullable X11GpuProbe.Profile profile) {
        return profile == X11GpuProbe.Profile.VIRGL || profile == X11GpuProbe.Profile.VIRGL_ANGLE;
    }

    /**
     * Whether the app is listed and the way it would get ({@code effective}, after a pick of
     * Automatic is resolved) is virgl.
     */
    public static boolean drawsInSoftware(@Nullable String desktopFile,
                                          @Nullable X11GpuProbe.Profile effective) {
        return isListed(desktopFile) && isVirgl(effective);
    }
}
