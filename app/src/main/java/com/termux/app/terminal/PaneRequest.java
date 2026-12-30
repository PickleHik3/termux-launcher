package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A terminal the launcher is asked for by a program rather than by a finger ({@code launcherctl pane
 * open} and {@code window open}, the Files widget's editor): what it runs, and where it stands. Plain
 * types only, as in {@link TrmxPanes}: a pane and a Workspace are named by their numbers there.
 */
public final class PaneRequest {

    /** No pane, no Workspace: what {@link #from} and {@link #workspace} hold when none is named. */
    public static final long NONE = 0L;

    /** The side of the pane it starts from that a new pane takes. */
    public enum Side { LEFT, UP, RIGHT, DOWN }

    /** The program and its arguments; empty for a plain shell. */
    @NonNull public final List<String> command;
    /** A window of its own, else a split of the pane it starts from. */
    public final boolean window;
    /** The folder it starts in; null for that of the pane it starts from. */
    @Nullable public String cwd;
    /** What its title bar says; null for its folder or program, as any terminal's does. */
    @Nullable public String title;
    /** Whether a shell stays when the command ends; else the pane closes with it. */
    public boolean stays;
    /** Whether the user is taken to it; else the place in front and its focus stay. */
    public boolean focus = true;

    /** The number of the pane it starts from, or {@link #NONE} for the focused one of the place in front. */
    public long from = NONE;
    /** The Workspace it opens in, by its uid; {@link #NONE} for the one of the pane it starts from. */
    public long workspace = NONE;
    /** It opens in a new Workspace. */
    public boolean newWorkspace;
    /** What that is called; null for no name. */
    @Nullable public String workspaceName;

    /** The side it takes; null for the pane's longer side. */
    @Nullable public Side side;
    /** Its part of the room the two share, 0 for half. */
    public float share;
    /** Its size in cells instead, 0 for none given. */
    public int columns, rows;

    private PaneRequest(@NonNull List<String> command, boolean window) {
        this.command = Collections.unmodifiableList(new ArrayList<>(command));
        this.window = window;
        // A window opened for a program is that program's: it goes with it.
        stays = !window || command.isEmpty();
    }

    /** A new pane that splits the one it starts from. */
    @NonNull
    public static PaneRequest pane(@NonNull List<String> command) {
        return new PaneRequest(command, false);
    }

    /** A new window, right of the one it starts from. */
    @NonNull
    public static PaneRequest window(@NonNull List<String> command) {
        return new PaneRequest(command, true);
    }
}
