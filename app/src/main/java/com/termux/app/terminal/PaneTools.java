package com.termux.app.terminal;

import static com.termux.app.terminal.TerminalActionDispatcher.error;
import static com.termux.app.terminal.TerminalActionDispatcher.ok;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.launcherctl.LauncherToolRegistry;
import com.termux.terminal.TerminalSession;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The Workspaces, windows and panes for a program: what {@code launcherctl workspace}, {@code window} and
 * {@code pane} ask of the launcher (ADR 0083). The Assistant's agent is their main user, a person's script
 * the second. Every one works while another app is in front.
 *
 * <p>A pane is named by its {@code id}, the one its shell has in {@code TERMUX_LAUNCHER_PANE}, or by its
 * {@code number}, which a Linux app has too. A window's id is the lowest number of its panes.
 */
final class PaneTools {

    /** The Workspaces ({@code GET /v1/workspaces}); {@code workspace.list} is the saved sessions'. */
    static final String TOOL_WORKSPACES = "workspace.stack";
    /** Goes to a Workspace ({@code POST /v1/workspaces/{number}/focus}). */
    static final String TOOL_WORKSPACE_FOCUS = "workspace.focus";
    /** Names a Workspace ({@code POST /v1/workspaces/{number}/name}). */
    static final String TOOL_WORKSPACE_NAME = "workspace.name";

    /**
     * What this launcher's pane API can do beyond opening, listing and driving panes, listed by
     * {@code pane.list} so a caller can tell an older launcher from this one. {@code wait} and
     * {@code print-id} belong to the local API server and are listed here because this is the list
     * callers read.
     */
    private static final String[] FEATURES =
        {"placement", "resize", "geometry", "windows", "workspaces", "info", "wait", "print-id"};

    /** Most transcript lines one read returns; enough to see a screen and its recent past. */
    private static final int READ_MAX_LINES = 500;
    static final int READ_DEFAULT_LINES = 60;
    /** Most bytes one write may type; a paste, not a file transfer. */
    private static final int WRITE_MAX_BYTES = 16 * 1024;

    private PaneTools() {}

    static boolean handles(@NonNull String tool) {
        switch (tool) {
            case TOOL_WORKSPACES:
            case TOOL_WORKSPACE_FOCUS:
            case TOOL_WORKSPACE_NAME:
            case TerminalActionDispatcher.TOOL_PANE_OPEN:
            case TerminalActionDispatcher.TOOL_PANE_LIST:
            case TerminalActionDispatcher.TOOL_PANE_INFO:
            case TerminalActionDispatcher.TOOL_PANE_FOCUS:
            case TerminalActionDispatcher.TOOL_PANE_SET_SIZE:
            case LauncherToolRegistry.TOOL_PANE_CLOSE:
            case TerminalActionDispatcher.TOOL_PANE_WRITE:
            case LauncherToolRegistry.TOOL_PANE_READ:
            case TerminalActionDispatcher.TOOL_WINDOW_OPEN:
            case TerminalActionDispatcher.TOOL_WINDOW_FOCUS:
            case TerminalActionDispatcher.TOOL_WINDOW_CLOSE_BY_ID:
                return true;
            default:
                return false;
        }
    }

