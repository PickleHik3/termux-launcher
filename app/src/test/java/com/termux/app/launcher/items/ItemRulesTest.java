package com.termux.app.launcher.items;

import com.termux.app.controlbar.DeckPins;
import com.termux.app.launcher.data.LauncherFolderMutator;
import com.termux.app.launcher.folder.FolderDragOrder;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.launcher.widget.HomeFolderPolicy;
import com.termux.app.launcher.widget.LauncherWidgetRecord.FolderApp;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * {@link ItemRules}: what may go where, and the old surface rules run over the same cases (spec
 * 1.3). Where the old rules differ the test says so by name; those cases go to the developer.
 */
public class ItemRulesTest {

    private static final ItemRules.Capacities CAPS = ItemRules.Capacities.DEFAULT;
    private static final List<Integer> PAGES = Collections.singletonList(1);

    // ids: Home page 1 holds a widget (2x2 at 0,0), an app at (2,0), a shortcut at (3,0) and a
    // folder of two at (2,1); the dock holds an app, a folder of two and the same app as on Home;
    // the drawer holds one folder of two.
    private static final int WIDGET = 1, HOME_APP = 2, SHORTCUT = 3, HOME_FOLDER = 4;
    private static final int DOCK_APP = 10, DOCK_FOLDER = 11, DOCK_SAME = 12;
    private static final int DRAWER_FOLDER = 20, DRAWER_MEMBER = 21;

    private static ItemSnapshot snapshot() {
        List<LauncherItem> items = new ArrayList<>();
        items.add(LauncherItem.builder(WIDGET, ItemKind.WIDGET, home(0, 0, 2, 2))
            .widget(new LauncherItem.Widget(WIDGET, "p.w/p.w.W", null, "ACTIVE")).build());
        items.add(app(HOME_APP, "a", home(2, 0, 1, 1)));
        items.add(LauncherItem.builder(SHORTCUT, ItemKind.SHORTCUT, home(3, 0, 1, 1))
            .shortcut(new LauncherItem.Shortcut("p.s", "x")).build());
        items.add(folder(HOME_FOLDER, home(2, 1, 1, 1)));
        items.add(app(5, "b", new Place.Folder(HOME_FOLDER, 0)));
        items.add(app(6, "c", new Place.Folder(HOME_FOLDER, 1)));
        items.add(app(DOCK_APP, "d", new Place.Dock(0)));
        items.add(folder(DOCK_FOLDER, new Place.Dock(1)));
        items.add(app(13, "e", new Place.Folder(DOCK_FOLDER, 0)));
        items.add(app(14, "f", new Place.Folder(DOCK_FOLDER, 1)));
        items.add(app(DOCK_SAME, "a", new Place.Dock(2)));
        items.add(LauncherItem.builder(DRAWER_FOLDER, ItemKind.FOLDER, Place.DrawerOnly.INSTANCE)
            .title("Tools").drawerAnchor("").build());
        items.add(app(DRAWER_MEMBER, "g", new Place.Folder(DRAWER_FOLDER, 0)));
        items.add(app(22, "h", new Place.Folder(DRAWER_FOLDER, 1)));
        return ItemSnapshot.of(items, PAGES);
    }

    // ---- widgets and shortcuts: Home pages only, the whole span free ---------------------------------

    @Test
    public void widgetsAndShortcutsStandOnHomePagesOnly() {
        ItemSnapshot s = snapshot();
        for (int id : new int[] {WIDGET, SHORTCUT}) {
            assertEquals(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMove(s, id, new Place.Dock(0), CAPS));
            assertEquals(ItemRules.Verdict.NOT_ALLOWED,
                ItemRules.canMove(s, id, new Place.Folder(HOME_FOLDER, 0), CAPS));
            assertEquals(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMove(s, id, Place.DrawerOnly.INSTANCE, CAPS));
        }
        assertEquals(ItemRules.Verdict.OK, ItemRules.canMove(s, WIDGET, home(0, 2, 2, 2), CAPS));
        assertEquals("its own cells", ItemRules.Verdict.OK, ItemRules.canMove(s, WIDGET, home(0, 0, 2, 2), CAPS));
        assertEquals(ItemRules.Verdict.NO_ROOM, ItemRules.canMove(s, WIDGET, home(1, 0, 2, 2), CAPS));
        assertEquals(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMove(s, WIDGET, home(0, 2, 0, 1), CAPS));
    }

    // ---- folders: Home and the dock, both ways; never in a folder; the drawer's set apart -------------

