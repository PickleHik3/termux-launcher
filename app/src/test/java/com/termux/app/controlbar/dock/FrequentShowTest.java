package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.FrequentShow;
import com.termux.app.controlbar.dock.model.PinnedLook;

import org.junit.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Which apps a layout's Frequent apps item shows: the usual of each Dock, and how a choice is kept. */
public class FrequentShowTest {

    private static DockLayout layout() {
        return DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(DockBlock.FREQUENT_APPS, 0, DockLayout.UNITS)))));
    }

    @Test
    public void aChoiceIsKeptPerLayoutAndAcrossOtherEdits() {
        DockLayouts layouts = DockLayouts.linked(layout().withFrequent(FrequentShow.LINUX),
            layout().withFrequent(FrequentShow.ALL).withLook(PinnedLook.of(false, true)).withSteady(true).atRest());
        Map<String, String> lines = DockLayoutText.format(layouts);
        assertEquals("linux", lines.get("bar.home.frequent"));
        assertEquals("all", lines.get("bar.terminal.frequent"));
        DockLayoutText.Result back = DockLayoutText.parse(lines, null, DockNames.INSTANCE);
        assertTrue(back.problems().toString(), back.ok());
        assertEquals(FrequentShow.LINUX, back.layouts().of(DockLayoutKind.HOME).frequent());
        assertEquals(FrequentShow.ALL, back.layouts().of(DockLayoutKind.TERMINAL).frequent());
    }

    @Test
    public void homeUsuallyShowsEveryAppAndTheOthersLinuxOnes() {
        assertEquals(FrequentShow.ALL, FrequentShow.of(null, DockLayoutKind.HOME));
        assertEquals(FrequentShow.LINUX, FrequentShow.of(null, DockLayoutKind.TERMINAL));
        assertEquals(FrequentShow.LINUX, FrequentShow.of(null, DockLayoutKind.LINUX_APPS));
        // Going back to the usual writes nothing, so a layout linked or shipped later follows its own.
        DockLayouts chosen = DockEdit.setFrequentShow(DockLayouts.linked(layout(), layout()), DockLayoutKind.HOME,
            FrequentShow.LINUX).layouts();
        assertEquals(FrequentShow.LINUX, chosen.of(DockLayoutKind.HOME).frequent());
        DockLayouts usual = DockEdit.setFrequentShow(chosen, DockLayoutKind.HOME, FrequentShow.ALL).layouts();
        assertNull(usual.of(DockLayoutKind.HOME).frequent());
        assertNull(DockLayoutText.format(usual).get("bar.home.frequent"));
    }

    @Test
    public void anUnknownWordIsAProblem() {
        Map<String, String> lines = new LinkedHashMap<>(DockLayoutText.format(DockLayouts.linked(layout(), layout())));
        lines.put("bar.home.frequent", "recent");
        assertFalse(DockLayoutText.parse(lines, null, DockNames.INSTANCE).ok());
    }
}