    @NonNull
    static JSONObject run(@NonNull TerminalHost host, @NonNull String tool, @NonNull JSONObject arguments)
            throws JSONException {
        TrmxPanes desktop = host.trmxPanes();
        switch (tool) {
            case TOOL_WORKSPACES: return workspaces(desktop);
            case TOOL_WORKSPACE_FOCUS:
            case TOOL_WORKSPACE_NAME: return workspace(desktop, tool, arguments);
            case TerminalActionDispatcher.TOOL_PANE_LIST: return list(host, desktop);
            case TerminalActionDispatcher.TOOL_PANE_WRITE: return write(host, desktop, arguments);
            case LauncherToolRegistry.TOOL_PANE_READ: return read(host, desktop, arguments);
            case LauncherToolRegistry.TOOL_PANE_CLOSE: return close(host, desktop, arguments);
            case TerminalActionDispatcher.TOOL_WINDOW_FOCUS: return focusWindow(desktop, arguments);
            case TerminalActionDispatcher.TOOL_WINDOW_CLOSE_BY_ID: return closeWindow(desktop, arguments);
            default:
        }
        if (!host.isSplitPanesEnabled()) return TerminalActionDispatcher.splitsDisabled();
        switch (tool) {
            case TerminalActionDispatcher.TOOL_PANE_OPEN: return open(host, desktop, arguments, false);
            case TerminalActionDispatcher.TOOL_WINDOW_OPEN: return open(host, desktop, arguments, true);
            case TerminalActionDispatcher.TOOL_PANE_INFO: return info(host, desktop, arguments);
            case TerminalActionDispatcher.TOOL_PANE_FOCUS: return focus(host, desktop, arguments);
            default: return size(host, desktop, arguments);
        }
    }

    // ---- opening ----

    @NonNull
    private static JSONObject open(@NonNull TerminalHost host, @NonNull TrmxPanes desktop,
                                   @NonNull JSONObject arguments, boolean window) throws JSONException {
        List<String> command = command(arguments.opt("command"));
        if (command == null) return bad("'command' must be a string or an array of strings");
        PaneRequest request = window ? PaneRequest.window(command) : PaneRequest.pane(command);
        request.cwd = text(arguments, "cwd");
        request.title = text(arguments, "title");
        String caller = caller(desktop, arguments);
        // Nobody is taken away by a program that no pane shows, unless it says so.
        request.focus = arguments.optBoolean("focus", caller == null || find(desktop, caller) != null);
        request.stays = arguments.optBoolean("keep", request.stays);
        JSONObject refused = window ? null : split(request, arguments);
        if (refused == null) refused = place(host, desktop, request, arguments, caller);
        if (refused != null) return refused;

        TerminalSession opened = desktop.open(request);
        if (opened == null) {
            int running = host.service() == null ? 0 : host.service().getTermuxSessionsSize();
            return error(409, window ? "window_open_failed" : "pane_open_failed",
                running >= TermuxTerminalSessionActivityClient.MAX_SESSIONS
                ? "The launcher already runs " + running + " terminals, the most it can: close one first"
                : "The launcher's terminal is not ready yet: try again in a moment");
        }
        AgentPaneRegistry.getInstance().register(opened.mHandle, arguments.optString("tag", "").trim(), command,
            caller);
        JSONObject answer = ok().put("id", opened.mHandle);
        Found found = find(desktop, opened.mHandle);
        if (found == null) return answer;
        return answer.put("number", found.pane.id)
            .put("windowId", found.window.id)
            .put("workspace", number(found.window.workspace))
            .put("workspaceName", orNull(nameOf(desktop, found.window.workspace)))
            .put("pane", paneRecord(found.window, found.pane));
    }

    /** The argv {@code raw} asks for: an array as it is, a line of text through sh so quoting and pipes work; null for neither. */
    @Nullable
    private static List<String> command(@Nullable Object raw) throws JSONException {
        List<String> command = new ArrayList<>();
        if (raw instanceof JSONArray) {
            JSONArray array = (JSONArray) raw;
            for (int i = 0; i < array.length(); i++) {
                if (!(array.get(i) instanceof String)) return null;
                command.add(array.getString(i));
            }
        } else if (raw instanceof String) {
            String line = ((String) raw).trim();
            if (!line.isEmpty()) command.addAll(Arrays.asList("sh", "-c", line));
        } else if (raw != null && raw != JSONObject.NULL) {
            return null;
        }
        return command;
    }

