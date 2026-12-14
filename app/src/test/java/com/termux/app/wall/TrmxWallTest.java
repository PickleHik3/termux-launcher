package com.termux.app.wall;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.look.WallPagesMigration;
import com.termux.app.page.PageKind;

import org.junit.Test;

/** v1's wall under Trmx: Home's pages, and the AI page left of Home 1 while it is on. */
public class TrmxWallTest {

    @Test public void theRowUnderTrmxHoldsHomePagesAlone() {
        assertEquals(3, TrmxWall.rowCount(3, false));
        assertEquals(0, TrmxWall.rowIndex(PageKind.HOME, 0, 3, false));
        assertEquals(2, TrmxWall.rowIndex(PageKind.HOME, 2, 3, false));
        assertEquals(2, TrmxWall.rowIndex(PageKind.HOME, 9, 3, false));
        assertEquals(1, TrmxWall.rowCount(0, false));
    }

    @Test public void theAiPageIsTheRowsFirstStopLeftOfHomeOne() {
        assertEquals(4, TrmxWall.rowCount(3, true));
        assertEquals(0, TrmxWall.rowIndex(PageKind.ASSISTANT, 0, 3, true));
        assertEquals(1, TrmxWall.rowIndex(PageKind.HOME, 0, 3, true));
        assertEquals(3, TrmxWall.rowIndex(PageKind.HOME, 2, 3, true));
    }

    @Test public void theAiPageGivesTheAnchoredPanItsLeftReach() {
        int anchor = TrmxWall.rowIndex(PageKind.HOME, 0, 2, true);
        int count = TrmxWall.rowCount(2, true);
        assertEquals(0f, WallCanvas.anchoredPanPx(anchor, count, anchor, 100, 60), 1e-4f);
        assertEquals(-100f, WallCanvas.anchoredPanPx(0f, count, anchor, 100, 60), 1e-4f);
        assertEquals(-50f, WallCanvas.anchoredPanPx(0.5f, count, anchor, 100, 60), 1e-4f);
        assertEquals(60f, WallCanvas.anchoredPanPx(2f, count, anchor, 100, 60), 1e-4f);
        // Without the AI page Home 1 is the first stop: no left reach to use.
        assertEquals(0f, WallCanvas.anchoredPanPx(0f, 2, 0, 100, 60), 1e-4f);
        assertEquals(0f, WallParallax.pageFraction(0f, count), 1e-4f);
        assertEquals(1f, WallParallax.pageFraction(2f, count), 1e-4f);
    }

    @Test public void underTrmxOnlyHomePagesAreLaidOut() {
        assertTrue(TrmxWall.laysOut(PageKind.HOME, true));
        assertFalse(TrmxWall.laysOut(PageKind.TERMINAL, true));
        assertFalse(TrmxWall.laysOut(PageKind.DISPLAY, true));
        assertFalse(TrmxWall.laysOut(PageKind.ASSISTANT, true));
    }

    @Test public void underTrmxTheGlyphRowIsAlwaysOff() {
        com.termux.app.launcher.home.HomePageIndicator glyphs = com.termux.app.launcher.home.HomePageIndicator.GLYPHS;
        com.termux.app.launcher.home.HomePageIndicator off = com.termux.app.launcher.home.HomePageIndicator.OFF;
        assertEquals(off, TrmxWall.indicator(glyphs, true));
        assertEquals("v1's choice with the switch off", glyphs, TrmxWall.indicator(glyphs, false));
    }

    @Test public void withTheSwitchOffEveryPageIsLaidOut() {
        for (PageKind kind : PageKind.values()) assertTrue(kind.name(), TrmxWall.laysOut(kind, false));
    }

    @Test public void theAssistantPageIsLaidOutUnderTrmxOnlyWhileTheAiPageIsOn() {
        assertTrue(TrmxWall.laysOut(PageKind.ASSISTANT, true, true));
        assertFalse(TrmxWall.laysOut(PageKind.ASSISTANT, true, false));
        assertTrue(TrmxWall.laysOut(PageKind.HOME, true, true));
        // The AI page brings no Terminal or Display page back.
        assertFalse(TrmxWall.laysOut(PageKind.TERMINAL, true, true));
        assertFalse(TrmxWall.laysOut(PageKind.DISPLAY, true, true));
    }

    @Test public void underTrmxTheAiPageIsLaidOutFirstWithoutTouchingTheWallsPages() {
        WallPages pages = WallPagesMigration.seed("home", 0, "home", 2);
        java.util.List<Integer> before = new java.util.ArrayList<>();
        for (WallPages.Page page : pages.pages()) before.add(page.id);
        java.util.List<Integer> ids = TrmxWall.laidOutIds(pages, true);
        // No Assistant page on the wall: the AI page goes by the wall's kind id for it.
        assertEquals(Integer.valueOf(PaneWallLayout.kindPageId(PageKind.ASSISTANT)), ids.get(0));
        java.util.List<Integer> homes = new java.util.ArrayList<>();
        for (WallPages.Page page : pages.homePages()) homes.add(page.id);
        assertEquals(homes, ids.subList(1, ids.size()));
        java.util.List<Integer> after = new java.util.ArrayList<>();
        for (WallPages.Page page : pages.pages()) after.add(page.id);
        assertEquals("the wall's pages are not changed", before, after);
        assertFalse(TrmxWall.laidOutIds(pages, false).contains(PaneWallLayout.kindPageId(PageKind.ASSISTANT)));
    }

    @Test public void theAssistantPageIsTheAiPageAndStandsFirst() {
        WallPages pages = WallPagesMigration.seed("home", 0, "home", 2);
        WallPages withAssistant = pages.add(PageKind.ASSISTANT, WallPages.END, null).pages;
        int assistant = withAssistant.assistant().id;
        // The same page stands first, by its own id, with its chats.
        assertEquals(Integer.valueOf(assistant), TrmxWall.laidOutIds(withAssistant, true).get(0));
        assertEquals(assistant, TrmxWall.aiPageId(withAssistant));
    }

    @Test public void trmxWallNoLongerEditsTheWallsPages() {
        for (java.lang.reflect.Method method : TrmxWall.class.getDeclaredMethods()) {
            assertFalse(method.getName() + " answers an edit of the wall's pages",
                method.getReturnType() == WallPages.Result.class);
        }
    }
}
