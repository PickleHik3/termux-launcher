package com.termux.app.terminal;

import androidx.annotation.Nullable;

/**
 * The two rules for a shell the service holds that no tile does yet (one a plug-in or script
 * started): whether it may become a tile, and whether it opens focused. Pure, so the doors that
 * adopt shells share one answer.
 */
public final class ServiceShellAdoption {

    private ServiceShellAdoption() {}

    /**
     * A shell may become a tile unless it is a scratchpad's, a Terminal widget's (that one is its
     * widget's, shown there when the widget is) or already held by a window.
     */
    public static boolean canBecomeTile(@Nullable String sessionName, boolean widgetShell,
                                        boolean heldByWindow) {
        return !TerminalPaneController.isScratchpadShellName(sessionName)
            && !widgetShell && !heldByWindow;
    }

    /**
     * Only the stored current session, the one "switch to new session" chose, opens focused. With
     * none stored every shell opens quietly: nobody chose one, and the launcher must not jump
     * from Home to a Workspace on reconnect.
     */
    public static <T> boolean opensFocused(@Nullable T shell, @Nullable T stored) {
        return shell != null && shell == stored;
    }
}