    /** Reads the side and the size a new pane is to take; the refusal, or null. */
    @Nullable
    private static JSONObject split(@NonNull PaneRequest request, @NonNull JSONObject arguments) {
        String side = text(arguments, "direction");
        if (side != null) {
            try {
                request.side = PaneRequest.Side.valueOf(side.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return bad("'direction' must be left, right, up or down");
            }
        }
        Size size = new Size();
        JSONObject refused = size.read(arguments);
        if (refused != null) return refused;
        boolean across = request.side == PaneRequest.Side.LEFT || request.side == PaneRequest.Side.RIGHT;
        if (request.side != null && (across ? size.rows : size.columns) > 0) {
            return bad(across ? "A pane to the left or right takes 'columns', not 'rows'"
                : "A pane above or below takes 'rows', not 'columns'");
        }
        request.share = size.share;
        request.columns = size.columns;
        request.rows = size.rows;
        return null;
    }

    /** Reads which pane and Workspace a new pane or window starts from; the refusal, or null. */
    @Nullable
    private static JSONObject place(@NonNull TerminalHost host, @NonNull TrmxPanes desktop,
                                    @NonNull PaneRequest request, @NonNull JSONObject arguments,
                                    @Nullable String caller) {
        String from = text(arguments, "from");
        if (from != null) {
            Found found = find(desktop, from);
            if (found == null) return paneNotFound(host, from);
            request.from = found.pane.id;
        } else if (caller != null) {
            Found found = find(desktop, caller);
            if (found != null && found.window.workspace > 0) request.from = found.pane.id;
        }
        String workspace = text(arguments, "workspace");
        if (workspace != null) {
            TrmxPanes.Workspace named = workspaceCalled(desktop, workspace);
            if (named != null) {
                request.workspace = named.uid;
            } else if (isNumber(workspace)) {
                return workspaceNotFound(desktop, workspace);
            } else {
                request.newWorkspace = true;
                request.workspaceName = "new".equalsIgnoreCase(workspace) ? null : workspace;
            }
        } else if (caller != null && request.from == PaneRequest.NONE) {
            // It has no pane in a Workspace (a chat, a terminal on Home): what it opens stays together.
            TrmxPanes.Workspace last = lastOpenedBy(desktop, caller);
            if (last != null) request.workspace = last.uid;
            else request.newWorkspace = true;
        }
        return null;
    }

    /**
     * Who asks: a pane's id or a name. A shell that no pane shows, as a chat's own, asks for whoever opened
     * it; where nobody did it is a pane since closed, which a shell in tmux still names: as if none was given.
     */
    @Nullable
    private static String caller(@NonNull TrmxPanes desktop, @NonNull JSONObject arguments) {
        String caller = text(arguments, "caller");
        while (caller != null && find(desktop, caller) == null) {
            String opener = AgentPaneRegistry.getInstance().openerOf(caller);
            if (opener == null) return SHELL_ID.matcher(caller).matches() ? null : caller;
            caller = opener;
        }
        return caller;
    }

    /** What a shell is called, and no program: {@link TerminalSession#mHandle}. */
    private static final java.util.regex.Pattern SHELL_ID =
        java.util.regex.Pattern.compile("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");

    /** The Workspace of the pane {@code caller} opened last that is still there, or null. */
    @Nullable
    private static TrmxPanes.Workspace lastOpenedBy(@NonNull TrmxPanes desktop, @NonNull String caller) {
        List<String> opened = AgentPaneRegistry.getInstance().openedBy(caller);
        List<TrmxPanes.Window> windows = desktop.windows();
        for (int i = opened.size() - 1; i >= 0; i--) {
            Found found = find(windows, opened.get(i));
            if (found == null || found.window.workspace <= 0) continue;
            for (TrmxPanes.Workspace each : desktop.workspaces()) if (each.number == found.window.workspace) return each;
        }
        return null;
    }

    // ---- looking ----

    @NonNull
    private static JSONObject list(@NonNull TerminalHost host, @NonNull TrmxPanes desktop) throws JSONException {
        forgetEndedShells(host);
        List<TrmxPanes.Window> all = desktop.windows();
        List<TrmxPanes.Workspace> workspaces = desktop.workspaces();
        JSONArray windows = new JSONArray();
        String active = null;
        for (int i = 0; i < all.size(); i++) {
            windows.put(windowRecord(workspaces, all.get(i)).put("index", i));
            for (TrmxPanes.Pane pane : all.get(i).panes) if (pane.current && pane.shell != null) active = pane.shell.mHandle;
        }
        return ok().put("front", desktop.front())
            .put("windows", windows)
            .put("activePane", orNull(active))
            .put("features", new JSONArray(Arrays.asList(FEATURES)));
    }

    @NonNull
    private static JSONObject info(@NonNull TerminalHost host, @NonNull TrmxPanes desktop,
                                   @NonNull JSONObject arguments) throws JSONException {
        String id = text(arguments, "id");
        if (id == null) return missingId();
        Found found = find(desktop, id);
        if (found == null) return paneNotFound(host, id);
        return ok().put("pane", paneRecord(found.window, found.pane))
            .put("window", windowRecord(desktop.workspaces(), found.window));
    }

    @NonNull
    private static JSONObject workspaces(@NonNull TrmxPanes desktop) throws JSONException {
        List<TrmxPanes.Window> windows = desktop.windows();
        JSONArray out = new JSONArray();
        for (TrmxPanes.Workspace workspace : desktop.workspaces()) {
            int count = 0, panes = 0;
            for (TrmxPanes.Window window : windows) {
                if (window.workspace != workspace.number) continue;
                count++;
                panes += window.panes.size();
            }
            out.put(workspaceRecord(workspace).put("windows", count).put("panes", panes));
        }
        return ok().put("front", desktop.front()).put("workspaces", out);
    }

    // ---- moving and sizing ----

    @NonNull
    private static JSONObject workspace(@NonNull TrmxPanes desktop, @NonNull String tool,
                                        @NonNull JSONObject arguments) throws JSONException {
        String asked = text(arguments, "workspace");
        if (asked == null) return bad("Missing 'workspace'");
        TrmxPanes.Workspace workspace = workspaceCalled(desktop, asked);
        if (workspace == null) return workspaceNotFound(desktop, asked);
        boolean done;
        if (TOOL_WORKSPACE_FOCUS.equals(tool)) {
            done = desktop.goTo(workspace.uid);
        } else {
            if (!arguments.has("name")) return bad("Missing 'name'");
            done = desktop.rename(workspace.uid, text(arguments, "name"));
        }
        if (!done) return workspaceNotFound(desktop, asked);
        for (TrmxPanes.Workspace each : desktop.workspaces()) {
            if (each.uid == workspace.uid) workspace = each;
        }
        return ok().put("workspace", workspaceRecord(workspace));
    }

    @NonNull
    private static JSONObject focus(@NonNull TerminalHost host, @NonNull TrmxPanes desktop,
                                    @NonNull JSONObject arguments) throws JSONException {
        String id = text(arguments, "id");
        if (id == null) return missingId();
        Found found = find(desktop, id);
        if (found == null) return paneNotFound(host, id);
        // The stack goes to the pane's place, even where the pane has the focus there already.
        if (!desktop.focus(found.pane.id)) return paneNotFound(host, id);
        Found now = find(desktop, id);
        if (now == null) now = found;
        return ok().put("pane", paneRecord(now.window, now.pane)).put("changed", !found.pane.current);
    }

    @NonNull
    private static JSONObject focusWindow(@NonNull TrmxPanes desktop, @NonNull JSONObject arguments)
            throws JSONException {
        String id = text(arguments, "id");
        if (id == null) return missingId();
        Found found = find(desktop, id);
        if (found == null) return windowNotFound(id);
        // Its own id goes back to the pane focused there last; another pane of it, to that pane.
        long target = isNumber(id) && found.window.id == found.pane.id ? found.window.lead : found.pane.id;
        if (!desktop.focus(target)) return windowNotFound(id);
        Found now = find(desktop, id);
        return ok().put("window", windowRecord(desktop.workspaces(), now == null ? found.window : now.window))
            .put("changed", !found.window.current());
    }

    @NonNull
    private static JSONObject size(@NonNull TerminalHost host, @NonNull TrmxPanes desktop,
                                   @NonNull JSONObject arguments) throws JSONException {
        String id = text(arguments, "id");
        if (id == null) return missingId();
        Found found = find(desktop, id);
        if (found == null) return paneNotFound(host, id);
        Size size = new Size();
        JSONObject refused = size.read(arguments);
        if (refused != null) return refused;
        if (size.share <= 0f && size.columns <= 0 && size.rows <= 0) return bad("Missing 'size', 'columns' or 'rows'");
        switch (desktop.size(found.pane.id, size.share, size.columns, size.rows)) {
            case DONE:
                Found now = find(desktop, id);
                if (now == null) now = found;
                return ok().put("pane", paneRecord(now.window, now.pane));
            case NOT_TILED:
                return error(409, "pane_not_tiled", "That pane floats, is minimised or is the display:"
                    + " only one that shares a window can be resized");
            default:
                return error(409, "no_split", size.columns > 0 ? "That pane has no pane beside it to resize against"
                    : size.rows > 0 ? "That pane has no pane above or below it to resize against"
                    : "That pane is alone in its window, so there is nothing to resize against");
        }
    }

    // ---- driving a pane the API opened ----

    @NonNull
    private static JSONObject write(@NonNull TerminalHost host, @NonNull TrmxPanes desktop,
                                    @NonNull JSONObject arguments) throws JSONException {
        Shell target = owned(host, desktop, arguments, "type into");
        if (target.refused != null) return target.refused;
        if (!arguments.has("text")) return bad("Missing 'text'");
        String text = arguments.optString("text", "");
        if (arguments.optBoolean("enter", false)) text += "\r";
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > WRITE_MAX_BYTES) {
            return error(413, "text_too_long", "'text' may be at most " + WRITE_MAX_BYTES + " bytes per call");
        }
        if (!target.shell.isRunning()) return error(409, "pane_not_running", "The shell in that pane has exited");
        target.shell.write(bytes, 0, bytes.length);
        return ok().put("id", target.shell.mHandle).put("bytes", bytes.length);
    }

