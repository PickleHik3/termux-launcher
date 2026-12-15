package com.termux.app.launcher.items;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedItem;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The one writer: every command's inverse restores the snapshot, and Undo checks versions. */
public class ItemWriterTest {

    private static final ItemRules.Capacities CAPS = ItemRules.Capacities.DEFAULT;
    private static final int PAGE = 7;

    private int next = -100;
    private final ItemWriter.Ids ids = () -> next--;

    private static AppRef ref(String name) {
        return new AppRef("com." + name, "com." + name + ".Main");
    }

    private static LauncherItem app(int id, String name, Place place) {
        return LauncherItem.builder(id, ItemKind.APP, place).app(ref(name)).build();
    }

    private static LauncherItem folder(int id, String title, Place place) {
        return LauncherItem.builder(id, ItemKind.FOLDER, place).title(title).build();
    }

    /** Dock: a b c d, folder F (x, y) at rank 4; Home: h at (0,0), folder H (p, q) at (1,0). */
    private static ItemSnapshot start() {
        List<LauncherItem> items = new ArrayList<>();
        String[] dock = {"a", "b", "c", "d"};
        for (int i = 0; i < dock.length; i++) items.add(app(i + 1, dock[i], new Place.Dock(i)));
        items.add(folder(10, "F", new Place.Dock(4)));
        items.add(app(11, "x", new Place.Folder(10, 0)));
        items.add(app(12, "y", new Place.Folder(10, 1)));
        items.add(app(20, "h", new Place.HomePage(PAGE, 0, 0, 1, 1)));
        items.add(folder(30, "H", new Place.HomePage(PAGE, 1, 0, 1, 1)));
        items.add(app(31, "p", new Place.Folder(30, 0)));
        items.add(app(32, "q", new Place.Folder(30, 1)));
        return ItemSnapshot.of(items, Collections.singletonList(PAGE));
    }

    private ItemWriter.Result apply(ItemSnapshot snapshot, ItemCommand command) {
        return ItemWriter.apply(snapshot, command, CAPS, ids);
    }

    /** The dock's apps and folders by name, in order. */
    private static List<String> dock(ItemSnapshot s) {
        List<String> names = new ArrayList<>();
        for (LauncherItem item : s.children(Container.DOCK)) names.add(name(item));
        return names;
    }

    private static List<String> members(ItemSnapshot s, int folderId) {
        List<String> names = new ArrayList<>();
        for (LauncherItem item : s.members(folderId)) names.add(name(item));
        return names;
    }

    private static String name(LauncherItem item) {
        return item.kind == ItemKind.FOLDER ? item.title : item.app().packageName.substring(4);
    }

    /** Same ids, and each item equal but for its version. */
    private static void assertSameItems(ItemSnapshot expected, ItemSnapshot actual) {
        assertEquals(expected.items().size(), actual.items().size());
        for (LauncherItem item : expected.items()) {
            LauncherItem other = actual.get(item.id);
            assertNotNull("missing " + item, other);
            assertTrue(item + " vs " + other, ItemWriter.sameButVersion(item, other));
        }
    }

    /** Applies {@code command}, then its inverse, and checks the start comes back. */
    private ItemWriter.Result roundTrip(ItemCommand command) {
        ItemSnapshot before = start();
        ItemWriter.Result done = apply(before, command);
        assertEquals(ItemWriter.Status.DONE, done.status);
        assertNotNull(done.inverse);
        ItemWriter.Result undone = apply(done.snapshot, done.inverse);
        assertEquals(ItemWriter.Status.DONE, undone.status);
        assertSameItems(before, undone.snapshot);
        return done;
    }

