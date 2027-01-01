package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;


import org.junit.Test;
import com.termux.app.page.PageKind;

/**
 * Whether the keyboard comes up on a page (moved from the Home chrome policy's test): a window's
 * memory and a Home page's.
 */
public class PlaceKeyboardTest {

    private static final PageKind HOME = PageKind.HOME;
    private static final PageKind WINDOW = PageKind.TERMINAL;

    @Test
    public void aKeyboardTheDrawerRaisedIsNeverRememberedAsThePlaces() {
        assertFalse("drawer's keyboard, place had none", PlaceKeyboard.keyboardToRemember(true, true, false));
        assertTrue("the place's own memory is kept", PlaceKeyboard.keyboardToRemember(true, true, true));
        assertTrue("a person's keyboard is recorded", PlaceKeyboard.keyboardToRemember(true, false, false));
        assertFalse(PlaceKeyboard.keyboardToRemember(false, false, true));
    }

    @Test
    public void aPageBehindAWorkspaceIsNotLeftWithTheWorkspacesKeyboard() {
        assertTrue(PlaceKeyboard.leftUp(true, false, false));
        assertFalse(PlaceKeyboard.leftUp(false, false, false));
        assertFalse("raised by a field, not by the user", PlaceKeyboard.leftUp(true, true, false));
        assertFalse("the Workspace's", PlaceKeyboard.leftUp(true, false, true));
    }

    @Test
    public void theAssistantComesWithTheKeyboardOfThePlaceLeftForIt() {
        assertTrue(PlaceKeyboard.staysForAssistant(true, true));
        assertFalse(PlaceKeyboard.staysForAssistant(false, true));
        assertFalse("a field's goes with its field", PlaceKeyboard.staysForAssistant(true, false));
    }

    /** A Workspace's keyboard that was up on the Assistant beside it comes back with the Workspace; one raised beside Home ends on Home. */
    @Test
    public void homeAfterTheAssistantBesideAWorkspacePutsTheKeyboardAwayForNow() {
        assertTrue(PlaceKeyboard.onlyAwayForHome(PageKind.HOME, true, true));
        assertFalse(PlaceKeyboard.onlyAwayForHome(PageKind.HOME, true, false));
        assertFalse("a field's", PlaceKeyboard.onlyAwayForHome(PageKind.HOME, false, true));
        assertFalse(PlaceKeyboard.onlyAwayForHome(PageKind.ASSISTANT, true, true));
    }

    @Test
    public void backClosesTheKeyboardOnHomeOnlyWhenItIsUp() {
        assertTrue(PlaceKeyboard.backClosesKeyboard(HOME, true));
        assertFalse("nothing up, nothing to close", PlaceKeyboard.backClosesKeyboard(HOME, false));
        assertFalse("the Terminal's Back keeps its meaning", PlaceKeyboard.backClosesKeyboard(WINDOW, true));
        assertFalse("the Display's Back keeps its meaning",
            PlaceKeyboard.backClosesKeyboard(PageKind.DISPLAY, true));
    }

    @Test
    public void tapOnHomeTerminalWidgetReclaimsOnlyFromStaleExternalInput() {
        assertTrue(PlaceKeyboard.tapReclaimsFromExternalInput(true, true));
        assertFalse(PlaceKeyboard.tapReclaimsFromExternalInput(true, false));
        assertFalse(PlaceKeyboard.tapReclaimsFromExternalInput(false, true));
        assertFalse(PlaceKeyboard.tapReclaimsFromExternalInput(false, false));
    }

    /**
     * On Home the keyboard is kept per page (the crossing rule's Q1): only a page that holds a
     * floating or widget terminal keeps it up.
     */
    @Test public void aHomePageKeepsItsKeyboardOnlyWithATerminal() {
        assertTrue(PlaceKeyboard.homePageKeyboardUp(true, true));
        assertFalse("no terminal, no keyboard", PlaceKeyboard.homePageKeyboardUp(true, false));
        assertFalse(PlaceKeyboard.homePageKeyboardUp(false, true));
        assertTrue(PlaceKeyboard.homePageKeyboardToRemember(true, true));
        assertFalse(PlaceKeyboard.homePageKeyboardToRemember(true, false));
        assertFalse(PlaceKeyboard.homePageKeyboardToRemember(false, true));
        assertEquals(PlaceKeyboard.PAGE_UP, PlaceKeyboard.pageKeyboard(true));
        assertEquals(PlaceKeyboard.PAGE_DOWN, PlaceKeyboard.pageKeyboard(false));
    }
}
