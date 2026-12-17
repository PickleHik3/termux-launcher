package com.termux.app.x11;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * What the display window is called wherever the row names it — its chip in the status bar —
 * and which of the display's apps that name and the chip's icon belong to. A terminal window's
 * chip names what runs in its active pane; the display window's names the app in front the same
 * way, one app and no count, and says Display only while no app is open.
 *
 * <p>Pure: the activity hands it what {@link X11WindowList} and {@link X11WindowIconResolver}
 * know, and applies the answer.
 */
public final class DisplayWindowName {

    private DisplayWindowName() {}

    /**
     * The app in front, as an index into the display's windows: the focused one, else the newest
     * open — a window manager can leave nothing focused (the desktop was tapped, the focused app
     * just closed) while apps are still open, and the chip should not read Display then. -1 when
     * no app is open.
     */
    public static int frontIndex(int count, int active) {
        if (count <= 0) return -1;
        return active >= 0 && active < count ? active : count - 1;
    }

    /**
     * Whose page the display window's Settings opens: the window class of the app in front
     * ({@link #frontIndex}) when {@code known} says an installed app claims it, so Settings goes
     * on to that app's own page; null for the display's own page, with no app open or a window
     * no installed app claims. {@code classes} are the display's windows' classes, in order.
     */
    @Nullable
    public static String settingsApp(@NonNull List<String> classes, int active,
                                     @NonNull Predicate<String> known) {
        int front = frontIndex(classes.size(), active);
        if (front < 0) return null;
        String wmClass = classes.get(front);
        if (wmClass == null || wmClass.trim().isEmpty() || !known.test(wmClass)) return null;
        return wmClass;
    }

    /**
     * The name for the display window: the front app's own name from its desktop entry, as the
     * drawer lists it; else the window's own label (its class, or its title); else
     * {@code fallback}, which is Display. Blank names count as none.
     */
    @NonNull
    public static String of(@Nullable String appName, @Nullable String windowLabel,
                            @NonNull String fallback) {
        String app = clean(appName);
        if (app != null) return app;
        String window = clean(windowLabel);
        return window != null ? window : fallback;
    }

    @Nullable
    private static String clean(@Nullable String name) {
        if (name == null) return null;
        String trimmed = name.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
