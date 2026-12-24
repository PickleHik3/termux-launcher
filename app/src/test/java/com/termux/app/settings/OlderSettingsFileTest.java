package com.termux.app.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.shared.termux.settings.registry.SettingsFile;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * One id the launcher does not know refuses a whole settings file, so a setting that goes has to be
 * named in {@code SettingsFile.RETIRED}. {@code older-export-ids.txt} holds the ids the settings
 * reference of v2.0.0-pre.8 to pre.12 lists, but for {@code battery.low_memory_preset}, which was
 * never exported.
 */
public class OlderSettingsFileTest {

    @Test public void aFileWithEverySettingAnOlderExportCarriesStillApplies() throws Exception {
        List<String> ids;
        try (BufferedReader list = new BufferedReader(new InputStreamReader(
                getClass().getResourceAsStream("/settings/older-export-ids.txt"), StandardCharsets.UTF_8))) {
            // The Dock's rows are read together as a layout, and have tests of their own.
            ids = list.lines().filter(id -> !DockLayoutSettingsAdapter.claims(id)).collect(Collectors.toList());
        }
        assertTrue("the list was read", ids.size() > 100);
        // Every setting takes default, so a refusal is about the id and not its value.
        String file = ids.stream().map(id -> id + " = default").collect(Collectors.joining("\n"));
        assertEquals("add what went to SettingsFile.RETIRED", Collections.emptyList(),
            SettingsFile.check(file, SettingsReference.registry()).errors);
    }
}
