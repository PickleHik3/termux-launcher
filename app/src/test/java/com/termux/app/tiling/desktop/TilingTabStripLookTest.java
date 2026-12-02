package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
// Real text widths: the pill's name is cut to what fits.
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
        }, 0xFFFFFFFF, 0xFF3366CC, 0xFF000000);
    }

    @Test public void aLookTheStripAlreadyWearsChangesNothing() {
        TilingTabStrip strip = strip();
        assertTrue(strip.setLook(24f, 60));
        assertFalse(strip.setLook(24f, 60));
    }

    @Test public void aNewCornerOrANewOpacityChangesTheLook() {
        TilingTabStrip strip = strip();
        strip.setLook(24f, 60);
        assertTrue(strip.setLook(12f, 60));
        assertTrue(strip.setLook(12f, 90));
        assertFalse(strip.setLook(12f, 90));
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

    @Test public void theFocusedWindowsPillHoldsItsName() {
        TilingTabStrip strip = laidOut(720);
        strip.set(tabs("vim"), 1, false);
        assertTrue("no name without focus", strip.pillName() == null);
        assertTrue(strip.setFocused(true));
        assertTrue("vim".equals(strip.pillName()));
        assertTrue(strip.setFocused(false));
        assertTrue("the name goes with the focus", strip.pillName() == null);
    }

    @Test public void aLongNameEndsInAnEllipsisInsideTheFrame() {
        TilingTabStrip strip = laidOut(720);
        strip.set(tabs("a-very-long-session-name-that-cannot-fit-in-any-pill-at-all-whatever-the-width"), 1, false);
        strip.setFocused(true);
        String shown = strip.pillName();
        assertTrue(shown != null && shown.endsWith(TabLabels.ELLIPSIS));
    }

    @Test public void aTabGroupAndATooNarrowWindowShowNoPillName() {
        TilingTabStrip group = laidOut(720);
        group.set(tabs("one", "two"), 1, false);
        group.setFocused(true);
        assertTrue(group.pillName() == null);
        TilingTabStrip narrow = laidOut(30);
        narrow.set(tabs("vim"), 1, false);
        narrow.setFocused(true);
        assertTrue(narrow.pillName() == null);
    }

    @Test public void theNameReadsOnTheAccent() {
        assertTrue(TilingTabStrip.inkOnAccent(0xFF0B1F4A) == 0xFFFFFFFF);
        assertTrue(TilingTabStrip.inkOnAccent(0xFFF5E663) == 0xFF000000);
    }

    @Test public void theEdgeReadsAsBeforeAtFullGroundAndThinsBelowIt() {
        assertTrue(TilingTabStrip.edgeAlpha(0xD9) == 0x40);
        assertTrue("full opacity draws 0x40", TilingTabStrip.edgeAlpha(255) == 0x40);
        assertTrue(TilingTabStrip.edgeAlpha(0x6C) < 0x40);
    }
}
