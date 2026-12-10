package com.termux.app.overview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.journal.EditJournal;
import com.termux.app.surfaces.EditSurfaceLook;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.StackAxis;
import com.termux.app.things.AddItem;
import com.termux.app.things.ThingIds;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TilingWindow;
import com.termux.app.tiling.WindowSpec;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;

/** The pages view's owner: a confirmed removal reaches the page it named; the lock holds reorder. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class PagesSheetTest {

    /** The pages of {@link PagesJournalTest} behind the sheet's host. */
    private static class Host extends PagesJournalTest.Pages implements PagesSheet.Host {
        boolean refuse;
        /** An app's widget has arrived on every page: none can come back whole. */
        boolean widget;

        @Nullable @Override public Object keepHomePage(int index) {
            return widget ? null : super.keepHomePage(index);
        }

        @NonNull @Override public TilingStack stack() { return TilingStack.empty(home.size()); }
        @Nullable @Override public String pageName(int page) { return home.get(page); }
        @Override public boolean refusesHomePageEdit() { return refuse; }
        @Override public boolean homePagesShown() { return true; }
        @NonNull @Override public StackAxis axis() { return StackAxis.BELOW; }
        @Override public boolean goTo(@NonNull Place place) { return true; }
        /** Home page 1 is home; any other Home page and Workspace 1 offer it. */
        @Override public boolean offersHome(@NonNull Place place) {
            return place.isHome() ? place.homePage() != 0 : place.workspaceNumber() == 1;
        }
        final java.util.List<Place> homes = new java.util.ArrayList<>();
        @Override public void setHome(@NonNull Place place) { homes.add(place); }
        @Override public void renameHomePage(int page, @NonNull Runnable done) { }
        long renamed;
        @Override public void renameWorkspace(long uid, @NonNull Runnable done) { renamed = uid; }
        @Override public int homePageContents(int page) { return contents.getOrDefault(home.get(page), 0); }
        @Override public boolean removeHomePage(int page) {
            String name = home.remove(page);
            ids.remove(page);
            contents.remove(name);
            return true;
        }
        @Override public void closeWorkspace(int number) { workspaces.remove(number - 1); }
        @Override public int addWorkspace() { return 0; }
        @NonNull @Override public EditSurfaceLook.Dresser dresser() { return new EditSurfaceLook.Dresser(null); }
    }

    /** Workspaces and Home pages' floats held by a real stack, as the launcher's host reads it. */
    private static final class StackHost extends Host {
        final TilingStack stack = TilingStack.empty(0);

        void syncPages() {
            stack.setHomePages(new java.util.ArrayList<>(ids));
        }

        @NonNull @Override public TilingStack stack() { return stack; }
        @Override public long workspaceKey(int number) {
            return stack.workspace(number) == null || stack.workspace(number).isEmpty() ? 0
                : stack.workspace(number).uid();
        }
        @Override public int workspaceNumber(long key) { return stack.numberOfUid(key); }
        @Override public void closeWorkspace(int number) {
            for (TilingWindow window : stack.workspace(number).windows()) stack.close(window.id());
        }
        @Override public boolean removeHomePage(int page) {
            boolean removed = super.removeHomePage(page);
            syncPages();
            return removed;
        }
        @Override public boolean removeEmptyHomePage(int index) {
            boolean removed = super.removeEmptyHomePage(index);
            syncPages();
            return removed;
        }
        @Nullable @Override public Object keepHomePage(int index) {
            return new Object[] {super.keepHomePage(index), HomePageFloats.on(stack, index),
                HomePageFloats.hiddenOn(stack, index)};
        }
        @Override public int putBackHomePage(@NonNull Object kept, int at) {
            Object[] page = (Object[]) kept;
            int id = super.putBackHomePage(page[0], at);
            syncPages();
            HomePageFloats.putBack(stack, new HomePageFloats.Mover() {
                @Override public boolean moveWindow(long windowId, @NonNull Place place) {
                    return stack.moveWindow(windowId, place);
                }
                @Override public boolean setWindowMinimised(long windowId, boolean minimised) {
                    return stack.setMinimised(windowId, minimised);
                }
            }, (long[]) page[1], (long[]) page[2], ids.indexOf(id));
            return id;
        }
    }

    private final Host mHost = new Host();
    private final EditJournal mJournal = new EditJournal();
    private PagesSheet mSheet;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        mSheet = new PagesSheet(activity, mHost, new PagesSheet.Layer() {
            @Override public boolean add(@NonNull View view) { return true; }
            @Override public void remove(@NonNull View view) { }
        });
        // Edit mode opens: the pages' steps join its history whether or not the view is up.
        mSheet.provider().attach(mJournal);
    }

    private static PagesModel.Item home(int index) {
        return new PagesModel.Item(true, index, null, false, 0, null);
    }

    private static PagesModel.Item workspace(int number) {
        return new PagesModel.Item(false, number, null, false, 1, null);
    }

    @Test public void confirmRemovalAfterSameCountReorder() {
        mHost.contents.put("b", 2);
        PagesSheet.Removal removal = mSheet.removalOf(home(1));
        assertNotNull(removal);
        // While the question stands, b and a change places: same count, another page at index 1.
        mHost.moveHomePage(1, 0);

        removal.confirm();

        assertEquals("b went, wherever it stood", Arrays.asList("a", "c"), mHost.home);
    }

    @Test public void confirmWorkspaceClosureAfterSameCountReorder() {
        PagesSheet.Removal removal = mSheet.removalOf(workspace(1));
        assertNotNull(removal);
        mHost.moveWorkspace(1, 2);

        removal.confirm();

        assertEquals(Arrays.asList("y"), mHost.workspaces);
    }

    @Test public void confirmWorkspaceClosureAfterAnchorMoves() {
        StackHost host = new StackHost();
        PagesSheet sheet = new PagesSheet(Robolectric.buildActivity(Activity.class).setup().get(), host,
            new PagesSheet.Layer() {
                @Override public boolean add(@NonNull View view) { return true; }
                @Override public void remove(@NonNull View view) { }
            });
        long first = host.stack.openIn(Place.workspace(1), WindowSpec.shell("/a"), false);
        long second = host.stack.openIn(Place.workspace(1), WindowSpec.shell("/a"), false);
        long other = host.stack.openIn(Place.workspace(2), WindowSpec.shell("/b"), false);
        PagesSheet.Removal removal = sheet.removalOf(workspace(1));
        assertNotNull(removal);
        // While the question stands, the window that first stood for Workspace 1 goes to Workspace 2.
        assertTrue(host.stack.moveWindow(first, Place.workspace(2)));

        removal.confirm();

        assertNull("Workspace 1's other window closed", host.stack.window(second));
        assertNotNull("the window that moved is Workspace 2's now: it stays", host.stack.window(first));
        assertNotNull("so does the Workspace it joined", host.stack.window(other));
    }

    @Test public void confirmUndoableRemovalAfterWidgetArrives() {
        mHost.contents.put("b", 2);
        PagesSheet.Removal removal = mSheet.removalOf(home(1));
        assertNotNull("asked as a removal Undo can bring back", removal.kept);
        mHost.widget = true;

        assertFalse("the answer was for another question", removal.confirm());

        assertEquals("the page is still there", Arrays.asList("a", "b", "c"), mHost.home);
        assertFalse(mJournal.canUndo());
        // Asked again as it is now, a yes removes it, with no Undo to promise.
        PagesSheet.Removal again = removal.asNow();
        assertNull(again.kept);
        assertTrue(again.confirm());
        assertEquals(Arrays.asList("a", "c"), mHost.home);
        assertFalse(mJournal.canUndo());
    }

    @Test public void undoRemovalOfHomePageWithFloat() {
        StackHost host = new StackHost();
        host.syncPages();
        PagesSheet sheet = new PagesSheet(Robolectric.buildActivity(Activity.class).setup().get(), host,
            new PagesSheet.Layer() {
                @Override public boolean add(@NonNull View view) { return true; }
                @Override public void remove(@NonNull View view) { }
            });
        EditJournal journal = new EditJournal();
        sheet.provider().attach(journal);
        long floating = host.stack.openIn(Place.home(0), WindowSpec.assistant(), true);
        assertEquals(Place.home(0), host.stack.placeOf(floating));

        sheet.removalOf(home(0)).confirm();
        assertEquals(Arrays.asList("b", "c"), host.home);
        assertEquals("the page's float moved to the last page left", Place.home(1), host.stack.placeOf(floating));

        assertTrue(journal.undo());

        assertEquals(Arrays.asList("a", "b", "c"), host.home);
        assertEquals("the same window is on the page that came back", Place.home(0), host.stack.placeOf(floating));
        assertEquals(1, host.stack.homeFloats(0).size());
        assertEquals(0, host.stack.homeFloats(2).size());
    }

    @Test public void pickingAHomePageFromAddIsOneUndoStep() {
        AddItem page = new AddItem(AddItem.KIND_PAGE, ThingIds.HOME, "Home page", null);
        assertTrue(mSheet.addTarget().canPlace(page, null));
        assertFalse("a replacement is not a page's", mSheet.addTarget().canPlace(page, "x"));

        assertEquals(ThingIds.HOME, mSheet.addTarget().place(page, null));

        assertEquals(Arrays.asList("a", "b", "c", "new"), mHost.home);
        assertEquals(1, mJournal.size());
        assertTrue(mJournal.undo());
        assertEquals("only the new page went", Arrays.asList("a", "b", "c"), mHost.home);
        assertFalse(mJournal.canUndo());
    }

    @Test public void aConfirmForAPageGoneMeanwhileDoesNothing() {
        PagesSheet.Removal removal = mSheet.removalOf(home(1));
        mHost.removeHomePage(1);

        removal.confirm();

        assertEquals(Arrays.asList("a", "c"), mHost.home);
    }

    @Test public void removingAPopulatedPageIsOneUndoStep() {
        mHost.contents.put("b", 2);
        mSheet.removalOf(home(1)).confirm();
        assertEquals(Arrays.asList("a", "c"), mHost.home);

        assertTrue(mJournal.undo());

        assertEquals(Arrays.asList("a", "b", "c"), mHost.home);
        assertEquals(2, (int) mHost.contents.get("b"));
    }

    @Test public void lockedHomeRejectsReorder() {
        mHost.refuse = true;

        mSheet.mListener.onMove(home(0), 2);

        assertEquals(Arrays.asList("a", "b", "c"), mHost.home);
        assertFalse(mJournal.canUndo());

        mHost.refuse = false;
        mSheet.mListener.onMove(home(0), 2);
        assertEquals(Arrays.asList("b", "c", "a"), mHost.home);
        assertTrue(mJournal.canUndo());
    }

    private PagesSheet sheetOver(Host host) {
        return new PagesSheet(Robolectric.buildActivity(Activity.class).setup().get(), host,
            new PagesSheet.Layer() {
                @Override public boolean add(@NonNull View view) { return true; }
                @Override public void remove(@NonNull View view) { }
            });
    }

    @Test public void removeAfterWorkspaceRenumbersWhileMenuIsOpen() {
        StackHost host = new StackHost();
        PagesSheet sheet = sheetOver(host);
        long a = host.stack.openIn(Place.workspace(1), WindowSpec.shell("/a"), false);
        long b = host.stack.openIn(Place.workspace(2), WindowSpec.shell("/b"), false);
        long c = host.stack.openIn(Place.workspace(3), WindowSpec.shell("/c"), false);
        PagesSheet.Named named = sheet.named(workspace(2), "B");
        // Workspace 1 goes while the menu is open: B is number 1 now, C stands where B stood.
        host.stack.close(a);

        sheet.removalOf(named).confirm();

        assertNull("B, the page the menu named, closed", host.stack.window(b));
        assertNotNull("C, which slid into its number, did not", host.stack.window(c));
    }

    @Test public void removeOfAWorkspaceGoneMeanwhileDoesNothing() {
        StackHost host = new StackHost();
        PagesSheet sheet = sheetOver(host);
        host.stack.openIn(Place.workspace(1), WindowSpec.shell("/a"), false);
        long b = host.stack.openIn(Place.workspace(2), WindowSpec.shell("/b"), false);
        PagesSheet.Named named = sheet.named(workspace(1), "A");
        host.stack.close(host.stack.workspace(1).windows().get(0).id());

        assertNull(sheet.removalOf(named));
        assertNotNull(host.stack.window(b));
    }

    @Test public void renameAfterWorkspaceRenumbersWhileDialogIsOpen() {
        StackHost host = new StackHost();
        PagesSheet sheet = sheetOver(host);
        long a = host.stack.openIn(Place.workspace(1), WindowSpec.shell("/a"), false);
        host.stack.openIn(Place.workspace(2), WindowSpec.shell("/b"), false);
        PagesSheet.Named named = sheet.named(workspace(2), "B");
        long uid = host.stack.workspace(2).uid();
        host.stack.close(a);

        sheet.carryOut(named, com.termux.app.wall.PageCardMenuPolicy.Action.RENAME);

        assertEquals("the host is asked for the Workspace the menu named", uid, host.renamed);
    }

    /** Developer 12-10: Workspace 1 can be made home from its card; only while it is still number 1. */
    @Test public void setAsHomeOnWorkspaceOneMakesItHomeOnlyWhileItIsNumberOne() {
        StackHost host = new StackHost();
        PagesSheet sheet = sheetOver(host);
        long a = host.stack.openIn(Place.workspace(1), WindowSpec.shell("/a"), false);
        host.stack.openIn(Place.workspace(2), WindowSpec.shell("/b"), false);
        sheet.carryOut(sheet.named(workspace(1), "A"), com.termux.app.wall.PageCardMenuPolicy.Action.SET_HOME);
        assertEquals(java.util.Collections.singletonList(Place.workspace(1)), host.homes);
        // The menu named Workspace 1, which closed while it was open; B slid into number 1.
        host.homes.clear();
        PagesSheet.Named first = sheet.named(workspace(1), "A");
        host.stack.close(a);
        sheet.carryOut(first, com.termux.app.wall.PageCardMenuPolicy.Action.SET_HOME);
        assertTrue("another Workspace in its number is not made home", host.homes.isEmpty());
    }

    @Test public void undoRemovalKeepsHomeFloatMinimised() {
        StackHost host = new StackHost();
        host.syncPages();
        PagesSheet sheet = sheetOver(host);
        EditJournal journal = new EditJournal();
        sheet.provider().attach(journal);
        long floating = host.stack.openIn(Place.home(0), WindowSpec.assistant(), true);
        assertTrue(host.stack.setMinimised(floating, true));

        sheet.removalOf(home(0)).confirm();
        assertTrue(journal.undo());

        assertEquals(Place.home(0), host.stack.placeOf(floating));
        assertTrue("it stays hidden as it was", host.stack.window(floating).isMinimised());
    }
}
