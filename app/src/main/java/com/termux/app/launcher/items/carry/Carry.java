package com.termux.app.launcher.items.carry;

import androidx.annotation.NonNull;

/**
 * The one carry (project-docs/active/one-item-model-2026-12-02.md section 5): what a finger on an
 * item is doing, from the press to the drop or the fly back, and what the surface must do about
 * each event. Pure: it holds the state and the fingers' ids and decides; the surface that feeds
 * it (the deck, Home's pane, a folder popup) measures, draws and writes.
 *
 * <pre>
 * IDLE --down on item--> PRESSED --long press--> HELD (menu up, finger down)
 * PRESSED --past slop, edit mode--> LIFTED          HELD --past lift distance--> LIFTED
 * HELD --up--> IDLE (menu stays)                    PRESSED --up--> IDLE (a tap)
 * LIFTED --first frame--> CARRYING
 * CARRYING --edge rest / second-finger swipe--> TURN (and on carrying)
 * CARRYING --merge rest on a mergeable item--> MERGE_ARMED --move off--> CARRYING
 * CARRYING --second-finger tap on an item / a picked item's place--> PICK / UNPICK
 * CARRYING --up over a target that takes it--> DROPPING --written--> IDLE
 * CARRYING --up away from every target, one dock pin--> DROPPING (unpinned with Undo) --> IDLE
 * CARRYING --up nowhere / refused / cancel--> FLYING_BACK --landed--> IDLE
 * </pre>
 *
 * The numbers each step reads keep their one owner (lift distance {@code HomeIconLift}, tap or
 * swipe {@code DragPageSwipe}, edge rest {@code DockDropPolicy.EDGE_HOLD_MS}, merge rest
 * {@code DockReorderPolicy.FOLDER_REST_MS}): the surface asks them and passes the answer in.
 * A second finger counts wherever it lands; once the carrying finger lifts, the rest of the
 * stream does nothing ({@link #swallowing}) until the last finger is up. Nothing here allocates.
 */
public final class Carry {

    public enum State { IDLE, PRESSED, HELD, LIFTED, CARRYING, MERGE_ARMED, DROPPING, FLYING_BACK }

    /** What the surface does now. */
    public enum Effect {
        /** Nothing. */
        NONE,
        /** A plain tap on the item: it opens. */
        TAP,
        /** The long press: the item's menu comes up, the finger stays the item's. */
        OPEN_MENU,
        /** The item leaves its place (hidden there) and rides the finger; any menu closes. */
        LIFT,
        /** The carried picture follows the finger; the target under it is found again. */
        HOVER,
        /** The page under the carry turns. */
        TURN,
        /** A merge is armed on the item under the carry. */
        ARM_MERGE,
        /** The armed merge is let go. */
        DISARM_MERGE,
        /** The item under a second finger's tap joins the carry. */
        PICK,
        /** The picked item whose place a second finger tapped goes back there. */
        UNPICK,
        /** Let go over a target that takes it: the target writes the drop. */
        DROP,
        /** One dock pin let go away from every target: it comes off the dock, with an Undo. */
        UNPIN,
        /** Nothing takes it: every carried picture flies back to its place, nothing written. */
        FLY_BACK
    }

    /** Where the carrying finger let go, as the surface's targets answer it. */
    public enum Release {
        /** Over a target that takes the payload. */
        TAKEN,
        /** Over a target that refuses it. */
        REFUSED,
        /** Away from every target. */
        NOWHERE
    }

    private State state = State.IDLE;
    private boolean editMode;
    private boolean dockPin;
    private boolean swallow;
    private int carrier = -1;
    private int second = -1;

    @NonNull public State state() { return state; }

    /** Whether the item is off its place and rides the finger (or is on its way down or back). */
    public boolean lifted() {
        return state == State.LIFTED || state == State.CARRYING || state == State.MERGE_ARMED;
    }

    /** The long press is up and the finger still down: a move past the lift distance lifts. */
    public boolean held() { return state == State.HELD; }

    /** The carrying finger lifted before the others: the rest of the stream does nothing. */
    public boolean swallowing() { return swallow; }

    /** The finger that carries, or -1. */
    public int carrier() { return carrier; }

    /** The second finger (a page turn or a pick), or -1. */
    public int secondFinger() { return second; }

    /**
     * A first finger went down. On an item it is pressed; {@code editMode} lets a plain drag lift
     * it, and {@code dockPin} marks a single dock pin (let go nowhere, it is unpinned). A carry
     * still live (its stream was lost) flies back first.
     */
    @NonNull
    public Effect down(int pointerId, boolean onItem, boolean editMode, boolean dockPin) {
        Effect was = lifted() ? Effect.FLY_BACK : Effect.NONE;
        swallow = false;
        second = -1;
        carrier = pointerId;
        this.editMode = editMode;
        this.dockPin = dockPin;
        state = onItem ? State.PRESSED : State.IDLE;
        return was;
    }

    /** The press lasted a long press. */
    @NonNull
    public Effect longPress() {
        if (state != State.PRESSED) return Effect.NONE;
        state = State.HELD;
        return Effect.OPEN_MENU;
    }