    @Test
    public void foldersMoveBetweenHomeAndTheDockButNeverNest() {
        ItemSnapshot s = snapshot();
        assertEquals(ItemRules.Verdict.OK, ItemRules.canMove(s, HOME_FOLDER, new Place.Dock(0), CAPS));
        assertEquals(ItemRules.Verdict.OK, ItemRules.canMove(s, DOCK_FOLDER, home(0, 3, 1, 1), CAPS));
        assertEquals(ItemRules.Verdict.NO_ROOM, ItemRules.canMove(s, DOCK_FOLDER, home(2, 0, 1, 1), CAPS));
        assertEquals(ItemRules.Verdict.NOT_ALLOWED,
            ItemRules.canMove(s, HOME_FOLDER, new Place.Folder(DOCK_FOLDER, 0), CAPS));
        assertEquals(ItemRules.Verdict.NOT_ALLOWED,
            ItemRules.canMove(s, DOCK_FOLDER, new Place.Folder(HOME_FOLDER, 0), CAPS));
    }

    @Test
    public void theDrawersFoldersNeverShareWithHomeOrTheDock() {
        ItemSnapshot s = snapshot();
        assertEquals(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMove(s, DOCK_FOLDER, Place.DrawerOnly.INSTANCE, CAPS));
        assertEquals(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMove(s, HOME_FOLDER, Place.DrawerOnly.INSTANCE, CAPS));
        assertEquals(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMove(s, DRAWER_FOLDER, new Place.Dock(0), CAPS));
        assertEquals(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMove(s, DRAWER_FOLDER, home(0, 3, 1, 1), CAPS));
        assertEquals(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMove(s, DRAWER_MEMBER, new Place.Dock(0), CAPS));
        assertEquals(ItemRules.Verdict.NOT_ALLOWED,
            ItemRules.canMove(s, DRAWER_MEMBER, new Place.Folder(DOCK_FOLDER, 0), CAPS));
        assertEquals(ItemRules.Verdict.NOT_ALLOWED,
            ItemRules.canMove(s, HOME_APP, new Place.Folder(DRAWER_FOLDER, 0), CAPS));
        assertEquals(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMove(s, HOME_APP, Place.DrawerOnly.INSTANCE, CAPS));
        assertEquals(ItemRules.FolderSet.DRAWER, ItemRules.setOf(s.get(DRAWER_MEMBER), s));
        assertEquals(ItemRules.FolderSet.HOME_AND_DOCK, ItemRules.setOf(s.get(13), s));
    }

    @Test
    public void anAppFromTheDrawerIsAddedToEitherSet() {
        ItemSnapshot s = snapshot();
        LauncherItem fresh = app(99, "z", new Place.Dock(0));
        assertEquals(ItemRules.Verdict.OK, ItemRules.canAdd(s, fresh, new Place.Folder(DRAWER_FOLDER, 2), CAPS));
        assertEquals(ItemRules.Verdict.OK, ItemRules.canAdd(s, fresh, new Place.Dock(3), CAPS));
        assertEquals(ItemRules.Verdict.OK, ItemRules.canAdd(s, fresh, new Place.Folder(HOME_FOLDER, 2), CAPS));
        assertEquals(ItemRules.Verdict.NO_ROOM, ItemRules.canAdd(s, fresh, home(0, 0, 1, 1), CAPS));
    }

    @Test
    public void aFolderTooLargeForWhereItIsCarriedIsRefused() {
        List<LauncherItem> items = new ArrayList<>();
        items.add(folder(1, new Place.Dock(0)));
        for (int i = 0; i < 20; i++) items.add(app(100 + i, "m" + i, new Place.Folder(1, i)));
        ItemSnapshot s = ItemSnapshot.of(items, PAGES);

        assertEquals("Home's default cap is 16", ItemRules.Verdict.FOLDER_FULL,
            ItemRules.canMove(s, 1, home(0, 0, 1, 1), CAPS));
        assertEquals("a cap of 20 takes it", ItemRules.Verdict.OK,
            ItemRules.canMove(s, 1, home(0, 0, 1, 1), ItemRules.Capacities.withHomeSetting(20)));
    }

    // ---- apps in folders -----------------------------------------------------------------------------

