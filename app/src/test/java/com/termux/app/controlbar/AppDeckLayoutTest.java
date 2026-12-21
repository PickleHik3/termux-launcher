package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Where Home's App deck, its tools pill, targets and rail stand (control bar refinement). */
public class AppDeckLayoutTest {

    private static final float EPS = 1e-3f;

    @Test
    public void wholeFortyEightDpTargetsFitWhenCompactWinsNoMore() {
        assertEquals(48f, AppDeckLayout.targetDp(246f), EPS);
        assertEquals(5, AppDeckLayout.perPage(246f));
    }

    @Test
    public void fortyFourDpTargetsWhenThatWinsOneMoreIcon() {
        // 274 dp: five at 48, six at 44.
        assertEquals(44f, AppDeckLayout.targetDp(274f), EPS);
        assertEquals(6, AppDeckLayout.perPage(274f));
    }

    @Test
    public void targetsNeverShrinkBelowFortyFourToForceACount() {
        // 43 dp holds no target at all; nothing is squeezed in.
        assertEquals(0, AppDeckLayout.perPage(43f));
        assertEquals(1, AppDeckLayout.perPage(44f));
    }

    @Test
    public void pinnedAppsFlowOntoPages() {
        assertEquals(1, AppDeckLayout.pageCount(0, 5));
        assertEquals(1, AppDeckLayout.pageCount(5, 5));
        assertEquals(2, AppDeckLayout.pageCount(6, 5));
        assertEquals(3, AppDeckLayout.pageCount(11, 5));
        assertEquals(1, AppDeckLayout.pageCount(4, 0));
    }

