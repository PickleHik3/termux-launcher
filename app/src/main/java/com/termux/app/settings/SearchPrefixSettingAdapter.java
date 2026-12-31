package com.termux.app.settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.registry.SettingAdapter;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingRefresh;
import com.termux.shared.termux.settings.registry.SettingStore;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import java.util.Collections;
import java.util.List;

/**
 * The character that starts app search in the terminal ({@code drawer.search_prefix}) as a text
 * setting. It keeps v1's key and its reading ({@link
 * TermuxAppSharedPreferences#normalizeAppLauncherInputChar}: a blank value is the default {@code %}),
 * so the Trmx row, terl.conf and launcherctl all save what the old row saved.
 */
public final class SearchPrefixSettingAdapter implements SettingAdapter {

    public static final String ID = "drawer.search_prefix";
    /** The app-preferences key the prefix is kept under. */
    public static final String KEY = TERMUX_APP.KEY_APP_LAUNCHER_INPUT_CHAR;

    @NonNull
    public static final SettingDeclaration DECLARATION = SettingDeclaration.text(ID,
        TERMUX_APP.DEFAULT_APP_LAUNCHER_INPUT_CHAR, SettingRefresh.LISTENER).described(
        "App search prefix", "Type this character in the terminal to start app search.")
        .shownAs("any characters; the first one starts the search", "%")
        .saidAs("change the character that starts app search", "app search starts with the wrong key");

    @NonNull private final SettingStore mStore;

    public SearchPrefixSettingAdapter(@NonNull SettingStore store) {
        mStore = store;
    }

    @Nullable
    @Override
    public SettingDeclaration declaration(@NonNull String id) {
        return ID.equals(id) ? DECLARATION : null;
    }

    @NonNull
    @Override
    public List<SettingDeclaration> declarations() {
        return Collections.singletonList(DECLARATION);
    }

    @NonNull
    @Override
    public String get(@NonNull SettingDeclaration declaration) {
        return TermuxAppSharedPreferences.normalizeAppLauncherInputChar(mStore.getString(KEY));
    }

    @Override
    public boolean overrides(@NonNull SettingDeclaration declaration) {
        return !TERMUX_APP.DEFAULT_APP_LAUNCHER_INPUT_CHAR.equals(get(declaration));
    }

    @Nullable
    @Override
    public SettingsRegistry.Refusal check(@NonNull SettingDeclaration declaration,
                                          @NonNull String value) {
        return null;
    }

    @NonNull
    @Override
    public SettingsRegistry.Outcome set(@NonNull SettingDeclaration declaration,
                                        @NonNull String value) {
        String normal = TermuxAppSharedPreferences.normalizeAppLauncherInputChar(value);
        String old = get(declaration);
        if (!normal.equals(old)) mStore.putString(KEY, normal);
        return new SettingsRegistry.Change(declaration, old, normal);
    }
}
