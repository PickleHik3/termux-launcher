package com.termux.app.assistant;

import android.graphics.Rect;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.builtin.TerminalWidgetCoordinator;
import com.termux.app.notice.TerminalDress;
import com.termux.app.terminal.HostedFloatSlot;
import com.termux.app.terminal.HostedOwner;
import com.termux.app.terminal.ShellForeground;
import com.termux.app.terminal.TerminalPaneController;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.desktop.TilingDesktop;
import com.termux.app.wall.AiPagePlace;
import com.termux.terminal.TerminalSession;

import java.util.ArrayList;
import java.util.List;

/** The Assistant's shells on this window: started and ended in the service, drawn in the AI page, taken to a Workspace. */
public final class AssistantShellRoom implements AssistantShells.Host {

    /** What only the activity can do with a shell. */
    public interface Host {
        /** Gives it the size of a terminal on screen; false when there is none to borrow from. */
        boolean sizeLikeATerminal(@NonNull TerminalSession shell);
        /** The Workspaces; null before they are built and after they are gone. */
        @Nullable TilingDesktop desktop();
        /** A shell became a pane. */
        void panesChanged();
        boolean goTo(@NonNull TerminalSession shell);
        @NonNull AiPagePlace page();
        @NonNull TerminalDress.Source dress();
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

    @Override @Nullable
    public String shellAt(int pid) {
        return ShellForeground.waitingShell(pid);
    }

    @Override @NonNull
    public List<OpenTerminal> openTerminals() {
        List<OpenTerminal> open = new ArrayList<>();
        TilingDesktop desktop = host.desktop();
        if (desktop == null) return open;
        long last = desktop.focusedPaneId();
        for (TilingPane pane : desktop.panes()) {
            TerminalSession shell = desktop.paneShell(pane.id());
            String name = shell == null || !shell.isRunning() ? null : desktop.paneName(pane.id());
            Place place = name == null ? null : desktop.placeOfPane(pane.id());
            if (place == null) continue;
            int workspace = place.isHome() ? 0 : place.workspaceNumber();
            open.add(pane.id() == last ? 0 : open.size(), new OpenTerminal(shell, name,
                workspace == 0 ? 0 : desktop.shownNumber(workspace), workspace == 0 ? null : desktop.workspaceName(workspace)));
        }
        return open;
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
            TilingDesktop desktop = host.desktop();
            if (desktop == null || !desktop.adoptShell(shell, false)) return false;
            host.panesChanged();
        }
        return host.goTo(shell);
    }

    @Override
    public long addToWorkspace(@NonNull TerminalSession shell, long uid, @NonNull String name) {
        TilingDesktop desktop = host.desktop();
        long in = desktop == null ? 0L : desktop.addTo(uid, shell, name);
        if (in == 0L) return 0L;
        host.panesChanged();
        // The user said yes on the AI page and is taken along; one who has gone elsewhere stays there.
        if (uid == 0L && host.page().inFront() && !desktop.isWorkspaceInFront()) host.goTo(shell);
        return in;
    }

    @Override
    public boolean onScreen(@NonNull TerminalSession shell, @NonNull Rect text, @NonNull Rect corner) {
        TilingDesktop desktop = host.desktop();
        return desktop != null && desktop.onScreen(shell, text, corner);
    }

    @Override
    public void openPage() {
        host.page().show();
    }

    @Override
    public TerminalDress.Source dress() {
        return host.dress();
    }
}
