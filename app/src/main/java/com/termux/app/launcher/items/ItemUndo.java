package com.termux.app.launcher.items;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The one Undo (spec section 3.3): it holds the last move's way back and raises the notice that
 * offers it. One step: a new offer replaces the one held, and the older notice's Undo then does
 * nothing. An Undo that finds its items changed since says so ("it has moved since") and changes
 * nothing.
 *
 * <p>{@link ItemWriter#commit} offers every command's inverse here; a move that crosses into a
 * store the writer does not hold yet (Home's, until step 3b) offers its own two-sided Undo here
 * too, so every surface's Undo is this one.
 */
public final class ItemUndo {

    /** How long the notice offers the Undo, in ms (today's Home hold). */
    public static final long HOLD_MS = 5_000L;

    /** One way back. */
    public interface Undo {
        /** Puts it back; false when it could not (something moved since), and nothing changed. */
        boolean undo();
    }

    /**
     * One store's side of undoing a move into another store (an app pin moved to Home): it puts
     * its item back first, so the other side lets its copy go only once it is back.
     */
    public interface PutBack {
        /**
         * Puts the item back; what takes it off again (when the other side then fails to let its
         * copy go, so the item is never in both nor in neither), or null when this side refused
         * and nothing changed.
         */
        @Nullable Runnable putBack();
    }

    /** The notices the Undo speaks through. */
    public interface Notices {
        /**
         * Raises a notice saying {@code label} with an Undo that runs {@code onUndo};
         * {@code removal} gives it the remove glyph.
         */
        void undoable(@NonNull String label, boolean removal, @NonNull Runnable onUndo);

        /** Says the Undo could not put it back. */
        void refused();
    }

    private static final ItemUndo SHARED = new ItemUndo();

    /** The app's one Undo, shared by every surface. */
    @NonNull
    public static ItemUndo shared() {
        return SHARED;
    }

    @Nullable private Undo held;
    private int offers;

    /** Holds {@code undo} in place of the one held, and raises its notice through {@code notices}. */
    public void offer(@NonNull Notices notices, @NonNull String label, boolean removal,
                      @NonNull Undo undo) {
        held = undo;
        int offer = ++offers;
        notices.undoable(label, removal, () -> run(notices, offer));
    }

    /** Whether an Undo is held (the notice for it may have gone). */
    public boolean holding() {
        return held != null;
    }

    /** Drops the held Undo: its notice's button does nothing after this. */
    public void forget() {
        held = null;
    }

    private void run(@NonNull Notices notices, int offer) {
        Undo undo = held;
        if (undo == null || offer != offers) return;
        held = null;
        if (!undo.undo()) notices.refused();
    }
}