    @NonNull
    private static JSONObject read(@NonNull TerminalHost host, @NonNull TrmxPanes desktop,
                                   @NonNull JSONObject arguments) throws JSONException {
        Shell target = owned(host, desktop, arguments, "read");
        if (target.refused != null) return target.refused;
        int lines = Math.max(1, Math.min(READ_MAX_LINES, arguments.optInt("lines", READ_DEFAULT_LINES)));
        String tail = target.shell.getEmulator() == null ? ""
            : TerminalActionDispatcher.tailText(target.shell.getEmulator().getContent(), lines);
        return ok().put("id", target.shell.mHandle).put("text", tail).put("running", target.shell.isRunning());
    }

    @NonNull
    private static JSONObject close(@NonNull TerminalHost host, @NonNull TrmxPanes desktop,
                                    @NonNull JSONObject arguments) throws JSONException {
        Shell target = owned(host, desktop, arguments, "close");
        if (target.refused != null) return target.refused;
        String handle = target.shell.mHandle;
        Found found = find(desktop, handle);
        // Said closed only once it has gone; until then it stays the API's, so a retry may close it.
        if (found == null) target.shell.finishIfRunning();
        else if (!desktop.close(found.pane.id)) return error(409, "not_closed", "The pane could not be closed");
        AgentPaneRegistry.getInstance().forget(handle);
        return ok().put("id", handle).put("closed", true);
    }