    @Test public void everyCommandsInverseRestoresTheSnapshot() {
        roundTrip(new ItemCommand.Move(1, new Place.Dock(3)));
        roundTrip(new ItemCommand.Move(11, new Place.Dock(1)));
        roundTrip(new ItemCommand.Move(2, new Place.Folder(10, 0)));
        roundTrip(new ItemCommand.Move(10, new Place.HomePage(PAGE, 2, 0, 1, 1)));
        roundTrip(new ItemCommand.Move(30, new Place.Dock(0)));
        roundTrip(new ItemCommand.MoveAll(Arrays.asList(new ItemCommand.Move(1, new Place.Dock(3)),
            new ItemCommand.Move(20, new Place.HomePage(PAGE, 3, 3, 1, 1)))));
        roundTrip(new ItemCommand.Merge(1, 3, "New"));
        roundTrip(new ItemCommand.Merge(2, 10, "New"));
        roundTrip(new ItemCommand.Merge(20, 4, "New"));
        roundTrip(ItemCommand.Merge.incoming(app(0, "z", new Place.Dock(0)), 2, "New"));
        roundTrip(new ItemCommand.Remove(10));
        roundTrip(new ItemCommand.Remove(3));
        roundTrip(new ItemCommand.Remove(12));
        roundTrip(new ItemCommand.Add(app(0, "z", new Place.Dock(1))));
        roundTrip(new ItemCommand.Add(folder(0, "G", new Place.Dock(2)),
            Arrays.asList(app(0, "m", new Place.Dock(0)), app(0, "n", new Place.Dock(0)))));
        roundTrip(new ItemCommand.Rename(10, "Games"));
        roundTrip(new ItemCommand.Restyle(10, new LauncherItem.Look(null, 4, 4, true, 0xFF00FF00)));
        roundTrip(new ItemCommand.Batch(Arrays.asList(
            new ItemCommand.Add(app(0, "z", new Place.Dock(1))),
            new ItemCommand.Add(folder(0, "G", new Place.Dock(2)),
                Arrays.asList(app(0, "m", new Place.Dock(0)), app(0, "n", new Place.Dock(0)))))));
        roundTrip(new ItemCommand.Batch(Arrays.asList(new ItemCommand.Merge(1, 20, "New"),
            new ItemCommand.Merge(2, 20, "New"))));
    }

    @Test public void aBatchOfAddsLandsInOrderAsOneCommand() {
        ItemWriter.Result r = apply(start(), new ItemCommand.Batch(Arrays.asList(
            new ItemCommand.Add(app(0, "z", new Place.Dock(1))),
            new ItemCommand.Add(folder(0, "G", new Place.Dock(2)),
                Arrays.asList(app(0, "m", new Place.Dock(0)), app(0, "n", new Place.Dock(0)))))));
        assertEquals(ItemWriter.Status.DONE, r.status);
        assertEquals(Arrays.asList("a", "z", "G", "b", "c", "d", "F"), dock(r.snapshot));
    }

    @Test public void aBatchWithOneRefusedPartChangesNothing() {
        ItemWriter.Result r = apply(start(), new ItemCommand.Batch(Arrays.asList(
            new ItemCommand.Add(app(0, "z", new Place.Dock(1))),
            new ItemCommand.Add(app(0, "a", new Place.Dock(2))))));
        assertEquals(ItemWriter.Status.NOT_ALLOWED, r.status);
        assertEquals(Arrays.asList("a", "b", "c", "d", "F"), dock(r.snapshot));
    }

    @Test public void aBatchOfMergesOntoOneIconMakesOneFolderTargetFirst() {
        ItemWriter.Result r = apply(start(), new ItemCommand.Batch(Arrays.asList(
            new ItemCommand.Merge(1, 20, "Picked"), new ItemCommand.Merge(2, 20, "Picked"))));
        assertEquals(ItemWriter.Status.DONE, r.status);
        assertEquals(Arrays.asList("h", "a", "b"), members(r.snapshot, r.madeId));
        assertEquals("Picked", r.snapshot.get(r.madeId).title);
        assertEquals(Arrays.asList("c", "d", "F"), dock(r.snapshot));
    }

