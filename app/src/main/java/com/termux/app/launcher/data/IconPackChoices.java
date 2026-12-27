package com.termux.app.launcher.data;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.launcher.model.IconPackInfo;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * The icon pack choice, listed and applied in one place: the Style settings rows and the
 * wallpaper picker page's Icon pack menu both read the installed packs and write the choice
 * through here, so the two never drift apart.
 */
public final class IconPackChoices {

    /** Every launcher icon (the app drawer and the rest), "" for the system's icons. */
    public static final String KEY_GLOBAL = "app_launcher_icon_pack_package";
    /** The dock and pinned pages only, over the global pack; "" follows the global pack. */
    public static final String KEY_PINNED = "app_launcher_pinned_icon_pack_package";

    /**
     * For a place that draws its apps from a pack of its own: the system's icons, where ""
     * follows the launcher's. No package is named so.
     */
    public static final String SYSTEM = "system";

    private IconPackChoices() {}

    /** One row: what it reads and the package it stores ("" for the default row). */
    public static final class Entry {
        @NonNull public final CharSequence label;
        @NonNull public final String value;

        public Entry(@NonNull CharSequence label, @NonNull String value) {
            this.label = label;
            this.value = value;
        }
    }

    /** The default row ({@code defaultLabel}, value "") first, then each pack in the given order. */
    @NonNull
    public static List<Entry> entries(@NonNull CharSequence defaultLabel, @NonNull List<IconPackInfo> packs,
                                      boolean themedOnly) {
        List<Entry> out = new ArrayList<>();
        out.add(new Entry(defaultLabel, ""));
        for (IconPackInfo pack : packs) {
            if (themedOnly && !pack.themed) continue;
            out.add(new Entry(pack.label, pack.packageName));
        }
        return out;
    }

    /**
     * The rows of a place that draws its apps from a pack of its own: {@code followLabel} (""),
     * the system's icons ({@link #SYSTEM}), then every installed pack.
     */
    @NonNull
    public static List<Entry> ownEntries(@NonNull Context context, @NonNull CharSequence followLabel) {
        List<Entry> out = entries(followLabel, IconPackRepository.getInstance(context).discoverIconPacks(), false);
        out.add(1, new Entry(context.getString(R.string.edit_mode_icon_pack_system), SYSTEM));
        return out;
    }

    /** What the {@link #ownEntries} row of {@code value} reads; a pack that is gone follows the launcher again. */
    @NonNull
    public static CharSequence ownLabel(@NonNull Context context, @NonNull CharSequence followLabel,
                                        @NonNull String value) {
        if (value.isEmpty()) return followLabel;
        if (SYSTEM.equals(value)) return context.getString(R.string.edit_mode_icon_pack_system);
        IconPackInfo pack = IconPackRepository.getInstance(context).installedPack(value);
        return pack == null ? followLabel : pack.label;
    }

    /** The stored package for {@code key}, "" when unset. */
    @NonNull
    public static String current(@Nullable TermuxAppSharedPreferences prefs, @NonNull String key) {
        if (prefs == null) return "";
        String v = KEY_PINNED.equals(key) ? prefs.getAppLauncherPinnedIconPackPackage()
            : prefs.getAppLauncherIconPackPackage();
        return v == null ? "" : v;
    }

    /**
     * Stores {@code value} for {@code key} and has the launcher's artwork follow at once (the
     * icon cache drops the old pack's drawings and the dock redraws), without the activity's full
     * restyle: for a surface that is open over the launcher, which owes the restyle when it
     * closes. The parsed packs are kept, so a pack parsed beforehand ({@link #warm}) is not
     * parsed again on the main thread.
     */
    public static void applyLive(@NonNull Context context, @Nullable TermuxAppSharedPreferences prefs,
                                 @NonNull String key, @NonNull String value) {
        if (prefs == null) return;
        store(prefs, key, value);
        LauncherAppDataProvider.getInstance(context).invalidateIconArtwork(true);
    }

    /** Parses {@code pack} ahead of its first use. Slow: off the main thread. */
    public static void warm(@NonNull Context context, @NonNull String pack) {
        if (pack.isEmpty()) return;
        LauncherAppDataProvider.getInstance(context).warmIconPack(pack);
    }

    private static void store(@NonNull TermuxAppSharedPreferences prefs, @NonNull String key,
                              @NonNull String value) {
        if (KEY_PINNED.equals(key)) {
            prefs.setAppLauncherPinnedIconPackPackage(value);
        } else {
            prefs.setAppLauncherIconPackPackage(value);
        }
    }

    /**
     * Stores {@code value} for {@code key} and has the launcher pick the new artwork up: the
     * icon cache drops the old pack's drawings and the activity restyles (at once when it is in
     * front, else on its next resume).
     */
    public static void apply(@NonNull Context context, @Nullable TermuxAppSharedPreferences prefs,
                             @NonNull String key, @NonNull String value) {
        if (prefs == null) return;
        store(prefs, key, value);
        // Not invalidate(): that resets catalogue state only, and the artwork the launcher is
        // still holding is the previous pack's.
        LauncherAppDataProvider.getInstance(context).invalidateIconArtwork();
        TermuxActivity.requestTermuxActivityStylingOnNextResume(context, false);
    }
}
