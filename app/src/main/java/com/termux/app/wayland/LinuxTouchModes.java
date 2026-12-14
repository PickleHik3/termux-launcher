package com.termux.app.wayland;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import com.termux.app.x11.LinuxAppCatalog;
import com.termux.app.x11.X11AppSettings;
import com.termux.app.x11.X11AppSettingsResolver;
import com.termux.app.x11.X11AppSettingsStore;
import com.termux.app.x11.X11LinuxAppRunner;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Which touch mode (Trackpad, Touch, Direct; {@link X11AppSettings}) a Linux window takes: its
 * app's own over the display's {@code touchMode}, the same settings X11 windows use, and Touch
 * while neither is set. The app is the one the launcher started the window for when known, else
 * the one its class belongs to; the class lookup (a catalogue scan) runs once per class on the
 * executor, and until it answers the display's mode applies. App overrides are kept per app and
 * class; {@link #invalidate} drops them when settings change. The display's mode is read live.
 */
final class LinuxTouchModes {

    /** Where the answers come from. */
    interface Source {
        /** The display's stored touch mode, as stored (possibly null or unknown). */
        @Nullable String globalMode();

        /** The app's own touch mode, or null to follow the display. */
        @Nullable String overrideOf(@NonNull String appId);

        /** Whether this app's windows follow the display (it is the running desktop itself). */
        boolean followsDisplay(@NonNull String appId);

        /** The app id a window class belongs to, or null for none. Slow: called off the main thread. */
        @Nullable String appIdFor(@NonNull String wmClass);
    }

    /** The display's touch mode key, in the display's own (default) preferences. */
    static final String PREF_TOUCH_MODE = "touchMode";
    /** Kept for an app or class with no override of its own. */
    private static final String NONE = "";

    /** The live source: the display's preferences, the settings store and the app catalogue. */
    @NonNull
    static LinuxTouchModes over(@NonNull Context context, @NonNull X11AppSettingsStore store) {
        SharedPreferences display = PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
        return new LinuxTouchModes(new Source() {
            @Nullable @Override public String globalMode() {
                return display.getString(PREF_TOUCH_MODE, null);
            }

            @Nullable @Override public String overrideOf(@NonNull String appId) {
                return store.touchMode(appId);
            }

            @Override public boolean followsDisplay(@NonNull String appId) {
                return X11LinuxAppRunner.isDesktopRunning(appId);
            }

            @Nullable @Override public String appIdFor(@NonNull String wmClass) {
                return X11AppSettingsResolver.appIdForWindowClass(
                    LinuxAppCatalog.scan(LinuxAppCatalog.roots()), wmClass);
            }
        }, Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "linux-touch-mode");
            t.setDaemon(true);
            return t;
        }));
    }

    @NonNull private final Source source;
    @NonNull private final Executor executor;
    @NonNull private final ConcurrentHashMap<String, String> byApp = new ConcurrentHashMap<>();
    @NonNull private final ConcurrentHashMap<String, String> byClass = new ConcurrentHashMap<>();
    @NonNull private final Set<String> pending = ConcurrentHashMap.newKeySet();
    private volatile int generation;

    LinuxTouchModes(@NonNull Source source, @NonNull Executor executor) {
        this.source = source;
        this.executor = executor;
    }

    /**
     * The decision: a valid app override wins, then a valid display mode, else Touch. A stored
     * Trackpad reads as Direct ({@link X11AppSettings#appTouchMode}): the trackpad is the
     * Workspace's mode now, never a window's.
     */
    @NonNull
    static String resolve(@Nullable String global, @Nullable String override) {
        String display = X11AppSettings.isTouchMode(global) ? global : X11AppSettings.TOUCH_TOUCH;
        String mode = X11AppSettingsResolver.effectiveTouchMode(display, override);
        String read = X11AppSettings.appTouchMode(mode);
        return read != null ? read : X11AppSettings.TOUCH_TOUCH;
    }

    /**
     * The touch mode of a window started for app {@code appId} (null when the launcher did not
     * start it) whose class is {@code wmClass} (empty for none). Main thread.
     */
    @NonNull
    String modeFor(@Nullable String appId, @NonNull String wmClass) {
        String global = source.globalMode();
        if (appId != null && !appId.isEmpty()) {
            String known = byApp.get(appId);
            if (known == null) {
                String override = source.followsDisplay(appId) ? null : source.overrideOf(appId);
                known = X11AppSettings.isTouchMode(override) ? override : NONE;
                byApp.put(appId, known);
            }
            return resolve(global, known);
        }
        if (wmClass.isEmpty()) return resolve(global, null);
        String known = byClass.get(wmClass);
        if (known == null) resolveLater(wmClass);
        return resolve(global, known);
    }

    /** Settings or the installed apps changed: every override is looked up again. */
    void invalidate() {
        generation++;
        byApp.clear();
        byClass.clear();
    }

    private void resolveLater(@NonNull String wmClass) {
        if (!pending.add(wmClass)) return;
        final int mine = generation;
        try {
            executor.execute(() -> {
                try {
                    String appId = source.appIdFor(wmClass);
                    String override = appId == null || source.followsDisplay(appId) ? null : source.overrideOf(appId);
                    if (mine == generation) byClass.put(wmClass, X11AppSettings.isTouchMode(override) ? override : NONE);
                } catch (RuntimeException ignored) {
                    // Not kept: the display's mode answers and the next touch asks again.
                } finally {
                    pending.remove(wmClass);
                }
            });
        } catch (RuntimeException e) {
            pending.remove(wmClass);
        }
    }
}
