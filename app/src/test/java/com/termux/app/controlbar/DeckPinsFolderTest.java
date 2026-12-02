package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** An app inside a dock folder: moved within it, taken out of it, and put back. */
public class DeckPinsFolderTest {

    private static PinnedAppItem app(String name) {
        return new PinnedAppItem(new AppRef("pkg." + name, "pkg." + name + ".Main"));
    }

    private final PinnedAppItem a = app("a");
    private final PinnedAppItem b = app("b");
    private final PinnedAppItem c = app("c");
    private final PinnedAppItem d = app("d");

    private PinnedFolderItem folder(PinnedAppItem... apps) {
        PinnedFolderItem folder = new PinnedFolderItem("f", "Games");
        folder.cols = 4;
        folder.apps.addAll(Arrays.asList(apps));
        return folder;
    }

    private static List<String> ids(List<PinnedAppItem> apps) {
        List<String> out = new ArrayList<>();
        for (PinnedAppItem app : apps) out.add(app.appRef.packageName);
        return out;
    }

    @Test
    public void movesWithinTheFolder() {
        List<PinnedItem> stored = new ArrayList<>(Arrays.asList(a, folder(b, c, d)));
        assertTrue(DeckPins.moveInFolder(stored, "f", b.appRef.stableId(), 2));
        assertEquals(Arrays.asList("pkg.c", "pkg.d", "pkg.b"),
            ids(((PinnedFolderItem) stored.get(1)).apps));
        assertFalse(DeckPins.moveInFolder(stored, "f", a.appRef.stableId(), 0));
        assertFalse(DeckPins.moveInFolder(stored, "nope", b.appRef.stableId(), 0));
    }

    @Test
    public void takesAnAppOut() {
        List<PinnedItem> stored = new ArrayList<>(Arrays.asList(a, folder(b, c, d)));
        assertSame(c, DeckPins.takeFromFolder(stored, "f", c.appRef.stableId()));
        assertEquals(Arrays.asList("pkg.b", "pkg.d"), ids(((PinnedFolderItem) stored.get(1)).apps));
        assertNull(DeckPins.takeFromFolder(stored, "f", c.appRef.stableId()));
    }

    @Test
    public void putsBackIntoTheFolderAtItsSlot() {
        List<PinnedItem> stored = new ArrayList<>(Arrays.asList(a, folder(b, c, d)));
        PinnedFolderItem before = DeckPins.snapshot((PinnedFolderItem) stored.get(1));
        DeckPins.takeFromFolder(stored, "f", c.appRef.stableId());
        assertTrue(DeckPins.putBack(stored, before, 1, c, 1));
        assertEquals(Arrays.asList("pkg.b", "pkg.c", "pkg.d"),
            ids(((PinnedFolderItem) stored.get(1)).apps));
        assertFalse("back already", DeckPins.putBack(stored, before, 1, c, 1));
    }

    @Test
    public void putsBackAFolderThatDissolved() {
        PinnedFolderItem two = folder(b, c);
        List<PinnedItem> stored = new ArrayList<>(Arrays.asList(a, two, d));
        PinnedFolderItem before = DeckPins.snapshot(two);
        DeckPins.takeFromFolder(stored, "f", b.appRef.stableId());
        // The store's save: the folder left with one app is that app, in its place.
        stored.set(1, c);
        assertTrue(DeckPins.putBack(stored, before, 1, b, 0));
        assertEquals(3, stored.size());
        PinnedFolderItem again = (PinnedFolderItem) stored.get(1);
        assertEquals("f", again.id);
        assertEquals("Games", again.title);
        assertEquals(4, again.cols);
        assertEquals(Arrays.asList("pkg.b", "pkg.c"), ids(again.apps));
    }

    @Test
    public void putsBackOnTheDockWhenTheFolderIsGone() {
        PinnedFolderItem two = folder(b, c);
        List<PinnedItem> stored = new ArrayList<>(Arrays.asList(a, d));
        PinnedFolderItem before = DeckPins.snapshot(two);
        assertTrue(DeckPins.putBack(stored, before, 1, b, 0));
        assertSame(b, stored.get(1));
    }

    @Test
    public void putsNothingBackForAnAppOnTheDockAgain() {
        List<PinnedItem> stored = new ArrayList<>(Arrays.asList(a, folder(c, d), b));
        PinnedFolderItem before = DeckPins.snapshot(folder(b, c, d));
        assertFalse(DeckPins.putBack(stored, before, 1, b, 0));
        assertEquals(2, ((PinnedFolderItem) stored.get(1)).apps.size());
    }

    @Test
    public void snapshotKeepsItsOwnApps() {
        PinnedFolderItem live = folder(b, c);
        PinnedFolderItem copy = DeckPins.snapshot(live);
        live.apps.remove(0);
        assertNotNull(copy);
        assertEquals(2, copy.apps.size());
    }
}
