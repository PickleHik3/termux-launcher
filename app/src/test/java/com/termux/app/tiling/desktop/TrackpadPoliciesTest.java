package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.tiling.TilingInput;

import org.junit.Test;

/** The Workspace Trackpad mode's small policies: the mode, the double Esc, routing, target and shape. */
public class TrackpadPoliciesTest {

    // ---- TrackpadMode ----------------------------------------------------------------------------

    @Test
    public void theModeIsOffAtStartAndToggles() {
        TrackpadMode mode = new TrackpadMode();
        assertFalse(mode.isOn());
        assertFalse(mode.isActive());
        assertTrue(mode.toggle());
        assertTrue(mode.isActive());
        assertFalse(mode.toggle());
        assertFalse(mode.isActive());
    }

    @Test
    public void homeSheetsAndNavigationSetTheModeAsideAndItResumes() {
        TrackpadMode mode = new TrackpadMode();
        mode.toggle();
        mode.setHome(true);
        assertFalse(mode.isActive());
        assertTrue("the tool stays lit", mode.isOn());
        mode.setHome(false);
        assertTrue(mode.isActive());
        mode.setSheet(true);
        assertFalse(mode.isActive());
        mode.setSheet(false);
        mode.setNavigation(true);
        assertFalse(mode.isActive());
        mode.setNavigation(false);
        assertTrue(mode.isActive());
    }

    @Test
    public void turnOffSaysWhetherItWasOn() {
        TrackpadMode mode = new TrackpadMode();
        assertFalse(mode.turnOff());
        mode.toggle();
        assertTrue(mode.turnOff());
        assertFalse(mode.isOn());
    }

    // ---- TrackpadExit ----------------------------------------------------------------------------

    @Test
    public void aSingleEscGoesToTheApp() {
        assertFalse(new TrackpadExit().esc(1000L, true));
    }

    @Test
    public void twoEscsWithinTheWindowLeave() {
        TrackpadExit exit = new TrackpadExit();
        assertFalse(exit.esc(1000L, true));
        assertTrue(exit.esc(1000L + TrackpadExit.WINDOW_MS, true));
        assertFalse("a third starts a new pair", exit.esc(1100L + TrackpadExit.WINDOW_MS, true));
    }

    @Test
    public void slowEscsOrABusyCursorOrAnotherKeyDoNotLeave() {
        TrackpadExit exit = new TrackpadExit();
        exit.esc(1000L, true);
        assertFalse(exit.esc(1001L + TrackpadExit.WINDOW_MS, true));
        exit.esc(5000L, true);
        assertFalse(exit.esc(5100L, false));
        exit.esc(9000L, true);
        exit.otherKey();
        assertFalse(exit.esc(9100L, true));
    }

    // ---- TrackpadRouting -------------------------------------------------------------------------

    @Test
    public void bodiesAndFloatsMoveTheCursorEdgesAndGapsStayDirect() {
        assertEquals(TrackpadRouting.Owner.TRACKPAD,
            TrackpadRouting.owner(true, false, TilingInput.Zone.Kind.CONTENT));
        assertEquals(TrackpadRouting.Owner.TRACKPAD,
            TrackpadRouting.owner(true, true, TilingInput.Zone.Kind.OUTER));
        assertEquals(TrackpadRouting.Owner.DIRECT,
            TrackpadRouting.owner(true, false, TilingInput.Zone.Kind.OUTER));
        assertEquals(TrackpadRouting.Owner.DIRECT,
            TrackpadRouting.owner(true, false, TilingInput.Zone.Kind.EDGE));
        assertEquals(TrackpadRouting.Owner.DIRECT,
            TrackpadRouting.owner(true, false, TilingInput.Zone.Kind.WINDOW_EDGE));
        assertEquals(TrackpadRouting.Owner.DIRECT,
            TrackpadRouting.owner(false, false, TilingInput.Zone.Kind.CONTENT));
    }

    // ---- CursorTarget ----------------------------------------------------------------------------

