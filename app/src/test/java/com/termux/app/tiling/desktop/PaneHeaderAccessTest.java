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

import com.termux.app.tiling.PaneKind;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** A stacked pane's header for a screen reader and its scroll: the pill's reach is the pill's, whatever tab lies behind it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class PaneHeaderAccessTest {

    /** Who gets the pane's swipes; null while there is nothing to choose. */
    private static Boolean swipesToProgram;

    @org.junit.Before public void nothingToChoose() {
        swipesToProgram = null;
    }

    private static TilingTabStrip strip(int width, int count, long shown) {
        View host = new View(ApplicationProvider.getApplicationContext());
        TilingTabStrip strip = new TilingTabStrip(host, new TilingTabStrip.Listener() {
            @Override public void onTabPressed(long paneId) { }
            @Override public void onTabHeld(long paneId, float rawX, float rawY) { }
            @Override public void onGripHeld(long shownId, float rawX, float rawY) { }
            @Override public void onButton(long shownId, @NonNull TilingTabStrip.Button button,
                                           @NonNull Rect anchor) { }
            @Override public void onTabMove(long paneId, int step) { }
            @Override public void onTabDetach(long paneId) { }
            @Override public Boolean swipesToProgram(long paneId) { return swipesToProgram; }
        }, 0xFFFFFFFF, 0xFF3366CC);
        host.layout(0, 0, width, 200);
        List<TilingTabStrip.Tab> tabs = new ArrayList<>();
        for (int i = 0; i < count; i++) tabs.add(new TilingTabStrip.Tab(i + 1, PaneKind.SHELL, "t" + i, null, null));
        strip.set(tabs, shown, false);
        strip.prepare();
        return strip;
    }

    @Test public void stackedPillExposesAllFourControls() {
        TilingTabStrip strip = strip(400, 3, 1);
        View host = new View(ApplicationProvider.getApplicationContext());
        host.layout(0, 0, 400, 200);
        PaneHeaderAccess access = new PaneHeaderAccess(host, () -> strip);
        TitleBar.Box pill = strip.pillBox();
        int on = access.getVirtualViewAt(pill.centerX(), pill.centerY());
        assertTrue("the pill is a control, not a tab: " + on, on >= 2000);
        Rect last = new Rect();
        strip.tabBounds(2, last);
        assertFalse(last.isEmpty());
        assertTrue("the last tab's virtual bounds stop at the pill", last.right <= Math.round(strip.pillBox().left));
    }

    @Test public void aButtonKeepsItsIdWhenTheSwipesButtonComesAndGoes() {
        TilingTabStrip strip = strip(400, 1, 1);
        PaneHeaderAccess access = new PaneHeaderAccess(new View(ApplicationProvider.getApplicationContext()), () -> strip);
        swipesToProgram = false;
        List<Integer> with = new ArrayList<>();
        access.getVisibleVirtualViews(with);
        swipesToProgram = null;
        List<Integer> without = new ArrayList<>();
        access.getVisibleVirtualViews(without);
        List<Integer> rest = new ArrayList<>(with);
        rest.removeAll(without);
        assertEquals("only the swipes button came and went", 1, rest.size());
        assertTrue(with.containsAll(without));
        assertFalse("gone, it presses nothing", access.onPerformActionForVirtualView(rest.get(0),
            android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, null));
    }

    /** Typing with no pane to hear it moves Android's focus to a pane's frame, which drew a grey film over it. */
    @Test public void theKeyboardsFocusOnAPaneGreysNothing() {
        View host = new View(ApplicationProvider.getApplicationContext());
        new PaneHeaderAccess(host, () -> null);
        assertTrue(host.isFocusable());
        assertFalse(host.getDefaultFocusHighlightEnabled());
    }

    @Test public void selectedNonLastTabStaysTappableWhenOverflowing() {
        TilingTabStrip strip = strip(240, 8, 7);
        Rect tab = new Rect();
        strip.tabBounds(6, tab);
        assertFalse("the 7th tab is in view", tab.isEmpty());
        assertTrue("and clear of the pill", tab.right <= Math.round(strip.pillBox().left));
        assertTrue("with room to tap", tab.width() >= 8);
        strip.scrollToTab(6);
        strip.tabBounds(6, tab);
        assertTrue(tab.width() >= 8);
        assertEquals(TabStripLayout.ON_TAB, strip.partAt(tab.left + 4f));
    }
}
