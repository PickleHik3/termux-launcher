package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.app.launcher.AppShelf;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedFolderItem;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * An open hands every drawer list what it already shows. These pin that a repeat rebinds nothing,
 * and that each thing a cell reads when it binds still rebinds when it changes.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppDrawerSameListTest {

    // ------------------------------------------------------------------ the app grid

    @Test public void theSameAppsHandedInAgainRebindNothing() {
        AppDrawerAppsAdapter adapter = new AppDrawerAppsAdapter(null);
        List<LauncherAppEntry> apps = apps(6);
        adapter.submit(apps);
        Changes changes = Changes.of(adapter);
        adapter.submit(new ArrayList<>(apps));
        adapter.submitItems(AppDrawerItemComposer.appsOnly(apps));
        assertEquals(0, changes.total());
    }

    @Test public void aReloadedAppRebindsTheGrid() {
        AppDrawerAppsAdapter adapter = new AppDrawerAppsAdapter(null);
        List<LauncherAppEntry> apps = apps(6);
        adapter.submit(apps);
        Changes changes = Changes.of(adapter);
        // The catalogue reloaded: the same app arrives as a new entry (a new icon or label).
        List<LauncherAppEntry> reloaded = new ArrayList<>(apps);
        reloaded.set(2, app(2));
        adapter.submit(reloaded);
        assertEquals(1, changes.all);
    }

    @Test public void aShorterOrReorderedListRebindsTheGrid() {
        AppDrawerAppsAdapter adapter = new AppDrawerAppsAdapter(null);
        List<LauncherAppEntry> apps = apps(6);
        adapter.submit(apps);
        Changes changes = Changes.of(adapter);
        adapter.submit(apps.subList(0, 5));
        assertEquals(1, changes.all);
        List<LauncherAppEntry> swapped = new ArrayList<>(apps.subList(0, 5));
        Collections.swap(swapped, 0, 1);
        adapter.submit(swapped);
        assertEquals(2, changes.all);
    }

    @Test public void pickupAndHighlightChangesRebindOnTheNextSubmission() {
        AppDrawerAppsAdapter adapter = new AppDrawerAppsAdapter(null);
        List<LauncherAppEntry> apps = apps(6);
        adapter.submit(apps);
        Changes changes = Changes.of(adapter);
        adapter.setPickupEnabled(true);
        adapter.submit(apps);
        assertEquals(1, changes.all);
        adapter.setPickupEnabled(true);
        adapter.submit(apps);
        assertEquals(1, changes.all);
        adapter.presetHighlight(3);
        adapter.submit(apps);
        assertEquals(2, changes.all);
        adapter.presetHighlight(3);
        adapter.submit(apps);
        assertEquals(2, changes.all);
    }

    @Test public void aFolderRowAloneRebindsOnARepeat() {
        AppDrawerAppsAdapter adapter = new AppDrawerAppsAdapter(null);
        List<LauncherAppEntry> apps = apps(3);
        adapter.submitItems(rowsWithFolderAt(apps, 1, "f1"));
        Changes changes = Changes.of(adapter);
        // The folder is read from the store again on every compose: the same folder, a new object.
        adapter.submitItems(rowsWithFolderAt(apps, 1, "f1"));
        assertEquals(0, changes.all);
        assertEquals(Collections.singletonList(1), changes.changedPositions);
        // Another folder in its place is another list.
        adapter.submitItems(rowsWithFolderAt(apps, 1, "f2"));
        assertEquals(1, changes.all);
    }

    @Test public void theSameDockRebindsNothingUntilItsLookChanges() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppShelf shelf = new AppShelf(new android.view.View(activity));
        AppDrawerAppsAdapter adapter = new AppDrawerAppsAdapter(null);
        List<LauncherAppEntry> apps = apps(4);
        adapter.setShelf(shelf);
        adapter.submit(apps);
        Changes changes = Changes.of(adapter);
        adapter.setShelf(shelf);
        adapter.submit(apps);
        assertEquals(0, changes.total());
        // Another icon size: every bound cell wears the old rendering.
        shelf.setIconSizePx(40);
        adapter.setShelf(shelf);
        assertEquals(1, changes.all);
        adapter.setShelf(shelf);
        assertEquals(1, changes.all);
        // A look that changes with no Dock handed over is still caught by the next list.
        shelf.setIconSizePx(48);
        adapter.submit(apps);
        assertEquals(2, changes.all);
        adapter.setShelf(null);
        assertEquals(3, changes.all);
    }

    /** The page behind the card changed, and with it the ink that reads there: the names follow. */
    @Test public void anotherInkOnTheCardRecoloursTheNames() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppShelf shelf = new AppShelf(new android.view.View(activity));
        AppDrawerAppsAdapter adapter = new AppDrawerAppsAdapter(null);
        shelf.setDrawerCardInk(Color.WHITE, Color.BLACK, Color.BLACK);
        adapter.setShelf(shelf);
        adapter.submit(apps(4));
        android.widget.FrameLayout parent = new android.widget.FrameLayout(activity);
        RecyclerView.ViewHolder cell = adapter.onCreateViewHolder(parent, adapter.getItemViewType(0));
        bind(adapter, cell);
        assertEquals(Color.BLACK, nameColour(cell));

        Changes changes = Changes.of(adapter);
        shelf.setDrawerCardInk(Color.BLACK, Color.WHITE, Color.WHITE);
        adapter.setShelf(shelf);
        assertEquals(1, changes.all);
        bind(adapter, cell);
        assertEquals(Color.WHITE, nameColour(cell));
    }

    /** A search result stands on a veil, not on the bare card: both its lines wear the veil's ink. */
    @Test public void aSearchResultWearsTheInkOfItsVeilAndTheCardsAgainWithoutOne() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppShelf shelf = new AppShelf(new android.view.View(activity));
        shelf.setDrawerCardInk(Color.BLACK, Color.WHITE, Color.WHITE);
        AppDrawerAppsAdapter adapter = new AppDrawerAppsAdapter(null);
        adapter.setSearchRowPresentation(true, app -> "Utilities");
        adapter.setShelf(shelf);
        adapter.submit(apps(1));
        adapter.setResultVeil(0x99FFFFFF, Color.BLACK);
        android.widget.FrameLayout parent = new android.widget.FrameLayout(activity);
        RecyclerView.ViewHolder cell = adapter.onCreateViewHolder(parent, adapter.getItemViewType(0));
        bind(adapter, cell);
        assertEquals(Color.BLACK, nameColour(cell));
        assertEquals(Color.BLACK, categoryColour(cell));

        adapter.setResultVeil(0, Color.TRANSPARENT);
        bind(adapter, cell);
        assertEquals(Color.WHITE, nameColour(cell));
        assertEquals(Color.WHITE, categoryColour(cell));
    }

    private static int categoryColour(RecyclerView.ViewHolder cell) {
        return 0xFF000000 | ((AppDrawerSearchResultRowView) cell.itemView).category.getCurrentTextColor();
    }

    @SuppressWarnings("unchecked")
    private static void bind(RecyclerView.Adapter<?> adapter, RecyclerView.ViewHolder cell) {
        ((RecyclerView.Adapter<RecyclerView.ViewHolder>) adapter).bindViewHolder(cell, 0);
    }

    private static int nameColour(RecyclerView.ViewHolder cell) {
        return ((AppDrawerAppCellView) cell.itemView).label.getCurrentTextColor();
    }

    @Test public void equalMetricsRebindNothing() {
        AppDrawerAppsAdapter adapter = new AppDrawerAppsAdapter(null);
        adapter.setMetrics(AppDrawerGridMetrics.resolve(1080f, 2.75f, 40f, 0, 0));
        adapter.submit(apps(4));
        Changes changes = Changes.of(adapter);
        adapter.setMetrics(AppDrawerGridMetrics.resolve(1080f, 2.75f, 40f, 0, 0));
        assertEquals(0, changes.total());
        adapter.setMetrics(AppDrawerGridMetrics.resolve(900f, 2.75f, 40f, 0, 0));
        assertEquals(1, changes.all);
    }

    // ------------------------------------------------------------------ the pages

    @Test public void thePagedGridKeepsItsPagesForARepeat() {
        AppDrawerHorizontalPageAdapter adapter = new AppDrawerHorizontalPageAdapter(null);
        adapter.setMetrics(AppDrawerHorizontalGridMetrics.resolve(1080f, 1800f, 2.75f, 40f, 0, 0));
        List<LauncherAppEntry> apps = apps(30);
        adapter.submit(apps);
        Changes changes = Changes.of(adapter);
        adapter.setMetrics(AppDrawerHorizontalGridMetrics.resolve(1080f, 1800f, 2.75f, 40f, 0, 0));
        adapter.setShelf(null);
        adapter.submit(new ArrayList<>(apps));
        assertEquals(0, changes.total());
        adapter.setPickupEnabled(true);
        adapter.submit(apps);
        assertEquals(1, changes.all);
        adapter.submit(apps.subList(0, 29));
        assertEquals(2, changes.all);
        adapter.setMetrics(AppDrawerHorizontalGridMetrics.resolve(1080f, 1500f, 2.75f, 40f, 0, 0));
        assertEquals(3, changes.all);
    }

    // ------------------------------------------------------------------ the categories

    @Test public void theSameBucketsKeepTheirTiles() {
        AppDrawerCategoryTileAdapter adapter = new AppDrawerCategoryTileAdapter(null);
        adapter.setMetrics(AppDrawerCategoryTileAdapterTest.metrics());
        List<LauncherAppEntry> social = apps(9);
        List<LauncherAppEntry> tools = apps(2);
        adapter.submit(buckets(social, tools));
        Changes changes = Changes.of(adapter);
        // Classified again from the same catalogue: new buckets holding the same apps.
        adapter.submit(buckets(social, tools));
        adapter.setMetrics(AppDrawerCategoryTileAdapterTest.metrics());
        adapter.setShelf(null);
        adapter.setPickupDelegate(null);
        assertEquals(0, changes.total());
        assertTrue(adapter.shows(buckets(social, tools)));
        // An app moved to the other category.
        adapter.submit(buckets(social.subList(0, 8), tools));
        assertEquals(1, changes.all);
    }

    @Test public void tilesThatGaveTheirPreviewsUpBindAgain() {
        AppDrawerCategoryTileAdapter adapter = new AppDrawerCategoryTileAdapter(null);
        adapter.setMetrics(AppDrawerCategoryTileAdapterTest.metrics());
        List<LauncherAppEntry> social = apps(9);
        List<LauncherAppEntry> tools = apps(2);
        adapter.submit(buckets(social, tools));
        Changes changes = Changes.of(adapter);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        adapter.releaseAttachedPreviews(new RecyclerView(activity));
        assertFalse(adapter.shows(buckets(social, tools)));
        adapter.submit(buckets(social, tools));
        assertEquals(1, changes.all);
        assertTrue(adapter.shows(buckets(social, tools)));
    }

    @Test public void aCategorysOpenListKeepsItsCellsForTheSameApps() {
        AppDrawerCategoryDetailAdapter adapter = new AppDrawerCategoryDetailAdapter(null);
        adapter.setMetrics(AppDrawerCategoryTileAdapterTest.metrics());
        List<LauncherAppEntry> apps = apps(5);
        adapter.submit(apps);
        Changes changes = Changes.of(adapter);
        adapter.submit(new ArrayList<>(apps));
        adapter.setMetrics(AppDrawerCategoryTileAdapterTest.metrics());
        adapter.setShelf(null);
        adapter.setPickupDelegate(null);
        assertEquals(0, changes.total());
        adapter.submit(Collections.emptyList());
        adapter.submit(apps);
        assertEquals(2, changes.all);
    }

    // ------------------------------------------------------------------ metrics equality

    /**
     * A list skips its rebind for equal metrics, so equality has to see every number: a field left
     * out would leave cells at the old size. Each field in turn makes two resolutions differ.
     */
    @Test public void metricsEqualityReadsEveryField() throws Exception {
        assertEveryFieldCounts(
            AppDrawerCategoryTileAdapterTest.metrics(), AppDrawerCategoryTileAdapterTest.metrics());
        assertEveryFieldCounts(
            AppDrawerHorizontalGridMetrics.resolve(1080f, 1800f, 2.75f, 40f, 0, 0),
            AppDrawerHorizontalGridMetrics.resolve(1080f, 1800f, 2.75f, 40f, 0, 0));
        assertEveryFieldCounts(
            AppDrawerGridMetrics.resolve(1080f, 2.75f, 40f, 0, 0),
            AppDrawerGridMetrics.resolve(1080f, 2.75f, 40f, 0, 0));
    }

    private static void assertEveryFieldCounts(Object a, Object b) throws Exception {
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        for (Field field : a.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true);
            Object kept = field.get(b);
            if (field.getType() == int.class) field.setInt(b, field.getInt(b) + 1);
            else if (field.getType() == float.class) field.setFloat(b, field.getFloat(b) + 1f);
            else throw new AssertionError("a field equality cannot be checked for: " + field);
            assertNotEquals(field.getName(), a, b);
            field.set(b, kept);
        }
        assertEquals(a, b);
    }

    // ------------------------------------------------------------------ fixtures

    /** What an adapter told its list, counted. */
    private static final class Changes extends RecyclerView.AdapterDataObserver {
        int all;
        final List<Integer> changedPositions = new ArrayList<>();
        int other;

        static Changes of(@NonNull RecyclerView.Adapter<?> adapter) {
            Changes changes = new Changes();
            adapter.registerAdapterDataObserver(changes);
            return changes;
        }

        int total() { return all + changedPositions.size() + other; }

        @Override public void onChanged() { all++; }
        @Override public void onItemRangeChanged(int start, int count) {
            for (int i = 0; i < count; i++) changedPositions.add(start + i);
        }
        @Override public void onItemRangeChanged(int start, int count, Object payload) {
            onItemRangeChanged(start, count);
        }
        @Override public void onItemRangeInserted(int start, int count) { other++; }
        @Override public void onItemRangeRemoved(int start, int count) { other++; }
        @Override public void onItemRangeMoved(int from, int to, int count) { other++; }
    }

    private static int sNextApp;

    private static LauncherAppEntry app(int index) {
        return new LauncherAppEntry(new AppRef("com.example.same" + sNextApp++, "Main"),
            "App " + index, new ColorDrawable(Color.RED));
    }

    private static List<LauncherAppEntry> apps(int count) {
        List<LauncherAppEntry> apps = new ArrayList<>();
        for (int i = 0; i < count; i++) apps.add(app(i));
        return apps;
    }

    private static List<AppDrawerItem> rowsWithFolderAt(List<LauncherAppEntry> apps, int position,
                                                        String folderId) {
        List<AppDrawerItem> rows = new ArrayList<>(AppDrawerItemComposer.appsOnly(apps));
        rows.add(position, AppDrawerItem.folder(new PinnedFolderItem(folderId, "Folder")));
        return rows;
    }

    private static List<AppDrawerCategoryBucket> buckets(List<LauncherAppEntry> social,
                                                         List<LauncherAppEntry> tools) {
        return Arrays.asList(new AppDrawerCategoryBucket(AppDrawerCategory.SOCIAL, social),
            new AppDrawerCategoryBucket(AppDrawerCategory.UTILITIES, tools));
    }
}
