package com.termux.app.controlbar.dock.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

/**
 * A Dock button: one thing a tap does ({@link #tap()}), optionally another for a swipe up
 * ({@link #up()}, the second key). Hold keeps Termux's gestures (repeat, lock) and is not a slot of
 * the user's own. Immutable.
 *
 * <p>A button may have a {@link #name()}, the name it has in {@code bar.button.<name>} and in row
 * lines; a button that a bare row word cannot say (text, a second key, a label) must have one.
 */
public final class DockButton {

    @NonNull private final DockAct mTap;
    @Nullable private final DockAct mUp;
    @Nullable private final String mLabel;
    @Nullable private final String mName;

    /** An empty {@code label} or {@code name} is none. */
    public DockButton(@NonNull DockAct tap, @Nullable DockAct up, @Nullable String label,
                      @Nullable String name) {
        mTap = tap;
        mUp = up;
        mLabel = label == null || label.isEmpty() ? null : label;
        mName = name == null || name.isEmpty() ? null : name;
    }

    /** A button that only taps {@code tap}: no second key, no label, no name. */
    @NonNull
    public static DockButton of(@NonNull DockAct tap) {
        return new DockButton(tap, null, null, null);
    }

    @NonNull
    public DockAct tap() {
        return mTap;
    }

    /** The swipe-up act, or null. */
    @Nullable
    public DockAct up() {
        return mUp;
    }

    /** The text drawn on the button instead of the one its act gives, or null. */
    @Nullable
    public String label() {
        return mLabel;
    }

    /** The name in {@code bar.button.<name>}, or null. */
    @Nullable
    public String name() {
        return mName;
    }

    /**
     * Whether the button acts on the pane in front, so it is dimmed in its place when no terminal
     * is in front: a key, a modifier, text or the Text field.
     */
    public boolean needsTerminal() {
        switch (mTap.kind()) {
            case KEY:
            case KEYS:
            case MODIFIER:
            case TEXT:
            case TEXT_FIELD:
                return true;
            default:
                return false;
        }
    }

    /**
     * Whether {@code name} can be a button's name: lower case letters, digits, {@code _} and
     * {@code -}, and not a block's name (a block wins in a row line).
     */
    public static boolean isValidName(@Nullable String name) {
        if (name == null || name.isEmpty() || DockBlock.ofId(name) != null) return false;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-';
            if (!ok) return false;
        }
        return true;
    }

    @NonNull
    public DockButton withName(@Nullable String name) {
        return new DockButton(mTap, mUp, mLabel, name);
    }

    @NonNull
    public DockButton withTap(@NonNull DockAct tap) {
        return new DockButton(tap, mUp, mLabel, mName);
    }

    @NonNull
    public DockButton withUp(@Nullable DockAct up) {
        return new DockButton(mTap, up, mLabel, mName);
    }

    @NonNull
    public DockButton withLabel(@Nullable String label) {
        return new DockButton(mTap, mUp, label, mName);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof DockButton)) return false;
        DockButton that = (DockButton) other;
        return mTap.equals(that.mTap) && Objects.equals(mUp, that.mUp)
            && Objects.equals(mLabel, that.mLabel) && Objects.equals(mName, that.mName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mTap, mUp, mLabel, mName);
    }

    @Override
    public String toString() {
        return "DockButton{" + mTap + (mUp == null ? "" : " up " + mUp)
            + (mLabel == null ? "" : " label " + mLabel) + (mName == null ? "" : " name " + mName) + "}";
    }
}
