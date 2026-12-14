package com.termux.app.wayland;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;


import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LinuxWindowRowTest {

    @Test
    public void theChipIsTheAppsNameNeverTheTitle() {
        assertEquals("GTK Demo", LinuxWindowRow.chipLabel("GTK Demo", "org.gtk.Demo3", "Linux app"));
        assertEquals("org.gtk.Demo3", LinuxWindowRow.chipLabel(" ", "org.gtk.Demo3", "Linux app"));
        assertEquals("Linux app", LinuxWindowRow.chipLabel(null, "", "Linux app"));
    }

    @Test
    public void aDialogWithAnOpenParentHasNoPageOfItsOwn() {
        assertFalse(LinuxWindowRow.ownsPage(4L, true));
        assertTrue(LinuxWindowRow.ownsPage(4L, false));
        assertTrue(LinuxWindowRow.ownsPage(0L, false));
    }

    @Test
    public void onlyTheBoundWindowOnOrNextToTheScreenHoldsASurface() {
        assertTrue(LinuxWindowRow.holdsSurface(true, 4, 4));
        assertTrue(LinuxWindowRow.holdsSurface(true, 4, 3));
        assertTrue(LinuxWindowRow.holdsSurface(true, 4, 5));
        // Off the neighbours: no buffers.
        assertFalse(LinuxWindowRow.holdsSurface(true, 4, 2));
        assertFalse(LinuxWindowRow.holdsSurface(true, 4, 0));
        // Not bound to the view: never.
        assertFalse(LinuxWindowRow.holdsSurface(false, 4, 4));
        assertFalse(LinuxWindowRow.holdsSurface(true, -1, 4));
    }

    @Test
    public void theAppsPixelsStartBelowTheStatusRowsRoomAndNothingMore() {
        assertEquals("no band for a tab", 0, LinuxWindowRow.slotTopPx(0));
        assertEquals(42, LinuxWindowRow.slotTopPx(42));
        assertEquals(0, LinuxWindowRow.slotTopPx(-5));
    }

    @Test
    public void goToTerminalFromALinuxPageFindsTheNearestTerminalWindow() {
        // [t1] [gtk] [t2]: the earlier one wins the tie.
        assertEquals(0, LinuxWindowRow.nearestTerminalPlace(1, new boolean[] {false, true, false}));
        // [gtk] [gtk] [t1]
        assertEquals(2, LinuxWindowRow.nearestTerminalPlace(0, new boolean[] {true, true, false}));
        // Only Linux windows: nothing to go to.
        assertEquals(-1, LinuxWindowRow.nearestTerminalPlace(0, new boolean[] {true, true}));
        assertEquals(-1, LinuxWindowRow.nearestTerminalPlace(0, new boolean[0]));
    }

    @Test
    public void aDialogIsCentredOverItsParentAndNeverLarger() {
        int[] out = new int[4];
        LinuxWindowRow.dialogFrame(1000, 2000, 600, 400, out);
        assertArrayEquals(new int[] {200, 800, 600, 400}, out);
        LinuxWindowRow.dialogFrame(1000, 2000, 1400, 400, out);
        assertArrayEquals(new int[] {0, 800, 1000, 400}, out);
        LinuxWindowRow.dialogFrame(1000, 2000, 0, 0, out);
        assertArrayEquals(new int[] {0, 0, 1000, 2000}, out);
    }

    @Test
    public void drawnPixelsAreRestatedAtANewScaleKeepingTheLogicalSize() {
        assertEquals(900, LinuxWindowRow.rescaledPx(600, 2f, 3f));
        assertEquals(300, LinuxWindowRow.rescaledPx(600, 2f, 1f));
        assertEquals(600, LinuxWindowRow.rescaledPx(600, 2f, 2f));
        // Not a size yet, or a scale not known: nothing to restate.
        assertEquals(0, LinuxWindowRow.rescaledPx(0, 2f, 3f));
        assertEquals(600, LinuxWindowRow.rescaledPx(600, 0f, 3f));
        assertEquals(600, LinuxWindowRow.rescaledPx(600, 2f, 0f));
        // The restated size is then fitted to the slot as before.
        int[] out = new int[4];
        LinuxWindowRow.dialogFrame(800, 2000, LinuxWindowRow.rescaledPx(600, 2f, 3f), 400, out);
        assertArrayEquals(new int[] {0, 800, 800, 400}, out);
        LinuxWindowRow.dialogFrame(1600, 2000, LinuxWindowRow.rescaledPx(600, 2f, 3f), 400, out);
        assertArrayEquals(new int[] {350, 800, 900, 400}, out);
    }

    @Test
    public void theClassReadsFromBitsFourToSevenAndUnknownIsMain() {
        assertEquals(0, LinuxWindowRow.windowClass(0));
        assertEquals(0, LinuxWindowRow.windowClass(ILinuxWindows.WINDOW_X11));
        assertEquals(1, LinuxWindowRow.windowClass(1 << 4));
        assertEquals(2, LinuxWindowRow.windowClass(2 << 4 | ILinuxWindows.WINDOW_X11));
        assertEquals(3, LinuxWindowRow.windowClass(3 << 4));
        assertEquals(0, LinuxWindowRow.windowClass(9 << 4));
    }

    @Test
    public void onlyTheServicesReplayMarksAWindowReplayed() {
        assertFalse(LinuxWindowRow.replayed(0));
        assertFalse(LinuxWindowRow.replayed(3 << 4 | ILinuxWindows.WINDOW_X11));
        assertTrue(LinuxWindowRow.replayed(ILinuxWindows.WINDOW_REPLAYED | ILinuxWindows.WINDOW_X11));
        // The bit sits clear of the class bits: a replayed dialog is still a dialog.
        assertEquals(1, LinuxWindowRow.windowClass(1 << 4 | ILinuxWindows.WINDOW_REPLAYED));
    }

    @Test
    public void classDecidesWhoOwnsAPage() {
        int main = ILinuxWindows.WINDOW_CLASS_MAIN;
        int dialog = ILinuxWindows.WINDOW_CLASS_DIALOG;
        int fixed = ILinuxWindows.WINDOW_CLASS_FIXED;
        int transient_ = ILinuxWindows.WINDOW_CLASS_TRANSIENT;
        // Main: today's rule.
        assertTrue(LinuxWindowRow.ownsPage(main, 0L, false));
        assertTrue(LinuxWindowRow.ownsPage(main, 4L, false));
        assertFalse(LinuxWindowRow.ownsPage(main, 4L, true));
        assertEquals(LinuxWindowRow.PLACE_OVER_PARENT, LinuxWindowRow.placement(main, 4L, true));
        // Dialog: over an open parent, else over the front page.
        assertEquals(LinuxWindowRow.PLACE_OVER_PARENT, LinuxWindowRow.placement(dialog, 4L, true));
        assertEquals(LinuxWindowRow.PLACE_OVER_FRONT, LinuxWindowRow.placement(dialog, 4L, false));
        assertEquals(LinuxWindowRow.PLACE_OVER_FRONT, LinuxWindowRow.placement(dialog, 0L, false));
        assertFalse(LinuxWindowRow.ownsPage(dialog, 0L, false));
        // Transient: always over the front page.
        assertEquals(LinuxWindowRow.PLACE_OVER_FRONT, LinuxWindowRow.placement(transient_, 0L, false));
        assertEquals(LinuxWindowRow.PLACE_OVER_FRONT, LinuxWindowRow.placement(transient_, 4L, true));
        // Fixed: its own place.
        assertEquals(LinuxWindowRow.PLACE_ROW, LinuxWindowRow.placement(fixed, 0L, false));
        assertTrue(LinuxWindowRow.ownsPage(fixed, 0L, false));
    }

    @Test
    public void aFixedWindowThatFitsIsCentredAtOneToOne() {
        int[] out = new int[4];
        assertEquals(1f, LinuxWindowRow.fixedFrame(1000, 2000, 600, 400, out), 0f);
        assertArrayEquals(new int[] {200, 800, 600, 400}, out);
        assertEquals(1f, LinuxWindowRow.fixedFrame(1000, 2000, 0, 0, out), 0f);
        assertArrayEquals(new int[] {0, 0, 1000, 2000}, out);
    }

    @Test
    public void aFixedWindowTooWideOrTooTallScalesDownUniformly() {
        int[] out = new int[4];
        // Too wide: width decides.
        assertEquals(0.5f, LinuxWindowRow.fixedFrame(500, 2000, 1000, 400, out), 0f);
        assertArrayEquals(new int[] {0, 900, 500, 200}, out);
        // Too tall: height decides.
        assertEquals(0.5f, LinuxWindowRow.fixedFrame(1000, 400, 600, 800, out), 0f);
        assertArrayEquals(new int[] {350, 0, 300, 400}, out);
        // Both: the tighter axis decides, the aspect stays.
        assertEquals(0.25f, LinuxWindowRow.fixedFrame(500, 500, 2000, 1000, out), 0f);
        assertArrayEquals(new int[] {0, 125, 500, 250}, out);
    }

    /** gtk3-demo's Entry Buffer, 954 px wide in a 1036 px tile: its scale is the tile's, not its own width's. */
    @Test
    public void aWindowAtItsDrawnSizeTakesItsScaleFromItsSlot() {
        assertEquals(1036, LinuxWindowRow.scaleWidth(true, 954, 1036));
        // A view that fills its slot, or a slot not laid out yet: the view's width.
        assertEquals(1036, LinuxWindowRow.scaleWidth(false, 1036, 1036));
        assertEquals(954, LinuxWindowRow.scaleWidth(false, 954, 1036));
        assertEquals(954, LinuxWindowRow.scaleWidth(true, 954, 0));
    }

    /** About Xfce on pong: a 1552x1294 minimum in a 1231x1558 slot is cut off unless shown whole. */
    @Test
    public void aWindowOverItsSlotOnEitherAxisIsShownWholeAndOneThatFitsFillsIt() {
        assertTrue(LinuxWindowRow.overflowsSlot(1231, 1558, 1552, 1294));
        assertTrue(LinuxWindowRow.overflowsSlot(1231, 1558, 1000, 1600));
        assertFalse(LinuxWindowRow.overflowsSlot(1231, 1558, 1231, 1558));
        assertFalse(LinuxWindowRow.overflowsSlot(1231, 1558, 800, 600));
        // Not drawn yet, or the slot not laid out: it fills the slot.
        assertFalse(LinuxWindowRow.overflowsSlot(1231, 1558, 0, 0));
        assertFalse(LinuxWindowRow.overflowsSlot(0, 0, 1552, 1294));
        // The frame it is shown in is the Fixed one: uniformly scaled, centred.
        int[] out = new int[4];
        float scale = LinuxWindowRow.fixedFrame(1231, 1558, 1552, 1294, out);
        assertEquals(1231f / 1552f, scale, 1e-6f);
        assertEquals(1231, out[2]);
        assertTrue(out[3] <= 1558);
    }

    /**
     * About Xfce on pong: laid out at 1552x1294 view px while the host is told its 1038x1328 slot.
     * A tap at the Close button's spot in the view reaches the same spot of the app, which the host
     * finds by mapping the told size onto the app's 776x647 logical window.
     */
    @Test
    public void aTapOnAWindowShownWholeLandsWhereItWasDrawn() {
        float x = LinuxWindowRow.toConfigured(1500f, 1552, 1038);
        float y = LinuxWindowRow.toConfigured(1250f, 1294, 1328);
        assertEquals(750f, x * 776f / 1038f, 1e-3f);
        assertEquals(625f, y * 647f / 1328f, 1e-3f);
        // Told its own view size, or nothing yet: the touch passes unchanged.
        assertEquals(1500f, LinuxWindowRow.toConfigured(1500f, 1552, 1552), 0f);
        assertEquals(1500f, LinuxWindowRow.toConfigured(1500f, 1552, 0), 0f);
        assertEquals(1500f, LinuxWindowRow.toConfigured(1500f, 0, 1038), 0f);
    }

    private static final int TOP = ILinuxWindows.LAYER_ANCHOR_TOP;
    private static final int BOTTOM = ILinuxWindows.LAYER_ANCHOR_BOTTOM;
    private static final int LEFT = ILinuxWindows.LAYER_ANCHOR_LEFT;
    private static final int RIGHT = ILinuxWindows.LAYER_ANCHOR_RIGHT;

    @Test
    public void aLayerSurfaceAnchoredToNothingIsCentred() {
        int[] out = new int[4];
        LinuxWindowRow.layerFrame(1000, 2000, 400, 300, 0, new int[4], out);
        assertArrayEquals(new int[] {300, 850, 400, 300}, out);
    }

    @Test
    public void aLayerSurfaceAnchoredToOneEdgeSitsThatFarInByItsMargin() {
        int[] out = new int[4];
        // A bubble at the top right with a 20 px margin from the top and 30 from the right.
        LinuxWindowRow.layerFrame(1000, 2000, 400, 120, TOP | RIGHT, new int[] {20, 30, 0, 0}, out);
        assertArrayEquals(new int[] {570, 20, 400, 120}, out);
        // At the bottom left.
        LinuxWindowRow.layerFrame(1000, 2000, 400, 120, BOTTOM | LEFT, new int[] {0, 0, 50, 10}, out);
        assertArrayEquals(new int[] {10, 1830, 400, 120}, out);
    }

    @Test
    public void aLayerSurfaceAnchoredToBothEdgesOfAnAxisIsCentredBetweenTheMargins() {
        int[] out = new int[4];
        // A full-width bar at the top: it spans the margins' box exactly.
        LinuxWindowRow.layerFrame(1000, 2000, 960, 80, TOP | LEFT | RIGHT, new int[] {10, 20, 0, 20}, out);
        assertArrayEquals(new int[] {20, 10, 960, 80}, out);
        // Narrower than the box: centred in it.
        LinuxWindowRow.layerFrame(1000, 2000, 500, 80, TOP | LEFT | RIGHT, new int[] {0, 0, 0, 0}, out);
        assertArrayEquals(new int[] {250, 0, 500, 80}, out);
    }

    @Test
    public void aLauncherCentredHorizontallyAndAnchoredToTheTopSitsAtTheTopCentre() {
        int[] out = new int[4];
        LinuxWindowRow.layerFrame(1000, 2000, 600, 700, TOP, new int[] {100, 0, 0, 0}, out);
        assertArrayEquals(new int[] {200, 100, 600, 700}, out);
    }

    @Test
    public void aLayerSurfaceNeverLeavesItsSlotOrOutgrowsIt() {
        int[] out = new int[4];
        LinuxWindowRow.layerFrame(500, 900, 2000, 3000, TOP | LEFT, new int[] {40, 40, 0, 40}, out);
        assertArrayEquals(new int[] {0, 0, 500, 900}, out);
        // Margins that push it out are held at the slot's edge.
        LinuxWindowRow.layerFrame(500, 900, 200, 200, BOTTOM | RIGHT, new int[] {0, 800, 800, 0}, out);
        assertArrayEquals(new int[] {0, 0, 200, 200}, out);
    }

    @Test
    public void aLayerSurfaceNotDrawnYetTakesTheSlot() {
        int[] out = new int[4];
        LinuxWindowRow.layerFrame(500, 900, 0, 0, TOP, new int[4], out);
        assertArrayEquals(new int[] {0, 0, 500, 900}, out);
    }

    @Test
    public void theLayerFlagIsReadFromTheWindowFlags() {
        int layer = ILinuxWindows.WINDOW_LAYER
            | (ILinuxWindows.WINDOW_CLASS_TRANSIENT << ILinuxWindows.WINDOW_CLASS_SHIFT);
        assertTrue(LinuxWindowRow.isLayer(layer));
        assertTrue(LinuxWindowRow.isLayer(layer | ILinuxWindows.WINDOW_REPLAYED));
        assertEquals(ILinuxWindows.WINDOW_CLASS_TRANSIENT, LinuxWindowRow.windowClass(layer));
        assertFalse(LinuxWindowRow.isLayer(ILinuxWindows.WINDOW_X11));
        assertFalse(LinuxWindowRow.isLayer(0));
    }
}