    @Test public void theWayBackOverTwoCommitsPutsAnAppBackInItsFolder() {
        ItemSnapshot before = start();
        // Carried out of folder H onto Home (which dissolves it), then put down in another cell.
        ItemWriter.Result out = apply(before, new ItemCommand.Move(31,
            new Place.HomePage(PAGE, 2, 0, 1, 1)));
        ItemWriter.Result down = apply(out.snapshot, new ItemCommand.Move(31,
            new Place.HomePage(PAGE, 3, 2, 1, 1)));
        ItemCommand.Restore back = ItemWriter.inverseBetween(before, down.snapshot);
        assertNotNull(back);
        ItemWriter.Result undone = apply(down.snapshot, back);
        assertEquals(ItemWriter.Status.DONE, undone.status);
        assertSameItems(before, undone.snapshot);
        // Moved again since: refused.
        ItemWriter.Result again = apply(down.snapshot, new ItemCommand.Move(31,
            new Place.HomePage(PAGE, 0, 3, 1, 1)));
        assertEquals(ItemWriter.Status.MOVED_SINCE, apply(again.snapshot, back).status);
        assertNull(ItemWriter.inverseBetween(before, before));
    }

    @Test public void aBatchHoldsNoBatchNorRestore() {
        assertEquals(ItemWriter.Status.NOT_ALLOWED, apply(start(), new ItemCommand.Batch(
            Collections.singletonList(new ItemCommand.Batch(Collections.<ItemCommand>emptyList()))))
            .status);
    }

    @Test public void aMoveAlongTheDockCountsTheRankOnceTheItemHasLeft() {
        ItemWriter.Result r = apply(start(), new ItemCommand.Move(1, new Place.Dock(2)));
        assertEquals(Arrays.asList("b", "c", "a", "d", "F"), dock(r.snapshot));
        assertEquals(ItemWriter.Status.UNCHANGED,
            apply(start(), new ItemCommand.Move(1, new Place.Dock(0))).status);
    }

    @Test public void aMergeMakesAFolderInTheTargetsPlaceTargetFirst() {
        ItemWriter.Result r = apply(start(), new ItemCommand.Merge(1, 3, "New"));
        assertEquals(Arrays.asList("b", "New", "d", "F"), dock(r.snapshot));
        assertEquals(Arrays.asList("c", "a"), members(r.snapshot, r.madeId));
        ItemWriter.Result home = apply(start(), new ItemCommand.Merge(20, 31, "New"));
        assertEquals(ItemWriter.Status.NOT_ALLOWED, home.status);
    }

    @Test public void anAppTakenOutOfATwoAppFolderDissolvesItAndUndoBringsItBack() {
        ItemWriter.Result r = apply(start(), new ItemCommand.Move(11, new Place.Dock(0)));
        assertEquals(Arrays.asList("x", "a", "b", "c", "d", "y"), dock(r.snapshot));
        assertNull(r.snapshot.get(10));
        ItemWriter.Result undone = apply(r.snapshot, r.inverse);
        assertEquals(Arrays.asList("a", "b", "c", "d", "F"), dock(undone.snapshot));
        assertEquals(Arrays.asList("x", "y"), members(undone.snapshot, 10));
    }

    @Test public void anAppAlreadyOnTheDocksTopLevelIsRefused() {
        assertEquals(ItemWriter.Status.NOT_ALLOWED,
            apply(start(), new ItemCommand.Add(app(0, "a", new Place.Dock(0)))).status);
        List<LauncherItem> items = start().items();
        items.add(app(40, "a", new Place.HomePage(PAGE, 3, 3, 1, 1)));
        ItemSnapshot withHomeA = ItemSnapshot.of(items, Collections.singletonList(PAGE));
        assertEquals(ItemWriter.Status.NOT_ALLOWED,
            apply(withHomeA, new ItemCommand.Move(40, new Place.Dock(0))).status);
        // A folder never goes into a folder.
        assertEquals(ItemWriter.Status.NOT_ALLOWED,
            apply(start(), new ItemCommand.Move(30, new Place.Folder(10, 0))).status);
    }

