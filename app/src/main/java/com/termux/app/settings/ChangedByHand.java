package com.termux.app.settings;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.notifications.LauncherNotificationAccess;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * What the user changing a setting does beyond saving it, the same at every door: the glass switches
 * make room for each other ({@link EffectsPreset#along}), and Notification dots says that Android
 * has not given access yet. A row that needs more than its save gets it here, never in its own page.
 */
final class ChangedByHand implements SettingsRegistry.ByHand {

    /** In the order of their page. */
    private static final List<String> GLASS_SWITCHES = Arrays.asList(
        SettingDeclarations.REDUCE_IDLE.id, SettingDeclarations.GLASS_REFRACTION.id, LiveBlurSettingAdapter.ID);

    /** The effects over the preferences as they are now; null when they cannot be read. */
    @NonNull private final Supplier<EffectsPreset> mEffects;
    @NonNull private final BooleanSupplier mNotificationAccess;

    ChangedByHand(@NonNull Supplier<EffectsPreset> effects, @NonNull BooleanSupplier notificationAccess) {
        mEffects = effects;
        mNotificationAccess = notificationAccess;
    }

    /** This phone and the app's preferences; nothing is read until a setting changes. */
    @NonNull
    static ChangedByHand forDevice(@NonNull Context context) {
        return new ChangedByHand(() -> {
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(context, false);
            return preferences == null ? null : EffectsPreset.of(context, preferences);
        }, () -> LauncherNotificationAccess.isEnabled(context));
    }

    @Nullable
    @Override
    public Map<String, String> along(@NonNull SettingDeclaration declaration, @NonNull String value) {
        EffectsPreset effects = effectsFor(declaration);
        return effects == null ? null : effects.along(declaration.id, Boolean.parseBoolean(value));
    }

    @Override
    public void saving(@NonNull SettingDeclaration declaration, @NonNull String value) {
        EffectsPreset effects = effectsFor(declaration);
        if (effects != null) effects.unmarkFor(declaration.id, Boolean.parseBoolean(value));
    }

    @NonNull
    @Override
    public String shown(@NonNull SettingDeclaration declaration, @NonNull String held) {
        EffectsPreset effects = effectsFor(declaration);
        if (effects == null) return held;
        if (declaration.id.equals(SettingDeclarations.GLASS_REFRACTION.id)) return String.valueOf(effects.isRefractionOn());
        return declaration.id.equals(LiveBlurSettingAdapter.ID) ? String.valueOf(effects.isLiveBlurOn()) : held;
    }

    @NonNull
    @Override
    public List<String> shownWith(@NonNull SettingDeclaration declaration) {
        if (!GLASS_SWITCHES.contains(declaration.id)) return Collections.emptyList();
        List<String> others = new ArrayList<>(GLASS_SWITCHES);
        others.remove(declaration.id);
        return others;
    }

    @Nullable
    @Override
    public String missing(@NonNull SettingDeclaration declaration, @NonNull String value) {
        if (!declaration.id.equals(SettingDeclarations.NOTIFICATION_DOTS.id) || !Boolean.parseBoolean(value)
            || mNotificationAccess.getAsBoolean()) return null;
        return "No dots show yet: Android has not given the launcher notification access. "
            + "The user can allow it in Android's settings, under notification access.";
    }

    @Nullable
    private EffectsPreset effectsFor(@NonNull SettingDeclaration declaration) {
        return GLASS_SWITCHES.contains(declaration.id) ? mEffects.get() : null;
    }
}
