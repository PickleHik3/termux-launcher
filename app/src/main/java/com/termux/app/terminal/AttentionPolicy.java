package com.termux.app.terminal;

/**
 * Whether the user is looking at a shell this instant, so a bell or notice from it needs no
 * lasting "needs attention" mark: it is already in front of them and nothing is left to find.
 * Pure, so every surface reads one rule.
 */
public final class AttentionPolicy {

    private AttentionPolicy() {}

    /**
     * @param launcherVisible the launcher is in front with the screen on
     * @param terminalOnScreen the wall's terminal page has pixels on screen; read only without Terl
     * @param paneFocused the shell is the focused pane of the window in front
     * @param tilingActive the Terl desktop owns focus
     * @param tilingFocusedFront under Terl: the shell's window is the focused, unminimised window of
     *     the Workspace in front
     */
    public static boolean isLookedAt(boolean launcherVisible, boolean terminalOnScreen,
                                     boolean paneFocused, boolean tilingActive,
                                     boolean tilingFocusedFront) {
        if (!launcherVisible) return false;
        // Terl's Workspaces sit over the wall, so the wall's page says nothing about them.
        if (tilingActive) return tilingFocusedFront;
        return terminalOnScreen && paneFocused;
    }
}
