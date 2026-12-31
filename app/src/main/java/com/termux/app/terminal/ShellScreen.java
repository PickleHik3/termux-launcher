package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalSessionClient;

/**
 * An activity that shows shells, as {@link SessionReports} sees it: it hears what the shells it
 * shows say, and answers the little that depends on what the user is looking at. The launcher is
 * one, with every Workspace and Home page in it.
 */
public interface ShellScreen extends TerminalSessionClient {

    /** Whether it is on screen, i.e. between onStart and onStop. */
    boolean isVisible();

    /** Whether {@code session} has its place here, in sight or not. */
    boolean showsShell(@NonNull TerminalSession session);

    /** Whether a shell that has its place nowhere belongs here: the launcher's answer is yes. */
    boolean takesLooseShells();

    /** The shell the user is looking at here, or null. */
    @Nullable TerminalSession shellInFront();
}
