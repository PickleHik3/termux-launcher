package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.data.LauncherFolderMutator;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The App deck's changes written into the dock's one pin list, around the pins it does not show. */
public class DeckPinsTest {

    private static PinnedAppItem app(String name) {
        return new PinnedAppItem(new AppRef("pkg." + name, "pkg." + name + ".Main"));
    }

    private static String id(String name) {
        return app(name).appRef.stableId();
    }

    private final PinnedAppItem a = app("a");
    private final PinnedAppItem b = app("b");
    private final PinnedAppItem c = app("c");
    private final PinnedFolderItem folder = new PinnedFolderItem("f", "Folder");

    /** A, a folder the deck does not draw, B, C. */
    private List<PinnedItem> stored() {
        return new ArrayList<>(Arrays.asList(a, folder, b, c));
    }

    private final List<String> shown = Arrays.asList(id("a"), id("b"), id("c"));

    /** The Add to dock action appends by an index past every pin, whatever page is in view. */
    @Test
    public void anAppendGoesAfterTheLastPinNotOntoAPagesLastSlot() {
        List<PinnedItem> stored = stored();
        PinnedAppItem d = app("d");
        assertTrue(DeckPins.insert(stored, shown, Integer.MAX_VALUE, d));
        assertEquals(Arrays.asList(a, folder, b, c, d), stored);
        assertFalse(DeckPins.insert(stored, shown, Integer.MAX_VALUE, d));
    }

    @Test
    public void aPinGoesBeforeThePinTheDeckShowsThereOrAfterTheLast() {
        List<PinnedItem> stored = stored();
        assertEquals(2, DeckPins.storeIndex(stored, shown, 1));
        assertEquals(4, DeckPins.storeIndex(stored, shown, 3));
        assertEquals(4, DeckPins.storeIndex(stored, new ArrayList<>(), 0));
    }

    @Test
    public void insertKeepsTheFolderWhereItWas() {
        List<PinnedItem> stored = stored();
        PinnedAppItem d = app("d");
        assertTrue(DeckPins.insert(stored, shown, 1, d));
        assertEquals(Arrays.asList(a, folder, d, b, c), stored);
    }

    /** A folder carried in from Home goes at the slot, as an app does, and only once by its id. */
    @Test
    public void aFolderFromHomeGoesAtTheSlotAndOnlyOnce() {
        List<PinnedItem> stored = stored();
        PinnedFolderItem trips = new PinnedFolderItem("trips", "Trips");
        trips.apps.add(app("d"));
        assertTrue(DeckPins.insert(stored, shown, 1, trips));
        assertEquals(Arrays.asList(a, folder, trips, b, c), stored);
        assertFalse(DeckPins.insert(stored, shown, 0, new PinnedFolderItem("trips", "Again")));
        assertEquals(5, stored.size());
    }

    @Test
    public void anAppPinnedAlreadyIsNotPinnedTwice() {
        List<PinnedItem> stored = stored();
        assertFalse(DeckPins.insert(stored, shown, 0, app("c")));
        assertEquals(4, stored.size());
    }

    @Test
    public void moveForwardLandsAfterTheLastShownPin() {
        List<PinnedItem> stored = stored();
        assertTrue(DeckPins.move(stored, shown, 0, 2));
        assertEquals(Arrays.asList(folder, b, c, a), stored);
    }

    @Test
    public void moveBackLandsBeforeThePinShownThere() {
        List<PinnedItem> stored = stored();
        assertTrue(DeckPins.move(stored, shown, 2, 0));
        assertEquals(Arrays.asList(c, a, folder, b), stored);
    }

    @Test
    public void aMoveOntoItselfChangesNothing() {
        List<PinnedItem> stored = stored();
        assertFalse(DeckPins.move(stored, shown, 1, 1));
        assertEquals(stored(), stored);
    }

    @Test
    public void removeThenUndoPutsThePinBackWhereItWas() {
        List<PinnedItem> stored = stored();
        int at = DeckPins.remove(stored, id("b"));
        assertEquals(2, at);
        assertEquals(Arrays.asList(a, folder, c), stored);
        assertTrue(DeckPins.restore(stored, b, at));
        assertEquals(stored(), stored);
        assertFalse(DeckPins.restore(stored, b, at));
    }

    @Test
    public void undoAfterTheListShrankGoesToItsEnd() {
        List<PinnedItem> stored = new ArrayList<>(Arrays.asList(a));
        assertTrue(DeckPins.restore(stored, c, 5));
        assertEquals(Arrays.asList(a, c), stored);
    }

    @Test
    public void aFolderIsShownAndMovedByItsKey() {
        folder.apps.add(app("x"));
        folder.apps.add(app("y"));
        List<PinnedItem> stored = stored();
        List<String> keys = Arrays.asList(id("a"), DeckPins.folderKey("f"), id("b"), id("c"));
        assertEquals(DeckPins.folderKey("f"), DeckPins.key(folder));
        assertTrue(DeckPins.move(stored, keys, 1, 3));
        assertEquals(Arrays.asList(a, b, c, folder), stored);
        assertEquals(3, DeckPins.remove(stored, DeckPins.folderKey("f")));
        assertTrue(DeckPins.restore(stored, folder, 1));
        assertEquals(Arrays.asList(a, folder, b, c), stored);
    }

    @Test
    public void anAppDroppedOnAnAppMakesAFolderInTheTargetsPlace() {
        List<PinnedItem> stored = stored();
        assertEquals(LauncherFolderMutator.AppendResult.APPLIED,
            DeckPins.merge(stored, id("b"), a, "n", "Folder"));
        assertEquals(3, stored.size());
        assertEquals(folder, stored.get(0));
        PinnedFolderItem made = (PinnedFolderItem) stored.get(1);
        assertEquals("n", made.id);
        assertEquals(Arrays.asList(b, a), made.apps);
        assertEquals(c, stored.get(2));
    }

    @Test
    public void anAppJoinsAFolderAtTheEndAndNotTwice() {
        folder.apps.add(app("x"));
        List<PinnedItem> stored = stored();
        assertEquals(LauncherFolderMutator.AppendResult.APPLIED,
            DeckPins.merge(stored, DeckPins.folderKey("f"), app("d"), "n", "Folder"));
        assertEquals(Arrays.asList(a, folder, b, c), stored);
        assertEquals(2, folder.apps.size());
        assertEquals(LauncherFolderMutator.AppendResult.DUPLICATE,
            DeckPins.merge(stored, DeckPins.folderKey("f"), app("d"), "n", "Folder"));
        assertEquals(LauncherFolderMutator.AppendResult.DUPLICATE,
            DeckPins.merge(stored, id("a"), app("a"), "n", "Folder"));
        assertFalse(DeckPins.canMerge(a, app("a")));
        assertTrue(DeckPins.canMerge(folder, app("z")));
    }
}
