package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.terminal.TerminalSession;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A host for the pane and window routes that needs no pane tree: it finds shells by handle
 * ({@code findPaneById}), opens commands as windows of a fake Trmx stack, and answers
 * {@code activateSessionInPanes} as the test scripts it.
 */
final class PaneRoutesHost extends FakeTerminalHost {

    /** Every shell the host can find by id, the user's own included. */
    final Map<String, TerminalSession> shells = new LinkedHashMap<>();
    /** The stack's windows, in order; the Trmx routes read it through {@link #trmxPanes}. */
    final List<TrmxPanes.Pane> stack = new ArrayList<>();
    List<String> lastCommand = new ArrayList<>();
    @Nullable String lastTitle;
    @Nullable String lastCwd;
    boolean lastFocus;
    boolean refuseOpen;
    /** What {@code activateSessionInPanes} answers: whether focus changed. */
    boolean focusChanges = true;
    private long nextId = 1;

    PaneRoutesHost() throws IOException {
        super(FakeTerminalHost.testContext(), FakeTerminalHost.testProperties());
        trmxPanes = new TrmxPanes() {
            @NonNull @Override public List<Pane> panes() {
                List<Pane> now = new ArrayList<>();
                for (Pane p : stack) {
                    now.add(new Pane(p.id, p.place, p.name, p.kind, p.shell != null && p.shell == currentSession,
                        p.floating, p.onScreen, p.shell));
                }
                return now;
            }
            @Override public boolean focus(long id) {
                for (Pane window : stack) {
                    if (window.id != id) continue;
                    currentSession = window.shell;
                    setCurrent(window.shell);
                    return true;
                }
                return false;
            }
            @Override public boolean close(long id) {
                return stack.removeIf(window -> window.id == id);
            }
        };
    }

    static TerminalSession newShell() {
        return new TerminalSession("/bin/sh", "/", new String[0], new String[0], 2000, null);
    }

    /** A shell the host can find; it is {@code currentSession} when it is the first. */
    TerminalSession addShell(@Nullable String name) {
        TerminalSession session = newShell();
        session.mSessionName = name;
        shells.put(session.mHandle, session);
        stack.add(new TrmxPanes.Pane(nextId++, "Workspace 1", name, "shell", false, false, true, session));
        if (currentSession == null) {
            currentSession = session;
            setCurrent(session);
        }
        return session;
    }

    /** Whether the stack still holds a window for {@code session}. */
    boolean stackHolds(@NonNull TerminalSession session) {
        return TerminalActionDispatcher.trmxIndexOfShell(trmxPanes, session.mHandle) >= 0;
    }

    @Override @Nullable public TerminalSession findPaneById(@NonNull String id) {
        return shells.get(id);
    }

    @Override public boolean activateSessionInPanes(TerminalSession session) {
        super.activateSessionInPanes(session);
        if (focusChanges) {
            currentSession = session;
            setCurrent(session);
        }
        return focusChanges;
    }

    @Override @Nullable public TerminalSession openCommandPane(@NonNull List<String> command,
            @Nullable String cwd, @Nullable String title, boolean focus) {
        return open(command, cwd, title, focus);
    }

    @Override @Nullable public TerminalSession openCommandWindow(@NonNull List<String> command,
            @Nullable String cwd, @Nullable String title, boolean focus) {
        return open(command, cwd, title, focus);
    }

    @Nullable private TerminalSession open(List<String> command, @Nullable String cwd,
            @Nullable String title, boolean focus) {
        if (refuseOpen) return null;
        lastCommand = new ArrayList<>(command);
        lastCwd = cwd;
        lastTitle = title;
        lastFocus = focus;
        TerminalSession session = newShell();
        session.mSessionName = title;
        shells.put(session.mHandle, session);
        stack.add(new TrmxPanes.Pane(nextId++, "Workspace 1", title, "shell", false, false, true, session));
        if (focus) {
            currentSession = session;
            setCurrent(session);
        }
        return session;
    }

    /** The stack has one current pane: {@code target}'s, as the live stack's focus moves. */
    private void setCurrent(@Nullable TerminalSession target) {
        for (int i = 0; i < stack.size(); i++) {
            TrmxPanes.Pane pane = stack.get(i);
            boolean now = pane.shell == target;
            if (pane.current != now) {
                stack.set(i, new TrmxPanes.Pane(pane.id, pane.place, pane.name, pane.kind, now, pane.floating, pane.onScreen, pane.shell));
            }
        }
    }
}
