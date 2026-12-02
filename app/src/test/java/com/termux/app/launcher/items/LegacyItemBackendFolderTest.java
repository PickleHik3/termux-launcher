package com.termux.app.launcher.items;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A folder made on the dock leaves the store when it leaves the dock, decided from what the store
 * holds, so a restart in between changes nothing; a folder the store held before keeps its
 * drawer entity.
 */
public class LegacyItemBackendFolderTest {

    /** The pin store as the repository keeps it: dock pins, and every folder (drawer included). */
    private static final class Store implements LegacyItemBackend.PinStore {
        List<PinnedItem> pins = new ArrayList<>();
        final Map<String, PinnedFolderItem> folders = new LinkedHashMap<>();

        @NonNull @Override public List<PinnedItem> load() {
            List<PinnedItem> out = new ArrayList<>();
            for (PinnedItem pin : pins) {
                out.add(pin instanceof PinnedFolderItem ? copy((PinnedFolderItem) pin) : pin);
            }
            return out;
        }

        @Override public boolean save(@NonNull List<PinnedItem> value) {
            pins = new ArrayList<>();
            for (PinnedItem pin : value) {
                if (pin instanceof PinnedFolderItem) {
                    PinnedFolderItem folder = copy((PinnedFolderItem) pin);
                    folders.put(folder.id, folder);
                    pins.add(folder);
                } else {
                    pins.add(pin);
                }
            }
            return true;
        }

        @Override public boolean holdsFolder(@NonNull String folderId) {
            return folders.containsKey(folderId);
        }

        @Override public void dropFolder(@NonNull String folderId) {
            folders.remove(folderId);
        }

        private static PinnedFolderItem copy(PinnedFolderItem folder) {
            PinnedFolderItem copy = new PinnedFolderItem(folder.id, folder.title);
            copy.dockOnly = folder.dockOnly;
            copy.apps.addAll(folder.apps);
            return copy;
        }
    }

    private static PinnedAppItem pin(String name) {
        return new PinnedAppItem(new AppRef("com." + name, "com." + name + ".Main"), null);
    }

    private final Store store = new Store();

    private static ItemWriter writer(LegacyItemBackend backend) {
        return new ItemWriter(backend, ItemRules.Capacities.DEFAULT, new ItemUndo(),
            new ItemUndo.Notices() {
                @Override public void undoable(@NonNull String label, boolean removal,
                                               @NonNull Runnable onUndo) {}
                @Override public void refused() {}
            });
    }

    private static int dockId(ItemWriter writer, int rank) {
        return writer.snapshot().children(Container.DOCK).get(rank).id;
    }

    /** Merges the dock's first two pins into a folder; its store id. */
    private String mergeFirstTwo(ItemWriter writer) {
        assertTrue(writer.commitQuiet(new ItemCommand.Merge(dockId(writer, 0), dockId(writer, 1),
            "Pair")).done());
        PinnedFolderItem folder = (PinnedFolderItem) store.pins.get(0);
        assertTrue("the store marks a folder made on the dock", folder.dockOnly);
        return folder.id;
    }

    @Test public void aFolderMadeOnTheDockLeavesTheStoreWithItBeforeARestart() {
        store.pins.addAll(Arrays.asList(pin("a"), pin("b"), pin("c")));
        ItemWriter writer = writer(new LegacyItemBackend(store));
        String folder = mergeFirstTwo(writer);

        assertTrue(writer.commitQuiet(new ItemCommand.Remove(dockId(writer, 0))).done());

        assertFalse(store.holdsFolder(folder));
    }

    @Test public void aFolderMadeOnTheDockLeavesTheStoreWithItAfterARestart() {
        store.pins.addAll(Arrays.asList(pin("a"), pin("b"), pin("c")));
        String folder = mergeFirstTwo(writer(new LegacyItemBackend(store)));
        // The launcher restarts: a new backend over the same store, nothing kept in memory.
        ItemWriter writer = writer(new LegacyItemBackend(store));
        // Another write first, so the folder is written again by the new backend.
        assertTrue(writer.commitQuiet(new ItemCommand.Move(dockId(writer, 1),
            new Place.Dock(0))).done());

        assertTrue(writer.commitQuiet(new ItemCommand.Remove(dockId(writer, 1))).done());

        assertFalse(store.holdsFolder(folder));
    }

    @Test public void aFolderTheStoreHeldBeforeKeepsItsDrawerEntity() {
        PinnedFolderItem held = new PinnedFolderItem("drawer-folder", "Held");
        held.apps.addAll(Arrays.asList(pin("x"), pin("y")));
        store.folders.put(held.id, held);
        store.pins.addAll(Arrays.asList(pin("a"), held));
        ItemWriter writer = writer(new LegacyItemBackend(store));
        assertTrue(writer.commitQuiet(new ItemCommand.Move(dockId(writer, 1),
            new Place.Dock(0))).done());
        assertFalse(((PinnedFolderItem) store.pins.get(0)).dockOnly);
        writer = writer(new LegacyItemBackend(store));

        assertTrue(writer.commitQuiet(new ItemCommand.Remove(dockId(writer, 0))).done());

        assertTrue(store.holdsFolder(held.id));
        assertEquals(1, store.pins.size());
    }
}