    @Test
    public void theToolsPillIsReservedFirstAndSharesTheDecksEdges() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        // A 360 dp bar at density 1: content from 6 to 354, bottom row 48 to 116.
        g.place(6f, 354f, 48f, 116f, 40f, 6f, 2, 12, 1f);
        assertEquals(266f, g.pillLeft, EPS);
        assertEquals(354f, g.pillRight, EPS);
        assertEquals(6f, g.deckLeft, EPS);
        assertEquals(260f, g.deckRight, EPS);
        assertEquals(50f, g.deckTop, EPS);
        assertEquals(114f, g.deckBottom, EPS);
        assertEquals("five cells share the deck's 246 dp inside", 246f / 5f, g.targetPx, EPS);
        assertEquals(5, g.perPage);
        assertEquals(3, g.pages);
        // The icons sit centred above the rail's 17 dp band, and the rail in it.
        assertEquals(50f + (64f - 17f) / 2f, g.iconCentreY, EPS);
        assertEquals(114f - 8.5f, g.railCentreY, EPS);
        // The cells spread from the deck's inner edge, the icons evenly apart.
        assertEquals(6f + 4f, g.firstSlotLeft, EPS);
    }

    @Test
    public void theRailIsCentredUnderTheIconsAndItsActiveSegmentTravelsWithTheSwipe() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(6f, 354f, 48f, 116f, 40f, 6f, 2, 6, 2f);
        assertEquals(3, g.pages);
        float width = (3 * 18f + 2 * 4f) * 2f;
        assertEquals(width, g.railWidth(2f), EPS);
        assertEquals((g.deckLeft + g.deckRight) / 2f, g.railLeft(2f) + width / 2f, EPS);
        assertEquals(g.railLeft(2f) + 0.5f * 22f * 2f, g.activeSegmentLeft(0.5f, 2f), EPS);
    }

    @Test
    public void aSwipeFollowsTheFingerAndHoldsAtTheEnds() {
        assertEquals(0.5f, AppDeckLayout.dragPosition(0, -100f, 200f, 3), EPS);
        assertEquals(0f, AppDeckLayout.dragPosition(0, 100f, 200f, 3), EPS);
        assertEquals(2f, AppDeckLayout.dragPosition(2, -100f, 200f, 3), EPS);
    }

    @Test
    public void lettingGoFlipsAfterAFifthOrAQuickFlick() {
        assertEquals(1, AppDeckLayout.settlePage(0, -41f, 200f, 600L, 8f, 3));
        assertEquals(0, AppDeckLayout.settlePage(0, -39f, 200f, 600L, 8f, 3));
        assertEquals(1, AppDeckLayout.settlePage(0, -20f, 200f, 120L, 8f, 3));
        assertEquals(0, AppDeckLayout.settlePage(1, 60f, 200f, 600L, 8f, 3));
        assertEquals("never past the last", 2, AppDeckLayout.settlePage(2, -100f, 200f, 100L, 8f, 3));
        assertEquals("never before the first", 0, AppDeckLayout.settlePage(0, 100f, 200f, 100L, 8f, 3));
    }

    /**
     * The developer's review 2026-12-12: a taller Pinned apps holds more rows of icons at the
     * one-line size, never bigger icons. A page holds rows times the apps of a row, the slots fill
     * a row before the next, and each row keeps a whole target.
     */
    @Test
    public void aTallerDeckHoldsMoreRowsOfIcons() {
        AppDeckLayout.Geometry one = new AppDeckLayout.Geometry();
        one.place(0f, 240f, 0f, 68f, 40f, 6f, 0, 0, 12, 1f, 0, 0, 1f, 1);
        AppDeckLayout.Geometry two = new AppDeckLayout.Geometry();
        two.place(0f, 240f, 0f, 112f, 40f, 6f, 0, 0, 12, 1f, 0, 0, 1.6f, 2);
        assertEquals(1, one.rows);
        assertEquals(2, two.rows);
        assertEquals("the icons keep their size", 1f, two.scale, EPS);
        assertEquals(one.perRow, two.perRow);
        assertEquals(2 * one.perPage, two.perPage);
        assertEquals(one.targetPx, two.targetPx, EPS);
        assertTrue(two.rowPx >= AppDeckLayout.ROW_LEAST_DP);
        // The second row starts under the first slot, one row down.
        assertEquals(two.slotLeft(0), two.slotLeft(two.perRow), EPS);
        assertEquals(two.rowPx, two.slotCentreY(two.perRow) - two.slotCentreY(0), EPS);
        assertEquals(two.slotCentreY(0), two.slotCentreY(two.perRow - 1), EPS);
        // A carried app over the second row's second target is over that slot; past a row's end is the next row's start.
        assertEquals(two.perRow + 1, two.slotAt(two.slotLeft(1) + 1f, two.slotCentreY(two.perRow)));
        assertEquals(two.perRow, two.slotAt(two.deckRight - 0.5f, two.slotCentreY(0)));
        assertEquals(0f, two.slotRatioAt(two.deckRight + 50f), EPS);
    }

    /**
     * With rows of apps off, a taller deck holds one row that grows with the band: bigger icons
     * and targets, at the spacing set, growing on as the band's scale does.
     */
    @Test
    public void aTallerDeckWithRowsOffGrowsOneRow() {
        AppDeckLayout.Geometry one = new AppDeckLayout.Geometry();
        one.place(0f, 400f, 0f, 68f, 40f, 6f, 0, 0, 12, 1f, 0, 0, 1f, 1);
        AppDeckLayout.Geometry two = new AppDeckLayout.Geometry();
        two.multiRow = false;
        two.gapDp = 8;
        two.place(0f, 400f, 0f, 112f, 40f, 6f, 0, 0, 12, 1f, 0, 0, 1.6f, 2);
        assertEquals(1, two.rows);
        assertEquals(1.6f, two.scale, EPS);
        int d = com.termux.app.launcher.icon.AppDeckGeometry.diameterPx(two.iconDensity(1f));
        assertTrue("the icons look at least 140% of a one-line row's",
            d >= 1.4f * com.termux.app.launcher.icon.AppDeckGeometry.diameterPx(one.iconDensity(1f)));
        assertEquals("the spacing grows with the band", 8f * 1.6f, iconLeft(two, 1) - (iconLeft(two, 0) + d), EPS);
        assertEquals(two.slotCentreY(0), two.slotCentreY(two.perRow - 1), EPS);
    }

    /** Apps that fit one row of a tall deck stand in one row in its middle; the rows in use share the height. */
    @Test
    public void aTallDeckWithFewAppsUsesOnlyTheRowsItNeeds() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(0f, 240f, 0f, 112f, 40f, 6f, 0, 0, 3, 1f, 0, 0, 1f, 2);
        assertEquals(2, g.rows);
        assertEquals(1, g.rowsShown);
        assertEquals((g.deckTop + g.deckBottom) / 2f, g.slotCentreY(0), EPS);
        g.place(0f, 240f, 0f, 112f, 40f, 6f, 0, 0, g.perRow + 1, 1f, 0, 0, 1f, 2);
        assertEquals(2, g.rowsShown);
        assertEquals(1, g.pages);
    }

    /** Two lines a little short for two full icons above the rail shrink them, never past the least scale. */
    @Test
    public void rowsShrinkTheirIconsOnlyAsFarAsTheyMust() {
        AppDeckLayout.Geometry roomy = new AppDeckLayout.Geometry();
        roomy.place(0f, 240f, 0f, 112f, 40f, 6f, 0, 0, 12, 1f, 0, 0, 1f, 2);
        assertEquals(1f, roomy.scale, EPS);
        AppDeckLayout.Geometry tight = new AppDeckLayout.Geometry();
        tight.place(0f, 240f, 0f, 84f, 40f, 6f, 0, 0, 12, 1f, 0, 0, 1f, 2);
        assertEquals(2, tight.rows);
        assertTrue(tight.scale < 1f && tight.scale >= AppDeckLayout.ROW_LEAST_SCALE);
    }

    /** An item too short for two rows keeps one. */
    @Test
    public void rowsNeverShrinkATarget() {
        assertEquals(1, AppDeckLayout.rowsFor(2, 64f));
        assertEquals("two lines of 44 dp", 2, AppDeckLayout.rowsFor(2, 80f));
        assertEquals(2, AppDeckLayout.rowsFor(3, 80f));
        assertEquals(3, AppDeckLayout.rowsFor(3, 128f));
        assertEquals(1, AppDeckLayout.rowsFor(0, 128f));
    }

    /**
     * A pin parted off a row's end goes to the next row's start: back across the row and one row
     * down; one parted off the page's last slot stands after it, in its row.
     */
    @Test
    public void aPinPartedAtARowsEndMovesToTheNextRowsStart() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(0f, 240f, 0f, 112f, 40f, 6f, 0, 0, 40, 1f, 0, 0, 1f, 2);
        int perRow = g.perRow;
        assertEquals(-(perRow - 1) * g.targetPx, g.shiftAcross(perRow - 1, 1), EPS);
        assertEquals(g.rowPx, g.shiftDown(perRow - 1, 1), EPS);
        assertEquals("inside a row a parting is one target across", g.targetPx, g.shiftAcross(0, 1), EPS);
        assertEquals(0f, g.shiftDown(0, 1), EPS);
        assertEquals(g.targetPx, g.shiftAcross(g.perPage - 1, 1), EPS);
        assertEquals(0f, g.shiftDown(g.perPage - 1, 1), EPS);
        assertEquals(0f, g.shiftAcross(3, 0), EPS);
    }

    /**
     * A carry hides the Most-used page, which may leave one page: the page marks' band is held,
     * so the icons keep the line they stood on before the carry (review 2026-12-12).
     */
    @Test
    public void aCarryKeepsTheIconsLine() {
        AppDeckLayout.Geometry rest = new AppDeckLayout.Geometry();
        rest.place(0f, 240f, 0f, 68f, 40f, 6f, 0, 0, 3, 1f, 0, 2, 1f, 1);
        assertEquals("the pins' page and the Most-used page", 2, rest.pages);
        AppDeckLayout.Geometry carried = new AppDeckLayout.Geometry();
        carried.railHeld = true;
        carried.place(0f, 240f, 0f, 68f, 40f, 6f, 0, 0, 3, 1f, 0, 0, 1f, 1);
        assertEquals(1, carried.pages);
        assertEquals(rest.iconCentreY, carried.iconCentreY, EPS);
        assertEquals(rest.slotCentreY(0), carried.slotCentreY(0), EPS);
    }

    /** One page has no page marks to stand above: its icons sit in the middle of the item. */
    @Test
    public void onePageOfAppsStandsInTheMiddle() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(0f, 400f, 0f, 68f, 40f, 6f, 0, 4, 1f);
        assertEquals(1, g.pages);
        assertEquals((g.deckTop + g.deckBottom) / 2f, g.iconCentreY, EPS);
        g.place(0f, 400f, 0f, 68f, 40f, 6f, 0, 40, 1f);
        assertTrue(g.pages > 1);
        assertEquals(AppDeckLayout.RAIL_BAND_DP / 2f, (g.deckTop + g.deckBottom) / 2f - g.iconCentreY, EPS);
    }

    /** Nothing pinned, nothing most used and no cell before the apps: the deck is empty and draws nothing. */
    @Test
    public void aDeckWithNothingInItIsEmpty() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(0f, 400f, 0f, 68f, 40f, 6f, 0, 0, 1f);
        assertTrue(g.isEmpty());
        g.place(0f, 400f, 0f, 68f, 40f, 6f, 0, 1, 1f);
        assertFalse(g.isEmpty());
        g.place(0f, 400f, 0f, 68f, 40f, 6f, 0, 1, 0, 1f, 0);
        assertFalse("the drawer's cell before the apps", g.isEmpty());
    }

    @Test
    public void theToolsPillGlyphsStandOnTheCapsulesCentreNotTheIconLine() {
        for (float density : new float[] {1f, 2.625f, 3.5f}) {
            AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
            float row = 68f * density;
            g.place(0f, 400f * density, 0f, row, 40f * density, 6f * density, 2, 40, density);
            float capsuleCentre = (g.deckTop + g.deckBottom) / 2f;
            assertEquals(capsuleCentre, g.pillCentreY(), EPS);
            // The icons' line sits above the rail band; the pill's glyphs must not follow it.
            assertEquals(AppDeckLayout.RAIL_BAND_DP * density / 2f, capsuleCentre - g.iconCentreY, EPS);
            // A glyph cell centred on the pill: left and right of the capsule are equal around the cells.
            float cells = 2 * 40f * density;
            assertEquals(g.pillRight - g.pillLeft, cells + 2f * AppDeckLayout.PILL_PAD_DP * density, EPS);
        }
    }

    /**
     * Places a 360 dp bar at density 1 (content 6 to 354, bottom row 48 to 116) with the drawer
     * leading: the plane spans 6 to 260, its inside 10 to 256 (246 dp) holds five cells at 48.
     */
    private static AppDeckLayout.Geometry withDrawer(int apps) {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(6f, 354f, 48f, 116f, 40f, 6f, 2, 1, apps, 1f, 0);
        return g;
    }

    @Test
    public void thePlaneSpansTheRowFromItsStartToTheDividerWithTheDrawerInside() {
        AppDeckLayout.Geometry g = withDrawer(3);
        assertEquals(6f, g.plateLeft, EPS);
        assertEquals(260f, g.deckRight, EPS);
        assertEquals("the divider stands in the air between the plane and the pill",
            (260f + 266f) / 2f - AppDeckLayout.DIVIDER_DP / 2f, g.dividerLeft(1f), EPS);
        // The drawer is the spread's first cell, the apps the cells after it.
        assertEquals(10f, g.leadingLeft(0), EPS);
        assertEquals(g.leadingLeft(0) + g.targetPx, g.firstSlotLeft, EPS);
        assertEquals("the apps' window starts after the drawer's cell", g.firstSlotLeft, g.deckLeft, EPS);
    }

    @Test
    public void threeAppsSpreadEvenlyAcrossTheWholeRow() {
        AppDeckLayout.Geometry g = withDrawer(3);
        assertEquals(3, g.cells);
        assertEquals(246f / 4f, g.targetPx, EPS);
        // The last app's cell ends at the plane's inner end: no empty bar after it.
        assertEquals(256f, g.slotLeft(2) + g.targetPx, EPS);
    }

    @Test
    public void manyAppsFillAPageAtTheTargetAndPage() {
        // Five cells fit: the drawer and four apps a page.
        AppDeckLayout.Geometry six = withDrawer(6);
        assertEquals(4, six.perPage);
        assertEquals(4, six.cells);
        assertEquals(2, six.pages);
        assertEquals(246f / 5f, six.targetPx, EPS);
        assertTrue("a full page's cells never drop below the target", six.targetPx >= 48f);
        AppDeckLayout.Geometry full = withDrawer(4);
        assertEquals(1, full.pages);
        assertEquals(six.targetPx, full.targetPx, EPS);
        assertEquals(256f, full.slotLeft(3) + full.targetPx, EPS);
        assertEquals("the drawer counts against the Dock card's Apps per page", 4, full.capacity);
    }

    @Test
    public void aCarriedAppOpensOneMoreCellOnAShortDeckOnly() {
        AppDeckLayout.Geometry g = withDrawer(3);
        g.spread(4);
        assertEquals(4, g.cells);
        assertEquals(246f / 5f, g.targetPx, EPS);
        g.spread(3);
        assertEquals(246f / 4f, g.targetPx, EPS);
        AppDeckLayout.Geometry paged = withDrawer(6);
        paged.spread(7);
        assertEquals("a paged deck already spreads a full page", 4, paged.cells);
    }

    @Test
    public void theDeckAndPillCornerFollowTheCardsLessTheirGap() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(6f, 354f, 48f, 116f, 40f, 6f, 2, 0, 5, 1f, 0);
        // Every piece: the card's corner less the inside air, 4 dp (spec one-bar-geometry-2026-12-13).
        g.followCorner(26f, 4f, 1f);
        assertEquals(22f, g.radiusPx, EPS);
        g.followCorner(12f, 4f, 1f);
        assertEquals(8f, g.radiusPx, EPS);
        g.followCorner(48f, 4f, 1f);
        assertEquals("capped at half the deck", 32f, g.radiusPx, EPS);
        g.followCorner(4f, 4f, 1f);
        assertEquals("never below 4 dp", 4f, g.radiusPx, EPS);
    }

    // ---------------------------------------------------------------- icon size and spacing

    /** A deck 400 dp wide at density 1 on Home's one-line row (68 dp), holding {@code apps}. */
    private static AppDeckLayout.Geometry deck(int apps, int wanted, float iconScale, int gapDp) {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.iconScale = iconScale;
        g.gapDp = gapDp;
        g.place(0f, 400f, 0f, 68f, 40f, 6f, 0, 0, apps, 1f, wanted);
        return g;
    }

    /** The left of the icon in {@code slot}: centred in its target, as the drawer draws it. */
    private static float iconLeft(AppDeckLayout.Geometry g, int slot) {
        int d = com.termux.app.launcher.icon.AppDeckGeometry.diameterPx(g.iconDensity(1f));
        return g.slotLeft(slot) + (g.targetPx - d) / 2f;
    }

    @Test
    public void aSetGapPacksTheIconsCentredWithExactlyThatGap() {
        AppDeckLayout.Geometry g = deck(4, 0, 1f, 8);
        assertEquals(42f, iconLeft(g, 1) - iconLeft(g, 0), EPS);
        assertEquals("34 dp icons, 8 dp apart", 8f, iconLeft(g, 1) - (iconLeft(g, 0) + 34f), EPS);
        // Four icons and three gaps, 160 dp, in the middle of 400.
        assertEquals(120f, iconLeft(g, 0), EPS);
        assertEquals(400f - 120f, iconLeft(g, 3) + 34f, EPS);
    }

    @Test
    public void aFullPageAtASetGapKeepsTodaysEndMarginsAtLeast() {
        // 12 apps at 8 dp: nine a page, so the first page is full.
        AppDeckLayout.Geometry g = deck(12, 0, 1f, 8);
        assertEquals(9, g.perPage);
        float start = iconLeft(g, 0);
        float end = 400f - (iconLeft(g, 8) + 34f);
        assertEquals("centred", start, end, EPS);
        // Today's margin: the deck's 4 dp padding and half the air a 48 dp target leaves a 34 dp icon.
        assertTrue(start >= 11f - EPS);
    }

    @Test
    public void aWiderGapHoldsFewerAppsAPageAndAppsPerPageStillCapsIt() {
        assertEquals(7, deck(12, 0, 1f, 20).perPage);
        assertEquals(7, deck(12, 0, 1f, 20).capacity);
        assertEquals(5, deck(12, 5, 1f, 20).perPage);
    }

    @Test
    public void biggerIconsGrowTheDrawingAndStopAtWhatTheRowHolds() {
        AppDeckLayout.Geometry g = deck(4, 0, 1.1f, AppDeckLayout.GAP_AUTO);
        assertEquals(1.1f, g.iconDensity(1f), EPS);
        // The row keeps the rail's band and its air: 64 - 17 - 2 x 3 leaves 41 dp for an icon.
        assertEquals(41f / 34f, g.largestIconScale, EPS);
        AppDeckLayout.Geometry big = deck(4, 0, 2f, AppDeckLayout.GAP_AUTO);
        assertEquals(41, com.termux.app.launcher.icon.AppDeckGeometry.diameterPx(big.iconDensity(1f)));
    }

    @Test
    public void smallerIconsKeepTheTouchTargetsSoAutoHoldsNoMoreApps() {
        assertEquals(deck(12, 0, 1f, AppDeckLayout.GAP_AUTO).perPage,
            deck(12, 0, 0.7f, AppDeckLayout.GAP_AUTO).perPage);
        assertEquals(0.7f, deck(12, 0, 0.7f, AppDeckLayout.GAP_AUTO).iconDensity(1f), EPS);
    }

    @Test
    public void aSetGapGrowsWithTheBandAsTheIconsDo() {
        // A band 1.5 times the one-line row grows the icons, the margins and the gap alike.
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.gapDp = 8;
        g.place(0f, 400f, 0f, 68f, 40f, 6f, 0, 0, 3, 1f, 0, 0, 1.5f);
        assertEquals(1.5f, g.scale, EPS);
        int d = com.termux.app.launcher.icon.AppDeckGeometry.diameterPx(g.iconDensity(1f));
        assertEquals(12f, iconLeft(g, 1) - (iconLeft(g, 0) + d), EPS);
    }

    @Test
    public void biggerIconsInAutoTakeWiderTargets() {
        // 400 dp less 8 dp of padding: eight 48 dp targets at 100%, seven 55.2 dp ones at 115%.
        assertEquals(8, deck(12, 0, 1f, AppDeckLayout.GAP_AUTO).perPage);
        assertEquals(7, deck(12, 0, 1.15f, AppDeckLayout.GAP_AUTO).perPage);
    }
}
