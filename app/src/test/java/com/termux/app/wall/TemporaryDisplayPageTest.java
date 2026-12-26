package com.termux.app.wall;

import com.termux.app.look.WallPagesMigration;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.page.PageKind;
import com.termux.app.wall.WallPages.ChangeType;
import com.termux.app.wall.WallPages.Result;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * A drawer launch with no Display page to run on gets a temporary one (ADR 0015's 2026-11-04
 * amendment): it is on the wall and goes with its display, unless it is made lasting.
 */
public class TemporaryDisplayPageTest {

    /** [Home 1][Home 2][Terminal], home = Home 1, ids 1 2 3. */
    private static WallPages three() {
        return WallPagesMigration.seed("home", 0, "home", 2);
    }

    private static WallPages ok(Result r) {
        assertTrue("refused: " + r.error, r.ok());
        return r.pages;
    }

    private static List<Integer> ids(List<WallPages.Page> pages) {
        List<Integer> out = new ArrayList<>();
        for (WallPages.Page p : pages) out.add(p.id);
        return out;
    }

    /** three() with a temporary page added from page 2: it is id 4, after Home 2. */
    private static WallPages launched() {
        return ok(three().addTemporaryDisplay(2));
    }

    @Test
    public void aTemporaryPageStandsAfterThePageItWasAddedFrom() {
        WallPages p = launched();
        WallPages.Page page = p.page(4);
        assertNotNull(page);
        assertEquals(PageKind.DISPLAY, page.kind);
        assertNull(page.binding);
        assertTrue(page.temporary);
        assertSame(page, p.temporaryDisplay());
        assertEquals(java.util.Arrays.asList(1, 2, 4, 3), ids(p.pages()));
    }

    @Test
    public void stoppingRemovesTheTemporaryPage() {
        WallPages p = launched();
        WallPages gone = ok(ok(p.remove(4)).commitRemoval(4));
        assertNull(gone.page(4));
        assertNull(gone.temporaryDisplay());
        assertEquals(java.util.Arrays.asList(1, 2, 3), ids(gone.pages()));
    }

    @Test
    public void theStartUpSweepDropsTemporaryPagesAndKeepsTheRest() {
        WallPages p = launched();
        WallPages swept = p.withoutTemporaryPages();
        assertEquals(java.util.Arrays.asList(1, 2, 3), ids(swept.allPages()));
        assertEquals(p.homeId(), swept.homeId());
        assertEquals(p.nextId(), swept.nextId());
        // Nothing temporary: the same value.
        WallPages none = three();
        assertSame(none, none.withoutTemporaryPages());
        // Pending too.
        WallPages pending = ok(p.remove(4));
        assertTrue(pending.withoutTemporaryPages().pendingIds().isEmpty());
    }

    @Test
    public void theStartUpSweepMovesHomeOffATemporaryPage() {
        WallPages p = launched();
        WallPages onTemp = new WallPages(p.allPages(), p.pendingIds(), p.detached(), 4,
            p.nextId(), false);
        assertEquals(1, onTemp.withoutTemporaryPages().homeId());
    }

    @Test
    public void makePermanentKeepsTheTemporaryPageWhereItStands() {
        WallPages p = launched();
        Result made = p.makePermanent(4);
        assertTrue(made.ok());
        assertEquals(ChangeType.MADE_PERMANENT, made.change);
        WallPages lasting = made.pages;
        assertFalse(lasting.page(4).temporary);
        assertNull(lasting.temporaryDisplay());
        assertEquals(java.util.Arrays.asList(1, 2, 4, 3), ids(lasting.pages()));
        // The sweep leaves it; a second make-lasting changes nothing.
        assertSame(lasting, lasting.withoutTemporaryPages());
        assertEquals(ChangeType.NONE, lasting.makePermanent(4).change);
        assertFalse(p.makePermanent(99).ok());
    }

    @Test
    public void homeOnDisplayMakesTheTemporaryPageLasting() {
        WallPages p = launched();
        Result r = p.homeOnDisplayPage();
        assertEquals(4, r.pages.homeId());
        assertFalse(r.pages.page(4).temporary);
    }

    @Test
    public void removingHomeNeverHandsItToATemporaryPage() {
        // [Display~ 4][Home 1][Home 2][Terminal 3], home Home 1, which is removed.
        WallPages p = ok(three().addTemporaryDisplay(WallPages.END));
        p = ok(p.move(4, 0));
        WallPages removed = ok(p.remove(1));
        assertEquals(2, removed.homeId());
    }
}
