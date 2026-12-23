package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Where Home's App deck, its tools pill, targets and rail stand (control bar refinement). */
public class AppDeckLayoutTest {

    private static final float EPS = 1e-3f;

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
        assertEquals("the icons stand in the middle", 82f, g.iconCentreY, EPS);
        // The cells spread from the deck's inner edge, the icons evenly apart.
        assertEquals(6f + 4f, g.firstSlotLeft, EPS);
    }

    /** The pages are marked on the deck's own bottom border, between its corners, a page an even stretch. */
    @Test
    public void thePageLineRunsAlongTheBottomBorderAndItsLitStretchTravelsWithTheSwipe() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(6f, 354f, 48f, 116f, 40f, 6f, 2, 6, 2f);
        assertEquals(3, g.pages);
        g.followCorner(26f, 4f, 2f);
        assertEquals(g.deckBottom - AppDeckLayout.BORDER_DP * 2f / 2f, g.pageLineY, EPS);
        assertEquals("clear of the corner", g.plateLeft + g.radiusPx, g.pageLineLeft(), EPS);
        assertEquals("to the other corner", g.deckRight - g.radiusPx, g.litLeft(2f) + g.pageStretch(), EPS);
        assertEquals(g.pageLineLeft() + 0.5f * g.pageStretch(), g.litLeft(0.5f), EPS);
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
        one.place(0f, 240f, 0f, 68f, 40f, 6f, 0, 0, 12, 1f, 0, 1);
        AppDeckLayout.Geometry two = new AppDeckLayout.Geometry();
        two.place(0f, 240f, 0f, 112f, 40f, 6f, 0, 0, 12, 1f, 0, 2);
        assertEquals(1, one.rows);
        assertEquals(2, two.rows);
        assertEquals("the icons keep their size", one.iconDensity, two.iconDensity, EPS);
        assertEquals(one.perRow, two.perRow);
        assertEquals(2 * one.perPage, two.perPage);
        assertEquals(one.targetPx, two.targetPx, EPS);
        assertTrue(two.rowPx >= AppDeckLayout.ICON_DP + AppDeckLayout.ROW_AIR_DP);
        // The second row starts under the first slot, one row down.
        assertEquals(two.slotLeft(0), two.slotLeft(two.perRow), EPS);
        assertEquals(two.rowPx, two.slotCentreY(two.perRow) - two.slotCentreY(0), EPS);
        assertEquals(two.slotCentreY(0), two.slotCentreY(two.perRow - 1), EPS);
        // A carried app over the second row's second target is over that slot; past a row's end is the next row's start.
        assertEquals(two.perRow + 1, two.slotAt(two.slotLeft(1) + 1f, two.slotCentreY(two.perRow)));
        assertEquals(two.perRow, two.slotAt(two.deckRight - 0.5f, two.slotCentreY(0)));
        assertEquals(0f, two.slotRatioAt(two.deckRight + 50f), EPS);
    }

    /** The Icon size decides the rows: two of them while they stand in the lines, then one of bigger icons. */
    @Test
    public void iconsTooBigForTwoRowsStandInOne() {
        // Two 44 dp lines: 84 dp inside, 42 a row, so an icon of 39 dp with its air.
        AppDeckLayout.Geometry two = tall(38f / 34f);
        assertEquals(2, two.rows);
        AppDeckLayout.Geometry one = tall(40f / 34f);
        assertEquals(1, one.rows);
        assertEquals((one.deckTop + one.deckBottom) / 2f, one.slotCentreY(0), EPS);
        AppDeckLayout.Geometry most = tall(AppDeckLayout.MOST_ICON_SCALE);
        assertEquals("twice today's, past anything one line holds", 68f, most.iconDensity * 34f, 0.01f);
    }

    /** A deck two 44 dp lines tall, 400 dp wide, of twelve apps with neither reflection. */
    private static AppDeckLayout.Geometry tall(float iconScale) {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.iconScale = iconScale;
        g.reflection = false;
        g.place(0f, 400f, 0f, 88f, 40f, 6f, 0, 0, 12, 1f, 0, 2);
        return g;
    }

    /** Apps that fit one row of a tall deck stand in one row in its middle; the rows in use share the height. */
    @Test
    public void aTallDeckWithFewAppsUsesOnlyTheRowsItNeeds() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(0f, 240f, 0f, 112f, 40f, 6f, 0, 0, 3, 1f, 0, 2);
        assertEquals(2, g.rows);
        assertEquals(1, g.rowsShown);
        assertEquals((g.deckTop + g.deckBottom) / 2f, g.slotCentreY(0), EPS);
        g.place(0f, 240f, 0f, 112f, 40f, 6f, 0, 0, g.perRow + 1, 1f, 0, 2);
        assertEquals(2, g.rowsShown);
        assertEquals(1, g.pages);
    }

    /**
     * A pin parted off a row's end goes to the next row's start: back across the row and one row
     * down; one parted off the page's last slot stands after it, in its row.
     */
    @Test
    public void aPinPartedAtARowsEndMovesToTheNextRowsStart() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(0f, 240f, 0f, 112f, 40f, 6f, 0, 0, 40, 1f, 0, 2);
        int perRow = g.perRow;
        assertEquals(-(perRow - 1) * g.targetPx, g.shiftAcross(perRow - 1, 1), EPS);
        assertEquals(g.rowPx, g.shiftDown(perRow - 1, 1), EPS);
        assertEquals("inside a row a parting is one target across", g.targetPx, g.shiftAcross(0, 1), EPS);
        assertEquals(0f, g.shiftDown(0, 1), EPS);
        assertEquals(g.targetPx, g.shiftAcross(g.perPage - 1, 1), EPS);
        assertEquals(0f, g.shiftDown(g.perPage - 1, 1), EPS);
        assertEquals(0f, g.shiftAcross(3, 0), EPS);
    }

    /** Nothing pinned, nothing most used and no cell before the apps: the deck is empty and draws nothing. */
    @Test
    public void aDeckWithNothingInItIsEmpty() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(0f, 400f, 0f, 68f, 40f, 6f, 0, 0, 1f);
        assertTrue(g.isEmpty());
        g.place(0f, 400f, 0f, 68f, 40f, 6f, 0, 1, 1f);
        assertFalse(g.isEmpty());
        g.place(0f, 400f, 0f, 68f, 40f, 6f, 0, 1, 0, 0);
        assertFalse("the drawer's cell before the apps", g.isEmpty());
    }

    @Test
    public void theToolsPillGlyphsStandOnTheCapsulesCentre() {
        for (float density : new float[] {1f, 2.625f, 3.5f}) {
            AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
            float row = 68f * density;
            g.place(0f, 400f * density, 0f, row, 40f * density, 6f * density, 2, 40, density);
            float capsuleCentre = (g.deckTop + g.deckBottom) / 2f;
            assertEquals(capsuleCentre, g.pillCentreY(), EPS);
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

    /** The largest icon on {@code g}, in dp. */
    private static float largest(AppDeckLayout.Geometry g) {
        return g.largestIconScale * AppDeckLayout.ICON_DP;
    }

    /** {@link #deck} of four apps with the container and the reflection as given. */
    private static AppDeckLayout.Geometry dressed(boolean container, boolean reflection, float iconScale) {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.container = container;
        g.reflection = reflection;
        g.iconScale = iconScale;
        g.place(0f, 400f, 0f, 68f, 40f, 6f, 0, 0, 4, 1f, 0);
        return g;
    }

    /** The row is 64 dp inside: what is switched off leaves its room to the icon. */
    @Test
    public void theLargestIconTakesTheRoomOfWhatIsSwitchedOff() {
        assertEquals(64f - 3f - 13f, largest(dressed(true, true, 1f)), EPS);
        assertEquals(64f - 2f * 3f, largest(dressed(true, false, 1f)), EPS);
        assertEquals(64f - 1.5f - 13f, largest(dressed(false, true, 1f)), EPS);
        assertEquals(64f - 2f * 1.5f, largest(dressed(false, false, 1f)), EPS);
    }

    /** The largest icon with a reflection stands above the middle, its reflection's room under it; today's stays in it. */
    @Test
    public void aReflectionLiftsOnlyAnIconThatNeedsItsRoom() {
        AppDeckLayout.Geometry most = dressed(true, true, 2f);
        float radius = most.iconDensity * 34f / 2f;
        assertEquals(most.deckTop + 3f, most.iconCentreY - radius, 0.01f);
        assertEquals(most.deckBottom - 13f, most.iconCentreY + radius, 0.01f);
        assertEquals(34f, dressed(true, true, 1f).iconCentreY, EPS);
    }

    /** A phone's Dock, 376 dp across, with no reflection: the icons that share its width at their largest. */
    private static AppDeckLayout.Geometry phone(int apps, int gapDp) {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.reflection = false;
        g.iconScale = AppDeckLayout.MOST_ICON_SCALE;
        g.gapDp = gapDp;
        g.place(0f, 376f, 0f, 68f, 40f, 6f, 0, 0, apps, 1f, 0);
        return g;
    }

    @Test
    public void theLargestIconsShareTheScreensWidthBeforeAnAppLeavesThePage() {
        assertEquals("five have room for the row's whole height", 58f, largest(phone(5, AppDeckLayout.GAP_AUTO)), EPS);
        AppDeckLayout.Geometry six = phone(6, AppDeckLayout.GAP_AUTO);
        assertEquals("a sixth takes a little from each", 368f / 6f - 6f, largest(six), EPS);
        assertEquals(1, six.pages);
        AppDeckLayout.Geometry eight = phone(8, AppDeckLayout.GAP_AUTO);
        assertEquals("eight would shrink too far: six a page", largest(six), largest(eight), EPS);
        assertEquals(6, eight.perPage);
        assertEquals(2, eight.pages);
        // A set gap is kept, and what it saves goes to the icons.
        AppDeckLayout.Geometry packed = phone(6, 4);
        assertEquals((376f - 2f * 7f + 4f) / 6f - 4f, largest(packed), EPS);
        assertEquals(1, packed.pages);
    }

    /** Fewer apps a page grow the icons: the stepper still counts back up to what the page held. */
    @Test
    public void appsPerPageStepsBackUpAtTheLargestSize() {
        for (int widthDp = 200; widthDp <= 460; widthDp++) {
            AppDeckLayout.Geometry auto = largestOf(widthDp, 14, 0, AppDeckLayout.GAP_AUTO, 0);
            int fewer = AppDeckLayout.stepPerPage(0, -1, auto.capacity);
            AppDeckLayout.Geometry stepped = largestOf(widthDp, 14, fewer, AppDeckLayout.GAP_AUTO, 0);
            assertEquals(widthDp + " dp", fewer, stepped.perPage);
            assertEquals(widthDp + " dp", auto.capacity, AppDeckLayout.stepPerPage(fewer, 1, stepped.capacity));
        }
    }

    /** An icon shrinks only for an app that then has its place: at a set gap its margins grow as it shrinks. */
    @Test
    public void anIconGivesUpNoSizeForAnAppThatStillDoesNotFit() {
        AppDeckLayout.Geometry two = largestOf(169, 3, 0, 16, 0);
        assertEquals(2, two.perPage);
        assertEquals(largest(largestOf(169, 2, 0, 16, 0)), largest(two), EPS);
    }

    /** An app carried over a row its icons fill: they make the room they will have once it is let go. */
    @Test
    public void aCarriedAppFindsItsPlaceAmongTheLargestIcons() {
        AppDeckLayout.Geometry five = largestOf(376, 5, 0, AppDeckLayout.GAP_AUTO, 1);
        five.spread(6);
        assertEquals(6, five.cells);
        assertEquals(largest(largestOf(376, 6, 0, AppDeckLayout.GAP_AUTO, 0)), largest(five), EPS);
    }

    private static AppDeckLayout.Geometry largestOf(int widthDp, int apps, int wanted, int gapDp, int arriving) {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.reflection = gapDp == 16;
        g.iconScale = AppDeckLayout.MOST_ICON_SCALE;
        g.gapDp = gapDp;
        g.arriving = arriving;
        g.place(0f, widthDp, 0f, gapDp == 16 ? 65f : 68f, 40f, 6f, 0, 0, apps, 1f, wanted);
        return g;
    }

    /** The search matches come and go as you type: their largest icon is a full page's, one match or many. */
    @Test
    public void aFullPagesSizeDoesNotFollowTheCount() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.reflection = false;
        g.fullPage = true;
        g.place(0f, 376f, 0f, 68f, 40f, 6f, 0, 0, 1, 1f, 0);
        assertEquals(largest(phone(8, AppDeckLayout.GAP_AUTO)), largest(g), EPS);
    }

    /** A row too short for today's icon, or too narrow for one with its gap, keeps today's icon. */
    @Test
    public void noRowTakesTodaysIconAway() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(0f, 400f, 0f, 38f, 40f, 6f, 0, 0, 4, 1f, 0);
        assertEquals(34f, largest(g), EPS);
        assertEquals((g.deckTop + g.deckBottom) / 2f, g.iconCentreY, EPS);
        g.place(0f, 60f, 0f, 68f, 40f, 6f, 0, 0, 4, 1f, 0);
        assertEquals("one app in a narrow item, at its size", 1, g.perPage);
        assertTrue(largest(g) >= 34f);
    }

    @Test
    public void smallerIconsKeepTheTouchTargetsSoAutoHoldsNoMoreApps() {
        assertEquals(deck(12, 0, 1f, AppDeckLayout.GAP_AUTO).perPage,
            deck(12, 0, 0.7f, AppDeckLayout.GAP_AUTO).perPage);
        assertEquals(0.7f, deck(12, 0, 0.7f, AppDeckLayout.GAP_AUTO).iconDensity(1f), EPS);
    }

    @Test
    public void biggerIconsInAutoTakeWiderTargets() {
        // 400 dp less 8 dp of padding: eight 44 dp targets at 100%, seven of a 45 dp icon and its 6 dp gap.
        assertEquals(8, deck(12, 0, 1f, AppDeckLayout.GAP_AUTO).perPage);
        assertEquals(7, deck(12, 0, 45f / 34f, AppDeckLayout.GAP_AUTO).perPage);
    }
}