    @NonNull
    private static JSONObject closeWindow(@NonNull TrmxPanes desktop, @NonNull JSONObject arguments)
            throws JSONException {
        String id = text(arguments, "id");
        if (id == null) return missingId();
        Found found = find(desktop, id);
        if (found == null) return windowNotFound(id);
        if (!owned(found.window)) {
            return error(403, "not_owned", "Only a window whose every pane was opened with launcherctl can be closed"
                + " with it; this one has a pane that was not");
        }
        int closed = 0;
        for (TrmxPanes.Pane pane : found.window.panes) {
            if (!desktop.close(pane.id)) continue;
            closed++;
            AgentPaneRegistry.getInstance().forget(pane.shell.mHandle);
        }
        if (closed < found.window.panes.size()) return error(409, "not_closed", "The window could not be closed");
        return ok().put("id", found.window.id).put("closed", true).put("panes", closed);
    }

    /** The terminal a call may type into, read or close, or why it may not. */
    private static final class Shell {
        @Nullable final TerminalSession shell;
        @Nullable final JSONObject refused;

        Shell(@Nullable TerminalSession shell, @Nullable JSONObject refused) {
            this.shell = shell;
            this.refused = refused;
        }
    }

    /**
     * The shell of the pane {@code arguments} names, when the API opened it: the user's own shells stay
     * out of reach of whatever holds the token.
     */
    @NonNull
    private static Shell owned(@NonNull TerminalHost host, @NonNull TrmxPanes desktop,
                               @NonNull JSONObject arguments, @NonNull String verb) {
        String id = text(arguments, "id");
        if (id == null) return new Shell(null, missingId());
        TerminalSession shell = shell(host, desktop, id);
        if (shell == null) {
            Found found = find(desktop, id);
            return new Shell(null, found == null ? paneNotFound(host, id) : error(409, "no_terminal",
                "Pane " + found.pane.id + " runs no terminal to " + verb));
        }
        if (AgentPaneRegistry.getInstance().isOwned(shell.mHandle)) return new Shell(shell, null);
        return new Shell(null, error(403, "not_owned", "You can only " + verb
            + " a pane opened with launcherctl pane open or window open; this one was not"));
    }

