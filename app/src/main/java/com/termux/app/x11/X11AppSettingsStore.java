package com.termux.app.x11;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.model.X11Apps;
import com.termux.shared.termux.TermuxConstants;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Per-app settings of Linux apps on the display. Touch mode and scale live here as one JSON blob
 * ({@link X11AppSettings}); drawing in software and hiding from the drawer stay in the stores that
 * already own them, so their launch-time and drawer readers keep working untouched.
 *
 * <p>Read fresh on every call, no cache: the settings page and the display hold separate
 * instances, like {@link X11GpuProfileStore}.
 */
public final class X11AppSettingsStore {

    private static final String PREFS_KEY_V1 = "x11_app_settings_v1";
    /** One app's display choice is stored under this prefix plus its id. */
    private static final String PREFS_KEY_DISPLAY_PREFIX = "x11_app_display_";
    /** One app's Run through X11 choice is stored under this prefix plus its id. */
    private static final String PREFS_KEY_VIA_X11_PREFIX = "x11_app_via_x11_";
    /** One app's own Linux window opacity (percent) is stored under this prefix plus its id (#423). */
    public static final String PREFS_KEY_OPACITY_PREFIX = "x11_app_opacity_";
    /** The display's own paste shortcut; the settings page and the keyboard both read it here. */
    public static final String PREFS_KEY_PASTE_SHORTCUT = "x11_paste_shortcut";

    @NonNull private final Context context;
    @NonNull private final SharedPreferences sharedPreferences;
    @NonNull private final X11GpuProfileStore gpuProfileStore;

    public X11AppSettingsStore(@NonNull Context context) {
        this.context = context.getApplicationContext();
        this.sharedPreferences = this.context.getSharedPreferences(
            TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE);
        this.gpuProfileStore = new X11GpuProfileStore(this.context);
    }

    /** The app's touch mode, or null to follow the display. */
    @Nullable
    public String touchMode(@NonNull String appId) {
        X11AppSettings.Overrides o = load().get(appId);
        return o == null ? null : o.touchMode;
    }

    /** Null or an unknown mode clears the override. */
    public void setTouchMode(@NonNull String appId, @Nullable String mode) {
        Map<String, X11AppSettings.Overrides> all = load();
        X11AppSettings.Overrides old = all.get(appId);
        put(all, appId, new X11AppSettings.Overrides(mode, old == null ? null : old.scale,
            old == null ? null : old.gpu, old == null ? null : old.pasteShortcut));
    }

    /** The app's scale, or null to follow the display. */
    @Nullable
    public String scale(@NonNull String appId) {
        X11AppSettings.Overrides o = load().get(appId);
        return o == null ? null : o.scale;
    }

    /** Null or an unknown scale clears the override. */
    public void setScale(@NonNull String appId, @Nullable String scale) {
        Map<String, X11AppSettings.Overrides> all = load();
        X11AppSettings.Overrides old = all.get(appId);
        put(all, appId, new X11AppSettings.Overrides(old == null ? null : old.touchMode, scale,
            old == null ? null : old.gpu, old == null ? null : old.pasteShortcut));
        java.util.function.Consumer<String> l = sScaleListener;
        if (l != null) l.accept(appId);
    }

    /**
     * Told the app id after every {@link #setScale}: the runner of a running desktop sets it to
     * reach that desktop (its scale was read once, at start). Null when no desktop runs.
     */
    @Nullable
    public static volatile java.util.function.Consumer<String> sScaleListener;

    /** The app's own GPU profile id (never software, see {@link #drawsInSoftware}), or null to follow. */
    @Nullable
    public String gpuProfile(@NonNull String appId) {
        X11AppSettings.Overrides o = load().get(appId);
        return o == null ? null : o.gpu;
    }

    /** Null, an unknown id or software clears it. */
    public void setGpuProfile(@NonNull String appId, @Nullable String profileId) {
        Map<String, X11AppSettings.Overrides> all = load();
        X11AppSettings.Overrides old = all.get(appId);
        put(all, appId, new X11AppSettings.Overrides(old == null ? null : old.touchMode,
            old == null ? null : old.scale, profileId, old == null ? null : old.pasteShortcut));
    }

    /** Apps that picked {@code profileId} follow the display setting again. */
    void dropGpuProfile(@NonNull String profileId) {
        for (String appId : appsWithOverrides()) {
            if (profileId.equals(gpuProfile(appId))) setGpuProfile(appId, null);
        }
    }

    /** The app's paste shortcut, or null to follow the display. */
    @Nullable
    public String pasteShortcut(@NonNull String appId) {
        X11AppSettings.Overrides o = load().get(appId);
        return o == null ? null : o.pasteShortcut;
    }

    /** Null or an unknown shortcut clears the override. */
    public void setPasteShortcut(@NonNull String appId, @Nullable String shortcut) {
        Map<String, X11AppSettings.Overrides> all = load();
        X11AppSettings.Overrides old = all.get(appId);
        put(all, appId, new X11AppSettings.Overrides(old == null ? null : old.touchMode,
            old == null ? null : old.scale, old == null ? null : old.gpu, shortcut));
    }

    /** Which display the app opens under; Default follows the main Display setting. */
    @NonNull
    public com.termux.app.wayland.LinuxDisplayBackend.Choice display(@NonNull String appId) {
        return com.termux.app.wayland.LinuxDisplayBackend.Choice.parse(
            sharedPreferences.getString(PREFS_KEY_DISPLAY_PREFIX + appId, null));
    }

    /** Default clears the choice. Kept beside, not inside, the JSON overrides. */
    public void setDisplay(@NonNull String appId,
                           @NonNull com.termux.app.wayland.LinuxDisplayBackend.Choice choice) {
        String key = PREFS_KEY_DISPLAY_PREFIX + appId;
        if (choice.value == null) sharedPreferences.edit().remove(key).apply();
        else sharedPreferences.edit().putString(key, choice.value).apply();
    }

