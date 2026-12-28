package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;

import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherUsageStatsStore;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppDrawerContentCategoriesTest {
    private static final int WIDTH = 360;
    private static final int HEIGHT = 640;
    private AppDrawerContentView content;
    private AppDrawerSearchController search;

    @Before public void setUp() {
        LauncherUsageStatsStore.getInstance(RuntimeEnvironment.getApplication()).clear();
        search = new AppDrawerSearchController();
        search.setHost(new AppDrawerSearchController.Host() {
            @Override public boolean isSearchActive() { return true; }
            @Override public void onSearchCommitRequested() {}
            @Override public void onSearchDismissRequested() {}
        });
        content = new AppDrawerContentView(RuntimeEnvironment.getApplication());
        content.setViewType(AppDrawerViewType.CATEGORIES);
        content.setCategoryMetrics(AppDrawerCategoryGridMetrics.resolve(WIDTH,
            content.horizontalPagerUsableHeight(HEIGHT), 1, 16, 16, 24, 8 * 1024 * 1024));
        content.setInteractive(true);
        content.bind(null, search);
        search.setCatalogue(apps());
        layout();
    }

    /**
     * The catalogue can be empty for a moment (pong, 2026-11-11): the drawer opened
     * while it reloads keeps the icons it had instead of flashing "Nothing here yet".
     */
    @Test public void aReloadingCatalogueKeepsTheIconsAndNeverShowsTheEmptyState() {
        int tiles = content.getCategoryView().getTileAdapter().getItemCount();
        assertTrue(tiles > 0);
        LauncherAppDataProvider provider =
            LauncherAppDataProvider.getInstance(RuntimeEnvironment.getApplication());
        provider.invalidate();
        content.bind(provider, search);
        layout();
        assertEquals(View.GONE, content.getCategoryView().getEmptyState().getVisibility());
        assertEquals(tiles, content.getCategoryView().getTileAdapter().getItemCount());
        provider.invalidate();
    }

    /** Terminal, Assistant and Display are added to the Dock or Home, not listed beside the apps. */
    @Test public void theLaunchersOwnEntriesAreNotListed() {
        LauncherAppDataProvider provider =
            LauncherAppDataProvider.getInstance(RuntimeEnvironment.getApplication());
        provider.loadBlockingForTest();
        assertTrue("the provider still holds them, for the Dock and Home", provider.getAllApps().stream()
            .anyMatch(app -> com.termux.app.launcher.LauncherEntries.isEntry(app.appRef)));

        content.bind(provider, search);

        assertTrue(search.results().stream()
            .noneMatch(app -> com.termux.app.launcher.LauncherEntries.isEntry(app.appRef)));
        LauncherAppDataProvider.resetForTest();
    }

    /**
     * Back on an open drawer (pong, 2026-11-20): the drawer stops taking touches at once, but the
     * card keeps its categories while it closes; "Nothing here yet" flashed in for the whole close.
     */
    @Test public void aClosingDrawerKeepsItsCategoriesUntilItIsGone() {
        AppDrawerCategoryView view = content.getCategoryView();
        int tiles = view.getTileAdapter().getItemCount();
        assertTrue(tiles > 0);
        content.setInteractive(false);
        layout();
        assertEquals(View.GONE, view.getEmptyState().getVisibility());
        assertEquals(View.VISIBLE, view.getOverview().getVisibility());
        assertEquals(tiles, view.getTileAdapter().getItemCount());
    }

    /**
     * A closed drawer keeps its tiles, so the next open binds none of them, and puts them back to
     * the first row, so it opens at the top however far down it was left.
     */
    @Test public void aCloseKeepsTheTilesAndTheOverviewOpensAtTheTop() {
        // Short enough that the tiles scroll.
        content.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT / 3, View.MeasureSpec.EXACTLY));
        content.layout(0, 0, WIDTH, HEIGHT / 3);
        AppDrawerCategoryView view = content.getCategoryView();
        androidx.recyclerview.widget.RecyclerView overview =
            (androidx.recyclerview.widget.RecyclerView) view.getOverview();
        overview.scrollBy(0, 400);
        assertTrue("the fixture's tiles must scroll", overview.canScrollVertically(-1));
        int[] changes = {0};
        view.getTileAdapter().registerAdapterDataObserver(
            new androidx.recyclerview.widget.RecyclerView.AdapterDataObserver() {
                @Override public void onChanged() { changes[0]++; }
            });

        content.setInteractive(false);
        content.resetDrawerFx();
        content.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT / 3, View.MeasureSpec.EXACTLY));
        content.layout(0, 0, WIDTH, HEIGHT / 3);

        assertFalse(overview.canScrollVertically(-1));
        assertEquals(0, changes[0]);

        // Already at the top, a second close asks the tiles for nothing.
        content.resetDrawerFx();
        assertFalse(overview.isLayoutRequested());
    }

    @Test public void theEmptyStateWaitsForTheCatalogueAndShowsOnceItIsTrulyEmpty() {
        AppDrawerCategoryView view = content.getCategoryView();
        view.setCatalogueLoaded(false);
        view.submitBuckets(Collections.emptyList());
        assertEquals("loading: nothing", View.GONE, view.getEmptyState().getVisibility());
        view.setCatalogueLoaded(true);
        assertEquals("loaded and empty", View.VISIBLE, view.getEmptyState().getVisibility());
    }

    @Test public void categoryOverviewUsesFullWidthAndRemovesEveryOtherSurface() {
        assertEquals(View.VISIBLE, content.getCategoryView().getVisibility());
        assertEquals(View.GONE, content.getGrid().getVisibility());
        assertEquals(View.GONE, content.getHorizontalPager().getVisibility());
        assertEquals(View.GONE, content.getPageIndicator().getVisibility());
        assertEquals(View.GONE, content.getRopeColumn().getVisibility());
        assertFalse(content.isColumnActive());
        assertEquals(WIDTH, content.getCategoryView().getWidth());
        assertTrue(content.getCategoryView().getTileAdapter().getItemCount() > 0);
    }

    @Test public void focuslessQueryCancelsDetailUsesFlatFullWidthGridAndClearsToOverview() {
        expandFirst();
        assertEquals(AppDrawerCategoryExpansionModel.State.EXPANDED,
            content.getCategoryView().expansionState());
        assertTrue(search.handleCodePoint('a', false));
        layout();
        assertTrue(content.hasQuery());
        assertEquals(AppDrawerCategoryExpansionModel.State.OVERVIEW,
            content.getCategoryView().expansionState());
        assertEquals(View.GONE, content.getCategoryView().getVisibility());
        assertEquals(View.VISIBLE, content.getGrid().getVisibility());
        assertEquals(WIDTH, content.getGrid().getWidth());
        assertEquals(View.GONE, content.getRopeColumn().getVisibility());

        assertTrue(content.clearQueryIfPresent());
        layout();
        assertEquals(View.VISIBLE, content.getCategoryView().getVisibility());
        assertEquals(View.GONE, content.getGrid().getVisibility());
        assertEquals(AppDrawerCategoryExpansionModel.State.OVERVIEW,
            content.getCategoryView().expansionState());
    }

    @Test public void clearingSearchRecyclesRenderedGridCellsBeforeCategoryPreviewsBind() {
        LauncherAppEntry entry = new LauncherAppEntry(new AppRef("com.example.rendered", "Main"),
            "Alpha", new ColorDrawable(Color.RED), false, ApplicationInfo.CATEGORY_SOCIAL, 0);
        search.setCatalogue(Collections.singletonList(entry));
        assertTrue(search.handleCodePoint('a', false));
        layout();
        RecyclerView grid = content.getGrid();
        assertTrue(grid.getChildCount() > 0);
        AppDrawerAppsAdapter.Cell searchHolder = (AppDrawerAppsAdapter.Cell)
            grid.getChildViewHolder(grid.getChildAt(0));
        assertNotNull(searchHolder.icon.getDrawable());

        assertTrue(content.clearQueryIfPresent());
        assertNull(searchHolder.icon.getDrawable());
        layout();
        AppDrawerCategoryTileView tile = (AppDrawerCategoryTileView)
            content.getCategoryView().getOverview().getChildAt(0);
        assertNotNull(tile.icons[0].getDrawable());
    }

    @Test public void categoriesObserveSharedUsageLaunchesAndClearsAfterInitialClassification() {
        LauncherAppEntry entry = apps().get(0);
        search.setCatalogue(Collections.singletonList(entry));
        assertNull(bucket(AppDrawerCategory.SUGGESTIONS));

        LauncherUsageStatsStore.getInstance(RuntimeEnvironment.getApplication())
            .recordLaunch(entry.appRef.stableId());
        search.setCatalogue(Collections.singletonList(entry));
        assertEquals(entry, bucket(AppDrawerCategory.SUGGESTIONS).entries().get(0));

        LauncherUsageStatsStore.getInstance(RuntimeEnvironment.getApplication()).clear();
        search.setCatalogue(Collections.singletonList(entry));
        assertNull(bucket(AppDrawerCategory.SUGGESTIONS));
    }

    @Test public void categoriesSearchShowsRowsWithCategoryLinesAndACountLabel() {
        search.setCatalogue(Collections.singletonList(apps().get(0)));
        assertTrue(search.handleCodePoint('a', false));
        layout();
        RecyclerView grid = content.getGrid();
        assertEquals(1, ((androidx.recyclerview.widget.GridLayoutManager)
            grid.getLayoutManager()).getSpanCount());
        assertEquals(View.VISIBLE, content.getResultsLabel().getVisibility());
        assertEquals(View.GONE, content.getNoResultsView().getVisibility());
        assertEquals("1 RESULT", content.getResultsLabel().getText().toString());
        assertTrue(grid.getChildCount() > 0);
        View row = grid.getChildAt(0);
        assertTrue(row instanceof AppDrawerSearchResultRowView);
        AppDrawerSearchResultRowView resultRow = (AppDrawerSearchResultRowView) row;
        assertEquals("Alpha", resultRow.label.getText().toString());
        // "Alpha" is CATEGORY_SOCIAL in this fixture; the second line names its real bucket.
        assertEquals(RuntimeEnvironment.getApplication().getString(
            com.termux.R.string.app_drawer_category_social),
            resultRow.category.getText().toString());

        assertTrue(content.clearQueryIfPresent());
        layout();
        assertEquals(View.GONE, content.getResultsLabel().getVisibility());
        assertTrue(((androidx.recyclerview.widget.GridLayoutManager)
            grid.getLayoutManager()).getSpanCount() > 1);
    }

    @Test public void categoriesSearchWithNoMatchesShowsTheNoResultsState() {
        assertTrue(search.handleCodePoint('z', false));
        assertTrue(search.handleCodePoint('q', false));
        assertTrue(search.handleCodePoint('x', false));
        layout();
        assertTrue(search.results().isEmpty());
        assertEquals(View.VISIBLE, content.getNoResultsView().getVisibility());
        assertEquals(RuntimeEnvironment.getApplication().getString(
            com.termux.R.string.app_drawer_search_no_results_label),
            content.getResultsLabel().getText().toString());
    }

    @Test public void backHierarchyClearsQueryThenCollapsesThenOffersDrawerClose() {
        search.handleCodePoint('a', false);
        assertTrue(content.handleBackInDrawer());
        assertFalse(content.hasQuery());
        expandFirst();
        assertTrue(content.handleBackInDrawer());
        content.advanceDrawerFx(1, 1f / 60f, true);
        assertEquals(AppDrawerCategoryExpansionModel.State.OVERVIEW,
            content.getCategoryView().expansionState());
        assertFalse(content.handleBackInDrawer());
    }

    @Test public void packageRefreshRetainsSelectedCategoryAndAbortsWhenItBecomesEmpty() {
        expandFirst();
        String selected = content.getCategoryView().getTileAdapter().bucketAt(0).category.slug;
        search.setCatalogue(apps());
        layout();
        assertEquals(AppDrawerCategoryExpansionModel.State.EXPANDED,
            content.getCategoryView().expansionState());
        assertEquals(selected, content.getCategoryView().getTileAdapter().bucketAt(0).category.slug);

        // The first fixed bucket for this fixture is Social. Removing its only entry omits the tile
        // and aborts the selected detail atomically.
        List<LauncherAppEntry> withoutSocial = new ArrayList<>(apps());
        withoutSocial.remove(0);
        search.setCatalogue(withoutSocial);
        layout();
        assertEquals(AppDrawerCategoryExpansionModel.State.OVERVIEW,
            content.getCategoryView().expansionState());
    }

    /** An update keeps the app's id; its tile must still take the new entry, which draws the new icon. */
    @Test public void anUpdatedAppReplacesItsOldEntryInTheTiles() {
        LauncherAppEntry before = apps().get(0);
        LauncherAppEntry after = new LauncherAppEntry(before.appRef, before.label, null, false,
            before.applicationCategory, 0L, 2L);
        search.setCatalogue(Collections.singletonList(before));
        search.setCatalogue(Collections.singletonList(after));
        layout();
        List<LauncherAppEntry> shown = new java.util.ArrayList<>();
        for (AppDrawerCategoryBucket tile : content.getCategoryView().getTileAdapter().buckets())
            shown.addAll(tile.previews());
        assertFalse(shown.isEmpty());
        for (LauncherAppEntry entry : shown) assertSame(after, entry);
    }

    @Test public void zeroCatalogueShowsNonFocusableEmptyStateAndLeavesBodyAsCloseChrome() {
        search.setCatalogue(Collections.emptyList());
        layout();
        assertEquals(View.VISIBLE, content.getCategoryView().getEmptyState().getVisibility());
        assertFalse(content.getCategoryView().getEmptyState().isFocusable());
        float x = content.getCategoryView().getLeft() + WIDTH / 2f;
        float y = content.getCategoryView().getTop() + content.getCategoryView().getHeight() / 2f;
        assertFalse(content.ownsPoint(x, y));
    }

    private void expandFirst() {
        AppDrawerCategoryView categories = content.getCategoryView();
        AppDrawerCategoryBucket bucket = categories.getTileAdapter().bucketAt(0);
        AppDrawerCategoryTileView tile = (AppDrawerCategoryTileView)
            categories.getOverview().getChildAt(0);
        categories.onExpandRequested(bucket, tile);
        layout();
        content.advanceDrawerFx(1, 1f / 60f, true);
        layout();
    }

    /**
     * A short block at the bottom keeps its positions across a keyboard resize, so no scroll is
     * sent; the count band still follows the block.
     */
    @Test public void bottomResultsLabelFollowsKeyboardResize() {
        content.setSearchAtBottom(true);
        search.setCatalogue(Collections.singletonList(apps().get(0)));
        assertTrue(search.handleCodePoint('a', false));
        layout();
        assertTrue(((androidx.recyclerview.widget.GridLayoutManager)
            content.getGrid().getLayoutManager()).getReverseLayout());
        float tall = content.getResultsLabel().getTranslationY();
        assertTrue("a short block pulls the band down to it", tall > 0f);
        content.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT / 2, View.MeasureSpec.EXACTLY));
        content.layout(0, 0, WIDTH, HEIGHT / 2);
        float short_ = content.getResultsLabel().getTranslationY();
        assertTrue("the band follows the block up", short_ < tall);
    }

    private void layout() {
        content.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        content.layout(0, 0, WIDTH, HEIGHT);
    }

    private AppDrawerCategoryBucket bucket(AppDrawerCategory category) {
        for (AppDrawerCategoryBucket bucket : content.getCategoryView().getTileAdapter().buckets())
            if (bucket.category == category) return bucket;
        return null;
    }

    static List<LauncherAppEntry> apps() {
        return Arrays.asList(
            app("com.example.social", "Alpha", ApplicationInfo.CATEGORY_SOCIAL),
            app("com.example.work", "Beta", ApplicationInfo.CATEGORY_PRODUCTIVITY),
            app("com.example.tool", "Gamma", ApplicationInfo.CATEGORY_ACCESSIBILITY),
            app("com.example.game", "Delta", ApplicationInfo.CATEGORY_GAME),
            app("com.example.photo", "Epsilon", ApplicationInfo.CATEGORY_IMAGE),
            app("com.example.maps", "Zeta", ApplicationInfo.CATEGORY_MAPS),
            app("com.example.news", "Eta", ApplicationInfo.CATEGORY_NEWS),
            app("com.example.unknown", "Theta", ApplicationInfo.CATEGORY_UNDEFINED));
    }

    static LauncherAppEntry app(String pkg, String label, int category) {
        return new LauncherAppEntry(new AppRef(pkg, "Main"), label, null, false, category, 0);
    }
}
