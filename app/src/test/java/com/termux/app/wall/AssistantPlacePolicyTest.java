package com.termux.app.wall;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.chrome.DressResolver;
import com.termux.app.page.PageKind;
import com.termux.app.place.Element;
import com.termux.app.place.PlaceLayoutStore;

import org.junit.Test;

/**
 * The Assistant page (ADR 0022) is of the Terminal (ADR 0025), as terminal windows and Display
 * pages are: it wears the Terminal's layout, look and dress. What stays its own is its content:
 * its pane's insets, its body swipe, and no window chips on its bar.
 */
public class AssistantPlacePolicyTest {

    @Test
    public void terminalDisplayAndAssistantAreTerminalPlaces() {
        assertTrue(PaneWallPolicy.isTerminalPlace(PageKind.TERMINAL));
        assertTrue(PaneWallPolicy.isTerminalPlace(PageKind.DISPLAY));
        assertTrue(PaneWallPolicy.isTerminalPlace(PageKind.ASSISTANT));
        assertFalse(PaneWallPolicy.isTerminalPlace(PageKind.HOME));
        assertFalse(PaneWallPolicy.isTerminalPlace(null));
    }

    @Test
    public void onlyWidgetsIsAHomePlace() {
        assertTrue(PaneWallPolicy.isHomePlace(PageKind.HOME));
        assertFalse(PaneWallPolicy.isHomePlace(PageKind.ASSISTANT));
        assertFalse(PaneWallPolicy.isHomePlace(PageKind.TERMINAL));
    }

    @Test
    public void theAssistantPageWearsTheTerminalsDress() {
        assertSame(PageKind.TERMINAL, DressResolver.dressKindOf(PageKind.ASSISTANT));
        assertSame(PageKind.TERMINAL, DressResolver.dressKindOf(PageKind.DISPLAY));
        for (Element element : Element.values()) {
            assertEquals(element.name(),
                PlaceLayoutStore.kindShowsByDefault(PageKind.TERMINAL, element),
                PlaceLayoutStore.kindShowsByDefault(PageKind.ASSISTANT, element));
        }
    }

    @Test
    public void theAssistantPageReadsTheWorkspacesLook() {
        assertSame(PageKind.TERMINAL,
            com.termux.app.place.LookScreen.screenOf(PageKind.ASSISTANT));
    }

    @Test
    public void theAssistantPageIsNoHomePage() {
        assertSame(PageRef.ASSISTANT, PageRef.of(PageKind.ASSISTANT));
        assertFalse(PageRef.ASSISTANT.isHome());
    }

    @Test
    public void theAssistantPaneStandsAtTheMarginAndACellGutterOnTheSidesAndEightAtTheEnds() {
        float density = 2.625f;
        // The Margin and the widget cell's 2 dp gutter: the card's sides meet Home 1's widget cards'
        // whatever the Margin.
        assertEquals(48 + 5, PaneWallPolicy.pageInsetPx(PageKind.ASSISTANT, 48, true, density));
        assertEquals(21 + 5, PaneWallPolicy.pageInsetPx(PageKind.ASSISTANT, 21, true, density));
        assertEquals(21, PaneWallPolicy.pageInsetPx(PageKind.ASSISTANT, 48, false, density));
        // The others keep their rule, whatever the side.
        assertEquals(48, PaneWallPolicy.pageInsetPx(PageKind.TERMINAL, 48, true, density));
        assertEquals(0, PaneWallPolicy.pageInsetPx(PageKind.HOME, 48, false, density));
    }

    @Test
    public void theAssistantCardIsAStillCard() {
        assertFalse(PageOverviewPolicy.drawsLive(PageOverviewPolicy.Kind.ASSISTANT, 1));
        assertFalse(PageOverviewPolicy.drawsLive(PageOverviewPolicy.Kind.DISPLAY, 1));
        assertTrue(PageOverviewPolicy.drawsLive(PageOverviewPolicy.Kind.TERMINAL, 1));
        assertTrue(PageOverviewPolicy.drawsLive(PageOverviewPolicy.Kind.HOME_PAGE, 1));
    }
}
