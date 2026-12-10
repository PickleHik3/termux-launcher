package com.termux.app.tiling.desktop;

import android.content.res.Resources;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.termux.R;

/**
 * A move a window gesture makes, offered to a screen reader or Switch Access as an action of its
 * own (grill 12-02: every gesture can also be done without one). The desktop offers a move only
 * where it would change something ({@link TilingDesktop#windowMoves}) and runs it through the call
 * the gesture ends in ({@link TilingDesktop#runWindowMove}); the view speaks {@link #done} after.
 */
public final class WindowMove {

    /** What the move does. A Float's moves and sizes step its box; a tile's go through the bays. */
    public enum Kind {
        /** A tile: one slot along the tile order, as a mark dragged onto its neighbour. A Float: its box steps that way. */
        MOVE_LEFT, MOVE_RIGHT,
        /** A Float's box steps up or down. */
        MOVE_UP, MOVE_DOWN,
        /** A tile trades places with its neighbour that way, each keeping the other's size. */
        SWAP_LEFT, SWAP_RIGHT, SWAP_UP, SWAP_DOWN,
        /** A step of the edge a gap handle drags, or of a Float's corner. */
        WIDER, NARROWER, TALLER, SHORTER,
        /** The window floats above the tiles, or goes back among them. */
        FLOAT, TILE,
        /** The window goes to Workspace {@link #workspace}. */
        TO_WORKSPACE
    }

    @NonNull public final Kind kind;
    /** The Workspace {@link Kind#TO_WORKSPACE} goes to; 0 for the others. */
    public final int workspace;
    /** The number that Workspace is shown with (the Display place takes none); 0 for the others. */
    private final int mShown;

    private WindowMove(@NonNull Kind kind, int workspace) {
        this(kind, workspace, workspace);
    }

    private WindowMove(@NonNull Kind kind, int workspace, int shown) {
        this.kind = kind;
        this.workspace = workspace;
        mShown = shown;
    }

    @NonNull
    public static WindowMove of(@NonNull Kind kind) {
        return new WindowMove(kind, 0);
    }

    @NonNull
    public static WindowMove toWorkspace(int number) {
        return new WindowMove(Kind.TO_WORKSPACE, number);
    }

    /** To Workspace {@code number}, named by the number it is shown with, {@code shown}. */
    @NonNull
    public static WindowMove toWorkspace(int number, int shown) {
        return new WindowMove(Kind.TO_WORKSPACE, number, shown);
    }

    /** The action's name in the screen reader's menu: "Move left", "Make wider", "Move to Workspace 2". */
    @NonNull
    public String label(@NonNull Resources res) {
        return kind == Kind.TO_WORKSPACE ? res.getString(R.string.window_move_to_workspace, mShown)
            : res.getString(labelOf(kind));
    }

    /** What is said once it is done: "Moved left", "Wider", "Moved to Workspace 2". */
    @NonNull
    public String done(@NonNull Resources res) {
        return kind == Kind.TO_WORKSPACE ? res.getString(R.string.window_moved_to_workspace, mShown)
            : res.getString(doneOf(kind));
    }

    @StringRes
    private static int labelOf(@NonNull Kind kind) {
        switch (kind) {
            case MOVE_LEFT: return R.string.window_move_left;
            case MOVE_RIGHT: return R.string.window_move_right;
            case MOVE_UP: return R.string.window_move_up;
            case MOVE_DOWN: return R.string.window_move_down;
            case SWAP_LEFT: return R.string.window_swap_left;
            case SWAP_RIGHT: return R.string.window_swap_right;
            case SWAP_UP: return R.string.window_swap_up;
            case SWAP_DOWN: return R.string.window_swap_down;
            case WIDER: return R.string.window_make_wider;
            case NARROWER: return R.string.window_make_narrower;
            case TALLER: return R.string.window_make_taller;
            case SHORTER: return R.string.window_make_shorter;
            case FLOAT: return R.string.window_float;
            case TILE:
            default: return R.string.window_tile;
        }
    }

    @StringRes
    private static int doneOf(@NonNull Kind kind) {
        switch (kind) {
            case MOVE_LEFT: return R.string.window_moved_left;
            case MOVE_RIGHT: return R.string.window_moved_right;
            case MOVE_UP: return R.string.window_moved_up;
            case MOVE_DOWN: return R.string.window_moved_down;
            case SWAP_LEFT: return R.string.window_swapped_left;
            case SWAP_RIGHT: return R.string.window_swapped_right;
            case SWAP_UP: return R.string.window_swapped_up;
            case SWAP_DOWN: return R.string.window_swapped_down;
            case WIDER: return R.string.window_wider;
            case NARROWER: return R.string.window_narrower;
            case TALLER: return R.string.window_taller;
            case SHORTER: return R.string.window_shorter;
            case FLOAT: return R.string.window_floating;
            case TILE:
            default: return R.string.window_tiled;
        }
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof WindowMove)) return false;
        WindowMove other = (WindowMove) o;
        return kind == other.kind && workspace == other.workspace;
    }

    @Override
    public int hashCode() {
        return kind.hashCode() * 31 + workspace;
    }

    @NonNull
    @Override
    public String toString() {
        return kind == Kind.TO_WORKSPACE ? kind + "(" + workspace + ")" : kind.toString();
    }
}
