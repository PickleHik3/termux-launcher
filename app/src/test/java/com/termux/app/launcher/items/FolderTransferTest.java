package com.termux.app.launcher.items;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.Build;
import android.os.Bundle;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.widget.LauncherWidgetRecord;
import com.termux.app.launcher.widget.WidgetCellRect;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * One folder moving between Home and the dock keeps its identity both ways: name, apps in order,
 * labels, look and drawer anchor, and the dock id it comes back under.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = android.app.Application.class)
public class FolderTransferTest {

    private static final AppRef MAPS = new AppRef("com.maps", "com.maps.Main", 10, 7L, true,
        "Work");
    private static final AppRef CLOCK = new AppRef("com.clock", "com.clock.Main");
    private static final AppRef MAIL = new AppRef("com.mail", "com.mail.Main");

    private static final FolderTransfer.Labels LABELS = ref -> {
        if (ref.stableId().equals(MAPS.stableId())) return "Maps";
        if (ref.stableId().equals(CLOCK.stableId())) return "Clock";
        return null;
    };

    private static PinnedFolderItem dockFolder() {
        PinnedFolderItem folder = new PinnedFolderItem("f1", "Travel");
        folder.rows = 2;
        folder.cols = 4;
        folder.tintOverrideEnabled = true;
        folder.tintColor = 0xFF3366CC;
        folder.drawerAnchor = MAIL.stableId();
        folder.apps.add(new PinnedAppItem(CLOCK));
        folder.apps.add(new PinnedAppItem(MAPS));
        folder.apps.add(new PinnedAppItem(MAIL));
        return folder;
    }

    private static List<String> ids(List<PinnedAppItem> apps) {
        List<String> out = new ArrayList<>();
        for (PinnedAppItem app : apps) out.add(app.appRef.stableId());
        return out;
    }

    private static void assertSameFolder(PinnedFolderItem expected, PinnedFolderItem actual) {
        assertEquals(expected.id, actual.id);
        assertEquals(expected.title, actual.title);
        assertEquals(expected.rows, actual.rows);
        assertEquals(expected.cols, actual.cols);
        assertEquals(expected.tintOverrideEnabled, actual.tintOverrideEnabled);
        assertEquals(expected.tintColor, actual.tintColor);
        assertEquals(expected.drawerAnchor, actual.drawerAnchor);
        assertEquals(ids(expected.apps), ids(actual.apps));
    }

    @Test public void aDockFolderGoesHomeAndComesBackEqual() {
        PinnedFolderItem folder = dockFolder();
        FolderTransfer.HomeFolder home = FolderTransfer.toHome(folder, LABELS, "Folder");
        assertEquals("Travel", home.name);
        assertEquals(3, home.apps.size());
        assertEquals(CLOCK.stableId(), home.apps.get(0).app().stableId());
        assertEquals("Clock", home.apps.get(0).label);
        assertEquals("Maps", home.apps.get(1).label);

        PinnedFolderItem back = FolderTransfer.toDock(home.name, home.apps, home.options, "fresh");
        assertSameFolder(folder, back);
    }

    /**
     * Undo of a dock folder's move to Home pins it back as Home holds it then: an app added on
     * Home in the meantime comes back with it, under the folder's own dock id.
     */
    @Test public void aFolderUndoneBackToTheDockKeepsAppsAddedOnHome() {
        PinnedFolderItem folder = dockFolder();
        FolderTransfer.HomeFolder home = FolderTransfer.toHome(folder, LABELS, "Folder");
        List<LauncherWidgetRecord.FolderApp> apps = new ArrayList<>(home.apps);
        AppRef notes = new AppRef("com.notes", "com.notes.Main");
        apps.add(new LauncherWidgetRecord.FolderApp(notes, "Notes"));

        PinnedFolderItem back = FolderTransfer.toDock(home.name, apps, home.options, "fresh");
        assertEquals("f1", back.id);
        assertEquals(Arrays.asList(CLOCK.stableId(), MAPS.stableId(), MAIL.stableId(),
            notes.stableId()), ids(back.apps));
    }