    /**
     * Two tiles side by side with a gap's strip between them, tile 1's pill at its top middle, and a
     * Float (strip 20, edges 10, corner 30) over both.
     */
    private static CursorTarget.Scene scene() {
        CursorTarget.Scene s = new CursorTarget.Scene();
        s.floatStripPx = 20f;
        s.floatEdgePx = 10f;
        s.floatCornerPx = 30f;
        s.addWindow(1L, 0f, 0f, 100f, 200f);
        s.addWindow(2L, 108f, 0f, 208f, 200f);
        s.addHeader(1L, 30f, 0f, 70f, 12f, 0f, 0f);
        s.addGap(96f, 0f, 112f, 200f, true);
        s.addFloat(3L, 50f, 50f, 150f, 150f);
        return s;
    }

    @Test
    public void aBottomTitlebarMovesTheFloatsStripAndSizingCornerWithIt() {
        // The Float is 100 x 100 at (50, 50): strip 20, edges 10, corner 30.
        CursorTarget.Part top = CursorTarget.floatPartAt(100f, 100f, 50f, 10f, 20f, 10f, 30f, false);
        assertEquals("a top bar's band moves it", CursorTarget.Part.FLOAT_EDGE, top);
        assertEquals(CursorTarget.Part.FLOAT_EDGE,
            CursorTarget.floatPartAt(100f, 100f, 50f, 90f, 20f, 10f, 30f, true));
        assertEquals("the top is the content's again", CursorTarget.Part.BODY,
            CursorTarget.floatPartAt(100f, 100f, 50f, 15f, 20f, 10f, 30f, true));
        assertEquals("the corner stands above the bar", CursorTarget.Part.FLOAT_CORNER,
            CursorTarget.floatPartAt(100f, 100f, 95f, 70f, 20f, 10f, 30f, true));
        assertEquals("and not on it", CursorTarget.Part.FLOAT_EDGE,
            CursorTarget.floatPartAt(100f, 100f, 95f, 95f, 20f, 10f, 30f, true));
        CursorTarget.Scene s = scene();
        s.floatStripAtBottom = true;
        CursorTarget.Result r = new CursorTarget.Result();
        CursorTarget.at(s, 100f, 100f, r);
        assertEquals(CursorTarget.Part.BODY, r.part);
        assertEquals("the body starts at the Float's top", 50f, r.localY, 0f);
    }

    @Test
    public void floatsComeFirstThenPillsThenGapsThenTiles() {
        CursorTarget.Scene s = scene();
        CursorTarget.Result r = new CursorTarget.Result();
        CursorTarget.at(s, 100f, 100f, r);
        assertEquals(3L, r.windowId);
        assertEquals(CursorTarget.Part.BODY, r.part);
        assertEquals("the body is the content's, under the strip", 30f, r.localY, 0f);
        CursorTarget.at(s, 100f, 10f, r);
        assertEquals(CursorTarget.Part.GAP_EW, r.part);
        CursorTarget.at(s, 50f, 5f, r);
        assertEquals("the pill, window-local", CursorTarget.Part.HEADER, r.part);
        assertEquals(1L, r.windowId);
        assertEquals(50f, r.localX, 0f);
        CursorTarget.at(s, 20f, 180f, r);
        assertEquals(1L, r.windowId);
        assertEquals(CursorTarget.Part.BODY, r.part);
        CursorTarget.at(s, 300f, 10f, r);
        assertEquals(CursorTarget.Part.NONE, r.part);
        assertEquals(CursorTarget.NO_WINDOW, r.windowId);
    }

    @Test
    public void aPillOverAGapsStripIsThePills() {
        CursorTarget.Scene s = new CursorTarget.Scene();
        s.addWindow(1L, 0f, 100f, 200f, 300f);
        s.addHeader(1L, 80f, 90f, 120f, 110f, 0f, 100f);
        s.addGap(0f, 88f, 200f, 112f, false);
        CursorTarget.Result r = new CursorTarget.Result();
        CursorTarget.at(s, 100f, 95f, r);
        assertEquals(CursorTarget.Part.HEADER, r.part);
        CursorTarget.at(s, 20f, 95f, r);
        assertEquals("beside the pill the gap keeps its strip", CursorTarget.Part.GAP_NS, r.part);
    }

