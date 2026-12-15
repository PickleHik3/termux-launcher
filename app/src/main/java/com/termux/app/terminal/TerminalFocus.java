package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Which Home terminal has focus, and why it changed, pure. One record, one writer: everything that
 * moves focus asks here with a {@link Cause}, and every reader hears one {@link Change} that
 * carries it (the pattern of ADR 0056, applied to focus). A terminal of a Classic window holds
 * none of this: while {@link #focused()} is null, Home or a window has the keyboard.
 *
 * <p>The record names a terminal by its {@link Target}: the {@link HostedOwner} of a hosted
 * terminal (a Workspace pane, a Terminal widget), or the token of a free Home Float (Classic,
 * retiring). Nothing here reads a view or a window.</p>
 *
 * <p>A cause also answers what the in-app keyboard does when focus is given up
 * ({@link Cause#keyboard()}); the host applies the answer, so the rule is a table here rather
 * than three callbacks.</p>
 */
public final class TerminalFocus {

    /** What the in-app keyboard does when focus is given up. */
    public enum Keyboard {
        /** It goes down, unless Home holds it up. */
        LOWERS,
        /** It rides out with the Home page it belongs to; the pager's rest records it. */
        RIDES_WITH_PAGE,
        /** It stays as it is, and types into whatever has focus next. */
        STAYS
    }

    /** Why focus moved. A release cause names the keyboard outcome the host used to hear it as. */
    public enum Cause {
        // Focus taken.
        /** A finger landed on the terminal, or a window was brought forward. */
        TAP(Keyboard.STAYS, false),
        /** A Float opened or came back from its chip. */
        OPENED(Keyboard.STAYS, false),
        /** Home's page came back to the Float that had focus when it turned away. */
        PAGE_RETURNED(Keyboard.STAYS, false),
        /** The Workspace's focused pane changed (navigation, a tap on a pane, a new pane). */
        WORKSPACE(Keyboard.STAYS, false),
        /** A closed Pane's shell hands focus to the pane that is in focus now. */
        HEIR(Keyboard.STAYS, false),

        // Focus given up.
        /** A press on Home beside every Float. */
        TAPPED_BESIDE(Keyboard.LOWERS, true),
        /** A home press, or Home's page left for another kind. */
        HOME_LEFT(Keyboard.LOWERS, true),
        /** Home went into widget edit mode. */
        HOME_EDIT(Keyboard.LOWERS, true),
        /** The focused Float was tucked into its chip. */
        MINIMISED(Keyboard.LOWERS, true),
        /** A hosted terminal left its widget's slot (page turn, rebuild, removal of the widget). */
        LEFT_SLOT(Keyboard.LOWERS, true),
        /** The Workspace has no pane that takes this focus: Home keeps the keyboard. */
        WORKSPACE_RELEASED(Keyboard.LOWERS, true),
        /** Home's page turned away from the focused Float. */
        PAGE_TURNED(Keyboard.RIDES_WITH_PAGE, true),
        /** Another pane of the desktop (a Display, a Linux window) took focus. */
        WORKSPACE_HANDOVER(Keyboard.STAYS, true),
        /** The focused terminal closed or its shell ended: nobody lowered the keyboard. */
        CLOSED(Keyboard.STAYS, true),
        /** A pane of a Classic window took focus (Classic, retiring); the host was not told. */
        WINDOW_TAKEN(Keyboard.STAYS, false),
        /** The focused Float docked into the row (Classic, retiring); the host was not told. */
        DOCKED(Keyboard.STAYS, false);

        private final Keyboard mKeyboard;
        private final boolean mTellsHost;

        Cause(Keyboard keyboard, boolean tellsHost) {
            mKeyboard = keyboard;
            mTellsHost = tellsHost;
        }

        /** What the keyboard does when this cause gives focus up (STAYS for a cause that takes). */
        @NonNull public Keyboard keyboard() { return mKeyboard; }

        /** Whether the host has always heard this release (and refreshes its extra keys for it). */
        public boolean tellsHost() { return mTellsHost; }
    }

    /** The terminal that has focus: a hosted terminal's owner, or a free Float's token. */
    public static final class Target {
        @Nullable private final HostedOwner mOwner;
        @Nullable private final Object mToken;

        private Target(@Nullable HostedOwner owner, @Nullable Object token) {
            mOwner = owner;
            mToken = token;
        }

        @NonNull public static Target hosted(@NonNull HostedOwner owner) {
            return new Target(owner, null);
        }

        /** A free Home Float (Classic, retiring), known by the identity of {@code token}. */
        @NonNull public static Target freeFloat(@NonNull Object token) {
            return new Target(null, token);
        }

        /** The owner of a hosted terminal, or null for a free Float. */
        @Nullable public HostedOwner owner() { return mOwner; }

        /** The token of a free Float, or null for a hosted terminal. */
        @Nullable public Object token() { return mToken; }

        @Override public boolean equals(@Nullable Object o) {
            if (!(o instanceof Target)) return false;
            Target t = (Target) o;
            if (mOwner != null) return mOwner.equals(t.mOwner);
            return t.mOwner == null && mToken == t.mToken;
        }

        @Override public int hashCode() {
            return mOwner != null ? mOwner.hashCode() : System.identityHashCode(mToken);
        }

        @NonNull @Override public String toString() {
            return mOwner != null ? mOwner.toString() : "free float";
        }
    }

    /** One move of focus: from {@code before} to {@code after} (null is none), and why. */
    public static final class Change {
        @Nullable public final Target before;
        @Nullable public final Target after;
        @NonNull public final Cause cause;

        Change(@Nullable Target before, @Nullable Target after, @NonNull Cause cause) {
            this.before = before;
            this.after = after;
            this.cause = cause;
        }

        /** Whether focus went to no terminal at all (Home or a window has it). */
        public boolean isRelease() { return after == null; }
    }

    public interface Listener {
        void onFocusChanged(@NonNull Change change);
    }

    @Nullable private Target mFocused;
    private final List<Listener> mListeners = new ArrayList<>();

    /** The terminal that has focus, or null while Home or a window has it. */
    @Nullable public Target focused() { return mFocused; }

    public boolean isFocused(@NonNull Target target) {
        return target.equals(mFocused);
    }

    /** Listeners hear each change in the order they were added, after the record is set. */
    public void addListener(@NonNull Listener listener) {
        mListeners.add(listener);
    }

    public void removeListener(@NonNull Listener listener) {
        mListeners.remove(listener);
    }

    /** Gives {@code target} focus. True when focus moved; asking for what it has says nothing. */
    public boolean focus(@NonNull Target target, @NonNull Cause cause) {
        if (target.equals(mFocused)) return false;
        move(target, cause);
        return true;
    }

    /** Gives focus up. True when a terminal had it; nothing is said when none did. */
    public boolean release(@NonNull Cause cause) {
        if (mFocused == null) return false;
        move(null, cause);
        return true;
    }

    private void move(@Nullable Target after, @NonNull Cause cause) {
        Change change = new Change(mFocused, after, cause);
        mFocused = after;
        for (Listener listener : new ArrayList<>(mListeners)) listener.onFocusChanged(change);
    }
}
