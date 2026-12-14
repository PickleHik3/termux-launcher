package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Test;

/**
 * The grid sizes a wall can hold: no cell under 55 dp either way, inside the settings range, with
 * Home's Margin as the rim round the grid.
 */
public class WidgetGridCapsTest {

    /** Home's Margin as a new install seeds it. */
    private static final float SEEDED_MARGIN_DP = TERMUX_APP.DEFAULT_SURFACE_GLOBAL_SIDE_GAP;

    @Test
    public void pongsPortraitWallHoldsSixColumnsFlushAndFiveAtTheSeededMargin() {
        // 1014 x 1766 px at 2.625 px/dp: a 386 x 673 dp wall.
        WidgetGridCaps flush = WidgetGridCaps.forWallPx(1014, 1766, 2.625f, 0f);
        assertEquals(6, flush.maxColumns);
        assertEquals(10, flush.maxRows);
        WidgetGridCaps seeded = WidgetGridCaps.forWallPx(1014, 1766, 2.625f, SEEDED_MARGIN_DP);
        assertEquals(5, seeded.maxColumns);
        assertEquals(10, seeded.maxRows);
    }

    /** A 360 x 640 dp phone at no Margin, the seeded 12 dp and the slider's 48 dp maximum. */
    @Test
    public void aWiderMarginLowersTheCapsOnANarrowPhone() {
        WidgetGridCaps none = WidgetGridCaps.forWall(360f, 640f, 0f);
        assertEquals(5, none.maxColumns);   // (360 + 8) / 63 = 5.8
        assertEquals(10, none.maxRows);     // (640 + 8) / 63 = 10.3
        WidgetGridCaps seeded = WidgetGridCaps.forWall(360f, 640f, 12f);
        assertEquals(5, seeded.maxColumns); // (360 - 24 + 8) / 63 = 5.5
        assertEquals(9, seeded.maxRows);    // (640 - 24 + 8) / 63 = 9.9
        WidgetGridCaps widest = WidgetGridCaps.forWall(360f, 640f, 48f);
        assertEquals(4, widest.maxColumns); // (360 - 96 + 8) / 63 = 4.3
        assertEquals(8, widest.maxRows);    // (640 - 96 + 8) / 63 = 8.8
        assertEquals("a five-column grid is held to four, never cut", 4,
            widest.clampColumns(5));
        assertEquals(4, GridSizeWheelPolicy.columns(widest).maximum());
    }

    @Test
    public void aNegativeMarginCountsAsNone() {
        assertEquals(WidgetGridCaps.forWall(360f, 640f, 0f),
            WidgetGridCaps.forWall(360f, 640f, -5f));
    }

    @Test
    public void aCapNeverLeavesACellUnderTheFloorByMoreThanRounding() {
        for (float edge : new float[] {0f, 12f, 48f}) {
            for (float wall = 100f + 2f * edge; wall <= 1200f; wall += 7f) {
                int n = WidgetGridCaps.maxCells(wall, edge, 1, 100);
                float cell = (wall - 2f * edge - WidgetGridMetrics.GAP_DP * (n - 1)) / n;
                assertTrue("wall " + wall + " edge " + edge,
                    n == 1 || cell >= WidgetGridCaps.MIN_CELL_DP);
                float next = (wall - 2f * edge - WidgetGridMetrics.GAP_DP * n) / (n + 1);
                assertTrue("one more would be too small at " + wall + " edge " + edge,
                    next < WidgetGridCaps.MIN_CELL_DP);
            }
        }
    }

    @Test
    public void aTinyWallStillGetsTheSettingsFloor() {
        WidgetGridCaps caps = WidgetGridCaps.forWall(90f, 90f, 48f);
        assertEquals(TERMUX_APP.MIN_APP_LAUNCHER_WIDGET_GRID_COLUMNS, caps.maxColumns);
        assertEquals(TERMUX_APP.MIN_APP_LAUNCHER_WIDGET_GRID_ROWS, caps.maxRows);
    }