    @Test public void theLookSurvivesTheHomeStoresRecord() {
        PinnedFolderItem folder = dockFolder();
        FolderTransfer.HomeFolder home = FolderTransfer.toHome(folder, LABELS, "Folder");
        LauncherWidgetRecord record = LauncherWidgetRecord.folder(-3, home.name, home.apps,
            new WidgetCellRect(1, 1, 2, 2), 0, home.options);
        assertSameFolder(folder, FolderTransfer.toDock(record, "fresh"));
    }

    @Test public void theEndAnchorAndTheAutomaticOneStayApart() {
        PinnedFolderItem end = dockFolder();
        end.drawerAnchor = PinnedFolderItem.DRAWER_ANCHOR_END;
        FolderTransfer.HomeFolder home = FolderTransfer.toHome(end, LABELS, "Folder");
        assertEquals(PinnedFolderItem.DRAWER_ANCHOR_END,
            FolderTransfer.toDock(home.name, home.apps, home.options, "x").drawerAnchor);

        PinnedFolderItem automatic = dockFolder();
        automatic.drawerAnchor = null;
        home = FolderTransfer.toHome(automatic, LABELS, "Folder");
        assertNull(FolderTransfer.toDock(home.name, home.apps, home.options, "x").drawerAnchor);
    }

    @Test public void aHomeFolderGoesToTheDockAndComesBackEqual() {
        List<LauncherWidgetRecord.FolderApp> apps = Arrays.asList(
            new LauncherWidgetRecord.FolderApp(MAPS, "Maps"),
            new LauncherWidgetRecord.FolderApp(CLOCK, "Clock"));
        PinnedFolderItem docked = FolderTransfer.toDock("Trips", apps, new Bundle(), "new-id");
        assertEquals("new-id", docked.id);
        assertEquals("Trips", docked.title);
        assertEquals(PinnedFolderItem.DEFAULT_ROWS, docked.rows);
        assertEquals(PinnedFolderItem.DEFAULT_COLS, docked.cols);
        assertNull("a Home folder keeps the automatic drawer place", docked.drawerAnchor);
        assertEquals(Arrays.asList(MAPS.stableId(), CLOCK.stableId()), ids(docked.apps));

        FolderTransfer.HomeFolder home = FolderTransfer.toHome(docked, LABELS, "Folder");
        assertEquals("Trips", home.name);
        assertEquals(2, home.apps.size());
        assertEquals(MAPS.stableId(), home.apps.get(0).app().stableId());
        assertEquals("Maps", home.apps.get(0).label);
        assertEquals(CLOCK.stableId(), home.apps.get(1).app().stableId());
        assertEquals("Clock", home.apps.get(1).label);
        // A second trip to the dock comes back under the id the first one gave it.
        assertEquals("new-id",
            FolderTransfer.toDock(home.name, home.apps, home.options, "other").id);
    }

    @Test public void anUntitledDockFolderTakesTheFallbackName() {
        PinnedFolderItem folder = dockFolder();
        folder.title = "  ";
        assertEquals("Folder", FolderTransfer.toHome(folder, LABELS, "Folder").name);
    }

    @Test public void toDockDropsRepeatsAndClampsTheGrid() {
        Bundle options = new Bundle();
        options.putInt(FolderTransfer.ROWS, 40);
        options.putInt(FolderTransfer.COLS, 0);
        List<LauncherWidgetRecord.FolderApp> apps = Arrays.asList(
            new LauncherWidgetRecord.FolderApp(MAPS, "Maps"),
            new LauncherWidgetRecord.FolderApp(MAPS, "Maps"),
            new LauncherWidgetRecord.FolderApp(CLOCK, "Clock"));
        PinnedFolderItem docked = FolderTransfer.toDock("Trips", apps, options, "id");
        assertEquals(PinnedFolderItem.MAX_GRID, docked.rows);
        assertEquals(1, docked.cols);
        assertEquals(Arrays.asList(MAPS.stableId(), CLOCK.stableId()), ids(docked.apps));
    }

    @Test public void withIdKeepsEverythingButTheId() {
        PinnedFolderItem folder = dockFolder();
        PinnedFolderItem copy = FolderTransfer.withId(folder, "f2");
        assertEquals("f2", copy.id);
        assertEquals(folder.title, copy.title);
        assertEquals(folder.drawerAnchor, copy.drawerAnchor);
        assertEquals(folder.tintColor, copy.tintColor);
        assertTrue(copy.tintOverrideEnabled);
        assertEquals(ids(folder.apps), ids(copy.apps));
    }
}
