package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.PaneKind;

/**
 * One pane of the tiling desktop. Its id is unique within the stack and grows with each pane
 * opened, so a smaller id has been open longer. The stack owns every change to it.
 */
public final class TilingPane {

    private final long id;
    @NonNull private final PaneKind kind;
    @Nullable String name;
    @Nullable String workingDirectory;
    @Nullable String appId;
    long area;
    boolean floating;
    boolean pinned;
    boolean minimised;
    boolean maximised;
    @Nullable FloatGeometry.Box floatBox;
    boolean fullScreen;
    /** Its program keeps sideways swipes while it reads the mouse; else they page the row. */
    boolean swipesToProgram;
    /** When it last came to the front among the Floats ({@link TilingStack#stacked}); 0 before it first did. */
    long raised;
    /** Its own colour ({@link PaneHues}), chosen once and kept with it; -1 until it is first asked. */
    int hue = -1;
    /** What runs in a shell, kept and saved with it ({@link PaneProgram}); null for none. */
    @Nullable PaneProgram program;
    /**
     * Its program was just started again and has not been read running yet: a reading of an idle
     * shell is its login on the way, not the program gone. Not saved.
     */
    boolean programStarting;

    /** Its own colour, a {@link PaneHues} hue; -1 until it took one. */
    public int hue() {
        return hue;
    }

    TilingPane(long id, @NonNull PaneKind kind, @Nullable String name,
                 @Nullable String workingDirectory, @Nullable String appId) {
        this.id = id;
        this.kind = kind;
        this.name = name;
        this.workingDirectory = workingDirectory;
        this.appId = appId;
    }

    public long id() {
        return id;
    }

    @NonNull
    public PaneKind kind() {
        return kind;
    }

    /** The pane's short name, or null to show the kind's own. */
    @Nullable
    public String name() {
        return name;
    }

    /** A shell's working directory; null for the other kinds or the home directory. */
    @Nullable
    public String workingDirectory() {
        return workingDirectory;
    }

    /** What runs in a shell as last read; null for none and for the other kinds. */
    @Nullable
    public PaneProgram program() {
        return program;
    }

    /** A Linux app's id; null for the other kinds. */
    @Nullable
    public String appId() {
        return appId;
    }

    public boolean isFloat() {
        return floating;
    }

    /** A Float shown on every Workspace. */
    public boolean isPinned() {
        return pinned;
    }

    /**
     * Minimised (#425): it keeps its place and its mark, but no layout shows it and no sideways
     * step lands on it; focusing it shows it again.
     */
    public boolean isMinimised() {
        return minimised;
    }

    /** Maximised (#425): while it is its Workspace's focused pane it fills the Workspace's room. */
    public boolean isMaximised() {
        return maximised;
    }

    /**
     * Where the pane stands as a Float, in its room ({@link FloatGeometry}); null until it is
     * first given one. A tile keeps the box it had, so floating it again puts it back there.
     */
    @Nullable
    public FloatGeometry.Box floatBox() {
        return floatBox;
    }

    /** Whether the pane takes the whole room of its Workspace (#426); kept with it and saved. */
    public boolean isFullScreen() {
        return fullScreen;
    }

    /**
     * Whether a terminal's sideways swipes go to its program while that reads the mouse, instead of
     * paging the row; kept with the pane and saved.
     */
    public boolean sendsSwipesToProgram() {
        return swipesToProgram;
    }
}
