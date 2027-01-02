package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.R;
import com.termux.app.page.UseAs;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class GettingAroundRowsTest {

    private static List<Integer> lines(UseAs useAs) {
        List<Integer> lines = new ArrayList<>();
        for (GettingAroundRows.Section section : GettingAroundRows.forLayout(useAs))
            for (GettingAroundRows.Row row : section.rows)
                for (int line : row.lines) lines.add(line);
        return lines;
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
            assertTrue(lines(useAs).contains(R.string.fl_around_palette_home));
        }
    }

    @Test
    public void terminalOnlySaysNothingAboutHome() {
        for (GettingAroundRows.Section section : GettingAroundRows.forLayout(UseAs.TERMINAL))
            assertFalse(section.name == R.string.fl_around_section_home);
        List<Integer> lines = lines(UseAs.TERMINAL);
        assertFalse(lines.contains(R.string.fl_around_palette_home));
        assertFalse(lines.contains(R.string.fl_around_panes_minimise_1));
        assertTrue(lines.contains(R.string.fl_around_palette_workspace));
    }
}
