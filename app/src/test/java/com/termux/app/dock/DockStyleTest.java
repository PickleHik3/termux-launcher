package com.termux.app.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

import java.util.Arrays;

/**
 * The Dock's one design, the Glass tray (ADR 0057): the stored ids are a contract, and anything
 * unreadable, the ids of designs that no longer exist included, is the glass tray.
 */
public class DockStyleTest {

    @Test
    public void theStoredIdsNeverChange() {
        assertEquals("glass_tray", DockStyle.GLASS_TRAY.storageValue());
        assertEquals("taskbar", DockStyle.TASKBAR.storageValue());
        assertEquals("prompt_line", DockStyle.PROMPT_LINE.storageValue());
    }

    @Test
    public void everyIdReadsBackAsItsStyle() {
        for (DockStyle style : DockStyle.values())
            assertEquals(style, DockStyle.parse(style.storageValue()));
    }

    @Test
    public void anAbsentOrUnknownIdIsTheGlassTray() {
        assertEquals(DockStyle.GLASS_TRAY, DockStyle.parse(null));
        assertEquals(DockStyle.GLASS_TRAY, DockStyle.parse(""));
        assertEquals(DockStyle.GLASS_TRAY, DockStyle.parse("ask_bar"));
        assertEquals(DockStyle.GLASS_TRAY, DockStyle.parse("TASKBAR"));
    }

    /** The designs that were retired (ADR 0057) are stored ids nobody reads any more: the tray. */
    @Test
    public void aRetiredDesignsStoredIdReadsAsTheGlassTray() {
        for (String id : new String[] {"peek_glass", "lens_beads", "wall_strip"}) {
            assertEquals(id, DockStyle.GLASS_TRAY, DockStyle.parse(id));
            assertEquals(id, DockStyle.GLASS_TRAY, DockStyle.effectiveStyle(DockStyle.parse(id)));
        }
    }

    @Test
    public void aNewInstallStartsOnTheGlassTray() {
        assertEquals(DockStyle.GLASS_TRAY, DockStyle.NEW_INSTALL_DEFAULT);
    }

    @Test
    public void theGlassTrayIsTheOnlyDesignDrawnAndOffered() {
        assertEquals(DockStyle.GLASS_TRAY, DockStyle.effectiveStyle(DockStyle.GLASS_TRAY));
        assertEquals(java.util.Collections.singleton(DockStyle.GLASS_TRAY), DockStyle.BUILT);
        assertEquals(Arrays.asList(DockStyle.GLASS_TRAY), DockStyle.CHOICES);
    }

    /** The Taskbar is the Drawer tile now (#97): a stray stored id draws as the tray. */
    @Test
    public void theTaskbarIsNoDesignAnyMore() {
        assertEquals(DockStyle.GLASS_TRAY, DockStyle.effectiveStyle(DockStyle.TASKBAR));
        assertFalse(DockStyle.BUILT.contains(DockStyle.TASKBAR));
        assertFalse(DockStyle.CHOICES.contains(DockStyle.TASKBAR));
    }

    /** The Prompt line is the Search field now (#96): a stray stored id draws as the tray. */
    @Test
    public void thePromptLineIsNoDesignAnyMore() {
        assertEquals(DockStyle.GLASS_TRAY, DockStyle.effectiveStyle(DockStyle.PROMPT_LINE));
        assertFalse(DockStyle.BUILT.contains(DockStyle.PROMPT_LINE));
        assertFalse(DockStyle.CHOICES.contains(DockStyle.PROMPT_LINE));
    }
}
