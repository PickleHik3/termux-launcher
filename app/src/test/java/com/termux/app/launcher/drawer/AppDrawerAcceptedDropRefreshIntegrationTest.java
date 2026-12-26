package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import androidx.recyclerview.widget.RecyclerView;

import com.termux.app.launcher.AppShelf;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.data.LauncherConfigSnapshot;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.Arrays;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class AppDrawerAcceptedDropRefreshIntegrationTest {
    @Test public void acceptedProductionDropRecomposesVisibleItemsWithoutReopenInEveryPickupView() {
        for (AppDrawerViewType type : new AppDrawerViewType[] {
            AppDrawerViewType.VERTICAL, AppDrawerViewType.HORIZONTAL
        }) {
            Fixture fixture = new Fixture(type);
            assertNotNull(type.name(), fixture.visibleItemAt(0));
            assertNotNull(type.name(), fixture.visibleItemAt(1));

            LauncherConfigSnapshot before = fixture.repository.loadSnapshot();
            fixture.content.onDragStateChanged(true);
            assertTrue(type.name(), fixture.drag.applyDropMutation(
                fixture.source.appRef.stableId(), before.revision,
                AppDrawerItem.app(fixture.target)));

            // ACTION_DROP has committed, but the source holder remains stable until ACTION_DRAG_ENDED.
            assertNotNull(type.name(), fixture.visibleItemAt(1));
            assertEquals(type.name(), 1, fixture.repository.loadSnapshot().folders.size());

            fixture.content.onDragStateChanged(false);
            fixture.idleAndLayout();
            assertEquals(type.name(), AppDrawerItem.Kind.FOLDER,
                fixture.visibleItemAt(0).kind);
            assertNull(type.name(), fixture.visibleItemAt(1));
        }
    }

    /** An open drawer keeps its drawn icons through a pin or a folder; only a new icon redraws them. */
    @Test public void pinsAndFoldersKeepTheDrawnIconsAndANewIconRedrawsThem() {
        Fixture fixture = new Fixture(AppDrawerViewType.VERTICAL);
        int drawn = fixture.shelf.cellLookRevision();

        LauncherConfigSnapshot before = fixture.repository.loadSnapshot();
        fixture.content.onDragStateChanged(true);
        assertTrue(fixture.drag.applyDropMutation(fixture.source.appRef.stableId(),
            before.revision, AppDrawerItem.app(fixture.target)));
        fixture.content.onDragStateChanged(false);
        fixture.idleAndLayout();
        assertEquals("a folder made", drawn, fixture.shelf.cellLookRevision());

        ReflectionHelpers.callInstanceMethod(fixture.shelf, "pinEntryToTopLevel",
            ReflectionHelpers.ClassParameter.from(LauncherAppEntry.class, fixture.target));
        fixture.idleAndLayout();
        assertEquals("an app pinned", drawn, fixture.shelf.cellLookRevision());

        com.termux.app.launcher.model.PinnedIconOverride pack =
            new com.termux.app.launcher.model.PinnedIconOverride(
                com.termux.app.launcher.model.PinnedIconOverride.SOURCE_ICON_PACK,
                "com.pack", "beta_alt", "Beta");
        fixture.repository.savePinnedItems(Arrays.asList(
            new com.termux.app.launcher.model.PinnedAppItem(fixture.target.appRef, pack)));
        fixture.idleAndLayout();
        int pinIcon = fixture.shelf.cellLookRevision();
        assertTrue("an icon chosen for a pin", pinIcon != drawn);

        fixture.repository.saveAppIconOverride(fixture.source.appRef, pack);
        fixture.idleAndLayout();
        assertTrue("an icon chosen for the app everywhere",
            fixture.shelf.cellLookRevision() != pinIcon);
    }

    /** An app carried out of a folder and let go nowhere: the popup it left behind closes for real. */
    @Test public void aFolderAppLetGoNowhereClosesThePopupItLeft() {
        Fixture fixture = new Fixture(AppDrawerViewType.VERTICAL);
        assertTrue(fixture.drag.applyDropMutation(fixture.source.appRef.stableId(),
            fixture.repository.loadSnapshot().revision, AppDrawerItem.app(fixture.target)));
        fixture.idleAndLayout();
        String folderId = fixture.repository.loadSnapshot().drawerFolders().get(0).id;
        fixture.shelf.openFolderFromDrawer(folderId, fixture.content);
        fixture.idleAndLayout();
        assertTrue(fixture.shelf.isFolderPopupShowing(folderId));

        // Robolectric starts no system drag, so its events are handed over with the state one carries.
        Object carried = ReflectionHelpers.callConstructor(
            ReflectionHelpers.loadClass(AppShelf.class.getClassLoader(),
                AppShelf.class.getName() + "$FolderEntryDragState"),
            ReflectionHelpers.ClassParameter.from(String.class, folderId),
            ReflectionHelpers.ClassParameter.from(AppRef.class, fixture.source.appRef));
        for (int action : new int[] {android.view.DragEvent.ACTION_DRAG_STARTED,
                android.view.DragEvent.ACTION_DRAG_ENDED}) {
            android.view.DragEvent event = org.robolectric.shadow.api.Shadow.newInstanceOf(
                android.view.DragEvent.class);
            ReflectionHelpers.setField(event, "mAction", action);
            ReflectionHelpers.setField(event, "mLocalState", carried);
            fixture.content.dispatchDragEvent(event);
        }

        assertFalse(fixture.shelf.isFolderPopupShowing(folderId));
    }

    private static final class Fixture {
        final Activity activity;
        final AppShelf shelf;
        final AppDrawerContentView content;
        final LauncherConfigRepository repository;
        final AppDrawerDragController drag;
        final LauncherAppEntry source = app("com.example.alpha", "Alpha");
        final LauncherAppEntry target = app("com.example.beta", "Beta");

        Fixture(AppDrawerViewType type) {
            // Another test's catalogue, left loaded in this process, holds neither app.
            LauncherAppDataProvider.resetForTest();
            activity = Robolectric.buildActivity(Activity.class).setup().get();
            repository = new LauncherConfigRepository(new Store());
            // A config already there, as on a phone: its first read writes nothing the shelf hears.
            repository.loadSnapshot();
            FrameLayout root = new FrameLayout(activity);
            activity.setContentView(root);
            shelf = new AppShelf(root);
            shelf.setConfigRepository(repository);
            shelf.attach();
            List<LauncherAppEntry> apps = Arrays.asList(source, target);
            ReflectionHelpers.setField(shelf, "heldApps", apps);

            AppDrawerSearchController search = new AppDrawerSearchController();
            search.setHost(new AppDrawerSearchController.Host() {
                @Override public boolean isSearchActive() { return true; }
                @Override public void onSearchCommitRequested() { }
                @Override public void onSearchDismissRequested() { }
            });
            content = new AppDrawerContentView(activity, shelf);
            content.setInteractive(true);
            content.setViewType(type);
            float density = activity.getResources().getDisplayMetrics().density;
            content.setMetrics(AppDrawerGridMetrics.resolve(720, density, 30));
            content.setHorizontalMetrics(AppDrawerHorizontalGridMetrics.resolve(
                720, content.horizontalPagerUsableHeight(1280), density, 11, 4, 2));
            content.bind(null, search);
            search.setCatalogue(apps);

            root.addView(content, new FrameLayout.LayoutParams(720, 1280));
            drag = new AppDrawerDragController(shelf,
                new AppDrawerDragOverlayView(activity), content);
            idleAndLayout();
        }

        AppDrawerItem visibleItemAt(int index) {
            if (content.getViewType() == AppDrawerViewType.HORIZONTAL) {
                return content.getHorizontalAdapter().itemAt(index);
            }
            RecyclerView.Adapter<?> raw = content.getGrid().getAdapter();
            return raw instanceof AppDrawerAppsAdapter
                ? ((AppDrawerAppsAdapter) raw).itemAt(index) : null;
        }

        void idleAndLayout() {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            View root = activity.findViewById(android.R.id.content);
            root.measure(View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 720, 1280);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        }
    }

    private static LauncherAppEntry app(String packageName, String label) {
        return new LauncherAppEntry(new AppRef(packageName, "Main"), label,
            new ColorDrawable(Color.RED));
    }

    private static final class Store implements LauncherConfigRepository.PreferencesStore {
        String raw = "";
        @Override public String getPinnedItemsV2() { return raw; }
        @Override public int getPinnedItemsSchemaVersion() { return 0; }
        @Override public boolean commitPinnedItems(String value, int version) {
            raw = value;
            return true;
        }
        @Override public String getLegacyDefaultButtons() { return ""; }
    }
}
