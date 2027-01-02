package com.termux.app.launcher.items;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedItem;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The dock's store keeps no versions: the backend remembers the ones the writer gave, so an Undo
 * read back from the store still applies, and one whose pins another path changed is refused.
 */
public class LegacyItemBackendUndoTest {

    private static final class Pins implements LegacyItemBackend.PinStore {
        List<PinnedItem> pins = new ArrayList<>();
        @NonNull @Override public List<PinnedItem> load() { return new ArrayList<>(pins); }
        @Override public boolean save(@NonNull List<PinnedItem> value) { pins = new ArrayList<>(value); return true; }
        @Override public boolean holdsFolder(@NonNull String folderId) { return false; }
        @Override public void dropFolder(@NonNull String folderId) {}
    }

    private static PinnedAppItem pin(String name) {
        return new PinnedAppItem(new AppRef("com." + name, "com." + name + ".Main"), null);
    }

    private final Pins store = new Pins();
    private final LegacyItemBackend backend = new LegacyItemBackend(store);
    private final List<Runnable> undos = new ArrayList<>();
    private int refused;
    private final ItemWriter writer = new ItemWriter(backend, ItemRules.Capacities.DEFAULT,
        new ItemUndo(), new ItemUndo.Notices() {
            @Override public void undoable(@NonNull String label, boolean removal, @NonNull Runnable onUndo) {
                undos.add(onUndo);
            }
            @Override public void refused() { refused++; }
        });

    private List<String> order() {
        List<String> out = new ArrayList<>();
        for (PinnedItem item : store.pins) out.add(((PinnedAppItem) item).appRef.packageName);
        return out;
    }

    @Test public void aMoveReadBackFromTheStoreIsUndone() {
        store.pins.addAll(Arrays.asList(pin("a"), pin("b"), pin("c")));
        int a = writer.snapshot().children(Container.DOCK).get(0).id;
        assertTrue(writer.commit(new ItemCommand.Move(a, new Place.Dock(2)), "Moved").done());
        assertEquals(Arrays.asList("com.b", "com.c", "com.a"), order());

        undos.get(0).run();

        assertEquals(0, refused);
        assertEquals(Arrays.asList("com.a", "com.b", "com.c"), order());
    }

    @Test public void anUndoAfterAnotherPathMovedThePinIsRefused() {
        store.pins.addAll(Arrays.asList(pin("a"), pin("b"), pin("c")));
        int a = writer.snapshot().children(Container.DOCK).get(0).id;
        writer.commit(new ItemCommand.Move(a, new Place.Dock(2)), "Moved");
        // Another path writes the pins itself.
        store.pins = new ArrayList<>(Arrays.asList(store.pins.get(2), store.pins.get(0),
            store.pins.get(1)));

        undos.get(0).run();

        assertEquals(1, refused);
        assertEquals(Arrays.asList("com.a", "com.b", "com.c"), order());
    }
}
