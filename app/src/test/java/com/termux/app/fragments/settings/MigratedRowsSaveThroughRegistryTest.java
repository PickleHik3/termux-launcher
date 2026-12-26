package com.termux.app.fragments.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.preference.PreferenceDataStore;

import com.termux.shared.termux.settings.registry.InMemorySettingStore;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingRefresh;
import com.termux.shared.termux.settings.registry.SettingsApplier;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The rows of the migrated screens (Battery &amp; performance, Notifications) save through the
 * registry: each row's value lands in the preferences under the key it always used, as the type it
 * always had, and the refresh its declaration names runs.
 */
public class MigratedRowsSaveThroughRegistryTest {

    private final InMemorySettingStore preferences = new InMemorySettingStore();
    private final List<SettingRefresh> refreshed = new ArrayList<>();
    private final List<String> messages = new ArrayList<>();
    /** Live blur's switch: v1's default (off), nothing stored. */
    private final com.termux.app.settings.LiveBlurSettingAdapter.Memory liveBlur =
        new com.termux.app.settings.LiveBlurSettingAdapter.Memory(false);

    private final PreferenceDataStore untouched = new PreferenceDataStore() { };

    private RegistryPreferenceDataStore store() {
        SettingsRegistry registry = new SettingsRegistry(which -> preferences,
            SettingDeclarations.ALL, Collections.singletonList(
                new com.termux.app.settings.LiveBlurSettingAdapter(liveBlur)));
        SettingsApplier applier = new SettingsApplier(new SettingsApplier.Host() {
            @Override public boolean isLauncherResumed() { return true; }
            @Override public void run(SettingRefresh refresh) { refreshed.add(refresh); }
        });
        return new RegistryPreferenceDataStore(untouched, registry, applier,
            RegistryPreferenceDataStore.ROWS, messages::add);
    }

    @Test
    public void everyRowSavesUnderItsKeyAsItsTypeAndRunsItsDeclaredRefresh() {
        for (Map.Entry<String, String> row : RegistryPreferenceDataStore.ROWS.entrySet()) {
            String key = row.getKey();
            SettingDeclaration declaration = SettingsRegistryScreensTest.declarationOf(row.getValue());
            // Live blur answers through its adapter, which keeps the user's choice itself.
            if (key.equals("live_blur")) continue;
            refreshed.clear();
            RegistryPreferenceDataStore store = store();
            if (declaration.kind == SettingDeclaration.Kind.BOOLEAN) {
                boolean other = !Boolean.parseBoolean(declaration.defaultValue());
                store.putBoolean(key, other);
                assertEquals(key, other, preferences.getBoolean(key, !other));
                assertEquals(key, other, store.getBoolean(key, !other));
            } else {
                String other = declaration.choices.get(declaration.choices.size() - 1);
                if (other.equals(declaration.defaultValue())) other = declaration.choices.get(0);
                store.putString(key, other);
                assertEquals(key, other, preferences.getString(key));
                assertEquals(key, other, store.getString(key, "x"));
            }
            List<SettingRefresh> expected = declaration.refresh == SettingRefresh.LISTENER
                ? Collections.<SettingRefresh>emptyList()
                : Collections.singletonList(declaration.refresh);
            assertEquals(key, expected, refreshed);
            assertTrue(key, messages.isEmpty());
        }
    }

    @Test
    public void aRefusedChoiceWritesNothingAndSaysWhatIsAllowed() {
        RegistryPreferenceDataStore store = store();
        store.putString("idle_tear_rate", "constantly");
        assertEquals("rare", store.getString("idle_tear_rate", "x"));
        assertEquals(1, messages.size());
        assertTrue(messages.get(0), messages.get(0).contains("rare, sometimes, often"));
        assertTrue(refreshed.isEmpty());
        assertFalse(store.accepts("terminal_retro_effect", "plasma"));
        assertTrue(store.accepts("terminal_retro_effect", "crt"));
    }

    @Test
    public void theBatteryAndRiskyOnesAreNotOfferedToTheAssistant() {
        assertFalse(com.termux.app.settings.LiveBlurSettingAdapter.DECLARATION.mayOffer);
        assertFalse(SettingDeclarations.IDLE_ANIMATIONS.mayOffer);
        assertFalse(SettingDeclarations.TERMINAL_EFFECT_COMPOSITE.mayOffer);
        assertTrue(SettingDeclarations.ANIMATION_SPEED.mayOffer);
    }
}
