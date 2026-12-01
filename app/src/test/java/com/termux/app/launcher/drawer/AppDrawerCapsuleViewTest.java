package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.os.Build;
import android.os.Looper;
import android.view.View;

import com.termux.R;
import com.termux.app.launcher.data.LauncherUsageStatsStore;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/**
 * Terl's drawer sheet: one capsule at the bottom holds the search and the Apps / Categories
 * switch; a query swaps the switch for the round clear button; the keyboard is its floor.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppDrawerCapsuleViewTest {
    private static final int WIDTH = 360;
    private static final int HEIGHT = 640;
    private AppDrawerContentView content;
    private AppDrawerSearchController search;
    private int edge;

    @Before public void setUp() {
        LauncherUsageStatsStore.getInstance(RuntimeEnvironment.getApplication()).clear();
        search = new AppDrawerSearchController();
        search.setHost(new AppDrawerSearchController.Host() {
            @Override public boolean isSearchActive() { return true; }
            @Override public void onSearchCommitRequested() {}
            @Override public void onSearchDismissRequested() {}
        });
        // Attached, so the width pass the view posts after its first size runs.
        android.app.Activity activity =
            org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        android.widget.FrameLayout host = new android.widget.FrameLayout(activity);
        activity.setContentView(host);
        content = new AppDrawerContentView(activity);
        host.addView(content, new android.widget.FrameLayout.LayoutParams(WIDTH, HEIGHT));
        float density = RuntimeEnvironment.getApplication().getResources().getDisplayMetrics().density;
        edge = Math.round(AppDrawerCapsuleLayout.EDGE_DP * density);
        content.setViewType(AppDrawerViewType.DEFAULT);
        content.setSearchAtBottom(true);
        content.setSwitchAtBottom(true);
        content.setVerticalMetrics(AppDrawerGridMetrics.resolve(WIDTH, density, 16f, 0, 0));
        content.setCategoryMetrics(AppDrawerCategoryGridMetrics.resolve(WIDTH,
            content.horizontalPagerUsableHeight(HEIGHT), density, 16, 16, 24, 8 * 1024 * 1024));
        content.setInteractive(true);
        content.bind(null, search);
        search.setCatalogue(AppDrawerContentCategoriesTest.apps());
        layout();
    }

    @Test public void oneCapsuleHoldsTheSearchAndTheSwitchAtTheSheetsBottom() {
        AppDrawerSearchPillView pill = content.getSearchPill();
        int height = Math.round(AppDrawerCapsuleLayout.HEIGHT_DP * density());
        assertEquals(height, pill.getHeight());
        assertEquals(edge, pill.getLeft());
        assertEquals(WIDTH - edge, pill.getRight());
        assertEquals(HEIGHT - edge, pill.getBottom());
        View sectionSwitch = content.getSectionSwitch();
        assertEquals(View.VISIBLE, sectionSwitch.getVisibility());
        assertTrue("inside the capsule", sectionSwitch.getTop() >= pill.getTop()
            && sectionSwitch.getBottom() <= pill.getBottom());
        assertEquals("at its right end",
            pill.getRight() - Math.round(AppDrawerCapsuleLayout.PADDING_DP * density()),
            sectionSwitch.getRight());
        assertEquals(View.GONE, content.getCapsuleClearButton().getVisibility());
        assertTrue("the grid ends above the capsule", content.getGrid().getBottom()
            <= pill.getTop());
    }

    @Test public void theCapsulesControlsStandAboveItsPillAndGlass() {
        assertNothingAbove(content.getSectionSwitch());
        assertTrue(search.handleCodePoint('a', false));
        layout();
        assertNothingAbove(content.getCapsuleClearButton());
    }

    @Test public void aQuerySwapsTheSwitchForTheClearButtonAndClearingBringsItBack() {
        assertTrue(search.handleCodePoint('a', false));
        layout();
        View clear = content.getCapsuleClearButton();
        assertEquals(View.VISIBLE, clear.getVisibility());
        assertEquals(View.GONE, content.getSectionSwitch().getVisibility());
        AppDrawerSearchPillView pill = content.getSearchPill();
        assertTrue(clear.getTop() >= pill.getTop() && clear.getBottom() <= pill.getBottom());
        assertEquals(clear.getWidth(), clear.getHeight());
        assertEquals("Clear search", String.valueOf(clear.getContentDescription()));

        assertTrue(clear.performClick());
        layout();
        assertFalse(content.hasQuery());
        assertEquals(View.VISIBLE, content.getSectionSwitch().getVisibility());
        assertEquals(View.GONE, clear.getVisibility());
        assertEquals(AppDrawerSection.APPS, content.getSection());
    }

    @Test public void clearingRestoresTheViewThatWasShowing() {
        content.setSection(AppDrawerSection.CATEGORIES);
        idle();
        layout();
        assertEquals(AppDrawerViewType.CATEGORIES, content.presentedType());
        assertTrue(search.handleCodePoint('a', false));
        layout();
        assertEquals("a search in the capsule shows the grid", View.VISIBLE,
            content.getGrid().getVisibility());
        assertEquals("no rows' results band", View.GONE,
            content.getResultsLabel().getVisibility());
        assertTrue(content.clearQueryIfPresent());
        layout();
        assertEquals(AppDrawerSection.CATEGORIES, content.getSection());
        assertEquals(View.VISIBLE, content.getCategoryView().getVisibility());
        assertEquals(View.VISIBLE, content.getSectionSwitch().getVisibility());
    }

    @Test public void noMatchShowsNoAppsMatchAboveTheCapsule() {
        for (char c : "zzqx".toCharArray()) search.handleCodePoint(c, false);
        layout();
        View none = content.getNoResultsView();
        assertEquals(View.VISIBLE, none.getVisibility());
        assertEquals(RuntimeEnvironment.getApplication().getString(
            R.string.app_drawer_capsule_no_results),
            String.valueOf(content.getNoResultsView().getText()));
        assertTrue(none.getBottom() <= content.getSearchPill().getTop());
    }

    @Test public void theKeyboardsTopIsTheCapsulesFloorAndItsFocusRing() {
        int keyboardTop = 420;
        content.setKeyboardTopPx(keyboardTop);
        layout();
        AppDrawerSearchPillView pill = content.getSearchPill();
        assertEquals(keyboardTop - edge, pill.getBottom());
        assertTrue(pill.isFocusOutlineShown());
        assertTrue("the grid stays above it", content.getGrid().getBottom() <= pill.getTop());

        content.setKeyboardTopPx(AppDrawerCapsuleLayout.NO_KEYBOARD);
        layout();
        assertEquals(HEIGHT - edge, pill.getBottom());
        assertFalse(pill.isFocusOutlineShown());
    }

    @Test public void offTheSheetTheStackedSwitchIsBack() {
        content.setSwitchAtBottom(false);
        layout();
        AppDrawerSearchPillView pill = content.getSearchPill();
        assertEquals(Math.round(AppDrawerSearchPillView.HEIGHT_DP * density()), pill.getHeight());
        View sectionSwitch = content.getSectionSwitch();
        assertTrue("the switch stands above the bar again", sectionSwitch.getBottom() <= pill.getTop());
        assertEquals(View.GONE, content.getCapsuleClearButton().getVisibility());
    }

    /** No shown sibling drawn after {@code control} overlaps it: nothing covers it. */
    private void assertNothingAbove(View control) {
        assertEquals(View.VISIBLE, control.getVisibility());
        android.graphics.Rect own = new android.graphics.Rect(control.getLeft(), control.getTop(),
            control.getRight(), control.getBottom());
        for (int i = content.indexOfChild(control) + 1; i < content.getChildCount(); i++) {
            View above = content.getChildAt(i);
            if (above.getVisibility() != View.VISIBLE) continue;
            assertFalse(above.getClass().getSimpleName() + " covers the control",
                android.graphics.Rect.intersects(own, new android.graphics.Rect(above.getLeft(),
                    above.getTop(), above.getRight(), above.getBottom())));
        }
    }

    private float density() {
        return RuntimeEnvironment.getApplication().getResources().getDisplayMetrics().density;
    }

    private void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void layout() {
        for (int i = 0; i < 2; i++) {
            content.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
            content.layout(0, 0, WIDTH, HEIGHT);
            idle();
        }
    }
}
