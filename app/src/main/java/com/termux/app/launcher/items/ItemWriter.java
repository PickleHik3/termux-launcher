package com.termux.app.launcher.items;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The one path that changes placed items (spec section 3). A surface says what it wants as an
 * {@link ItemCommand}; the writer checks it against {@link ItemRules}, applies it to the snapshot
 * its {@link Backend} reads, writes the result, and hands the command's inverse to
 * {@link ItemUndo}, which raises the Undo notice. No caller chooses whether there is an Undo:
 * {@link #commit} always offers one, and only writes the user did not make use
 * {@link #commitQuiet}.
 *
 * <p>{@link #apply} is the pure part: a snapshot and a command in, the new snapshot, what it
 * touched and the inverse out. Every item it changes has its {@code version} raised, and the
 * inverse applies only while those versions are what the command left
 * ({@link ItemCommand.Restore}).
 */
public final class ItemWriter {

    /** How a command went. */
    public enum Status {
        DONE,
        /** It would change nothing (a move to where the item is). */
        UNCHANGED,
        /** A Home cell it needs is taken. */
        NO_ROOM,
        /** The folder it goes into, or the folder it carries, is over capacity. */
        FOLDER_FULL,
        /** The model never allows it (a folder in a folder, an app twice in one place). */
        NOT_ALLOWED,
        /** An item it names is not there. */
        GONE,
        /** An Undo whose items changed since the command it undoes. */
        MOVED_SINCE,
        /** The store did not take the write. */
        NOT_WRITTEN
    }

    /** Where the items live: read as a snapshot, written back whole. */
    public interface Backend {
        @NonNull ItemSnapshot read();

        /** Writes {@code after} (read as {@code before}); false when the store refused it. */
        boolean write(@NonNull ItemSnapshot before, @NonNull ItemSnapshot after);

        /** A fresh item id, never used before. */
        int newId();
    }

    /** Fresh ids for {@link #apply}. */
    public interface Ids {
        int next();
    }

    /** What applying a command gave. */
    public static final class Result {
        @NonNull public final Status status;
        /** The snapshot after the command, or the one it was refused on. */
        @NonNull public final ItemSnapshot snapshot;
        /** The containers whose contents changed. */
        @NonNull public final Set<Container> touched;
        /** What puts every changed item back; null unless {@link #done()}. */
        @Nullable public final ItemCommand.Restore inverse;
        /** The id an {@code Add} gave its item, or a {@code Merge} its new folder; 0 otherwise. */
        public final int madeId;

        Result(@NonNull Status status, @NonNull ItemSnapshot snapshot, @NonNull Set<Container> touched,
               @Nullable ItemCommand.Restore inverse, int madeId) {
            this.status = status;
            this.snapshot = snapshot;
            this.touched = Collections.unmodifiableSet(touched);
            this.inverse = inverse;
            this.madeId = madeId;
        }

        public boolean done() {
            return status == Status.DONE;
        }

        static Result refused(@NonNull Status status, @NonNull ItemSnapshot snapshot) {
            return new Result(status, snapshot, Collections.<Container>emptySet(), null, 0);
        }
    }

    @NonNull private final Backend backend;
    @NonNull private final ItemRules.Capacities caps;
    @NonNull private final ItemUndo undo;
    @NonNull private final ItemUndo.Notices notices;

    public ItemWriter(@NonNull Backend backend, @NonNull ItemRules.Capacities caps,
                      @NonNull ItemUndo undo, @NonNull ItemUndo.Notices notices) {
        this.backend = backend;
        this.caps = caps;
        this.undo = undo;
        this.notices = notices;
    }

    /** The items as the store holds them now. */
    @NonNull
    public ItemSnapshot snapshot() {
        return backend.read();
    }

    /**
     * Applies {@code command} and writes it, then offers its Undo on a notice saying
     * {@code label} (a removal's notice wears the remove glyph). The Undo replaces the one held.
     */
    @NonNull
    public Result commit(@NonNull ItemCommand command, @NonNull String label) {
        return commit(command, label, null);
    }

    /** What a surface does once its Undo has put things back (turn to the page, trim, redraw). */
    public interface Undone {
        void undone(@NonNull Result result);
    }

    /** {@link #commit(ItemCommand, String)}, running {@code undone} after its Undo applies. */
    @NonNull
    public Result commit(@NonNull ItemCommand command, @NonNull String label,
                         @Nullable Undone undone) {
        Result result = commitQuiet(command);
        ItemCommand.Restore inverse = result.inverse;
        if (result.done() && inverse != null) {
            undo.offer(notices, label, command instanceof ItemCommand.Remove, () -> {
                Result back = commitQuiet(inverse);
                if (back.done() && undone != null) undone.undone(back);
                return back.done();
            });
        }
        return result;
    }

    /** Applies {@code command} and writes it, with no notice and no Undo. */
    @NonNull
    public Result commitQuiet(@NonNull ItemCommand command) {
        ItemSnapshot before = backend.read();
        Result result = apply(before, command, caps, backend::newId);
        if (!result.done()) return result;
        if (!backend.write(before, result.snapshot)) return Result.refused(Status.NOT_WRITTEN, before);
        return result;
    }

    // ---- the pure part -----------------------------------------------------------------------------

    /** A page no surface has: an item carried in by a merge stands there until it joins. */
    private static final int NOWHERE_PAGE = Integer.MIN_VALUE;

    /** {@code command} applied to {@code before}. Nothing is written. */
    @NonNull
    public static Result apply(@NonNull ItemSnapshot before, @NonNull ItemCommand command,
                               @NonNull ItemRules.Capacities caps, @NonNull Ids ids) {
        Work work = new Work(before);
        int[] made = new int[1];
        Status status = step(work, command, caps, ids, made);
        if (status != Status.DONE) return Result.refused(status, before);
        return work.finish(made[0]);
    }

    /**
     * The way back from {@code after} to {@code before} when several commits lie between them (an
     * app carried out of a folder and then put down): as a command's inverse, it applies only while
     * every item it names is as {@code after} holds it. Null when nothing changed.
     */
    @Nullable
    public static ItemCommand.Restore inverseBetween(@NonNull ItemSnapshot before,
                                                     @NonNull ItemSnapshot after) {
        List<LauncherItem> put = new ArrayList<>();
        Set<Integer> drop = new HashSet<>();
        Map<Integer, Integer> expect = new HashMap<>();
        Set<Integer> absent = new HashSet<>();
        for (LauncherItem item : after.items()) {
            LauncherItem was = before.get(item.id);
            if (was == null) {
                drop.add(item.id);
                expect.put(item.id, item.version);
            } else if (!sameButVersion(was, item)) {
                put.add(was);
                expect.put(item.id, item.version);
            }
        }
        for (LauncherItem was : before.items()) {
            if (after.get(was.id) != null) continue;
            put.add(was);
            absent.add(was.id);
        }
        if (put.isEmpty() && drop.isEmpty()) return null;
        return new ItemCommand.Restore(put, drop, expect, absent);
    }

    /**
     * In a batch, a merge onto an icon an earlier part folded into a new folder goes into that
     * folder, so a stack merged onto an icon is one merge per app onto the same target.
     */
    @NonNull
    private static ItemCommand madeFolderOf(@NonNull Work work, @NonNull ItemCommand part) {
        if (!(part instanceof ItemCommand.Merge)) return part;
        ItemCommand.Merge merge = (ItemCommand.Merge) part;
        LauncherItem target = work.items.get(merge.targetId);
        if (target == null || !(target.place instanceof Place.Folder)) return part;
        int folderId = ((Place.Folder) target.place).folderId;
        if (work.before.get(folderId) != null) return part;
        return merge.incoming != null
            ? ItemCommand.Merge.incoming(merge.incoming, folderId, merge.title)
            : new ItemCommand.Merge(merge.id, folderId, merge.title);
    }

    /** One command applied to {@code work}: its status, the item it made (if any) in {@code made}. */
    @NonNull
    private static Status step(@NonNull Work work, @NonNull ItemCommand command,
                               @NonNull ItemRules.Capacities caps, @NonNull Ids ids,
                               @NonNull int[] made) {
        Status status;
        if (command instanceof ItemCommand.Add) {
            status = work.add((ItemCommand.Add) command, caps, ids, made);
        } else if (command instanceof ItemCommand.Move) {
            status = work.move((ItemCommand.Move) command, caps);
        } else if (command instanceof ItemCommand.MoveAll) {
            status = Status.UNCHANGED;
            List<ItemCommand.Move> moves = ((ItemCommand.MoveAll) command).moves;
            // Home items leave their cells together first, so a stack can land on cells its own
            // items stood on; one that lands where it stood changes nothing.
            for (ItemCommand.Move move : moves) {
                LauncherItem item = work.items.get(move.id);
                if (item == null || !(item.place instanceof Place.HomePage)
                        || !(move.to instanceof Place.HomePage)) continue;
                Place.HomePage at = (Place.HomePage) item.place;
                work.items.put(item.id, item.toBuilder().place(new Place.HomePage(NOWHERE_PAGE,
                    at.cellX, at.cellY, at.spanX, at.spanY)).build());
            }
            for (ItemCommand.Move move : moves) {
                Status one = work.move(move, caps);
                if (one == Status.UNCHANGED) continue;
                if (one != Status.DONE) return one;
                status = Status.DONE;
            }
        } else if (command instanceof ItemCommand.Merge) {
            ItemCommand.Merge merge = (ItemCommand.Merge) command;
            status = work.merge(merge, merge.incoming, caps, ids, made);
        } else if (command instanceof ItemCommand.Remove) {
            status = work.remove(((ItemCommand.Remove) command).id);
        } else if (command instanceof ItemCommand.Rename) {
            ItemCommand.Rename rename = (ItemCommand.Rename) command;
            status = work.edit(rename.id, item -> item.toBuilder().title(rename.title).build());
        } else if (command instanceof ItemCommand.Restyle) {
            ItemCommand.Restyle restyle = (ItemCommand.Restyle) command;
            status = work.edit(restyle.id, item -> item.toBuilder().look(restyle.look).build());
        } else if (command instanceof ItemCommand.Batch) {
            status = Status.UNCHANGED;
            for (ItemCommand part : ((ItemCommand.Batch) command).commands) {
                if (part instanceof ItemCommand.Batch || part instanceof ItemCommand.Restore) {
                    return Status.NOT_ALLOWED;
                }
                Status one = step(work, madeFolderOf(work, part), caps, ids, made);
                if (one == Status.UNCHANGED) continue;
                if (one != Status.DONE) return one;
                status = Status.DONE;
            }
        } else if (command instanceof ItemCommand.Restore) {
            status = work.restore((ItemCommand.Restore) command);
        } else {
            status = Status.NOT_ALLOWED;
        }
        return status;
    }

    private interface Edit {
        @NonNull LauncherItem apply(@NonNull LauncherItem item);
    }

    /** A command being applied: the items by id, changed in place. */
    private static final class Work {
        @NonNull final ItemSnapshot before;
        @NonNull final LinkedHashMap<Integer, LauncherItem> items = new LinkedHashMap<>();

        Work(@NonNull ItemSnapshot before) {
            this.before = before;
            for (LauncherItem item : before.items()) items.put(item.id, item);
        }

        @NonNull ItemSnapshot now() {
            return ItemSnapshot.of(new ArrayList<>(items.values()), before.pageOrder());
        }

        // ---- commands ----

        Status add(@NonNull ItemCommand.Add add, @NonNull ItemRules.Capacities caps,
                   @NonNull Ids ids, @NonNull int[] made) {
            LauncherItem item = add.item;
            Place to = item.place;
            if (item.kind == ItemKind.FOLDER) {
                if (!(to instanceof Place.HomePage || to instanceof Place.Dock)) return Status.NOT_ALLOWED;
                if (add.members.size() < ItemRules.MIN_FOLDER_MEMBERS) return Status.NOT_ALLOWED;
                if (add.members.size() > ItemRules.folderCapacity(to, caps)) return Status.FOLDER_FULL;
                Set<String> keys = new HashSet<>();
                for (LauncherItem member : add.members) {
                    if (member.kind != ItemKind.APP || !keys.add(member.appKey())) return Status.NOT_ALLOWED;
                }
                // The folder's cells are checked as an icon's: a folder takes no other room.
                ItemRules.Verdict room = to instanceof Place.HomePage
                    ? ItemRules.canAdd(now(), LauncherItem.builder(0, ItemKind.APP, to)
                        .app(add.members.get(0).app()).build(), to, caps)
                    : ItemRules.Verdict.OK;
                if (room != ItemRules.Verdict.OK) return status(room);
            } else {
                if (!add.members.isEmpty()) return Status.NOT_ALLOWED;
                ItemRules.Verdict verdict = ItemRules.canAdd(now(), item.toBuilder().id(0).build(), to, caps);
                if (verdict != ItemRules.Verdict.OK) return status(verdict);
                if (to instanceof Place.Dock && onDockTopLevel(item.appKey(), 0)) return Status.NOT_ALLOWED;
            }
            int id = ids.next();
            made[0] = id;
            LauncherItem placed = item.toBuilder().id(id).version(0).build();
            LauncherItem displaced = ItemRules.dockPinDisplacedBy(now(), placed, to);
            if (displaced != null) remove(displaced.id);
            attach(placed, to);
            for (int i = 0; i < add.members.size(); i++) {
                LauncherItem member = add.members.get(i).toBuilder().id(ids.next())
                    .place(new Place.Folder(id, i)).version(0).build();
                items.put(member.id, member);
            }
            return Status.DONE;
        }

        Status move(@NonNull ItemCommand.Move move, @NonNull ItemRules.Capacities caps) {
            LauncherItem item = items.get(move.id);
            if (item == null) return Status.GONE;
            Place to = move.to;
            if (item.place.equals(to)) return Status.UNCHANGED;
            ItemSnapshot now = now();
            ItemRules.Verdict verdict = ItemRules.canMove(now, item.id, to, caps);
            if (verdict != ItemRules.Verdict.OK) return status(verdict);
            if (to instanceof Place.Dock && !(item.place instanceof Place.Dock)
                    && onDockTopLevel(item.appKey(), item.id)) {
                return Status.NOT_ALLOWED;
            }
            LauncherItem displaced = ItemRules.dockPinDisplacedBy(now, item, to);
            Container from = detach(item.id);
            if (displaced != null && displaced.id != item.id) remove(displaced.id);
            attach(items.get(item.id), to);
            if (from.type == Container.Type.FOLDER && !from.equals(to.container())) settle(from.id);
            return Status.DONE;
        }

        Status merge(@NonNull ItemCommand.Merge merge, @Nullable LauncherItem incoming,
                     @NonNull ItemRules.Capacities caps, @NonNull Ids ids, @NonNull int[] made) {
            int draggedId = merge.id;
            if (incoming != null) {
                if (incoming.kind != ItemKind.APP) return Status.NOT_ALLOWED;
                draggedId = ids.next();
                items.put(draggedId, incoming.toBuilder().id(draggedId).version(0)
                    .place(new Place.HomePage(NOWHERE_PAGE, 0, 0, 1, 1)).build());
            }
            ItemRules.Merge verdict = ItemRules.canMerge(now(), draggedId, merge.targetId, caps);
            if (verdict.verdict != ItemRules.Verdict.OK) return status(verdict.verdict);
            LauncherItem dragged = items.get(draggedId);
            if (verdict.kind == ItemRules.MergeKind.ADD_TO_FOLDER) {
                LauncherItem folder = items.get(merge.targetId);
                Place to = new Place.Folder(folder.id, Integer.MAX_VALUE);
                if (dragged.place.container().equals(to.container())) return Status.UNCHANGED;
                return move(new ItemCommand.Move(draggedId, to), caps);
            }
            Container from = detach(draggedId);
            LauncherItem target = items.get(merge.targetId);
            int folderId = ids.next();
            made[0] = folderId;
            LauncherItem folder = LauncherItem.builder(folderId, ItemKind.FOLDER, target.place)
                .title(merge.title).build();
            items.put(folderId, folder);
            List<LauncherItem> order = ItemRules.mergedOrder(items.get(draggedId), target);
            for (int i = 0; i < order.size(); i++) {
                LauncherItem member = order.get(i);
                items.put(member.id, member.toBuilder().place(new Place.Folder(folderId, i)).build());
            }
            if (folder.place instanceof Place.Dock) {
                String key = dragged.appKey();
                for (LauncherItem pin : new ArrayList<>(items.values())) {
                    if (pin.place instanceof Place.Dock && pin.kind == ItemKind.APP
                            && key != null && key.equals(pin.appKey())) {
                        remove(pin.id);
                    }
                }
            }
            if (from.type == Container.Type.FOLDER) settle(from.id);
            return Status.DONE;
        }

        Status remove(int id) {
            LauncherItem item = items.get(id);
            if (item == null) return Status.GONE;
            if (item.kind == ItemKind.FOLDER) {
                for (Integer member : ranked(Container.folder(id))) items.remove(member);
            }
            Container from = detach(id);
            items.remove(id);
            if (from.type == Container.Type.FOLDER) settle(from.id);
            return Status.DONE;
        }

        Status edit(int id, @NonNull Edit edit) {
            LauncherItem item = items.get(id);
            if (item == null) return Status.GONE;
            LauncherItem changed = edit.apply(item);
            if (sameButVersion(item, changed)) return Status.UNCHANGED;
            items.put(id, changed);
            return Status.DONE;
        }

        Status restore(@NonNull ItemCommand.Restore restore) {
            for (Map.Entry<Integer, Integer> e : restore.expect.entrySet()) {
                LauncherItem now = items.get(e.getKey());
                if (now == null || now.version != e.getValue()) return Status.MOVED_SINCE;
            }
            for (Integer id : restore.absent) if (items.containsKey(id)) return Status.MOVED_SINCE;
            for (Integer id : restore.drop) {
                LauncherItem now = items.get(id);
                if (now == null || now.kind != ItemKind.FOLDER) continue;
                // Something joined the folder since: dropping it would lose that.
                for (Integer member : ranked(Container.folder(id))) {
                    if (!restore.drop.contains(member) && restore.put(member) == null) {
                        return Status.MOVED_SINCE;
                    }
                }
            }
            Set<Container> settle = new LinkedHashSet<>();
            for (Integer id : restore.drop) {
                LauncherItem gone = items.remove(id);
                if (gone != null) settle.add(gone.container());
            }
            Set<Integer> putIds = new HashSet<>();
            for (LauncherItem item : restore.put) {
                LauncherItem now = items.get(item.id);
                if (now != null) settle.add(now.container());
                items.put(item.id, item);
                putIds.add(item.id);
                settle.add(item.container());
            }
            for (Container container : settle) renumber(container, putIds);
            return Status.DONE;
        }

        // ---- places ----

        /** Whether the dock's top level holds an app keyed {@code key} other than item {@code self}. */
        boolean onDockTopLevel(@Nullable String key, int self) {
            if (key == null) return false;
            for (LauncherItem pin : items.values()) {
                if (pin.id != self && pin.place instanceof Place.Dock && pin.kind == ItemKind.APP
                        && key.equals(pin.appKey())) return true;
            }
            return false;
        }

        /** The ids in ranked container {@code container}, in order. */
        @NonNull List<Integer> ranked(@NonNull Container container) {
            List<LauncherItem> in = new ArrayList<>();
            for (LauncherItem item : items.values()) if (item.container().equals(container)) in.add(item);
            Collections.sort(in, (a, b) -> Integer.compare(rank(a.place), rank(b.place)));
            List<Integer> ids = new ArrayList<>(in.size());
            for (LauncherItem item : in) ids.add(item.id);
            return ids;
        }

        /** Gives the items of {@code container} the ranks of their order in {@code ids}. */
        void order(@NonNull Container container, @NonNull List<Integer> ids) {
            for (int i = 0; i < ids.size(); i++) {
                LauncherItem item = items.get(ids.get(i));
                Place place = rankedPlace(container, i);
                if (!item.place.equals(place)) items.put(item.id, item.toBuilder().place(place).build());
            }
        }

        /**
         * Renumbers a ranked container after a restore: by rank, an item put back before one that
         * merely stands at the same rank.
         */
        void renumber(@NonNull Container container, @NonNull Set<Integer> putFirst) {
            if (container.type != Container.Type.DOCK && container.type != Container.Type.FOLDER) return;
            List<LauncherItem> in = new ArrayList<>();
            for (LauncherItem item : items.values()) if (item.container().equals(container)) in.add(item);
            Collections.sort(in, (a, b) -> {
                int byRank = Integer.compare(rank(a.place), rank(b.place));
                if (byRank != 0) return byRank;
                return Boolean.compare(!putFirst.contains(a.id), !putFirst.contains(b.id));
            });
            List<Integer> ids = new ArrayList<>(in.size());
            for (LauncherItem item : in) ids.add(item.id);
            order(container, ids);
        }

        /** Takes item {@code id} out of its container's order (it stays in the map); its container. */
        @NonNull Container detach(int id) {
            LauncherItem item = items.get(id);
            Container from = item.container();
            if (from.type == Container.Type.DOCK || from.type == Container.Type.FOLDER) {
                List<Integer> order = ranked(from);
                order.remove(Integer.valueOf(id));
                order(from, order);
            }
            return from;
        }

        /** Puts {@code item} at {@code to}: into a ranked container's order at its rank. */
        void attach(@NonNull LauncherItem item, @NonNull Place to) {
            Container into = to.container();
            if (into.type == Container.Type.DOCK || into.type == Container.Type.FOLDER) {
                List<Integer> order = ranked(into);
                order.remove(Integer.valueOf(item.id));
                order.add(Math.max(0, Math.min(rank(to), order.size())), item.id);
                items.put(item.id, item.toBuilder().place(rankedPlace(into, 0)).build());
                order(into, order);
            } else {
                items.put(item.id, item.toBuilder().place(to).build());
            }
        }

        /**
         * A Home or dock folder left with fewer than two members dissolves: the one left takes the
         * folder's place (unless the dock's top level holds that app already), none left and it goes.
         */
        void settle(int folderId) {
            LauncherItem folder = items.get(folderId);
            if (folder == null || folder.kind != ItemKind.FOLDER) return;
            if (!(folder.place instanceof Place.HomePage || folder.place instanceof Place.Dock)) return;
            List<Integer> members = ranked(Container.folder(folderId));
            if (!ItemRules.dissolves(members.size())) return;
            if (members.isEmpty()) {
                detach(folderId);
                items.remove(folderId);
                return;
            }
            LauncherItem last = items.get(members.get(0));
            if (folder.place instanceof Place.Dock) {
                List<Integer> order = ranked(Container.DOCK);
                int at = order.indexOf(folderId);
                items.remove(folderId);
                if (onDockTopLevel(last.appKey(), last.id)) {
                    items.remove(last.id);
                    order.remove(at);
                } else {
                    items.put(last.id, last.toBuilder().place(folder.place).build());
                    order.set(at, last.id);
                }
                order(Container.DOCK, order);
            } else {
                Place.HomePage cell = (Place.HomePage) folder.place;
                items.remove(folderId);
                items.put(last.id, last.toBuilder()
                    .place(new Place.HomePage(cell.pageId, cell.cellX, cell.cellY, 1, 1)).build());
            }
        }

        // ---- the result ----

        @NonNull Result finish(int madeId) {
            List<LauncherItem> after = new ArrayList<>(items.size());
            List<LauncherItem> put = new ArrayList<>();
            Set<Integer> drop = new HashSet<>();
            Map<Integer, Integer> expect = new HashMap<>();
            Set<Integer> absent = new HashSet<>();
            Set<Container> touched = new LinkedHashSet<>();
            for (LauncherItem item : items.values()) {
                LauncherItem was = before.get(item.id);
                if (was == null) {
                    LauncherItem made = item.toBuilder().version(item.version + 1).build();
                    after.add(made);
                    drop.add(made.id);
                    expect.put(made.id, made.version);
                    touched.add(made.container());
                } else if (sameButVersion(was, item)) {
                    after.add(was);
                } else {
                    LauncherItem changed = item.toBuilder().version(was.version + 1).build();
                    after.add(changed);
                    put.add(was);
                    expect.put(changed.id, changed.version);
                    touched.add(was.container());
                    touched.add(changed.container());
                }
            }
            for (LauncherItem was : before.items()) {
                if (items.containsKey(was.id)) continue;
                put.add(was);
                absent.add(was.id);
                touched.add(was.container());
            }
            if (put.isEmpty() && drop.isEmpty()) {
                return Result.refused(Status.UNCHANGED, before);
            }
            ItemSnapshot snapshot = ItemSnapshot.of(after, before.pageOrder());
            return new Result(Status.DONE, snapshot, touched,
                new ItemCommand.Restore(put, drop, expect, absent), madeId);
        }
    }

    static boolean sameButVersion(@NonNull LauncherItem a, @NonNull LauncherItem b) {
        return a.toBuilder().version(0).build().equals(b.toBuilder().version(0).build());
    }

    private static int rank(@NonNull Place place) {
        if (place instanceof Place.Dock) return ((Place.Dock) place).rank;
        if (place instanceof Place.Folder) return ((Place.Folder) place).rank;
        return 0;
    }

    @NonNull
    private static Place rankedPlace(@NonNull Container container, int rank) {
        return container.type == Container.Type.DOCK ? new Place.Dock(rank)
            : new Place.Folder(container.id, rank);
    }

    @NonNull
    private static Status status(@NonNull ItemRules.Verdict verdict) {
        switch (verdict) {
            case OK: return Status.DONE;
            case NO_ROOM: return Status.NO_ROOM;
            case FOLDER_FULL: return Status.FOLDER_FULL;
            case GONE: return Status.GONE;
            default: return Status.NOT_ALLOWED;
        }
    }
}
