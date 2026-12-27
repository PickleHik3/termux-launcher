package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.terminal.TerminalSession;

/** One of the user's terminals, as the page offers it to be shared with a chat. */
public final class OpenTerminal {
    @NonNull public final TerminalSession shell;
    /** What its title bar says. */
    @NonNull public final String name;
    /** The number its Workspace is shown with, 0 for a Float on Home; and that Workspace's name, if it has one. */
    public final int workspace;
    @Nullable public final String workspaceName;

    public OpenTerminal(@NonNull TerminalSession shell, @NonNull String name, int workspace, @Nullable String workspaceName) {
        this.shell = shell;
        this.name = name;
        this.workspace = workspace;
        this.workspaceName = workspaceName;
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (!(o instanceof OpenTerminal)) return false;
        OpenTerminal other = (OpenTerminal) o;
        return shell == other.shell && name.equals(other.name) && workspace == other.workspace
            && java.util.Objects.equals(workspaceName, other.workspaceName);
    }

    @Override
    public int hashCode() {
        return shell.hashCode();
    }
}
