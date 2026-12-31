package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.az.AzBarHostGeometry;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.desktop.TilingDesktop;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Collections;
import java.util.List;

/**
 * Home's A–Z under Trmx (Trmx decisions 2026-11-28): at the bottom the letters are a row of the
 * control bar's card, one glass with it, on Home only and never on a rail; on a side they are a
 * compact column grouped toward the bottom, ending above the bar.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ControlBarAzRowTest {

    private Activity activity;
    private Place front = Place.home(0);
    private ControlBar bar;
    private View row;
    private int relayouts;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        bar = new ControlBar(activity, new FakeHost(), new FakeDesktop());
        DockTestRows.installShipped(bar);
        bar.setAzRowListener(() -> relayouts++);
        row = new View(activity);
        bar.setForm(ControlBarForm.TWO_ROWS);
        bar.onFrontChanged();
    }

    @Test public void atTheBottomOnHomeTheLettersAreARowOfTheCard() {
        bar.setAzRow(row);
        assertFalse("not asked until the layout shows the A–Z strip", bar.azRowAsked());
        assertEquals(View.GONE, row.getVisibility());

        bar.setDockLayouts(com.termux.app.controlbar.dock.DockLayoutDefaults.shipped(true, false, true));
        lay();

        assertTrue(bar.azRowAsked());
        assertTrue(bar.carriesAzRow());
        assertEquals("placed over the item's cells", false, ((ControlBarView) bar.view()).azItem().isEmpty());
        assertEquals(View.VISIBLE, row.getVisibility());
        float density = activity.getResources().getDisplayMetrics().density;
        assertEquals("the card keeps the letters' band at its bottom",
            Math.round(ControlBarPlacement.AZ_ROW_DP * density), ((ControlBarView) bar.view()).azBandPx());
        assertEquals("the layout hears the bar grow", 1, relayouts);
    }

    /** The parent lays the letters out at the size they had; the bar then gives them their own. */
    @Test public void lettersThatGrowStayOverTheirCells() {
        bar.setAzRow(row);
        bar.setDockLayouts(com.termux.app.controlbar.dock.DockLayoutDefaults.shipped(true, false, true));
        row.setLayoutParams(new android.view.ViewGroup.LayoutParams(0, 0));
        lay();
        ControlBarView view = (ControlBarView) bar.view();
        int foot = view.getHeight() - Math.round(ControlBarPlacement.PAD_DP
            * activity.getResources().getDisplayMetrics().density);
        row.layout(0, foot - 5, 40, foot);

        bar.ride(-3f);

        assertEquals(view.getTranslationY() + view.azItem().top, row.getTop() + row.getTranslationY(), 1f);
    }

    /** The bar keeps its old height until a shrink has ended: its rows stand on its foot, and the letters among them. */
    @Test public void lettersKeepTheirPlaceOnTheFootWhileTheBarIsStillTaller() {
        bar.setAzRow(row);
        com.termux.app.controlbar.dock.DockLayouts shipped =
            com.termux.app.controlbar.dock.DockLayoutDefaults.shipped(true, false, true);
        com.termux.app.controlbar.dock.DockLayoutKind home = com.termux.app.controlbar.dock.DockLayoutKind.HOME;
        List<com.termux.app.controlbar.dock.DockRow> rows = new java.util.ArrayList<>(shipped.of(home).rows());
        rows.add(rows.size() - 1, com.termux.app.controlbar.dock.DockRow.of(com.termux.app.controlbar.dock.DockRow.Show.ALWAYS,
            true, Collections.singletonList(com.termux.app.controlbar.dock.DockItem.button(
                com.termux.app.controlbar.dock.DockButton.of(com.termux.app.controlbar.dock.DockAct.key("esc")), 0,
                com.termux.app.controlbar.dock.DockLayout.UNITS))));
        bar.setDockLayouts(shipped.with(home, com.termux.app.controlbar.dock.DockLayout.of(rows)));
        row.setLayoutParams(new android.view.ViewGroup.LayoutParams(0, 0));
        lay();
        ControlBarView view = (ControlBarView) bar.view();
        int foot = view.getHeight() - Math.round(ControlBarPlacement.PAD_DP
            * activity.getResources().getDisplayMetrics().density);
        row.layout(0, foot - 5, 40, foot);
        bar.ride(-3f);
        float before = row.getTop() + row.getTranslationY();
        assertEquals(view.getTranslationY() + view.azItem().top, before, 1f);

        bar.setDockLayouts(shipped);

        assertTrue("a row less", view.contentTopPx() > 1f);
        assertEquals(before, row.getTop() + row.getTranslationY(), 1f);
    }

    /** The letters stand on the Dock's glass: whatever has the Dock read its ink again has them read theirs. */
    @Test public void theLettersHearWheneverTheDocksInkMayBeAnother() {
        int[] heard = {0};
        bar.setAzInkListener(() -> heard[0]++);
        bar.reink();
        assertEquals("another ground or page under it", 1, heard[0]);
        bar.restyle();
        assertEquals("another Look", 2, heard[0]);
        bar.retroCaseTurned();
        assertEquals("its case came to the front", 3, heard[0]);
    }

    /** Measures and lays the bar out as the pane would, so the grid places its cells. */
    private void lay() {
        ControlBarView view = (ControlBarView) bar.view();
        int height = Math.max(0, view.morphBoundsPx());
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, height);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
    }

    @Test public void onAWorkspaceTheBarGivesTheRowBack() {
        bar.setAzRow(row);
        bar.setDockLayouts(com.termux.app.controlbar.dock.DockLayoutDefaults.shipped(true, false, true));

        front = Place.workspace(1);
        bar.onFrontChanged();

        assertFalse(bar.azRowAsked());
        assertEquals(View.GONE, row.getVisibility());
        assertEquals(0, ((ControlBarView) bar.view()).azBandPx());
        assertEquals("grew, then gave it back", 2, relayouts);
    }

    /** A Workspace whose layout holds the A–Z item carries the letters as Home's does (2026-12-13). */
    @Test public void onAWorkspaceHoldingTheAzTheBarCarriesTheRow() {
        // Attached, so the owner listener the bar posts runs.
        ((android.view.ViewGroup) activity.findViewById(android.R.id.content)).addView(bar.view());
        bar.setAzRow(row);
        final int[] owners = {0};
        bar.setAzOwnerListener(() -> owners[0]++);
        com.termux.app.controlbar.dock.DockLayouts shipped =
            com.termux.app.controlbar.dock.DockLayoutDefaults.shipped(true, false, true);
        bar.setDockLayouts(shipped.with(com.termux.app.controlbar.dock.DockLayoutKind.TERMINAL,
            com.termux.app.controlbar.dock.AzEdgeMigration.place(
                shipped.of(com.termux.app.controlbar.dock.DockLayoutKind.TERMINAL), "bottom")));
        lay();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        int before = owners[0];

        front = Place.workspace(1);
        bar.onFrontChanged();
        lay();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();

        assertTrue(bar.azRowAsked());
        assertTrue(bar.carriesAzRow());
        assertTrue(bar.azFollowsGrid());
        assertEquals(View.VISIBLE, row.getVisibility());
        assertEquals("the activity chooses the letters' row again for the Workspace", before + 1, owners[0]);
    }

    @Test public void aRailNeverCarriesTheRow() {
        bar.setAzRow(row);

        bar.setForm(ControlBarForm.RAIL);

        assertFalse(bar.carriesAzRow());
        assertEquals(View.GONE, row.getVisibility());
        assertEquals(0, ((ControlBarView) bar.view()).azBandPx());
        assertEquals(ControlBarPlacement.thicknessDp(ControlBarForm.RAIL, ControlBarPlacement.Place.HOME),
            ControlBarPlacement.thicknessDp(ControlBarForm.RAIL, ControlBarPlacement.Place.HOME, true), 0f);
    }

    /** On a side: a compact column at the bottom of its band, ending above the bar. */
    @Test public void aSideColumnIsGroupedTowardTheBottom() {
        float density = 2f;
        int column = AzBarHostGeometry.groupedColumnLengthPx(2000, 28, density, 8);
        assertEquals(Math.round(28 * AzBarHostGeometry.GROUPED_SLOT_DP * density) + 16, column);
        assertTrue("shorter than the band", column < 2000);
        assertEquals("never longer than the band", 300,
            AzBarHostGeometry.groupedColumnLengthPx(300, 28, density, 8));
        // The band runs down behind the bar: the foot clears the bar's top by the gap.
        assertEquals(240 + 16, AzBarHostGeometry.groupedColumnFootPx(2000, 1760, 16));
        assertEquals("a band ending well above the bar needs no foot",
            0, AzBarHostGeometry.groupedColumnFootPx(1500, 1760, 16));
    }

    private final class FakeDesktop implements ControlBar.Desktop {
        @Override public void setFrontListener(@Nullable TilingDesktop.FrontListener listener) { }
        @NonNull @Override public Place front() { return front; }
        @NonNull @Override public List<TilingPane> frontPanes() { return Collections.emptyList(); }
        @Nullable @Override public TilingPane frontMainPane() { return null; }
        @Override public long frontFocusedPaneId() { return -1; }
        @Override public boolean focusPane(long paneId) { return true; }
        @Override public void split() { }
        @Override public void newTerminal() { }
        @Override public boolean toggleFrontKeyboard() { return false; }
        @Override public boolean toggleFrontMouseMode() { return false; }
        @Override public boolean frontFullScreen() { return false; }
        @Override public boolean setFrontFullScreen(boolean value) { return false; }
    }

    private static final class FakeHost implements ControlBar.Host {
        @Override public int homePageCount() { return 1; }
        @Override public int homePageInFront() { return 0; }
        @Override public void showHomePage(int page) { }
        @NonNull @Override public List<ControlBarView.PinnedApp> pinnedApps() { return Collections.emptyList(); }
        @Override public void openPinnedApp(int index) { }
        @Override public void holdPinnedApp(int index, @NonNull View anchor) { }
        @Override public void openSearch() { }
        @Override public void openDrawer() { }
        @Override public void openOverview() { }
        @Override public boolean drawerToolShown() { return false; }
        @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
        @Override public float cornerRadiusPx() { return 0f; }
        @Override public int ink() { return 0xFFFFFFFF; }
        @Override public int accent() { return 0xFF00FF00; }
    }
}
