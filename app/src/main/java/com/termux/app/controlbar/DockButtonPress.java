package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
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
        HINT
    }

    @NonNull private final DockButton mButton;
    @NonNull private final ExtraKeyPressPolicy mPolicy;
    private final boolean mUsable;

    /**
     * A press going down on {@code button}; {@code usable} false for a button that has nothing to
     * act on (dimmed): the press sends nothing. {@code hints}: a hold shows the button's hint, and
     * {@link #holdNow} holds it for real; else the hold itself does.
     */
    DockButtonPress(@NonNull DockButton button, boolean usable, boolean hints) {
        mButton = button;
        mUsable = usable && button.tap().kind() != DockAct.Kind.TEXT_FIELD;
        mPolicy = new ExtraKeyPressPolicy(kindOf(button, mUsable), mUsable && button.up() != null, !hints);
        mPolicy.down();
    }

    /**
     * How the strip's machine treats {@code button}: a modifier locks on a hold, a key the strip
     * repeats (the arrows, Backspace, Delete, Page Up and Down) repeats, anything else is plain.
     */
    @NonNull
    static ExtraKeyPressPolicy.Kind kindOf(@NonNull DockButton button, boolean usable) {
        if (!usable) return ExtraKeyPressPolicy.Kind.DEAD;
        DockAct tap = button.tap();
        switch (tap.kind()) {
            case MODIFIER:
                return ExtraKeyPressPolicy.Kind.MODIFIER;
            case KEY:
                return DockKeys.isCombination(tap.value()) ? ExtraKeyPressPolicy.Kind.PLAIN
                    : ExtraKeyPressPolicy.kindOf(DockKeys.name(tap.value()), true);
            case TEXT_FIELD:
                return ExtraKeyPressPolicy.Kind.DEAD;
            default:
                return ExtraKeyPressPolicy.Kind.PLAIN;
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
            default: return Fire.NONE;
        }
    }

    /** Whether holding {@code button} does something of its own: a modifier locks, an arrow and its like repeat. */
    static boolean holds(@NonNull DockButton button) {
        ExtraKeyPressPolicy.Kind kind = kindOf(button, true);
        return kind == ExtraKeyPressPolicy.Kind.MODIFIER || kind == ExtraKeyPressPolicy.Kind.REPEAT;
    }

    /** The finger reached the hint: the button is held now, until the lift. */
    @NonNull
    Fire holdNow() {
        switch (mPolicy.holdForHost()) {
            case REPEAT_FIRE: return Fire.TAP;
            case MODIFIER_HOLD: return Fire.LOCK;
            default: return Fire.NONE;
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
