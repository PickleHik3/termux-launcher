package com.termux.app.things;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.journal.EditJournal;

import java.util.List;

/**
 * One surface's things in edit mode (Home's widgets, the Dock, the wallpaper…). Registered with
 * edit mode ({@code EditModeController.registerProvider}); edit mode asks it, never the other way
 * round.
 *
 * <p>Touch ({@link TouchDispatch}): on a finger's first press edit mode's one touch owner asks
 * every provider for a {@link #handleAt handle} of a selected thing, then for the thing under the
 * finger ({@link #hitTest}); the smallest answer takes the gesture and its provider is sent the
 * gesture's parts (move, size). A provider answers only for things whose gestures it handles;
 * where no provider answers the touch falls through to the screen under edit mode (pages still
 * turn, windows still scroll), whose taps reach edit mode through its host as taps on empty space.
 *
 * <p>Coordinates are screen pixels ({@code MotionEvent.getRawX/Y}).
 */
public interface ThingProvider {

    /** A handle under a finger: whose, and the provider's own name for it. */
    final class Handle {
        @NonNull public final String thingId;
        @NonNull public final String handle;

        public Handle(@NonNull String thingId, @NonNull String handle) {
            this.thingId = thingId;
            this.handle = handle;
        }
    }

    /**
     * The smallest of this provider's things under ({@code x}, {@code y}) whose touch it handles, or
     * null. Asked on every first press while edit mode is open: arithmetic only.
     */
    @Nullable
    Thing hitTest(float x, float y);

    /** A handle of a thing in {@code selection} under the finger, or null. Asked before {@link #hitTest}. */
    @Nullable
    default Handle handleAt(float x, float y, @NonNull Selection selection) {
        return null;
    }

    /** Every thing this provider has now, on screen or not, for the list and the bar's path. */
    void things(@NonNull List<Thing> out);

    /** The thing {@code id}, or null when it is not this provider's (or is gone). */
    @Nullable
    default Thing find(@NonNull String id) {
        java.util.ArrayList<Thing> all = new java.util.ArrayList<>();
        things(all);
        for (Thing thing : all) if (thing.id.equals(id)) return thing;
        return null;
    }

    /**
     * The selection changed ({@code selection}, the newest last): the provider shows its ring,
     * handles and size chip on its own things in it, and takes them off the rest. While it is
     * {@link Selection#covered} nothing is drawn on it, and what the provider knows of it stays.
     */
    default void selectionChanged(@NonNull Selection selection) {
    }

    /** A move of {@code thing} begins with the finger at ({@code x}, {@code y}); false refuses it. */
    default boolean beginMove(@NonNull Thing thing, float x, float y) {
        return false;
    }

    default void move(float x, float y) {
    }

    /**
     * The finger lifted at ({@code x}, {@code y}) while a move was under way: called just before
     * {@link #endMove}, so a drop that depends on where the finger is (a bin) is decided where it
     * was let go, not where the last move left it.
     */
    default void releasedAt(float x, float y) {
    }

    /** The move ended: dropped where it stands, or put back when {@code canceled}. */
    default void endMove(boolean canceled) {
    }

    /**
     * A press on {@code thing}, neither selected nor held, travelled from ({@code downX},
     * {@code downY}) to ({@code x}, {@code y}): true when the provider reads it as a swipe of its own
     * (the Dock turning its pages) rather than a move; false lets it select and move the thing.
     */
    default boolean beginSwipe(@NonNull Thing thing, float downX, float downY, float x, float y) {
        return false;
    }

    default void swipe(float x, float y) {
    }

    /** The swipe ended: the finger let go, or the gesture was taken away ({@code canceled}). */
    default void endSwipe(boolean canceled) {
    }

    /**
     * Whether {@code thing} is carried only after a hold: a press on it that travels first moves
     * nothing (a swipe or a slip), and only hold then travel carries it, selected or not. False (the
     * default): a selected thing moves at once and travel on another selects and moves it.
     */
    default boolean carriesOnHold(@NonNull Thing thing) {
        return false;
    }

    /**
     * Whether {@code thing} is carried as soon as the finger travels, selected or not, and nothing
     * is selected for it (Edit Dock): a press alone lifts nothing, however long, and travel is never
     * the provider's swipe.
     */
    default boolean carriesOnTravel(@NonNull Thing thing) {
        return false;
    }

    /** The hold fired on {@code thing} with the finger still down: tick it. */
    default void held(@NonNull Thing thing) {
    }

    /**
     * A second finger came down on {@code thing} (pressed, held, or moving under {@link #beginMove},
     * whose change so far is kept and settles with the scale): true when the provider scales it;
     * false ends a press or hold there with nothing done, and leaves a move to go on.
     */
    default boolean beginScale(@NonNull Thing thing) {
        return false;
    }

    /** The fingers stand {@code factor} times as far apart as when the scale began. */
    default void scale(float factor) {
    }

    /** The scale ended: kept as it stands, or put back when {@code canceled} (with any move it took over). */
    default void endScale(boolean canceled) {
    }

    /** A drag of {@code handle} begins; false refuses it. */
    default boolean beginSize(@NonNull Handle handle, float x, float y) {
        return false;
    }

    default void size(float x, float y) {
    }

    default void endSize(boolean canceled) {
    }

    /**
     * Back while {@code this} provider's thing is selected, before anything else of edit mode's:
     * true when a mode its card opened took it (a choosing bar folds back to its card).
     */
    default boolean back() {
        return false;
    }

    /**
     * Where Back and the card's ‹ go from {@code thing}'s card: the id of the thing whose card it
     * opened from, one level up; null for edit mode's own Back (it leaves). Only for cards that
     * open from another card's door, such as Depth effects' from the Wallpaper card's row.
     */
    @Nullable
    default String backTo(@NonNull Thing thing) {
        return null;
    }

    /** The card for {@code thing}, or null for the one registered under its id or kind. */
    @Nullable
    default ThingCard card(@NonNull Thing thing) {
        return null;
    }

    /**
     * Edit mode opened ({@code journal}: report each change there as a step) or closed (null: end
     * the visit's state, keep the changes).
     */
    default void attach(@Nullable EditJournal journal) {
    }

    /**
     * Edit mode is closing, before {@link #attach}{@code (null)}: {@code done} when the person
     * pressed Done, false for Back or any other way out (a pending wallpaper is put back then).
     */
    default void leaving(boolean done) {
    }

    /**
     * Edit mode is being carried over a rebuild of the window ({@code EditModeController.carry}): a
     * provider whose steps live in memory keeps them aside for the provider the rebuilt window
     * attaches, which takes them back when the restored journal still {@code awaits} its domain.
     */
    default void park() {
    }

    /**
     * Whether one of this provider's things holds an own look value (a widget's Opacity)
     * that picking a Look everywhere would put back: the pick asks first, naming them.
     */
    default boolean holdsOwnLook() {
        return false;
    }

    /**
     * A Look was picked everywhere: the own look values {@link #holdsOwnLook} named go back to
     * following it, as one step of the visit's history.
     */
    default void lookPicked() {
    }

    /**
     * While edit mode is open, {@code changed} is to be run when this provider's things changed on
     * their own (one went away, one moved): edit mode reads the path, the selection and the bar
     * again. Null when edit mode closes.
     */
    default void listen(@Nullable Runnable changed) {
    }
}
