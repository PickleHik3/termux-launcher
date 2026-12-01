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
        assertEquals("rows pass under the capsule's glass", HEIGHT,
            content.getGrid().getBottom());
        assertTrue("its last row rests above the capsule",
            HEIGHT - content.getGrid().getPaddingBottom() <= pill.getTop());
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
        assertEquals("the grid never runs under the keyboard", keyboardTop,
            content.getGrid().getBottom());
        assertTrue("its last row rests above the capsule", content.getGrid().getBottom()
            - content.getGrid().getPaddingBottom() <= pill.getTop());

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

    /**
     * Browsing folds the capsule into a centred pill as tall as it, the switch gone; a section
     * change brings it back whole, the switch back.
     */
    @Test public void browsingFoldsTheCapsuleIntoACentredPill() {
        AppDrawerSearchPillView pill = content.getSearchPill();
        View sectionSwitch = content.getSectionSwitch();
        content.browseForTest();
        settle();
        android.graphics.RectF drawn = new android.graphics.RectF();
        pill.getDrawnRect(drawn);
        assertEquals("centred", WIDTH / 2f, drawn.centerX(), 1f);
        assertEquals("its content's width, a circle at least",
            Math.max(pill.foldedWidthPx(), pill.getHeight()), drawn.width(), 1f);
        assertEquals("as tall as the capsule", pill.getHeight(), drawn.height(), 0f);
        assertTrue(drawn.width() < pill.getWidth());
        assertEquals(View.INVISIBLE, sectionSwitch.getVisibility());
        assertEquals(0f, sectionSwitch.getAlpha(), 0f);
        assertEquals("the grid stays where it was", HEIGHT, content.getGrid().getBottom());

        content.setSection(AppDrawerSection.CATEGORIES);
        settle();
        pill.getDrawnRect(drawn);
        assertEquals("a section change unfolds it", pill.getWidth(), drawn.width(), 0f);
        assertEquals(View.VISIBLE, sectionSwitch.getVisibility());
        assertEquals(1f, sectionSwitch.getAlpha(), 0f);
    }

    /** The keyboard coming up unfolds it, and while up keeps it whole. */
    @Test public void theKeyboardKeepsTheCapsuleWhole() {
        AppDrawerSearchPillView pill = content.getSearchPill();
        android.graphics.RectF drawn = new android.graphics.RectF();
        content.browseForTest();
        settle();
        pill.getDrawnRect(drawn);
        assertTrue(drawn.width() < pill.getWidth());
        content.setKeyboardTopPx(420);
        settle();
        layout();
        pill.getDrawnRect(drawn);
        assertEquals("the keyboard unfolds it", pill.getWidth(), drawn.width(), 0f);
        content.browseForTest();
        settle();
        pill.getDrawnRect(drawn);
        assertEquals("and keeps it whole", pill.getWidth(), drawn.width(), 0f);
    }

    /** Folded, a tap on the pill opens it and asks for the keyboard; a query keeps it whole. */
    @Test public void aTapOnTheFoldedPillOpensItAndAQueryKeepsItWhole() {
        AppDrawerSearchPillView pill = content.getSearchPill();
        android.graphics.RectF drawn = new android.graphics.RectF();
        content.browseForTest();
        settle();
        int[] asked = {0};
        content.setSearchKeyboardRequestListener(() -> asked[0]++);
        content.onSearchPillTapped();
        settle();
        pill.getDrawnRect(drawn);
        assertEquals(pill.getWidth(), drawn.width(), 0f);
        assertEquals(1, asked[0]);

        assertTrue(search.handleCodePoint('a', false));
        layout();
        content.browseForTest();
        settle();
        pill.getDrawnRect(drawn);
        assertEquals("a query keeps it whole", pill.getWidth(), drawn.width(), 0f);
    }

    /** Off the sheet the bar still folds into the round button in its corner. */
    @Test public void offTheSheetTheBarStillFoldsToTheRoundButton() {
        content.setSwitchAtBottom(false);
        layout();
        AppDrawerSearchPillView pill = content.getSearchPill();
        content.browseForTest();
        settle();
        android.graphics.RectF drawn = new android.graphics.RectF();
        pill.getDrawnRect(drawn);
        assertEquals("a circle", drawn.height(), drawn.width(), 1f);
        assertTrue("moved to a corner", Math.abs(drawn.centerX() - WIDTH / 2f) > 1f);
        assertEquals(1f, content.getSectionSwitch().getAlpha(), 0f);
    }

    private void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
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