    @Test public void anAppJoiningADockFolderLeavesTheDocksTopLevel() {
        ItemWriter.Result r = apply(start(),
            ItemCommand.Merge.incoming(app(0, "a", new Place.Dock(0)), 10, "New"));
        assertEquals(ItemWriter.Status.DONE, r.status);
        assertEquals(Arrays.asList("b", "c", "d", "F"), dock(r.snapshot));
        assertEquals(Arrays.asList("x", "y", "a"), members(r.snapshot, 10));
    }

    @Test public void undoIsRefusedOnceAnItemItTouchesChanged() {
        ItemWriter.Result moved = apply(start(), new ItemCommand.Move(1, new Place.Dock(3)));
        ItemWriter.Result again = apply(moved.snapshot, new ItemCommand.Move(1, new Place.Dock(0)));
        ItemWriter.Result undo = apply(again.snapshot, moved.inverse);
        assertEquals(ItemWriter.Status.MOVED_SINCE, undo.status);
        assertSame(again.snapshot, undo.snapshot);
    }

    @Test public void undoOfAFolderMoveKeepsAppsAddedToItSince() {
        ItemWriter.Result moved = apply(start(),
            new ItemCommand.Move(10, new Place.HomePage(PAGE, 2, 0, 1, 1)));
        ItemWriter.Result joined = apply(moved.snapshot,
            ItemCommand.Merge.incoming(app(0, "z", new Place.Dock(0)), 10, "New"));
        assertEquals(ItemWriter.Status.DONE, joined.status);
        ItemWriter.Result undo = apply(joined.snapshot, moved.inverse);
        assertEquals(ItemWriter.Status.DONE, undo.status);
        assertEquals(Arrays.asList("a", "b", "c", "d", "F"), dock(undo.snapshot));
        assertEquals(Arrays.asList("x", "y", "z"), members(undo.snapshot, 10));
    }

    @Test public void undoThatWouldDropAFolderSomethingJoinedIsRefused() {
        ItemWriter.Result merged = apply(start(), new ItemCommand.Merge(1, 3, "New"));
        ItemWriter.Result joined = apply(merged.snapshot, new ItemCommand.Move(4,
            new Place.Folder(merged.madeId, 9)));
        assertEquals(ItemWriter.Status.DONE, joined.status);
        assertEquals(ItemWriter.Status.MOVED_SINCE, apply(joined.snapshot, merged.inverse).status);
    }

    @Test public void undoAfterAnUnrelatedAppendStillPutsTheItemBackInItsPlace() {
        ItemWriter.Result removed = apply(start(), new ItemCommand.Remove(2));
        ItemWriter.Result added = apply(removed.snapshot,
            new ItemCommand.Add(app(0, "z", new Place.Dock(99))));
        assertEquals(Arrays.asList("a", "c", "d", "F", "z"), dock(added.snapshot));
        ItemWriter.Result undo = apply(added.snapshot, removed.inverse);
        assertEquals(ItemWriter.Status.DONE, undo.status);
        assertEquals(Arrays.asList("a", "b", "c", "d", "F", "z"), dock(undo.snapshot));
    }

    @Test public void anUndoWritesANewVersionSoAnOlderRestoreNeverAppliesAgain() {
        ItemWriter.Result moved = apply(start(),
            new ItemCommand.Move(20, new Place.HomePage(PAGE, 2, 0, 1, 1)));
        ItemWriter.Result undone = apply(moved.snapshot, moved.inverse);
        assertEquals(ItemWriter.Status.DONE, undone.status);
        assertTrue(undone.snapshot.get(20).version > moved.snapshot.get(20).version);
        // Another command lands the item exactly where the first one did.
        ItemWriter.Result again = apply(undone.snapshot,
            new ItemCommand.Move(20, new Place.HomePage(PAGE, 2, 0, 1, 1)));
        assertTrue(again.snapshot.get(20).version > undone.snapshot.get(20).version);
        assertEquals(ItemWriter.Status.MOVED_SINCE, apply(again.snapshot, moved.inverse).status);
    }

