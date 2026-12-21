package com.termux.app.surfaces;

import com.termux.app.page.PageKind;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The two page cards (appearance-one-look spec §3): Home's, and the Terminal's, which the
 * old Workspace card merged into.
 */
public class EditorScreenCardsTest {

    @Test
    public void theTerminalCardStandsOnTheTerminalsPagesAndIsNamedByItsKeys() {
        assertTrue(EditorCard.TERMINAL.standsOn(PageKind.TERMINAL));
        assertTrue(EditorCard.TERMINAL.standsOn(PageKind.DISPLAY));
        assertFalse(EditorCard.TERMINAL.standsOn(PageKind.HOME));
        assertEquals(EditorCard.TERMINAL, EditorCard.forKey("terminal"));
        assertEquals(EditorCard.TERMINAL, EditorCard.forKey("workspace"));
        assertEquals(EditorCard.HOME, EditorCard.forScreen(PageKind.HOME));
        assertEquals(EditorCard.TERMINAL, EditorCard.forScreen(PageKind.TERMINAL));
        assertEquals(EditorCard.TERMINAL, EditorCard.forScreen(PageKind.DISPLAY));
    }
}
