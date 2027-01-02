package com.termux.launcherctl;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.leader.Leader;
import com.termux.app.leader.LeaderChord;
import com.termux.app.models.LauncherToolRegistry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The default bindings under the Trmx desktop (ADR 0042, after Omarchy and niri; the user's table
 * is in docs/en/Keyboard_Shortcuts.md): leader+Enter a new pane where you are (Shift: a
 * new window), leader+W close the pane, leader+arrows focus a pane (up and down go on to the
 * Workspace there), leader+[ and ] the previous and next window, leader+Home/End the first and
 * last pane, leader+Shift+arrows move the pane, leader+J split (Shift: the other way), leader+R
 * the next pane size (Shift: back), leader+minus/equals pane width (Shift: height), leader+1…9
 * and 0 go to Workspace N, leader+Shift+1…9 and 0 send the pane there (Hyprland's; pane N has no
 * chord), PageUp/PageDown the Workspace above/below, leader+T Auto tile, leader+V float, leader+F
 * full screen (Shift: maximise), leader+G tab, leader+O pop out, leader+Space search
 * (leader+Shift+P too, the palette's own id), leader+Tab Overview, leader+comma edit mode.
 *
 * <p>Strokes are stored the way the resolver stores leader-relative bindings, under
 * {@link Leader#CANONICAL_PREFIX}, so each is typed as whichever leader is chosen. With the switch
 * off the registry's own defaults stay; this table replaces them with the switch on.
 * Pure: no Android.
 */
public final class TrmxDefaultBindings {

    private TrmxDefaultBindings() {}

    private static final Map<String, List<String>> TABLE = build();

    private static Map<String, List<String>> build() {
        Map<String, List<String>> table = new LinkedHashMap<>();
        // Open and close.
        put(table, LauncherToolRegistry.TOOL_PANE_NEW, "enter");
        put(table, LauncherToolRegistry.TOOL_WINDOW_NEW, "shift+enter");
        put(table, LauncherToolRegistry.TOOL_PANE_CLOSE_FOCUSED, "w");
        put(table, LauncherToolRegistry.TOOL_PANE_POP_OUT, "o");
        // Focus: a pane each way, then the places above and below; a window each way.
        put(table, LauncherToolRegistry.TOOL_PANE_FOCUS_LEFT, "left");
        put(table, LauncherToolRegistry.TOOL_PANE_FOCUS_RIGHT, "right");
        put(table, LauncherToolRegistry.TOOL_PANE_FOCUS_UP, "up");
        put(table, LauncherToolRegistry.TOOL_PANE_FOCUS_DOWN, "down");
        put(table, LauncherToolRegistry.TOOL_PANE_FOCUS_FIRST, "home");
        put(table, LauncherToolRegistry.TOOL_PANE_FOCUS_LAST, "end");
        put(table, LauncherToolRegistry.TOOL_WINDOW_PREVIOUS, "[");
        put(table, LauncherToolRegistry.TOOL_WINDOW_NEXT, "]");
        // Move.
        put(table, LauncherToolRegistry.TOOL_PANE_MOVE_LEFT, "shift+left");
        put(table, LauncherToolRegistry.TOOL_PANE_MOVE_RIGHT, "shift+right");
        put(table, LauncherToolRegistry.TOOL_PANE_MOVE_UP, "shift+up");
        put(table, LauncherToolRegistry.TOOL_PANE_MOVE_DOWN, "shift+down");
        // Size and split. Maximise is leader+Shift+F (leader+Alt+F would be stored as Ctrl+Alt+F,
        // which is leader+F, full screen).
        put(table, LauncherToolRegistry.TOOL_PANE_MAXIMISE, "shift+f");
        put(table, LauncherToolRegistry.TOOL_PANE_SPLIT, "j");
        put(table, LauncherToolRegistry.TOOL_PANE_SPLIT_OTHER, "shift+j");
        put(table, LauncherToolRegistry.TOOL_PANE_SIZE_NEXT, "r");
        put(table, LauncherToolRegistry.TOOL_PANE_SIZE_PREVIOUS, "shift+r");
        put(table, LauncherToolRegistry.TOOL_PANE_WIDTH_DECREASE, "minus");
        put(table, LauncherToolRegistry.TOOL_PANE_WIDTH_INCREASE, "equals");
        put(table, LauncherToolRegistry.TOOL_PANE_HEIGHT_DECREASE, "shift+minus");
        put(table, LauncherToolRegistry.TOOL_PANE_HEIGHT_INCREASE, "shift+equals");
        // Workspaces by number, as Hyprland's (ADR 0050): leader+N goes to Workspace N,
        // leader+Shift+N sends the focused pane there; 0 is 10 either way. Pane N keeps its
        // action but no chord: leader+Alt+N cannot be told from leader+N (a leader-relative stroke
        // is stored under Ctrl+Alt, so Alt folds into the leader).
        for (int n = 1; n <= 10; n++) {
            String digit = String.valueOf(n % 10);
            put(table, LauncherToolRegistry.TOOL_WORKSPACE_GO_PREFIX + n, digit);
            put(table, LauncherToolRegistry.TOOL_PANE_SEND_PREFIX + n, "shift+" + digit);
        }
        put(table, LauncherToolRegistry.TOOL_WORKSPACE_PREVIOUS, "pageup");
        put(table, LauncherToolRegistry.TOOL_WORKSPACE_NEXT, "pagedown");
        // The Workspace in front's Auto tile (ADR 0050).
        put(table, LauncherToolRegistry.TOOL_WORKSPACE_AUTO_TILE, "t");
        // A pane's forms (leader+L and leader+C are free).
        put(table, LauncherToolRegistry.TOOL_PANE_FLOAT, "v");
        put(table, LauncherToolRegistry.TOOL_PANE_FULLSCREEN, "f");
        put(table, LauncherToolRegistry.TOOL_PANE_TAB, "g");
        // Tools.
        put(table, LauncherToolRegistry.TOOL_BAR_SEARCH, "space");
        // The same palette under its own id, at classic's key (Ctrl+Alt+Shift+P): scripts and
        // keybinds that name it keep a chord under Trmx.
        put(table, LauncherToolRegistry.TOOL_APP_COMMAND_PALETTE, "shift+p");
        put(table, LauncherToolRegistry.TOOL_OVERVIEW_TOGGLE, "tab");
        put(table, LauncherToolRegistry.TOOL_EDIT_MODE_OPEN, ",");
        return Collections.unmodifiableMap(table);
    }

    private static void put(Map<String, List<String>> table, String tool, String key) {
        table.put(tool, Collections.singletonList(Leader.CANONICAL_PREFIX + key));
    }

    /** Each tool with the stored strokes it is bound to by default, in the order Settings lists them. */
    @NonNull
    public static Map<String, List<String>> table() {
        return TABLE;
    }

    /**
     * Why Android takes {@code stored} from a hardware keyboard when typed under {@code leader}
     * (leader+Tab under a Custom leader holding Alt is Alt+Tab, leader+Space under one holding
     * Ctrl is Ctrl+Space), or null when it reaches Trmx. Only a Custom leader can be taken so:
     * the Trmx key never reaches Android, and Ctrl+Alt+Tab is fine.
     */
    @Nullable
    public static String reservation(@NonNull Leader leader, @NonNull String stored) {
        if (leader.kind != Leader.Kind.CUSTOM) return null;
        String typed = leader.physicalSequence(stored);
        if (typed.indexOf('>') >= 0) return null;
        return LeaderChord.reservationOfTyped(typed);
    }

    /** The tool names the table binds, for tests and the resolver. */
    @NonNull
    public static List<String> tools() {
        return new ArrayList<>(TABLE.keySet());
    }
}