    /** Whether the app runs through X11 inside Windows; Automatic when nothing is stored. */
    @NonNull
    public com.termux.app.wayland.LinuxAppX11Route.Stored viaX11(@NonNull String appId) {
        return com.termux.app.wayland.LinuxAppX11Route.Stored.parse(
            sharedPreferences.getString(PREFS_KEY_VIA_X11_PREFIX + appId, null));
    }

    /** Automatic clears the choice. Kept beside, not inside, the JSON overrides. */
    public void setViaX11(@NonNull String appId,
                          @NonNull com.termux.app.wayland.LinuxAppX11Route.Stored choice) {
        String key = PREFS_KEY_VIA_X11_PREFIX + appId;
        if (choice.value == null) sharedPreferences.edit().remove(key).apply();
        else sharedPreferences.edit().putString(key, choice.value).apply();
    }

    /** The app's own window opacity in percent, or null to follow the global Linux opacity (#423). */
    @Nullable
    public Integer opacity(@NonNull String appId) {
        String key = PREFS_KEY_OPACITY_PREFIX + appId;
        if (!sharedPreferences.contains(key)) return null;
        try {
            return sharedPreferences.getInt(key, 100);
        } catch (ClassCastException e) {
            return null;
        }
    }

    /** Null clears the override; a number is kept inside 20 to 100. */
    public void setOpacity(@NonNull String appId, @Nullable Integer percent) {
        String key = PREFS_KEY_OPACITY_PREFIX + appId;
        if (percent == null) sharedPreferences.edit().remove(key).apply();
        else sharedPreferences.edit().putInt(key, com.termux.app.tiling.desktop.PaneLook.clampOpacity(percent)).apply();
    }

    /** The display's paste shortcut; Ctrl+V until the user changes it. */
    @NonNull
    public String globalPasteShortcut() {
        String value = sharedPreferences.getString(PREFS_KEY_PASTE_SHORTCUT, null);
        return X11AppSettings.isPasteShortcut(value) ? value : X11AppSettings.PASTE_CTRL_V;
    }

    public void setGlobalPasteShortcut(@Nullable String shortcut) {
        if (X11AppSettings.isPasteShortcut(shortcut)) {
            sharedPreferences.edit().putString(PREFS_KEY_PASTE_SHORTCUT, shortcut).apply();
        } else {
            sharedPreferences.edit().remove(PREFS_KEY_PASTE_SHORTCUT).apply();
        }
    }

    public boolean drawsInSoftware(@NonNull String appId) {
        return gpuProfileStore.drawsInSoftware(appId);
    }

    public void setDrawsInSoftware(@NonNull String appId, boolean software) {
        gpuProfileStore.setDrawsInSoftware(appId, software);
    }

    public boolean hiddenInDrawer(@NonNull String appId) {
        return LauncherAppDataProvider.getInstance(context).hiddenApps()
            .isHidden(X11Apps.ref(appId).stableId());
    }

    public void setHiddenInDrawer(@NonNull String appId, boolean hidden) {
        LauncherAppDataProvider.getInstance(context).hiddenApps()
            .setHidden(X11Apps.ref(appId).stableId(), hidden);
    }

    /** Apps with a touch mode or scale override (not the software and hidden switches); a copy. */
    @NonNull
    public Set<String> appsWithOverrides() {
        return new TreeSet<>(load().keySet());
    }

    /** One setting on an app's page that can differ from what the display does, in the page's order. */
    public enum Setting { OPENS_IN, VIA_X11, GRAPHICS, TOUCH_MODE, SCALE, OPACITY, PASTE_SHORTCUT, HIDDEN }

    /** Every setting of the app's own that differs from what the display does, in the page's order. */
    @NonNull
    public List<Setting> differing(@NonNull String appId) {
        X11AppSettings.Overrides o = load().get(appId);
        List<Setting> out = new ArrayList<>();
        if (display(appId).value != null) out.add(Setting.OPENS_IN);
        // Kept while the app opens in Single screen, but its row shows only while it opens in Windows.
        if (viaX11(appId).value != null && LinuxAppDisplayRow.opensInWindows(context, this, appId,
                !X11Apps.containerOf(appId).isEmpty())) {
            out.add(Setting.VIA_X11);
        }
        if ((o != null && o.gpu != null) || drawsInSoftware(appId)) out.add(Setting.GRAPHICS);
        if (o != null && o.touchMode != null) out.add(Setting.TOUCH_MODE);
        if (o != null && o.scale != null) out.add(Setting.SCALE);
        if (opacity(appId) != null) out.add(Setting.OPACITY);
        if (o != null && o.pasteShortcut != null) out.add(Setting.PASTE_SHORTCUT);
        if (hiddenInDrawer(appId)) out.add(Setting.HIDDEN);
        return out;
    }

    @NonNull
    private Map<String, X11AppSettings.Overrides> load() {
        return X11AppSettings.parse(sharedPreferences.getString(PREFS_KEY_V1, ""));
    }

    private void put(@NonNull Map<String, X11AppSettings.Overrides> all, @NonNull String appId,
                     @NonNull X11AppSettings.Overrides value) {
        Map<String, X11AppSettings.Overrides> next = new LinkedHashMap<>(all);
        if (value.isEmpty()) next.remove(appId); else next.put(appId, value);
        if (next.equals(all)) return;
        if (next.isEmpty()) {
            sharedPreferences.edit().remove(PREFS_KEY_V1).apply();
        } else {
            sharedPreferences.edit().putString(PREFS_KEY_V1, X11AppSettings.encode(next)).apply();
        }
    }
}
