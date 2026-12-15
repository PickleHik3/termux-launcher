package com.termux.shared.termux.settings.registry;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.Collections;
import java.util.List;

/**
 * Ids that kept working after the setting they named was folded into another, so scripts and an
 * old terl.conf still apply: {@code bar.reading} reads and writes {@code bar.status_place} (off is
 * Hidden, on goes back to the last place shown, #492), and {@code bar.margin} is the one Margin,
 * {@code windows.gap} (#499). The registry consults these before its own declarations; they list
 * nothing of their own ({@code bar.reading} lists through its declaration, {@code bar.margin} not
 * at all).
 */
final class SettingAliases implements SettingAdapter {

    @NonNull private final SettingStore.Stores mStores;
    @NonNull private final SettingsRegistry mRegistry;

    SettingAliases(@NonNull SettingStore.Stores stores, @NonNull SettingsRegistry registry) {
        mStores = stores;
        mRegistry = registry;
    }

    @Nullable
    @Override
    public SettingDeclaration declaration(@NonNull String id) {
        if (SettingDeclarations.BAR_READING.id.equals(id)) return SettingDeclarations.BAR_READING;
        if (SettingDeclarations.BAR_MARGIN.id.equals(id)) return SettingDeclarations.BAR_MARGIN;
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
        if (declaration == SettingDeclarations.BAR_MARGIN) {
            String gap = mRegistry.get(SettingDeclarations.WINDOWS_GAP.id);
            return gap == null ? declaration.defaultValue() : gap;
        }
        return String.valueOf(!TERMUX_APP.TRMX_BAR_STATUS_HIDDEN.equals(place()));
    }

    @Nullable
    @Override
    public SettingsRegistry.Refusal check(@NonNull SettingDeclaration declaration, @NonNull String value) {
        if (declaration == SettingDeclarations.BAR_MARGIN)
            return mRegistry.check(SettingDeclarations.WINDOWS_GAP.id, value);
        return declaration.parseChoice(value) == null ? outside(declaration) : null;
    }

    @NonNull
    @Override
    public SettingsRegistry.Outcome set(@NonNull SettingDeclaration declaration, @NonNull String value) {
        if (declaration == SettingDeclarations.BAR_MARGIN) {
            SettingsRegistry.Outcome outcome = mRegistry.set(SettingDeclarations.WINDOWS_GAP.id, value);
            SettingsRegistry.Change change = outcome.change();
            return change == null ? outcome
                : new SettingsRegistry.Change(declaration, change.oldValue, change.newValue);
        }
        String on = declaration.parseChoice(value);
        if (on == null) return outside(declaration);
        String old = get(declaration);
        if (!old.equals(on)) {
            SettingStore store = mStores.store(declaration.store);
            String place = place();
            if (Boolean.parseBoolean(on)) {
                String last = store.getString(TERMUX_APP.KEY_TRMX_BAR_STATUS_LAST);
                store.putString(TERMUX_APP.KEY_TRMX_BAR_STATUS_PLACE,
                    TERMUX_APP.TRMX_BAR_STATUS_DOCK.equals(last) ? TERMUX_APP.TRMX_BAR_STATUS_DOCK
                        : TERMUX_APP.TRMX_BAR_STATUS_TOP);
            } else {
                store.putString(TERMUX_APP.KEY_TRMX_BAR_STATUS_LAST, place);
                store.putString(TERMUX_APP.KEY_TRMX_BAR_STATUS_PLACE, TERMUX_APP.TRMX_BAR_STATUS_HIDDEN);
            }
            // The old switch's own key follows, for anything still reading it.
            store.putBoolean(TERMUX_APP.KEY_TRMX_BAR_READING, Boolean.parseBoolean(on));
        }
        return new SettingsRegistry.Change(declaration, old, get(declaration));
    }

    /**
     * Where status stands, as {@code TermuxAppSharedPreferences.getTrmxBarStatusPlace} reads it: the
     * stored place, or for an install that never chose one what its Reading switch said.
     */
    @NonNull
    private String place() {
        SettingStore store = mStores.store(SettingDeclaration.Store.APP_PREFERENCES);
        String stored = store.getString(TERMUX_APP.KEY_TRMX_BAR_STATUS_PLACE);
        if (stored == null) {
            return store.getBoolean(TERMUX_APP.KEY_TRMX_BAR_READING, TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_READING)
                ? TERMUX_APP.TRMX_BAR_STATUS_TOP : TERMUX_APP.TRMX_BAR_STATUS_HIDDEN;
        }
        String place = stored.trim().toLowerCase(java.util.Locale.ROOT);
        return TERMUX_APP.TRMX_BAR_STATUS_TOP.equals(place) || TERMUX_APP.TRMX_BAR_STATUS_HIDDEN.equals(place)
            ? place : TERMUX_APP.TRMX_BAR_STATUS_DOCK;
    }

    @NonNull
    private static SettingsRegistry.Refusal outside(@NonNull SettingDeclaration declaration) {
        String allowed = declaration.allowed();
        return new SettingsRegistry.Refusal(declaration.id + " is one of " + allowed, allowed);
    }
}
