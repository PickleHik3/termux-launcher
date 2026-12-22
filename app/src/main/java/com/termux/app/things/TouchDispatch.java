package com.termux.app.things;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * How edit mode's one touch owner reads a gesture on a thing. Pure: the owner feeds it the
 * finger's events and a hold timeout, and it calls {@link Target} with what the gesture means.
 *
 * <ul>
 * <li>A press on a handle of a selected thing sizes it at once.</li>
 * <li>A press on a selected thing moves it at once (as widget editing always has).</li>
 * <li>A press on another thing: let go before the hold and it is a <b>tap</b> (select it alone);
 * travel before the hold and it is selected and moved, unless its provider reads the travel as a
 * swipe of its own ({@link ThingProvider#beginSwipe}: the Dock's pages turn); <b>hold</b> and let
 * go adds it to what is selected (selects it when nothing is); hold and travel selects it and moves
 * it.</li>
 * <li>A provider that {@link ThingProvider#carriesOnHold carries on hold} (the Dock) is read
 * differently: a press on one of its things, selected or not, never moves it at once; travel before
 * the hold is a swipe or nothing at all, and only hold then travel carries it (the selection kept
 * when the thing is in it).</li>
 * <li>A provider that {@link ThingProvider#carriesOnTravel carries on travel} (Edit Dock) waits for
 * no hold: travel carries the thing at once and selects nothing, and a press let go is a tap.</li>
 * <li>A second finger on a thing whose provider {@link ThingProvider#beginScale scales} it (the
 * widget behind the subject) <b>scales</b> it by how far the fingers stand apart against where they began,
 * pressed, held or already moving (what the move did is kept); the gesture ends when the first
 * finger lifts.</li>
 * <li>A second finger before the gesture moved anything, on a thing that does not scale, watches
 * for a <b>pinch in</b> (the fingers closing to {@link #PINCH_IN_RATIO} of their start apart), the
 * pages view's door.</li>
 * <li>A press on no thing is not claimed ({@link #down} false): it belongs to the screen under edit
 * mode, which still turns pages; its taps reach edit mode as taps on empty space.</li>
 * </ul>
 */
public final class TouchDispatch {

    /** What a gesture does; the touch owner implements it over the providers. */
    public interface Target {
        /** What a first press at ({@code x}, {@code y}) is on, or null: the touch is not edit mode's. */
        @Nullable
        ThingRegistry.Hit hit(float x, float y);

        boolean isSelected(@NonNull String id);

        boolean hasSelection();

        /** Selects {@code thing} alone. */
        void select(@NonNull ThingRegistry.Hit hit);

        /** A tap on {@code thing}: a press let go where it began, before any hold. Selects it, unless the target reads a tap as more. */
        default void tap(@NonNull ThingRegistry.Hit hit) {
            select(hit);
        }

        /** Adds {@code thing} to the selection. */
        void add(@NonNull ThingRegistry.Hit hit);

        boolean beginMove(@NonNull ThingRegistry.Hit hit, float x, float y);

        void move(@NonNull ThingRegistry.Hit hit, float x, float y);

        void endMove(@NonNull ThingRegistry.Hit hit, boolean canceled);

        boolean beginSize(@NonNull ThingRegistry.Hit hit, float x, float y);

        void size(@NonNull ThingRegistry.Hit hit, float x, float y);

        void endSize(@NonNull ThingRegistry.Hit hit, boolean canceled);

        /** Two fingers closed: the pages view's door. */
        void pinchIn();

        /**
         * A second finger came down on {@code hit} (pressed, held or moving): true when its provider
         * scales it from here; a move under way becomes part of the scale.
         */
        default boolean beginScale(@NonNull ThingRegistry.Hit hit) {
            return hit.provider.beginScale(hit.thing);
        }

        /** The fingers stand {@code factor} times as far apart as when the scale began. */
        default void scale(@NonNull ThingRegistry.Hit hit, float factor) {
            hit.provider.scale(factor);
        }

        default void endScale(@NonNull ThingRegistry.Hit hit, boolean canceled) {
            hit.provider.endScale(canceled);
        }

        /** A press on {@code hit} travelled before the hold: true when its provider swipes instead. */
        default boolean beginSwipe(@NonNull ThingRegistry.Hit hit, float downX, float downY, float x, float y) {
            return hit.provider.beginSwipe(hit.thing, downX, downY, x, y);
        }

        /**
         * Whether {@code hit}'s provider carries a thing only after a hold ({@link
         * ThingProvider#carriesOnHold}): a press that travels first moves nothing.
         */
        default boolean carriesOnHold(@NonNull ThingRegistry.Hit hit) {
            return hit.provider.carriesOnHold(hit.thing);
        }

        /** Whether {@code hit}'s provider carries a thing at once as the finger travels ({@link ThingProvider#carriesOnTravel}). */
        default boolean carriesOnTravel(@NonNull ThingRegistry.Hit hit) {
            return hit.provider.carriesOnTravel(hit.thing);
        }

        /** The hold fired on {@code hit}: its provider ticks the finger. */
        default void held(@NonNull ThingRegistry.Hit hit) {
            hit.provider.held(hit.thing);
        }

        /** The finger lifted at ({@code x}, {@code y}) on screen mid-move: the target maps it as it maps a move. */
        default void releasedAt(@NonNull ThingRegistry.Hit hit, float x, float y) {
            hit.provider.releasedAt(x, y);
        }

        default void swipe(@NonNull ThingRegistry.Hit hit, float x, float y) {
            hit.provider.swipe(x, y);
        }

        default void endSwipe(@NonNull ThingRegistry.Hit hit, boolean canceled) {
            hit.provider.endSwipe(canceled);
        }
    }

    /** The share of their starting distance two fingers close to for a pinch in. */
    public static final float PINCH_IN_RATIO = 0.75f;

    public enum State { IDLE, PRESSED, HELD, MOVING, SIZING, SWIPING, PINCHING, SCALING, SPENT }

    @NonNull private final Target mTarget;
    private final float mSlopPx;
    @NonNull private State mState = State.IDLE;
    @Nullable private ThingRegistry.Hit mHit;
    /** What is pressed is carried as the finger travels: no hold is timed. */
    private boolean mTravelCarries;
    private float mDownX;
    private float mDownY;
    private float mPinchStart;
    private float mPinchNow;

    public TouchDispatch(@NonNull Target target, float slopPx) {
        mTarget = target;
        mSlopPx = slopPx;
    }

    @NonNull
    public State state() {
        return mState;
    }

    /** Whether the owner should time a hold now (a press waiting on a thing). */
    public boolean waitsForHold() {
        return mState == State.PRESSED && !mTravelCarries;
    }

    /** A first finger down; true when edit mode claims the gesture. */
    public boolean down(float x, float y) {
        reset();
        ThingRegistry.Hit hit = mTarget.hit(x, y);
        if (hit == null) return false;
        mHit = hit;
        mDownX = x;
        mDownY = y;
        mTravelCarries = hit.handle == null && mTarget.carriesOnTravel(hit);
        if (hit.handle != null) {
            mState = mTarget.beginSize(hit, x, y) ? State.SIZING : State.SPENT;
        } else if (mTarget.isSelected(hit.thing.id) && !mTravelCarries && !mTarget.carriesOnHold(hit)) {
            mState = mTarget.beginMove(hit, x, y) ? State.MOVING : State.PRESSED;
        } else {
            mState = State.PRESSED;
        }
        return true;
    }

    /** The finger moved to ({@code x}, {@code y}). */
    public void move(float x, float y) {
        ThingRegistry.Hit hit = mHit;
        if (hit == null) return;
        switch (mState) {
            case PRESSED:
            case HELD:
                if (!travelled(x, y)) return;
                if (mTravelCarries) {
                    mState = mTarget.beginMove(hit, mDownX, mDownY) ? State.MOVING : State.SPENT;
                    if (mState == State.MOVING) mTarget.move(hit, x, y);
                    return;
                }
                // Quick travel its provider reads as its own swipe: nothing is selected or moved.
                if (mState == State.PRESSED && mTarget.beginSwipe(hit, mDownX, mDownY, x, y)) {
                    mState = State.SWIPING;
                    return;
                }
                // Travel before the hold, on a thing that is carried only after one: nothing moves.
                if (mState == State.PRESSED && mTarget.carriesOnHold(hit)) {
                    mState = State.SPENT;
                    return;
                }
                // Travel on a thing: it is selected alone and the same finger moves it (a held
                // thing already selected keeps the selection it is part of).
                if (!(mState == State.HELD && mTarget.isSelected(hit.thing.id))) mTarget.select(hit);
                mState = mTarget.beginMove(hit, mDownX, mDownY) ? State.MOVING : State.SPENT;
                if (mState == State.MOVING) mTarget.move(hit, x, y);
                return;
            case MOVING:
                mTarget.move(hit, x, y);
                return;
            case SIZING:
                mTarget.size(hit, x, y);
                return;
            case SWIPING:
                mTarget.swipe(hit, x, y);
                return;
            default:
        }
    }

    /** The hold timeout passed with the finger still down and still. */
    public void hold() {
        if (!waitsForHold()) return;
        mState = State.HELD;
        if (mHit != null) mTarget.held(mHit);
    }

    /** A second finger came down {@code spanPx} from the first. */
    public void secondDown(float spanPx) {
        ThingRegistry.Hit hit = mHit;
        boolean waiting = mState == State.PRESSED || mState == State.HELD;
        if (hit != null && spanPx > 0f && (waiting || mState == State.MOVING) && mTarget.beginScale(hit)) {
            mState = State.SCALING;
            mPinchStart = spanPx;
            mPinchNow = spanPx;
            return;
        }
        if (waiting) {
            mState = State.PINCHING;
            mPinchStart = spanPx;
            mPinchNow = spanPx;
        }
    }

    /** The two fingers stand {@code spanPx} apart now. */
    public void span(float spanPx) {
        if (mState == State.PINCHING) mPinchNow = spanPx;
        if (mState == State.SCALING && spanPx > 0f && mPinchStart > 0f) {
            mPinchNow = spanPx;
            ThingRegistry.Hit hit = mHit;
            if (hit != null) mTarget.scale(hit, spanPx / mPinchStart);
        }
    }

    /** The last finger lifted. */
    public void up() {
        finish(false);
    }

    /**
     * The finger lifted at ({@code x}, {@code y}) on screen: a swipe settles where it was let go,
     * not where the last move left it.
     */
    public void up(float x, float y) {
        ThingRegistry.Hit hit = mHit;
        if (mState == State.SWIPING && hit != null) mTarget.swipe(hit, x, y);
        if (mState == State.MOVING && hit != null) mTarget.releasedAt(hit, x, y);
        // A handle settles at the size under the finger as it lifts, not the last move's.
        if (mState == State.SIZING && hit != null) mTarget.size(hit, x, y);
        finish(false);
    }

    /** The gesture was taken away (another view claimed it, the window lost focus). */
    public void cancel() {
        finish(true);
    }

    private void finish(boolean canceled) {
        ThingRegistry.Hit hit = mHit;
        State state = mState;
        float pinchStart = mPinchStart;
        float pinchNow = mPinchNow;
        reset();
        if (hit == null) return;
        switch (state) {
            case PRESSED:
                if (!canceled) mTarget.tap(hit);
                return;
            case HELD:
                if (canceled) return;
                // A still hold adds the thing; one already selected keeps the selection it is part of.
                if (mTarget.isSelected(hit.thing.id)) return;
                if (mTarget.hasSelection()) mTarget.add(hit);
                else mTarget.select(hit);
                return;
            case MOVING:
                mTarget.endMove(hit, canceled);
                return;
            case SIZING:
                mTarget.endSize(hit, canceled);
                return;
            case SWIPING:
                mTarget.endSwipe(hit, canceled);
                return;
            case SCALING:
                mTarget.endScale(hit, canceled);
                return;
            case PINCHING:
                if (!canceled && pinchStart > 0f && pinchNow <= pinchStart * PINCH_IN_RATIO) {
                    mTarget.pinchIn();
                }
                return;
            default:
        }
    }

    private boolean travelled(float x, float y) {
        float dx = x - mDownX;
        float dy = y - mDownY;
        return dx * dx + dy * dy > mSlopPx * mSlopPx;
    }

    private void reset() {
        mState = State.IDLE;
        mHit = null;
        mTravelCarries = false;
        mPinchStart = 0f;
        mPinchNow = 0f;
    }
}
