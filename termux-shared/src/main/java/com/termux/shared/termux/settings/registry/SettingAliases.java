package com.termux.shared.termux.settings.registry;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.Collections;
import java.util.List;

/**
 * Ids that kept working after the setting they named was folded into another, so scripts and an
 * old terl.conf still apply: {@code bar.reading} reads and writes {@code bar.status_place} (off is
 * Hidden, on goes back to the last place shown, #492). The registry consults these before its own
 * declarations; they list nothing of their own ({@code bar.reading} lists through its declaration).
 */
final class SettingAliases implements SettingAdapter {

    @NonNull private final SettingStore.Stores mStores;

    SettingAliases(@NonNull SettingStore.Stores stores) {
        mStores = stores;
    }

    @Nullable
    @Override
    public SettingDeclaration declaration(@NonNull String id) {
        if (SettingDeclarations.BAR_READING.id.equals(id)) return SettingDeclarations.BAR_READING;
        return null;
    }

    @NonNull
    @Override
    public List<SettingDeclaration> declarations() {
        return Collections.emptyList();
    }

    @NonNull
    @Override
    public String get(@NonNull SettingDeclaration declaration) {
        return String.valueOf(!TERMUX_APP.TERL_BAR_STATUS_HIDDEN.equals(place()));
    }

    @Nullable
    @Override
    public SettingsRegistry.Refusal check(@NonNull SettingDeclaration declaration, @NonNull String value) {
        return declaration.parseChoice(value) == null ? outside(declaration) : null;
    }

    @NonNull
    @Override
    public SettingsRegistry.Outcome set(@NonNull SettingDeclaration declaration, @NonNull String value) {
        String on = declaration.parseChoice(value);
        if (on == null) return outside(declaration);
        String old = get(declaration);
        if (!old.equals(on)) {
            SettingStore store = mStores.store(declaration.store);
            String place = place();
            if (Boolean.parseBoolean(on)) {
                String last = store.getString(TERMUX_APP.KEY_TERL_BAR_STATUS_LAST);
                store.putString(TERMUX_APP.KEY_TERL_BAR_STATUS_PLACE,
                    TERMUX_APP.TERL_BAR_STATUS_TOP.equals(last) ? TERMUX_APP.TERL_BAR_STATUS_TOP
                        : TERMUX_APP.TERL_BAR_STATUS_DOCK);
            } else {
                store.putString(TERMUX_APP.KEY_TERL_BAR_STATUS_LAST, place);
                store.putString(TERMUX_APP.KEY_TERL_BAR_STATUS_PLACE, TERMUX_APP.TERL_BAR_STATUS_HIDDEN);
            }
            // The old switch's own key follows, for anything still reading it.
            store.putBoolean(TERMUX_APP.KEY_TERL_BAR_READING, Boolean.parseBoolean(on));
        }
        return new SettingsRegistry.Change(declaration, old, get(declaration));
    }

    /**
     * Where status stands, as {@code TermuxAppSharedPreferences.getTerlBarStatusPlace} reads it: the
     * stored place, or for an install that never chose one what its Reading switch said.
     */
    @NonNull
    private String place() {
        SettingStore store = mStores.store(SettingDeclaration.Store.APP_PREFERENCES);
        String stored = store.getString(TERMUX_APP.KEY_TERL_BAR_STATUS_PLACE);
        if (stored == null) {
            return store.getBoolean(TERMUX_APP.KEY_TERL_BAR_READING, TERMUX_APP.DEFAULT_VALUE_TERL_BAR_READING)
                ? TERMUX_APP.TERL_BAR_STATUS_DOCK : TERMUX_APP.TERL_BAR_STATUS_HIDDEN;
        }
        String place = stored.trim().toLowerCase(java.util.Locale.ROOT);
        return TERMUX_APP.TERL_BAR_STATUS_TOP.equals(place) || TERMUX_APP.TERL_BAR_STATUS_HIDDEN.equals(place)
            ? place : TERMUX_APP.TERL_BAR_STATUS_DOCK;
    }

    @NonNull
    private static SettingsRegistry.Refusal outside(@NonNull SettingDeclaration declaration) {
        String allowed = declaration.allowed();
        return new SettingsRegistry.Refusal(declaration.id + " is one of " + allowed, allowed);
    }
}
