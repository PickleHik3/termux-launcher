package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.terminal.extrakeys.ExtraKeyPressPolicy;

/**
 * One press on one Dock button (ADR 0051, "A button's gestures"), pure: the old extra-keys strip's
 * own press machine ({@link ExtraKeyPressPolicy}) over a {@link DockButton}, so a Dock key taps,
 * swipes up to its second key, repeats and locks exactly as the strip's key does. The view owns
 * the timers (the system's long-press time, then {@link ExtraKeyPressPolicy#REPEAT_INTERVAL_MS})
 * and the touch events, asks this what each one does, and performs the act it names.
 */
final class DockButtonPress {

    /** What a step of the press does. */
    enum Fire {
        NONE,
        /** The button's tap: a key sent, a modifier armed or let go, text typed, an action run. */
        TAP,
        /** The button's second key, reached by a swipe up. */
        SECOND,
        /** A modifier held: locked. */
        LOCK,
        /** Held with the hints on: the button says what it does, and the lift sends nothing. */
        HINT,
        /** Held with the hints on, and nothing comes of it: slid along the Dock the button moves, and the lift is its tap. */
        GRAB
    }

    @NonNull private final DockButton mButton;
    @NonNull private final ExtraKeyPressPolicy mPolicy;
    private final boolean mUsable;
    private final boolean mGrabs;

    /**
     * A press going down on {@code button}; {@code usable} false for a button that has nothing to
     * act on (dimmed): the press sends nothing. {@code hints}: a hold on a button that
     * {@link DockHold#EXPLAINS} shows its hint. A key's hold is always its own.
     */
    DockButtonPress(@NonNull DockButton button, boolean usable, boolean hints) {
        mButton = button;
        DockHold hold = DockHold.of(button);
        mUsable = usable && hold != DockHold.NONE;
        mGrabs = mUsable && hints && hold == DockHold.PLAIN;
        mPolicy = new ExtraKeyPressPolicy(kindOf(button, mUsable), mUsable && button.up() != null,
            !hints || hold != DockHold.EXPLAINS);
        mPolicy.down();
    }

    /** How the strip's machine treats {@code button}, by its kind; one that has nothing to act on is dead. */
    @NonNull
    static ExtraKeyPressPolicy.Kind kindOf(@NonNull DockButton button, boolean usable) {
        if (!usable) return ExtraKeyPressPolicy.Kind.DEAD;
        switch (DockHold.of(button)) {
            case LOCKS: return ExtraKeyPressPolicy.Kind.MODIFIER;
            case REPEATS: return ExtraKeyPressPolicy.Kind.REPEAT;
            case EXPLAINS:
            case PLAIN: return ExtraKeyPressPolicy.Kind.PLAIN;
            default: return ExtraKeyPressPolicy.Kind.DEAD;
        }
    }

    /** Whether the press acts at all: the press haptic plays and the hold timer runs only then. */
    boolean usable() {
        return mUsable;
    }

    /** The long-press time passed with the finger still down: a repeat's first key, or a lock. */
    @NonNull
    Fire hold() {
        switch (mPolicy.holdElapsed()) {
            case REPEAT_FIRE: return Fire.TAP;
            case MODIFIER_HOLD: return Fire.LOCK;
            case HOLD_TO_HOST: return Fire.HINT;
            default: return mGrabs ? Fire.GRAB : Fire.NONE;
        }
    }

    /** A repeat interval passed: the next key while it repeats. */
    @NonNull
    Fire repeat() {
        return mPolicy.repeatTick() == ExtraKeyPressPolicy.Action.REPEAT_FIRE ? Fire.TAP : Fire.NONE;
    }

    /** Whether a hold is repeating now: the view schedules the next tick. */
    boolean repeating() {
        return mPolicy.isRepeating();
    }

    /** Whether the key itself is held, until the lift: the finger's drift is nothing else's. */
    boolean held() {
        return mPolicy.isHeld();
    }

    /**
     * The finger moved by ({@code dx}, {@code dy}): false when a sideways move past the slop ends
     * the press (it does nothing else; pages come later), true while the press stands.
     */
    boolean move(float dx, float dy, float touchSlopPx, float fireDistancePx) {
        return mPolicy.move(dx, dy, touchSlopPx, fireDistancePx) != ExtraKeyPressPolicy.Move.PAGE_DRAG;
    }

    /** Whether the finger is swiping up towards the second key. */
    boolean swiping() {
        return mPolicy.isSwiping();
    }

    /** How far the swipe up has gone, 1 at the firing distance. */
    float swipeProgress() {
        return mPolicy.swipeProgress();
    }

    /** The finger lifted: the tap, the second key, or nothing (after a repeat, lock or slide away). */
    @NonNull
    Fire up() {
        switch (mPolicy.up()) {
            case FIRE_PRIMARY:
            case MODIFIER_TAP:
                return Fire.TAP;
            case FIRE_SECOND:
                return Fire.SECOND;
            default:
                return Fire.NONE;
        }
    }

    /** The stream was cancelled: nothing fires. */
    void cancel() {
        mPolicy.cancel();
    }

    /** The act {@code fire} performs: the tap's (a lock's too) or the second key's; null for none. */
    @Nullable
    DockAct actOf(@NonNull Fire fire) {
        switch (fire) {
            case TAP:
            case LOCK:
                return mButton.tap();
            case SECOND:
                return mButton.up();
            default:
                return null;
        }
    }

    @NonNull
    DockButton button() {
        return mButton;
    }
}