    @Test
    public void aHugeWallStopsAtTheSettingsCeiling() {
        WidgetGridCaps caps = WidgetGridCaps.forWall(5000f, 5000f, SEEDED_MARGIN_DP);
        assertEquals(TERMUX_APP.MAX_APP_LAUNCHER_WIDGET_GRID_COLUMNS, caps.maxColumns);
        assertEquals(TERMUX_APP.MAX_APP_LAUNCHER_WIDGET_GRID_ROWS, caps.maxRows);
    }

    @Test
    public void anUnmeasuredWallIsTheSettingsRangeAlone() {
        assertEquals(WidgetGridCaps.unbounded(), WidgetGridCaps.forWall(0f, 600f, 12f));
        assertEquals(WidgetGridCaps.unbounded(), WidgetGridCaps.forWallPx(100, 100, 0f, 12f));
        assertEquals(TERMUX_APP.MAX_APP_LAUNCHER_WIDGET_GRID_COLUMNS,
            WidgetGridCaps.unbounded().maxColumns);
    }

    @Test
    public void landscapeSwapsWhatEachAxisCanHold() {
        WidgetGridCaps landscape = WidgetGridCaps.forWall(673f, 386f, 0f);
        // Ten fit, under the settings range's own ceiling (12).
        assertEquals(10, landscape.maxColumns);
        assertEquals(6, landscape.maxRows);
    }

    @Test
    public void clampsStayInsideTheFloorAndTheCap() {
        WidgetGridCaps caps = WidgetGridCaps.forWall(386f, 673f, 0f);
        assertEquals(6, caps.clampColumns(8));
        assertEquals(10, caps.clampRows(12));
        assertEquals(TERMUX_APP.MIN_APP_LAUNCHER_WIDGET_GRID_COLUMNS, caps.clampColumns(0));
        assertEquals(4, caps.clampColumns(4));
    }

    @Test
    public void theWheelsOfferNothingAboveTheCap() {
        WidgetGridCaps caps = WidgetGridCaps.forWall(386f, 673f, 0f);
        assertEquals(6, GridSizeWheelPolicy.columns(caps).maximum());
        assertEquals(10, GridSizeWheelPolicy.rows(caps).maximum());
        assertEquals(6, GridSizeWheelPolicy.columns(caps).clamp(8));
        assertEquals(TERMUX_APP.MIN_APP_LAUNCHER_WIDGET_GRID_COLUMNS,
            GridSizeWheelPolicy.columns(caps).minimum());
    }
    /**
     * The emulator's 411 dp portrait wall at a 48 dp Margin (2026-10-18 check). The Home page
     * reaches the wall's edges and the rim is the whole Margin, so the caps are worked out on the
     * width the cells really get: 411 - 2 x 48 = 315 dp of cells and gaps, five columns of 55 dp
     * with four 8 dp gaps. The page used to stand in the opening's Margin too, a grid 96 dp
     * narrower, whose caps lost a column it had room for on screen.
     */
    /**
     * Pong (411 x 918 dp, a 32 dp status bar) at a 12 dp Margin, 2026-11-02. Upright the
     * configuration reports 411 x 870 dp; turned, 870 x 379 dp, its short side less the status
     * bar. Worked out from what the configuration reports, the turned caps lost a column (379 dp
     * holds five) and the wall reflowed onto new pages. The screen remembered upright gives the
     * turned wall the upright caps to the column and the row.
     */
    @Test
    public void pongTurnedHasTheCapsItHasUpright() {
        long key = WidgetGridCaps.PortraitScreen.key(379, 420);
        WidgetGridCaps.PortraitScreen upright = new WidgetGridCaps.PortraitScreen(411f, 870f, 32f, key);
        WidgetGridCaps.PortraitScreen turned = new WidgetGridCaps.PortraitScreen(870f, 379f, 32f, key);
        WidgetGridCaps portrait = WidgetGridCaps.forPortraitWall(
            WidgetGridCaps.PortraitScreen.resolve(true, upright, null, upright), 12f);
        assertEquals("upright as before", WidgetGridCaps.forPortraitWall(411f, 870f, 32f, 12f),
            portrait);
        assertEquals(6, portrait.maxColumns);
        assertEquals("the turned configuration alone loses a column", 5,
            WidgetGridCaps.forPortraitWall(870f, 379f, 32f, 12f).maxColumns);

        WidgetGridCaps landscape = WidgetGridCaps.forPortraitWall(
            WidgetGridCaps.PortraitScreen.resolve(false, turned, upright, turned), 12f);
        assertEquals(portrait, landscape);
        assertEquals(6, landscape.maxColumns);
        assertEquals(portrait.maxRows, landscape.maxRows);
    }

