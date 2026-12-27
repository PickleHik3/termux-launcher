package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.builtin.TerminalWidgetCoordinator;
import com.termux.app.terminal.HostedFloatSlot;
import com.termux.app.terminal.HostedOwner;
import com.termux.app.terminal.ShellForeground;
import com.termux.app.terminal.TerminalPaneController;
import com.termux.terminal.TerminalSession;

/** The Assistant's shells on this window: started and ended in the service, drawn in the AI page, taken to a Workspace. */
public final class AssistantShellRoom implements AssistantShells.Host {

    /** What only the activity can do with a shell. */
    public interface Host {
        /** Gives it the size of a terminal on screen; false when there is none to borrow from. */
        boolean sizeLikeATerminal(@NonNull TerminalSession shell);
        /** Makes it a pane of a Workspace; false when none can take it. */
        boolean moveToWorkspace(@NonNull TerminalSession shell);
        boolean goTo(@NonNull TerminalSession shell);
    }

    /** The size a shell starts at with no terminal to borrow one from; the first view to show it sets its own. */
    private static final int LONE_COLUMNS = 56, LONE_ROWS = 24, LONE_CELL_PX = 24;

    private final TerminalWidgetCoordinator.Host service;
    private final Host host;

    /** {@code service}: what a Terminal widget's shells need as well. */
    public AssistantShellRoom(@NonNull TerminalWidgetCoordinator.Host service, @NonNull Host host) {
        this.service = service;
        this.host = host;
    }

    @Override
    public boolean shellsReady() {
        return service.shellsReady();
    }

    @Override @Nullable
    public TerminalSession createShell() {
        TerminalSession shell = service.createShell(null);
        if (shell != null && !host.sizeLikeATerminal(shell)) {
            shell.updateSize(LONE_COLUMNS, LONE_ROWS, LONE_CELL_PX, 2 * LONE_CELL_PX);
        }
        return shell;
    }

    @Override
    public void killShell(@NonNull TerminalSession shell) {
        service.killShell(shell);
    }

    @Override @Nullable
    public Integer inFront(@NonNull TerminalSession shell) {
        return shell.getPid() < 1 ? null : ShellForeground.front(shell.getPid());
    }

    @Override
    public boolean showShell(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot) {
        TerminalPaneController panes = service.panes();
        if (panes == null || service.claimedElsewhere(shell)) return false;
        HostedOwner owner = HostedOwner.assistant();
        TerminalPaneController.Window window = panes.hostedFloatFor(owner);
        // One window for the page: another chat's shell lets go of it and runs on.
        if (window != null && panes.windowActiveSession(window) != shell) {
            panes.removeWindow(window);
            window = null;
        }
        if (window == null) window = panes.openHostedFloat(shell, owner);
        panes.attachHostedFloat(window, slot);
        return true;
    }

    @Override
    public void hideShell(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot) {
        TerminalPaneController panes = service.panes();
        TerminalPaneController.Window window = panes == null ? null : panes.hostedFloatOf(shell);
        if (window != null && window.isAssistantFloat()) panes.detachHostedFloat(window, slot);
    }

    @Override
    public boolean openInWorkspace(@NonNull TerminalSession shell) {
        TerminalPaneController panes = service.panes();
        if (panes == null) return false;
        if (!service.claimedElsewhere(shell)) {
            TerminalPaneController.Window window = panes.hostedFloatOf(shell);
            if (window != null) panes.removeWindow(window);
            AssistantShells.shared().onMovedOut(shell);
            if (!host.moveToWorkspace(shell)) return false;
        }
        return host.goTo(shell);
    }
}
