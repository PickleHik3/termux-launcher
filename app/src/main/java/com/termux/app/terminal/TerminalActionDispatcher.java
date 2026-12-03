package com.termux.app.terminal;

import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.LauncherAppLauncher;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherRankingEngine;
import com.termux.app.launcher.data.LauncherUsageStatsStore;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.launcherctl.LauncherToolRegistry;
import com.termux.shared.logger.Logger;
import com.termux.terminal.TerminalContent;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalRenderMetrics;
import com.termux.view.TerminalView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Executes registry-registered terminal hierarchy actions against the live
 * {@link TerminalHost}.
 *
 * <p>Terminal actions differ from the other tools in {@link LauncherToolRegistry}:
 * most need a foreground Activity and must run on the main thread, while callers
 * may arrive on arbitrary background threads. This class is the single seam
 * between the two.
 *
 * <p>The host is held weakly and attached from {@code onResume} to {@code onDestroy} —
 * it survives {@code onStop}/{@code onStart} cycles, so a backgrounded Activity that is
 * merely stopped (not finishing, not destroyed) stays reachable. Two independent questions
 * decide whether a call goes through: whether a host is attached at all
 * ({@link #isAttached}, backed by {@link TerminalHost#isHostAlive()} — false once the
 * Activity is finishing or destroyed, true across a plain stop), and whether it is actually
 * on screen ({@link TerminalHost#isVisible()} — true only between {@code onStart} and
 * {@code onStop}). A destroyed/absent host always answers {@code 409 activity_not_running}
 * — silence would leave an agent unable to tell "did nothing" from "could not act". A host
 * that is alive but not visible answers the same 409 for every tool that touches on-screen
 * chrome (a picker, a toast, a page switch — meaningless or misleading with nobody looking),
 * but the small set of pane routes in {@link #backgroundSafe} — the ones a shell-driven agent
 * uses to open, list, focus, read, write and close a pane of its own — run regardless, since
 * they only touch session/view state and never bring the app to the Android foreground
 * themselves. See {@code docs/en/LauncherCtl_API.md#panes} for the caller-facing contract.
 */
public final class TerminalActionDispatcher {

    private static final String LOG_TAG = "TerminalActionDispatcher";

    /** Upper bound on how long a caller thread waits for the main thread. */
    private static final long MAIN_THREAD_TIMEOUT_MS = 5_000L;

    /** Minimum fuzzy score for {@code app.launch}, matching the suggestion bar. */
    private static final int APP_MATCH_TOLERANCE = 70;

    public static final String TOOL_TERMINAL_STATE = "terminal.state";
    public static final String TOOL_WORKSPACE_SAVE = "workspace.save";
    public static final String TOOL_WORKSPACE_LOAD = "workspace.load";
    public static final String TOOL_WORKSPACE_LIST = "workspace.list";
    public static final String TOOL_WORKSPACE_DELETE = "workspace.delete";
    public static final String TOOL_WORKSPACE_PICKER = "workspace.picker";
    public static final String TOOL_WORKSPACE_SAVE_PROMPT = "workspace.save_prompt";
    public static final String TOOL_TERMINAL_TOGGLE_SCRATCHPAD = "terminal.toggle_scratchpad";
    public static final String TOOL_EXTRA_KEYS_EDIT = "extrakeys.edit";
    public static final String TOOL_PANE_SPLIT_VERTICAL = "pane.split_vertical";
    public static final String TOOL_PANE_SPLIT_HORIZONTAL = "pane.split_horizontal";
    public static final String TOOL_PANE_FOCUS_DIRECTION = "pane.focus_direction";
    public static final String TOOL_PANE_RESIZE = "pane.resize";
    public static final String TOOL_PANE_KILL_FOCUSED = "pane.kill_focused";
    public static final String TOOL_PANE_LAYOUT = "pane.layout";
    public static final String TOOL_PANE_EQUALIZE = "pane.equalize";
    public static final String TOOL_PANE_ROTATE = "pane.rotate";
    public static final String TOOL_PANE_MOVE_TO_EDGE = "pane.move_to_edge";
    public static final String TOOL_PANE_NEXT_LAYOUT = "pane.next_layout";
    public static final String TOOL_WALL_GO = "wall.go";
    public static final String TOOL_WALL_WIDGETS = "wall.widgets";
    public static final String TOOL_WALL_TERMINAL = "wall.terminal";
    public static final String TOOL_WALL_DISPLAY = "wall.display";
    public static final String TOOL_WALL_ASSISTANT = "wall.assistant";
    public static final String TOOL_MOUSE_TOGGLE = "mouse.toggle";
    public static final String TOOL_PANE_SPLIT = "pane.split";
    /** Panes opened and driven through the local API (agents, scripts); see AgentPaneRegistry. */
    public static final String TOOL_PANE_OPEN = "pane.open";
    public static final String TOOL_PANE_ROOT_SHELL = "pane.root_shell";
    public static final String TOOL_DEVICE_RESTART = "device.restart";
    public static final String TOOL_DEVICE_RESTART_RECOVERY = "device.restart_recovery";
    public static final String TOOL_DEVICE_RESTART_BOOTLOADER = "device.restart_bootloader";
    public static final String TOOL_PANE_LIST = "pane.list";
    public static final String TOOL_PANE_FOCUS = "pane.focus";
    public static final String TOOL_PANE_CLOSE = "pane.close";
    public static final String TOOL_PANE_WRITE = "pane.write";
    public static final String TOOL_PANE_READ = "pane.read";
    /**
     * A whole new window (not a split) opened and driven through the local API, the same way
     * {@link #TOOL_PANE_OPEN} opens a pane; ownership is the same {@link AgentPaneRegistry}. Not
     * to be confused with {@link #TOOL_WINDOW_NEW}, the window strip's own + (Ctrl+Alt+C): that
     * one starts a plain shell for the person in front of the screen and needs the Activity
     * visible; this one runs a given command for a script and works with another app in front.
     */
    public static final String TOOL_WINDOW_OPEN = "window.open";
    /**
     * Resize a pane the API opened to a share of its split, or to a number of columns or rows
     * ({@code POST /v1/panes/{id}/resize}). Not {@link #TOOL_PANE_RESIZE}, the resize keys' tool,
     * which nudges the focused pane's divider by a step in a direction.
     */
    public static final String TOOL_PANE_SET_SIZE = "pane.set_size";
    /** A text field inside a pane's program took or lost focus: the keyboard follows it. */
    public static final String TOOL_PANE_TEXT_FIELD = "pane.text_field";
    private final PaneTextFieldPolicy textFields = new PaneTextFieldPolicy();
    /** Bring a window of the current session up by id ({@code POST /v1/windows/{id}/focus}). */
    public static final String TOOL_WINDOW_FOCUS = "window.focus";
    /**
     * Close a window the API opened, by id ({@code POST /v1/windows/{id}/close}). Not
     * {@link #TOOL_WINDOW_CLOSE}, the close key's tool, which closes whichever window is on screen.
     */
    public static final String TOOL_WINDOW_CLOSE_BY_ID = "window.close_by_id";
    /**
     * One pane of the current session by id, with its window ({@code GET /v1/panes/{id}}): how
     * {@code launcherctl pane current} tells a program where it runs and how big its pane is.
     * Read-only like {@link #TOOL_PANE_LIST}, so it reaches every pane, owned or not.
     */
    public static final String TOOL_PANE_INFO = "pane.info";
    /**
     * What this launcher's pane API can do beyond opening, listing and driving panes, listed by
     * {@code pane.list} so a caller can tell an older launcher (no list at all) from this one.
     * {@code wait} and {@code print-id} belong to the local API server ({@code POST
     * /v1/panes/{id}/wait}, {@code "print":"id"} on an open) and are listed here because this is
     * the list callers read.
     */
    static final String[] PANE_API_FEATURES =
        {"placement", "resize", "geometry", "windows", "info", "wait", "print-id"};
    public static final String TOOL_AGENT_STATUS = "agent.status";
    public static final String TOOL_AGENT_SESSION = "agent.session";
    /**
     * The signals a program sends around the terminal — a shade notification, the progress ring,
     * the clipboard — offered over the local API for processes that have no terminal to write the
     * escape into. Each runs the same {@link ShellSignals} method its escape does. They take an
     * optional {@code pane} to attribute to; without one, the current pane.
     */
    public static final String TOOL_SHELL_NOTIFY = "shell.notify";
    public static final String TOOL_SHELL_PROGRESS = "shell.progress";
    public static final String TOOL_CLIPBOARD_WRITE = "clipboard.write";
    public static final String TOOL_CLIPBOARD_READ = "clipboard.read";
    /** Most transcript lines one pane.read returns; enough to see a screen and its recent past. */
    static final int PANE_READ_MAX_LINES = 500;
    static final int PANE_READ_DEFAULT_LINES = 60;
    /** Most bytes one pane.write may type; a paste, not a file transfer. */
    static final int PANE_WRITE_MAX_BYTES = 16 * 1024;
    public static final String TOOL_PANE_TOGGLE_FLOAT = "pane.toggle_float";
    public static final String TOOL_WINDOW_NEW = "window.new";
    public static final String TOOL_WINDOW_CLOSE = "window.close";
    public static final String TOOL_WINDOW_NEXT = "window.next";
    public static final String TOOL_WINDOW_PREVIOUS = "window.previous";
    public static final String TOOL_SESSION_NEW = "session.new";
    public static final String TOOL_SESSION_BROWSER = "session.browser";
    public static final String TOOL_SESSION_PANEL = "session.panel";
    public static final String TOOL_SESSION_CLONE_CURRENT = "session.clone_current";
    public static final String TOOL_SESSION_NEXT = "session.next";
    public static final String TOOL_SESSION_PREVIOUS = "session.previous";
    public static final String TOOL_SESSION_CLOSE_CURRENT = "session.close_current";
    public static final String TOOL_TERMINAL_TOGGLE_SOFT_KEYBOARD = "terminal.toggle_soft_keyboard";
    public static final String TOOL_TERMINAL_TOGGLE_TOOLBAR = "terminal.toggle_toolbar";
    public static final String TOOL_TERMINAL_FONT_SIZE_INCREASE = "terminal.font_size_increase";
    public static final String TOOL_TERMINAL_FONT_SIZE_DECREASE = "terminal.font_size_decrease";
    public static final String TOOL_TERMINAL_FONT_SIZE_TOGGLE_COMPACT = "terminal.font_size_toggle_compact";
    public static final String TOOL_TERMINAL_SELECT_URL = "terminal.select_url";
    public static final String TOOL_TERMINAL_SELECT_AT_CURSOR = "terminal.select_at_cursor";
    public static final String TOOL_TERMINAL_SELECT_ALL = "terminal.select_all";
    public static final String TOOL_TERMINAL_HINTS = "terminal.hints";
    public static final String TOOL_TERMINAL_SEARCH_SCROLLBACK = "terminal.search_scrollback";
    public static final String TOOL_TERMINAL_SHARE_TRANSCRIPT = "terminal.share_transcript";
    public static final String TOOL_CLIPBOARD_PASTE = "clipboard.paste";
    public static final String TOOL_WINDOW_SELECT = "window.select";
    public static final String TOOL_WINDOW_MOVE = LauncherToolRegistry.TOOL_WINDOW_MOVE;
    public static final String TOOL_WINDOW_MOVE_LEFT = LauncherToolRegistry.TOOL_WINDOW_MOVE_LEFT;
    public static final String TOOL_WINDOW_MOVE_RIGHT = LauncherToolRegistry.TOOL_WINDOW_MOVE_RIGHT;
    public static final String TOOL_PANE_CONSUME = LauncherToolRegistry.TOOL_PANE_CONSUME;
    public static final String TOOL_PANE_EXPEL = LauncherToolRegistry.TOOL_PANE_EXPEL;
    public static final String TOOL_WINDOW_RENAME = "window.rename";
    public static final String TOOL_SESSION_RENAME = "session.rename";
    public static final String TOOL_SESSION_RENAME_AT_INDEX = "session.rename_at_index";
    public static final String TOOL_PANE_RENAME = "pane.rename";
    public static final String TOOL_TERMINAL_RESET = "terminal.reset";
    public static final String TOOL_KEYBOARD_CYCLE_LAYOUT = "keyboard.cycle_layout";
    public static final String TOOL_KEYBOARD_SELECT_LAYOUT = "keyboard.select_layout";
    public static final String TOOL_KEYBOARD_CYCLE_FORM = "keyboard.cycle_form";
    public static final String TOOL_KEYBOARD_SET_FORM = "keyboard.set_form";
    public static final String TOOL_KEYBOARD_SHOW = "keyboard.show";
    public static final String TOOL_KEYBOARD_HIDE = "keyboard.hide";
    public static final String TOOL_KEYBOARD_CLIPBOARD = "keyboard.clipboard";
    public static final String TOOL_KEYBOARD_TOGGLE_ENABLED = "keyboard.toggle_enabled";
    public static final String TOOL_VOICE_DICTATE = "voice.dictate";
    public static final String TOOL_MINIMAL_TOGGLE = "minimal.toggle";
    public static final String TOOL_APPEARANCE_SET_WALLPAPER = "appearance.set_wallpaper";
    public static final String TOOL_APPEARANCE_TOGGLE_WALLPAPER = "appearance.toggle_wallpaper";
    public static final String TOOL_TERMINAL_JUMP_PREVIOUS_PROMPT = "terminal.jump_previous_prompt";
    public static final String TOOL_TERMINAL_JUMP_NEXT_PROMPT = "terminal.jump_next_prompt";
    public static final String TOOL_APPEARANCE_TOGGLE_CURSOR_TRAIL = "appearance.toggle_cursor_trail";
    public static final String TOOL_APPEARANCE_SURFACE_EDITOR = "appearance.surface_editor";
    /** Legacy alias from when the surface editor was called the glass lab; scripts may still call it. */
    public static final String TOOL_APPEARANCE_GLASS_LAB_LEGACY = "appearance.glass_lab";
    public static final String TOOL_APP_OPEN_SETTINGS = "app.open_settings";
    public static final String TOOL_APP_OPEN_HELP = "app.open_help";
    public static final String TOOL_APP_OPEN_LOOK_AND_FEEL = "app.open_look_and_feel";
    public static final String TOOL_APP_OPEN_APPS_BAR = "app.open_apps_bar";
    public static final String TOOL_APP_COMMAND_PALETTE = "app.command_palette";
    public static final String TOOL_APP_PAGE_SWITCHER = "app.page_switcher";
    public static final String TOOL_APP_LAUNCH = "app.launch";
    public static final String TOOL_CONTACT_OPEN = "contact.open";
    public static final String TOOL_APP_KEY_INSPECTOR = "app.key_inspector";
    public static final String TOOL_APP_OPEN_DRAWER = "app.open_drawer";
    public static final String TOOL_APP_OPEN_APP_DRAWER = "app.open_app_drawer";
    public static final String TOOL_APP_CLOSE_DRAWER = "app.close_drawer";
    public static final String TOOL_TERMINAL_ACTION_SHEET = "terminal.action_sheet";
    public static final String TOOL_SESSION_ACTIVATE_BY_INDEX = "session.activate_by_index";
    public static final String TOOL_WINDOW_RENAME_PROMPT = "window.rename_prompt";
    public static final String TOOL_SESSION_RENAME_PROMPT = "session.rename_prompt";
    public static final String TOOL_PANE_RENAME_PROMPT = "pane.rename_prompt";
    public static final String TOOL_TERMINAL_SHARE_SELECTED = "terminal.share_selected";
    public static final String TOOL_CLIPBOARD_COPY_SELECTED = "clipboard.copy_selected";
    public static final String TOOL_FONTS_PICK = "fonts.pick";
    public static final String TOOL_FONTS_INSTALL = "fonts.install";

    private static final TerminalActionDispatcher INSTANCE = new TerminalActionDispatcher();

    @NonNull
    private final AtomicReference<WeakReference<TerminalHost>> hostRef =
        new AtomicReference<>(new WeakReference<>(null));

    private TerminalActionDispatcher() {
    }

    @NonNull
    public static TerminalActionDispatcher getInstance() {
        return INSTANCE;
    }

    /** Called from {@code TermuxActivity.onResume()}. */
    public void attach(@NonNull TerminalHost host) {
        hostRef.set(new WeakReference<>(host));
    }

    /**
     * Called from {@code TermuxActivity.onDestroy()} only — a plain {@code onStop()} leaves
     * the host attached, since {@link #isHostAlive} still says yes and the background-safe
     * pane routes need to keep reaching it. Ignores the call when a different host has
     * already attached, so an old activity's teardown cannot detach its replacement during
     * recreation.
     */
    public void detach(@NonNull TerminalHost host) {
        WeakReference<TerminalHost> current = hostRef.get();
        TerminalHost attached = current == null ? null : current.get();
        if (attached == null || attached == host) {
            hostRef.set(new WeakReference<>(null));
        }
    }

    /**
     * Re-dresses the attached host's chrome from the stored Look, on the main thread, after a
     * Look write from outside the editor ({@code launcherctl look}). Does not wait for it; with no
     * live host there is nothing on screen to re-dress and the next start reads the Look anyway.
     */
    public void redressChrome() {
        if (currentHost() == null) return;
        new Handler(Looper.getMainLooper()).post(() -> {
            TerminalHost host = currentHost();
            if (host != null) host.redressChrome();
        });
    }

    /** Whether a live host is attached, regardless of whether it is currently visible. */
    public boolean isAttached() {
        return currentHost() != null;
    }

    /**
     * Called from {@link TermuxTerminalSessionActivityClient#onSessionFinished}, for every
     * session, not just ones a caller might have held the keyboard for — cheaper than asking
     * first. If {@code session} was holding the in-app keyboard down via
     * {@code keyboard.hide --hold}, nothing will ever call {@code keyboard.show} for it now that
     * it is gone, so this shows the keyboard itself rather than leaving it stuck down.
     */
    public void onSessionFinished(@NonNull TerminalSession session) {
        TerminalHost host = currentHost();
        // A field of the pane that raised the keyboard is gone with it: its end reaches the owner
        // (a park for it is forgotten; a keyboard you claimed stays).
        if (textFields.ended(session.mHandle) == PaneTextFieldPolicy.Action.LOWER && host != null)
            host.fieldLetKeyboardGo();
        if (!KeyboardHoldTracker.getInstance().releaseOnSessionFinished(session.mHandle)) return;
        if (host != null) host.showInAppKeyboard(true);
    }

    /**
     * Terminal actions that do not need the Activity on screen: the pane routes an agent in a
     * shell drives through the local API. Each only touches session/view state — opening,
     * listing, focusing, resizing, reading, writing or closing a pane, and opening, focusing or
     * closing a window — and never calls anything that
     * would bring the app to the Android foreground (no {@code startActivity}, no
     * {@code moveTaskToFront}), so running one while the Activity is merely stopped cannot
     * steal focus from whatever the user is actually looking at. Every other handled tool
     * touches on-screen chrome directly (a picker, a toast, a page switch) and still requires
     * {@link TerminalHost#isVisible()}.
     */
    private static boolean backgroundSafe(@NonNull String toolName) {
        switch (toolName) {
            case TOOL_PANE_OPEN:
            case TOOL_PANE_LIST:
            case TOOL_PANE_FOCUS:
            case TOOL_PANE_CLOSE:
            case TOOL_PANE_WRITE:
            case TOOL_PANE_READ:
            case TOOL_WINDOW_OPEN:
            case TOOL_PANE_SET_SIZE:
            case TOOL_WINDOW_FOCUS:
            case TOOL_WINDOW_CLOSE_BY_ID:
            case TOOL_PANE_INFO:
            // The signals decide for themselves what a stopped launcher may do: a notification
            // goes to the shade precisely when nobody is looking, a progress report is state on
            // the shell for the chip to read when the terminal is next seen, and the clipboard
            // refuses with its own code rather than the generic one.
            case TOOL_SHELL_NOTIFY:
            case TOOL_SHELL_PROGRESS:
            case TOOL_CLIPBOARD_WRITE:
            case TOOL_CLIPBOARD_READ:
                return true;
            default:
                return false;
        }
    }

    /** Whether {@code toolName} is a terminal action handled by this dispatcher. */
    public static boolean handles(@Nullable String toolName) {
        if (toolName == null) return false;
        // The tools only the Terl desktop runs (#439) all arrive here and go to it first.
        if (LauncherToolRegistry.isTerlOnlyTool(toolName)) return true;
        switch (toolName) {
            // The tiling desktop's own (#420, #421): it answers them before the switch below.
            case LauncherToolRegistry.TOOL_WORKSPACE_LAYOUT_TOGGLE:
            case LauncherToolRegistry.TOOL_WINDOW_FLOAT:
            case LauncherToolRegistry.TOOL_WINDOW_PIN:
            case TOOL_TERMINAL_STATE:
            case TOOL_WORKSPACE_SAVE:
            case TOOL_WORKSPACE_LOAD:
            case TOOL_WORKSPACE_LIST:
            case TOOL_WORKSPACE_DELETE:
            case TOOL_WORKSPACE_PICKER:
            case TOOL_WORKSPACE_SAVE_PROMPT:
            case TOOL_TERMINAL_TOGGLE_SCRATCHPAD:
            case TOOL_EXTRA_KEYS_EDIT:
            case TOOL_PANE_SPLIT_VERTICAL:
            case TOOL_PANE_SPLIT_HORIZONTAL:
            case TOOL_PANE_SPLIT:
            case TOOL_PANE_FOCUS_DIRECTION:
            case TOOL_PANE_RESIZE:
            case TOOL_PANE_KILL_FOCUSED:
            case TOOL_PANE_LAYOUT:
            case TOOL_PANE_EQUALIZE:
            case TOOL_PANE_ROTATE:
            case TOOL_PANE_MOVE_TO_EDGE:
            case TOOL_PANE_NEXT_LAYOUT:
            case TOOL_WALL_GO:
            case TOOL_WALL_WIDGETS:
            case TOOL_WALL_TERMINAL:
            case TOOL_WALL_DISPLAY:
            case TOOL_WALL_ASSISTANT:
            case TOOL_MOUSE_TOGGLE:
            case TOOL_PANE_TOGGLE_FLOAT:
            case TOOL_PANE_OPEN:
            case TOOL_PANE_LIST:
            case TOOL_PANE_FOCUS:
            case TOOL_PANE_CLOSE:
            case TOOL_PANE_WRITE:
            case TOOL_PANE_READ:
            case TOOL_WINDOW_OPEN:
            case TOOL_PANE_TEXT_FIELD:
            case TOOL_PANE_SET_SIZE:
            case TOOL_WINDOW_FOCUS:
            case TOOL_WINDOW_CLOSE_BY_ID:
            case TOOL_PANE_INFO:
            case TOOL_AGENT_STATUS:
            case TOOL_AGENT_SESSION:
            case TOOL_WINDOW_NEW:
            case TOOL_WINDOW_CLOSE:
            case TOOL_WINDOW_NEXT:
            case TOOL_WINDOW_PREVIOUS:
            case TOOL_SESSION_NEW:
            case TOOL_SESSION_BROWSER:
            case TOOL_SESSION_PANEL:
            case TOOL_SESSION_CLONE_CURRENT:
            case TOOL_SESSION_NEXT:
            case TOOL_SESSION_PREVIOUS:
            case TOOL_SESSION_CLOSE_CURRENT:
            case TOOL_TERMINAL_TOGGLE_SOFT_KEYBOARD:
            case TOOL_KEYBOARD_CYCLE_LAYOUT:
            case TOOL_KEYBOARD_SELECT_LAYOUT:
            case TOOL_KEYBOARD_CYCLE_FORM:
            case TOOL_KEYBOARD_SET_FORM:
            case TOOL_KEYBOARD_SHOW:
            case TOOL_KEYBOARD_HIDE:
            case TOOL_KEYBOARD_CLIPBOARD:
            case TOOL_KEYBOARD_TOGGLE_ENABLED:
            case TOOL_VOICE_DICTATE:
            case TOOL_MINIMAL_TOGGLE:
            case TOOL_TERMINAL_TOGGLE_TOOLBAR:
            case TOOL_TERMINAL_FONT_SIZE_INCREASE:
            case TOOL_TERMINAL_FONT_SIZE_DECREASE:
            case TOOL_TERMINAL_FONT_SIZE_TOGGLE_COMPACT:
            case TOOL_TERMINAL_SELECT_URL:
            case TOOL_TERMINAL_SELECT_AT_CURSOR:
            case TOOL_TERMINAL_SELECT_ALL:
            case TOOL_TERMINAL_HINTS:
            case TOOL_TERMINAL_SEARCH_SCROLLBACK:
            case TOOL_TERMINAL_SHARE_TRANSCRIPT:
            case TOOL_CLIPBOARD_PASTE:
            case TOOL_WINDOW_SELECT:
            case TOOL_WINDOW_MOVE:
            case TOOL_WINDOW_MOVE_LEFT:
            case TOOL_WINDOW_MOVE_RIGHT:
            case TOOL_PANE_CONSUME:
            case TOOL_PANE_EXPEL:
            case TOOL_WINDOW_RENAME:
            case TOOL_SESSION_RENAME:
            case TOOL_PANE_RENAME:
            case TOOL_SESSION_RENAME_AT_INDEX:
            case TOOL_TERMINAL_RESET:
            case TOOL_APPEARANCE_SET_WALLPAPER:
            case TOOL_TERMINAL_JUMP_PREVIOUS_PROMPT:
            case TOOL_TERMINAL_JUMP_NEXT_PROMPT:
            case TOOL_APPEARANCE_TOGGLE_WALLPAPER:
            case TOOL_APPEARANCE_TOGGLE_CURSOR_TRAIL:
            case TOOL_APPEARANCE_SURFACE_EDITOR:
            case TOOL_APPEARANCE_GLASS_LAB_LEGACY:
            case TOOL_APP_OPEN_SETTINGS:
            case TOOL_APP_OPEN_HELP:
            case TOOL_APP_OPEN_LOOK_AND_FEEL:
            case TOOL_APP_OPEN_APPS_BAR:
            case TOOL_APP_COMMAND_PALETTE:
            case TOOL_APP_PAGE_SWITCHER:
            case TOOL_APP_LAUNCH:
            case TOOL_CONTACT_OPEN:
            case TOOL_APP_KEY_INSPECTOR:
            case TOOL_APP_OPEN_APP_DRAWER:
            case TOOL_APP_OPEN_DRAWER:
            case TOOL_APP_CLOSE_DRAWER:
            case TOOL_TERMINAL_ACTION_SHEET:
            case TOOL_SESSION_ACTIVATE_BY_INDEX:
            case TOOL_WINDOW_RENAME_PROMPT:
            case TOOL_SESSION_RENAME_PROMPT:
            case TOOL_PANE_RENAME_PROMPT:
            case TOOL_TERMINAL_SHARE_SELECTED:
            case TOOL_CLIPBOARD_COPY_SELECTED:
            case TOOL_FONTS_PICK:
            case TOOL_FONTS_INSTALL:
            case TOOL_SHELL_NOTIFY:
            case TOOL_SHELL_PROGRESS:
            case TOOL_CLIPBOARD_WRITE:
            case TOOL_CLIPBOARD_READ:
            case TOOL_PANE_ROOT_SHELL:
            case TOOL_DEVICE_RESTART:
            case TOOL_DEVICE_RESTART_RECOVERY:
            case TOOL_DEVICE_RESTART_BOOTLOADER:
                return true;
            default:
                return false;
        }
    }

    /**
     * Snapshot of the conditions an {@link LauncherToolRegistry.AvailabilityPredicate}
     * may inspect. Returns an all-false context when nothing is attached, so a
     * caller asking about availability while backgrounded gets "unavailable"
     * rather than an exception.
     */
    @NonNull
    public LauncherToolRegistry.ActionContext actionContext() {
        TerminalHost host = currentHost();
        final boolean splits = host != null && host.isSplitPanesEnabled();
        final boolean session = host != null && host.currentSession() != null;
        final boolean selection = host != null && hasSelectedText(host);
        final boolean inAppKeyboard = host != null && host.isInAppKeyboardEnabled();
        final boolean terl = host != null && host.isTerlDesktopOn();
        return new LauncherToolRegistry.ActionContext() {
            @Override
            public boolean isSplitPanesEnabled() {
                return splits;
            }

            @Override
            public boolean hasCurrentSession() {
                return session;
            }

            @Override
            public boolean hasSelectedText() {
                return selection;
            }

            @Override
            public boolean isInAppKeyboardEnabled() {
                return inAppKeyboard;
            }

            @Override
            public boolean isTerlDesktopEnabled() {
                return terl;
            }
        };
    }

    /**
     * The keyboard type the place on screen resolves to, for a caller that wants to show it — the
     * palette marks the row for it. Docked while nothing is attached, which is what an install
     * that has never chosen resolves to anyway.
     */
    @NonNull
    public KeyboardForm keyboardForm() {
        TerminalHost host = currentHost();
        return host == null ? KeyboardForm.DOCKED : host.keyboardForm();
    }

    private static boolean hasSelectedText(@NonNull TerminalHost host) {
        com.termux.view.TerminalView view = host.focusedView();
        if (view == null) return false;
        String selected = view.getStoredSelectedText();
        return selected != null && !selected.isEmpty();
    }

    @Nullable
    private TerminalHost currentHost() {
        WeakReference<TerminalHost> ref = hostRef.get();
        TerminalHost host = ref == null ? null : ref.get();
        if (host == null || !host.isHostAlive()) {
            return null;
        }
        return host;
    }

    /**
     * Runs a terminal action on the main thread and returns a result envelope in
     * the {@code {"ok":…, "_statusCode":…}} shape that
     * {@code LauncherCtlApiServer.wrapExecutionResult} consumes.
     *
     * <p>Safe to call from any thread. Never throws for an unknown tool or a
     * missing Activity; both come back as error envelopes.
     */
    @NonNull
    public JSONObject execute(@NonNull String toolName, @NonNull JSONObject arguments) {
        if (!handles(toolName)) {
            return error(501, "not_implemented", "Not a terminal action: " + toolName);
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return executeOnMainThread(toolName, arguments);
        }

        final AtomicReference<JSONObject> result = new AtomicReference<>(null);
        final CountDownLatch latch = new CountDownLatch(1);
        boolean posted = new Handler(Looper.getMainLooper()).post(() -> {
            try {
                result.set(executeOnMainThread(toolName, arguments));
            } catch (Throwable t) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Terminal action '" + toolName + "' failed", t);
                result.set(error(500, "execution_failed", String.valueOf(t.getMessage())));
            } finally {
                latch.countDown();
            }
        });
        if (!posted) {
            return error(503, "unavailable", "Main thread is not accepting work");
        }

        try {
            if (!latch.await(MAIN_THREAD_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                return error(504, "timeout",
                    "Terminal action '" + toolName + "' did not complete within "
                        + MAIN_THREAD_TIMEOUT_MS + "ms");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return error(503, "interrupted", "Interrupted while waiting for the main thread");
        }

        JSONObject completed = result.get();
        return completed != null ? completed : error(500, "execution_failed", "Terminal action returned nothing");
    }

    /**
     * Runs the action and, when it worked, lets the UI say which action that was. Every caller —
     * an extra key, a space-bar swipe, a key binding, the palette, the agent — arrives here, so
     * this is the one place the hint can be raised without each entry point remembering to.
     */
    @NonNull
    private JSONObject executeOnMainThread(@NonNull String toolName, @NonNull JSONObject arguments) {
        JSONObject result = executeOnMainThreadInternal(toolName, arguments);
        if (result != null && result.optBoolean("ok", false)) {
            TerminalHost host = currentHost();
            // Not shown while merely stopped: a hint is an on-screen toast, and popping one for
            // nobody to see is exactly the kind of hidden-UI work a background pane call must not
            // do — see backgroundSafe and the class doc.
            if (host != null && host.isVisible()) host.showTerminalActionHint(toolName);
        }
        return result;
    }

    @NonNull
    private JSONObject executeOnMainThreadInternal(@NonNull String toolName,
                                                   @NonNull JSONObject arguments) {
        TerminalHost host = currentHost();
        if (host == null) {
            return error(409, "activity_not_running",
                "The terminal UI is not in the foreground, so '" + toolName + "' cannot run");
        }
        if (!host.isVisible() && !backgroundSafe(toolName)) {
            return error(409, "activity_not_running",
                "The terminal is not in the foreground, so '" + toolName + "' cannot run");
        }
        // With the tiling desktop on, its windows answer the window and session tools (#418).
        if (host.tilingDesktopRunsTool(toolName)) return ok();
        // Under the Terl desktop a window move that the desktop declined (Home in front) is not
        // v1's: say so rather than moving a v1 window nobody sees.
        if (host.isTerlDesktopOn() && (LauncherToolRegistry.TOOL_WINDOW_MOVE_LEFT.equals(toolName)
            || LauncherToolRegistry.TOOL_WINDOW_MOVE_RIGHT.equals(toolName)))
            return error(409, "not_applicable", "Nothing to move: no tiled window is focused on a Workspace");

        try {
            switch (toolName) {
                case TOOL_TERMINAL_STATE:
                    if (arguments.optBoolean("resetPerformance", false)) {
                        host.resetTerminalPerformanceMetrics();
                    }
                    return buildState(host);

                case TOOL_WORKSPACE_SAVE: {
                    if (!arguments.has("name")) return error(400, "bad_request", "Missing 'name'");
                    TerminalWorkspace workspace = host.saveWorkspace(arguments.optString("name", ""),
                        arguments.optBoolean("overwrite", false));
                    return ok().put("name", workspace.name)
                        .put("sessions", workspace.sessions.size())
                        .put("panes", workspace.paneCount())
                        .put("commandsCaptured", workspace.commandCount());
                }
                case TOOL_WORKSPACE_LOAD: {
                    if (!arguments.has("name")) return error(400, "bad_request", "Missing 'name'");
                    String mode = arguments.optString("mode", "append");
                    if (!"append".equals(mode) && !"replace".equals(mode))
                        return error(400, "bad_request", "Invalid 'mode'; expected append or replace");
                    TerminalWorkspace.LoadResult result = host.loadWorkspace(
                        arguments.optString("name", ""), "replace".equals(mode));
                    return ok().put("name", arguments.optString("name", "").trim())
                        .put("mode", mode)
                        .put("sessions", result.sessions)
                        .put("windows", result.windows)
                        .put("panes", result.panes)
                        .put("commandsRun", result.commandsRun);
                }
                case TOOL_WORKSPACE_LIST: {
                    JSONArray entries = new JSONArray();
                    for (TerminalWorkspaceStore.Entry entry : host.listWorkspaces()) {
                        entries.put(new JSONObject().put("name", entry.name)
                            .put("modifiedAtEpochMs", entry.modifiedAtEpochMs)
                            .put("sizeBytes", entry.sizeBytes));
                    }
                    return ok().put("count", entries.length()).put("workspaces", entries);
                }
                case TOOL_WORKSPACE_DELETE:
                    if (!arguments.has("name")) return error(400, "bad_request", "Missing 'name'");
                    String deletedName = TerminalWorkspaceStore.validateName(arguments.optString("name", ""));
                    host.deleteWorkspace(deletedName);
                    return ok().put("name", deletedName).put("deleted", true);

                case TOOL_PANE_SPLIT_VERTICAL:
                    return doSplit(host, LinearLayout.HORIZONTAL, "vertical");
                case TOOL_PANE_SPLIT_HORIZONTAL:
                    return doSplit(host, LinearLayout.VERTICAL, "horizontal");
                case TOOL_PANE_SPLIT: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    host.splitCurrentPaneAuto();
                    return ok().put("split", "auto");
                }

                case TOOL_PANE_FOCUS_DIRECTION: {
                    Integer keyCode = directionToKeyCode(arguments.optString("direction", ""));
                    if (keyCode == null) return badDirection();
                    return ok().put("handled", host.focusPaneDirection(keyCode));
                }
                case TOOL_PANE_RESIZE: {
                    Integer keyCode = directionToKeyCode(arguments.optString("direction", ""));
                    if (keyCode == null) return badDirection();
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    return ok().put("handled", host.resizeActivePane(keyCode));
                }
                case TOOL_PANE_KILL_FOCUSED:
                    return ok().put("killed", host.killFocusedPane());

                case TOOL_PANE_LAYOUT: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    if (!arguments.has("layout")) return error(400, "bad_request", "Missing 'layout'");
                    String layout = arguments.optString("layout", "");
                    if (!isPaneLayout(layout)) {
                        return error(400, "bad_request",
                            "Invalid 'layout'; expected stack, grid, dwindle, tall, fat, horizontal, or vertical");
                    }
                    if (!host.applyPaneLayout(layout)) return noSession(toolName);
                    return ok().put("layout", layout);
                }
                case TOOL_WALL_GO: {
                    if (!arguments.has("page")) return error(400, "bad_request", "Missing 'page'");
                    String page = arguments.optString("page", "");
                    if (!host.goToWallPage(page)) {
                        return error(400, "bad_request",
                            "Invalid 'page'; expected widgets, terminal, display, left, or right,"
                                + " and the page must exist on this install");
                    }
                    return ok().put("page", page);
                }
                case TOOL_WALL_WIDGETS:
                case TOOL_WALL_TERMINAL:
                case TOOL_WALL_ASSISTANT:
                case TOOL_WALL_DISPLAY: {
                    String page = TOOL_WALL_WIDGETS.equals(toolName) ? "widgets"
                        : TOOL_WALL_DISPLAY.equals(toolName) ? "display"
                        : TOOL_WALL_ASSISTANT.equals(toolName) ? "assistant" : "terminal";
                    if (!host.goToWallPage(page)) {
                        return error(400, "bad_request", "That place is not on this install's wall");
                    }
                    return ok().put("page", page);
                }
                case TOOL_MOUSE_TOGGLE:
                    return ok().put("mouseMode", host.toggleMouseMode());
                case TOOL_PANE_NEXT_LAYOUT: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    if (!host.cyclePaneLayout()) return noSession(toolName);
                    return ok().put("layout", host.activePaneLayoutPolicy());
                }

                case TOOL_PANE_OPEN: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    List<String> command = new java.util.ArrayList<>();
                    Object rawCommand = arguments.opt("command");
                    if (rawCommand instanceof JSONArray) {
                        JSONArray array = (JSONArray) rawCommand;
                        for (int i = 0; i < array.length(); i++) {
                            if (!(array.get(i) instanceof String)) {
                                return error(400, "bad_request", "'command' must be an array of strings");
                            }
                            command.add(array.getString(i));
                        }
                    } else if (rawCommand instanceof String) {
                        // A command line rather than argv: hand it to sh so quoting and pipes work.
                        String line = ((String) rawCommand).trim();
                        if (!line.isEmpty()) {
                            command.add("sh");
                            command.add("-c");
                            command.add(line);
                        }
                    } else if (rawCommand != null && rawCommand != JSONObject.NULL) {
                        return error(400, "bad_request", "'command' must be a string or an array of strings");
                    }
                    String cwd = arguments.optString("cwd", "").trim();
                    String title = arguments.optString("title", "").trim();
                    boolean focus = arguments.optBoolean("focus", true);
                    JSONObject[] placementError = new JSONObject[1];
                    TerminalPaneController.PlacementRequest placement =
                        placementArgument(host, arguments, placementError);
                    if (placementError[0] != null) return placementError[0];
                    TerminalSession opened = host.openCommandPane(command,
                        cwd.isEmpty() ? null : cwd, title.isEmpty() ? null : title, focus, placement);
                    if (opened == null) {
                        return error(409, "pane_open_failed",
                            "No pane could be opened: there is no active terminal session, or the terminal limit is reached");
                    }
                    AgentPaneRegistry.getInstance().register(opened.mHandle,
                        arguments.optString("tag", "").trim(), command);
                    TerminalPaneController openedIn = host.paneController();
                    String layout = openedIn == null ? null
                        : openedIn.layoutPolicyOf(openedIn.windowOf(opened));
                    return ok().put("pane", paneRecord(host, opened))
                        .put("layout", layout == null ? JSONObject.NULL : layout);
                }
                case TOOL_PANE_ROOT_SHELL: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    if (!com.termux.privileged.PrivilegedBackendManager.getInstance().isRootActive()) {
                        return error(409, "root_unavailable",
                            "Root access is not available, so a root shell cannot be opened");
                    }
                    List<String> command = new java.util.ArrayList<>();
                    command.add("sh");
                    command.add("-c");
                    command.add(com.termux.privileged.RootShellCommand.line());
                    TerminalSession opened = host.openCommandPane(command, null, "root", true, null);
                    if (opened == null) {
                        return error(409, "pane_open_failed",
                            "No pane could be opened: there is no active terminal session, or the terminal limit is reached");
                    }
                    return ok().put("pane", paneRecord(host, opened));
                }
                case TOOL_DEVICE_RESTART:
                case TOOL_DEVICE_RESTART_RECOVERY:
                case TOOL_DEVICE_RESTART_BOOTLOADER: {
                    com.termux.privileged.PrivilegedBackendManager root =
                        com.termux.privileged.PrivilegedBackendManager.getInstance();
                    if (!root.isRootActive()) {
                        return error(409, "root_unavailable",
                            "Root access is not available, so the phone cannot be restarted");
                    }
                    // Not waited for: the restart takes the shell, and this process, down with it.
                    root.executeCommand(TOOL_DEVICE_RESTART.equals(toolName)
                        ? com.termux.privileged.RootSystemCommands.reboot()
                        : TOOL_DEVICE_RESTART_RECOVERY.equals(toolName)
                            ? com.termux.privileged.RootSystemCommands.rebootRecovery()
                            : com.termux.privileged.RootSystemCommands.rebootBootloader());
                    return ok();
                }
                case TOOL_WINDOW_OPEN: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    List<String> command = new java.util.ArrayList<>();
                    Object rawCommand = arguments.opt("command");
                    if (rawCommand instanceof JSONArray) {
                        JSONArray array = (JSONArray) rawCommand;
                        for (int i = 0; i < array.length(); i++) {
                            if (!(array.get(i) instanceof String)) {
                                return error(400, "bad_request", "'command' must be an array of strings");
                            }
                            command.add(array.getString(i));
                        }
                    } else if (rawCommand instanceof String) {
                        // A command line rather than argv: hand it to sh so quoting and pipes work.
                        String line = ((String) rawCommand).trim();
                        if (!line.isEmpty()) {
                            command.add("sh");
                            command.add("-c");
                            command.add(line);
                        }
                    } else if (rawCommand != null && rawCommand != JSONObject.NULL) {
                        return error(400, "bad_request", "'command' must be a string or an array of strings");
                    }
                    // Unlike pane.open, a window with nothing to run is not a useful primitive: a
                    // plain new window already exists as window.new (Ctrl+Alt+C / the strip's +).
                    if (command.isEmpty()) return error(400, "bad_request", "Missing 'command'");
                    String title = arguments.optString("title", "").trim();
                    String cwd = arguments.optString("cwd", "").trim();
                    boolean focus = arguments.optBoolean("focus", true);
                    TerminalSession opened = host.openCommandWindow(command, cwd.isEmpty() ? null : cwd,
                        title.isEmpty() ? null : title, focus);
                    if (opened == null) {
                        return error(409, "window_open_failed",
                            "No window could be opened: there is no active terminal session, the"
                                + " terminal limit is reached, or the window could never be given a size");
                    }
                    // Tagged like pane.open's, so pane.list finds the window's pane again (a
                    // Terminal=true Linux app's second tap).
                    AgentPaneRegistry.getInstance().register(opened.mHandle,
                        arguments.optString("tag", "").trim(), command);
                    int columns = 0, rows = 0;
                    if (opened.getEmulator() != null) {
                        columns = opened.getEmulator().mColumns;
                        rows = opened.getEmulator().mRows;
                    }
                    // Under Terl the ids are the stack's: what window list and window focus take.
                    TerlWindows terl = host.terlWindows();
                    if (terl != null) {
                        int index = terlIndexOfShell(terl, opened.mHandle);
                        return ok().put("id", opened.mHandle)
                            .put("pane", opened.mHandle)
                            .put("window", index)
                            .put("windowId", index < 0 ? JSONObject.NULL : terl.windows().get(index).id)
                            .put("columns", columns)
                            .put("rows", rows);
                    }
                    TerminalPaneController openedIn = host.paneController();
                    TerminalPaneController.Window openedWindow =
                        openedIn == null ? null : openedIn.windowOf(opened);
                    // "id" and "window" (its index) are the original shape; "pane" is the same id
                    // under the name the pane routes use, "windowId" what the window routes take.
                    return ok().put("id", opened.mHandle)
                        .put("pane", opened.mHandle)
                        .put("window", windowIndexOf(host, opened))
                        .put("windowId", openedWindow == null ? JSONObject.NULL : openedWindow.id)
                        .put("columns", columns)
                        .put("rows", rows);
                }
                case TOOL_PANE_LIST: {
                    if (host.terlWindows() != null) return terlPaneList(host, host.terlWindows());
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    TerminalPaneController controller = host.paneController();
                    JSONArray windows = new JSONArray();
                    List<String> live = new java.util.ArrayList<>();
                    List<TerminalPaneController.Window> sessionWindows = host.currentSessionWindows();
                    int windowIndex = 0;
                    for (TerminalPaneController.Window window : sessionWindows) {
                        JSONObject record = windowRecord(host, window, windowIndex);
                        JSONArray panes = new JSONArray();
                        if (controller != null) {
                            for (TerminalSession shell : controller.shellsOf(window)) {
                                live.add(shell.mHandle);
                                panes.put(paneRecord(host, shell));
                            }
                        }
                        record.put("panes", panes);
                        windows.put(record);
                        windowIndex++;
                    }
                    // Only the shells shown in this session are known here, so prune against every
                    // shell the service still runs instead — an agent's pane in another session
                    // must not be forgotten just because the user switched away from it.
                    if (host.service() != null) {
                        live.clear();
                        for (com.termux.shared.termux.shell.command.runner.terminal.TermuxSession termuxSession
                                : host.service().getTermuxSessions()) {
                            TerminalSession shell = termuxSession.getTerminalSession();
                            if (shell != null) live.add(shell.mHandle);
                        }
                        AgentPaneRegistry.getInstance().prune(live);
                    }
                    TerminalSession active = host.currentSession();
                    String layout = host.activePaneLayoutPolicy();
                    return ok().put("windows", windows)
                        .put("activePane", active == null ? JSONObject.NULL : active.mHandle)
                        .put("layout", layout == null ? JSONObject.NULL : layout)
                        .put("features", new JSONArray(java.util.Arrays.asList(PANE_API_FEATURES)));
                }
                case TOOL_PANE_INFO: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    TerminalSession target = paneArgument(host, arguments);
                    if (target == null) return paneNotFound(arguments);
                    TerminalPaneController controller = host.paneController();
                    TerminalPaneController.Window window =
                        controller == null ? null : controller.windowOf(target);
                    int index = window == null ? -1 : host.currentSessionWindows().indexOf(window);
                    // Like pane.list, which only shows the current session: a pane of another
                    // session has no window here to report.
                    if (index < 0) {
                        return error(404, "pane_not_found", "No pane with id "
                            + arguments.optString("id", "") + " in the current session");
                    }
                    String layout = controller.layoutPolicyOf(window);
                    return ok().put("pane", paneRecord(host, target))
                        .put("window", windowRecord(host, window, index))
                        .put("layout", layout == null ? JSONObject.NULL : layout);
                }
                case TOOL_PANE_TEXT_FIELD: {
                    // Any caller of any pane: it only moves the keyboard, and only for the pane
                    // that is focused and on screen.
                    TerminalSession target = paneArgument(host, arguments);
                    if (target == null) return paneNotFound(arguments);
                    if (!(arguments.opt("focused") instanceof Boolean))
                        return error(400, "bad_request", "'focused' must be true or false");
                    return ok().put("action", applyTextField(host, target, arguments.optBoolean("focused")));
                }
                case TOOL_PANE_SET_SIZE: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    TerminalSession target = paneArgument(host, arguments);
                    if (target == null) return paneNotFound(arguments);
                    JSONObject refused = requireOwned(target, toolName);
                    if (refused != null) return refused;
                    float size = Float.NaN;
                    int columns = 0, rows = 0;
                    if (isGiven(arguments, "size")) {
                        Double parsed = numberArgument(arguments.opt("size"));
                        if (parsed == null || !PanePlacementPolicy.isValidShare(parsed)) return badSize();
                        size = parsed.floatValue();
                    } else if (isGiven(arguments, "columns")) {
                        columns = cellsArgument(arguments.opt("columns"));
                        if (columns <= 0) return badCells("columns");
                    } else if (isGiven(arguments, "rows")) {
                        rows = cellsArgument(arguments.opt("rows"));
                        if (rows <= 0) return badCells("rows");
                    } else {
                        return error(400, "bad_request", "Missing 'size', 'columns' or 'rows'");
                    }
                    TerminalPaneController controller = host.paneController();
                    if (controller == null) return noSession(toolName);
                    if (controller.isFloating(target)) return paneNotTiled();
                    if (!controller.resizePane(target, size, columns, rows)) {
                        return error(409, "no_split", columns > 0
                            ? "That pane has no pane beside it to resize against"
                            : rows > 0 ? "That pane has no pane above or below it to resize against"
                            : "That pane is alone in its window, so there is nothing to resize against");
                    }
                    String layout = controller.layoutPolicyOf(controller.windowOf(target));
                    return ok().put("pane", paneRecord(host, target))
                        .put("layout", layout == null ? JSONObject.NULL : layout);
                }
                case TOOL_WINDOW_FOCUS: {
                    TerlWindows terl = host.terlWindows();
                    if (terl != null) {
                        int index = terlWindowArgument(terl, arguments);
                        if (index < 0) return windowNotFound(arguments);
                        TerlWindows.Window window = terl.windows().get(index);
                        if (!terl.focus(window.id)) return windowNotFound(arguments);
                        return ok().put("window", terlWindowRecord(host, terl.windows(), index));
                    }
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    TerminalPaneController controller = host.paneController();
                    TerminalPaneController.Window window = windowArgument(host, arguments);
                    List<TerminalPaneController.Window> sessionWindows = host.currentSessionWindows();
                    int index = window == null ? -1 : sessionWindows.indexOf(window);
                    if (controller == null || index < 0) return windowNotFound(arguments);
                    // With the launcher on screen the switch is the window strip's, travel and
                    // all; stopped, there is nobody to animate for, as with pane.focus.
                    if (host.isVisible()) {
                        host.selectWindow(host.rowIndexOf(index));
                    } else {
                        TerminalSession focused = controller.windowActiveSession(window);
                        if (focused != null) host.activateSessionInPanes(focused);
                    }
                    return ok().put("window", windowRecord(host, window, index));
                }
                case TOOL_WINDOW_CLOSE_BY_ID: {
                    TerlWindows terl = host.terlWindows();
                    if (terl != null) {
                        // Under Terl the id is the stack's window (or a pane in it); only a window
                        // window.open made closes. It leaves the stack now, its shell killed, even
                        // before the shell has a process; closed is said only once it has gone,
                        // and the window stays owned until then.
                        int index = terlWindowArgument(terl, arguments);
                        if (index < 0) return windowNotFound(arguments);
                        TerlWindows.Window window = terl.windows().get(index);
                        TerminalSession shell = window.shell;
                        if (shell == null || !AgentPaneRegistry.getInstance().isOwned(shell.mHandle)) {
                            return error(403, "not_owned",
                                "'" + toolName + "' only applies to windows opened through window.open");
                        }
                        if (!terl.close(window.id)) {
                            return error(409, "not_closed", "The window could not be closed");
                        }
                        AgentPaneRegistry.getInstance().forget(shell.mHandle);
                        return ok().put("id", window.id).put("closed", true).put("panes", 1);
                    }
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    TerminalPaneController controller = host.paneController();
                    TerminalPaneController.Window window = windowArgument(host, arguments);
                    if (controller == null || window == null) return windowNotFound(arguments);
                    if (!isWindowOwned(controller, window)) {
                        return error(403, "not_owned",
                            "'" + toolName + "' only applies to windows opened through window.open");
                    }
                    // Each pane goes the way pane.close sends it, and the window goes with its last
                    // one (onWindowEmptied), so a stopped launcher animates nothing.
                    List<TerminalSession> shells = controller.shellsOf(window);
                    for (TerminalSession shell : shells) {
                        shell.finishIfRunning();
                        AgentPaneRegistry.getInstance().forget(shell.mHandle);
                    }
                    return ok().put("id", window.id).put("closed", true).put("panes", shells.size());
                }
                case TOOL_PANE_FOCUS: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    TerminalSession target = paneArgument(host, arguments);
                    if (target == null) return paneNotFound(arguments);
                    // activateSessionInPanes reports whether focus CHANGED, so a redundant focus on
                    // the already-focused pane returns false. Only a pane that is genuinely not on
                    // screen afterwards is a refusal.
                    boolean changed = host.activateSessionInPanes(target);
                    if (!changed && host.currentSession() != target) {
                        return error(409, "pane_not_shown", "That pane is not in any window");
                    }
                    return ok().put("pane", paneRecord(host, target)).put("changed", changed);
                }
                case TOOL_PANE_CLOSE: {
                    TerminalSession target = paneArgument(host, arguments);
                    if (target == null) return paneNotFound(arguments);
                    JSONObject refused = requireOwned(target, toolName);
                    if (refused != null) return refused;
                    target.finishIfRunning();
                    AgentPaneRegistry.getInstance().forget(target.mHandle);
                    return ok().put("id", target.mHandle).put("closed", true);
                }
                case TOOL_PANE_WRITE: {
                    TerminalSession target = paneArgument(host, arguments);
                    if (target == null) return paneNotFound(arguments);
                    JSONObject refused = requireOwned(target, toolName);
                    if (refused != null) return refused;
                    if (!arguments.has("text")) return error(400, "bad_request", "Missing 'text'");
                    String text = arguments.optString("text", "");
                    if (arguments.optBoolean("enter", false)) text += "\r";
                    byte[] bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    if (bytes.length > PANE_WRITE_MAX_BYTES) {
                        return error(413, "text_too_long",
                            "'text' may be at most " + PANE_WRITE_MAX_BYTES + " bytes per call");
                    }
                    if (!target.isRunning()) {
                        return error(409, "pane_not_running", "The shell in that pane has exited");
                    }
                    target.write(bytes, 0, bytes.length);
                    return ok().put("id", target.mHandle).put("bytes", bytes.length);
                }
                case TOOL_PANE_READ: {
                    TerminalSession target = paneArgument(host, arguments);
                    if (target == null) return paneNotFound(arguments);
                    JSONObject refused = requireOwned(target, toolName);
                    if (refused != null) return refused;
                    int lines = arguments.optInt("lines", PANE_READ_DEFAULT_LINES);
                    lines = Math.max(1, Math.min(PANE_READ_MAX_LINES, lines));
                    String tail = target.getEmulator() == null ? ""
                        : tailText(target.getEmulator().getContent(), lines);
                    return ok().put("id", target.mHandle)
                        .put("text", tail)
                        .put("running", target.isRunning());
                }
                case TOOL_AGENT_STATUS: {
                    TerminalSession target = paneArgument(host, arguments);
                    if (target == null) return paneNotFound(arguments);
                    // Deliberately not requireOwned: the caller is the agent reporting on the pane
                    // it is itself running in, which is never a pane the API opened.
                    String raw = arguments.optString("state", "").trim();
                    boolean clear = "clear".equalsIgnoreCase(raw);
                    AgentStatus.State state = AgentStatusTracker.parseState(raw);
                    if (!clear && state == null) {
                        return error(400, "bad_request",
                            "'state' must be one of working, blocked, idle, clear");
                    }
                    String agent = arguments.optString("agent", "").trim();
                    host.reportAgentStatus(target, agent.isEmpty() ? null : agent, state);
                    return ok().put("id", target.mHandle)
                        .put("state", clear ? "clear" : raw.toLowerCase(java.util.Locale.ROOT));
                }
                case TOOL_AGENT_SESSION: {
                    TerminalSession target = paneArgument(host, arguments);
                    if (target == null) return paneNotFound(arguments);
                    // Like agent.status: the agent reports on the pane it runs in.
                    String agent = arguments.optString("agent", "").trim().toLowerCase(java.util.Locale.ROOT);
                    String sessionId = arguments.optString("session_id", "").trim();
                    if (AgentResume.forAgent(agent) == null) {
                        return error(400, "bad_request", "'agent' must be claude, codex or opencode");
                    }
                    if (!AgentResume.isValidSessionId(sessionId)) {
                        return error(400, "bad_request", "'session_id' is missing or not a plain id");
                    }
                    host.reportAgentSession(target, agent, sessionId);
                    return ok().put("id", target.mHandle).put("agent", agent);
                }
                case TOOL_SHELL_NOTIFY: {
                    TermuxTerminalSessionActivityClient client = host.sessionClient();
                    if (client == null) return error(503, "unavailable", "Terminal session client is not ready");
                    TerminalSession target = signalTarget(host, arguments);
                    if (target == null) return signalTargetMissing(host, arguments, toolName);
                    // "close" takes down the message of that id, as OSC 99's p=close does.
                    String closeId = arguments.optString("close", "").trim();
                    if (!closeId.isEmpty()) {
                        client.signals().notifyClose(target, closeId);
                        return ok().put("pane", target.mHandle).put("id", closeId).put("closed", true);
                    }
                    String title = arguments.optString("title", "");
                    String body = arguments.optString("body", "");
                    if (title.trim().isEmpty() && body.trim().isEmpty()) {
                        return error(400, "bad_request", "Missing 'body' (or 'title')");
                    }
                    Integer urgency = parseUrgency(arguments.opt("urgency"));
                    if (urgency == null) {
                        return error(400, "bad_request", "'urgency' must be low, normal or critical");
                    }
                    com.termux.terminal.KittyNotification notification =
                        com.termux.terminal.KittyNotification.plain(
                            arguments.optString("id", ""), title, body, urgency);
                    boolean shown = client.signals().notify(target, notification);
                    return ok().put("pane", target.mHandle)
                        .put("id", notification.getId())
                        .put("shown", shown);
                }
                case TOOL_SHELL_PROGRESS: {
                    TermuxTerminalSessionActivityClient client = host.sessionClient();
                    if (client == null) return error(503, "unavailable", "Terminal session client is not ready");
                    TerminalSession target = signalTarget(host, arguments);
                    if (target == null) return signalTargetMissing(host, arguments, toolName);
                    int percent = -1;
                    if (arguments.has("percent")) {
                        percent = arguments.optInt("percent", Integer.MIN_VALUE);
                        if (percent < 0 || percent > 100) {
                            return error(400, "bad_request", "'percent' must be 0-100");
                        }
                    }
                    // A bare percentage is a normal report; "clear" is state 0 by another name.
                    Object rawState = arguments.opt("state");
                    Integer state = rawState == null
                        ? (percent >= 0 ? (Integer) com.termux.terminal.TerminalEmulator.PROGRESS_STATE_NORMAL : null)
                        : parseProgressState(rawState);
                    if (state == null) {
                        return error(400, "bad_request",
                            "'state' must be one of clear, normal, error, indeterminate, paused (or a percent)");
                    }
                    if (!client.signals().progress(target, state, percent)) {
                        return error(409, "pane_not_ready", "That pane has no terminal to report on yet");
                    }
                    com.termux.terminal.TerminalEmulator emulator = target.getEmulator();
                    return ok().put("pane", target.mHandle)
                        .put("state", progressStateName(state))
                        .put("percent", emulator == null ? 0 : emulator.getProgressValue());
                }
                case TOOL_CLIPBOARD_WRITE: {
                    TermuxTerminalSessionActivityClient client = host.sessionClient();
                    if (client == null) return error(503, "unavailable", "Terminal session client is not ready");
                    if (!arguments.has("text") || arguments.isNull("text")) {
                        return error(400, "bad_request", "Missing 'text'");
                    }
                    String text = arguments.optString("text", "");
                    client.signals().clipboardWriteFromApi(text);
                    return ok().put("length", text.length());
                }
                case TOOL_CLIPBOARD_READ: {
                    TermuxTerminalSessionActivityClient client = host.sessionClient();
                    if (client == null) return error(503, "unavailable", "Terminal session client is not ready");
                    String refusal = client.signals().clipboardReadRefusal();
                    if (ShellSignals.REFUSAL_READ_DISABLED.equals(refusal)) {
                        return error(403, refusal,
                            "Reading the clipboard is switched off in Settings > Terminal > Let programs read the clipboard");
                    }
                    if (refusal != null) {
                        return error(409, refusal, "The launcher is not on screen, so the clipboard cannot be read");
                    }
                    String text = client.signals().clipboardRead();
                    return ok().put("text", text == null ? "" : text);
                }
                case TOOL_PANE_EQUALIZE:
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    if (!host.equalizePaneLayout()) return noSession(toolName);
                    return ok().put("equalized", true);
                case TOOL_PANE_ROTATE: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    String direction = arguments.optString("direction", "clockwise");
                    if (!"clockwise".equals(direction) && !"counterclockwise".equals(direction)) {
                        return error(400, "bad_request",
                            "Invalid 'direction'; expected clockwise or counterclockwise");
                    }
                    if (!host.rotatePaneLayout("clockwise".equals(direction))) return noSession(toolName);
                    return ok().put("direction", direction);
                }
                case TOOL_PANE_TOGGLE_FLOAT: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    TerminalPaneController controller = host.paneController();
                    if (controller == null) return noSession(toolName);
                    switch (controller.toggleFloatActivePane()) {
                        case TerminalPaneController.FLOAT_TOGGLE_FLOATED:
                            return ok().put("floating", true);
                        case TerminalPaneController.FLOAT_TOGGLE_DOCKED:
                            return ok().put("floating", false);
                        case TerminalPaneController.FLOAT_TOGGLE_SINGLE_PANE:
                            return error(409, "single_pane",
                                "Floating requires at least two panes in the window");
                        default:
                            return noSession(toolName);
                    }
                }
                case TOOL_TERMINAL_TOGGLE_SCRATCHPAD: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    TerminalPaneController controller = host.paneController();
                    if (controller == null) return noSession(toolName);
                    switch (controller.toggleScratchpad()) {
                        case TerminalPaneController.SCRATCHPAD_TOGGLE_SHOWN:
                            return ok().put("shown", true);
                        case TerminalPaneController.SCRATCHPAD_TOGGLE_HIDDEN:
                            return ok().put("shown", false);
                        default:
                            return noSession(toolName);
                    }
                }
                case TOOL_EXTRA_KEYS_EDIT:
                    host.showExtraKeysRowEditor();
                    return ok();
                case TOOL_WORKSPACE_PICKER:
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    host.showWorkspacePicker();
                    return ok();
                case TOOL_WORKSPACE_SAVE_PROMPT:
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    host.promptSaveWorkspace();
                    return ok();
                case TOOL_PANE_MOVE_TO_EDGE: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    if (!arguments.has("edge")) return error(400, "bad_request", "Missing 'edge'");
                    String edge = arguments.optString("edge", "");
                    if (!isPaneEdge(edge)) {
                        return error(400, "bad_request", "Invalid 'edge'; expected left, right, up, or down");
                    }
                    if (!host.moveFocusedPaneToEdge(edge)) {
                        return error(409, "single_pane", "Moving to an edge requires at least two panes");
                    }
                    return ok().put("edge", edge);
                }

                case TOOL_WINDOW_NEW:
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    host.createNewWindow();
                    return ok();
                case TOOL_WINDOW_CLOSE:
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    host.closeCurrentWindow();
                    return ok();
                case TOOL_WINDOW_NEXT:
                    host.switchWindow(true);
                    return ok();
                case TOOL_WINDOW_PREVIOUS:
                    host.switchWindow(false);
                    return ok();

                case TOOL_SESSION_NEW: {
                    TermuxTerminalSessionActivityClient client = host.sessionClient();
                    if (client == null) return error(503, "unavailable", "Session client is not ready");
                    String name = arguments.optString("name", "").trim();
                    boolean failsafe = arguments.optBoolean("failsafe", false);
                    // From Home, a Home float; a failsafe shell always gets its own session.
                    if (!failsafe && host.openNewTerminalOnHome(name.isEmpty() ? null : name))
                        return ok();
                    // A new session of the Workspace on screen (#357).
                    client.addNewSessionInPlace(failsafe, name.isEmpty() ? null : name);
                    return ok();
                }
                case TOOL_SESSION_BROWSER:
                    host.showSessionBrowser();
                    return ok().put("browserOpen", true);
                case TOOL_SESSION_PANEL:
                    host.toggleSessionsPanel();
                    return ok().put("panelOpen", host.isSessionsPanelShowing());
                case TOOL_SESSION_CLONE_CURRENT:
                    if (!host.cloneCurrentBrowserSession()) return noSession(toolName);
                    return ok().put("cloned", true);
                case TOOL_SESSION_NEXT:
                case TOOL_SESSION_PREVIOUS: {
                    TermuxTerminalSessionActivityClient client = host.sessionClient();
                    if (client == null) return error(503, "unavailable", "Session client is not ready");
                    client.switchToSession(TOOL_SESSION_NEXT.equals(toolName));
                    return ok();
                }
                case TOOL_SESSION_CLOSE_CURRENT:
                    host.closeCurrentSession();
                    return ok();

                case TOOL_TERMINAL_TOGGLE_TOOLBAR:
                    host.toggleTerminalToolbar();
                    return ok();

                case TOOL_TERMINAL_RESET:
                    return host.resetCurrentSession() ? ok() : noSession(toolName);

                case TOOL_TERMINAL_JUMP_PREVIOUS_PROMPT:
                case TOOL_TERMINAL_JUMP_NEXT_PROMPT: {
                    com.termux.view.TerminalView view = host.focusedView();
                    if (view == null || view.mEmulator == null) return noSession(toolName);
                    boolean backwards = TOOL_TERMINAL_JUMP_PREVIOUS_PROMPT.equals(toolName);
                    if (!view.jumpToPrompt(backwards)) {
                        // Either the shell emits no OSC 133 marks, or there is no further prompt.
                        return error(409, "no_prompt_mark", view.mEmulator.hasShellIntegration()
                            ? "No further shell prompt in that direction"
                            : "The shell is not emitting OSC 133 prompt marks");
                    }
                    return ok().put("topRow", view.getTopRow());
                }

                case TOOL_APPEARANCE_SET_WALLPAPER:
                    host.openWallpaperPicker();
                    return ok();
                case TOOL_APPEARANCE_TOGGLE_WALLPAPER:
                    return ok().put("wallpaperEnabled", host.toggleWallpaperMode());
                case TOOL_APPEARANCE_TOGGLE_CURSOR_TRAIL:
                    return ok().put("cursorTrailEnabled", host.toggleCursorTrail());
                case TOOL_APPEARANCE_SURFACE_EDITOR:
                case TOOL_APPEARANCE_GLASS_LAB_LEGACY:
                    host.openSurfaceEditor();
                    return ok();
                case TOOL_APP_OPEN_SETTINGS:
                    host.openSettings();
                    return ok();
                case TOOL_APP_OPEN_HELP:
                    // The whole guide, on its own screen — the same thing Settings opens.
                    host.openHelpScreen();
                    return ok();
                case TOOL_APP_OPEN_LOOK_AND_FEEL:
                    host.openLookAndFeel();
                    return ok();
                case TOOL_APP_OPEN_APPS_BAR:
                    host.openAppsBar();
                    return ok();

                case TOOL_FONTS_PICK:
                    // Straight to the settings screen rather than through an Activity helper: the
                    // picker is an ordinary preference fragment and needs nothing from the terminal.
                    com.termux.shared.activity.ActivityUtils.startActivity(host.context(),
                        com.termux.app.activities.SettingsActivity.createFragmentIntent(host.context(),
                            com.termux.app.fragments.settings.termux.TermuxFontsPreferencesFragment.class,
                            com.termux.R.string.termux_fonts_preferences_title));
                    return ok();
                case TOOL_FONTS_INSTALL: {
                    String familyId = arguments.optString("id", "").trim();
                    if (familyId.isEmpty()) return error(400, "bad_request", "Missing 'id'");
                    com.termux.app.fonts.FontCatalog.Family family =
                        com.termux.app.fonts.FontCatalog.load(host.context()).family(familyId);
                    if (family == null) {
                        return error(404, "not_found", "No font family '" + familyId
                            + "' in the bundled catalog");
                    }
                    com.termux.app.fonts.FontInstaller.Options options =
                        new com.termux.app.fonts.FontInstaller.Options(
                            arguments.optBoolean("nerd_icons", true),
                            arguments.optString("ligatures", family.defaultLigatures),
                            true,
                            arguments.optInt("weight", 0));
                    com.termux.app.fonts.FontInstallCoordinator coordinator =
                        com.termux.app.fonts.FontInstallCoordinator.getInstance(host.context());
                    // Already on disk: no transfer, just rewrite the managed config and reload.
                    if (new com.termux.app.fonts.FontInstaller().isInstalled(family)) {
                        if (!coordinator.reapply(family, options)) {
                            return error(500, "execution_failed",
                                "Could not write ~/.termux/fonts.d/10-launcher.conf");
                        }
                        return ok().put("familyId", family.id).put("installed", true)
                            .put("downloaded", false);
                    }
                    if (!coordinator.start(family, options)) {
                        return error(409, "busy", "Another font install is already running");
                    }
                    return ok().put("familyId", family.id).put("installed", false)
                        .put("downloaded", true).put("downloadBytes", family.downloadBytes);
                }

                case TOOL_APP_COMMAND_PALETTE:
                    host.showCommandPalette();
                    return ok();
                case TOOL_APP_PAGE_SWITCHER:
                    host.showPageSwitcher();
                    return ok();
                case TOOL_APP_LAUNCH: {
                    String query = arguments.optString("query", "").trim();
                    if (query.isEmpty()) return error(400, "bad_request", "Missing 'query'");
                    LauncherAppEntry app = resolveApp(host.context(), query);
                    if (app == null) {
                        return error(404, "not_found", "No installed app matches '" + query + "'");
                    }
                    if (!LauncherAppLauncher.launchEntry(host.context(), app)) {
                        return error(500, "execution_failed", "Could not launch " + app.label);
                    }
                    // Same bookkeeping the suggestion bar does, so a launch from a
                    // binding or the palette also shapes the usage ranking.
                    LauncherUsageStatsStore.getInstance(host.context())
                        .recordLaunch(app.appRef.stableId());
                    return ok().put("package", app.appRef.packageName).put("label", app.label);
                }
                case TOOL_CONTACT_OPEN: {
                    String lookupKey = arguments.optString("lookup_key", "").trim();
                    if (lookupKey.isEmpty()) return error(400, "bad_request", "Missing 'lookup_key'");
                    // The palette's Contacts row opens the same card, by the same identity.
                    android.net.Uri card = CommandPaletteContacts.cardUri(
                        arguments.optLong("contact_id", -1), lookupKey);
                    try {
                        host.context().startActivity(
                            new android.content.Intent(android.content.Intent.ACTION_VIEW, card));
                    } catch (android.content.ActivityNotFoundException e) {
                        return error(404, "not_found",
                            host.context().getString(com.termux.R.string.palette_contact_open_failed));
                    }
                    return ok();
                }
                case TOOL_APP_KEY_INSPECTOR:
                    return ok().put("keyInspectorOpen", host.toggleKeyInspector());
                // The drawer these two bindings name is the sessions drawer: one panel out of the
                // terminal's leading edge, which is what the pair always meant.
                case TOOL_APP_OPEN_APP_DRAWER:
                    host.openAppDrawer();
                    return ok();
                case TOOL_APP_OPEN_DRAWER:
                    host.showSessionBrowser();
                    return ok();
                case TOOL_APP_CLOSE_DRAWER:
                    host.sheetController().dismiss();
                    return ok();
                case TOOL_TERMINAL_ACTION_SHEET:
                    return host.showTerminalActionSheet(null) ? ok() : noSession(toolName);

                case TOOL_SESSION_ACTIVATE_BY_INDEX: {
                    TermuxTerminalSessionActivityClient indexClient = host.sessionClient();
                    if (indexClient == null) return error(503, "unavailable", "Session client is not ready");
                    if (!arguments.has("index")) return error(400, "bad_request", "Missing 'index'");
                    int sessionIndex = arguments.optInt("index", -1);
                    if (sessionIndex < 0 || sessionIndex >= host.sessions().count()) {
                        return error(400, "bad_request", "No session at index " + sessionIndex
                            + "; there are " + host.sessions().count());
                    }
                    indexClient.switchToSession(sessionIndex);
                    return ok().put("index", sessionIndex);
                }

                case TOOL_WINDOW_RENAME_PROMPT:
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    if (!host.promptCurrentWindowRename())
                        return error(409, "no_window", "There is no window to rename");
                    return ok();
                case TOOL_TERMINAL_SHARE_SELECTED:
                case TOOL_CLIPBOARD_COPY_SELECTED: {
                    com.termux.view.TerminalView view = host.focusedView();
                    String selected = view == null ? null : view.getStoredSelectedText();
                    if (selected == null || selected.isEmpty()) {
                        return error(409, "no_selection",
                            "There is no selected text, so '" + toolName + "' cannot run");
                    }
                    if (TOOL_TERMINAL_SHARE_SELECTED.equals(toolName)) {
                        TermuxTerminalViewClient shareClient = host.viewClient();
                        if (shareClient == null) return error(503, "unavailable", "Terminal view client is not ready");
                        shareClient.shareSelectedText();
                    } else {
                        // A copy made inside the launcher: the clipboard and the keyboard's history.
                        ClipboardHistory.copy(host.context(), selected);
                    }
                    return ok().put("characters", selected.length());
                }

                case TOOL_SESSION_RENAME_PROMPT: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    if (!host.promptCurrentSessionRename())
                        return error(409, "no_session", "There is no session to rename");
                    return ok();
                }

                case TOOL_PANE_RENAME_PROMPT: {
                    TermuxTerminalSessionActivityClient promptClient = host.sessionClient();
                    if (promptClient == null) return error(503, "unavailable", "Session client is not ready");
                    // The pane's own shell, never the session the drawer row stands for: those are
                    // session.rename_prompt's job, and conflating them is what made Ctrl+Alt+R and
                    // Ctrl+Alt+Shift+R open the same editor.
                    if (!promptClient.promptCurrentPaneRename()) return noSession(toolName);
                    return ok();
                }

                case TOOL_WINDOW_SELECT: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    if (!arguments.has("index")) {
                        return error(400, "bad_request", "Missing 'index'");
                    }
                    int index = arguments.optInt("index", -1);
                    if (!host.selectWindow(index)) {
                        return error(400, "bad_request", "No window at index " + index
                            + "; the current session has " + host.currentWindowCount());
                    }
                    return ok().put("index", index);
                }

                case TOOL_WINDOW_MOVE:
                case TOOL_WINDOW_MOVE_LEFT:
                case TOOL_WINDOW_MOVE_RIGHT: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    String to = TOOL_WINDOW_MOVE_LEFT.equals(toolName) ? "left"
                        : TOOL_WINDOW_MOVE_RIGHT.equals(toolName) ? "right"
                        : arguments.has("to") ? arguments.optString("to", "") : null;
                    if (to == null) return error(400, "bad_request", "Missing 'to'");
                    int count = host.currentWindowCount();
                    int from = host.currentWindowIndex();
                    if (count <= 0 || from < 0 || from >= count) {
                        return error(409, "no_window", "There is no window to move");
                    }
                    int target = WindowReorderPolicy.targetIndex(to, from, count);
                    if (target == WindowReorderPolicy.INVALID) {
                        return error(400, "bad_request", "Invalid 'to'; expected left, right, or a"
                            + " place from 1 to " + count);
                    }
                    if (!host.moveWindow(from, target)) {
                        return error(409, "no_window", "There is no window to move");
                    }
                    // Places counted from 1, as 'to' takes them.
                    return ok().put("from", from + 1).put("to", target + 1);
                }

                case TOOL_PANE_CONSUME: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    int side = ColumnPolicy.side(
                        arguments.has("from") ? arguments.optString("from", "") : null);
                    if (side == ColumnPolicy.INVALID) {
                        return error(400, "bad_request", "Invalid 'from'; expected left or right");
                    }
                    boolean fromLeft = side == ColumnPolicy.LEFT;
                    String named = fromLeft ? "left" : "right";
                    int source = ColumnPolicy.consumeSource(host.currentWindowIndex(),
                        host.currentWindowCount(), fromLeft);
                    if (source == ColumnPolicy.INVALID || !host.consumeWindow(fromLeft)) {
                        return error(409, "no_window",
                            "There is no window to the " + named + " to consume");
                    }
                    // Places counted from 1, as window.move counts them.
                    return ok().put("from", named).put("consumed", source + 1)
                        .put("window", host.currentWindowIndex() + 1);
                }

                case TOOL_PANE_EXPEL: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    int side = ColumnPolicy.side(
                        arguments.has("to") ? arguments.optString("to", "") : null);
                    if (side == ColumnPolicy.INVALID) {
                        return error(400, "bad_request", "Invalid 'to'; expected left or right");
                    }
                    boolean toLeft = side == ColumnPolicy.LEFT;
                    if (host.isDisplayWindowInFront()) {
                        return error(409, "display_window",
                            "The display window is in front; it has no pane to expel");
                    }
                    if (ColumnPolicy.expelTarget(host.currentWindowIndex(),
                            host.currentWindowCount(), toLeft) == ColumnPolicy.INVALID) {
                        return error(409, "no_window", "There is no window to expel a pane from");
                    }
                    if (!host.expelPane(toLeft)) {
                        return error(409, "single_pane",
                            "Expelling requires a window with more than one pane");
                    }
                    return ok().put("to", toLeft ? "left" : "right")
                        .put("window", host.currentWindowIndex() + 1);
                }

                case TOOL_WINDOW_RENAME: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    // An explicit empty name restores the automatic tab label; only an absent key
                    // is an error.
                    if (!arguments.has("name")) return error(400, "bad_request", "Missing 'name'");
                    if (!host.renameCurrentWindowTo(arguments.optString("name", ""))) {
                        return error(409, "no_window", "There is no window to rename");
                    }
                    // Report the stored name: TerminalNamePolicy caps it, so what
                    // was asked for and what was kept can differ.
                    String storedWindow = host.currentWindowName();
                    return ok().put("name", storedWindow == null ? JSONObject.NULL : storedWindow);
                }

                case TOOL_SESSION_RENAME: {
                    if (!host.isSplitPanesEnabled()) return splitsDisabled();
                    // An explicit empty name clears the label; only an absent key is an error.
                    if (!arguments.has("name")) return error(400, "bad_request", "Missing 'name'");
                    if (!host.renameCurrentSessionTo(arguments.optString("name", ""))) {
                        return error(409, "no_session", "There is no session to rename");
                    }
                    String stored = host.currentSessionName();
                    return ok().put("name", stored == null ? JSONObject.NULL : stored);
                }

                case TOOL_PANE_RENAME: {
                    TermuxTerminalSessionActivityClient renameClient = host.sessionClient();
                    if (renameClient == null) return error(503, "unavailable", "Session client is not ready");
                    if (!arguments.has("name")) return error(400, "bad_request", "Missing 'name'");
                    String paneName = arguments.optString("name", "").trim();
                    if (!renameClient.renameCurrentPaneTo(paneName)) return noSession(toolName);
                    return ok().put("name", paneName.isEmpty() ? JSONObject.NULL : paneName);
                }

                case TOOL_SESSION_RENAME_AT_INDEX: {
                    if (!arguments.has("index")) return error(400, "bad_request", "Missing 'index'");
                    // An explicit empty name clears the label; only an absent key is an error.
                    if (!arguments.has("name")) return error(400, "bad_request", "Missing 'name'");
                    int sessionIndex = arguments.optInt("index", -1);
                    // Deliberately the browser index, not the drawer index: rebuildDrawerSessions
                    // skips window-less sessions, so the two can diverge.
                    if (!host.renameBrowserSession(sessionIndex,
                            arguments.optString("name", ""))) {
                        return error(400, "bad_request", "No session at index " + sessionIndex);
                    }
                    // Report the stored name: TerminalNamePolicy caps it, so what was asked for
                    // and what was kept can differ.
                    String storedName = host.browserSessionName(sessionIndex);
                    return ok().put("index", sessionIndex)
                        .put("name", storedName == null ? JSONObject.NULL : storedName);
                }

                case TOOL_TERMINAL_SELECT_AT_CURSOR:
                case TOOL_TERMINAL_SELECT_ALL: {
                    // Selection lives on the view, not the view client: it has no session-level
                    // side effects, and the view is the only thing that knows the cursor cell.
                    com.termux.view.TerminalView selectView = host.focusedView();
                    if (selectView == null) return error(503, "unavailable", "Terminal view is not ready");
                    if (host.currentSession() == null) return noSession(toolName);
                    if (TOOL_TERMINAL_SELECT_ALL.equals(toolName)) {
                        selectView.selectAllText();
                    } else {
                        selectView.startTextSelectionAtCursor();
                    }
                    return ok().put("selecting", selectView.isSelectingText());
                }

                case TOOL_KEYBOARD_CYCLE_LAYOUT: {
                    String direction = arguments.optString("direction", "forward");
                    if (!"forward".equals(direction) && !"backward".equals(direction))
                        return error(400, "bad_request", "'direction' must be forward or backward");
                    if (!host.isInAppKeyboardEnabled())
                        return error(409, "unavailable", "The in-app keyboard is not enabled");
                    boolean moved = host.cycleInAppKeyboardLayout("backward".equals(direction) ? -1 : 1);
                    return ok().put("moved", moved)
                        .put("layout", host.activeInAppKeyboardLayout());
                }
                case TOOL_KEYBOARD_SELECT_LAYOUT: {
                    String layout = arguments.optString("layout", "").trim();
                    if (layout.isEmpty()) return error(400, "bad_request", "Missing 'layout'");
                    if (!host.isInAppKeyboardEnabled())
                        return error(409, "unavailable", "The in-app keyboard is not enabled");
                    if (!host.selectInAppKeyboardLayout(layout))
                        return error(404, "not_found", "No keyboard layout named '" + layout + "'");
                    return ok().put("layout", host.activeInAppKeyboardLayout());
                }

                case TOOL_KEYBOARD_CYCLE_FORM: {
                    String direction = arguments.optString("direction", "forward");
                    if (!"forward".equals(direction) && !"backward".equals(direction))
                        return error(400, "bad_request", "'direction' must be forward or backward");
                    if (!host.isInAppKeyboardEnabled())
                        return error(409, "unavailable", "The in-app keyboard is not enabled");
                    KeyboardForm from = host.keyboardForm();
                    KeyboardForm to = from.cycled("backward".equals(direction) ? -1 : 1);
                    if (!host.setKeyboardForm(to))
                        return error(503, "unavailable", "The place on screen is not settled yet");
                    return ok().put("form", to.storageValue())
                        .put("previousForm", from.storageValue());
                }
                case TOOL_KEYBOARD_SET_FORM: {
                    String requested = arguments.optString("form", "").trim();
                    if (requested.isEmpty()) return error(400, "bad_request", "Missing 'form'");
                    KeyboardForm form = KeyboardForm.parse(requested, KeyboardForm.DOCKED);
                    if (!form.storageValue().equals(requested))
                        return error(400, "bad_request",
                            "Invalid 'form'; expected docked, floating, or split");
                    if (!host.isInAppKeyboardEnabled())
                        return error(409, "unavailable", "The in-app keyboard is not enabled");
                    if (!host.setKeyboardForm(form))
                        return error(503, "unavailable", "The place on screen is not settled yet");
                    return ok().put("form", form.storageValue());
                }
                case TOOL_KEYBOARD_CLIPBOARD: {
                    if (!host.isInAppKeyboardEnabled())
                        return error(409, "unavailable", "The in-app keyboard is not enabled");
                    // Flip; a false answer with the keyboard down means there was nothing to
                    // stand the panel over, which the caller can fix with keyboard.show first.
                    boolean shown = host.toggleKeyboardClipboard();
                    return ok().put("shown", shown);
                }
                case TOOL_KEYBOARD_TOGGLE_ENABLED: {
                    TermuxTerminalViewClient viewClient = host.viewClient();
                    if (viewClient == null) return error(503, "unavailable", "Terminal view client is not ready");
                    return ok().put("enabled", viewClient.toggleKeyboardTurnedOff());
                }
                case TOOL_MINIMAL_TOGGLE:
                    // The corner tab's button, so Home toggles the one flag as a window does.
                    return ok().put("minimal", host.toggleMinimalMode());
                case TOOL_VOICE_DICTATE:
                    // Start or stop; the text waits in the dictation panel, never typed on its own.
                    return ok().put("listening", host.toggleVoiceDictation());
                case TOOL_KEYBOARD_SHOW:
                case TOOL_KEYBOARD_HIDE: {
                    // Deliberately not background-safe: both put a keyboard on screen or take one
                    // off it, which is meaningless with nobody looking. The visibility gate above
                    // has already answered 409 for a stopped activity by the time we are here.
                    String source = arguments.optString("source", "manual");
                    if (!"manual".equals(source) && !"focus".equals(source))
                        return error(400, "bad_request", "'source' must be manual or focus");
                    boolean fromFocus = "focus".equals(source);
                    boolean show = TOOL_KEYBOARD_SHOW.equals(toolName);
                    // "hold" is a program's own request (tlstore-ui today) to keep the keyboard
                    // down for as long as it is on screen, rather than for just this one call the
                    // way source=focus/manual already is. keyboard.show always releases a hold,
                    // whoever calls it; a hold outlives its session through onSessionFinished
                    // below, in case the program never calls show back.
                    boolean hold = !show && arguments.optBoolean("hold", false);
                    // The Display place can be typed into with the phone's own keyboard, which is
                    // there to answer whether or not the in-app keyboard is switched on.
                    if (!host.isInAppKeyboardEnabled() && !host.displayTakesSystemKeyboard())
                        return error(409, "unavailable", "The in-app keyboard is not enabled");
                    boolean applied = show
                        ? host.showInAppKeyboard(fromFocus) : host.hideInAppKeyboard(fromFocus);
                    if (!applied)
                        return error(409, "unavailable", "The in-app keyboard is not on screen");
                    if (show) {
                        KeyboardHoldTracker.getInstance().release();
                    } else if (hold) {
                        TerminalSession session = host.currentSession();
                        if (session != null) KeyboardHoldTracker.getInstance().hold(session.mHandle);
                    }
                    return ok().put("source", source).put("keyboardShown", show).put("held", hold);
                }

                case TOOL_TERMINAL_TOGGLE_SOFT_KEYBOARD:
                case TOOL_TERMINAL_FONT_SIZE_INCREASE:
                case TOOL_TERMINAL_FONT_SIZE_DECREASE:
                case TOOL_TERMINAL_FONT_SIZE_TOGGLE_COMPACT:
                case TOOL_TERMINAL_SELECT_URL:
                case TOOL_TERMINAL_HINTS:
                case TOOL_TERMINAL_SEARCH_SCROLLBACK:
                case TOOL_TERMINAL_SHARE_TRANSCRIPT:
                case TOOL_CLIPBOARD_PASTE: {
                    TermuxTerminalViewClient viewClient = host.viewClient();
                    if (viewClient == null) return error(503, "unavailable", "Terminal view client is not ready");
                    if (host.currentSession() == null) return noSession(toolName);
                    switch (toolName) {
                        case TOOL_TERMINAL_TOGGLE_SOFT_KEYBOARD:
                            viewClient.onToggleSoftKeyboardRequest();
                            break;
                        case TOOL_TERMINAL_FONT_SIZE_INCREASE:
                            viewClient.changeFontSize(true);
                            break;
                        case TOOL_TERMINAL_FONT_SIZE_DECREASE:
                            viewClient.changeFontSize(false);
                            break;
                        case TOOL_TERMINAL_FONT_SIZE_TOGGLE_COMPACT:
                            viewClient.toggleCompactFontSize();
                            break;
                        case TOOL_TERMINAL_SELECT_URL:
                            viewClient.showUrlSelection();
                            break;
                        case TOOL_TERMINAL_HINTS:
                            viewClient.showHintsOverlay();
                            break;
                        case TOOL_TERMINAL_SEARCH_SCROLLBACK:
                            viewClient.showScrollbackSearch();
                            break;
                        case TOOL_TERMINAL_SHARE_TRANSCRIPT:
                            viewClient.shareSessionTranscript();
                            break;
                        case TOOL_CLIPBOARD_PASTE:
                            viewClient.doPaste();
                            break;
                        default:
                            return error(501, "not_implemented", "Unhandled terminal action: " + toolName);
                    }
                    return ok();
                }

                case LauncherToolRegistry.TOOL_WORKSPACE_LAYOUT_TOGGLE:
                    return error(409, "not_applicable", "Only a Workspace of the tiling desktop has Auto tile");
                // The tiling desktop runs these two (#421); here it changed nothing, or is off.
                case LauncherToolRegistry.TOOL_WINDOW_FLOAT:
                    return error(409, "not_applicable",
                        "Nothing to float: no tiled or floating window is focused on a Workspace");
                case LauncherToolRegistry.TOOL_WINDOW_PIN:
                    return error(409, "not_applicable", "Nothing to pin: the focused window is not floating");
                default:
                    // The desktop declined it (Home in front, no such Workspace, nothing to move):
                    // a refusal the person sees, never a silent key.
                    if (LauncherToolRegistry.isTerlOnlyTool(toolName))
                        return error(409, "not_applicable",
                            "Nothing to do: the Terl desktop has no window or Workspace for this");
                    return error(501, "not_implemented", "Unhandled terminal action: " + toolName);
            }
        } catch (TerminalWorkspace.WorkspaceException e) {
            return workspaceError(e);
        } catch (Throwable t) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Terminal action '" + toolName + "' failed", t);
            return error(500, "execution_failed", String.valueOf(t.getMessage()));
        }
    }

    @NonNull
    private JSONObject doSplit(@NonNull TerminalHost host, int orientation, @NonNull String label) {
        if (!host.isSplitPanesEnabled()) return splitsDisabled();
        host.splitCurrentPane(orientation);
        try {
            return ok().put("split", label);
        } catch (JSONException e) {
            return ok();
        }
    }

    /**
     * Read-only snapshot, so a caller can tell what the split/window state is
     * before issuing commands. Uses only the {@link TerminalHost} surface.
     */
    @NonNull
    private JSONObject buildState(@NonNull TerminalHost host) {
        try {
            JSONObject state = ok();
            state.put("splitPanesEnabled", host.isSplitPanesEnabled());
            state.put("drawerSessions", host.sessions().count());
            state.put("hasCurrentSession", host.currentSession() != null);
            TerminalPaneController controller = host.paneController();
            state.put("visiblePanes", controller == null ? 0 : controller.getVisiblePaneViews().size());
            state.put("floatingPanes", controller == null ? 0 : controller.activeFloatingPaneCount());
            state.put("focusedPaneFloating", controller != null && controller.isActivePaneFloating());
            state.put("windows", host.currentWindowCount());
            state.put("currentWindow", host.currentWindowIndex());
            // The retained automatic layout, absent when the window is manually managed. Without
            // this the policy is invisible to agents and to any device check.
            String paneLayout = host.activePaneLayoutPolicy();
            if (paneLayout != null) state.put("paneLayout", paneLayout);
            String sessionName = host.currentSessionName();
            if (sessionName != null) state.put("windowSessionName", sessionName);
            state.put("wallpaperEnabled", host.isWallpaperModeEnabled());
            state.put("cursorTrailEnabled", host.isCursorTrailEnabled());
            state.put("performance", buildPerformanceState(host));
            return state;
        } catch (JSONException e) {
            return error(500, "execution_failed", "Failed to build terminal state");
        }
    }

    @NonNull
    private JSONObject buildPerformanceState(@NonNull TerminalHost host) throws JSONException {
        TerminalFrameMetricsMonitor.Snapshot window = host.frameMetricsSnapshot();
        JSONObject performance = new JSONObject();
        performance.put("measurementActiveMs", nanosToMillis(window.activeDurationNanos));
        performance.put("allocationScope", "whole_process_since_reset");
        performance.put("allocatedBytes", window.allocatedBytes);
        performance.put("gcCount", window.gcCount);

        JSONObject frames = new JSONObject();
        frames.put("scope", "whole_activity_window");
        frames.put("count", window.frameCount);
        frames.put("frameBudgetMs", nanosToMillis(window.frameBudgetNanos));
        frames.put("averageFrameMs", averageMillis(window.totalDurationNanos, window.frameCount));
        frames.put("medianFrameMs", nanosToMillis(window.medianTotalDurationNanos));
        frames.put("p95FrameMs", nanosToMillis(window.p95TotalDurationNanos));
        frames.put("maxFrameMs", nanosToMillis(window.maxTotalDurationNanos));
        frames.put("averageDrawMs", averageMillis(window.totalDrawDurationNanos, window.frameCount));
        frames.put("medianDrawMs", nanosToMillis(window.medianDrawDurationNanos));
        frames.put("p95DrawMs", nanosToMillis(window.p95DrawDurationNanos));
        frames.put("maxDrawMs", nanosToMillis(window.maxDrawDurationNanos));
        frames.put("jankyFrames", window.jankyFrameCount);
        frames.put("estimatedDroppedFrames", window.estimatedDroppedFrames);
        frames.put("metricsReportsDropped", window.metricsReportsDropped);
        performance.put("windowFrames", frames);

        JSONArray panes = new JSONArray();
        java.util.List<TerminalView> visiblePanes = host.paneViews();
        TerminalView activePane = host.focusedView();
        for (int i = 0; i < visiblePanes.size(); i++) {
            TerminalView pane = visiblePanes.get(i);
            TerminalRenderMetrics.Snapshot render = pane.getRenderMetricsSnapshot();
            JSONObject item = new JSONObject();
            item.put("index", i);
            item.put("active", pane == activePane);
            item.put("drawCount", render.drawCount);
            item.put("frameBudgetMs", nanosToMillis(render.frameBudgetNanos));
            item.put("averageRenderMs", averageMillis(render.totalRenderNanos, render.drawCount));
            item.put("medianRenderMs", nanosToMillis(render.medianRenderNanos));
            item.put("p95RenderMs", nanosToMillis(render.p95RenderNanos));
            item.put("maxRenderMs", nanosToMillis(render.maxRenderNanos));
            item.put("slowDraws", render.slowDrawCount);
            item.put("estimatedDroppedFrames", render.estimatedDroppedFrames);
            item.put("activeFrameTimeCount", render.activeFrameTimeCount);
            item.put("averageActiveFrameMs",
                averageMillis(render.totalActiveFrameTimeNanos, render.activeFrameTimeCount));
            item.put("medianActiveFrameMs", nanosToMillis(render.medianActiveFrameTimeNanos));
            item.put("p95ActiveFrameMs", nanosToMillis(render.p95ActiveFrameTimeNanos));
            item.put("maxActiveFrameMs", nanosToMillis(render.maxActiveFrameTimeNanos));
            panes.put(item);
        }
        performance.put("terminalPanes", panes);
        return performance;
    }

    private static double averageMillis(long totalNanos, long count) {
        return count <= 0L ? 0d : roundMillis(totalNanos / (double) count);
    }

    private static double nanosToMillis(long nanos) {
        return nanos <= 0L ? 0d : roundMillis(nanos);
    }

    private static double roundMillis(double nanos) {
        return Math.round((nanos / 1_000_000d) * 1000d) / 1000d;
    }

    @Nullable
    private static Integer directionToKeyCode(@NonNull String direction) {
        switch (direction.toLowerCase(Locale.US)) {
            case "left": return KeyEvent.KEYCODE_DPAD_LEFT;
            case "right": return KeyEvent.KEYCODE_DPAD_RIGHT;
            case "up": return KeyEvent.KEYCODE_DPAD_UP;
            case "down": return KeyEvent.KEYCODE_DPAD_DOWN;
            default: return null;
        }
    }

    private static boolean isPaneLayout(@NonNull String layout) {
        return TerminalPaneController.LAYOUT_STACK.equals(layout)
            || TerminalPaneController.LAYOUT_GRID.equals(layout)
            || TerminalPaneController.LAYOUT_DWINDLE.equals(layout)
            || TerminalPaneController.LAYOUT_TALL.equals(layout)
            || TerminalPaneController.LAYOUT_FAT.equals(layout)
            || TerminalPaneController.LAYOUT_HORIZONTAL.equals(layout)
            || TerminalPaneController.LAYOUT_VERTICAL.equals(layout);
    }

    private static boolean isPaneEdge(@NonNull String edge) {
        return TerminalPaneController.EDGE_LEFT.equals(edge)
            || TerminalPaneController.EDGE_RIGHT.equals(edge)
            || TerminalPaneController.EDGE_UP.equals(edge)
            || TerminalPaneController.EDGE_DOWN.equals(edge);
    }

    @NonNull
    private static JSONObject badDirection() {
        return error(400, "bad_request", "Missing or invalid 'direction'; expected left, right, up, or down");
    }

    /**
     * Exact package first, then the launcher's own ranking over labels, package
     * names, and stable ids. A cold app cache is loaded synchronously: a binding
     * that silently did nothing on its first press would be worse than paying for
     * one PackageManager query.
     */
    @Nullable
    private static LauncherAppEntry resolveApp(@NonNull android.content.Context context,
                                               @NonNull String query) {
        return resolveApp(LauncherAppDataProvider.getInstance(context), query, true);
    }

    /**
     * As above, against a caller-supplied provider. The palette resolves the chords it advertises
     * through this same method — resolution has to be identical, or a row could promise a stroke
     * that launches a different app — but passes {@code allowBlocking = false}, because the palette
     * must never block the main thread on a PackageManager sweep.
     */
    @Nullable
    static LauncherAppEntry resolveApp(@NonNull LauncherAppDataProvider provider,
                                       @NonNull String query, boolean allowBlocking) {
        if (!provider.hasLoadedApps() && !allowBlocking) return null;
        List<LauncherAppEntry> apps = provider.hasLoadedApps()
            ? provider.getAllApps()
            : provider.getAllAppsBlocking();
        LauncherAppEntry exact = provider.findDefaultByPackage(query);
        if (exact != null) return exact;
        List<LauncherAppEntry> ranked =
            LauncherRankingEngine.filterAndRank(apps, query, APP_MATCH_TOLERANCE);
        return ranked.isEmpty() ? null : ranked.get(0);
    }

    /** Whether {@code target} is the focused pane and on screen: the only one whose fields move the keyboard. */
    private static boolean paneInFront(@NonNull TerminalHost host, @NonNull TerminalSession target) {
        if (host.currentSession() != target) return false;
        TerminalView view = host.viewForSession(target);
        return view != null && view.isPaneOnScreen();
    }

    /** Runs the pane text-field policy for one report and does what it answers; the action's name. */
    @NonNull
    private String applyTextField(@NonNull TerminalHost host, @NonNull TerminalSession target,
                                  boolean focused) {
        boolean front = paneInFront(host, target);
        PaneTextFieldPolicy.Action action = focused
            ? textFields.focused(target.mHandle, front, host.isKeyboardUp(), host.fieldsRaiseKeyboard())
            : textFields.blurred(target.mHandle, front);
        switch (action) {
            case RAISE:
                host.showInAppKeyboard(true);
                return "raised";
            case LOWER_SOON:
                // One main-thread turn later: a blur followed by a focus does not flicker.
                new Handler(Looper.getMainLooper()).post(this::lowerTextFieldKeyboardIfDue);
                return "lowered";
            default:
                return "none";
        }
    }

    private void lowerTextFieldKeyboardIfDue() {
        TerminalHost host = currentHost();
        if (host == null) return;
        if (textFields.lowerDue(host.isKeyboardUp()) == PaneTextFieldPolicy.Action.LOWER) {
            // The field's end: the keyboard goes only if the field raised it and nobody claimed it.
            host.fieldLetKeyboardGo();
        }
    }

    /** The pane named by {@code id}, or null when it is missing or names no live shell. */
    @Nullable
    private static TerminalSession paneArgument(@NonNull TerminalHost host, @NonNull JSONObject arguments) {
        String id = arguments.optString("id", "").trim();
        return id.isEmpty() ? null : host.findPaneById(id);
    }

    /**
     * The shell a signal is attributed to: the pane named by {@code pane}, or the current pane
     * when none is named — the case for a process with no terminal, which has no
     * {@code TERMUX_LAUNCHER_PANE} to pass along. Null when the named pane does not exist, or
     * nothing is named and there is no current session.
     */
    @Nullable
    private static TerminalSession signalTarget(@NonNull TerminalHost host, @NonNull JSONObject arguments) {
        String id = arguments.optString("pane", "").trim();
        return id.isEmpty() ? host.currentSession() : host.findPaneById(id);
    }

    @NonNull
    private static JSONObject signalTargetMissing(@NonNull TerminalHost host, @NonNull JSONObject arguments,
                                                  @NonNull String toolName) {
        String id = arguments.optString("pane", "").trim();
        if (id.isEmpty()) return noSession(toolName);
        return error(404, "pane_not_found", "No pane with id " + id);
    }

    /**
     * {@code low}, {@code normal}, {@code critical} or the protocol's 0-2; absent is unset. Null
     * for anything else.
     */
    @Nullable
    static Integer parseUrgency(@Nullable Object raw) {
        if (raw == null || JSONObject.NULL.equals(raw)) return com.termux.terminal.KittyNotification.URGENCY_UNSET;
        if (raw instanceof Number) {
            int value = ((Number) raw).intValue();
            return value >= com.termux.terminal.KittyNotification.URGENCY_LOW
                && value <= com.termux.terminal.KittyNotification.URGENCY_CRITICAL ? value : null;
        }
        switch (String.valueOf(raw).trim().toLowerCase(java.util.Locale.ROOT)) {
            case "": return com.termux.terminal.KittyNotification.URGENCY_UNSET;
            case "low": case "0": return com.termux.terminal.KittyNotification.URGENCY_LOW;
            case "normal": case "1": return com.termux.terminal.KittyNotification.URGENCY_NORMAL;
            case "critical": case "2": return com.termux.terminal.KittyNotification.URGENCY_CRITICAL;
            default: return null;
        }
    }

    /** The OSC 9;4 state a name or number stands for, or null for one this terminal has no ring for. */
    @Nullable
    static Integer parseProgressState(@NonNull Object raw) {
        if (raw instanceof Number) {
            int value = ((Number) raw).intValue();
            return progressStateName(value) == null ? null : value;
        }
        switch (String.valueOf(raw).trim().toLowerCase(java.util.Locale.ROOT)) {
            case "clear": case "none": case "0": return com.termux.terminal.TerminalEmulator.PROGRESS_STATE_NONE;
            case "normal": case "1": return com.termux.terminal.TerminalEmulator.PROGRESS_STATE_NORMAL;
            case "error": case "2": return com.termux.terminal.TerminalEmulator.PROGRESS_STATE_ERROR;
            case "indeterminate": case "3": return com.termux.terminal.TerminalEmulator.PROGRESS_STATE_INDETERMINATE;
            case "paused": case "4": return com.termux.terminal.TerminalEmulator.PROGRESS_STATE_PAUSED;
            default: return null;
        }
    }

    @Nullable
    static String progressStateName(int state) {
        switch (state) {
            case com.termux.terminal.TerminalEmulator.PROGRESS_STATE_NONE: return "clear";
            case com.termux.terminal.TerminalEmulator.PROGRESS_STATE_NORMAL: return "normal";
            case com.termux.terminal.TerminalEmulator.PROGRESS_STATE_ERROR: return "error";
            case com.termux.terminal.TerminalEmulator.PROGRESS_STATE_INDETERMINATE: return "indeterminate";
            case com.termux.terminal.TerminalEmulator.PROGRESS_STATE_PAUSED: return "paused";
            default: return null;
        }
    }

    @NonNull
    private static JSONObject paneNotFound(@NonNull JSONObject arguments) {
        if (!arguments.has("id") || arguments.optString("id", "").trim().isEmpty()) {
            return error(400, "bad_request", "Missing 'id'");
        }
        return error(404, "pane_not_found", "No pane with id " + arguments.optString("id", ""));
    }

    /**
     * Null when the API opened {@code session} itself; otherwise the refusal. Typing into, reading
     * and closing are reserved for panes the caller opened, so the token never reaches the user's
     * own shells.
     */
    @Nullable
    private static JSONObject requireOwned(@NonNull TerminalSession session, @NonNull String toolName) {
        if (AgentPaneRegistry.getInstance().isOwned(session.mHandle)) return null;
        return error(403, "not_owned",
            "'" + toolName + "' only applies to panes opened through pane.open");
    }

    @NonNull
    static JSONObject paneRecord(@NonNull TerminalHost host, @NonNull TerminalSession session) throws JSONException {
        JSONObject record = new JSONObject();
        record.put("id", session.mHandle);
        String title = session.getTitle();
        record.put("title", title == null ? JSONObject.NULL : title);
        String name = session.mSessionName;
        record.put("name", name == null ? JSONObject.NULL : name);
        String cwd = session.getCwd();
        record.put("cwd", cwd == null ? JSONObject.NULL : cwd);
        record.put("pid", session.getPid());
        record.put("running", session.isRunning());
        if (session.getEmulator() != null) {
            record.put("columns", session.getEmulator().mColumns);
            record.put("rows", session.getEmulator().mRows);
        }
        record.put("focused", host.currentSession() == session);
        TerminalPaneController controller = host.paneController();
        TerminalPaneController.Window window = controller == null ? null : controller.windowOf(session);
        record.put("window", window == null ? JSONObject.NULL : window.id);
        // A Terl window is a hosted float to the controller: the tiling desktop says what it is (round 3).
        Boolean tiling = host.tilingWindowFloats(session);
        record.put("floating", tiling != null ? tiling : controller != null && controller.isFloating(session));
        int[] geometry = controller == null ? null : controller.paneCellGeometry(session);
        record.put("geometry", geometry == null ? JSONObject.NULL : new JSONObject()
            .put("left", geometry[0]).put("top", geometry[1])
            .put("columns", geometry[2]).put("rows", geometry[3]));
        AgentPaneRegistry.Record owned = AgentPaneRegistry.getInstance().get(session.mHandle);
        if (owned == null) {
            record.put("agent", JSONObject.NULL);
        } else {
            JSONObject agent = new JSONObject();
            agent.put("tag", owned.tag);
            agent.put("command", new JSONArray(owned.command));
            agent.put("openedAt", owned.openedAtEpochMs);
            record.put("agent", agent);
        }
        return record;
    }

    /**
     * Where {@code pane.open} was asked to put its pane, or null when nothing was said about it
     * and the pane goes where it always has. {@code from} names the pane to split (default: the
     * pane a split would take now, the focused one); {@code direction}, {@code size},
     * {@code columns} and {@code rows} say where and how big. A refusal is left in
     * {@code error[0]}: 400 for a malformed field, 404 for a {@code from} that is not a pane of
     * the current session, 409 for one that floats.
     */
    @Nullable
    private static TerminalPaneController.PlacementRequest placementArgument(
            @NonNull TerminalHost host, @NonNull JSONObject arguments, @NonNull JSONObject[] error) {
        String fromId = arguments.optString("from", "").trim();
        boolean placed = !fromId.isEmpty() || isGiven(arguments, "direction")
            || isGiven(arguments, "size") || isGiven(arguments, "columns") || isGiven(arguments, "rows");
        if (!placed) return null;
        int side = PanePlacementPolicy.sideFor(arguments.optString("direction", ""));
        if (side == PanePlacementPolicy.SIDE_INVALID) {
            error[0] = badDirection();
            return null;
        }
        float size = Float.NaN;
        if (isGiven(arguments, "size")) {
            Double parsed = numberArgument(arguments.opt("size"));
            if (parsed == null || !PanePlacementPolicy.isValidShare(parsed)) {
                error[0] = badSize();
                return null;
            }
            size = parsed.floatValue();
        }
        int columns = 0, rows = 0;
        if (isGiven(arguments, "columns")) {
            columns = cellsArgument(arguments.opt("columns"));
            if (columns <= 0) {
                error[0] = badCells("columns");
                return null;
            }
        }
        if (isGiven(arguments, "rows")) {
            rows = cellsArgument(arguments.opt("rows"));
            if (rows <= 0) {
                error[0] = badCells("rows");
                return null;
            }
        }
        TerminalPaneController controller = host.paneController();
        TerminalSession from;
        if (fromId.isEmpty()) {
            from = controller == null ? null : controller.splitAnchorSession();
            if (from == null) {
                error[0] = error(409, "pane_open_failed", "There is no pane on screen to split");
                return null;
            }
        } else {
            from = host.findPaneById(fromId);
            TerminalPaneController.Window window =
                from == null || controller == null ? null : controller.windowOf(from);
            if (window == null || !host.currentSessionWindows().contains(window)) {
                error[0] = error(404, "pane_not_found", "No pane with id " + fromId + " in the current session");
                return null;
            }
            if (controller.isFloating(from)) {
                error[0] = paneNotTiled();
                return null;
            }
        }
        return new TerminalPaneController.PlacementRequest(from, side, size, columns, rows);
    }

    /** Whether {@code key} is present with a value; an explicit JSON null counts as absent. */
    private static boolean isGiven(@NonNull JSONObject arguments, @NonNull String key) {
        Object value = arguments.opt(key);
        if (value == null || value == JSONObject.NULL) return false;
        return !(value instanceof String) || !((String) value).trim().isEmpty();
    }

    /** A JSON number, or a string holding one (as a query parameter arrives); null otherwise. */
    @Nullable
    static Double numberArgument(@Nullable Object raw) {
        if (raw instanceof Number) {
            double value = ((Number) raw).doubleValue();
            return Double.isNaN(value) || Double.isInfinite(value) ? null : value;
        }
        if (raw instanceof String) {
            try {
                double value = Double.parseDouble(((String) raw).trim());
                return Double.isNaN(value) || Double.isInfinite(value) ? null : value;
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    /** A whole, positive cell count from a number or numeric string; 0 for anything else. */
    static int cellsArgument(@Nullable Object raw) {
        Double value = numberArgument(raw);
        if (value == null || value < 1 || value > 10_000 || value != Math.floor(value)) return 0;
        return value.intValue();
    }

    @NonNull
    private static JSONObject badSize() {
        return error(400, "bad_request", "'size' must be a number from "
            + PanePlacementPolicy.MIN_SHARE + " to " + PanePlacementPolicy.MAX_SHARE);
    }

    @NonNull
    private static JSONObject badCells(@NonNull String key) {
        return error(400, "bad_request", "'" + key + "' must be a whole number of cells, at least 1");
    }

    @NonNull
    private static JSONObject paneNotTiled() {
        return error(409, "pane_not_tiled", "That pane floats; only a tiled pane can be split or resized");
    }

    /**
     * The window {@code id} names: a window id from {@code pane.list} (a number, looked up in the
     * current session), or the id of any pane in it — so the {@code id} {@code window.open}
     * answered with works too. Null when it names neither.
     */
    @Nullable
    private static TerminalPaneController.Window windowArgument(@NonNull TerminalHost host,
                                                                @NonNull JSONObject arguments) {
        String id = arguments.optString("id", "").trim();
        if (id.isEmpty()) return null;
        try {
            long windowId = Long.parseLong(id);
            for (TerminalPaneController.Window window : host.currentSessionWindows()) {
                if (window.id == windowId) return window;
            }
            return null;
        } catch (NumberFormatException notAWindowId) {
            TerminalPaneController controller = host.paneController();
            TerminalSession pane = host.findPaneById(id);
            return controller == null || pane == null ? null : controller.windowOf(pane);
        }
    }

    // ---- Terl's windows on the window routes (terl-integration-1) ----

    /** {@code pane.list} (and {@code window list}) under Terl: the stack's windows, each with its shell. */
    @NonNull
    private static JSONObject terlPaneList(@NonNull TerminalHost host, @NonNull TerlWindows terl)
            throws JSONException {
        List<TerlWindows.Window> all = terl.windows();
        JSONArray windows = new JSONArray();
        TerminalSession active = null;
        for (int i = 0; i < all.size(); i++) {
            windows.put(terlWindowRecord(host, all, i));
            if (all.get(i).current && all.get(i).shell != null) active = all.get(i).shell;
        }
        return ok().put("windows", windows)
            .put("activePane", active == null ? JSONObject.NULL : active.mHandle)
            .put("layout", JSONObject.NULL)
            .put("features", new JSONArray(java.util.Arrays.asList(PANE_API_FEATURES)));
    }

    /** Window {@code index} of {@code all} as the window routes report one under Terl. */
    @NonNull
    private static JSONObject terlWindowRecord(@NonNull TerminalHost host, @NonNull List<TerlWindows.Window> all,
                                               int index) throws JSONException {
        TerlWindows.Window window = all.get(index);
        JSONObject record = new JSONObject();
        record.put("index", index);
        record.put("rowIndex", index);
        record.put("id", window.id);
        record.put("name", window.name == null ? JSONObject.NULL : window.name);
        record.put("place", window.place);
        record.put("kind", window.kind);
        record.put("current", window.current);
        record.put("focusedPane", window.shell == null ? JSONObject.NULL : window.shell.mHandle);
        record.put("owned", window.shell != null
            && AgentPaneRegistry.getInstance().get(window.shell.mHandle) != null);
        record.put("layout", JSONObject.NULL);
        JSONArray panes = new JSONArray();
        if (window.shell != null) panes.put(paneRecord(host, window.shell).put("window", window.id));
        record.put("panes", panes);
        return record;
    }

    /** The index of the window whose shell has handle {@code handle}, or -1. */
    static int terlIndexOfShell(@NonNull TerlWindows terl, @Nullable String handle) {
        if (handle == null) return -1;
        List<TerlWindows.Window> all = terl.windows();
        for (int i = 0; i < all.size(); i++) {
            TerminalSession shell = all.get(i).shell;
            if (shell != null && handle.equals(shell.mHandle)) return i;
        }
        return -1;
    }

    /** The window an {@code id} argument names under Terl (a window id, or a pane id in it), or -1. */
    static int terlWindowArgument(@NonNull TerlWindows terl, @NonNull JSONObject arguments) {
        String id = arguments.optString("id", "").trim();
        if (id.isEmpty()) return -1;
        try {
            long windowId = Long.parseLong(id);
            List<TerlWindows.Window> all = terl.windows();
            for (int i = 0; i < all.size(); i++) if (all.get(i).id == windowId) return i;
            return -1;
        } catch (NumberFormatException notAWindowId) {
            return terlIndexOfShell(terl, id);
        }
    }

    @NonNull
    private static JSONObject windowNotFound(@NonNull JSONObject arguments) {
        if (arguments.optString("id", "").trim().isEmpty()) {
            return error(400, "bad_request", "Missing 'id'");
        }
        return error(404, "window_not_found",
            "No window with id " + arguments.optString("id", "") + " in the current session");
    }

    /**
     * A window the API may close: every pane in it was opened through the API, so closing it can
     * never take a shell of the user's with it — not even one they split into the window later.
     */
    private static boolean isWindowOwned(@NonNull TerminalPaneController controller,
                                         @NonNull TerminalPaneController.Window window) {
        List<TerminalSession> shells = controller.shellsOf(window);
        if (shells.isEmpty()) return false;
        for (TerminalSession shell : shells) {
            if (!AgentPaneRegistry.getInstance().isOwned(shell.mHandle)) return false;
        }
        return true;
    }

    /** One window as {@code pane.list} and {@code window.focus} report it, without its panes. */
    @NonNull
    private static JSONObject windowRecord(@NonNull TerminalHost host,
                                           @NonNull TerminalPaneController.Window window,
                                           int index) throws JSONException {
        TerminalPaneController controller = host.paneController();
        JSONObject record = new JSONObject();
        record.put("index", index);
        // Where the window stands in the row the window chips show, which window.select and
        // window.move count: one more than index when the display window stands before it.
        record.put("rowIndex", host.rowIndexOf(index));
        record.put("id", window.id);
        String windowName = controller == null ? null : controller.windowName(window);
        record.put("name", windowName == null ? JSONObject.NULL : windowName);
        record.put("current", host.rowIndexOf(index) == host.currentWindowIndex());
        TerminalSession focused = controller == null ? null : controller.windowActiveSession(window);
        record.put("focusedPane", focused == null ? JSONObject.NULL : focused.mHandle);
        record.put("owned", controller != null && isWindowOwned(controller, window));
        String layout = controller == null ? null : controller.layoutPolicyOf(window);
        record.put("layout", layout == null ? JSONObject.NULL : layout);
        return record;
    }

    /**
     * The index of the window holding {@code session} among {@link TerminalHost#currentSessionWindows()}
     * — the same numbering {@code pane.list} reports windows under — or -1 when there is no pane
     * controller or the window cannot be found there (e.g. a different session's tab).
     */
    private static int windowIndexOf(@NonNull TerminalHost host, @NonNull TerminalSession session) {
        TerminalPaneController controller = host.paneController();
        if (controller == null) return -1;
        TerminalPaneController.Window window = controller.windowOf(session);
        if (window == null) return -1;
        return host.currentSessionWindows().indexOf(window);
    }

    /** The last {@code count} lines of {@code text}, with trailing blank lines dropped. */
    @NonNull
    /**
     * {@link #lastLines} of the whole transcript, one line per row, reading only as many rows from
     * the bottom as it takes: the Ghostty core reads each history row natively, and a pane read asks
     * for 60 lines of a transcript that may hold thousands. The window doubles until it holds
     * {@code count} lines or reaches the oldest row, where the transcript's own trim applies.
     */
    static String tailText(@NonNull TerminalContent content, int count) {
        final int first = -content.historyRows();
        final int last = content.screenRows() - 1;
        for (long span = (long) count + content.screenRows(); ; span *= 2) {
            int from = (int) Math.max(first, last - span + 1);
            String text = content.text(0, from, content.columns(), last, false, false);
            if (from == first) return lastLines(text.trim(), count);
            String tail = lastLines(text, count);
            if (lineCount(tail) >= count) return tail;
        }
    }

    private static int lineCount(@NonNull String text) {
        if (text.isEmpty()) return 0;
        int lines = 1;
        for (int i = text.indexOf('\n'); i >= 0; i = text.indexOf('\n', i + 1)) lines++;
        return lines;
    }

    static String lastLines(@NonNull String text, int count) {
        int end = text.length();
        while (end > 0 && (text.charAt(end - 1) == '\n' || text.charAt(end - 1) == ' ')) end--;
        if (end == 0) return "";
        int start = end;
        int seen = 0;
        while (start > 0) {
            int previous = text.lastIndexOf('\n', start - 1);
            seen++;
            if (seen == count) {
                start = previous + 1;
                break;
            }
            if (previous < 0) {
                start = 0;
                break;
            }
            start = previous;
        }
        return text.substring(start, end);
    }

    @NonNull
    private static JSONObject noSession(@NonNull String toolName) {
        return error(409, "no_session", "There is no active terminal session, so '" + toolName + "' cannot run");
    }

    @NonNull
    private static JSONObject splitsDisabled() {
        return error(409, "splits_disabled",
            "Split panes are disabled while compatibility mode is on");
    }

    @NonNull
    private static JSONObject workspaceError(@NonNull TerminalWorkspace.WorkspaceException error) {
        int status;
        switch (error.code) {
            case "invalid_name":
            case "invalid_workspace":
            case "unsupported_version":
            case "workspace_too_large":
                status = 400;
                break;
            case "not_found":
                status = 404;
                break;
            case "conflict":
            case "no_session":
            case "splits_disabled":
            case "too_many_panes":
                status = 409;
                break;
            case "unavailable":
                status = 503;
                break;
            default:
                status = 500;
        }
        return error(status, error.code, error.getMessage() == null ? error.code : error.getMessage());
    }

    @NonNull
    private static JSONObject ok() {
        JSONObject json = new JSONObject();
        try {
            json.put("ok", true);
            json.put("_statusCode", 200);
        } catch (JSONException ignored) {
        }
        return json;
    }

    @NonNull
    private static JSONObject error(int statusCode, @NonNull String code, @NonNull String message) {
        JSONObject json = new JSONObject();
        try {
            json.put("ok", false);
            json.put("error", code);
            json.put("message", message);
            json.put("_statusCode", statusCode);
        } catch (JSONException ignored) {
        }
        return json;
    }
}