    /**
     * The carrying finger moved: {@code pastSlop} past the touch slop, {@code pastLift} past the
     * lift distance, both from where it went down.
     */
    @NonNull
    public Effect move(boolean pastSlop, boolean pastLift) {
        switch (state) {
            case PRESSED:
                if (!pastSlop) return Effect.NONE;
                if (editMode) {
                    state = State.LIFTED;
                    return Effect.LIFT;
                }
                // A plain drag off an item outside edit mode is someone else's gesture.
                state = State.IDLE;
                return Effect.NONE;
            case HELD:
                if (!pastLift) return Effect.NONE;
                state = State.LIFTED;
                return Effect.LIFT;
            case LIFTED:
                state = State.CARRYING;
                return Effect.HOVER;
            case CARRYING:
            case MERGE_ARMED:
                return Effect.HOVER;
            default:
                return Effect.NONE;
        }
    }

    /** The lift could not be made (no window, the item went): the press ends where it is. */
    public void liftFailed() {
        if (state == State.LIFTED) state = State.IDLE;
    }

    /** The carry rested at a side edge long enough: the page turns. */
    @NonNull
    public Effect edgeRested() {
        return carrying() ? Effect.TURN : Effect.NONE;
    }

    /** The carry rested on an item long enough; {@code mergeable} when it can take the payload. */
    @NonNull
    public Effect mergeRested(boolean mergeable) {
        if (state != State.CARRYING || !mergeable) return Effect.NONE;
        state = State.MERGE_ARMED;
        return Effect.ARM_MERGE;
    }

    /** The carry moved off the item a merge was armed on. */
    @NonNull
    public Effect leftMerge() {
        if (state != State.MERGE_ARMED) return Effect.NONE;
        state = State.CARRYING;
        return Effect.DISARM_MERGE;
    }

    /** Another finger went down, anywhere on the launcher's window. */
    @NonNull
    public Effect pointerDown(int pointerId) {
        if (pointerId == carrier || second >= 0) return Effect.NONE;
        if (!carrying()) return Effect.NONE;
        second = pointerId;
        return Effect.NONE;
    }

    /**
     * A finger other than the first one lifted. For the second finger: {@code tap} when it barely
     * moved ({@code DragPageSwipe.isTap}), {@code onPicked} when it tapped a picked item's empty
     * place, {@code onItem} when it tapped an item that can join, {@code swiped} when its swipe
     * turns the page.
     */
    @NonNull
    public Effect pointerUp(int pointerId, boolean tap, boolean onPicked, boolean onItem,
                            boolean swiped) {
        if (pointerId != second) return Effect.NONE;
        second = -1;
        if (!carrying()) return Effect.NONE;
        if (tap) {
            if (onPicked) return Effect.UNPICK;
            if (onItem) return Effect.PICK;
            return Effect.NONE;
        }
        return swiped ? Effect.TURN : Effect.NONE;
    }

    /**
     * The carrying finger let go ({@code others} fingers are still down: the rest of the stream is
     * swallowed). Up from a press is a tap, from a hold leaves the menu up; from a carry it drops,
     * unpins a single dock pin let go nowhere, or flies back.
     */
    @NonNull
    public Effect release(@NonNull Release where, boolean others) {
        State was = state;
        swallow = others;
        carrier = -1;
        second = -1;
        switch (was) {
            case PRESSED:
                state = State.IDLE;
                return others ? Effect.NONE : Effect.TAP;
            case HELD:
                state = State.IDLE;
                return Effect.NONE;
            case LIFTED:
            case CARRYING:
            case MERGE_ARMED:
                if (where == Release.TAKEN) {
                    state = State.DROPPING;
                    return Effect.DROP;
                }
                if (where == Release.NOWHERE && dockPin) {
                    state = State.DROPPING;
                    return Effect.UNPIN;
                }
                state = State.FLYING_BACK;
                return Effect.FLY_BACK;
            default:
                return Effect.NONE;
        }
    }

    /** The target wrote the drop ({@code ok}) or refused it after all: then it flies back. */
    @NonNull
    public Effect dropped(boolean ok) {
        if (state != State.DROPPING) return Effect.NONE;
        state = ok ? State.IDLE : State.FLYING_BACK;
        return ok ? Effect.NONE : Effect.FLY_BACK;
    }

    /** The pictures flying back are home. */
    public void landed() {
        if (state == State.FLYING_BACK) state = State.IDLE;
    }

    /** The stream was cancelled (or the view went, the screen turned): a carry flies back. */
    @NonNull
    public Effect cancel() {
        boolean was = lifted();
        carrier = -1;
        second = -1;
        swallow = false;
        if (was) {
            state = State.FLYING_BACK;
            return Effect.FLY_BACK;
        }
        if (state == State.PRESSED || state == State.HELD) state = State.IDLE;
        return Effect.NONE;
    }

    /**
     * The surface's carry is over however it ended (a drop written, a fly back landed, or one the
     * surface settled itself): back to idle. A swallow under way goes on to the stream's end.
     */
    public void ended() {
        state = State.IDLE;
        carrier = -1;
        second = -1;
    }

    /** The last finger of the stream is up: a swallow is over. */
    public void streamEnded() {
        swallow = false;
    }

    private boolean carrying() {
        return state == State.CARRYING || state == State.MERGE_ARMED || state == State.LIFTED;
    }
}
