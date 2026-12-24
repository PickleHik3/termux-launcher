package com.termux.app.terminal.io;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.page.PageKind;
import com.termux.app.terminal.io.ExtraKeyEligibility.Band;
import com.termux.launcherctl.LauncherToolRegistry;
import com.termux.shared.termux.extrakeys.ExtraKeysConstants;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/** Which keys can act on which place, and the promise that no tool we ship goes unclassified. */
public class ExtraKeyEligibilityTest {

    @Test
    public void thePickerListsNoRetiredId() {
        for (List<LauncherToolRegistry.ToolMetadata> group
            : LauncherToolRegistry.getInstance().getUiToolsByCategory().values()) {
            for (LauncherToolRegistry.ToolMetadata tool : group)
                assertFalse(tool.name + " is retired",
                    com.termux.shared.termux.tools.ToolAliases.isRetired(tool.name));
        }
    }

    // ----------------------------------------------------------------------------- the table

    @Test
    public void everyBandWorksWhereTheTableSaysItDoes() {
        assertBand(Band.TERMINAL_INPUT, false, true, true);
        assertBand(Band.TERMINAL_TOOL, false, true, true);
        assertBand(Band.MULTIPLEX, false, true, false);
        assertBand(Band.SESSION_OVERLAY, true, true, false);
        assertBand(Band.LAUNCHER, true, true, true);
    }

    // ------------------------------------------------------------------------- the place switches

    // ------------------------------------------------------------------------ the coverage gate

    /**
     * Every tool the registry declares must be in the table. A new {@code TOOL_*} that nobody
     * classified would silently fall through to "usable everywhere", which is the one answer that
     * is never wrong but is often useless — so it has to be a deliberate choice, made here.
     */
    @Test
    public void everyDeclaredToolIsClassified() throws Exception {
        List<String> unclassified = new ArrayList<>();
        int declared = 0;
        for (Field field : LauncherToolRegistry.class.getDeclaredFields()) {
            if (!field.getName().startsWith("TOOL_")) continue;
            if (field.getType() != String.class) continue;
            if (!Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true);
            String tool = (String) field.get(null);
            declared++;
            if (!ExtraKeyEligibility.classifies(tool))
                unclassified.add(field.getName() + " (\"" + tool + "\")");
        }
        assertTrue("LauncherToolRegistry declares no TOOL_* constants — the gate is not looking"
            + " at the right class", declared > 50);
        assertEquals("every TOOL_* must be given a band in ExtraKeyEligibility",
            "[]", unclassified.toString());
    }

    // -------------------------------------------------------------------------------- helpers

    private static String key(String toolName) {
        return TermuxTerminalExtraKeys.LAUNCHER_TOOL_KEY_PREFIX + toolName;
    }

    private static void assertBand(Band band, boolean widgets, boolean terminal, boolean display) {
        assertEquals(band + " on WIDGETS", widgets, band.worksOn(PageKind.HOME));
        assertEquals(band + " on TERMINAL", terminal, band.worksOn(PageKind.TERMINAL));
        assertEquals(band + " on DISPLAY", display, band.worksOn(PageKind.DISPLAY));
    }

    /** A sample of every shape of key value the row can carry. */
    private static List<String> everyKeyValue() throws Exception {
        List<String> values = new ArrayList<>(ExtraKeysConstants.PRIMARY_KEY_CODES_FOR_STRINGS
            .keySet());
        values.add("CTRL");
        values.add("ALT");
        values.add("SHIFT");
        values.add("FN");
        values.add("KEYBOARD");
        values.add("DRAWER");
        values.add("PASTE");
        values.add("SCROLL");
        values.add("~");
        for (Field field : LauncherToolRegistry.class.getDeclaredFields()) {
            if (!field.getName().startsWith("TOOL_") || field.getType() != String.class) continue;
            if (!Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true);
            values.add(key((String) field.get(null)));
        }
        return values;
    }
}
