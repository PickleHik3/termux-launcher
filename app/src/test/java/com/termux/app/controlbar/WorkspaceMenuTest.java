package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.Menu;
import android.widget.PopupMenu;

import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.PaneSpec;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The Workspace menu's Auto tile switch row, and the Switcher's map honouring it (ADR 0050). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WorkspaceMenuTest {

    private static Menu menuOf(boolean canSave, boolean autoTile) {
        return menuOf(canSave, autoTile, true);
    }

    private static Menu menuOf(boolean canSave, boolean autoTile, boolean fitPanes) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        Menu menu = new PopupMenu(activity, new android.view.View(activity)).getMenu();
        WorkspaceMenu.populate(menu, canSave, autoTile, fitPanes);
        return menu;
    }

    @Test public void theAutoTileRowIsFirstAndACheckableRowShowingTheState() {
        Menu on = menuOf(true, true);
        assertEquals(3, on.size());
        assertTrue(on.getItem(0).isCheckable());
        assertTrue(on.getItem(0).isChecked());
        assertFalse(menuOf(true, false).getItem(0).isChecked());
    }

    @Test public void theFitPanesRowShowsItsOwnState() {
        android.view.MenuItem fit = menuOf(true, false, true).getItem(1);
        assertTrue(fit.isCheckable());
        assertTrue(fit.isChecked());
        assertFalse(menuOf(true, true, false).getItem(1).isChecked());
    }

    @Test public void anEmptyWorkspaceStillOffersAutoTile() {
        assertEquals("and Fit panes", 2, menuOf(false, true).size());
    }

    @Test public void aPreviewOfAnAutoTileOffWorkspaceAddsAFullWindowWhereOnSplits() {
        TilingStack stack = TilingStack.empty(0);
        stack.openIn(Place.workspace(1), PaneSpec.shell("/a"), false);
        stack.openIn(Place.workspace(1), PaneSpec.shell("/b"), false);
        stack.goTo(Place.workspace(1));
        com.termux.app.tiling.Windows.Metrics room = new com.termux.app.tiling.Windows.Metrics(400f, 800f, 0f, 1f, 0f, 0f);
        com.termux.app.tiling.Windows.State saved = com.termux.app.tiling.Windows.sync(
            com.termux.app.tiling.Windows.tilesOf(stack.workspace(1)), null, com.termux.app.tiling.Windows.NONE, room);
        stack.setLayoutState(1, com.termux.app.tiling.Windows.encode(saved));
        int before = windowsOf(stack.workspace(1)).size();
        stack.openIn(Place.workspace(1), PaneSpec.shell("/c"), false);
        stack.setAutoTile(1, true);
        assertEquals(before, windowsOf(stack.workspace(1)).size());
        stack.setAutoTile(1, false);
        assertEquals(before + 1, windowsOf(stack.workspace(1)).size());
    }

    /** {@code workspace}'s windows as its saved layout keeps them, in a phone's room one window wide. */
    private static java.util.List<com.termux.app.tiling.Windows.Shape> windowsOf(
            @androidx.annotation.NonNull com.termux.app.tiling.TilingWorkspace workspace) {
        com.termux.app.tiling.Windows.Metrics room = new com.termux.app.tiling.Windows.Metrics(400f, 800f, 0f, 1f, 0f, 0f);
        com.termux.app.tiling.Windows.State saved = com.termux.app.tiling.Windows.decode(workspace.layoutState());
        if (saved == null) return java.util.Collections.emptyList();
        com.termux.app.tiling.Windows.State state = com.termux.app.tiling.Windows.sync(
            com.termux.app.tiling.Windows.tilesOf(workspace), saved, com.termux.app.tiling.Windows.NONE, room,
            workspace.autoTile());
        return com.termux.app.tiling.Windows.shapes(state, room);
    }
}
