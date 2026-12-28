package com.termux.app.tiling.desktop;

/** The panes of Linux windows, for an app that asks for the whole screen or to give it back. */
public interface LinuxFullScreen {

    /**
     * Window {@code linuxId}'s pane takes the whole screen ({@code on}: only the one in use may) or
     * gives it back. False when it can't.
     */
    boolean setLinuxFullScreen(long linuxId, boolean on);

    /** Whether window {@code linuxId}'s pane has the whole screen. */
    boolean isLinuxFullScreen(long linuxId);
}
