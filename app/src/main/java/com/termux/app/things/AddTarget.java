package com.termux.app.things;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A provider that can take what the user picks in the Add sheet: Home widgets, the Dock, the pages
 * view. The sheet asks {@link #canPlace} to choose what it shows (in replace mode only entries that
 * fit the replaced thing's place, size and row), and {@link #place} when the user picks one. A
 * placement applies at once and goes into the one Undo journal as one step.
 */
public interface AddTarget {

    /**
     * Arrange's shelf: every kind this target offers, the kinds that stand once and stand already
     * included ({@link #stands}); null where the host's own list is the shelf's.
     */
    @Nullable
    default java.util.List<AddItem> shelfItems(@NonNull android.content.Context context) {
        return null;
    }

    /**
     * Whether the table is a sub-page now (Replace, Tap, Swipe up): a tapped tile is this target's
     * to take ({@link #tablePick}) and places nothing, and only the tiles {@link #tableOffers}
     * lets through are shown.
     */
    default boolean tablePicks() {
        return false;
    }

    default boolean tableOffers(@NonNull AddItem item) {
        return false;
    }

    default void tablePick(@NonNull AddItem item) {
    }

    /** The table placed {@code thingId} with a tap: it flashes once where it landed and is not selected. */
    default void tablePlaced(@NonNull String thingId) {
    }

    /**
     * {@code item} as it stands once placed, {@code widthPx} wide or as near as it may be (0: as wide as it is added), for the
     * shelf to show in place of a glyph tile; null for one that has a glyph tile (a button, a key).
     */
    @Nullable
    default android.graphics.Picture picture(@NonNull AddItem item, int widthPx) {
        return null;
    }

    /**
     * What {@link #picture} stands on where it will go, cut at {@code radiusPx}: the shelf puts it under a
     * tile {@code leftPx} in from its own left edge. Null where there is no such ground to show.
     */
    @Nullable
    default android.graphics.drawable.Drawable pictureGround(float radiusPx,
                                                             @NonNull java.util.function.IntSupplier leftPx) {
        return null;
    }

    /** The ink {@link #picture} is drawn in, so the shelf stands it on a ground that shows it. */
    default int pictureInk() {
        return 0xFFFFFFFF;
    }

    /** The keys of the entries offered first, before any section is chosen; empty for none. */
    @NonNull
    default java.util.List<String> suggested() {
        return java.util.Collections.emptyList();
    }

    /**
     * Why {@code item} cannot work on this phone now, in the words a tap on its greyed tile shows;
     * null when it can. The GPU reading, where only Shizuku or root could read it and neither is up.
     */
    @androidx.annotation.Nullable
    default String unavailable(@NonNull android.content.Context context, @NonNull AddItem item) {
        return null;
    }

    /** Whether {@code item} stands here already and may not go in again: the shelf greys it. */
    default boolean stands(@NonNull AddItem item) {
        return false;
    }

    /** A tap on an entry that {@link #stands}: shows where. */
    default void showStanding(@NonNull AddItem item) {
    }

    /**
     * The size a new {@code item} takes and its range, into {@code out}: columns, rows (the tile's
     * drawing), most columns, most rows, fewest columns, fewest rows (the range's start). False
     * where this target has no sizes for it.
     */
    default boolean sizes(@NonNull AddItem item, @NonNull int[] out) {
        return false;
    }

    /**
     * Whether {@code item} can go in, beside the selection or, when {@code replacing} names one of
     * this target's things, in that thing's place keeping its size and row.
     */
    boolean canPlace(@NonNull AddItem item, @Nullable String replacing);

    /**
     * Places {@code item}; with {@code replacing}, swaps it in for that thing. Returns the new
     * thing's id, which edit mode selects, or null when it could not be placed (the target shows
     * the reason where the user looked).
     */
    @Nullable
    String place(@NonNull AddItem item, @Nullable String replacing);

    /**
     * A held entry carried out of the Add sheet is over ({@code rawX}, {@code rawY}) on screen:
     * whether it would land here, showing where while it would. The sheet asks the targets in
     * front first and those {@link #behind()} last; the first that says yes has the carry, and
     * the one that had it before is told {@link #carryLeft}.
     */
    default boolean carryOver(@NonNull AddItem item, float rawX, float rawY) {
        return false;
    }

    /**
     * Whether the sheet picks what {@link #dropAt} placed. A target that shows what it placed its
     * own way (the Dock flashes it, as a tap places it) answers false.
     */
    default boolean picksDropped() {
        return true;
    }

    /**
     * Let go at ({@code rawX}, {@code rawY}), where {@link #carryOver} last said yes: the new
     * thing's id (one Undo step, as a {@link #place}), or null when nothing went in.
     */
    @Nullable
    default String dropAt(@NonNull AddItem item, float rawX, float rawY) {
        return null;
    }

    /** {@code item} was picked up from the sheet, wherever the finger is: show where it can go. */
    default void carryBegan(@NonNull AddItem item) {
    }

    /** The carry {@link #carryBegan} told of is over, dropped here or not. */
    default void carryEnded(@NonNull AddItem item) {
    }

    /** The carry moved off this target, or ended without a drop here: let go of what it showed. */
    default void carryLeft(@NonNull AddItem item) {
    }

    /** The Add sheet closed without opening again: what this target aimed the sheet at is let go. */
    default void sheetClosed() {
    }

    /**
     * Asked right after {@link #place} returned null: whether the pick went on to something of this
     * target's own (a form that finishes it), so the sheet steps aside instead of covering it. The
     * target keeps what the sheet was aimed at for that form ({@link #sheetClosed} still follows).
     */
    default boolean handedOn() {
        return false;
    }

    /** Whether this target fills the page behind the others (Home): asked last for a carry. */
    default boolean behind() {
        return false;
    }
}