    @Test public void aRemovalsUndoWritesANewVersionSoAnOlderRestoreNeverAppliesAgain() {
        ItemWriter.Result moved = apply(start(),
            new ItemCommand.Move(20, new Place.HomePage(PAGE, 2, 0, 1, 1)));
        ItemWriter.Result removed = apply(moved.snapshot, new ItemCommand.Remove(20));
        ItemWriter.Result undone = apply(removed.snapshot, removed.inverse);
        assertEquals(ItemWriter.Status.DONE, undone.status);
        assertTrue(undone.snapshot.get(20).version > moved.snapshot.get(20).version);
        // The carry paths hold a Restore across commits (inverseBetween): it is refused too.
        ItemCommand.Restore between = ItemWriter.inverseBetween(start(), moved.snapshot);
        assertNotNull(between);
        assertEquals(ItemWriter.Status.MOVED_SINCE, apply(undone.snapshot, between).status);
        assertEquals(ItemWriter.Status.MOVED_SINCE, apply(undone.snapshot, moved.inverse).status);
    }

    @Test public void everyChangedItemHasItsVersionRaised() {
        ItemWriter.Result r = apply(start(), new ItemCommand.Move(1, new Place.Dock(1)));
        assertEquals(1, r.snapshot.get(1).version);
        assertEquals(1, r.snapshot.get(2).version);
        assertEquals(0, r.snapshot.get(3).version);
    }

    // ---- commit and the one Undo ---------------------------------------------------------------------

    private static final class Memory implements ItemWriter.Backend {
        ItemSnapshot snapshot = start();
        boolean refuse;
        int next = -500;

        @NonNull @Override public ItemSnapshot read() { return snapshot; }

        @Override public boolean write(@NonNull ItemSnapshot before, @NonNull ItemSnapshot after) {
            if (refuse) return false;
            snapshot = after;
            return true;
        }

        @Override public int newId() { return next--; }
    }

    private static final class Heard implements ItemUndo.Notices {
        final List<String> labels = new ArrayList<>();
        final List<Runnable> undos = new ArrayList<>();
        int refused;

        @Override public void undoable(@NonNull String label, boolean removal, @NonNull Runnable onUndo) {
            labels.add(label + (removal ? " (remove)" : ""));
            undos.add(onUndo);
        }

        @Override public void refused() { refused++; }
    }

    @Test public void commitOffersTheUndoAndItPutsTheItemBack() {
        Memory memory = new Memory();
        Heard heard = new Heard();
        ItemWriter writer = new ItemWriter(memory, CAPS, new ItemUndo(), heard);
        assertTrue(writer.commit(new ItemCommand.Remove(2), "Removed").done());
        assertEquals(Collections.singletonList("Removed (remove)"), heard.labels);
        assertEquals(Arrays.asList("a", "c", "d", "F"), dock(memory.snapshot));
        heard.undos.get(0).run();
        assertEquals(Arrays.asList("a", "b", "c", "d", "F"), dock(memory.snapshot));
        assertEquals(0, heard.refused);
        heard.undos.get(0).run();
        assertEquals(Arrays.asList("a", "b", "c", "d", "F"), dock(memory.snapshot));
    }

