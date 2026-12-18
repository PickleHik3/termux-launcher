package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TitleBarTest {

    private static final float D = 2f;

    @Test public void theBarIs18dpFlushWithTheTop() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, TitleBar.barPx(D, 1f), false);
        assertEquals(0f, bar.top, 0f);
        assertEquals(36f, bar.bottom, 0f);
        assertEquals(0f, bar.left, 0f);
        assertEquals(400f, bar.right, 0f);
        assertEquals("the content edge", 36f, TitleBar.contentEdgeY(bar, false), 0f);
    }

    @Test public void atTheBottomTheBarIsFlushWithTheBottomEdge() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, TitleBar.barPx(D, 1f), true);
        assertEquals(264f, bar.top, 0f);
        assertEquals(300f, bar.bottom, 0f);
        assertEquals(264f, TitleBar.contentEdgeY(bar, true), 0f);
    }

    @Test public void theTintEasesOutAcrossTheBarsSideBesideTheContent() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, TitleBar.barPx(D, 1f), false);
        TitleBar.Box fade = TitleBar.seamFade(bar, false, D);
        assertEquals("ends at the content", 36f, fade.bottom, 0f);
        assertEquals(36f - TitleBar.SEAM_FADE_DP * D, fade.top, 0f);
        assertEquals(0f, fade.left, 0f);
        assertEquals(400f, fade.right, 0f);

        TitleBar.Box low = TitleBar.bar(400f, 300f, TitleBar.barPx(D, 1f), true);
        TitleBar.Box lowFade = TitleBar.seamFade(low, true, D);
        assertEquals("a bottom bar's begins at the content", 264f, lowFade.top, 0f);
        assertEquals(264f + TitleBar.SEAM_FADE_DP * D, lowFade.bottom, 0f);
    }

    @Test public void theFadeNeverTakesMoreThanHalfTheBar() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, 10f, false);
        TitleBar.Box fade = TitleBar.seamFade(bar, false, D);
        assertEquals(5f, fade.height(), 0f);
        assertEquals(0f, TitleBar.seamFade(TitleBar.bar(400f, 0f, 36f, false), false, D).height(), 0f);
    }

    @Test public void theBarGrowsWithTheFontScaleUpToItsCap() {
        assertEquals(36f, TitleBar.barPx(D, 0.8f), 0f);
        assertEquals(18f * 1.2f * D, TitleBar.barPx(D, 1.2f), 0.001f);
        assertEquals(18f * TitleBar.TEXT_SCALE_CAP * D, TitleBar.barPx(D, 2f), 0.001f);
    }

    @Test public void thePillIsCentredInTheBarAsFarFromTheRightAsTheNameFromTheLeft() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, 36f, false);
        TitleBar.Box pill = TitleBar.pill(400f, bar, 0f, D);
        assertEquals(bar.centerY(), pill.centerY(), 0.001f);
        assertEquals(400f - TitleBar.NAME_PAD_DP * D, pill.right, 0.001f);
        assertEquals(TitleBar.PILL_WIDTH_DP * D, pill.width(), 0.001f);
    }

    @Test public void aRoundCornerPushesThePillInByItsCurveAtThePillsTop() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, 36f, false);
        float square = TitleBar.pill(400f, bar, 0f, D).right;
        // A 26dp corner curves in about 9.4dp at the pill's top, 6dp down: the pill keeps its 8dp beyond that.
        float round = TitleBar.pill(400f, bar, 52f, D).right;
        float top = (36f - TitleBar.PILL_HEIGHT_DP * D) / 2f;
        float curve = 52f - (float) Math.sqrt(52f * 52f - (52f - top) * (52f - top));
        assertEquals(square - (float) Math.ceil(curve), round, 0.001f);
    }

    @Test public void thePillAtTheBottomSitsInTheBottomBar() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, 36f, true);
        TitleBar.Box pill = TitleBar.pill(400f, bar, 0f, D);
        assertEquals(282f, pill.centerY(), 0.001f);
    }

    @Test public void thePillTakesPressesBesideItToTheFramesRight() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, 36f, false);
        TitleBar.Box pill = TitleBar.pill(400f, bar, 0f, D);
        TitleBar.Box touch = TitleBar.pillTouch(400f, bar, pill, D);
        assertEquals(pill.left - TitleBar.PILL_REACH_DP * D, touch.left, 0.001f);
        assertEquals(400f, touch.right, 0f);
        assertEquals(bar.top, touch.top, 0f);
        assertEquals(bar.bottom, touch.bottom, 0f);
    }

    @Test public void theNameRoomEndsShortOfThePill() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, 36f, false);
        TitleBar.Box touch = TitleBar.pillTouch(400f, bar, TitleBar.pill(400f, bar, 0f, D), D);
        float lead = TitleBar.leadPx(36f, 0f, 24f, D);
        assertEquals(TitleBar.NAME_PAD_DP * D, lead, 0f);
        assertEquals(touch.left - TitleBar.ROOM_GAP_DP * D - lead, TitleBar.roomPx(lead, touch, D), 0.001f);
    }

    @Test public void onARoundCornerTheIconKeepsItsRoomFromTheCurveAsThePillDoes() {
        float bar = 18f * D;
        float icon = 12f * D;
        float corner = 24f * D;
        float iconTop = (bar - icon) / 2f;
        float lead = TitleBar.leadPx(bar, corner, icon, D);
        // Where the corner's curve is at the icon's top: the icon starts the name's room in from it.
        float rise = corner - iconTop;
        float curve = corner - (float) Math.sqrt(corner * corner - rise * rise);
        assertEquals(curve + TitleBar.NAME_PAD_DP * D, lead, 1f);
        // The same rule the pill keeps from the right, at the pill's own top.
        float pillTop = (bar - TitleBar.PILL_HEIGHT_DP * D) / 2f;
        float pillRise = corner - pillTop;
        float pillCurve = corner - (float) Math.sqrt(corner * corner - pillRise * pillRise);
        assertEquals(pillCurve + TitleBar.NAME_PAD_DP * D, TitleBar.pillPadPx(bar, corner, D), 1f);
    }

    @Test public void theButtonsFloatUnderTheBarRightAlignedUnderThePill() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, 36f, false);
        TitleBar.Box pill = TitleBar.pill(400f, bar, 0f, D);
        TitleBar.Box buttons = TitleBar.buttons(400f, bar, pill, D, false);
        assertEquals(pill.right, buttons.right, 0f);
        assertEquals(bar.bottom + TitleBar.FLOAT_GAP_DP * D, buttons.top, 0f);
        assertEquals(TitleBar.BUTTON_DP * D, buttons.height(), 0f);
        assertEquals(4 * 30f * D + 3 * TitleBar.BUTTON_GAP_DP * D, buttons.width(), 0.001f);
    }

    @Test public void atTheBottomTheButtonsFloatAboveTheBar() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, 36f, true);
        TitleBar.Box pill = TitleBar.pill(400f, bar, 0f, D);
        TitleBar.Box buttons = TitleBar.buttons(400f, bar, pill, D, true);
        assertEquals(bar.top - TitleBar.FLOAT_GAP_DP * D, buttons.bottom, 0f);
        assertEquals(pill.right, buttons.right, 0f);
    }

    /** A Float's buttons stand outside it, above its bar, where its room has space for them. */
    @Test public void aFloatsButtonsStandAboveItsBarWhereTheRoomHasSpace() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, 36f, false);
        TitleBar.Box pill = TitleBar.pill(400f, bar, 0f, D);
        TitleBar.Box inside = TitleBar.buttons(400f, bar, pill, D, false);
        TitleBar.Box placed = TitleBar.outsideWhereRoom(inside, bar, D, false, -200f, 900f);
        assertEquals(bar.top - TitleBar.FLOAT_GAP_DP * D, placed.bottom, 0f);
        assertEquals(inside.left, placed.left, 0f);
        assertEquals(inside.right, placed.right, 0f);
    }

    @Test public void aFloatAtTheTopOfItsRoomKeepsItsButtonsInside() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, 36f, false);
        TitleBar.Box pill = TitleBar.pill(400f, bar, 0f, D);
        TitleBar.Box inside = TitleBar.buttons(400f, bar, pill, D, false);
        // Only a little room above the frame: less than the buttons and their gap.
        assertSame(inside, TitleBar.outsideWhereRoom(inside, bar, D, false, -10f, 900f));
    }

    @Test public void aBarAtTheBottomPutsAFloatsButtonsBelowIt() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, 36f, true);
        TitleBar.Box pill = TitleBar.pill(400f, bar, 0f, D);
        TitleBar.Box inside = TitleBar.buttons(400f, bar, pill, D, true);
        TitleBar.Box placed = TitleBar.outsideWhereRoom(inside, bar, D, true, -200f, 900f);
        assertEquals(bar.bottom + TitleBar.FLOAT_GAP_DP * D, placed.top, 0f);
        assertSame("no room below: inside", inside,
            TitleBar.outsideWhereRoom(inside, bar, D, true, -200f, 310f));
    }

    @Test public void withNoRoomGivenTheButtonsStayInside() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, 36f, false);
        TitleBar.Box pill = TitleBar.pill(400f, bar, 0f, D);
        TitleBar.Box inside = TitleBar.buttons(400f, bar, pill, D, false);
        assertSame(inside, TitleBar.outsideWhereRoom(inside, bar, D, false, Float.NaN, Float.NaN));
    }

    @Test public void aNarrowFrameKeepsTheButtonsInsideItsLeft() {
        float width = TitleBar.buttonsWidthPx(D) + 4f;
        TitleBar.Box bar = TitleBar.bar(width, 300f, 36f, false);
        TitleBar.Box pill = TitleBar.pill(width, bar, 0f, D);
        TitleBar.Box buttons = TitleBar.buttons(width, bar, pill, D, false);
        assertTrue(buttons.left >= 0f);
        assertEquals(TitleBar.buttonsWidthPx(D), buttons.width(), 0.001f);
    }

    @Test public void aTabsClosePillFloatsUnderTheTabInsideTheFrame() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, 36f, false);
        TitleBar.Box close = TitleBar.closePill(100f, 200f, 400f, bar, D, false);
        assertEquals(150f, close.centerX(), 0.001f);
        assertEquals(bar.bottom + TitleBar.FLOAT_GAP_DP * D, close.top, 0f);
        assertEquals(TitleBar.BUTTON_DP * D, close.width(), 0f);
        TitleBar.Box edge = TitleBar.closePill(0f, 10f, 400f, bar, D, false);
        assertEquals(0f, edge.left, 0f);
        TitleBar.Box below = TitleBar.closePill(100f, 200f, 400f, TitleBar.bar(400f, 300f, 36f, true), D, true);
        assertEquals(264f - TitleBar.FLOAT_GAP_DP * D, below.bottom, 0f);
    }

    @Test public void aTabHoldsToItsRowUntilPulledPastTheTear() {
        float tear = TitleBar.tearPx(D);
        assertEquals(48f, tear, 0f);
        assertFalse(TitleBar.tears(47f, tear));
        assertTrue(TitleBar.tears(48f, tear));
        assertTrue(TitleBar.tears(-60f, tear));
        assertEquals(5f, TitleBar.held(20f, tear), 0.001f);
        assertEquals("it never shows more than its stickiness", tear * TitleBar.STICK,
            TitleBar.held(400f, tear), 0.001f);
        assertEquals(-tear * TitleBar.STICK, TitleBar.held(-400f, tear), 0.001f);
    }

    @Test public void aSlideReordersBesideTheTabAtItsSlot() {
        assertNull("its own slots keep it", TitleBar.reorder(1, 1, 3));
        assertNull(TitleBar.reorder(1, 2, 3));
        assertArrayEquals(new int[] {0, 1}, TitleBar.reorder(1, 0, 3));
        assertArrayEquals(new int[] {2, 0}, TitleBar.reorder(0, 3, 3));
        assertArrayEquals(new int[] {1, 0}, TitleBar.reorder(0, 2, 3));
        assertNull(TitleBar.reorder(0, 5, 3));
    }

    @Test public void aFingerNearARowEndScrollsItTowardThatEnd() {
        assertEquals(0f, TitleBar.edgeScrollStepPx(200f, 10f, 390f, D), 0f);
        assertTrue(TitleBar.edgeScrollStepPx(20f, 10f, 390f, D) < 0f);
        assertTrue(TitleBar.edgeScrollStepPx(380f, 10f, 390f, D) > 0f);
        assertEquals("past the end it is fastest", TitleBar.EDGE_SCROLL_STEP_DP * D,
            TitleBar.edgeScrollStepPx(500f, 10f, 390f, D), 0.001f);
        assertTrue("closer is faster", TitleBar.edgeScrollStepPx(385f, 10f, 390f, D)
            > TitleBar.edgeScrollStepPx(350f, 10f, 390f, D));
    }

    @Test public void theButtonsGrowOutOfThePillsBox() {
        TitleBar.Box pill = new TitleBar.Box(300f, 15f, 348f, 27f);
        TitleBar.Box slab = new TitleBar.Box(200f, 40f, 400f, 92f);
        float[] g = TitleBar.growFrom(pill, slab);
        assertEquals(48f / 200f, g[0], 0.0001f);
        assertEquals(12f / 52f, g[1], 0.0001f);
        // Scaled about the slab's corner and shifted, the slab covers the pill.
        assertEquals(pill.left, slab.left + g[2], 0.001f);
        assertEquals(pill.top, slab.top + g[3], 0.001f);
        assertEquals(pill.right, slab.left + g[2] + slab.width() * g[0], 0.001f);
    }

    @Test
    public void theLitTabTakesThePanesCornerCappedByHalfItsHeight() {
        assertEquals(10f, TitleBar.litRadiusPx(10f, 36f), 0.001f);
        assertEquals("a corner past half the height is a capsule", 18f, TitleBar.litRadiusPx(52f, 36f), 0.001f);
        assertEquals("a square window gives a square tab", 0f, TitleBar.litRadiusPx(0f, 36f), 0.001f);
    }

    @Test
    public void thePillReserveRunsFromItsReachToTheFramesEnd() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, 36f, false);
        TitleBar.Box pill = TitleBar.pill(400f, bar, 20f, D);
        TitleBar.Box touch = TitleBar.pillTouch(400f, bar, pill, D);
        float reserve = TitleBar.pillReservePx(400f, touch, D);
        assertEquals(400f - touch.left + TitleBar.ROOM_GAP_DP * D, reserve, 0.001f);
        assertTrue("the pill is inside the reserved end", 400f - reserve <= pill.left);
    }

    @Test
    public void aTabsControlsAreOneRowCentredUnderItAndKeptInsideTheFrame() {
        TitleBar.Box bar = TitleBar.bar(400f, 300f, 36f, false);
        TitleBar.Box row = TitleBar.tabControls(100f, 200f, 400f, bar, D, false, 3);
        assertEquals(TitleBar.buttonsWidthPx(D, 3), row.width(), 0.001f);
        assertEquals(150f, row.centerX(), 0.001f);
        TitleBar.Box edge = TitleBar.tabControls(0f, 10f, 400f, bar, D, false, 3);
        assertEquals(0f, edge.left, 0.001f);
    }
}
