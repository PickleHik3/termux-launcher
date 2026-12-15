package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Whose a hosted terminal is: a Workspace's Pane ({@link #workspacePane}) or a Terminal widget
 * ({@link #terminalWidget}). {@link TerminalPaneController} keys every hosted terminal on its
 * owner, and asks the owner's kind, never a number's range: a Pane's id and a widget's key are
 * numbers from two unrelated counters, and the two kinds are never equal whatever they hold.
 */
public final class HostedOwner {

    private final boolean mWidget;
    private final long mId;

    private HostedOwner(boolean widget, long id) {
        mWidget = widget;
        mId = id;
    }

    /** The owner of the shell drawn in Workspace pane {@code paneId} (tiled, tabbed or a Float). */
    @NonNull
    public static HostedOwner workspacePane(long paneId) {
        return new HostedOwner(false, paneId);
    }

    /** The owner of the shell drawn in the Terminal widget keyed {@code widgetKey}. */
    @NonNull
    public static HostedOwner terminalWidget(int widgetKey) {
        return new HostedOwner(true, widgetKey);
    }

    public boolean isWorkspacePane() { return !mWidget; }

    public boolean isTerminalWidget() { return mWidget; }

    /** The Pane id of a Workspace pane's owner; only asked when {@link #isWorkspacePane()}. */
    public long paneId() {
        if (mWidget) throw new IllegalStateException("a Terminal widget has no pane id");
        return mId;
    }

    /** The widget key of a Terminal widget's owner; only asked when {@link #isTerminalWidget()}. */
    public int widgetKey() {
        if (!mWidget) throw new IllegalStateException("a Workspace pane has no widget key");
        return (int) mId;
    }

    @Override public boolean equals(@Nullable Object o) {
        return o instanceof HostedOwner && ((HostedOwner) o).mWidget == mWidget
            && ((HostedOwner) o).mId == mId;
    }

    @Override public int hashCode() {
        return (mWidget ? 31 : 0) + Long.hashCode(mId);
    }

    @NonNull @Override public String toString() {
        return (mWidget ? "terminal widget " : "workspace pane ") + mId;
    }
}
