package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One numbered Workspace: its tile groups in order, the Floats above them, its layout and its
 * name. The stack renumbers it as Workspaces above it come and go; its name stays with it.
 */
public final class TilingWorkspace {

    final List<TileGroup> groups = new ArrayList<>();
    final List<TilingPane> floats = new ArrayList<>();
    @NonNull WorkspaceLayout layout = WorkspaceLayout.AUTO;
    @Nullable String layoutState;
    /** Whether new windows tile where the user is (ADR 0050); off, each opens a window of its own. */
    boolean autoTile = true;
    /** Whether its panes always fit (ADR 0069); off, a window's outermost edge pushes panes aside. */
    boolean fitPanes = true;
    @Nullable String name;
    /** The saved Workspace it was saved as or loaded from (#431), by its id; null for none. */
    @Nullable String savedId;
    @Nullable TilingPane focused;
    int number;
    /**
     * Whether this is the Display place (ADR 0055): a stop of its own that stands among the
     * Workspaces, moves like one and is named Display, never numbered. The stack keeps it while it
     * is empty and opens no pane into it.
     */
    boolean display;
    /** Who it is across renumbering and copies of the stack; never 0. See {@link #uid()}. */
    long uid = nextUid();

    private static final java.util.concurrent.atomic.AtomicLong sNextUid = new java.util.concurrent.atomic.AtomicLong(1);

    static long nextUid() {
        return sNextUid.getAndIncrement();
    }

    /** A uid read back from a saved form is never handed out again. */
    static void noteUid(long seen) {
        long next;
        while (seen >= (next = sNextUid.get()) && !sNextUid.compareAndSet(next, seen + 1)) {
            // another thread moved it: look again
        }
    }

    /**
     * Who this Workspace is: unlike its number it does not change as Workspaces above it come, go
     * or move, nor with the panes it holds; it survives a copy of the stack ({@link
     * TilingStack#toJson}) and a restart. A Workspace loaded from a saved one is a new one.
     */
    public long uid() {
        return uid;
    }

    /** Its number, from 1, counted down from the top of the stack. */
    public int number() {
        return number;
    }

    /** The id of the saved Workspace it was saved as or loaded from (#431), or null. */
    @Nullable
    public String savedId() {
        return savedId;
    }

    /** The name it was given, or null to show its number alone. */
    @Nullable
    public String name() {
        return name;
    }

    @NonNull
    public WorkspaceLayout layout() {
        return layout;
    }

    /**
     * What the layout policy keeps for this Workspace (column widths, split ratios), saved and
     * restored as it is; the stack never reads it.
     */
    @Nullable
    public String layoutState() {
        return layoutState;
    }

    /** Whether its Auto tile is on (the default): new windows split the focused one (ADR 0050). */
    public boolean autoTile() {
        return autoTile;
    }

    /** Whether its Fit panes is on (the default): resizing trades space and no pane leaves its window (ADR 0069). */
    public boolean fitPanes() {
        return fitPanes;
    }

    /** The pane it last had focused, tile or Float; null when it has none. */
    @Nullable
    public TilingPane focusedPane() {
        return focused;
    }

    /** Whether this is the Display place rather than a Workspace. */
    public boolean isDisplayPlace() {
        return display;
    }

    public boolean isEmpty() {
        return groups.isEmpty() && floats.isEmpty();
    }

    @NonNull
    public List<TileGroup> groups() {
        return Collections.unmodifiableList(groups);
    }

    @NonNull
    public List<TilingPane> floats() {
        return Collections.unmodifiableList(floats);
    }

    /** Its tiled panes in order, group by group. */
    @NonNull
    public List<TilingPane> tiledPanes() {
        List<TilingPane> all = new ArrayList<>();
        for (TileGroup group : groups) all.addAll(group.panes);
        return all;
    }

    /** Every pane it owns: the tiles in order, then the Floats. */
    @NonNull
    public List<TilingPane> panes() {
        List<TilingPane> all = tiledPanes();
        all.addAll(floats);
        return all;
    }

    /**
     * The pane whose icon stands for it: the biggest, and among equals the one open longest.
     * Null for an empty Workspace.
     */
    @Nullable
    public TilingPane mainPane() {
        TilingPane main = null;
        for (TilingPane pane : panes()) {
            if (main == null || pane.area > main.area
                || (pane.area == main.area && pane.id() < main.id())) {
                main = pane;
            }
        }
        return main;
    }
}