    @Test
    public void anAppJoinsAFolderOnceAndOnlyWhileThereIsRoom() {
        ItemSnapshot s = snapshot();
        assertEquals(ItemRules.Verdict.OK, ItemRules.canMove(s, HOME_APP, new Place.Folder(DOCK_FOLDER, 2), CAPS));
        assertEquals(ItemRules.Verdict.OK, ItemRules.canMove(s, DOCK_APP, new Place.Folder(HOME_FOLDER, 0), CAPS));
        assertEquals("a member moving within its folder", ItemRules.Verdict.OK,
            ItemRules.canMove(s, 5, new Place.Folder(HOME_FOLDER, 1), CAPS));
        assertEquals(ItemRules.Verdict.GONE, ItemRules.canMove(s, HOME_APP, new Place.Folder(DOCK_APP, 0), CAPS));
        assertEquals(ItemRules.Verdict.GONE, ItemRules.canMove(s, 999, new Place.Dock(0), CAPS));

        List<LauncherItem> items = new ArrayList<>(s.items());
        items.add(app(30, "b", new Place.Dock(5)));
        ItemSnapshot dup = ItemSnapshot.of(items, PAGES);
        assertEquals(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMove(dup, 30, new Place.Folder(HOME_FOLDER, 2), CAPS));

        ItemRules.Capacities two = new ItemRules.Capacities(2, 2, 2);
        assertEquals(ItemRules.Verdict.FOLDER_FULL, ItemRules.canMove(s, HOME_APP, new Place.Folder(DOCK_FOLDER, 2), two));
    }

    @Test
    public void aFolderLeftWithOneDissolves() {
        assertTrue(ItemRules.dissolves(0));
        assertTrue(ItemRules.dissolves(1));
        assertFalse(ItemRules.dissolves(2));
    }

    @Test
    public void anAppJoiningADockFolderLeavesTheDocksTopLevel() {
        ItemSnapshot s = snapshot();
        LauncherItem pin = ItemRules.dockPinDisplacedBy(s, s.get(HOME_APP), new Place.Folder(DOCK_FOLDER, 2));
        assertSame(s.get(DOCK_SAME), pin);
        assertNull("Home keeps an app that is also on the dock",
            ItemRules.dockPinDisplacedBy(s, s.get(DOCK_SAME), new Place.Folder(HOME_FOLDER, 2)));
    }

    // ---- merge ---------------------------------------------------------------------------------------

    @Test
    public void mergeMakesOrJoinsAFolderAndFoldersNeverNest() {
        ItemSnapshot s = snapshot();
        assertMerge(ItemRules.MergeKind.CREATE_FOLDER, ItemRules.canMerge(s, HOME_APP, DOCK_APP, CAPS));
        assertMerge(ItemRules.MergeKind.ADD_TO_FOLDER, ItemRules.canMerge(s, HOME_APP, DOCK_FOLDER, CAPS));
        assertMerge(ItemRules.MergeKind.ADD_TO_FOLDER, ItemRules.canMerge(s, DOCK_APP, HOME_FOLDER, CAPS));
        assertRefused(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMerge(s, HOME_APP, DOCK_SAME, CAPS));
        assertRefused(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMerge(s, HOME_FOLDER, DOCK_APP, CAPS));
        assertRefused(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMerge(s, HOME_FOLDER, DOCK_FOLDER, CAPS));
        assertRefused(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMerge(s, HOME_APP, WIDGET, CAPS));
        assertRefused(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMerge(s, HOME_APP, SHORTCUT, CAPS));
        assertRefused(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMerge(s, HOME_APP, DRAWER_FOLDER, CAPS));
        assertRefused(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMerge(s, DRAWER_MEMBER, DOCK_APP, CAPS));
        assertRefused(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMerge(s, HOME_APP, HOME_APP, CAPS));
        assertRefused(ItemRules.Verdict.GONE, ItemRules.canMerge(s, HOME_APP, 999, CAPS));
        assertRefused(ItemRules.Verdict.FOLDER_FULL,
            ItemRules.canMerge(s, HOME_APP, DOCK_FOLDER, new ItemRules.Capacities(2, 2, 2)));
    }

    // ---- the old rules side by side (spec 1.3: differences go to the developer) -----------------------

    @Test
    public void oldRulesAgreeOnWhatMayMerge() {
        AppRef a = ref("a");
        AppRef b = ref("b");
        // Home
        assertTrue(HomeFolderPolicy.merge(new FolderApp(a, "A"), new FolderApp(b, "B"), "F") != null);
        assertNull(HomeFolderPolicy.merge(new FolderApp(a, "A"), new FolderApp(a, "A"), "F"));
        // the dock
        assertTrue(DeckPins.canMerge(new PinnedAppItem(b), new PinnedAppItem(a)));
        assertFalse(DeckPins.canMerge(new PinnedAppItem(a), new PinnedAppItem(a)));
        PinnedFolderItem holding = new PinnedFolderItem("f", "F");
        holding.apps.add(new PinnedAppItem(a));
        assertFalse(DeckPins.canMerge(holding, new PinnedAppItem(a)));
        assertTrue(DeckPins.canMerge(holding, new PinnedAppItem(b)));
        // the model: the same answers
        ItemSnapshot s = snapshot();
        assertMerge(ItemRules.MergeKind.CREATE_FOLDER, ItemRules.canMerge(s, HOME_APP, DOCK_APP, CAPS));
        assertRefused(ItemRules.Verdict.NOT_ALLOWED, ItemRules.canMerge(s, HOME_APP, DOCK_SAME, CAPS));
    }