    /** A screen remembered on another display size is not used; the reckoning stands in. */
    @Test
    public void aRememberedScreenIsOnlyUsedOnTheSameScreen() {
        WidgetGridCaps.PortraitScreen upright = new WidgetGridCaps.PortraitScreen(411f, 870f, 32f,
            WidgetGridCaps.PortraitScreen.key(379, 420));
        WidgetGridCaps.PortraitScreen turned = new WidgetGridCaps.PortraitScreen(700f, 340f, 32f,
            WidgetGridCaps.PortraitScreen.key(340, 480));
        WidgetGridCaps.PortraitScreen reckoned = new WidgetGridCaps.PortraitScreen(372f, 650f, 32f,
            WidgetGridCaps.PortraitScreen.key(340, 480));
        assertEquals(reckoned,
            WidgetGridCaps.PortraitScreen.resolve(false, turned, upright, reckoned));
        assertEquals(reckoned, WidgetGridCaps.PortraitScreen.resolve(false, turned, null, reckoned));
        assertEquals(turned, WidgetGridCaps.PortraitScreen.resolve(true, turned, upright, reckoned));
    }

    @Test
    public void aWideMarginIsPaidOnceOnTheEmulatorsWall() {
        assertEquals(5, WidgetGridCaps.forWall(411f, 760f, 48f).maxColumns);
        assertEquals("the double inset's caps", 3,
            WidgetGridCaps.forWall(411f - 2f * 48f, 760f, 48f).maxColumns);
    }

    /** ADR 0020 §13: landscape's own grid is capped by the turned walls, from the same screen. */
    @Test
    public void landscapeCapsAreTheTurnedPhonesWallsWithTheSideBarAtTheLargestStep() {
        float w = 411f, h = 860f, status = 24f;
        WidgetGridCaps turned = WidgetGridCaps.forLandscapeWall(w, h, status, SEEDED_MARGIN_DP);
        float[] walls = WidgetOrientationCells.wallsDp(new WidgetOrientationCells.Geometry(w, h,
            status, WidgetGridCaps.largestIconStepDp(), SEEDED_MARGIN_DP, 1, 1, 1f));
        assertEquals(WidgetGridCaps.forWall(walls[2], walls[3], SEEDED_MARGIN_DP), turned);
        WidgetGridCaps upright = WidgetGridCaps.forPortraitWall(w, h, status, SEEDED_MARGIN_DP);
        assertTrue("wider turned", turned.maxColumns > upright.maxColumns);
        assertTrue("shorter turned", turned.maxRows < upright.maxRows);
        // Either way round, the same screen gives the same caps.
        assertEquals(turned, WidgetGridCaps.forLandscapeWall(h, w, status, SEEDED_MARGIN_DP));
        assertEquals(turned, WidgetGridCaps.forLandscapeWall(
            new WidgetGridCaps.PortraitScreen(w, h, status, 0L), SEEDED_MARGIN_DP));
    }

    @Test
    public void aTabletTurnedKeepsItsDockAlongTheBottom() {
        float w = 800f, h = 1280f, status = 24f;
        WidgetGridCaps turned = WidgetGridCaps.forLandscapeWall(w, h, status, 0f);
        float tall = w - status
            - WidgetGridCaps.portraitDockChromeDp(WidgetGridCaps.largestIconStepDp());
        assertEquals(WidgetGridCaps.forWall(h, tall, 0f), turned);
    }
}
