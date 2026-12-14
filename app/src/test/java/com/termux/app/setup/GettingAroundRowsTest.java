package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.R;
import com.termux.app.wall.UseAs;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class GettingAroundRowsTest {

    private static List<String> clipNames(UseAs useAs) {
        List<String> names = new ArrayList<>();
        for (GettingAroundRows.Section section : GettingAroundRows.forLayout(useAs))
            for (GettingAroundRows.Row row : section.rows)
                for (GettingAroundRows.Clip clip : row.clips) names.add(clip.name);
        return names;
    }

    @Test
    public void homeLayoutsShowEverySectionInOrder() {
        for (UseAs useAs : new UseAs[] {UseAs.HOME, UseAs.TERMINAL_HOME}) {
            List<GettingAroundRows.Section> sections = GettingAroundRows.forLayout(useAs);
            assertEquals(4, sections.size());
            assertEquals(R.string.fl_around_section_basics, sections.get(0).name);
            assertEquals(R.string.fl_around_section_home, sections.get(1).name);
            assertEquals(R.string.fl_around_section_workspace, sections.get(2).name);
            assertEquals(R.string.fl_around_section_search, sections.get(3).name);
        }
    }

    @Test
    public void terminalOnlyHasNoHomeSectionAndNoHomePaletteClip() {
        List<GettingAroundRows.Section> sections = GettingAroundRows.forLayout(UseAs.TERMINAL);
        assertEquals(3, sections.size());
        for (GettingAroundRows.Section section : sections)
            assertFalse(section.name == R.string.fl_around_section_home);
        List<String> names = clipNames(UseAs.TERMINAL);
        assertFalse(names.contains("hold-edit"));
        assertFalse(names.contains("hold-float"));
        assertFalse(names.contains("palette-home"));
        assertTrue(names.contains("palette"));
    }

    @Test
    public void everyRecordedClipIsUsedOnceOnAHomeLayout() {
        List<String> names = clipNames(UseAs.HOME);
        String[] all = {"nav", "keyboard", "hold-edit", "hold-float", "places", "trmx-key",
            "overview", "pane-split-close", "pane-minimise", "pane-stack", "pane-move-resize",
            "palette", "palette-home"};
        assertEquals(all.length, names.size());
        for (String name : all) assertTrue(name, names.contains(name));
    }

    @Test
    public void everyClipHasLinesAndMultiClipRowsHavePillLabels() {
        for (GettingAroundRows.Section section : GettingAroundRows.forLayout(UseAs.HOME)) {
            for (GettingAroundRows.Row row : section.rows) {
                assertFalse(row.id, row.clips.isEmpty());
                for (GettingAroundRows.Clip clip : row.clips) {
                    assertTrue(clip.name, clip.lines.length > 0);
                    if (row.hasPills()) assertTrue(clip.name, clip.pill != 0);
                }
            }
        }
    }

    @Test
    public void paneManagementHasFourPillsAndPaletteTwoOnHome() {
        for (GettingAroundRows.Section section : GettingAroundRows.forLayout(UseAs.HOME))
            for (GettingAroundRows.Row row : section.rows) {
                if (row.id.equals("panes")) assertEquals(4, row.clips.size());
                if (row.id.equals("palette")) assertEquals(2, row.clips.size());
                if (row.id.equals("hold")) assertEquals(2, row.clips.size());
            }
    }
}
