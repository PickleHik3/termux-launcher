package com.termux.app.launcher.items;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a surface asks {@link ItemWriter} to do, by item id (spec section 3.1). Every command is
 * checked against {@link ItemRules} and the snapshot first; applying one gives back its inverse, a
 * {@link Restore} (spec section 3.2).
 */
public abstract class ItemCommand {

    private ItemCommand() {}

    /**
     * A new item at {@code item.place} (the item's id is ignored: it takes a fresh one). A folder
     * comes with its {@code members} in order (their ids and places are ignored too).
     */
    public static final class Add extends ItemCommand {
        @NonNull public final LauncherItem item;
        @NonNull public final List<LauncherItem> members;

        public Add(@NonNull LauncherItem item) {
            this(item, Collections.<LauncherItem>emptyList());
        }

        public Add(@NonNull LauncherItem item, @NonNull List<LauncherItem> members) {
            this.item = item;
            this.members = Collections.unmodifiableList(new ArrayList<>(members));
        }
    }

    /**
     * Item {@code id} to {@code to}. On the dock and in a folder the rank is where it goes in the
     * order once it has left its own place, the rest moving up (a rank past the end is the end);
     * on a Home page the cells must be free.
     */
    public static final class Move extends ItemCommand {
        public final int id;
        @NonNull public final Place to;

        public Move(int id, @NonNull Place to) {
            this.id = id;
            this.to = to;
        }
    }

    /** Several moves, applied in order, as one write and one Undo. */
    public static final class MoveAll extends ItemCommand {
        @NonNull public final List<Move> moves;

        public MoveAll(@NonNull List<Move> moves) {
            this.moves = Collections.unmodifiableList(new ArrayList<>(moves));
        }
    }

    /**
     * App {@code id} dropped on item {@code targetId}: onto an app, the two make a folder named
     * {@code title} in the target's place, the target first; onto a folder, the app joins at the end.
     */
    public static final class Merge extends ItemCommand {
        public final int id;
        public final int targetId;
        @NonNull public final String title;
        /**
         * An app not placed yet (carried in from Home or the drawer) that is dropped instead of
         * item {@code id}: added and merged as one command, one Undo. Null for a placed item.
         */
        @Nullable public final LauncherItem incoming;

        public Merge(int id, int targetId, @NonNull String title) {
            this(id, targetId, title, null);
        }

        private Merge(int id, int targetId, @NonNull String title, @Nullable LauncherItem incoming) {
            this.id = id;
            this.targetId = targetId;
            this.title = title;
            this.incoming = incoming;
        }

        /** {@code app}, not placed yet, dropped on item {@code targetId}. */
        @NonNull
        public static Merge incoming(@NonNull LauncherItem app, int targetId, @NonNull String title) {
            return new Merge(0, targetId, title, app);
        }
    }

    /**
     * Several commands applied in order as one write and one Undo (a stack let go on the dock, a
     * stack merged onto an icon). Any refused part refuses the whole and nothing changes; a part
     * that changes nothing is skipped. A part's ids are those it finds: a later part cannot name
     * an item an earlier part made. Holds no {@code Batch} or {@code Restore}.
     */
    public static final class Batch extends ItemCommand {
        @NonNull public final List<ItemCommand> commands;

        public Batch(@NonNull List<? extends ItemCommand> commands) {
            this.commands = Collections.unmodifiableList(new ArrayList<>(commands));
        }
    }

    /** Item {@code id} goes, a folder with its members. */
    public static final class Remove extends ItemCommand {
        public final int id;

        public Remove(int id) {
            this.id = id;
        }
    }

    /** A folder's new name. */
    public static final class Rename extends ItemCommand {
        public final int id;
        @NonNull public final String title;

        public Rename(int id, @NonNull String title) {
            this.id = id;
            this.title = title;
        }
    }

    /** An item's new per-item look. */
    public static final class Restyle extends ItemCommand {
        public final int id;
        @NonNull public final LauncherItem.Look look;

        public Restyle(int id, @NonNull LauncherItem.Look look) {
            this.id = id;
            this.look = look;
        }
    }

    /**
     * The inverse of a command: {@code put} back as they were (place and fields), {@code drop}
     * the items the command made. It applies only while every item it names is as the command
     * left it: {@code expect} holds the version each item the command left had, {@code absent}
     * the ids the command took away. Otherwise it is refused with
     * {@link ItemWriter.Status#MOVED_SINCE} and nothing changes.
     */
    public static final class Restore extends ItemCommand {
        @NonNull public final List<LauncherItem> put;
        @NonNull public final Set<Integer> drop;
        @NonNull public final Map<Integer, Integer> expect;
        @NonNull public final Set<Integer> absent;

        public Restore(@NonNull List<LauncherItem> put, @NonNull Set<Integer> drop,
                       @NonNull Map<Integer, Integer> expect, @NonNull Set<Integer> absent) {
            this.put = Collections.unmodifiableList(new ArrayList<>(put));
            this.drop = Collections.unmodifiableSet(new HashSet<>(drop));
            this.expect = Collections.unmodifiableMap(new HashMap<>(expect));
            this.absent = Collections.unmodifiableSet(new HashSet<>(absent));
        }

        /** The item this puts back under {@code id}, or null. */
        @Nullable
        public LauncherItem put(int id) {
            for (LauncherItem item : put) if (item.id == id) return item;
            return null;
        }
    }
}