    @Test
    public void aFloatsStripEdgesAndCornerAreItsOwn() {
        CursorTarget.Scene s = scene();
        CursorTarget.Result r = new CursorTarget.Result();
        CursorTarget.at(s, 100f, 55f, r);
        assertEquals("the name strip moves it", CursorTarget.Part.FLOAT_EDGE, r.part);
        assertEquals(3L, r.windowId);
        CursorTarget.at(s, 52f, 100f, r);
        assertEquals("the side band moves it", CursorTarget.Part.FLOAT_EDGE, r.part);
        CursorTarget.at(s, 100f, 145f, r);
        assertEquals("the bottom band moves it", CursorTarget.Part.FLOAT_EDGE, r.part);
        CursorTarget.at(s, 145f, 145f, r);
        assertEquals("the corner sizes it", CursorTarget.Part.FLOAT_CORNER, r.part);
    }

    @Test
    public void theLastFloatAddedIsOnTop() {
        CursorTarget.Scene s = scene();
        s.addFloat(4L, 90f, 90f, 190f, 190f);
        CursorTarget.Result r = new CursorTarget.Result();
        CursorTarget.at(s, 120f, 120f, r);
        assertEquals(4L, r.windowId);
    }

    @Test
    public void onlyAWindowsBodyIsNotChrome() {
        for (CursorTarget.Part part : CursorTarget.Part.values()) {
            assertEquals(part.name(), part != CursorTarget.Part.BODY, CursorTarget.isChrome(part));
        }
    }

    @Test
    public void theSceneGrowsWithoutLosingAnything() {
        CursorTarget.Scene s = new CursorTarget.Scene();
        for (int i = 0; i < 20; i++) s.addWindow(i, i * 10f, 0f, i * 10f + 10f, 10f);
        for (int i = 0; i < 9; i++) s.addGap(0f, 100f + i, 1f, 101f + i, false);
        for (int i = 0; i < 9; i++) s.addHeader(100 + i, 500f + i, 0f, 501f + i, 1f, 0f, 0f);
        for (int i = 0; i < 9; i++) s.addFloat(200 + i, 600f + i * 100f, 0f, 650f + i * 100f, 50f);
        CursorTarget.Result r = new CursorTarget.Result();
        CursorTarget.at(s, 195f, 5f, r);
        assertEquals(19L, r.windowId);
        CursorTarget.at(s, 0f, 108.5f, r);
        assertEquals(CursorTarget.Part.GAP_NS, r.part);
        CursorTarget.at(s, 508.5f, 0.5f, r);
        assertEquals(108L, r.windowId);
        CursorTarget.at(s, 1425f, 25f, r);
        assertEquals(208L, r.windowId);
    }

    // ---- CursorShapePolicy and CursorShape -------------------------------------------------------

    @Test
    public void theShapeFollowsWhatIsUnderTheCursor() {
        CursorShapePolicy.Content t = CursorShapePolicy.Content.TERMINAL;
        CursorShapePolicy.Content l = CursorShapePolicy.Content.LINUX;
        assertEquals(CursorShape.TEXT, CursorShapePolicy.choose(CursorTarget.Part.BODY, false, t, false, null, false, false));
        assertEquals(CursorShape.LINK, CursorShapePolicy.choose(CursorTarget.Part.BODY, false, t, true, null, false, false));
        assertEquals(CursorShape.GRAB, CursorShapePolicy.choose(CursorTarget.Part.HEADER, true, t, false, null, false, false));
        assertEquals(CursorShape.DEFAULT, CursorShapePolicy.choose(CursorTarget.Part.HEADER, false, t, false, null, false, false));
        assertEquals(CursorShape.GRABBING, CursorShapePolicy.choose(CursorTarget.Part.HEADER, true, t, false, null, true, false));
        assertEquals(CursorShape.RESIZE_EW, CursorShapePolicy.choose(CursorTarget.Part.GAP_EW, false, t, false, null, false, false));
        assertEquals(CursorShape.RESIZE_NS, CursorShapePolicy.choose(CursorTarget.Part.GAP_NS, false, t, false, null, false, false));
        assertEquals(CursorShape.CROSSHAIR, CursorShapePolicy.choose(CursorTarget.Part.BODY, false, l, false, CursorShape.CROSSHAIR, false, false));
        assertEquals(CursorShape.DEFAULT, CursorShapePolicy.choose(CursorTarget.Part.BODY, false, l, false, null, false, false));
        assertEquals(CursorShape.PRESSED, CursorShapePolicy.choose(CursorTarget.Part.NONE, false, l, false, null, false, true));
    }

