package com.termux.app.fragments.settings.trmx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.settings.UseAsAdapter;
import com.termux.shared.termux.settings.registry.InMemorySettingStore;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingsFile;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The Changed filter lists exactly the settings off their default; Reset and Copy as config. */
public class TrmxChangedTest {

    private final InMemorySettingStore store = new InMemorySettingStore();
    private final SettingsRegistry registry = TrmxSettingsTreeTest.registry(store);

    private List<String> changedIds() {
        List<String> ids = new ArrayList<>();
        for (TrmxChanged.Setting setting : TrmxChanged.changed(registry, id -> true)) {
            ids.add(setting.declaration.id);
        }
        return ids;
    }

    @Test
    public void aFreshInstallHasNothingChanged() {
        assertEquals(new ArrayList<>(), changedIds());
    }

    @Test
    public void listsExactlyTheSettingsOffTheirDefaultInTreeOrder() {
        registry.set(SettingDeclarations.TERMINAL_BELL.id, "beep");
        registry.set(UseAsAdapter.ID, "terminal");
        registry.set(SettingDeclarations.KEYBOARD_HAPTICS.id, "false");
        // Set to what it already is: not a change.
        registry.set(SettingDeclarations.TERMINAL_SCROLLBACK.id, "2000");
        // Off its default, but not a row of Trmx's Settings (it retires with the status bar).
        registry.set(SettingDeclarations.STATUS_BATTERY.id, "true");
        assertEquals(Arrays.asList(SettingDeclarations.TERMINAL_BELL.id,
            SettingDeclarations.KEYBOARD_HAPTICS.id, UseAsAdapter.ID), changedIds());
        TrmxChanged.Setting bell = TrmxChanged.changed(registry, id -> true).get(0);
        assertEquals("beep", bell.value);
    }

    /** A setting whose row is on an older page of its group (the AI page, on the Assistant's) is listed like any other. */
    @Test
    public void aSettingWhoseRowIsOnAnOlderPageIsListed() {
        registry.set(SettingDeclarations.HOME_AI_PAGE.id, "true");
        assertEquals(Arrays.asList(SettingDeclarations.HOME_AI_PAGE.id), changedIds());
        TrmxSettingsTree.Item item = TrmxSettingsTree.setting(SettingDeclarations.HOME_AI_PAGE.id);
        assertEquals("terl_ai_page", TrmxSettingsTree.rowKey(item));
    }

    /** Effects only names where its switches stand: they are what changed. */
    @Test
    public void theEffectsPresetIsNeverListedItself() {
        registry.set(com.termux.app.settings.EffectsPresetAdapter.ID, "low_memory");
        assertEquals("low_memory", registry.get(com.termux.app.settings.EffectsPresetAdapter.ID));
        assertEquals(new ArrayList<>(), changedIds());
    }

    @Test
    public void aRowThisPhoneDoesNotShowIsLeftOut() {
        registry.set(SettingDeclarations.TERMINAL_CORE.id, "libghostty");
        assertEquals(Arrays.asList(SettingDeclarations.TERMINAL_CORE.id), changedIds());
        assertTrue(TrmxChanged.changed(registry,
            id -> !id.equals(SettingDeclarations.TERMINAL_CORE.id)).isEmpty());
    }

    @Test
    public void resetPutsTheDefaultBackAndDropsItFromTheList() {
        registry.set(SettingDeclarations.TERMINAL_SCROLLBACK.id, "9000");
        registry.set(UseAsAdapter.ID, "terminal");
        assertTrue(TrmxChanged.isChanged(registry, SettingDeclarations.TERMINAL_SCROLLBACK.id));
        SettingsRegistry.Change change = TrmxChanged.reset(registry,
            SettingDeclarations.TERMINAL_SCROLLBACK.id).change();
        assertEquals("9000", change.oldValue);
        assertEquals("2000", change.newValue);
        assertNull(TrmxChanged.reset(registry, UseAsAdapter.ID).refusal());
        assertEquals("home", registry.get(UseAsAdapter.ID));
        assertFalse(TrmxChanged.isChanged(registry, SettingDeclarations.TERMINAL_SCROLLBACK.id));
        assertEquals(new ArrayList<>(), changedIds());
    }

    @Test
    public void copyAsConfigIsTheRowsIdEqualsValueLine() {
        registry.set(SettingDeclarations.TERMINAL_BELL.id, "ignore");
        assertEquals("terminal.bell = ignore", SettingsFile.line(registry, SettingDeclarations.TERMINAL_BELL.id));
        assertEquals("cutout.inset = 4", SettingsFile.line(registry, SettingDeclarations.CUTOUT_INSET.id));
        assertEquals("home.use_as = home", SettingsFile.line(registry, UseAsAdapter.ID));
        // Every row's line is one terl.conf applies again.
        for (String id : TrmxSettingsTree.settingIds()) {
            String line = SettingsFile.line(registry, id);
            if (line == null) continue;
            assertTrue(line, line.startsWith(id + " = "));
            assertTrue(line + ": " + SettingsFile.check(line, registry).errors,
                SettingsFile.check(line, registry).errors.isEmpty());
        }
    }
}
