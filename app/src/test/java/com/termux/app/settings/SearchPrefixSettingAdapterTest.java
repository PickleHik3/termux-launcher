package com.termux.app.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.shared.termux.settings.registry.InMemorySettingStore;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.junit.Test;

import java.util.Collections;

/**
 * Workspace › Search: the app search prefix and Open the only match, as registry settings that keep
 * v1's keys and v1's reading (a blank prefix is the default {@code %}).
 */
public class SearchPrefixSettingAdapterTest {

    private final InMemorySettingStore store = new InMemorySettingStore();
    private final SettingsRegistry registry = new SettingsRegistry(which -> store,
        SettingDeclarations.ALL, Collections.singletonList(new SearchPrefixSettingAdapter(store)));

    @Test
    public void thePrefixIsAPercentSignUntilChanged() {
        assertEquals("%", registry.get(SearchPrefixSettingAdapter.ID));
        SettingDeclaration declaration = registry.declaration(SearchPrefixSettingAdapter.ID);
        assertNotNull(declaration);
        assertEquals(SettingDeclaration.Kind.TEXT, declaration.kind);
        assertEquals("App search prefix", declaration.title);
        assertEquals("%", declaration.defaultValue());
    }

    @Test
    public void aNewPrefixIsKeptUnderV1sKey() {
        SettingsRegistry.Change change = registry.set(SearchPrefixSettingAdapter.ID, ";").change();
        assertNotNull(change);
        assertEquals("%", change.oldValue);
        assertEquals(";", change.newValue);
        assertEquals(";", store.getString("app_launcher_input_char"));
        assertEquals(";", registry.get(SearchPrefixSettingAdapter.ID));
    }

    @Test
    public void aBlankPrefixIsTheDefaultAsItIsInV1() {
        registry.set(SearchPrefixSettingAdapter.ID, ";");
        assertEquals("%", registry.set(SearchPrefixSettingAdapter.ID, "").change().newValue);
        assertEquals("%", registry.get(SearchPrefixSettingAdapter.ID));
        registry.set(SearchPrefixSettingAdapter.ID, ";");
        assertEquals("%", registry.set(SearchPrefixSettingAdapter.ID, "   ").change().newValue);
        assertEquals("%", store.getString("app_launcher_input_char"));
    }

    @Test
    public void defaultPutsThePercentSignBack() {
        registry.set(SearchPrefixSettingAdapter.ID, ";");
        assertEquals("%", registry.set(SearchPrefixSettingAdapter.ID, "default").change().newValue);
        assertNull(registry.check(SearchPrefixSettingAdapter.ID, "default"));
    }

    @Test
    public void theSwitchIsOnUntilTurnedOffAndLeavesThePrefixAlone() {
        SettingDeclaration declaration = SettingDeclarations.SEARCH_PREFIX_ENABLED;
        assertEquals("drawer.search_prefix_enabled", declaration.id);
        assertEquals("app_launcher_input_char_enabled", declaration.key);
        assertEquals("true", registry.get(declaration.id));
        assertEquals("Search apps from the terminal", declaration.title);
        assertEquals("Type the prefix in the terminal to search your apps.", declaration.summary);
        registry.set(SearchPrefixSettingAdapter.ID, ";");
        assertNotNull(registry.set(declaration.id, "false").change());
        assertFalse(store.getBoolean("app_launcher_input_char_enabled", true));
        assertEquals("false", registry.get(declaration.id));
        assertEquals(";", registry.get(SearchPrefixSettingAdapter.ID));
        assertNotNull(registry.set(declaration.id, "true").change());
        assertEquals("true", registry.get(declaration.id));
    }

    @Test
    public void openTheOnlyMatchIsOffUntilSwitchedOnAndKeepsV1sKey() {
        assertEquals("false", registry.get(SettingDeclarations.OPEN_ONLY_MATCH.id));
        assertEquals("app_launcher_drawer_open_only_match", SettingDeclarations.OPEN_ONLY_MATCH.key);
        assertNotNull(registry.set(SettingDeclarations.OPEN_ONLY_MATCH.id, "true").change());
        assertTrue(store.getBoolean("app_launcher_drawer_open_only_match", false));
        assertEquals("Open the only match", SettingDeclarations.OPEN_ONLY_MATCH.title);
        assertFalse(SettingDeclarations.OPEN_ONLY_MATCH.summary.isEmpty());
    }
}
