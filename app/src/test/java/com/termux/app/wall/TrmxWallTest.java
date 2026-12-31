package com.termux.app.wall;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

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

    @Test public void aShaderReadsHowFarAlongTheRowThePageStands() {
        int count = TrmxWall.rowCount(2, true);
        assertEquals(0f, WallParallax.pageFraction(0f, count), 1e-4f);
        assertEquals(1f, WallParallax.pageFraction(2f, count), 1e-4f);
    }

    @Test public void theAssistantPageIsTheAiPage() {
        WallPages pages = WallPagesMigration.seed("home", 0, "home", 2);
        WallPages withAssistant = pages.add(PageKind.ASSISTANT, WallPages.END, null).pages;
        int assistant = withAssistant.assistant().id;
        // The same page, by its own id, with its chats.
        assertEquals(assistant, TrmxWall.aiPageId(withAssistant));
    }

    @Test public void trmxWallNoLongerEditsTheWallsPages() {
        for (java.lang.reflect.Method method : TrmxWall.class.getDeclaredMethods()) {
            assertFalse(method.getName() + " answers an edit of the wall's pages",
                method.getReturnType() == WallPages.Result.class);
        }
    }
}