    // ---- naming a pane, a window, a Workspace ----

    /** A pane and the window it is in. */
    private static final class Found {
        @NonNull final TrmxPanes.Window window;
        @NonNull final TrmxPanes.Pane pane;

        Found(@NonNull TrmxPanes.Window window, @NonNull TrmxPanes.Pane pane) {
            this.window = window;
            this.pane = pane;
        }
    }

    /** The shell of the pane {@code id} names, by its id or its number, in a window or not; null for none. */
    @Nullable
    static TerminalSession shell(@NonNull TerminalHost host, @NonNull TrmxPanes desktop, @NonNull String id) {
        if (!isNumber(id)) return host.findPaneById(id);
        Found found = find(desktop, id);
        return found == null ? null : found.pane.shell;
    }

    /** The pane {@code id} names, by its id or its number; null for one no window holds. */
    @Nullable
    private static Found find(@NonNull TrmxPanes desktop, @NonNull String id) {
        return find(desktop.windows(), id);
    }

    @Nullable
    private static Found find(@NonNull List<TrmxPanes.Window> windows, @NonNull String id) {
        long number = isNumber(id) ? Long.parseLong(id) : PaneRequest.NONE;
        for (TrmxPanes.Window window : windows) {
            for (TrmxPanes.Pane pane : window.panes) {
                if (number != PaneRequest.NONE ? pane.id == number : pane.shell != null && id.equals(pane.shell.mHandle))
                    return new Found(window, pane);
            }
        }
        return null;
    }

    /** The Workspace {@code asked} names: its number, else its name in any case. */
    @Nullable
    private static TrmxPanes.Workspace workspaceCalled(@NonNull TrmxPanes desktop, @NonNull String asked) {
        for (TrmxPanes.Workspace workspace : desktop.workspaces()) {
            if (isNumber(asked) ? workspace.number == Long.parseLong(asked)
                : workspace.name != null && workspace.name.equalsIgnoreCase(asked)) return workspace;
        }
        return null;
    }