    @Test public void aNewCommitReplacesTheHeldUndo() {
        Memory memory = new Memory();
        Heard heard = new Heard();
        ItemWriter writer = new ItemWriter(memory, CAPS, new ItemUndo(), heard);
        writer.commit(new ItemCommand.Remove(2), "Removed");
        writer.commit(new ItemCommand.Move(1, new Place.Dock(1)), "Moved");
        heard.undos.get(0).run();
        assertEquals(Arrays.asList("c", "a", "d", "F"), dock(memory.snapshot));
        heard.undos.get(1).run();
        assertEquals(Arrays.asList("a", "c", "d", "F"), dock(memory.snapshot));
    }

    @Test public void anUndoThatFindsItsItemMovedSaysSoAndChangesNothing() {
        Memory memory = new Memory();
        Heard heard = new Heard();
        ItemWriter writer = new ItemWriter(memory, CAPS, new ItemUndo(), heard);
        writer.commit(new ItemCommand.Move(1, new Place.Dock(3)), "Moved");
        writer.commitQuiet(new ItemCommand.Move(1, new Place.Dock(0)));
        ItemSnapshot before = memory.snapshot;
        heard.undos.get(0).run();
        assertEquals(1, heard.refused);
        assertSame(before, memory.snapshot);
    }

    @Test public void commitQuietOffersNoUndoAndARefusedWriteOffersNone() {
        Memory memory = new Memory();
        Heard heard = new Heard();
        ItemWriter writer = new ItemWriter(memory, CAPS, new ItemUndo(), heard);
        assertTrue(writer.commitQuiet(new ItemCommand.Remove(2)).done());
        memory.refuse = true;
        assertEquals(ItemWriter.Status.NOT_WRITTEN,
            writer.commit(new ItemCommand.Remove(3), "Removed").status);
        assertTrue(heard.labels.isEmpty());
    }

    // ---- the dock's pin store through the writer -----------------------------------------------------

    private static final class Pins implements LegacyItemBackend.PinStore {
        final List<PinnedItem> pins = new ArrayList<>();

        @NonNull @Override public List<PinnedItem> load() {
            return new ArrayList<>(pins);
        }

        @Override public boolean save(@NonNull List<PinnedItem> next) {
            pins.clear();
            pins.addAll(next);
            return true;
        }

        @Override public boolean holdsFolder(@NonNull String folderId) { return false; }

        @Override public void dropFolder(@NonNull String folderId) {}

        List<String> names() {
            List<String> names = new ArrayList<>();
            for (PinnedItem pin : pins) {
                names.add(((PinnedAppItem) pin).appRef.packageName.substring(4));
            }
            return names;
        }
    }

    /** Regression: a pin lifted off the deck is moved by its id, not the index it was lifted from. */
    @Test public void anInsertWhileALiftIsLiveKeepsTheLiftedPinById() {
        Pins pins = new Pins();
        for (String name : new String[] {"a", "b", "c", "d"}) {
            pins.pins.add(new PinnedAppItem(ref(name)));
        }
        LegacyItemBackend backend = new LegacyItemBackend(pins);
        ItemWriter writer = new ItemWriter(backend, CAPS, new ItemUndo(), new Heard());
        writer.snapshot();
        String lifted = ref("b").stableId();
        int liftedId = backend.idOf(lifted);
        assertTrue(liftedId != 0);

        // An app is pinned in front while "b" is in the air.
        LauncherItem n = LegacyItemBackend.appItem(0, new PinnedAppItem(ref("n")),
            new Place.Dock(0));
        assertTrue(writer.commitQuiet(new ItemCommand.Add(n)).done());
        assertEquals(Arrays.asList("n", "a", "b", "c", "d"), pins.names());
        assertEquals("the lifted pin keeps its id", liftedId, backend.idOf(lifted));

        assertTrue(writer.commit(new ItemCommand.Move(backend.idOf(lifted), new Place.Dock(3)),
            "Moved").done());
        assertEquals(Arrays.asList("n", "a", "c", "b", "d"), pins.names());
    }

    private static void assertSame(Object expected, Object actual) {
        org.junit.Assert.assertSame(expected, actual);
    }
}
