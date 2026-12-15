package com.termux.app.overview;

import android.view.KeyEvent;

import androidx.annotation.NonNull;

/**
 * What a key does while the Trmx Overview is up, as pure decisions: {@link #decide} turns a key
 * into an {@link Action}, {@link #step} moves the selection over the cards' grid. The view applies
 * the answer; the on-screen keyboard and a hardware keyboard share both.
 */
public final class OverviewKeys {

    /** What Overview does with a key. */
    public enum Action {
        /** Esc: Overview closes, back to where it was opened from. */
        CLOSE,
        /** Enter: the selected card opens. */
        OPEN,
        LEFT, RIGHT, UP, DOWN,
        /** Tab: the next card, after the last the first. */
        NEXT,
        /** Shift+Tab: the previous card, before the first the last. */
        PREVIOUS,
        /** A key Overview has no use for, spent so it never types into what is behind it. */
        SWALLOW,
        /** Not Overview's: Back, a modifier on its own, a chord for the key bindings, a system key. */
        PASS
    }

    private OverviewKeys() {}

    /**
     * What {@code keyCode} does. A chord held with Ctrl, Alt or Meta is the key bindings' (the
     * leader's Tab closes Overview as it opened it), so it passes.
     */
    @NonNull
    public static Action decide(int keyCode, boolean shift, boolean ctrl, boolean alt, boolean meta) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_HOME:
            case KeyEvent.KEYCODE_APP_SWITCH:
            case KeyEvent.KEYCODE_POWER:
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
            case KeyEvent.KEYCODE_VOLUME_MUTE:
            case KeyEvent.KEYCODE_SHIFT_LEFT:
            case KeyEvent.KEYCODE_SHIFT_RIGHT:
            case KeyEvent.KEYCODE_CTRL_LEFT:
            case KeyEvent.KEYCODE_CTRL_RIGHT:
            case KeyEvent.KEYCODE_ALT_LEFT:
            case KeyEvent.KEYCODE_ALT_RIGHT:
            case KeyEvent.KEYCODE_META_LEFT:
            case KeyEvent.KEYCODE_META_RIGHT:
            case KeyEvent.KEYCODE_CAPS_LOCK:
            case KeyEvent.KEYCODE_NUM_LOCK:
            case KeyEvent.KEYCODE_FUNCTION:
                return Action.PASS;
            default:
                break;
        }
        if (ctrl || alt || meta) return Action.PASS;
        switch (keyCode) {
            case KeyEvent.KEYCODE_ESCAPE: return Action.CLOSE;
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_DPAD_CENTER: return Action.OPEN;
            case KeyEvent.KEYCODE_DPAD_LEFT: return Action.LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return Action.RIGHT;
            case KeyEvent.KEYCODE_DPAD_UP: return Action.UP;
            case KeyEvent.KEYCODE_DPAD_DOWN: return Action.DOWN;
            case KeyEvent.KEYCODE_TAB: return shift ? Action.PREVIOUS : Action.NEXT;
            default: return Action.SWALLOW;
        }
    }

    /**
     * Moves the selection from ({@code row}, {@code col}) over rows holding {@code sizes[r]} cards
     * each, writing the new place to {@code out} ({@code out[0]} row, {@code out[1]} column).
     * Left and right stop at a row's ends; up and down go to the next row that has cards, the
     * column kept as far as it reaches; next and previous walk every card in order and wrap.
     * Other actions leave it where it is. False when no row has a card.
     */
    public static boolean step(@NonNull int[] sizes, int row, int col, @NonNull Action action,
                               @NonNull int[] out) {
        int total = 0;
        for (int size : sizes) total += Math.max(0, size);
        if (total == 0) return false;
        out[0] = row;
        out[1] = col;
        switch (action) {
            case LEFT: out[1] = Math.max(0, col - 1); break;
            case RIGHT: out[1] = Math.min(sizes[row] - 1, col + 1); break;
            case UP: case DOWN: {
                int dir = action == Action.UP ? -1 : 1;
                for (int r = row + dir; r >= 0 && r < sizes.length; r += dir) {
                    if (sizes[r] <= 0) continue;
                    out[0] = r;
                    out[1] = Math.min(col, sizes[r] - 1);
                    break;
                }
                break;
            }
            case NEXT: case PREVIOUS: {
                int flat = 0;
                for (int r = 0; r < row; r++) flat += Math.max(0, sizes[r]);
                flat += col;
                flat = Math.floorMod(flat + (action == Action.NEXT ? 1 : -1), total);
                for (int r = 0; r < sizes.length; r++) {
                    int size = Math.max(0, sizes[r]);
                    if (flat < size) {
                        out[0] = r;
                        out[1] = flat;
                        break;
                    }
                    flat -= size;
                }
                break;
            }
            default: break;
        }
        return true;
    }
}