    /** Nine digits at most: a longer one is no pane's number, and an id is never digits alone. */
    private static boolean isNumber(@NonNull String text) {
        if (text.isEmpty() || text.length() > 9) return false;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) < '0' || text.charAt(i) > '9') return false;
        return true;
    }

    // ---- sizes ----

    /** How big a pane is asked to be: a share of the room, or columns, or rows. */
    private static final class Size {
        float share;
        int columns, rows;

        /** Reads one of the three; the refusal, or null. */
        @Nullable
        JSONObject read(@NonNull JSONObject arguments) {
            int given = 0;
            for (String key : new String[] {"size", "columns", "rows"}) if (isGiven(arguments, key)) given++;
            if (given > 1) return bad("Give one of 'size', 'columns' and 'rows'");
            if (isGiven(arguments, "size")) {
                Double parsed = number(arguments.opt("size"));
                if (parsed == null || !PanePlacementPolicy.isValidShare(parsed)) {
                    return bad("'size' must be a number from " + PanePlacementPolicy.MIN_SHARE + " to " + PanePlacementPolicy.MAX_SHARE);
                }
                share = parsed.floatValue();
            }
            if (isGiven(arguments, "columns")) {
                columns = cells(arguments.opt("columns"));
                if (columns <= 0) return bad("'columns' must be a whole number, at least 1");
            }
            if (isGiven(arguments, "rows")) {
                rows = cells(arguments.opt("rows"));
                if (rows <= 0) return bad("'rows' must be a whole number, at least 1");
            }
            return null;
        }
    }

    /** Whether {@code key} is present with a value; an explicit JSON null counts as absent. */
    private static boolean isGiven(@NonNull JSONObject arguments, @NonNull String key) {
        Object value = arguments.opt(key);
        if (value == null || value == JSONObject.NULL) return false;
        return !(value instanceof String) || !((String) value).trim().isEmpty();
    }

    /** A JSON number, or a string holding one (as a query parameter arrives); null otherwise. */
    @Nullable
    static Double number(@Nullable Object raw) {
        double value;
        if (raw instanceof Number) {
            value = ((Number) raw).doubleValue();
        } else if (raw instanceof String) {
            try {
                value = Double.parseDouble(((String) raw).trim());
            } catch (NumberFormatException e) {
                return null;
            }
        } else {
            return null;
        }
        return Double.isNaN(value) || Double.isInfinite(value) ? null : value;
    }

    /** A whole, positive cell count from a number or numeric string; 0 for anything else. */
    static int cells(@Nullable Object raw) {
        Double value = number(raw);
        if (value == null || value < 1 || value > 10_000 || value != Math.floor(value)) return 0;
        return value.intValue();
    }

    // ---- records ----

    @NonNull
    private static JSONObject workspaceRecord(@NonNull TrmxPanes.Workspace workspace) throws JSONException {
        return new JSONObject().put("number", workspace.number)
            .put("name", orNull(workspace.name))
            .put("current", workspace.current);
    }

    @NonNull
    private static JSONObject windowRecord(@NonNull List<TrmxPanes.Workspace> workspaces,
                                           @NonNull TrmxPanes.Window window) throws JSONException {
        JSONArray panes = new JSONArray();
        String lead = null;
        for (TrmxPanes.Pane pane : window.panes) {
            panes.put(paneRecord(window, pane));
            if (pane.id == window.lead && pane.shell != null) lead = pane.shell.mHandle;
        }
        String workspaceName = null;
        for (TrmxPanes.Workspace each : workspaces) if (each.number == window.workspace) workspaceName = each.name;
        return new JSONObject().put("id", window.id)
            .put("name", orNull(window.name))
            .put("workspace", number(window.workspace))
            .put("workspaceName", orNull(workspaceName))
            .put("place", window.place)
            .put("current", window.current())
            .put("floating", window.floating())
            .put("focusedPane", orNull(lead))
            .put("owned", owned(window))
            .put("panes", panes);
    }

    @NonNull
    static JSONObject paneRecord(@NonNull TrmxPanes.Window window, @NonNull TrmxPanes.Pane pane) throws JSONException {
        TerminalSession shell = pane.shell;
        // Without a shell it has only its number: a caller that looks for terminals passes over it.
        JSONObject record = new JSONObject().put("id", shell == null ? JSONObject.NULL : shell.mHandle)
            .put("number", pane.id)
            .put("kind", pane.kind)
            .put("name", orNull(pane.name))
            .put("window", window.id)
            .put("workspace", number(window.workspace))
            .put("focused", pane.current)
            .put("visible", pane.onScreen)
            .put("floating", pane.floating);
        int[] at = pane.geometry;
        record.put("geometry", at == null ? JSONObject.NULL : new JSONObject()
            .put("left", at[0]).put("top", at[1]).put("columns", at[2]).put("rows", at[3]));
        if (shell == null) return record;
        record.put("title", orNull(shell.getTitle()))
            .put("cwd", orNull(shell.getCwd()))
            .put("pid", shell.getPid())
            .put("running", shell.isRunning());
        if (shell.getEmulator() != null) {
            record.put("columns", shell.getEmulator().mColumns).put("rows", shell.getEmulator().mRows);
        }
        AgentPaneRegistry.Record opened = AgentPaneRegistry.getInstance().get(shell.mHandle);
        return record.put("agent", opened == null ? JSONObject.NULL : new JSONObject().put("tag", opened.tag)
            .put("command", new JSONArray(opened.command))
            .put("openedAt", opened.openedAtEpochMs));
    }

    /** Whether the API opened every pane of {@code window}. */
    private static boolean owned(@NonNull TrmxPanes.Window window) {
        for (TrmxPanes.Pane pane : window.panes) {
            if (pane.shell == null || !AgentPaneRegistry.getInstance().isOwned(pane.shell.mHandle)) return false;
        }
        return true;
    }

    @Nullable
    private static String nameOf(@NonNull TrmxPanes desktop, int workspace) {
        for (TrmxPanes.Workspace each : desktop.workspaces()) if (each.number == workspace) return each.name;
        return null;
    }

    /** Drops what was opened through the API and has since ended, whoever closed it. */
    private static void forgetEndedShells(@NonNull TerminalHost host) {
        if (host.service() == null) return;
        List<String> live = new ArrayList<>();
        for (com.termux.shared.termux.shell.command.runner.terminal.TermuxSession termuxSession
                : host.service().getTermuxSessions()) {
            TerminalSession shell = termuxSession.getTerminalSession();
            if (shell != null) live.add(shell.mHandle);
        }
        AgentPaneRegistry.getInstance().prune(live);
    }

    // ---- arguments and refusals ----

    /** {@code key}'s text, trimmed; null when it is missing or empty. A number is read as its digits. */
    @Nullable
    private static String text(@NonNull JSONObject arguments, @NonNull String key) {
        Object raw = arguments.opt(key);
        if (raw == null || raw == JSONObject.NULL) return null;
        String text = String.valueOf(raw).trim();
        return text.isEmpty() ? null : text;
    }

    @NonNull
    private static Object orNull(@Nullable String text) {
        return text == null ? JSONObject.NULL : text;
    }

    /** A Workspace's number; null on Home and the display, which have none. */
    @NonNull
    private static Object number(int workspace) {
        return workspace <= 0 ? JSONObject.NULL : workspace;
    }

    @NonNull
    private static JSONObject bad(@NonNull String message) {
        return error(400, "bad_request", message);
    }

    @NonNull
    private static JSONObject missingId() {
        return bad("Missing 'id'");
    }

    /** No such pane; or a terminal that is no pane (a Terminal widget's, a scratchpad's), which has no place to tell. */
    @NonNull
    static JSONObject paneNotFound(@NonNull TerminalHost host, @NonNull String id) {
        if (!isNumber(id) && host.findPaneById(id) != null) {
            return error(409, "pane_not_shown", "That terminal is not in any window: it is a widget's or a scratchpad's");
        }
        return error(404, "pane_not_found", "No pane with id " + id + "; launcherctl pane list shows them");
    }

    @NonNull
    private static JSONObject windowNotFound(@NonNull String id) {
        return error(404, "window_not_found", "No window with id " + id + "; launcherctl window list shows them");
    }

    @NonNull
    private static JSONObject workspaceNotFound(@NonNull TrmxPanes desktop, @NonNull String asked) {
        int count = desktop.workspaces().size();
        return error(404, "workspace_not_found", "No Workspace " + asked + ": there "
            + (count == 0 ? "are none" : count == 1 ? "is 1" : "are " + count) + "; launcherctl workspace list shows them");
    }
}
