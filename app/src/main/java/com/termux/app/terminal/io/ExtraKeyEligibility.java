package com.termux.app.terminal.io;

import androidx.annotation.NonNull;

import com.termux.app.page.PageKind;
import com.termux.launcherctl.LauncherToolRegistry;
import com.termux.shared.termux.extrakeys.ExtraKeysConstants;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Which extra keys do anything on the place the wall is standing on.
 *
 * <p>The key row and the key column follow the wall from place to place, but a key's meaning does
 * not: there is no shell in front of the widget grid to take an Esc, and splitting a pane means
 * nothing while the X11 display is up. A key that cannot act is drawn dead rather than removed, so
 * the row keeps its shape and the user's own arrangement stays where they put it.
 *
 * <p>Pure and tested: the view layer asks this one question per key and applies the answer.
 *
 * <h3>The table</h3>
 *
 * Every key value falls in exactly one band, and each band says where it works:
 *
 * <table>
 *   <tr><th>Band</th><th>Widgets</th><th>Terminal</th><th>Display</th></tr>
 *   <tr><td>{@link Band#TERMINAL_INPUT} — every name in
 *       {@link ExtraKeysConstants#PRIMARY_KEY_CODES_FOR_STRINGS} (SPACE ESC TAB HOME END PGUP PGDN
 *       INS DEL BKSP UP LEFT RIGHT DOWN ENTER F1–F12), the modifiers CTRL ALT SHIFT FN, and any
 *       literal text a key sends</td><td>no</td><td>yes</td><td>yes</td></tr>
 *   <tr><td>{@link Band#TERMINAL_TOOL} — the row's own PASTE and SCROLL, and every tool that acts
 *       on what is in the terminal or on the screen in front of it</td>
 *       <td>no</td><td>yes</td><td>yes</td></tr>
 *   <tr><td>{@link Band#MULTIPLEX} — Workspaces, windows and panes: the terminal
 *       multiplexing tools</td><td>no</td><td>yes</td><td>no</td></tr>
 *   <tr><td>{@link Band#SESSION_OVERLAY} — Overview, and the DRAWER key that opens it; launcher
 *       overlays that list what is open</td>
 *       <td>yes</td><td>yes</td><td>no</td></tr>
 *   <tr><td>{@link Band#LAUNCHER} — the place switches, the KEYBOARD key, and everything that
 *       belongs to the launcher rather than to a shell: settings, help, the palette, the editors,
 *       the wallpaper, app launching, fonts, the dock</td><td>yes</td><td>yes</td><td>yes</td></tr>
 *   <tr><td>{@link Band#RETIRED} — the saved-session tools, kept only so every tool has a band;
 *       offered nowhere</td><td>no</td><td>no</td><td>no</td></tr>
 * </table>
 *
 * <p>An unrecognised {@code tool:} value is usable everywhere. Greying a key the user deliberately
 * added, on a guess, is worse than leaving it live — and {@code ExtraKeyEligibilityTest} holds every
 * declared {@code TOOL_*} to an explicit band so the guess is never reached for a tool we ship.
 */
public final class ExtraKeyEligibility {

    private ExtraKeyEligibility() {}

    /** Where a key acts. One band per key value; the bands are the whole table above. */
    public enum Band {
        /** Keystrokes and modifiers: wherever typing goes. */
        TERMINAL_INPUT(false, true, true),
        /** Acts on the terminal's contents, or on what is drawn in front of it. */
        TERMINAL_TOOL(false, true, true),
        /** Workspaces, windows, panes — terminal multiplexing. */
        MULTIPLEX(false, true, false),
        /** Overview: a launcher overlay over what is open. */
        SESSION_OVERLAY(true, true, false),
        /** The launcher's own: places, keyboard, settings, appearance, apps. */
        LAUNCHER(true, true, true),
        /** Registered so old bindings parse, but only answers "not available": offered nowhere. */
        RETIRED(false, false, false);

        private final boolean widgets;
        private final boolean terminal;
        private final boolean display;

        Band(boolean widgets, boolean terminal, boolean display) {
            this.widgets = widgets;
            this.terminal = terminal;
            this.display = display;
        }

        public boolean worksOn(@NonNull PageKind place) {
            switch (place) {
                case HOME: return widgets;
                case DISPLAY: return display;
                default: return terminal;
            }
        }
    }

    /** The row keys the toolbar handles itself rather than sending on. */
    public static final String KEY_KEYBOARD = "KEYBOARD";
    public static final String KEY_DRAWER = "DRAWER";
    public static final String KEY_PASTE = "PASTE";
    public static final String KEY_SCROLL = "SCROLL";

    private static final Map<String, Band> ROW_KEYS;
    private static final Map<String, Band> TOOLS;
    private static final List<String> TOOL_NAMES;

    static {
        Map<String, Band> rowKeys = new HashMap<>();
        rowKeys.put(KEY_KEYBOARD, Band.LAUNCHER);
        rowKeys.put(KEY_DRAWER, Band.SESSION_OVERLAY);
        rowKeys.put(KEY_PASTE, Band.TERMINAL_TOOL);
        rowKeys.put(KEY_SCROLL, Band.TERMINAL_TOOL);
        ROW_KEYS = Collections.unmodifiableMap(rowKeys);

        Map<String, Band> tools = new HashMap<>();

        // ------------------------------------------------------------------ the launcher's own
        tools.put(LauncherToolRegistry.TOOL_WALL_GO, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_WALL_WIDGETS, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_WALL_TERMINAL, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_WALL_DISPLAY, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_WALL_ASSISTANT, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_ASSISTANT_CHATS, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_ASSISTANT_NEW_CHAT, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_ASSISTANT_SHARE_TERMINAL, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_ASSISTANT_MODEL, Band.LAUNCHER);
        // The keyboard is the launcher's, not the terminal's: a widget's own text field needs one
        // as much as a shell does.
        tools.put(LauncherToolRegistry.TOOL_TERMINAL_TOGGLE_SOFT_KEYBOARD, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_KEYBOARD_SHOW, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_KEYBOARD_HIDE, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_KEYBOARD_CYCLE_LAYOUT, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_KEYBOARD_SELECT_LAYOUT, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_KEYBOARD_CYCLE_FORM, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_KEYBOARD_SET_FORM, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_KEYBOARD_CLIPBOARD, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_KEYBOARD_TOGGLE_ENABLED, Band.LAUNCHER);
        // Dictation types wherever the keyboard would, a Home search or a display as much as a
        // shell, and copies where nothing takes typing.
        tools.put(LauncherToolRegistry.TOOL_VOICE_DICTATE, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_EXTRA_KEYS_EDIT, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_APP_OPEN_SETTINGS, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_APP_OPEN_HELP, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_APP_OPEN_LOOK_AND_FEEL, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_APP_OPEN_APPS_BAR, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_APP_OPEN_APP_DRAWER, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_APP_COMMAND_PALETTE, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_APP_LAUNCH, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_CONTACT_OPEN, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_APP_KEY_INSPECTOR, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_APPEARANCE_SET_WALLPAPER, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_APPEARANCE_TOGGLE_WALLPAPER, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_APPEARANCE_SURFACE_EDITOR, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_FONTS_PICK, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_FONTS_INSTALL, Band.LAUNCHER);

        // ------------------------------------------------------------------------- Overview
        tools.put(LauncherToolRegistry.TOOL_OVERVIEW_TOGGLE, Band.SESSION_OVERLAY);

        // ------------------------------------------------------------------------ multiplexing
        // Workspaces. Save and load only refuse now; they stay classified, offered nowhere.
        tools.put(LauncherToolRegistry.TOOL_WORKSPACE_SAVE, Band.RETIRED);
        tools.put(LauncherToolRegistry.TOOL_WORKSPACE_LOAD, Band.RETIRED);
        tools.put(LauncherToolRegistry.TOOL_WORKSPACE_LIST, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_WORKSPACE_DELETE, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_WORKSPACE_PREVIOUS, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_WORKSPACE_NEXT, Band.MULTIPLEX);
        // Auto tile on or off for the Workspace in front (ADR 0050).
        tools.put(LauncherToolRegistry.TOOL_WORKSPACE_AUTO_TILE, Band.MULTIPLEX);
        // Go to Workspace N, every number (the prefix is the constant, the names are the tools).
        tools.put(LauncherToolRegistry.TOOL_WORKSPACE_GO_PREFIX, Band.MULTIPLEX);
        for (int n = 1; n <= LauncherToolRegistry.MAX_NUMBERED; n++) tools.put(LauncherToolRegistry.TOOL_WORKSPACE_GO_PREFIX + n, Band.MULTIPLEX);
        // Windows.
        tools.put(LauncherToolRegistry.TOOL_WINDOW_NEW, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_WINDOW_SELECT, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_WINDOW_RENAME, Band.MULTIPLEX);
        // Panes.
        tools.put(LauncherToolRegistry.TOOL_PANE_NEW, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_SPLIT, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_SPLIT_OTHER, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_CLOSE_FOCUSED, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_FOCUS_LEFT, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_FOCUS_RIGHT, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_FOCUS_UP, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_FOCUS_DOWN, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_FOCUS_FIRST, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_FOCUS_LAST, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_MOVE_LEFT, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_MOVE_RIGHT, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_MOVE_UP, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_MOVE_DOWN, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_WIDTH_DECREASE, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_WIDTH_INCREASE, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_HEIGHT_DECREASE, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_HEIGHT_INCREASE, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_SIZE_NEXT, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_SIZE_PREVIOUS, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_FIT, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_MAXIMISE, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_FULLSCREEN, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_FLOAT, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_PIN, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_POP_OUT, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_TAB, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_RENAME, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_RENAME_PROMPT, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_OPEN, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_LIST, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_FOCUS, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_CLOSE, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_WRITE, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_READ, Band.MULTIPLEX);
        // Go to pane N and send the pane to Workspace N, every number.
        tools.put(LauncherToolRegistry.TOOL_PANE_GO_PREFIX, Band.MULTIPLEX);
        for (int n = 1; n <= LauncherToolRegistry.MAX_NUMBERED; n++) tools.put(LauncherToolRegistry.TOOL_PANE_GO_PREFIX + n, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_PANE_SEND_PREFIX, Band.MULTIPLEX);
        for (int n = 1; n <= LauncherToolRegistry.MAX_NUMBERED; n++) tools.put(LauncherToolRegistry.TOOL_PANE_SEND_PREFIX + n, Band.MULTIPLEX);
        // The classic wall's session plumbing, which its palette rows still run.
        tools.put(LauncherToolRegistry.TOOL_SESSION_RENAME, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_SESSION_RENAME_AT_INDEX, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_SESSION_ACTIVATE_BY_INDEX, Band.MULTIPLEX);
        // The Trmx bar's search and edit mode.
        tools.put(LauncherToolRegistry.TOOL_BAR_SEARCH, Band.MULTIPLEX);
        tools.put(LauncherToolRegistry.TOOL_EDIT_MODE_OPEN, Band.MULTIPLEX);

        // ---------------------------------------------------------------- the terminal's own
        tools.put(LauncherToolRegistry.TOOL_TERMINAL_STATE, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_TERMINAL_RESET, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_TERMINAL_FONT_SIZE_INCREASE, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_TERMINAL_FONT_SIZE_DECREASE, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_TERMINAL_FONT_SIZE_TOGGLE_COMPACT, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_TERMINAL_SELECT_URL, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_TERMINAL_SELECT_AT_CURSOR, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_TERMINAL_SELECT_ALL, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_TERMINAL_HINTS, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_TERMINAL_SEARCH_SCROLLBACK, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_TERMINAL_SHARE_TRANSCRIPT, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_TERMINAL_SHARE_SELECTED, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_TERMINAL_ACTION_SHEET, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_TERMINAL_JUMP_PREVIOUS_PROMPT, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_TERMINAL_JUMP_NEXT_PROMPT, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_CLIPBOARD_PASTE, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_CLIPBOARD_COPY_SELECTED, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_APPEARANCE_TOGGLE_CURSOR_TRAIL, Band.TERMINAL_TOOL);
        // Trackpad is a Workspace's pointer and the Display's touchpad — it means something on
        // both, and nothing on a page of widgets.
        tools.put(LauncherToolRegistry.TOOL_MOUSE_TOGGLE, Band.TERMINAL_TOOL);
        // These two step through windows in the terminal and through apps on the Display, which is
        // why they are not filed with the rest of the window tools.
        tools.put(LauncherToolRegistry.TOOL_WINDOW_NEXT, Band.TERMINAL_TOOL);
        tools.put(LauncherToolRegistry.TOOL_WINDOW_PREVIOUS, Band.TERMINAL_TOOL);

        // The restarts belong to the phone, not to a page.
        tools.put(LauncherToolRegistry.TOOL_DEVICE_RESTART, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_DEVICE_RESTART_RECOVERY, Band.LAUNCHER);
        tools.put(LauncherToolRegistry.TOOL_DEVICE_RESTART_BOOTLOADER, Band.LAUNCHER);

        TOOLS = Collections.unmodifiableMap(tools);
        List<String> names = new java.util.ArrayList<>(tools.keySet());
        Collections.sort(names);
        TOOL_NAMES = Collections.unmodifiableList(names);
    }

    /** The names of every tool the classification answers for, sorted, for lists that offer them. */
    @NonNull
    public static List<String> toolNames() {
        return TOOL_NAMES;
    }

    /** Whether the classification has an explicit answer for a tool, for the coverage test. */
    public static boolean classifies(@NonNull String toolName) {
        return TOOLS.containsKey(toolName);
    }

    /**
     * The tool a {@code tool:} key names, without its prefix and without its arguments —
     * {@code tool:wall.go:place=terminal} is {@code wall.go}.
     */
    @NonNull
    public static String toolNameOf(@NonNull String keyValue) {
        String spec = keyValue.startsWith(TermuxTerminalExtraKeys.LAUNCHER_TOOL_KEY_PREFIX)
            ? keyValue.substring(TermuxTerminalExtraKeys.LAUNCHER_TOOL_KEY_PREFIX.length())
            : keyValue;
        int colon = spec.indexOf(':');
        return colon > 0 ? spec.substring(0, colon) : spec;
    }
}
