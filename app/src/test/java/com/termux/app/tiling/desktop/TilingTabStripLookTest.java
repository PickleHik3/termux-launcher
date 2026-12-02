package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import com.termux.app.tiling.TilingStack;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
// Real text widths: the bar's name is cut to what fits.
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TilingTabStripLookTest {

    private static TilingTabStrip strip() {
        View host = new View(ApplicationProvider.getApplicationContext());
        return new TilingTabStrip(host, new TilingTabStrip.Listener() {
            @Override public void onTabPressed(long windowId) { }
            @Override public void onTabHeld(long windowId, float rawX, float rawY) { }
            @Override public void onGripHeld(long shownId, float rawX, float rawY) { }
            @Override public void onButton(long shownId, @NonNull TilingTabStrip.Button button,
                                           @NonNull Rect anchor) { }
            @Override public void onTabMove(long windowId, int step) { }
            @Override public void onTabDetach(long windowId) { }
        }, 0xFFFFFFFF, 0xFF3366CC);
    }

    @Test public void aLookTheBarAlreadyWearsChangesNothing() {
        TilingTabStrip strip = strip();
        assertTrue(strip.setLook(24f, 60, 0xFF101010));
        assertFalse(strip.setLook(24f, 60, 0xFF101010));
    }

    @Test public void aNewCornerOpacityOrTintChangesTheLook() {
        TilingTabStrip strip = strip();
        strip.setLook(24f, 60, 0xFF101010);
        assertTrue(strip.setLook(12f, 60, 0xFF101010));
        assertTrue(strip.setLook(12f, 90, 0xFF101010));
        assertTrue(strip.setLook(12f, 90, 0xFF203040));
        assertFalse(strip.setLook(12f, 90, 0xFF203040));
    }

    @Test public void theBarWearsTheWindowsTintAStepStronger() {
        TilingTabStrip strip = strip();
        strip.setLook(12f, 40, 0xFF203040);
        int colour = strip.barColour();
        assertEquals(0x203040, colour & 0xFFFFFF);
        assertEquals(WindowLook.glassAlpha(40) + TilingTabStrip.BAR_TINT_STEP, colour >>> 24);
        assertEquals("never past opaque", 255, TilingTabStrip.barAlpha(100));
    }

    private static TilingTabStrip laidOut(int width) {
        TilingTabStrip strip = strip();
        hostOf(strip).layout(0, 0, width, 200);
        return strip;
    }

    private static View hostOf(TilingTabStrip strip) {
        try {
            java.lang.reflect.Field f = TilingTabStrip.class.getDeclaredField("mHost");
            f.setAccessible(true);
            return (View) f.get(strip);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static java.util.List<TilingTabStrip.Tab> tabs(String... names) {
        java.util.List<TilingTabStrip.Tab> out = new java.util.ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            out.add(new TilingTabStrip.Tab(i + 1, com.termux.app.tiling.WindowKind.SHELL, names[i], null, null));
        }
        return out;
    }

    @Test public void aSoleWindowShowsItsNameFocusedOrNot() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("vim"), 1, false);
        assertEquals("vim", strip.barName());
        strip.setFocused(true);
        assertEquals("vim", strip.barName());
    }

    @Test public void aLongNameEndsInAnEllipsisBeforeThePill() {
        TilingTabStrip strip = laidOut(160);
        strip.set(tabs("a-very-long-program-title-that-cannot-fit-in-a-narrow-window"), 1, false);
        String shown = strip.barName();
        assertTrue(shown != null && shown.endsWith(TabLabels.ELLIPSIS));
    }

    @Test public void aTabGroupShowsTabsNotAName() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("vim", "htop"), 1, false);
        assertTrue(strip.barName() == null);
        assertEquals(2, strip.tabCount());
    }

    @Test public void theBarIsTheTopBandAndMovesToTheBottomWhenAsked() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("vim"), 1, false);
        float bar = strip.heightPx();
        assertTrue(strip.takesTouch(10f, 1f));
        assertFalse("the content is the window's", strip.takesTouch(10f, bar + 1f));
        assertTrue(strip.setAtBottom(true));
        assertTrue(strip.atBottom());
        assertFalse(strip.takesTouch(10f, 1f));
        assertTrue(strip.takesTouch(10f, 199f));
        assertEquals(200f - bar, strip.barBox().top, 0.5f);
    }

    @Test public void thePillTakesTheBarsRightEnd() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("vim"), 1, false);
        TitleBar.Box pill = strip.pillBox();
        assertTrue(pill.right < 600f);
        assertEquals(TabStripLayout.ON_GRIP, strip.partAt(pill.centerX()));
        assertEquals("a hold on the pill lifts the window", 1L, strip.holdTargetAt(pill.centerX()));
    }

    @Test public void aHoldOnATabLiftsThatTab() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("vim", "htop"), 1, false);
        Rect second = new Rect();
        strip.tabBounds(1, second);
        assertEquals(TabStripLayout.ON_TAB, strip.partAt(second.exactCenterX()));
        assertEquals(2L, strip.holdTargetAt(second.exactCenterX()));
        assertTrue(strip.holdTargetAt(-50f) != TilingStack.NO_WINDOW);
    }

    @Test public void theScreenReaderFindsThePillsFourButtons() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("vim"), 1, false);
        assertEquals(4, strip.controlCount());
        assertEquals(TilingTabStrip.Button.MINIMISE, strip.control(0));
        assertEquals(TilingTabStrip.Button.MAXIMISE, strip.control(1));
        assertEquals(TilingTabStrip.Button.FLOAT, strip.control(2));
        assertEquals(TilingTabStrip.Button.CLOSE, strip.control(3));
        Rect slot = new Rect();
        strip.controlBounds(3, slot);
        assertEquals(600, slot.right);
    }

    @Test public void theHairlineReadsAsBeforeAtFullGroundAndThinsBelowIt() {
        assertTrue(TilingTabStrip.edgeAlpha(0xD9) == 0x40);
        assertTrue("full opacity draws 0x40", TilingTabStrip.edgeAlpha(255) == 0x40);
        assertTrue(TilingTabStrip.edgeAlpha(0x6C) < 0x40);
    }
}
