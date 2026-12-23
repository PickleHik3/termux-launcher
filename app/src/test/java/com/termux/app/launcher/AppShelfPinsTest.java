package com.termux.app.launcher;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.termux.R;
import com.termux.app.launcher.LauncherEntries;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * What the shelf writes to the Dock's pins and what it leaves alone: only an app that is really gone
 * loses its pin, and a change made here never undoes one it had not heard of (#77).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AppShelfPinsTest {

    private Activity activity;
    private AppShelf shelf;

    @Before public void setUp() {
        LauncherAppDataProvider.resetForTest();
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        View host = new View(activity);
        activity.setContentView(host);
        shelf = new AppShelf(host);
        shelf.attach();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void aPinWrittenWhileTheWindowWasAwayIsKnownWhenItReturns() {
        LauncherConfigRepository store = new LauncherConfigRepository(new Store());
        shelf.setConfigRepository(store);
        shelf.detach();
        PinnedAppItem terminal = new PinnedAppItem(LauncherEntries.terminal());
        store.savePinnedItems(Collections.singletonList(terminal));

        shelf.attach();

        List<PinnedItem> known = ReflectionHelpers.getField(shelf, "pinnedItems");
        assertEquals(0, AppShelf.indexOfSamePin(known, terminal));
    }

    @Test public void aStillPressNeverRunsTheMenuRowUnderIt() {
        int slop = 21;
        assertFalse("held still, even with a row under the finger",
            AppShelf.menuReleaseCommits(true, 0f, slop));
        assertFalse("a tremor inside the arm distance",
            AppShelf.menuReleaseCommits(true, slop * 0.5f, slop));
        assertFalse("travel without a row",
            AppShelf.menuReleaseCommits(false, slop * 4f, slop));
        assertTrue("slid onto a row",
            AppShelf.menuReleaseCommits(true, slop * 4f, slop));
    }

    @Test public void unpinningFromAStaleCopyKeepsThePinsItMissed() throws Exception {
        PinnedAppItem terminal = new PinnedAppItem(LauncherEntries.terminal());
        PinnedAppItem alpha = new PinnedAppItem(new AppRef("com.example.alpha", "com.example.alpha.Main"));
        PinnedAppItem beta = new PinnedAppItem(new AppRef("com.example.beta", "com.example.beta.Main"));
        LauncherConfigRepository store = new LauncherConfigRepository(new Store());
        store.savePinnedItems(new ArrayList<PinnedItem>(java.util.Arrays.asList(terminal, alpha, beta)));
        // No idle: a catalogue load would prune the two made-up apps before the unpin runs.
        shelf.setConfigRepository(store);
        // The copy here fell behind: it still holds only the Terminal entry.
        ReflectionHelpers.setField(shelf, "pinnedItems",
            new ArrayList<PinnedItem>(Collections.singletonList(terminal)));

        java.lang.reflect.Method removePinnedAt =
            AppShelf.class.getDeclaredMethod("removePinnedAt", int.class);
        removePinnedAt.setAccessible(true);
        removePinnedAt.invoke(shelf, 0);

        List<PinnedItem> left = store.loadPinnedItems();
        assertEquals(2, left.size());
        assertEquals(alpha.appRef.stableId(), ((PinnedAppItem) left.get(0)).appRef.stableId());
        assertEquals(beta.appRef.stableId(), ((PinnedAppItem) left.get(1)).appRef.stableId());
    }

    /** Every Linux app is listed under one package, so looking one up by its package finds any of them. */
    @Test public void aRemovedLinuxAppsPinNeverBecomesAnotherLinuxApp() {
        AppRef kept = com.termux.app.x11.X11Apps.ref("kept");
        LauncherConfigRepository store = new LauncherConfigRepository(new Store());
        store.savePinnedItems(java.util.Arrays.<PinnedItem>asList(new PinnedAppItem(LauncherEntries.terminal()),
            new PinnedAppItem(com.termux.app.x11.X11Apps.ref("removed"))));
        shelf.setConfigRepository(store);
        ReflectionHelpers.setField(shelf, "heldApps", new ArrayList<>(Collections.singletonList(
            new com.termux.app.launcher.model.LauncherAppEntry(kept, "Kept", null))));

        catalogueListsDisplay(true);
        ReflectionHelpers.callInstanceMethod(shelf, "pruneUnavailablePinnedItems");

        List<PinnedItem> left = store.loadPinnedItems();
        assertEquals(1, left.size());
        assertEquals(LauncherEntries.terminal().stableId(), ((PinnedAppItem) left.get(0)).appRef.stableId());
    }

    /** Show Linux apps in drawer off takes them out of the catalogue; turning it on again brings the pins back. */
    @Test public void linuxPinsStayWhileTheDrawerDoesNotListLinuxApps() {
        PinnedFolderItem folder = new PinnedFolderItem("tools", "Tools");
        folder.apps.add(new PinnedAppItem(LauncherEntries.terminal()));
        folder.apps.add(new PinnedAppItem(com.termux.app.x11.X11Apps.ref("gimp")));
        LauncherConfigRepository store = new LauncherConfigRepository(new Store());
        store.savePinnedItems(java.util.Arrays.<PinnedItem>asList(folder,
            new PinnedAppItem(com.termux.app.x11.X11Apps.ref("firefox")),
            new PinnedAppItem(new AppRef("com.example.gone", "com.example.gone.Main"))));
        shelf.setConfigRepository(store);
        ReflectionHelpers.setField(shelf, "heldApps", new ArrayList<>(Collections.singletonList(
            new com.termux.app.launcher.model.LauncherAppEntry(
                new AppRef("com.example.alpha", "com.example.alpha.Main"), "Alpha", null))));
        catalogueListsDisplay(false);

        ReflectionHelpers.callInstanceMethod(shelf, "pruneUnavailablePinnedItems");

        List<PinnedItem> left = store.loadPinnedItems();
        assertEquals("only the uninstalled Android app is gone", 2, left.size());
        assertEquals(2, ((PinnedFolderItem) left.get(0)).apps.size());
        assertEquals(com.termux.app.x11.X11Apps.ref("firefox").stableId(),
            ((PinnedAppItem) left.get(1)).appRef.stableId());
    }

    /** Choose apps cannot show a Linux app the catalogue does not list, so saving must not untick it. */
    @Test public void savingAFoldersAppsKeepsTheLinuxAppsItCouldNotShow() {
        AppRef alpha = new AppRef("com.example.alpha", "com.example.alpha.Main");
        PinnedFolderItem folder = new PinnedFolderItem("tools", "Tools");
        folder.apps.add(new PinnedAppItem(alpha));
        folder.apps.add(new PinnedAppItem(com.termux.app.x11.X11Apps.ref("gimp")));
        List<com.termux.app.launcher.model.LauncherAppEntry> shown = new ArrayList<>(Collections.singletonList(
            new com.termux.app.launcher.model.LauncherAppEntry(alpha, "Alpha", null)));
        ReflectionHelpers.setField(shelf, "heldApps", shown);
        catalogueListsDisplay(false);

        List<PinnedAppItem> saved = ReflectionHelpers.callInstanceMethod(shelf, "collectSelectedFolderApps",
            ReflectionHelpers.ClassParameter.from(PinnedFolderItem.class, folder),
            ReflectionHelpers.ClassParameter.from(List.class, shown),
            ReflectionHelpers.ClassParameter.from(java.util.Set.class, Collections.singleton(alpha.stableId())));

        assertEquals(2, saved.size());
        assertEquals(com.termux.app.x11.X11Apps.ref("gimp").stableId(), saved.get(1).appRef.stableId());
    }

    /** The Display entry is in the catalogue exactly while Linux apps are listed. */
    private void catalogueListsDisplay(boolean listed) {
        java.util.Map<String, com.termux.app.launcher.model.LauncherAppEntry> byId = ReflectionHelpers.getField(
            com.termux.app.launcher.data.LauncherAppDataProvider.getInstance(activity), "cachedById");
        AppRef display = LauncherEntries.display();
        if (listed) byId.put(display.stableId(),
            new com.termux.app.launcher.model.LauncherAppEntry(display, "Display", null));
        else byId.remove(display.stableId());
    }

    @Test public void uninstallingAPinnedAppLeavesAFolderWhereItWasPutInTheDrawer() {
        PinnedFolderItem folder = new PinnedFolderItem("tools", "Tools");
        folder.apps.add(new PinnedAppItem(LauncherEntries.terminal()));
        folder.apps.add(new PinnedAppItem(LauncherEntries.assistant()));
        folder.drawerAnchor = PinnedFolderItem.DRAWER_ANCHOR_END;
        LauncherConfigRepository store = new LauncherConfigRepository(new Store());
        store.savePinnedItems(java.util.Arrays.<PinnedItem>asList(folder,
            new PinnedAppItem(new AppRef("com.example.gone", "com.example.gone.Main"))));
        shelf.setConfigRepository(store);
        ReflectionHelpers.setField(shelf, "heldApps", new ArrayList<>(Collections.singletonList(
            new com.termux.app.launcher.model.LauncherAppEntry(
                new AppRef("com.example.alpha", "com.example.alpha.Main"), "Alpha", null))));

        ReflectionHelpers.callInstanceMethod(shelf, "pruneUnavailablePinnedItems");

        List<PinnedItem> left = store.loadPinnedItems();
        assertEquals("the uninstalled app is gone", 1, left.size());
        assertEquals(PinnedFolderItem.DRAWER_ANCHOR_END, ((PinnedFolderItem) left.get(0)).drawerAnchor);
    }

    @Test public void theCatalogueLoadNeverPrunesTheLauncherEntries() throws Exception {
        PinnedAppItem terminal = new PinnedAppItem(LauncherEntries.terminal());
        PinnedAppItem gone = new PinnedAppItem(new AppRef("com.example.gone", "com.example.gone.Main"));
        LauncherConfigRepository store = new LauncherConfigRepository(new Store());
        store.savePinnedItems(new ArrayList<PinnedItem>(java.util.Arrays.asList(terminal, gone)));
        shelf.setConfigRepository(store);
        // A catalogue that holds one installed app and has not resolved the entries (an upgrade's
        // package-change reload): the made-up app is pruned, the Terminal entry stays.
        ReflectionHelpers.setField(shelf, "heldApps", new ArrayList<>(Collections.singletonList(
            new com.termux.app.launcher.model.LauncherAppEntry(
                new AppRef("com.example.alpha", "com.example.alpha.Main"), "Alpha", null))));

        java.lang.reflect.Method prune =
            AppShelf.class.getDeclaredMethod("pruneUnavailablePinnedItems");
        prune.setAccessible(true);
        prune.invoke(shelf);

        List<PinnedItem> left = store.loadPinnedItems();
        assertEquals(1, left.size());
        assertEquals(terminal.appRef.stableId(), ((PinnedAppItem) left.get(0)).appRef.stableId());
    }

    /** The drawer lists the provider's apps on any page; dropping one on another works from that list. */
    @Test public void twoAppsTheDrawerListsMakeAFolderThoughTheShelfWasToldOfNoList() {
        com.termux.app.launcher.model.LauncherAppEntry alpha = new com.termux.app.launcher.model.LauncherAppEntry(
            new AppRef("com.example.alpha", "com.example.alpha.Main"), "Alpha", null);
        com.termux.app.launcher.model.LauncherAppEntry beta = new com.termux.app.launcher.model.LauncherAppEntry(
            new AppRef("com.example.beta", "com.example.beta.Main"), "Beta", null);
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(activity);
        ReflectionHelpers.setField(provider, "cachedApps", java.util.Arrays.asList(alpha, beta));
        ReflectionHelpers.setField(provider, "loaded", true);
        LauncherConfigRepository store = new LauncherConfigRepository(new Store());
        shelf.setAppDataProvider(provider);
        shelf.setConfigRepository(store);

        assertEquals(LauncherConfigRepository.MutationResult.APPLIED, shelf.createDrawerFolder(
            store.loadSnapshot().revision, alpha, beta.appRef.stableId()));

        assertEquals(2, store.loadSnapshot().drawerFolders().get(0).apps.size());
    }

    @Test public void aPinIsFoundByWhatItIsNotWhereItSat() {
        PinnedAppItem terminal = new PinnedAppItem(LauncherEntries.terminal());
        PinnedAppItem alpha = new PinnedAppItem(new AppRef("com.example.alpha", "com.example.alpha.Main"));
        List<PinnedItem> items = new ArrayList<PinnedItem>(java.util.Arrays.asList(alpha, terminal));
        assertEquals(1, AppShelf.indexOfSamePin(items,
            new PinnedAppItem(LauncherEntries.terminal())));
        assertEquals(-1, AppShelf.indexOfSamePin(items,
            new PinnedAppItem(LauncherEntries.display())));
    }

    private static final class Store implements LauncherConfigRepository.PreferencesStore {
        String raw = "{\"schemaVersion\":5,\"items\":[],\"folders\":[]}";
        @Override public String getPinnedItemsV2() { return raw; }
        @Override public int getPinnedItemsSchemaVersion() { return 5; }
        @Override public boolean commitPinnedItems(String value, int version) {
            raw = value;
            return true;
        }
        @Override public String getLegacyDefaultButtons() { return ""; }
    }
}
