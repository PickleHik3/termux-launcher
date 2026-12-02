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
import com.termux.app.tiling.WindowSpec;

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
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        Menu menu = new PopupMenu(activity, new android.view.View(activity)).getMenu();
        WorkspaceMenu.populate(menu, canSave, autoTile);
        return menu;
    }

    @Test public void theAutoTileRowIsFirstAndACheckableRowShowingTheState() {
        Menu on = menuOf(true, true);
        assertEquals(2, on.size());
        assertTrue(on.getItem(0).isCheckable());
        assertTrue(on.getItem(0).isChecked());
        assertFalse(menuOf(true, false).getItem(0).isChecked());
    }

    @Test public void anEmptyWorkspaceStillOffersAutoTile() {
        assertEquals(1, menuOf(false, true).size());
    }

    @Test public void aPreviewOfAnAutoTileOffWorkspaceAddsAFullBayWhereOnSplits() {
        TilingStack stack = TilingStack.empty(0);
        stack.openIn(Place.workspace(1), WindowSpec.shell("/a"), false);
        stack.openIn(Place.workspace(1), WindowSpec.shell("/b"), false);
        stack.goTo(Place.workspace(1));
        com.termux.app.tiling.Bays.Metrics room = new com.termux.app.tiling.Bays.Metrics(400f, 800f, 0f, 1f, 0f, 0f);
        com.termux.app.tiling.Bays.State saved = com.termux.app.tiling.Bays.sync(
            com.termux.app.tiling.Bays.tilesOf(stack.workspace(1)), null, com.termux.app.tiling.Bays.NONE, room);
        stack.setLayoutState(1, com.termux.app.tiling.Bays.encode(saved));
        int before = Switcher.baysOf(stack.workspace(1)).size();
        stack.openIn(Place.workspace(1), WindowSpec.shell("/c"), false);
        stack.setAutoTile(1, true);
        assertEquals(before, Switcher.baysOf(stack.workspace(1)).size());
        stack.setAutoTile(1, false);
        assertEquals(before + 1, Switcher.baysOf(stack.workspace(1)).size());
    }
}
