package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.RectF;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.PinnedLook;
import com.termux.app.page.PaneKind;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The app row's page dots stand where the design puts them. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarFoldViewTest {

    private static final int WIDTH = 360;
    private static final int TWO_ROWS = Math.round(ControlBarPlacement.HOME_HEIGHT_DP);
    private static final int APP_ROW = Math.round(StatusPlacement.homeDockThicknessDp(false));
    private final List<String> heard = new ArrayList<>();
    private ControlBarView view;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { heard.add("mark " + index); }
            @Override public void onTool(@NonNull ControlBarTool tool) { heard.add("tool " + tool); }
            @Override public void onPinnedApp(int index) { heard.add("app " + index); }
            @Override public void onPinnedAppHeld(int index, @NonNull android.graphics.Rect cell) {
                heard.add("held " + index);
            }
        });
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int i = 0; i < 12; i++) apps.add(new ControlBarView.PinnedApp(null, "App " + i, "app" + i));
        view.setPinnedApps(apps);
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.setForm(ControlBarForm.TWO_ROWS);
        lay(TWO_ROWS);
    }

    private void lay(int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, height);
    }

    /** The pages are marked on the apps' own bottom border, clear of the icons. */
    @Test public void thePageLineStandsUnderTheIcons() {
        AppDeckLayout.Geometry g = view.deckGeometry();
        assertTrue("twelve apps take more than one page", g.pages > 1);
        assertTrue("inside the deck", g.pageLineY <= g.deckBottom);
        float iconBottom = g.iconCentreY + com.termux.app.launcher.icon.AppDeckGeometry.diameterPx(1f) / 2f;
        assertTrue("below the icons (" + iconBottom + ")",
            g.pageLineY - AppDeckLayout.PAGE_LINE_DP / 2f >= iconBottom);
    }

    /** Reflection switched off gives its room to the icons at once, and a finger on a bigger icon's top edge is on it. */
    @Test public void switchingTheReflectionOffGrowsTheLargestIconsAndTheirTouch() {
        view.setAppIconLook(AppDeckLayout.MOST_ICON_SCALE, AppDeckLayout.GAP_AUTO);
        float before = view.deckGeometry().shownScale();
        view.setPinnedLook(PinnedLook.of(false, true));
        AppDeckLayout.Geometry g = view.deckGeometry();
        assertTrue(before + " to " + g.shownScale(), g.shownScale() > before);
        List<android.graphics.RectF> cells = new ArrayList<>();
        AppDeckLayout.cellsOf(g, 0, 1f, cells);
        assertTrue(cells.get(0).height() >= Math.floor(g.shownScale() * AppDeckLayout.ICON_DP));
    }

    /** A Dock drawn shorter than its bounds: a finger on the empty part is on what shows there. */
    @Test public void aFingerIsOnTheDockOnlyWhereItIsDrawn() {
        android.app.Activity activity =
            org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        activity.setContentView(view);
        lay(view.morphBoundsPx() + 200);
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        assertFalse(view.isUnder(at[0] + 50f, at[1] + 190f));
        assertTrue(view.isUnder(at[0] + 50f, at[1] + 210f));
    }

    /** A Dock drawn shorter than its bounds (changing rows) keeps its glass's rim on what is drawn. */
    @Test public void theGlassRimFollowsTheOutlineInsideTheBounds() {
        class Glass extends android.graphics.drawable.ColorDrawable implements com.termux.app.chrome.GlassTop.Topped {
            int top = -1;

            @Override public void setGlassTopPx(int topPx) {
                top = topPx;
            }
        }
        Glass glass = new Glass();
        int rest = view.morphBoundsPx();
        lay(rest + 200);
        assertEquals("drawn below its bounds' top", 200, view.drawnTopPx());
        view.setBackground(glass);
        assertEquals("dressed mid-change", view.drawnTopPx(), glass.top);
        view.setPaletteHeightPx(100f);
        assertTrue("taller, inside the same bounds", view.drawnTopPx() < 200);
        assertEquals("moved with the outline", view.drawnTopPx(), glass.top);
        view.setPaletteHeightPx(0f);
        lay(rest);
        assertEquals("laid out at its height", 0, glass.top);
    }

    /** Docked's line over the row is the palette's: a Dock losing a row stands above its room too, with no palette in it. */
    @Test public void aDockLosingARowHoldsNoPalette() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setContentView(view);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.workspace(1, null, new ArrayList<>(), -1)));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        view.setButtonRows(DockButtonRows.of(com.termux.app.controlbar.dock.DockLayoutDefaults.terminal()
            .withRows(new ArrayList<>())));
        assertTrue("still drawn taller than its rows", view.morphing() && view.paletteDrawnPx() > 0f);
        assertFalse(view.paletteInGlass());

        view.setPaletteHeightPx(200f);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        assertTrue("open", view.paletteInGlass());
        view.setPaletteHeightPx(0f);
        assertTrue("on its way out", view.paletteInGlass());
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        assertFalse("gone", view.paletteInGlass());
    }
}
