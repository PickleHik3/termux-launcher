package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** "Copy as terl.conf": one layout's lines, the buttons it uses first. */
public class DockLayoutExportTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = com.termux.app.controlbar.dock.DockLayout.UNITS / 10;

    private static Map<String, String> parseLines(String text) {
        Map<String, String> lines = new LinkedHashMap<>();
        for (String line : text.split("\n")) {
            int equals = line.indexOf(" = ");
            // A "default" line removes a row the layout lacks; reading the text back, it is no row.
            if (line.endsWith(" = default")) continue;
            lines.put(line.substring(0, equals), line.substring(equals + 3));
        }
        return lines;
    }

    @Test
    public void aLayoutIsItsLinesAsIdEqualsValue() {
        DockLayouts shipped = DockLayoutDefaults.shipped(false, false, false);
        String text = DockLayoutExport.lines(shipped, DockLayoutKind.TERMINAL);
        Map<String, String> lines = parseLines(text);
        assertFalse("no grid is written any more", lines.containsKey("bar.terminal.cells"));
        assertFalse("no row height is written any more", lines.containsKey("bar.terminal.row_height"));
        assertTrue(lines.containsKey("bar.terminal.row.1"));
        assertEquals("always, every page", lines.get("bar.terminal.row.1.show"));
        for (String id : lines.keySet()) assertTrue(id, id.startsWith("bar.terminal."));
    }

    @Test
    public void theButtonsALayoutUsesComeFirstAndOnlyThose() {
        DockButton gs = DockButton.of(DockAct.text("git status", true)).withName("gs");
        DockButton spare = DockButton.of(DockAct.text("ls", true)).withName("ls");
        DockLayouts base = DockLayoutDefaults.shipped(false, false, false).withButton(gs).withButton(spare);
        DockLayout terminal = base.of(DockLayoutKind.TERMINAL);
        List<DockRow> rows = new ArrayList<>(terminal.rows());
        rows.add(DockTestKit.row(DockRow.Show.ALWAYS, false, DockItem.button(gs, 0, C)));
        DockLayouts layouts = base.with(DockLayoutKind.TERMINAL, terminal.withRows(rows));

        String text = DockLayoutExport.lines(layouts, DockLayoutKind.TERMINAL);
        List<String> ids = new ArrayList<>(parseLines(text).keySet());
        assertEquals("bar.button.gs", ids.get(0));
        assertTrue(!ids.contains("bar.button.ls"));
        assertTrue(ids.indexOf("bar.button.gs") < ids.indexOf("bar.terminal.row.2"));
        assertTrue(DockLayoutExport.lines(layouts, DockLayoutKind.HOME).indexOf("bar.button") < 0);
    }

    @Test
    public void aLinkedLinuxAppsIsTheOneFollowLine() {
        DockLayouts own = DockLayoutDefaults.shipped(true, true, true);
        DockLayouts shipped = DockLayouts.linked(own.of(DockLayoutKind.HOME), own.of(DockLayoutKind.TERMINAL));
        assertEquals("bar.linux_apps = follow", DockLayoutExport.lines(shipped, DockLayoutKind.LINUX_APPS));
    }

    /** A Dock that follows the keyboard writes the line that takes a reader's steady away; a steady one writes steady. */
    @Test
    public void theKeyboardLineIsAlwaysWritten() {
        DockLayouts shipped = DockLayoutDefaults.shipped(false, false, false);
        assertTrue(DockLayoutExport.lines(shipped, DockLayoutKind.TERMINAL).contains("bar.terminal.keyboard = default"));
        DockLayouts steady = shipped.with(DockLayoutKind.TERMINAL, shipped.of(DockLayoutKind.TERMINAL).withSteady(true));
        String text = DockLayoutExport.lines(steady, DockLayoutKind.TERMINAL);
        assertEquals("steady", parseLines(text).get("bar.terminal.keyboard"));
        Map<String, String> all = new LinkedHashMap<>();
        for (DockLayoutKind kind : DockLayoutKind.values()) all.putAll(parseLines(DockLayoutExport.lines(steady, kind)));
        assertTrue(DockLayoutText.parse(all).layouts().of(DockLayoutKind.TERMINAL).steady());
    }

    /** A switched-off Reflection or Outline survives the paste: its off line is not undone by a default after it. */
    @Test
    public void theLookLinesSayOffOnlyWhenOffAndTakeAReadersOffAwayWhenOn() {
        DockLayouts shipped = DockLayoutDefaults.shipped(false, false, false);
        String on = DockLayoutExport.lines(shipped, DockLayoutKind.TERMINAL);
        assertTrue(on.contains("bar.terminal.reflection = default"));
        assertTrue(on.contains("bar.terminal.outline = default"));
        DockLayouts bare = shipped.with(DockLayoutKind.TERMINAL,
            shipped.of(DockLayoutKind.TERMINAL).withLook(PinnedLook.of(false, false)));
        String off = DockLayoutExport.lines(bare, DockLayoutKind.TERMINAL);
        assertFalse(off.contains("bar.terminal.reflection = default"));
        assertFalse(off.contains("bar.terminal.outline = default"));
        Map<String, String> all = new LinkedHashMap<>();
        for (DockLayoutKind kind : DockLayoutKind.values()) all.putAll(parseLines(DockLayoutExport.lines(bare, kind)));
        assertEquals(PinnedLook.of(false, false), DockLayoutText.parse(all).layouts().of(DockLayoutKind.TERMINAL).look());
    }

    @Test
    public void whatIsExportedReadsBackAsTheSameLayout() {
        DockLayouts layouts = DockLayoutDefaults.shipped(true, true, true);
        Map<String, String> all = new LinkedHashMap<>();
        for (DockLayoutKind kind : DockLayoutKind.values()) all.putAll(parseLines(DockLayoutExport.lines(layouts, kind)));
        assertEquals(layouts, DockLayoutText.parse(all).layouts());
    }
}
