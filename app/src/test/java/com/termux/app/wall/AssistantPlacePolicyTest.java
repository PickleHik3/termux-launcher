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
    public void aSlideBetweenTwoTerminalPagesCrossesNoSeam() {
        assertFalse(com.termux.app.place.SeamTravel.crosses(PageKind.TERMINAL,
            PageKind.ASSISTANT));
        assertFalse(com.termux.app.place.SeamTravel.crosses(PageKind.DISPLAY,
            PageKind.ASSISTANT));
        assertTrue(com.termux.app.place.SeamTravel.crosses(PageKind.HOME,
            PageKind.ASSISTANT));
        assertSame(PageKind.TERMINAL,
            com.termux.app.place.SeamDress.screenOf(PageKind.ASSISTANT));
    }

    @Test
    public void theAssistantPageIsNoHomePage() {
        assertSame(PageRef.ASSISTANT, PageRef.of(PageKind.ASSISTANT));
        assertFalse(PageRef.ASSISTANT.isHome());
    }

    @Test
    public void theWindowChipsShowOnEveryPlace_theAssistantPageIncluded() {
        for (PageKind page : PageKind.values())
            assertTrue(page.name(), PaneWallPolicy.showsWindowChips(page));
    }

    @Test
    public void theAssistantPaneStandsAtTheMarginAndACellGutterOnTheSidesAndEightAtTheEnds() {
        float density = 2.625f;
        // The Margin and the widget cell's 2 dp gutter: the card's sides meet Home 1's widget cards'
        // whatever the Margin.
        assertEquals(48 + 5, PaneWallPolicy.pageInsetPx(PageKind.ASSISTANT, 48, 3, true, density));
        assertEquals(21 + 5, PaneWallPolicy.pageInsetPx(PageKind.ASSISTANT, 21, 3, true, density));
        assertEquals(21, PaneWallPolicy.pageInsetPx(PageKind.ASSISTANT, 48, 3, false, density));
        // The others keep their rule, whatever the side.
        assertEquals(48, PaneWallPolicy.pageInsetPx(PageKind.TERMINAL, 48, 3, true, density));
        assertEquals(0, PaneWallPolicy.pageInsetPx(PageKind.HOME, 48, 3, false, density));
        assertEquals(45, PaneWallPolicy.pageInsetPx(PageKind.DISPLAY, 48, 3, true, density));
    }

    @Test
    public void withTheStatusRowInThePaneTheAssistantsCardTopStandsWhereHomesWidgetCardsDo() {
        float density = 2.625f;
        // The row in the frames: the card's top is the Terminal's and a widget cell's gutter,
        // where Home 1's widget cards start.
        assertEquals(PaneWallPolicy.pageInsetPx(PageKind.TERMINAL, 48, 3)
                + com.termux.app.launcher.widget.WidgetGridMetrics.cellGutterPx(density),
            PaneWallPolicy.pageTopFrameInsetPx(PageKind.ASSISTANT, 48, 3, density, true));
        // The strip: the card keeps its own 8dp top.
        assertEquals(21, PaneWallPolicy.pageTopFrameInsetPx(PageKind.ASSISTANT, 48, 3, density, false));
        // Every other page keeps its top either way.
        for (PageKind page : PageKind.values()) {
            if (page == PageKind.ASSISTANT) continue;
            int own = PaneWallPolicy.pageInsetPx(page, 48, 3, false, density);
            assertEquals(page.name(), own,
                PaneWallPolicy.pageTopFrameInsetPx(page, 48, 3, density, true));
            assertEquals(page.name(), own,
                PaneWallPolicy.pageTopFrameInsetPx(page, 48, 3, density, false));
        }
    }

    @Test
    public void aSidewaysSwipeOnTheChatPagesTheWallUnlessAScrollerKeepsIt() {
        assertTrue(PaneWallPolicy.bodySwipePages(PageKind.ASSISTANT, false, true, false));
        assertFalse(PaneWallPolicy.bodySwipePages(PageKind.ASSISTANT, true, false, false));
        assertTrue(PaneWallPolicy.bodySwipePages(PageKind.TERMINAL, true, false, false));
        assertFalse(PaneWallPolicy.bodySwipePages(PageKind.TERMINAL, false, true, false));
        assertFalse(PaneWallPolicy.bodySwipePages(PageKind.HOME, true, true, false));
    }

    @Test
    public void aDisplayPagePagesByAPlainSwipeOnlyWhileNoDisplayRuns() {
        // Off, the page is an empty state like any other page and a sideways swipe pages.
        assertTrue(PaneWallPolicy.bodySwipePages(PageKind.DISPLAY, false, false, false));
        // Running, the picture takes every touch and only the border pages; the others' answers
        // do not leak in.
        assertFalse(PaneWallPolicy.bodySwipePages(PageKind.DISPLAY, true, true, true));
        // The running display rules only its own page.
        assertTrue(PaneWallPolicy.bodySwipePages(PageKind.TERMINAL, true, false, true));
    }

    @Test
    public void theAssistantCardIsAStillCard() {
        assertFalse(PageOverviewPolicy.drawsLive(PageOverviewPolicy.Kind.ASSISTANT, 1));
        assertFalse(PageOverviewPolicy.drawsLive(PageOverviewPolicy.Kind.DISPLAY, 1));
        assertTrue(PageOverviewPolicy.drawsLive(PageOverviewPolicy.Kind.TERMINAL, 1));
        assertTrue(PageOverviewPolicy.drawsLive(PageOverviewPolicy.Kind.HOME_PAGE, 1));
    }
}
