package com.termux.app.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.shared.termux.settings.registry.InMemorySettingStore;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Start in under Terl through the registry: Home or Workspace, over v1's key. */
public class StartInAdapterTest {

    private final List<String> writes = new ArrayList<>();
    private String stored = null;
    private boolean terl = true;
    private final StartInAdapter adapter = new StartInAdapter(new StartInAdapter.Store() {
        @Override public String read() { return stored; }
        @Override public boolean applies() { return terl; }
        @Override public void write(String value) {
            writes.add(value);
            stored = value;
        }
    });
    private final SettingsRegistry registry = new SettingsRegistry(
        which -> new InMemorySettingStore(), SettingDeclarations.ALL,
        Collections.singletonList(adapter));

    @Test
    public void readsHomeUntilSomethingIsStored() {
        assertEquals("home", registry.get(StartInAdapter.ID));
        assertEquals("home", registry.declaration(StartInAdapter.ID).defaultValue());
    }

    @Test
    public void aStoredDisplayOrAssistantReadsAsHomeAndIsNotRewritten() {
        stored = "display";
        assertEquals("home", registry.get(StartInAdapter.ID));
        stored = "assistant";
        assertEquals("home", registry.get(StartInAdapter.ID));
        assertTrue(writes.isEmpty());
        assertEquals("assistant", stored);
    }

    @Test
    public void savesWorkspaceThroughItsStore() {
        SettingsRegistry.Change change = registry.set(StartInAdapter.ID, "Workspace").change();
        assertNotNull(change);
        assertEquals("home", change.oldValue);
        assertEquals("workspace", change.newValue);
        assertEquals(Collections.singletonList("workspace"), writes);
        assertEquals("workspace", registry.get(StartInAdapter.ID));
    }

    @Test
    public void defaultPutsHomeBack() {
        stored = "workspace";
        assertNull(registry.set(StartInAdapter.ID, SettingsRegistry.DEFAULT).refusal());
        assertEquals("home", registry.get(StartInAdapter.ID));
    }

    @Test
    public void aChoiceEqualToTheShownValueIsStillWritten() {
        assertNull(registry.set(StartInAdapter.ID, "home").refusal());
        assertEquals(Collections.singletonList("home"), writes);
    }

    @Test
    public void refusesAWriteWhileTerlIsOff() {
        terl = false;
        SettingsRegistry.Refusal refusal = registry.set(StartInAdapter.ID, "workspace").refusal();
        assertNotNull(refusal);
        assertEquals("home.start_in applies with the Terl desktop on", refusal.reason);
        assertTrue(writes.isEmpty());
        terl = true;
        assertNull(registry.set(StartInAdapter.ID, "workspace").refusal());
        assertEquals(Collections.singletonList("workspace"), writes);
    }

    @Test
    public void refusesAnythingElseAndWritesNothing() {
        SettingsRegistry.Refusal refusal = registry.set(StartInAdapter.ID, "display").refusal();
        assertNotNull(refusal);
        assertEquals("home.start_in is one of home, workspace", refusal.reason);
        assertTrue(writes.isEmpty());
    }
}
