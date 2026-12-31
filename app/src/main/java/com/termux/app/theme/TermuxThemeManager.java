package com.termux.app.theme;

import android.app.Activity;
import android.content.Context;
import android.view.ContextThemeWrapper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;

import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

public final class TermuxThemeManager {

    private static final String LOG_TAG = "TermuxThemeManager";

    /**
     * The app-only seed each live activity was themed with (absent: Android's wallpaper colours or
     * the scheme), so a moved picture is noticed and a recreate never repeats for one move.
     */
    private static final Map<Activity, Integer> THEMED_SEED = new WeakHashMap<>();

    /**
     * Whether a recreate for moved wallpaper colours must wait now (an edit-mode visit is open, or
     * its Done or Back is still settling the wallpaper): a recreate would end the visit and lose
     * its tries. Asked on the main thread.
     */
    public interface RecreateGate {
        boolean holds();
    }

    /** Each activity's gate; absent means never held. */
    private static final Map<Activity, RecreateGate> GATES = new WeakHashMap<>();
    /** Activities whose colours moved while their gate held: the recreate is owed, never dropped. */
    private static final Map<Activity, Boolean> OWED = new WeakHashMap<>();

    private TermuxThemeManager() {}

    /** {@code gate} holds {@code activity}'s wallpaper-colour recreates while it says so; null takes it away. */
    @MainThread
    public static void setRecreateGate(@NonNull Activity activity, @androidx.annotation.Nullable RecreateGate gate) {
        if (gate == null) GATES.remove(activity);
        else GATES.put(activity, gate);
    }

    /**
     * The gate may have let go: a recreate it held back is asked for again now (and still waits if
     * the gate holds).
     *
     * @return true when a recreate was asked for
     */
    @MainThread
    public static boolean gateOpened(@NonNull Activity activity) {
        if (OWED.remove(activity) == null) return false;
        return recreateIfWallpaperColorsMoved(activity);
    }

    /** For tests: {@code activity} counts as themed with {@code seed}, as {@link #applyThemeOverlays} records it. */
    static void markThemed(@NonNull Activity activity, @androidx.annotation.Nullable Integer seed) {
        synchronized (THEMED_SEED) {
            THEMED_SEED.put(activity, seed);
        }
    }

    /** Whether a recreate is owed to {@code activity} (its gate held one back). For tests. */
    static boolean recreateOwed(@NonNull Activity activity) {
        return OWED.containsKey(activity);
    }

    /**
     * The launcher's night mode and colours on a small screen of its own (a confirm card opened over
     * another app), before its {@code super.onCreate}; without it the card wears the phone's.
     */
    public static void wearLauncherTheme(@NonNull androidx.appcompat.app.AppCompatActivity activity) {
        com.termux.shared.termux.theme.TermuxThemeUtils.setAppNightMode(activity);
        com.termux.shared.activity.media.AppCompatActivityUtils.setNightMode(activity,
            com.termux.shared.theme.NightMode.getAppNightMode().getName(), true);
        applyThemeOverlays(activity);
    }

