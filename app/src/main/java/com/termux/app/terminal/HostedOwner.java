package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Whose a hosted terminal is: a Workspace's Pane ({@link #workspacePane}), a Terminal widget
 * ({@link #terminalWidget}) or the AI page ({@link #assistant}). {@link TerminalPaneController} keys every hosted terminal on its
 * owner, and asks the owner's kind, never a number's range: a Pane's id and a widget's key are
 * numbers from two unrelated counters, and two kinds are never equal whatever they hold.
 */
public final class HostedOwner {

    private enum Kind { PANE, WIDGET, ASSISTANT }

    private static final HostedOwner ASSISTANT = new HostedOwner(Kind.ASSISTANT, 0);

    private final Kind mKind;
    private final long mId;

    private HostedOwner(@NonNull Kind kind, long id) {
        mKind = kind;
        mId = id;
    }

    /** The owner of the shell drawn in Workspace pane {@code paneId} (tiled, tabbed or a Float). */
    @NonNull
    public static HostedOwner workspacePane(long paneId) {
        return new HostedOwner(Kind.PANE, paneId);
    }

    /** The owner of the shell drawn in the Terminal widget keyed {@code widgetKey}. */
    @NonNull
    public static HostedOwner terminalWidget(int widgetKey) {
        return new HostedOwner(Kind.WIDGET, widgetKey);
    }

    /** The owner of the shell the Assistant works in, drawn on the AI page. */
    @NonNull
    public static HostedOwner assistant() {
        return ASSISTANT;
    }

    public boolean isWorkspacePane() { return mKind == Kind.PANE; }

    public boolean isTerminalWidget() { return mKind == Kind.WIDGET; }

    public boolean isAssistant() { return mKind == Kind.ASSISTANT; }

    /** The Pane id of a Workspace pane's owner; only asked when {@link #isWorkspacePane()}. */
    public long paneId() {
        if (mKind != Kind.PANE) throw new IllegalStateException(this + " has no pane id");
        return mId;
    }

    /** The widget key of a Terminal widget's owner; only asked when {@link #isTerminalWidget()}. */
    public int widgetKey() {
        if (mKind != Kind.WIDGET) throw new IllegalStateException(this + " has no widget key");
        return (int) mId;
    }

    @Override public boolean equals(@Nullable Object o) {
        return o instanceof HostedOwner && ((HostedOwner) o).mKind == mKind
            && ((HostedOwner) o).mId == mId;
    }

    @Override public int hashCode() {
        return 31 * mKind.ordinal() + Long.hashCode(mId);
    }

    @NonNull @Override public String toString() {
        return mKind == Kind.ASSISTANT ? "the Assistant" : (mKind == Kind.WIDGET ? "terminal widget " : "workspace pane ") + mId;
    }
}
