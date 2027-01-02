package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.PinnedLook;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

/** The Pinned apps item's Reflection and Background switches: what draws, and how a layout stores them. */
public class PinnedLookTest {

    private static final int C = DockLayout.UNITS / 10;

    private static DockLayout layout() {
        return DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("a")), 0, C)))));
    }

    @Test
    public void bothAreOnByDefault() {
        assertTrue(PinnedLook.DEFAULT.reflection());
        assertTrue(PinnedLook.DEFAULT.outline());
        assertSame(PinnedLook.DEFAULT, PinnedLook.of(true, true));
        assertSame(PinnedLook.DEFAULT, layout().look());
    }

    @Test
    public void reflectionNeedsTheSwitchAndTheSystem() {
        assertTrue(PinnedLook.DEFAULT.drawsReflection(true));
        assertFalse(PinnedLook.DEFAULT.drawsReflection(false));
        assertFalse(PinnedLook.DEFAULT.withReflection(false).drawsReflection(true));
    }

    @Test
    public void theSwitchesAreIndependent() {
        PinnedLook bare = PinnedLook.DEFAULT.withOutline(false);
        assertFalse(bare.outline());
        assertTrue(bare.reflection());
        assertTrue(bare.withOutline(true).equals(PinnedLook.DEFAULT));
    }

    @Test
    public void aLayoutKeepsItsLookAcrossOtherEdits() {
        DockLayout off = layout().withLook(PinnedLook.of(false, false));
        assertFalse(off.equals(layout()));
        assertEquals(PinnedLook.of(false, false), off.withSteady(true).look());
        assertEquals(PinnedLook.of(false, false), off.withRows(off.rows()).look());
        assertEquals(PinnedLook.of(false, false), off.withSteady(true).atRest().look());
    }

    @Test
    public void offIsWrittenAndReadBackPerLayout() {
        DockLayouts layouts = DockLayouts.linked(layout().withLook(PinnedLook.of(false, true)),
            layout().withLook(PinnedLook.of(true, false)));
        Map<String, String> lines = DockLayoutText.format(layouts);
        assertEquals("off", lines.get("bar.home.reflection"));
        assertNull(lines.get("bar.home.outline"));
        assertEquals("off", lines.get("bar.terminal.outline"));
        assertNull(lines.get("bar.terminal.reflection"));
        DockLayoutText.Result back = DockLayoutText.parse(lines, null, DockNames.INSTANCE);
        assertTrue(back.problems().toString(), back.ok());
        assertEquals(PinnedLook.of(false, true), back.layouts().of(DockLayoutKind.HOME).look());
        assertEquals(PinnedLook.of(true, false), back.layouts().of(DockLayoutKind.TERMINAL).look());
    }

    @Test
    public void noLineMeansOnAndABadWordIsAProblem() {
        DockLayouts layouts = DockLayouts.linked(layout(), layout());
        Map<String, String> lines = new java.util.LinkedHashMap<>(DockLayoutText.format(layouts));
        assertNull(lines.get("bar.home.reflection"));
        assertEquals(PinnedLook.DEFAULT, DockLayoutText.parse(lines, null, DockNames.INSTANCE)
            .layouts().of(DockLayoutKind.HOME).look());
        lines.put("bar.home.outline", "sometimes");
        assertFalse(DockLayoutText.parse(lines, null, DockNames.INSTANCE).ok());
    }
}
