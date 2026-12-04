package com.termux.app.overview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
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
import com.termux.app.tiling.TilingStack;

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
    private static final class Host extends PagesJournalTest.Pages implements PagesSheet.Host {
        boolean refuse;

        @NonNull @Override public TilingStack stack() { return TilingStack.empty(home.size()); }
        @Nullable @Override public String pageName(int page) { return home.get(page); }
        @Override public boolean refusesHomePageEdit() { return refuse; }
        @Override public boolean homePagesShown() { return true; }
        @NonNull @Override public StackAxis axis() { return StackAxis.BELOW; }
        @Override public boolean goTo(@NonNull Place place) { return true; }
        @Override public boolean isHomePage(int page) { return page == 0; }
        @Override public void setHomePage(int page) { }
        @Override public void renameHomePage(int page, @NonNull Runnable done) { }
        @Override public void renameWorkspace(int number, @NonNull Runnable done) { }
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
}
