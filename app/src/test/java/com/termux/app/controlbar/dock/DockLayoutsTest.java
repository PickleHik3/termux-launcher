package com.termux.app.controlbar.dock;

import static com.termux.app.controlbar.dock.DockTestKit.always;
import static com.termux.app.controlbar.dock.DockTestKit.key;
import static com.termux.app.controlbar.dock.DockTestKit.layout;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;

import org.junit.Test;

/** Linked, split and joined again: the four layouts as the Dock asks for them. */
public class DockLayoutsTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = DockLayout.UNITS / 10;

    private final DockLayout mHome = layout(always(key("h", 0)));
    private final DockLayout mTerminal = layout(always(key("t", 0)));

    @Test
    public void aLinkedLinuxAppsAnswersTerminals() {
        DockLayouts layouts = DockLayouts.linked(mHome, mTerminal);
        assertTrue(layouts.isLinked());
        assertNull(layouts.ownLinuxApps());
        assertSame(mHome, layouts.of(DockLayoutKind.HOME));
        assertSame(mTerminal, layouts.of(DockLayoutKind.TERMINAL));
        assertSame(mTerminal, layouts.of(DockLayoutKind.LINUX_APPS));
    }

    @Test
    public void splittingGivesLinuxAppsACopyToChange() {
        DockLayouts split = DockLayouts.linked(mHome, mTerminal).split();
        assertFalse(split.isLinked());
        assertEquals(mTerminal, split.ownLinuxApps());
        DockLayout own = layout(always(key("l", 0)));
        DockLayouts changed = split.with(DockLayoutKind.LINUX_APPS, own);
        assertSame(own, changed.of(DockLayoutKind.LINUX_APPS));
        assertSame(mTerminal, changed.of(DockLayoutKind.TERMINAL));
        assertSame(split, split.split());
    }

    @Test
    public void linkingDropsLinuxAppsOwnArrangement() {
        DockLayout own = layout(always(key("l", 0)));
        DockLayouts split = DockLayouts.linked(mHome, mTerminal).with(DockLayoutKind.LINUX_APPS, own);
        assertFalse(split.isLinked());
        DockLayouts joined = split.link();
        assertTrue(joined.isLinked());
        assertSame(mTerminal, joined.of(DockLayoutKind.LINUX_APPS));
        assertEquals(DockLayouts.linked(mHome, mTerminal), joined);
        assertSame(joined, joined.link());
    }

    @Test
    public void changingTerminalChangesBothWhileLinked() {
        DockLayout changed = layout(always(key("x", 0)));
        DockLayouts layouts = DockLayouts.linked(mHome, mTerminal).with(DockLayoutKind.TERMINAL, changed);
        assertSame(changed, layouts.of(DockLayoutKind.LINUX_APPS));
        DockLayouts split = DockLayouts.linked(mHome, mTerminal).split().with(DockLayoutKind.TERMINAL, changed);
        assertSame(mTerminal, split.of(DockLayoutKind.LINUX_APPS));
    }

    @Test
    public void aLinkedAndASplitLinuxAppsAreNotEqualEvenWithTheSameRows() {
        DockLayouts linked = DockLayouts.linked(mHome, mTerminal);
        assertNotEquals(linked, linked.split());
        assertEquals(linked.hashCode(), DockLayouts.linked(mHome, mTerminal).hashCode());
    }

    /** Its Dock is its own: linking, splitting and the others' changes leave it. */
    @Test
    public void theAssistantsStandsApartFromTheOthers() {
        DockLayouts shipped = DockLayouts.linked(mHome, mTerminal);
        assertEquals(DockLayoutDefaults.assistant(), shipped.of(DockLayoutKind.ASSISTANT));
        DockLayout own = layout(always(key("a", 0)));
        DockLayouts layouts = shipped.with(DockLayoutKind.ASSISTANT, own);
        assertNotEquals(shipped, layouts);
        assertSame(mHome, layouts.of(DockLayoutKind.HOME));
        assertSame(own, layouts.split().of(DockLayoutKind.ASSISTANT));
        assertSame(own, layouts.split().link().of(DockLayoutKind.ASSISTANT));
        for (DockLayoutKind kind : new DockLayoutKind[] {DockLayoutKind.HOME, DockLayoutKind.TERMINAL, DockLayoutKind.LINUX_APPS}) {
            assertSame(kind.name(), own, layouts.with(kind, mHome).of(DockLayoutKind.ASSISTANT));
        }
    }

    @Test
    public void namedButtonsAreKeptInTheOrderTheyWereAdded() {
        DockButton gs = new DockButton(DockAct.text("git status", true), null, null, "gs");
        DockButton ll = new DockButton(DockAct.text("ls -l", true), null, "ll", "ll");
        DockLayouts layouts = DockLayouts.linked(mHome, mTerminal).withButton(gs).withButton(ll);
        assertEquals("[gs, ll]", layouts.buttons().keySet().toString());
        assertSame(layouts, layouts.withButton(DockButton.of(DockAct.key("esc"))));
        try {
            layouts.buttons().clear();
            throw new AssertionError("the buttons are writable");
        } catch (UnsupportedOperationException expected) {
            // fine
        }
    }

    @Test
    public void redefiningButtonUpdatesAllPlacements() {
        DockButton old = DockButton.of(DockAct.key("tab")).withName("a");
        DockButton next = DockButton.of(DockAct.key("f5")).withName("a");
        DockLayout home = layout(always(DockItem.button(old, 2 * C, 2 * C)));
        java.util.Map<String, DockButton> defined = new java.util.LinkedHashMap<>();
        defined.put("a", old);
        DockLayouts layouts = new DockLayouts(home, home, home, home, defined).withButton(next);
        for (DockLayoutKind kind : DockLayoutKind.values()) {
            DockItem item = layouts.of(kind).itemsOf(0, 0).get(0);
            assertEquals(next, item.button());
            assertEquals(2 * DockTestKit.C, item.first());
            assertEquals(2 * DockTestKit.C, item.width());
        }
        assertTrue(DockLimits.all(layouts).isEmpty());
    }
}
