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
 * A host for the pane, window and Workspace routes that needs no desktop: it finds shells by handle
 * ({@code findPaneById}) and stands in for the desktop with a list of panes, each in a window of a
 * Workspace, as the routes read them through {@link #trmxPanes}.
 */
final class PaneRoutesHost extends FakeTerminalHost {

    /** One pane of the stand-in desktop. */
    static final class Entry {
        final long id;
        /** Panes with the same one share a window. */
        int window;
        /** Its Workspace's number; 0 on Home. */
        int workspace = 1;
        @Nullable String name;
        String kind = "shell";
        boolean floating;
        boolean onScreen = true;
        @Nullable final TerminalSession shell;

        Entry(long id, int window, @Nullable String name, @Nullable TerminalSession shell) {
            this.id = id;
            this.window = window;
            this.name = name;
            this.shell = shell;
        }
    }

    /** Every shell the host can find by id, the user's own included. */
    final Map<String, TerminalSession> shells = new LinkedHashMap<>();
    final List<Entry> stack = new ArrayList<>();
    /** The Workspaces' names, the first one's first; a Workspace's uid is a hundred times its number. */
    final List<String> workspaces = new ArrayList<>();
    /** The number of the pane in focus, 0 for none. */
    long current;
    int workspaceInFront = 1;
    /** What the last open asked for; null before one. */
    @Nullable PaneRequest lastRequest;
    boolean refuseOpen;
    boolean refuseClose;
    TrmxPanes.Sized sized = TrmxPanes.Sized.DONE;
    /** What {@code activateSessionInPanes} answers: whether focus changed. */
    boolean focusChanges = true;
    final List<String> calls = new ArrayList<>();
    private long nextId = 1;
    private int nextWindow = 1;

    PaneRoutesHost() throws IOException {
        super(FakeTerminalHost.testContext(), FakeTerminalHost.testProperties());
        workspaces.add(null);
        trmxPanes = new Desktop();
    }

    private final class Desktop implements TrmxPanes {
        @NonNull @Override public List<Window> windows() {
            Map<Integer, List<Entry>> byWindow = new LinkedHashMap<>();
            for (Entry entry : stack) byWindow.computeIfAbsent(entry.window, key -> new ArrayList<>()).add(entry);
            List<Window> out = new ArrayList<>();
            for (List<Entry> entries : byWindow.values()) {
                List<Pane> panes = new ArrayList<>();
                long lead = entries.get(0).id;
                for (Entry entry : entries) {
                    if (entry.id == current) lead = entry.id;
                    panes.add(new Pane(entry.id, entry.name, entry.kind, entry.id == current, entry.floating,
                        entry.onScreen, entry.shell, new int[] {0, 0, 40, 20}));
                }
                int workspace = entries.get(0).workspace;
                out.add(new Window(workspace, workspace == 0 ? "Home page 1" : "Workspace " + workspace,
                    entries.get(0).name, lead, panes));
            }
            return out;
        }
        @NonNull @Override public List<Workspace> workspaces() {
            List<Workspace> out = new ArrayList<>();
            for (int i = 0; i < workspaces.size(); i++) {
                out.add(new Workspace((i + 1) * 100L, i + 1, workspaces.get(i), workspaceInFront == i + 1));
            }
            return out;
        }
        @NonNull @Override public String front() { return "Workspace " + workspaceInFront; }
        @Nullable @Override public TerminalSession open(@NonNull PaneRequest request) {
            lastRequest = request;
            if (refuseOpen) return null;
            TerminalSession session = newShell();
            session.mSessionName = request.title;
            shells.put(session.mHandle, session);
            Entry from = entry(request.from);
            Entry opened = new Entry(nextId++, !request.window && from != null ? from.window : nextWindow++, request.title, session);
            if (request.newWorkspace) {
                workspaces.add(request.workspaceName);
                opened.workspace = workspaces.size();
            } else if (request.workspace != PaneRequest.NONE) {
                opened.workspace = (int) (request.workspace / 100);
            } else {
                opened.workspace = from != null ? from.workspace : workspaceInFront;
            }
            stack.add(opened);
            if (request.focus) focus(opened.id);
            return session;
        }
        @Override public boolean focus(long pane) {
            Entry entry = entry(pane);
            if (entry == null) return false;
            calls.add("focus " + pane);
            current = pane;
            currentSession = entry.shell;
            workspaceInFront = entry.workspace;
            return true;
        }
        @Override public boolean close(long pane) {
            return !refuseClose && stack.removeIf(entry -> entry.id == pane);
        }
        @NonNull @Override public Sized size(long pane, float share, int columns, int rows) {
            calls.add("size " + pane + " " + share + " " + columns + " " + rows);
            return sized;
        }
        @Override public boolean goTo(long workspace) {
            workspaceInFront = (int) (workspace / 100);
            return true;
        }
        @Override public boolean rename(long workspace, @Nullable String name) {
            workspaces.set((int) (workspace / 100) - 1, name);
            return true;
        }
    }

    @Nullable Entry entry(long id) {
        for (Entry entry : stack) if (entry.id == id) return entry;
        return null;
    }

    static TerminalSession newShell() {
        return new TerminalSession("/bin/sh", "/", new String[0], new String[0], 2000, null);
    }

    /** A shell in a window of its own; it is in focus when it is the first. */
    TerminalSession addShell(@Nullable String name) {
        TerminalSession session = newShell();
        session.mSessionName = name;
        shells.put(session.mHandle, session);
        stack.add(new Entry(nextId++, nextWindow++, name, session));
        if (currentSession == null) {
            currentSession = session;
            current = stack.get(stack.size() - 1).id;
        }
        return session;
    }

    /** A Linux app's pane beside {@code beside}, or in a window of its own with 0. */
    Entry addLinuxApp(@NonNull String name, long beside) {
        Entry entry = new Entry(nextId++, beside == 0 ? nextWindow++ : entry(beside).window, name, null);
        entry.kind = "linux_app";
        stack.add(entry);
        return entry;
    }

    /** Whether the desktop still holds a pane for {@code session}. */
    boolean stackHolds(@NonNull TerminalSession session) {
        for (Entry entry : stack) if (entry.shell == session) return true;
        return false;
    }

    @Override @Nullable public TerminalSession findPaneById(@NonNull String id) {
        return shells.get(id);
    }

    @Override public boolean activateSessionInPanes(TerminalSession session) {
        super.activateSessionInPanes(session);
        if (focusChanges) currentSession = session;
        return focusChanges;
    }
}