    @Test
    public void theChromeShowsWhatAPressThereDoes() {
        CursorShapePolicy.Content o = CursorShapePolicy.Content.OTHER;
        assertEquals(CursorShape.RESIZE_NWSE, CursorShapePolicy.choose(CursorTarget.Part.FLOAT_CORNER, false, o, false, null, false, false));
        assertEquals(CursorShape.MOVE, CursorShapePolicy.choose(CursorTarget.Part.FLOAT_EDGE, false, o, false, null, false, false));
        assertEquals("held, a Float's strip still shows the move", CursorShape.MOVE,
            CursorShapePolicy.choose(CursorTarget.Part.FLOAT_EDGE, false, o, false, null, false, true));
        assertEquals("held, a gap still shows the resize", CursorShape.RESIZE_EW,
            CursorShapePolicy.choose(CursorTarget.Part.GAP_EW, false, o, false, null, false, true));
        assertEquals("a pill or a tab held is gripped", CursorShape.GRABBING,
            CursorShapePolicy.choose(CursorTarget.Part.HEADER, true, o, false, null, false, true));
        assertEquals("a pill's control is pressed like a button", CursorShape.PRESSED,
            CursorShapePolicy.choose(CursorTarget.Part.HEADER, false, o, false, null, false, true));
        assertEquals("the air round the windows", CursorShape.DEFAULT,
            CursorShapePolicy.choose(CursorTarget.Part.NONE, false, o, false, null, false, false));
        assertEquals("a carry wins over a gap", CursorShape.GRABBING,
            CursorShapePolicy.choose(CursorTarget.Part.GAP_NS, false, o, false, null, true, false));
    }

    @Test
    public void hotspotsScaleFromTheViewportToTheDrawable() {
        assertEquals(10f * 3f, CursorShape.hotspotPx(CursorShape.TEXT.hotspotX, 20f * 3f), 0.001f);
        assertEquals(3f / 24f * 20f, CursorShape.hotspotPx(CursorShape.DEFAULT.hotspotX, 20f), 0.001f);
        // Half the size, half the hotspot: one source of truth.
        assertEquals(1.25f, CursorShape.hotspotPx(CursorShape.DEFAULT.hotspotX, 10f), 0.001f);
    }

    @Test
    public void cursorSizeFollowsTheScreenWidth() {
        assertEquals(10f, CursorShape.sizeDp(411f), 0.001f);
        assertEquals(10f, CursorShape.sizeDp(320f), 0.001f);
        assertEquals(15f, CursorShape.sizeDp(616.5f), 0.01f);
        assertEquals(20f, CursorShape.sizeDp(1000f), 0.001f);
        assertEquals(20f, CursorShape.sizeDp(822f), 0.001f);
        assertEquals(11f, CursorShape.GRAB.hotspotY, 0f);
        assertEquals(1.6f, CursorShape.LINK.hotspotY, 0f);
    }

    @Test
    public void busyAndProgressStepEveryHundredMs() {
        assertTrue(CursorShape.BUSY.animated());
        assertTrue(CursorShape.PROGRESS.animated());
        assertFalse(CursorShape.TEXT.animated());
        assertEquals(0, CursorShape.BUSY.frameAt(99L));
        assertEquals(1, CursorShape.BUSY.frameAt(100L));
        assertEquals(0, CursorShape.BUSY.frameAt(800L));
        assertEquals(0, CursorShape.TEXT.frameAt(500L));
    }

    @Test
    public void clientCursorNamesMapToShapes() {
        assertEquals(CursorShape.LINK, CursorShape.fromClientName("pointer"));
        assertEquals(CursorShape.TEXT, CursorShape.fromClientName("xterm"));
        assertEquals(CursorShape.RESIZE_NWSE, CursorShape.fromClientName("se-resize"));
        assertEquals(CursorShape.BUSY, CursorShape.fromClientName("wait"));
        assertNull(CursorShape.fromClientName("zoom-in"));
        assertNull(CursorShape.fromClientName(null));
    }

    @Test
    public void aVisibleSheetsLayerChildOrAnOpenOverlayHidesTheCursor() {
        assertFalse(TrackpadMode.sheetUp(false, 0));
        assertTrue(TrackpadMode.sheetUp(true, 0));
        assertTrue(TrackpadMode.sheetUp(false, 1));
    }
}