    /**
     * {@link #wearLauncherTheme} for a card with no activity (the Assistant's over other apps): {@code app}, the
     * application's context, in the day or night and the colours the launcher wears.
     */
    @NonNull
    public static Context launcherTheme(@NonNull Context app) {
        ContextThemeWrapper themed = new ContextThemeWrapper(app, com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        com.termux.shared.theme.NightMode mode = com.termux.shared.theme.NightMode.getAppNightMode();
        if (mode != com.termux.shared.theme.NightMode.SYSTEM) {
            themed.applyOverrideConfiguration(com.termux.shared.theme.NightMode.only(mode.forcesNight()));
        }
        Context worn = AppOnlyWallpaperColors.wrap(themed);
        layBlack(worn);
        return worn;
    }

    /**
     * Every activity's last theming step, called straight after {@code setTheme}.
     *
     * <p>Dynamic Material remains the default path. When the user has handed the chrome to the
     * terminal colour scheme, the scheme's palette is layered on top here — after {@code setTheme},
     * because that is what discards previously applied overlays. Otherwise, while the launcher
     * wears an app-only picture (ADR 0011), that picture's colours stand in for Android's
     * wallpaper's the same way.
     */
    public static void applyThemeOverlays(@NonNull Activity activity) {
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(activity);
        Integer seed = null;
        if (!LauncherSchemeTheme.apply(activity, preferences)) {
            WallpaperColorSource.Kind kind = AppOnlyWallpaperColors.kind(activity, preferences);
            if (kind == WallpaperColorSource.Kind.APP_ONLY) {
                seed = preferences.getWallpaperAppOnlySeed();
                AppOnlyWallpaperColors.apply(activity, seed);
            } else if (kind == WallpaperColorSource.Kind.NEEDS_SEED) {
                // Never decoded here: Android's colours this time, the seed taken on a worker, and
                // the re-theme asked for when it lands.
                requestSeed(activity);
            }
        }
        layBlack(activity);
        // What was decided, not whether the load succeeded: a load that fails must not make every
        // check after it see a move and recreate again.
        synchronized (THEMED_SEED) {
            THEMED_SEED.put(activity, seed);
        }
    }

    /**
     * Whether the Black overlay goes on: the night mode is Black and the palette in force is dark
     * ({@code surface}, its surface colour). Over a light palette (a light scheme) Black stands
     * down and the palette's own light theme shows.
     */
    public static boolean laysBlack(@androidx.annotation.Nullable com.termux.shared.theme.NightMode mode,
                                    int surface) {
        return wearsBlack(mode) && SchemeTone.isDark(surface);
    }

    /**
     * Black (decided 2026-11-28): the dark theme on true-black surfaces, over whatever colours were laid on before; the
     * accents stay theirs. Never over a light palette (a light terminal scheme the chrome follows sets its own
     * brightness): its dark ink would stand on black.
     */
    private static void layBlack(@NonNull Context themed) {
        if (laysBlack(com.termux.shared.theme.NightMode.getAppNightMode(),
                com.google.android.material.color.MaterialColors.getColor(themed,
                    com.google.android.material.R.attr.colorSurface, 0xFF000000))) {
            themed.getTheme().applyStyle(com.termux.R.style.ThemeOverlay_Termux_Black, true);
        }
    }

    /** Whether the app's night mode is Black: true-black surfaces over the dark theme. */
    public static boolean wearsBlack(@androidx.annotation.Nullable com.termux.shared.theme.NightMode mode) {
        return mode == com.termux.shared.theme.NightMode.BLACK;
    }

    /**
     * Recreates {@code activity} when the app-only colours it wears are no longer the ones that
     * apply: the app-only picture changed, the launcher left app-only mode, or the copy is gone.
     * This is how such a move re-themes, as a system wallpaper's colour change re-themes through a
     * configuration change. Cheap enough for every arrival (preferences, and stats of the copy only
     * while the app-only mark holds).
     *
     * @return true when a recreate was asked for
     */
    @MainThread
    public static boolean recreateIfWallpaperColorsMoved(@NonNull Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) return false;
        Integer themed;
        synchronized (THEMED_SEED) {
            if (!THEMED_SEED.containsKey(activity)) return false;
            themed = THEMED_SEED.get(activity);
        }
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(activity, false);
        WallpaperColorSource.Kind kind = AppOnlyWallpaperColors.kind(activity, preferences);
        if (kind == WallpaperColorSource.Kind.NEEDS_SEED) {
            requestSeed(activity);
            return false;
        }
        Integer now = kind == WallpaperColorSource.Kind.APP_ONLY
            ? preferences.getWallpaperAppOnlySeed() : null;
        if (Objects.equals(themed, now)) return false;
        RecreateGate gate = GATES.get(activity);
        if (gate != null && gate.holds()) {
            // Not taken as answered: the check the gate's release runs sees the move again.
            OWED.put(activity, Boolean.TRUE);
            Logger.logInfo(LOG_TAG, "Wallpaper colours moved; the recreate waits for edit mode");
            return false;
        }
        synchronized (THEMED_SEED) {
            // Held as answered, so a second check before the recreate lands asks for no other.
            THEMED_SEED.put(activity, now);
        }
        Logger.logInfo(LOG_TAG, "Wallpaper colours moved to " + (now == null ? "the system's"
            : "#" + Integer.toHexString(now)) + "; recreating " + activity.getClass().getSimpleName());
        activity.recreate();
        return true;
    }

    private static void requestSeed(@NonNull Activity activity) {
        WeakReference<Activity> ref = new WeakReference<>(activity);
        AppOnlyWallpaperColors.takeSeedInBackground(activity, () -> {
            Activity target = ref.get();
            if (target != null) recreateIfWallpaperColorsMoved(target);
        });
    }
}