    /**
     * The developer's decision (2026-12-02): a new folder's order is the target first, the app
     * dropped onto it second, on Home ({@code HomeFolderPolicy.merge}), on the dock
     * ({@code DeckPins.merge}) and in the model ({@code ItemRules.mergedOrder}).
     */
    @Test
    public void mergeOrderIsTargetFirstOnHomeTheDockAndTheModel() {
        AppRef dropped = ref("dropped");
        AppRef target = ref("target");

        List<FolderApp> home = HomeFolderPolicy.merge(new FolderApp(dropped, "D"),
            new FolderApp(target, "T"), "F").apps;
        assertEquals(target.stableId(), home.get(0).stableId());
        assertEquals(dropped.stableId(), home.get(1).stableId());

        List<PinnedItem> stored = new ArrayList<>();
        stored.add(new PinnedAppItem(target));
        assertEquals(LauncherFolderMutator.AppendResult.APPLIED,
            DeckPins.merge(stored, target.stableId(), new PinnedAppItem(dropped), "new", "F"));
        PinnedFolderItem dock = (PinnedFolderItem) stored.get(0);
        assertEquals(target.stableId(), dock.apps.get(0).appRef.stableId());

        assertEquals(Arrays.asList("target", "dropped"), ItemRules.mergedOrder("dropped", "target"));
    }

    /** Capacity is per container in both old rules and in the model: Home 16 by default, the dock 36. */
    @Test
    public void oldRulesAgreeOnCapacityPerContainer() {
        List<FolderApp> sixteen = new ArrayList<>();
        PinnedFolderItem dock = new PinnedFolderItem("f", "F");
        for (int i = 0; i < 16; i++) {
            sixteen.add(new FolderApp(ref("m" + i), null));
            dock.apps.add(new PinnedAppItem(ref("m" + i)));
        }
        assertFalse(HomeFolderPolicy.canAdd(sixteen, new FolderApp(ref("x"), null)));
        assertTrue(dock.canAdd(ref("x")));
        assertEquals(HomeFolderPolicy.MAX_APPS, ItemRules.folderCapacity(home(0, 0, 1, 1), CAPS));
        assertEquals(PinnedFolderItem.MAX_APPS, ItemRules.folderCapacity(new Place.Dock(0), CAPS));
        assertEquals(PinnedFolderItem.MAX_APPS, ItemRules.folderCapacity(Place.DrawerOnly.INSTANCE, CAPS));
    }

    /** Member order: Home's move and the dock's drag order give the same list for every pair. */
    @Test
    public void oldRulesAgreeOnMemberOrder() {
        List<String> start = Arrays.asList("a", "b", "c", "d", "e");
        for (int from = -1; from <= start.size(); from++) {
            for (int to = -1; to <= start.size(); to++) {
                List<FolderApp> home = new ArrayList<>();
                for (String name : start) home.add(new FolderApp(ref(name), name));
                List<FolderApp> homeMoved = HomeFolderPolicy.move(home, from, to);
                List<String> dock = new ArrayList<>(start);
                FolderDragOrder.move(dock, from, to);
                List<String> model = new ArrayList<>(start);
                ItemRules.reorder(model, from, to);

                List<String> homeNames = new ArrayList<>();
                for (FolderApp app : homeMoved) homeNames.add(app.label);
                assertEquals("from " + from + " to " + to, dock, homeNames);
                assertEquals("from " + from + " to " + to, dock, model);
            }
        }
    }

    // ---- helpers -----------------------------------------------------------------------------------

    private static void assertMerge(ItemRules.MergeKind kind, ItemRules.Merge merge) {
        assertEquals(ItemRules.Verdict.OK, merge.verdict);
        assertEquals(kind, merge.kind);
    }

    private static void assertRefused(ItemRules.Verdict verdict, ItemRules.Merge merge) {
        assertEquals(verdict, merge.verdict);
        assertNull(merge.kind);
    }

    private static Place.HomePage home(int x, int y, int w, int h) {
        return homeOn(1, x, y, w, h);
    }

    private static Place.HomePage homeOn(int page, int x, int y, int w, int h) {
        return new Place.HomePage(page, x, y, w, h);
    }

    private static AppRef ref(String name) {
        return new AppRef("p." + name, "p." + name + ".M", -1, -1L, false, "");
    }

    private static LauncherItem app(int id, String name, Place place) {
        return LauncherItem.builder(id, ItemKind.APP, place).app(ref(name)).title(name).build();
    }

    private static LauncherItem folder(int id, Place place) {
        return LauncherItem.builder(id, ItemKind.FOLDER, place).title("F" + id).build();
    }
}
