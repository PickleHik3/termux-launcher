package com.termux.launcherctl;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Shared launcher tool registry for the in-app UI surfaces: the command palette,
 * the curated action sheet, and the key binding editor.
 *
 * <p>Core metadata per tool: name, description, JSON schema, risk level,
 * confirmation requirement, and executor classification. Execution happens in
 * {@code com.termux.app.terminal.TerminalActionDispatcher}.
 *
 * <p>The UI projection is {@link ToolMetadata#toUiJson()} plus the
 * category/title/binding accessors. UI metadata is optional: a tool without it
 * (workspace save/load, parameterized pane actions) stays reachable from custom
 * key bindings but never appears in the palette. Terminal, session, window, and
 * pane actions belong here under dotted lowercase IDs
 * ({@code pane.split_vertical}, {@code session.rename}) rather than in a
 * separate registry.
 */
public final class LauncherToolRegistry {
    private static final long JSON_SAFE_INTEGER_MAX = 9_007_199_254_740_991L;

    /** Risk classification used for confirmation gating and UI hints. */
    public enum ToolRisk {
        LOW("low"),
        MEDIUM("medium"),
        HIGH("high"),
        CRITICAL("critical");

        public final String label;

        ToolRisk(String label) {
            this.label = label;
        }
    }

    /** Executor classification for dispatch wiring. */
    public enum ToolExecutor {
        /** Terminal hierarchy: sessions, windows, panes, emulator state. */
        TERMINAL("terminal");

        public final String label;

        ToolExecutor(String label) {
            this.label = label;
        }
    }

    /**
     * Palette/action-sheet grouping keys. These are stable identifiers, not
     * display strings; the UI resolves them to localized section headers.
     */
    public static final String CATEGORY_SESSION = "session";
    public static final String CATEGORY_WINDOW = "window";
    public static final String CATEGORY_PANE = "pane";
    public static final String CATEGORY_TERMINAL = "terminal";
    public static final String CATEGORY_KEYBOARD = "keyboard";
    public static final String CATEGORY_CLIPBOARD = "clipboard";
    public static final String CATEGORY_APPEARANCE = "appearance";
    public static final String CATEGORY_APP = "app";
    /** The pane wall's places: Widgets, Terminal, Display. */
    public static final String CATEGORY_WALL = "wall";
    /** Installed Android apps, contributed by the palette rather than by tools. */
    public static final String CATEGORY_APPS = "apps";

    /**
     * The app state an availability predicate is allowed to see.
     *
     * <p>Kept deliberately narrow so the registry stays platform-neutral: it
     * describes conditions, not Android objects. Implemented by
     * {@code TerminalActionDispatcher} against the live Activity.
     */
    public interface ActionContext {
        boolean isSplitPanesEnabled();

        boolean hasCurrentSession();

        /** Whether the terminal currently holds selected text. */
        boolean hasSelectedText();

        /**
         * Whether the launcher's embedded keyboard is the input method in use. Defaults to
         * false, so a context built while nothing is attached reports the keyboard actions
         * unavailable rather than promising a keyboard that is not on screen.
         */
        default boolean isInAppKeyboardEnabled() {
            return false;
        }

        /** Whether the Terl desktop is on: its tools only mean something then. */
        default boolean isTerlDesktopEnabled() {
            return false;
        }
    }

    /** Whether an action can run right now, and why not when it cannot. */
    public static final class Availability {
        private static final Availability AVAILABLE = new Availability(true, 0);

        public final boolean available;
        /** Localized reason shown on a disabled palette row; {@code 0} when available. */
        @StringRes
        public final int reasonRes;

        private Availability(boolean available, @StringRes int reasonRes) {
            this.available = available;
            this.reasonRes = reasonRes;
        }

        @NonNull
        public static Availability available() {
            return AVAILABLE;
        }

        @NonNull
        public static Availability unavailable(@StringRes int reasonRes) {
            return new Availability(false, reasonRes);
        }
    }

    /** Evaluated at display/execution time, never at registration time. */
    public interface AvailabilityPredicate {
        @NonNull
        Availability evaluate(@NonNull ActionContext context);
    }

    /**
     * When a binding applies.
     *
     * <p>Deliberately an enum rather than a lambda: conditions must be printable
     * for the binding diagnostics screen and expressible in a future
     * {@code map --when} config syntax, neither of which works with an opaque
     * predicate.
     */
    public enum BindingCondition {
        /** Applies in every mode. */
        ALWAYS("always"),
        /** Only while split panes are enabled. */
        SPLITS_ON("splits-on"),
        /** Only while compatibility mode has split panes disabled. */
        SPLITS_OFF("splits-off");

        public final String label;

        BindingCondition(String label) {
            this.label = label;
        }

        public boolean holds(@NonNull ActionContext context) {
            switch (this) {
                case SPLITS_ON: return context.isSplitPanesEnabled();
                case SPLITS_OFF: return !context.isSplitPanesEnabled();
                default: return true;
            }
        }

        /** Whether two conditions can ever both hold, i.e. whether they conflict. */
        public boolean overlaps(@NonNull BindingCondition other) {
            if (this == ALWAYS || other == ALWAYS) return true;
            return this == other;
        }
    }

    /**
     * One key stroke, plus the mode in which it applies.
     *
     * <p>Conditions are what let a stroke mean different things in different
     * modes — {@code Ctrl+Alt+V} splits a pane with split panes on and pastes with
     * them off — without either meaning being a lie.
     */
    public static final class Binding {
        public final String stroke;
        public final BindingCondition condition;

        private Binding(@NonNull String stroke, @NonNull BindingCondition condition) {
            this.stroke = stroke;
            this.condition = condition;
        }

        @NonNull
        public static Binding of(@NonNull String stroke) {
            return new Binding(stroke, BindingCondition.ALWAYS);
        }

        @NonNull
        public static Binding of(@NonNull String stroke, @NonNull BindingCondition condition) {
            return new Binding(stroke, condition);
        }

        /** Builds unconditional bindings for the common case. */
        @NonNull
        public static List<Binding> all(@NonNull String... strokes) {
            List<Binding> bindings = new ArrayList<>(strokes.length);
            for (String stroke : strokes) {
                bindings.add(of(stroke));
            }
            return bindings;
        }

        @NonNull
        @Override
        public String toString() {
            return condition == BindingCondition.ALWAYS
                ? stroke
                : stroke + " (" + condition.label + ")";
        }
    }

    public static final class ToolMetadata {
        public final String name;
        public final String description;
        public final JSONObject schema;
        public final ToolRisk risk;
        public final boolean requiresConfirmation;
        public final ToolExecutor executor;

        /** Palette grouping key, or {@code null} for agent-only tools. */
        @Nullable
        public final String category;
        /** Localized short label resource, or {@code 0} when unset. */
        @StringRes
        public final int titleRes;
        /** Localized help text resource, or {@code 0} when unset. */
        @StringRes
        public final int descriptionRes;
        /**
         * Default key strokes for this action, in the binding syntax consumed by
         * the key binding resolver. Never null; empty means unbound.
         */
        @NonNull
        public final List<Binding> defaultBindings;
        /** Null means unconditionally available. */
        @Nullable
        public final AvailabilityPredicate availability;

        /**
         * The action's result is already on screen the moment it runs — a pane appeared, the
         * viewport panned, a float lifted — so the generic action-hint chip must stay quiet for
         * it. Chips are for what the screen cannot say itself: invisible results (copy, reset),
         * refusals, and events in windows the user is not looking at.
         */
        public final boolean selfEvident;

        /**
         * The tools whose result is narrated by their own motion. One table, so the judgment
         * stays reviewable in one place instead of scattered through the registrations.
         */
        private static final Set<String> SELF_EVIDENT_TOOLS =
            new HashSet<>(Arrays.asList(
                TOOL_PANE_SPLIT_VERTICAL, TOOL_PANE_SPLIT_HORIZONTAL,
                TOOL_PANE_KILL_FOCUSED, TOOL_PANE_EQUALIZE, TOOL_PANE_ROTATE,
                TOOL_PANE_MOVE_TO_EDGE, TOOL_PANE_TOGGLE_FLOAT, TOOL_PANE_RESIZE,
                TOOL_PANE_CONSUME, TOOL_PANE_EXPEL,
                // A page change is its own read-out: the page slides in. Naming it on the pill
                // ("Go to Widgets" over Home) was clutter, and wrong (developer, 2026-10-31).
                TOOL_WALL_GO, TOOL_WALL_WIDGETS, TOOL_WALL_TERMINAL, TOOL_WALL_DISPLAY,
                TOOL_WALL_ASSISTANT,
                TOOL_PANE_FOCUS_DIRECTION,
                TOOL_WINDOW_NEW, TOOL_WINDOW_CLOSE, TOOL_WINDOW_NEXT, TOOL_WINDOW_PREVIOUS,
                TOOL_SESSION_NEW, TOOL_SESSION_NEXT, TOOL_SESSION_PREVIOUS,
                TOOL_SESSION_CLOSE_CURRENT,
                // The pill says it: listening, then what became of the text.
                TOOL_VOICE_DICTATE,
                // The drawer coming up is the read-out; its name on the pill sat over the
                // drawer's own search field (developer, 2026-11-20).
                TOOL_APP_OPEN_APP_DRAWER));

        /**
         * Categories whose every tool acts on the focused pane: its text, selection, URLs,
         * transcript, splits and float, its font, the clipboard it pastes into. Home has no focused
         * pane, so the Home palette leaves these sections out whole.
         */
        public static final Set<String> TERMINAL_ONLY_CATEGORIES =
            Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
                CATEGORY_PANE, CATEGORY_TERMINAL, CATEGORY_CLIPBOARD)));

        /**
         * The terminal-only tools filed under another category: the pane's mouse mode, and the
         * actions on the current Workspace window, which Home replaces with a jump row per window.
         * One table beside the categories, so the Home rule reads in one place.
         */
        private static final Set<String> TERMINAL_ONLY_TOOLS =
            new HashSet<>(Arrays.asList(
                TOOL_MOUSE_TOGGLE,
                TOOL_WINDOW_CLOSE, TOOL_WINDOW_NEXT, TOOL_WINDOW_PREVIOUS,
                TOOL_WINDOW_RENAME, TOOL_WINDOW_RENAME_PROMPT, TOOL_WINDOW_SELECT,
                TOOL_WINDOW_MOVE, TOOL_WINDOW_MOVE_LEFT, TOOL_WINDOW_MOVE_RIGHT));

        /**
         * Whether the action only means something with a terminal pane in front of the user, so
         * the Home palette leaves it out. Derived from the category first and the short tool table
         * second; see {@link #TERMINAL_ONLY_CATEGORIES}.
         */
        public final boolean terminalOnly;

        /** Agent-only tool: no UI metadata. */
        public ToolMetadata(
            @NonNull String name,
            @NonNull String description,
            @NonNull JSONObject schema,
            @NonNull ToolRisk risk,
            boolean requiresConfirmation,
            @NonNull ToolExecutor executor
        ) {
            this(name, description, schema, risk, requiresConfirmation, executor, null, 0, 0, null, null);
        }

        public ToolMetadata(
            @NonNull String name,
            @NonNull String description,
            @NonNull JSONObject schema,
            @NonNull ToolRisk risk,
            boolean requiresConfirmation,
            @NonNull ToolExecutor executor,
            @Nullable String category,
            @StringRes int titleRes,
            @StringRes int descriptionRes,
            @Nullable List<Binding> defaultBindings
        ) {
            this(name, description, schema, risk, requiresConfirmation, executor,
                category, titleRes, descriptionRes, defaultBindings, null);
        }

        public ToolMetadata(
            @NonNull String name,
            @NonNull String description,
            @NonNull JSONObject schema,
            @NonNull ToolRisk risk,
            boolean requiresConfirmation,
            @NonNull ToolExecutor executor,
            @Nullable String category,
            @StringRes int titleRes,
            @StringRes int descriptionRes,
            @Nullable List<Binding> defaultBindings,
            @Nullable AvailabilityPredicate availability
        ) {
            this.availability = availability;
            this.name = name;
            this.description = description;
            this.schema = schema;
            this.risk = risk;
            this.requiresConfirmation = requiresConfirmation;
            this.executor = executor;
            this.category = category;
            this.titleRes = titleRes;
            this.descriptionRes = descriptionRes;
            this.defaultBindings = defaultBindings == null || defaultBindings.isEmpty()
                ? Collections.<Binding>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(defaultBindings));
            this.selfEvident = SELF_EVIDENT_TOOLS.contains(name);
            this.terminalOnly = (category != null && TERMINAL_ONLY_CATEGORIES.contains(category))
                || TERMINAL_ONLY_TOOLS.contains(name);
        }

        /** Whether this tool carries enough metadata to appear in the command palette. */
        public boolean hasUiMetadata() {
            return category != null || titleRes != 0;
        }

        /** Evaluates the availability predicate, treating "no predicate" as available. */
        @NonNull
        public Availability availabilityIn(@NonNull ActionContext context) {
            return availability == null ? Availability.available() : availability.evaluate(context);
        }

        /**
         * UI-facing projection for the command palette, action sheet, and binding
         * editor.
         */
        @NonNull
        public JSONObject toUiJson() throws JSONException {
            JSONObject json = new JSONObject();
            json.put("name", name);
            json.put("description", description);
            json.put("risk", risk.label);
            json.put("requiresConfirmation", requiresConfirmation);
            json.put("executor", executor.label);
            if (category != null) json.put("category", category);
            if (titleRes != 0) json.put("titleRes", titleRes);
            if (descriptionRes != 0) json.put("descriptionRes", descriptionRes);
            JSONArray bindings = new JSONArray();
            for (Binding binding : defaultBindings) {
                JSONObject entry = new JSONObject();
                entry.put("stroke", binding.stroke);
                entry.put("condition", binding.condition.label);
                bindings.put(entry);
            }
            json.put("defaultBindings", bindings);
            return json;
        }

    }

    /**
     * Terminal hierarchy actions. Executed by
     * {@code com.termux.app.terminal.TerminalActionDispatcher}, which requires a
     * foreground Activity and answers {@code 409 activity_not_running} otherwise.
     */
    public static final String TOOL_TERMINAL_STATE = "terminal.state";
    public static final String TOOL_WORKSPACE_SAVE = "workspace.save";
    public static final String TOOL_WORKSPACE_LOAD = "workspace.load";
    public static final String TOOL_WORKSPACE_LIST = "workspace.list";
    public static final String TOOL_WORKSPACE_DELETE = "workspace.delete";
    /** The tiling desktop's Workspace in front turns its Auto tile on or off (ADR 0050, leader+T). */
    public static final String TOOL_WORKSPACE_LAYOUT_TOGGLE = "workspace.layout.toggle";
    /** The tiling desktop's focused window floats over its place, or tiles again (#421). */
    public static final String TOOL_WINDOW_FLOAT = "window.float";
    /** The tiling desktop's focused Float shows on every Workspace, or on its own one again (#421). */
    public static final String TOOL_WINDOW_PIN = "window.pin";
    /** The tiling desktop's window in focus takes the whole room, or gives it back (#426). */
    public static final String TOOL_WINDOW_FULLSCREEN = "window.fullscreen";
    /** The desktop's focused window moves up or down to the Workspace there, left or right in its row (#439). */
    public static final String TOOL_WINDOW_MOVE_UP = "window.move_up";
    public static final String TOOL_WINDOW_MOVE_DOWN = "window.move_down";
    /** The desktop's focused window joins its neighbour's tab group (#439). */
    public static final String TOOL_WINDOW_TAB = "window.tab";
    /** The desktop opens a new full-screen window right of the one in front (ADR 0050, leader+Shift+Enter). */
    public static final String TOOL_WINDOW_NEW_BAY = "window.new_bay";
    /** Retired alias of {@link #TOOL_WINDOW_NEW_BAY}: a stored binding or extra key naming it still opens a bay to the right. */
    public static final String TOOL_WINDOW_NEW_LEFT = "window.new_left";
    /** The desktop splits the focused window along its longer side (round 3, the bar's split tool). */
    public static final String TOOL_WINDOW_SPLIT = "window.split";
    // Round 3's chord table (K1-K10, terl-decisions-2026-11-28.md): each a Terl desktop tool.
    /** Split the focused window along its shorter side (leader+Shift+J). */
    public static final String TOOL_WINDOW_SPLIT_OTHER = "window.split_other";
    /** Into the left or right column, or out of a stack on that side (leader+[ and ], niri's consume-or-expel). */
    public static final String TOOL_WINDOW_CONSUME_LEFT = "window.consume_left";
    public static final String TOOL_WINDOW_CONSUME_RIGHT = "window.consume_right";
    /** The focused column steps through a third, a half, two thirds and full (leader+R, Shift+R back). */
    public static final String TOOL_WINDOW_WIDTH_NEXT = "window.width_next";
    public static final String TOOL_WINDOW_WIDTH_PREVIOUS = "window.width_previous";
    /** The focused window 10% narrower, wider, shorter, taller (leader+minus / equals, Shift for height). */
    public static final String TOOL_WINDOW_NARROWER = "window.narrower";
    public static final String TOOL_WINDOW_WIDER = "window.wider";
    public static final String TOOL_WINDOW_SHORTER = "window.shorter";
    public static final String TOOL_WINDOW_TALLER = "window.taller";
    /** Focus the window above or below in its column, else the place there (leader+Up / Down). */
    public static final String TOOL_WINDOW_FOCUS_UP = "window.focus_up";
    public static final String TOOL_WINDOW_FOCUS_DOWN = "window.focus_down";
    /** The Workspace above or below (leader+PageUp / PageDown). */
    public static final String TOOL_WORKSPACE_PREVIOUS = "workspace.previous";
    public static final String TOOL_WORKSPACE_NEXT = "workspace.next";
    /** The focused window floats and pins to every Workspace (leader+O). */
    public static final String TOOL_WINDOW_POP_OUT = "window.pop_out";
    /** The focused column full width, or back to the width it had (leader+Shift+F, K8). */
    public static final String TOOL_WINDOW_FULL_WIDTH = "window.full_width";
    /** The strip centres the focused column (leader+C). */
    public static final String TOOL_WINDOW_CENTRE = "window.centre";
    /** Focus the first or last column (leader+Home / End). */
    public static final String TOOL_WINDOW_FOCUS_FIRST = "window.focus_first";
    public static final String TOOL_WINDOW_FOCUS_LAST = "window.focus_last";
    /** The desktop's control bar search opens, or closes (#435, #439). */
    public static final String TOOL_BAR_SEARCH = "bar.search";
    /** The desktop's edit mode opens (#439). */
    public static final String TOOL_EDIT_MODE_OPEN = "edit_mode.open";
    /** {@code workspace.go.1}…{@code .10}: the desktop goes to that Workspace (#439, leader+N). */
    public static final String TOOL_WORKSPACE_GO_PREFIX = "workspace.go.";
    /** {@code window.go.1}…{@code .10}: the desktop focuses window N of the row in front, in mark order (2026-11-29). */
    public static final String TOOL_WINDOW_GO_PREFIX = "window.go.";
    /** {@code window.send.1}…{@code .10}: the desktop sends the focused window to that Workspace (#439, leader+Shift+N). */
    public static final String TOOL_WINDOW_SEND_PREFIX = "window.send.";
    public static final String TOOL_WORKSPACE_PICKER = "workspace.picker";
    public static final String TOOL_WORKSPACE_SAVE_PROMPT = "workspace.save_prompt";
    public static final String TOOL_TERMINAL_TOGGLE_SCRATCHPAD = "terminal.toggle_scratchpad";
    public static final String TOOL_EXTRA_KEYS_EDIT = "extrakeys.edit";
    public static final String TOOL_PANE_SPLIT = "pane.split";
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
    /** The pane wall: move between the terminal and the places beside it. */
    public static final String TOOL_WALL_GO = "wall.go";
    public static final String TOOL_WALL_WIDGETS = "wall.widgets";
    public static final String TOOL_WALL_TERMINAL = "wall.terminal";
    public static final String TOOL_WALL_DISPLAY = "wall.display";
    public static final String TOOL_WALL_ASSISTANT = "wall.assistant";
    public static final String TOOL_MOUSE_TOGGLE = "mouse.toggle";
    public static final String TOOL_PANE_TOGGLE_FLOAT = "pane.toggle_float";
    public static final String TOOL_PANE_OPEN = "pane.open";
    public static final String TOOL_PANE_ROOT_SHELL = "pane.root_shell";
    /** Root restarts, started from the palette; confirmed there, and never bound to a key by default. */
    public static final String TOOL_DEVICE_RESTART = "device.restart";
    public static final String TOOL_DEVICE_RESTART_RECOVERY = "device.restart_recovery";
    public static final String TOOL_DEVICE_RESTART_BOOTLOADER = "device.restart_bootloader";

    /**
     * Tools only the command palette may start, because only its sheet asks first. Key bindings,
     * extra keys and keyboard-layout keys call the dispatcher directly, so they refuse these.
     */
    private static final Set<String> PALETTE_ONLY_TOOLS = new HashSet<>(Arrays.asList(
        TOOL_DEVICE_RESTART, TOOL_DEVICE_RESTART_RECOVERY, TOOL_DEVICE_RESTART_BOOTLOADER));

    /** Whether {@code toolName} may be started from the palette alone, never from a key. */
    public static boolean isPaletteOnly(@Nullable String toolName) {
        return toolName != null && PALETTE_ONLY_TOOLS.contains(toolName);
    }
    public static final String TOOL_PANE_LIST = "pane.list";
    public static final String TOOL_PANE_FOCUS = "pane.focus";
    public static final String TOOL_PANE_CLOSE = "pane.close";
    public static final String TOOL_PANE_WRITE = "pane.write";
    public static final String TOOL_PANE_READ = "pane.read";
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
    public static final String TOOL_KEYBOARD_CYCLE_LAYOUT = "keyboard.cycle_layout";
    public static final String TOOL_KEYBOARD_SELECT_LAYOUT = "keyboard.select_layout";
    /** The keyboard's shape — docked, floating, split — for the place and orientation on screen. */
    public static final String TOOL_KEYBOARD_CYCLE_FORM = "keyboard.cycle_form";
    public static final String TOOL_KEYBOARD_SET_FORM = "keyboard.set_form";
    public static final String TOOL_KEYBOARD_SHOW = "keyboard.show";
    public static final String TOOL_KEYBOARD_HIDE = "keyboard.hide";
    /** The keyboard's clipboard panel: the history of what was copied inside the launcher. */
    public static final String TOOL_KEYBOARD_CLIPBOARD = "keyboard.clipboard";
    /** Switches the keyboard off, so a tap no longer raises it, or back on. */
    public static final String TOOL_KEYBOARD_TOGGLE_ENABLED = "keyboard.toggle_enabled";
    /** Starts or stops a dictation on any place; the text waits in the panel for ✓ or Copy. */
    public static final String TOOL_VOICE_DICTATE = "voice.dictate";
    public static final String TOOL_MINIMAL_TOGGLE = "minimal.toggle";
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
    public static final String TOOL_WINDOW_RENAME = "window.rename";
    /** Moves the current window to another place in the row; the window stays current. */
    public static final String TOOL_WINDOW_MOVE = "window.move";
    public static final String TOOL_WINDOW_MOVE_LEFT = "window.move_left";
    public static final String TOOL_WINDOW_MOVE_RIGHT = "window.move_right";
    /** Niri's consume: the neighbour window in the row joins the current one as panes. */
    public static final String TOOL_PANE_CONSUME = "pane.consume";
    /** Niri's expel: the focused pane leaves into a new window of its own beside the current. */
    public static final String TOOL_PANE_EXPEL = "pane.expel";
    public static final String TOOL_SESSION_RENAME = "session.rename";
    public static final String TOOL_SESSION_RENAME_AT_INDEX = "session.rename_at_index";
    public static final String TOOL_PANE_RENAME = "pane.rename";
    public static final String TOOL_TERMINAL_RESET = "terminal.reset";
    public static final String TOOL_TERMINAL_JUMP_PREVIOUS_PROMPT = "terminal.jump_previous_prompt";
    public static final String TOOL_TERMINAL_JUMP_NEXT_PROMPT = "terminal.jump_next_prompt";
    public static final String TOOL_APPEARANCE_SET_WALLPAPER = "appearance.set_wallpaper";
    public static final String TOOL_APPEARANCE_TOGGLE_WALLPAPER = "appearance.toggle_wallpaper";
    public static final String TOOL_APPEARANCE_TOGGLE_CURSOR_TRAIL = "appearance.toggle_cursor_trail";
    public static final String TOOL_APPEARANCE_SURFACE_EDITOR = "appearance.surface_editor";
    public static final String TOOL_APP_OPEN_SETTINGS = "app.open_settings";
    public static final String TOOL_APP_OPEN_HELP = "app.open_help";
    public static final String TOOL_APP_OPEN_LOOK_AND_FEEL = "app.open_look_and_feel";
    public static final String TOOL_APP_OPEN_APPS_BAR = "app.open_apps_bar";
    public static final String TOOL_APP_COMMAND_PALETTE = "app.command_palette";
    /** The page switcher panel, opened above the key row as a tap on its key would. */
    public static final String TOOL_APP_PAGE_SWITCHER = "app.page_switcher";
    public static final String TOOL_APP_LAUNCH = "app.launch";
    /** A contact's card, by the lookup key that survives a rename. */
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

    private static LauncherToolRegistry instance;

    private final Map<String, ToolMetadata> tools;

    private LauncherToolRegistry() {
        Map<String, ToolMetadata> map = new LinkedHashMap<>();
        registerTerminalTools(map);
        tools = Collections.unmodifiableMap(map);
    }

    private static void registerTerminalTools(Map<String, ToolMetadata> map) {
        // Risk convention: navigation is LOW, anything spawning a shell is MEDIUM and
        // confirmed, anything terminating one is HIGH and confirmed.
        addUi(map, TOOL_TERMINAL_STATE,
            "Return the current terminal split, window, and session state.",
            schemaObject()
                .withBoolean("resetPerformance", "Reset performance counters before returning state", false, false)
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, 0, 0, null);
        // Workspace tools stay agent/CLI-only: they have no title or description resource, which
        // is what marks a tool user-facing. The palette can prompt for a single string argument
        // now, so promoting them is only a matter of adding those strings. Loading is HIGH because
        // it starts the saved programs and replace mode terminates the live workspace.
        // Only the tiling desktop runs it (TilingInput.forTool); a binding can name it.
        addUi(map, TOOL_WORKSPACE_LAYOUT_TOGGLE,
            "Turn Auto tile on or off for the Workspace in front: on, new windows split the focused one.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_workspace_layout_toggle, 0, null, REQUIRES_TERL);
        // Only the tiling desktop runs these (TilingInput.forTool, TermuxActivity); they are UI
        // tools so Settings' Shortcut keys page lists them with the Terl defaults (#439), and
        // unavailable in the palette while the Terl desktop is off. Pin has no default key.
        add(map, TOOL_WINDOW_PIN,
            "Show the focused floating window on every Workspace, or only on its own again.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL);
        addUi(map, TOOL_WINDOW_FLOAT,
            "Float the focused window over its Workspace, or tile it again.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_window_float, 0, null, REQUIRES_TERL);
        addUi(map, TOOL_WINDOW_FULLSCREEN,
            "Make the window in focus full screen on its Workspace, hiding the control bar down to a handle, or end it.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_window_fullscreen, 0, null, REQUIRES_TERL);
        addUi(map, TOOL_WINDOW_MOVE_UP,
            "Move the focused window to the Workspace above.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_window_move_up, 0, null, REQUIRES_TERL);
        addUi(map, TOOL_WINDOW_MOVE_DOWN,
            "Move the focused window to the Workspace below.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_window_move_down, 0, null, REQUIRES_TERL);
        addUi(map, TOOL_WINDOW_TAB,
            "Put the focused window in its neighbour's tab group.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_window_tab, 0, null, REQUIRES_TERL);
        addUi(map, TOOL_WINDOW_NEW_BAY,
            "Open a new full-screen terminal window to the right of the one in front.",
            schemaEmpty(),
            ToolRisk.MEDIUM, true, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_window_new_bay, 0, null, REQUIRES_TERL);
        addUi(map, TOOL_WINDOW_NEW_LEFT,
            "Retired alias of window.new_bay: opens a new full-screen terminal window to the right of the one"
                + " in front; kept so a binding naming it still reads.",
            schemaEmpty(),
            ToolRisk.MEDIUM, true, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_window_new_bay, 0, null, REQUIRES_TERL);
        addUi(map, TOOL_WINDOW_SPLIT,
            "Split the focused window along its longer side with a new terminal.",
            schemaEmpty(),
            ToolRisk.MEDIUM, true, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_window_split, 0, null, REQUIRES_TERL);
        terlTool(map, TOOL_WINDOW_SPLIT_OTHER, "Split the focused window along its shorter side with a new terminal.",
            R.string.tool_window_split_other, ToolRisk.MEDIUM);
        terlTool(map, TOOL_WINDOW_CONSUME_LEFT, "Move the focused window into the column on its left, or out of its stack to the left.",
            R.string.tool_window_consume_left, ToolRisk.LOW);
        terlTool(map, TOOL_WINDOW_CONSUME_RIGHT, "Move the focused window into the column on its right, or out of its stack to the right.",
            R.string.tool_window_consume_right, ToolRisk.LOW);
        terlTool(map, TOOL_WINDOW_WIDTH_NEXT, "Step the focused column to the next width: a third, a half, two thirds, full.",
            R.string.tool_window_width_next, ToolRisk.LOW);
        terlTool(map, TOOL_WINDOW_WIDTH_PREVIOUS, "Step the focused column back to the previous width.",
            R.string.tool_window_width_previous, ToolRisk.LOW);
        terlTool(map, TOOL_WINDOW_NARROWER, "Make the focused window a tenth narrower.",
            R.string.tool_window_narrower, ToolRisk.LOW);
        terlTool(map, TOOL_WINDOW_WIDER, "Make the focused window a tenth wider.",
            R.string.tool_window_wider, ToolRisk.LOW);
        terlTool(map, TOOL_WINDOW_SHORTER, "Make the focused window a tenth shorter.",
            R.string.tool_window_shorter, ToolRisk.LOW);
        terlTool(map, TOOL_WINDOW_TALLER, "Make the focused window a tenth taller.",
            R.string.tool_window_taller, ToolRisk.LOW);
        terlTool(map, TOOL_WINDOW_FOCUS_UP, "Focus the window above in the column, or the Workspace above.",
            R.string.tool_window_focus_up, ToolRisk.LOW);
        terlTool(map, TOOL_WINDOW_FOCUS_DOWN, "Focus the window below in the column, or the Workspace below.",
            R.string.tool_window_focus_down, ToolRisk.LOW);
        terlTool(map, TOOL_WORKSPACE_PREVIOUS, "Go to the Workspace above.",
            R.string.tool_workspace_previous, ToolRisk.LOW);
        terlTool(map, TOOL_WORKSPACE_NEXT, "Go to the Workspace below.",
            R.string.tool_workspace_next, ToolRisk.LOW);
        terlTool(map, TOOL_WINDOW_POP_OUT, "Float the focused window and show it on every Workspace.",
            R.string.tool_window_pop_out, ToolRisk.LOW);
        terlTool(map, TOOL_WINDOW_FULL_WIDTH, "Make the focused column full width, or give it back the width it had.",
            R.string.tool_window_full_width, ToolRisk.LOW);
        terlTool(map, TOOL_WINDOW_CENTRE, "Scroll the focused column to the middle of the screen.",
            R.string.tool_window_centre, ToolRisk.LOW);
        terlTool(map, TOOL_WINDOW_FOCUS_FIRST, "Focus the first column of the Workspace.",
            R.string.tool_window_focus_first, ToolRisk.LOW);
        terlTool(map, TOOL_WINDOW_FOCUS_LAST, "Focus the last column of the Workspace.",
            R.string.tool_window_focus_last, ToolRisk.LOW);
        addUi(map, TOOL_BAR_SEARCH,
            "Open the control bar's search, or put it away.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_bar_search, 0, null, REQUIRES_TERL);
        addUi(map, TOOL_EDIT_MODE_OPEN,
            "Open edit mode.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_edit_mode_open, 0, null, REQUIRES_TERL);
        // Workspace N has leader+N, sending there leader+Shift+N (0 is 10, ADR 0050); window N has no default chord.
        for (int n = 1; n <= 10; n++) {
            addUi(map, TOOL_WINDOW_GO_PREFIX + n,
                "Focus window " + n + " of the Workspace in front.",
                schemaEmpty(),
                ToolRisk.LOW, false, ToolExecutor.TERMINAL,
                CATEGORY_WINDOW, WINDOW_GO_TITLES[n - 1], 0, null, REQUIRES_TERL);
            addUi(map, TOOL_WORKSPACE_GO_PREFIX + n,
                "Go to Workspace " + n + ".",
                schemaEmpty(),
                ToolRisk.LOW, false, ToolExecutor.TERMINAL,
                CATEGORY_WINDOW, WORKSPACE_GO_TITLES[n - 1], 0, null, REQUIRES_TERL);
            addUi(map, TOOL_WINDOW_SEND_PREFIX + n,
                "Send the focused window to Workspace " + n + ".",
                schemaEmpty(),
                ToolRisk.LOW, false, ToolExecutor.TERMINAL,
                CATEGORY_WINDOW, WINDOW_SEND_TITLES[n - 1], 0, null, REQUIRES_TERL);
        }
        add(map, TOOL_WORKSPACE_SAVE,
            "Save the live session, window, and pane topology, and the program running in each pane, to ~/.termux/workspaces/<name>.json.",
            schemaObject()
                .withString("name", "Workspace file name without .json", true)
                .withBoolean("overwrite", "Replace an existing workspace file", false, false)
                .build(),
            ToolRisk.MEDIUM, true, ToolExecutor.TERMINAL);
        add(map, TOOL_WORKSPACE_LOAD,
            "Recreate a saved workspace, starting the program saved in each pane.",
            schemaObject()
                .withString("name", "Workspace file name without .json", true)
                .withEnum("mode", new String[]{"append", "replace"}, false, "append")
                .build(),
            ToolRisk.HIGH, true, ToolExecutor.TERMINAL);
        add(map, TOOL_WORKSPACE_LIST,
            "List durable terminal workspace files.",
            schemaEmpty(), ToolRisk.LOW, false, ToolExecutor.TERMINAL);
        add(map, TOOL_WORKSPACE_DELETE,
            "Delete a durable terminal workspace file.",
            schemaObject().withString("name", "Workspace file name without .json", true).build(),
            ToolRisk.HIGH, true, ToolExecutor.TERMINAL);
        // Interactive front doors for the two workspace flows the extra-keys row and palette
        // need: a picker dialog that loads a saved workspace, and the save-name prompt. The
        // dialogs themselves confirm the destructive choices, so the tools are LOW/no-confirm.
        addUi(map, TOOL_WORKSPACE_PICKER,
            "Show the saved-workspace picker and load the chosen workspace.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_SESSION, R.string.tool_workspace_picker, R.string.tool_desc_workspace_picker,
            null, REQUIRES_SPLITS);
        // The row editor's in-terminal entry: bindable, palette-visible, and usable as a
        // "tool:extrakeys.edit" key in the row itself. There is no long-press entry on the row
        // because every key already owns long press for auto-repeat and modifier toggles.
        addUi(map, TOOL_EXTRA_KEYS_EDIT,
            "Open the extra-keys row editor.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_extra_keys_edit, R.string.tool_desc_extra_keys_edit,
            null);
        addUi(map, TOOL_WORKSPACE_SAVE_PROMPT,
            "Prompt for a name and save the live session, window, and pane topology.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_SESSION, R.string.tool_workspace_save_prompt,
            R.string.tool_desc_workspace_save_prompt, null, REQUIRES_SPLITS);
        // The tiling-WM "new terminal" chord (Mod+Enter): the user asks for a pane, the layout
        // picks the axis — the focused pane's longer side, which is what dwindle does anyway.
        addUi(map, TOOL_PANE_SPLIT,
            "Open a new pane by splitting the focused pane along its longer side.",
            schemaEmpty(),
            ToolRisk.MEDIUM, true, ToolExecutor.TERMINAL,
            CATEGORY_PANE, R.string.tool_pane_split, R.string.tool_desc_pane_split,
            Collections.singletonList(Binding.of("ctrl+alt+enter", BindingCondition.SPLITS_ON)),
            REQUIRES_SPLITS);
        addUi(map, TOOL_PANE_SPLIT_VERTICAL,
            "Split the focused pane into two panes side by side.",
            schemaEmpty(),
            ToolRisk.MEDIUM, true, ToolExecutor.TERMINAL,
            CATEGORY_PANE, R.string.tool_pane_split_vertical, R.string.tool_desc_pane_split_vertical, Collections.singletonList(Binding.of("ctrl+alt+v", BindingCondition.SPLITS_ON)), REQUIRES_SPLITS);
        addUi(map, TOOL_PANE_SPLIT_HORIZONTAL,
            "Split the focused pane into two stacked panes.",
            schemaEmpty(),
            ToolRisk.MEDIUM, true, ToolExecutor.TERMINAL,
            CATEGORY_PANE, R.string.tool_pane_split_horizontal, R.string.tool_desc_pane_split_horizontal, Collections.singletonList(Binding.of("ctrl+alt+h", BindingCondition.SPLITS_ON)), REQUIRES_SPLITS);
        addUi(map, TOOL_PANE_FOCUS_DIRECTION,
            "Move pane focus in a direction.",
            schemaObject()
                .withEnum("direction", new String[]{"left", "right", "up", "down"}, true, "left")
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            // Ctrl+Arrow, with no Alt and no prefix: moving between the panes of one window is
            // the innermost move of the three, so it gets the shortest stroke, and the prefixed
            // arrows are freed for the two outer ones (windows, then sessions). The cost is that
            // Ctrl+Left/Right no longer reaches the shell's word-wise cursor movement while split
            // panes are on.
            CATEGORY_PANE, R.string.tool_pane_focus_direction, 0, Arrays.asList(
                // Alt, not Ctrl: Ctrl+Arrow is word motion in every line editor and most TUIs,
                // Alt+Arrow is claimed by far less. And the action yields the stroke to the shell
                // whenever there is no pane in that direction, so a lone pane costs nothing.
                Binding.of("alt+left", BindingCondition.SPLITS_ON),
                Binding.of("alt+right", BindingCondition.SPLITS_ON),
                Binding.of("alt+up", BindingCondition.SPLITS_ON),
                Binding.of("alt+down", BindingCondition.SPLITS_ON)), REQUIRES_SPLITS);
        addUi(map, TOOL_PANE_RESIZE,
            "Grow the focused pane toward a direction.",
            schemaObject()
                .withEnum("direction", new String[]{"left", "right", "up", "down"}, true, "left")
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_PANE, R.string.tool_pane_resize, 0, Arrays.asList(
                Binding.of("ctrl+alt+shift+left", BindingCondition.SPLITS_ON),
                Binding.of("ctrl+alt+shift+right", BindingCondition.SPLITS_ON),
                Binding.of("ctrl+alt+shift+up", BindingCondition.SPLITS_ON),
                Binding.of("ctrl+alt+shift+down", BindingCondition.SPLITS_ON)), REQUIRES_SPLITS);
        addUi(map, TOOL_PANE_KILL_FOCUSED,
            "Terminate the shell running in the focused pane.",
            schemaEmpty(),
            ToolRisk.HIGH, true, ToolExecutor.TERMINAL,
            CATEGORY_PANE, R.string.tool_pane_kill_focused, R.string.tool_desc_pane_kill_focused,
            Collections.singletonList(Binding.of("ctrl+alt+w", BindingCondition.SPLITS_ON)), REQUIRES_SESSION);
        // A preset, a page and an edge are all one enum argument, and both surfaces that bind an
        // action — the palette and the extra-keys picker — now offer a row per value instead of
        // asking the user to type one, so these three are as bindable as an argument-free action.
        addUi(map, TOOL_PANE_LAYOUT,
            "Arrange the current window using an automatic pane layout.",
            schemaObject()
                .withEnum("layout", new String[]{"stack", "grid", "dwindle", "tall", "fat", "horizontal", "vertical"},
                    true, "grid")
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_PANE, R.string.tool_pane_layout, R.string.tool_desc_pane_layout, null,
            REQUIRES_SPLITS);
        addUi(map, TOOL_PANE_EQUALIZE,
            "Reset every divider in the current window to an equal ratio.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_PANE, R.string.tool_pane_equalize, R.string.tool_desc_pane_equalize, null,
            REQUIRES_SPLITS);
        addUi(map, TOOL_PANE_ROTATE,
            "Rotate the current pane layout clockwise or counterclockwise.",
            schemaObject()
                .withEnum("direction", new String[]{"clockwise", "counterclockwise"}, false, "clockwise")
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_PANE, R.string.tool_pane_rotate, R.string.tool_desc_pane_rotate, null,
            REQUIRES_SPLITS);
        // Offered as a row per page, which is also the only way to reach the relative moves:
        // "left" and "right" have no tool of their own.
        addUi(map, TOOL_WALL_GO,
            "Show one of the pane wall's places: the widget grid, the terminal, or the display.",
            schemaObject()
                .withEnum("page", new String[]{"widgets", "terminal", "display", "left", "right"},
                    true, "terminal")
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WALL, R.string.tool_wall_go, R.string.tool_desc_wall_go, null);
        // One tool per place, with nothing to ask: these are what a finger binds — a key on the
        // extra-keys row or the in-app keyboard, a chord, a palette row — where wall.go's page
        // argument is what a script passes.
        addUi(map, TOOL_WALL_WIDGETS,
            "Show the pane wall's Widgets place.",
            schemaEmpty(), ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WALL, R.string.tool_wall_widgets, R.string.tool_desc_wall_widgets, null);
        addUi(map, TOOL_WALL_TERMINAL,
            "Show the pane wall's Terminal place.",
            schemaEmpty(), ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WALL, R.string.tool_wall_terminal, R.string.tool_desc_wall_terminal, null);
        addUi(map, TOOL_WALL_DISPLAY,
            "Show the pane wall's Display place.",
            schemaEmpty(), ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WALL, R.string.tool_wall_display, R.string.tool_desc_wall_display, null);
        addUi(map, TOOL_WALL_ASSISTANT,
            "Show the pane wall's Assistant page, adding it first when the wall has none.",
            schemaEmpty(), ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WALL, R.string.tool_wall_assistant, R.string.tool_desc_wall_assistant, null);
        // The mouse key: bindable on the row, the in-app keyboard and a chord. In the terminal
        // it makes every touch the mouse; on the Display place it swaps the keyboard for a touchpad.
        addUi(map, TOOL_MOUSE_TOGGLE,
            "Turn mouse mode on or off: touches become mouse clicks and drags in the terminal, and a touchpad takes the keyboard's place on the display.",
            schemaEmpty(), ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_KEYBOARD, R.string.tool_mouse_toggle, R.string.tool_desc_mouse_toggle, null);
        addUi(map, TOOL_PANE_MOVE_TO_EDGE,
            "Move the focused pane to an outer edge of the current window.",
            schemaObject()
                .withEnum("edge", new String[]{"left", "right", "up", "down"}, true, "left")
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_PANE, R.string.tool_pane_move_to_edge, R.string.tool_desc_pane_move_to_edge,
            null, REQUIRES_SPLITS);
        addUi(map, TOOL_PANE_ROOT_SHELL,
            "Open a pane with a root shell that keeps the Termux tools.",
            schemaEmpty(),
            ToolRisk.MEDIUM, false, ToolExecutor.TERMINAL,
            CATEGORY_PANE, R.string.tool_pane_root_shell, R.string.tool_desc_pane_root_shell,
            null, REQUIRES_ROOT_AND_SPLITS);
        addUi(map, TOOL_DEVICE_RESTART,
            "Restart the phone, through root.",
            schemaEmpty(),
            ToolRisk.HIGH, true, ToolExecutor.TERMINAL,
            CATEGORY_APP, R.string.tool_device_restart, R.string.tool_desc_device_restart,
            null, REQUIRES_ROOT);
        addUi(map, TOOL_DEVICE_RESTART_RECOVERY,
            "Restart the phone into recovery, through root.",
            schemaEmpty(),
            ToolRisk.HIGH, true, ToolExecutor.TERMINAL,
            CATEGORY_APP, R.string.tool_device_restart_recovery,
            R.string.tool_desc_device_restart_recovery, null, REQUIRES_ROOT);
        addUi(map, TOOL_DEVICE_RESTART_BOOTLOADER,
            "Restart the phone into the bootloader, through root.",
            schemaEmpty(),
            ToolRisk.HIGH, true, ToolExecutor.TERMINAL,
            CATEGORY_APP, R.string.tool_device_restart_bootloader,
            R.string.tool_desc_device_restart_bootloader, null, REQUIRES_ROOT);
        // The pane API for agents and scripts (`launcherctl pane …`, /v1/panes). Not in the palette:
        // every one of them takes an argument the palette cannot ask for, and they exist so a
        // process in a shell can show its work in a pane of its own, not for a finger.
        add(map, TOOL_PANE_OPEN,
            "Open a new pane in the current window, optionally running a command through the user's login shell. The pane is owned by the caller: only panes opened this way can be written to, read or closed through the API.",
            schemaObject()
                .withString("command", "Command line (run via sh -c) or, as a JSON array, an argv; omit for a plain shell.", false)
                .withString("cwd", "Working directory; defaults to the user's home.", false)
                .withString("title", "Session name shown on the pane.", false)
                .withBoolean("focus", "Give the new pane keyboard focus.", false, true)
                .withString("tag", "Free-form label identifying the opener (agent name, task id).", false)
                .build(),
            ToolRisk.MEDIUM, false, ToolExecutor.TERMINAL);
        add(map, TOOL_PANE_LIST,
            "List the windows and panes of the current session with their ids, titles, working directories and which were opened through the API.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL);
        add(map, TOOL_PANE_FOCUS,
            "Bring a pane to the front by id: switch to its window and focus it.",
            schemaObject().withString("id", "Pane id from pane.list or pane.open.", true).build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL);
        add(map, TOOL_PANE_CLOSE,
            "Close a pane the API opened, by id.",
            schemaObject().withString("id", "Pane id from pane.open.", true).build(),
            ToolRisk.MEDIUM, false, ToolExecutor.TERMINAL);
        add(map, TOOL_PANE_WRITE,
            "Type text into a pane the API opened.",
            schemaObject()
                .withString("id", "Pane id from pane.open.", true)
                .withString("text", "Text to type, at most 16 KiB per call.", true)
                .withBoolean("enter", "Press Enter after the text.", false, false)
                .build(),
            ToolRisk.MEDIUM, false, ToolExecutor.TERMINAL);
        add(map, TOOL_PANE_READ,
            "Read the last lines of a pane the API opened.",
            schemaObject()
                .withString("id", "Pane id from pane.open.", true)
                .withInteger("lines", "How many transcript lines, newest last.", 1, 500, 60, false)
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL);
        // Takes no argument, so unlike pane.layout this one can live in the palette and on a
        // binding. It also retains the layout it lands on, which is what makes later splits re-tile.
        addUi(map, TOOL_PANE_NEXT_LAYOUT,
            "Switch the current window to the next automatic pane layout and keep managing it.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_PANE, R.string.tool_pane_next_layout, R.string.tool_desc_pane_next_layout,
            Collections.singletonList(Binding.of("ctrl+alt+l", BindingCondition.SPLITS_ON)),
            REQUIRES_SPLITS);
        addUi(map, TOOL_PANE_TOGGLE_FLOAT,
            "Detach the focused pane into a movable floating window, or dock a floating pane back into the tiled layout.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_PANE, R.string.tool_pane_toggle_float, R.string.tool_desc_pane_toggle_float,
            Collections.singletonList(Binding.of("ctrl+alt+f", BindingCondition.SPLITS_ON)),
            REQUIRES_SPLITS);
        addUi(map, TOOL_TERMINAL_TOGGLE_SCRATCHPAD,
            "Show or hide the scratchpad: a dedicated floating terminal whose shell keeps running while hidden.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_terminal_toggle_scratchpad,
            R.string.tool_desc_terminal_toggle_scratchpad,
            Collections.singletonList(Binding.of("ctrl+alt+`", BindingCondition.SPLITS_ON)),
            REQUIRES_SPLITS);
        addUi(map, TOOL_WINDOW_NEW,
            "Create a new window with a fresh shell in the current session.",
            schemaEmpty(),
            ToolRisk.MEDIUM, true, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_window_new, R.string.tool_desc_window_new, Collections.singletonList(Binding.of("ctrl+alt+c", BindingCondition.SPLITS_ON)), REQUIRES_SPLITS);
        addUi(map, TOOL_WINDOW_CLOSE,
            "Close the current window and every pane in it.",
            schemaEmpty(),
            ToolRisk.HIGH, true, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_window_close, R.string.tool_desc_window_close, Collections.singletonList(Binding.of("ctrl+alt+x", BindingCondition.SPLITS_ON)), REQUIRES_SPLITS);
        addUi(map, TOOL_WINDOW_NEXT,
            "Switch to the next window in the current session, or to the next app on the Display place.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_window_next, R.string.tool_desc_window_next,
            Arrays.asList(
                Binding.of("ctrl+alt+]", BindingCondition.SPLITS_ON),
                Binding.of("ctrl+alt+right", BindingCondition.SPLITS_ON)), REQUIRES_SPLITS);
        addUi(map, TOOL_WINDOW_PREVIOUS,
            "Switch to the previous window in the current session, or to the previous app on the Display place.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_window_previous, R.string.tool_desc_window_previous,
            Arrays.asList(
                Binding.of("ctrl+alt+[", BindingCondition.SPLITS_ON),
                Binding.of("ctrl+alt+left", BindingCondition.SPLITS_ON)), REQUIRES_SPLITS);
        addUi(map, TOOL_SESSION_NEW,
            "Create a new terminal session, optionally named or fail-safe.",
            schemaObject()
                .withString("name", "Optional session name", false)
                .withBoolean("failsafe", "Start a fail-safe shell instead of the default login shell", false, false)
                .build(),
            ToolRisk.MEDIUM, true, ToolExecutor.TERMINAL,
            CATEGORY_SESSION, R.string.tool_session_new, R.string.tool_desc_session_new, Arrays.asList(
                Binding.of("ctrl+alt+shift+c"),
                Binding.of("ctrl+alt+c", BindingCondition.SPLITS_OFF)));
        addUi(map, TOOL_SESSION_BROWSER,
            "Open the searchable session, window, and pane browser.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_SESSION, R.string.tool_session_browser, R.string.tool_desc_session_browser,
            null, REQUIRES_SESSION);
        addUi(map, TOOL_SESSION_PANEL,
            "Open or close the sessions panel under the status row.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_SESSION, R.string.tool_session_panel, R.string.tool_desc_session_panel,
            Binding.all("ctrl+alt+shift+s"), REQUIRES_SESSION);
        addUi(map, TOOL_SESSION_CLONE_CURRENT,
            "Create a fresh terminal session at the current pane's working directory.",
            schemaEmpty(),
            ToolRisk.MEDIUM, true, ToolExecutor.TERMINAL,
            CATEGORY_SESSION, R.string.tool_session_clone_current,
            R.string.tool_desc_session_clone_current, null, REQUIRES_SESSION);
        // Ctrl+Alt+Down/Up means "next/previous session" in both modes now: pane focus moved to
        // the unprefixed Ctrl+Arrow, so the prefixed vertical arrows are free to mean the same
        // thing whether or not split panes are on.
        addUi(map, TOOL_SESSION_NEXT,
            "Switch to the next terminal session.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_SESSION, R.string.tool_session_next, R.string.tool_desc_session_next,
            Binding.all("ctrl+alt+n", "ctrl+alt+down"));
        addUi(map, TOOL_SESSION_PREVIOUS,
            "Switch to the previous terminal session.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_SESSION, R.string.tool_session_previous, R.string.tool_desc_session_previous,
            Binding.all("ctrl+alt+p", "ctrl+alt+up"));
        addUi(map, TOOL_SESSION_CLOSE_CURRENT,
            "Close the current session, including all of its windows and panes.",
            schemaEmpty(),
            ToolRisk.HIGH, true, ToolExecutor.TERMINAL,
            CATEGORY_SESSION, R.string.tool_session_close_current, R.string.tool_desc_session_close_current, Collections.singletonList(Binding.of("ctrl+alt+shift+x", BindingCondition.SPLITS_ON)), REQUIRES_SESSION);

        // Terminal view actions. These act on the focused shell or its view, so
        // they all require a current session.
        addUi(map, TOOL_TERMINAL_TOGGLE_SOFT_KEYBOARD,
            "Show or hide the keyboard.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_terminal_toggle_soft_keyboard, R.string.tool_desc_terminal_toggle_soft_keyboard,
            Binding.all("ctrl+alt+k"), REQUIRES_SESSION);
        // Layout hot-swap. Unbound by default on purpose: cycling is only useful once the user
        // has put a second layout in the ring, and a default chord would spend one of the few
        // free Ctrl+Alt letters on an action most installs never reach for.
        addUi(map, TOOL_KEYBOARD_CYCLE_LAYOUT,
            "Move the in-app keyboard to the next layout in the user's cycle.",
            schemaObject()
                .withEnum("direction", new String[]{"forward", "backward"}, false, "forward")
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_KEYBOARD, R.string.tool_keyboard_cycle_layout,
            R.string.tool_desc_keyboard_cycle_layout, null, REQUIRES_IN_APP_KEYBOARD);
        addUi(map, TOOL_KEYBOARD_SELECT_LAYOUT,
            "Switch the in-app keyboard to a layout by catalogue id, e.g. latn_dvorak.",
            schemaObject()
                .withString("layout", "Layout id, or 'main' for the launcher's own layout", true)
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_KEYBOARD, R.string.tool_keyboard_select_layout,
            R.string.tool_desc_keyboard_select_layout, null, REQUIRES_IN_APP_KEYBOARD);
        // The keyboard's shape, as opposed to its layout. Unbound by default for the same reason
        // the layout cycle is: it spends a Ctrl+Alt letter on a choice most installs make once,
        // and the key is offered on the extra-keys row and the in-app keyboard for the installs
        // that switch often.
        addUi(map, TOOL_KEYBOARD_CYCLE_FORM,
            "Move the keyboard to the next type: docked, floating, split.",
            schemaObject()
                .withEnum("direction", new String[]{"forward", "backward"}, false, "forward")
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_KEYBOARD, R.string.tool_keyboard_cycle_form,
            R.string.tool_desc_keyboard_cycle_form, null, REQUIRES_IN_APP_KEYBOARD);
        addUi(map, TOOL_KEYBOARD_SET_FORM,
            "Set the keyboard type for the place and orientation on screen.",
            schemaObject()
                .withEnum("form", new String[]{"docked", "floating", "split"}, true, "docked")
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_KEYBOARD, R.string.tool_keyboard_set_form,
            R.string.tool_desc_keyboard_set_form, null, REQUIRES_IN_APP_KEYBOARD);
        // Open and close, as opposed to terminal.toggle_soft_keyboard's one key for both: a
        // policy that hears "a text field took focus" has to be able to say which it means, and
        // the source says whether a person or a focus signal asked.
        addUi(map, TOOL_KEYBOARD_SHOW,
            "Show the on-screen keyboard.",
            schemaObject()
                .withEnum("source", new String[]{"manual", "focus"}, false, "manual")
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_KEYBOARD, R.string.tool_keyboard_show, R.string.tool_desc_keyboard_show,
            null, REQUIRES_IN_APP_KEYBOARD);
        addUi(map, TOOL_KEYBOARD_HIDE,
            "Hide the on-screen keyboard.",
            schemaObject()
                .withEnum("source", new String[]{"manual", "focus"}, false, "manual")
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_KEYBOARD, R.string.tool_keyboard_hide, R.string.tool_desc_keyboard_hide,
            null, REQUIRES_IN_APP_KEYBOARD);
        addUi(map, TOOL_KEYBOARD_CLIPBOARD,
            "Open or close the keyboard's clipboard history: the text copied inside the launcher.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_KEYBOARD, R.string.tool_keyboard_clipboard,
            R.string.tool_desc_keyboard_clipboard, null, REQUIRES_IN_APP_KEYBOARD);
        // Off and on, as opposed to hide and show: hidden, the next tap on the terminal brings the
        // keyboard back; off, only this action or the keyboard key does. Either input method.
        addUi(map, TOOL_KEYBOARD_TOGGLE_ENABLED,
            "Turn the keyboard off, so tapping the terminal no longer opens it, or back on.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_KEYBOARD, R.string.tool_keyboard_toggle_enabled,
            R.string.tool_desc_keyboard_toggle_enabled, null);
        // The voice key's dictation for places and setups without it: Home and Display, where the
        // keyboard is usually down, or Android's keyboard. No keyboard needed, launcher's or not.
        addUi(map, TOOL_VOICE_DICTATE,
            "Start dictating, or stop. The text waits in the dictation panel until the user inserts or copies it.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_KEYBOARD, R.string.tool_voice_dictate,
            R.string.tool_desc_voice_dictate, null);
        addUi(map, TOOL_TERMINAL_TOGGLE_TOOLBAR,
            "Show or hide the dock.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_terminal_toggle_toolbar, R.string.tool_desc_terminal_toggle_toolbar, null, REQUIRES_SESSION);
        addUi(map, TOOL_TERMINAL_FONT_SIZE_INCREASE,
            "Increase the terminal font size.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_terminal_font_size_increase, R.string.tool_desc_terminal_font_size_increase,
            Binding.all("ctrl+alt+plus", "ctrl+alt+shift+equals"), REQUIRES_SESSION);
        addUi(map, TOOL_TERMINAL_FONT_SIZE_DECREASE,
            "Decrease the terminal font size.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_terminal_font_size_decrease, R.string.tool_desc_terminal_font_size_decrease,
            Binding.all("ctrl+alt+minus"), REQUIRES_SESSION);
        addUi(map, TOOL_TERMINAL_FONT_SIZE_TOGGLE_COMPACT,
            "Switch the focused terminal between its font size and your smaller saved size.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_terminal_font_size_toggle_compact,
            R.string.tool_desc_terminal_font_size_toggle_compact,
            null, REQUIRES_SESSION);
        addUi(map, TOOL_TERMINAL_SELECT_URL,
            "Open the URL picker for links in the terminal scrollback.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_terminal_select_url, R.string.tool_desc_terminal_select_url,
            null, REQUIRES_SESSION);
        // Text selection had no entry point outside a long-press, which left copy_selected and
        // share_selected unreachable from a key, a tool, or the palette.
        addUi(map, TOOL_TERMINAL_SELECT_AT_CURSOR,
            "Start selecting terminal text at the shell cursor, expanded to the word under it.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_terminal_select_at_cursor,
            R.string.tool_desc_terminal_select_at_cursor,
            null, REQUIRES_SESSION);
        addUi(map, TOOL_TERMINAL_SELECT_ALL,
            "Select the whole terminal buffer, including scrollback.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_terminal_select_all,
            R.string.tool_desc_terminal_select_all,
            null, REQUIRES_SESSION);
        addUi(map, TOOL_TERMINAL_HINTS,
            "Show keyboard labels for URLs, paths, hashes, and source line references in scrollback.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_terminal_hints, R.string.tool_desc_terminal_hints,
            Binding.all("ctrl+alt+u"), REQUIRES_SESSION);
        addUi(map, TOOL_TERMINAL_SEARCH_SCROLLBACK,
            "Search the focused session's scrollback and jump to a matching row.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_terminal_search_scrollback,
            R.string.tool_desc_terminal_search_scrollback,
            Binding.all("ctrl+alt+s"), REQUIRES_SESSION);
        // Sharing sends scrollback contents to another app, so it is confirmed.
        addUi(map, TOOL_TERMINAL_SHARE_TRANSCRIPT,
            "Share the terminal transcript with another app.",
            schemaEmpty(),
            ToolRisk.MEDIUM, true, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_terminal_share_transcript, R.string.tool_desc_terminal_share_transcript, null, REQUIRES_SESSION);
        // Pasting writes clipboard contents into the shell's stdin, where a stray
        // newline runs it. Always confirmed.
        addUi(map, TOOL_CLIPBOARD_PASTE,
            "Paste the clipboard contents into the terminal.",
            schemaEmpty(),
            ToolRisk.MEDIUM, true, ToolExecutor.TERMINAL,
            CATEGORY_CLIPBOARD, R.string.tool_clipboard_paste, R.string.tool_desc_clipboard_paste,
            // Ctrl+Shift+V is what every desktop terminal pastes with, so a hardware keyboard
            // gets it too; it never collides with the pane split that owns Ctrl+Alt+V.
            Arrays.asList(Binding.of("ctrl+alt+v", BindingCondition.SPLITS_OFF),
                Binding.of("ctrl+shift+v")),
            REQUIRES_SESSION);

        // Actions carrying a required argument. The palette skips these because it
        // has nowhere to prompt; they are reachable from keybinds and remotely.
        addUi(map, TOOL_WINDOW_SELECT,
            "Switch to a window by its zero-based index in the current session.",
            schemaObject()
                .withInteger("index", "Zero-based window index", 0, 64, 0, true)
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            // The digit supplies the index, the same way it does for the session tool below.
            CATEGORY_WINDOW, R.string.tool_window_select, 0, Arrays.asList(
                Binding.of("ctrl+alt+1", BindingCondition.SPLITS_ON),
                Binding.of("ctrl+alt+2", BindingCondition.SPLITS_ON),
                Binding.of("ctrl+alt+3", BindingCondition.SPLITS_ON),
                Binding.of("ctrl+alt+4", BindingCondition.SPLITS_ON),
                Binding.of("ctrl+alt+5", BindingCondition.SPLITS_ON),
                Binding.of("ctrl+alt+6", BindingCondition.SPLITS_ON),
                Binding.of("ctrl+alt+7", BindingCondition.SPLITS_ON),
                Binding.of("ctrl+alt+8", BindingCondition.SPLITS_ON),
                Binding.of("ctrl+alt+9", BindingCondition.SPLITS_ON)), REQUIRES_SPLITS);
        // Reordering the row: the keyboard's and the agent's form of dragging a chip along the
        // window bar. window.move carries its place: its one free-text argument makes it the
        // palette's "Move window to…" row, which asks for left, right or a place, and it names
        // itself the same way in the keybind picker; the two one-step forms are the plain rows.
        // No default stroke: every free one near the window keys is one a shell or an editor
        // also wants.
        addUi(map, TOOL_WINDOW_MOVE,
            "Move the current window to another place in the current session's row: 'left' or"
                + " 'right' one place, or a place counted from 1. The window stays current.",
            schemaObject()
                .withString("to", "left, right, or the place in the row counted from 1", true)
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_window_move, 0, null, REQUIRES_SPLITS);
        addUi(map, TOOL_WINDOW_MOVE_LEFT,
            "Move the current window one place left in the current session's row.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_window_move_left, 0, null, REQUIRES_SPLITS);
        addUi(map, TOOL_WINDOW_MOVE_RIGHT,
            "Move the current window one place right in the current session's row.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_window_move_right, 0, null, REQUIRES_SPLITS);
        // Consume and expel, Niri's column moves on the row (ColumnPolicy), on Niri's own keys:
        // Mod+Comma consumes the window on the right into the focused column, Mod+Period expels
        // the focused window from it. Ctrl+Alt+, and Ctrl+Alt+. were free beside the window keys,
        // whose [ and ] already step between windows. The side is an optional argument with the
        // right as its default, so each is one plain palette row.
        addUi(map, TOOL_PANE_CONSUME,
            "Pull the window next to the current one in the row into the current window, as panes"
                + " beside its focused pane; that window leaves the row. 'from' picks the"
                + " neighbour: right (default) or left. No session closes.",
            schemaObject()
                .withEnum("from", new String[]{"right", "left"}, false, "right")
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_PANE, R.string.tool_pane_consume, 0,
            Collections.singletonList(Binding.of("ctrl+alt+,", BindingCondition.SPLITS_ON)),
            REQUIRES_SPLITS);
        addUi(map, TOOL_PANE_EXPEL,
            "Push the focused pane out of the current window into a new window of its own, right"
                + " after the current one in the row ('to': right, the default) or right before"
                + " it (left). The new window becomes current. No session closes.",
            schemaObject()
                .withEnum("to", new String[]{"right", "left"}, false, "right")
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_PANE, R.string.tool_pane_expel, 0,
            Collections.singletonList(Binding.of("ctrl+alt+.", BindingCondition.SPLITS_ON)),
            REQUIRES_SPLITS);
        // The three rename tools name the three things the UI names, and nothing else:
        // session.rename a drawer row, window.rename a window-bar tab, pane.rename one shell. The
        // ids used to be rotated one step — window.rename renamed the session and session.rename
        // renamed the shell — which made every stroke and every palette row read as a lie and left
        // the window itself unnameable.
        addUi(map, TOOL_WINDOW_RENAME,
            "Rename the current window, the tab it occupies in the window bar. Names are capped"
                + " at 14 characters; an empty name restores the automatic process/directory label.",
            schemaObject()
                .withString("name",
                    "New name, capped at 14 characters. Empty restores the automatic label.", true)
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_window_rename, 0, null, REQUIRES_SPLITS);
        addUi(map, TOOL_SESSION_RENAME,
            "Rename the current session, the drawer row that holds the windows. Names are capped"
                + " at 8 characters; an empty name clears the label.",
            schemaObject()
                .withString("name",
                    "New name, capped at 8 characters. Empty clears the label.", true)
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_SESSION, R.string.tool_session_rename, 0, null, REQUIRES_SPLITS);
        addUi(map, TOOL_PANE_RENAME,
            "Rename the focused pane's shell. An empty name restores the unnamed default.",
            schemaObject()
                .withString("name",
                    "New name for the shell. Empty restores the default.", true)
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_PANE, R.string.tool_pane_rename, 0, null, REQUIRES_SESSION);
        // A separate tool rather than an optional index on session.rename, because it names a
        // session the user is not currently in — the panel's and the palette's session rows can
        // point at any of them.
        //
        // index is declared before name so a positional invocation
        // (`map … session.rename_at_index 1 work`) fills them in the order a reader expects.
        addUi(map, TOOL_SESSION_RENAME_AT_INDEX,
            "Rename a session by its zero-based index. Names are capped at 8"
                + " characters; an empty name clears the label.",
            schemaObject()
                .withInteger("index", "Zero-based session index", 0, 64, 0, true)
                .withString("name",
                    "New name, capped at 8 characters. Empty clears the label.", true)
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_SESSION, R.string.tool_session_rename_at_index, 0, null, REQUIRES_SPLITS);
        // Reset clears the emulator state and scrollback; the shell survives.
        // The space bar's north swipe opens this, but that lives in the keyboard layout file
        // as a tool: key rather than in a binding here — see bottom_row.xml.
        addUi(map, TOOL_APP_COMMAND_PALETTE,
            "Open the searchable command palette.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_APP, R.string.tool_app_command_palette, R.string.tool_desc_app_command_palette,
            Binding.all("ctrl+alt+shift+p", "ctrl+alt+space>p"));
        // The key's own touch is handled by the row (it slides along the panel); this is the
        // plain click: an accessibility tap or a script, which opens the panel as a tap would.
        addUi(map, TOOL_APP_PAGE_SWITCHER,
            "Open the page switcher above the key row.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_APP, R.string.tool_app_page_switcher, R.string.tool_desc_app_page_switcher,
            null);
        // Required 'query' keeps this out of the palette's tool rows; the palette
        // contributes one Apps row per installed app instead, and each row runs
        // this tool. Unbound by default: which app deserves a stroke is personal.
        addUi(map, TOOL_APP_LAUNCH,
            "Launch an installed app by package name, label, or stable id.",
            schemaObject()
                .withString("query", "Package name, app label, or stableId to launch", true)
                .build(),
            ToolRisk.MEDIUM, false, ToolExecutor.TERMINAL,
            CATEGORY_APPS, R.string.tool_app_launch, R.string.tool_desc_app_launch, null);
        // The contact twin of app.launch: the palette's Contacts rows supply the key per row, so
        // the tool carries no palette metadata of its own. The lookup key is the identity a rename
        // or a namesake cannot move; contact_id only speeds the provider's lookup.
        add(map, TOOL_CONTACT_OPEN,
            "Open a contact's card in the Contacts app by lookup key.",
            schemaObject()
                .withString("lookup_key", "Contact lookup key", true)
                .withLong("contact_id", "Contact id, a hint for the lookup",
                    0, JSON_SAFE_INTEGER_MAX, 0, false)
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL);
        addUi(map, TOOL_TERMINAL_ACTION_SHEET,
            "Open the terminal action sheet.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_terminal_action_sheet, R.string.tool_desc_terminal_action_sheet,
            Binding.all("ctrl+alt+m"), REQUIRES_SESSION);
        // Ctrl+Alt+left/right reach the sessions browser only with split panes off; with them
        // on the multiplexer claims the arrows for pane focus.
        addUi(map, TOOL_APP_OPEN_APP_DRAWER,
            "Open the app drawer.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_APP, R.string.tool_app_open_app_drawer, R.string.tool_desc_app_open_app_drawer,
            Collections.emptyList());
        addUi(map, TOOL_APP_OPEN_DRAWER,
            "Open the sessions browser.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_APP, R.string.tool_app_open_drawer, R.string.tool_desc_app_open_drawer,
            Collections.singletonList(Binding.of("ctrl+alt+right", BindingCondition.SPLITS_OFF)));
        addUi(map, TOOL_APP_CLOSE_DRAWER,
            "Close the sessions browser.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_APP, R.string.tool_app_close_drawer, R.string.tool_desc_app_close_drawer,
            Collections.singletonList(Binding.of("ctrl+alt+left", BindingCondition.SPLITS_OFF)));
        // The digit strokes supply the index, so this needs no palette entry of its
        // own; the resolver derives the argument from the key.
        addUi(map, TOOL_SESSION_ACTIVATE_BY_INDEX,
            "Switch to a session by its one-based position in the session list.",
            schemaObject()
                .withInteger("index", "Zero-based session index", 0, 64, 0, true)
                .build(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            // Shifted digits with split panes on, where the plain digits pick a window inside the
            // session; plain digits with them off, where there are no windows to pick.
            CATEGORY_SESSION, R.string.tool_session_activate_by_index, 0, Arrays.asList(
                Binding.of("ctrl+alt+shift+1"), Binding.of("ctrl+alt+shift+2"),
                Binding.of("ctrl+alt+shift+3"), Binding.of("ctrl+alt+shift+4"),
                Binding.of("ctrl+alt+shift+5"), Binding.of("ctrl+alt+shift+6"),
                Binding.of("ctrl+alt+shift+7"), Binding.of("ctrl+alt+shift+8"),
                Binding.of("ctrl+alt+shift+9"),
                Binding.of("ctrl+alt+1", BindingCondition.SPLITS_OFF),
                Binding.of("ctrl+alt+2", BindingCondition.SPLITS_OFF),
                Binding.of("ctrl+alt+3", BindingCondition.SPLITS_OFF),
                Binding.of("ctrl+alt+4", BindingCondition.SPLITS_OFF),
                Binding.of("ctrl+alt+5", BindingCondition.SPLITS_OFF),
                Binding.of("ctrl+alt+6", BindingCondition.SPLITS_OFF),
                Binding.of("ctrl+alt+7", BindingCondition.SPLITS_OFF),
                Binding.of("ctrl+alt+8", BindingCondition.SPLITS_OFF),
                Binding.of("ctrl+alt+9", BindingCondition.SPLITS_OFF)));
        // Prompt variants open the anchored rename editor; the argument-taking window.rename /
        // session.rename / pane.rename remain the remote and scripted path.
        //
        // Case is the split, and each case names a different thing rather than the same thing twice:
        // Ctrl+Alt+r renames the window (the tab), Ctrl+Alt+R (shifted) renames the session (the
        // drawer row). With splits off there is no window and no session, so Ctrl+Alt+r names the
        // pane instead of being dead. The pane keeps no shifted stroke: renaming individual shells
        // belongs to the palette and the drawer, and a third stroke here would be one nobody
        // remembers.
        addUi(map, TOOL_WINDOW_RENAME_PROMPT,
            "Open the rename editor for the current window.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, R.string.tool_window_rename_prompt, R.string.tool_desc_window_rename_prompt,
            Collections.singletonList(Binding.of("ctrl+alt+r", BindingCondition.SPLITS_ON)),
            REQUIRES_SPLITS);
        addUi(map, TOOL_SESSION_RENAME_PROMPT,
            "Open the rename editor for the current session.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_SESSION, R.string.tool_session_rename_prompt, R.string.tool_desc_session_rename_prompt,
            Collections.singletonList(Binding.of("ctrl+alt+shift+r", BindingCondition.SPLITS_ON)),
            REQUIRES_SPLITS);
        addUi(map, TOOL_PANE_RENAME_PROMPT,
            "Open the rename editor for the focused pane's shell.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_PANE, R.string.tool_pane_rename_prompt, R.string.tool_desc_pane_rename_prompt,
            Collections.singletonList(Binding.of("ctrl+alt+r", BindingCondition.SPLITS_OFF)),
            REQUIRES_SESSION);

        // Selection-dependent actions. Availability tracks the live selection, so
        // these grey out with a reason instead of silently doing nothing.
        addUi(map, TOOL_TERMINAL_SHARE_SELECTED,
            "Share the currently selected terminal text with another app.",
            schemaEmpty(),
            ToolRisk.MEDIUM, true, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_terminal_share_selected,
            R.string.tool_desc_terminal_share_selected, null, REQUIRES_SELECTION);
        addUi(map, TOOL_CLIPBOARD_COPY_SELECTED,
            "Copy the currently selected terminal text to the clipboard.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_CLIPBOARD, R.string.tool_clipboard_copy_selected,
            R.string.tool_desc_clipboard_copy_selected, null, REQUIRES_SELECTION);

        // Appearance and settings navigation. These act on the app rather than a
        // shell, so they carry no session requirement.
        addUi(map, TOOL_APPEARANCE_SET_WALLPAPER,
            "Open the wallpaper picker.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_APPEARANCE, R.string.tool_appearance_set_wallpaper, R.string.tool_desc_appearance_set_wallpaper, null);
        // Persists an appearance change, so it is confirmed for remote callers.
        addUi(map, TOOL_APPEARANCE_TOGGLE_WALLPAPER,
            "Turn the terminal background wallpaper on or off.",
            schemaEmpty(),
            ToolRisk.MEDIUM, true, ToolExecutor.TERMINAL,
            CATEGORY_APPEARANCE, R.string.tool_appearance_toggle_wallpaper, R.string.tool_desc_appearance_toggle_wallpaper, null);
        // Persists an appearance change, so it is confirmed for remote callers.
        addUi(map, TOOL_APPEARANCE_TOGGLE_CURSOR_TRAIL,
            "Turn the animated cursor trail on or off.",
            schemaEmpty(),
            ToolRisk.MEDIUM, true, ToolExecutor.TERMINAL,
            CATEGORY_APPEARANCE, R.string.tool_appearance_toggle_cursor_trail, R.string.tool_desc_appearance_toggle_cursor_trail, null);
        addUi(map, TOOL_APPEARANCE_SURFACE_EDITOR,
            "Enter the dock and surface tuning mode.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_APPEARANCE, R.string.tool_appearance_surface_editor, R.string.tool_desc_appearance_surface_editor, null);
        addUi(map, TOOL_APP_OPEN_SETTINGS,
            "Open the launcher settings screen.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_APP, R.string.tool_app_open_settings, R.string.tool_desc_app_open_settings, null);
        addUi(map, TOOL_APP_OPEN_HELP,
            "Open help for the place the wall is on.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_APP, R.string.tool_app_open_help, R.string.tool_desc_app_open_help, null);
        addUi(map, TOOL_APP_OPEN_LOOK_AND_FEEL,
            "Open the look and feel settings.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_APP, R.string.tool_app_open_look_and_feel, R.string.tool_desc_app_open_look_and_feel, null);
        addUi(map, TOOL_APP_OPEN_APPS_BAR,
            "Open the apps bar settings.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_APP, R.string.tool_app_open_apps_bar, R.string.tool_desc_app_open_apps_bar, null);
        // The corner tab's minimal button, for any page: on and off, Home included, though only
        // the windows wear minimal mode.
        addUi(map, TOOL_MINIMAL_TOGGLE,
            "Turn minimal mode on or off: the windows show only their content, or come back.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_APP, R.string.tool_minimal_toggle, R.string.tool_desc_minimal_toggle, null);
        addUi(map, TOOL_TERMINAL_RESET,
            "Reset the terminal emulator state for the focused shell.",
            schemaEmpty(),
            ToolRisk.MEDIUM, true, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_terminal_reset, R.string.tool_desc_terminal_reset, null, REQUIRES_SESSION);
        // Both need the shell to emit OSC 133 marks, which REQUIRES_SESSION cannot express; they report
        // "no prompt marks" at execution time rather than being greyed out.
        // A diagnostic, so it is bound to nothing by default: an inspector that needs a chord to open
        // cannot report that chord's own events.
        addUi(map, TOOL_APP_KEY_INSPECTOR,
            "Open or close the key inspector overlay, which reports each key event and the bytes it sends.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_APP, R.string.tool_app_key_inspector, R.string.tool_desc_app_key_inspector, null);
        addUi(map, TOOL_TERMINAL_JUMP_PREVIOUS_PROMPT,
            "Scroll the terminal to the previous shell prompt. Needs OSC 133 shell integration.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_terminal_jump_previous_prompt, R.string.tool_desc_terminal_jump_previous_prompt,
            null, REQUIRES_SESSION);
        addUi(map, TOOL_TERMINAL_JUMP_NEXT_PROMPT,
            "Scroll the terminal to the next shell prompt. Needs OSC 133 shell integration.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_TERMINAL, R.string.tool_terminal_jump_next_prompt, R.string.tool_desc_terminal_jump_next_prompt,
            null, REQUIRES_SESSION);

        // Terminal fonts. Appearance rather than a category of their own: a font is what the
        // terminal looks like, and a one-tool section reads as a mistake in the palette.
        addUi(map, TOOL_FONTS_PICK,
            "Open the terminal font picker: bundled catalog of installable families, and the"
                + " Nerd icon, ligature and weight toggles.",
            schemaEmpty(),
            ToolRisk.LOW, false, ToolExecutor.TERMINAL,
            CATEGORY_APPEARANCE, R.string.tool_fonts_pick, R.string.tool_desc_fonts_pick, null);
        // Required 'id' keeps this out of the palette's tool rows, the same way app.launch's
        // 'query' does; the picker screen is the interactive front door. MEDIUM and confirmed
        // because it spends multiple megabytes of the user's data and then changes every glyph
        // on screen.
        addUi(map, TOOL_FONTS_INSTALL,
            "Download, verify and activate a font family from the bundled catalog, writing"
                + " ~/.termux/fonts.d/10-launcher.conf. Toggles default to the family's own"
                + " recommended values when omitted.",
            schemaObject()
                .withString("id", "Catalog family id, for example maple-mono", true)
                .withBoolean("nerd_icons", "Map U+E000-U+F8FF to the bundled Nerd Font symbols face",
                    false, true)
                .withEnum("ligatures", new String[]{"never", "cursor", "always"}, false, "cursor")
                .withInteger("weight",
                    "Regular-face wght for a variable family; 0 keeps the family default",
                    0, 1000, 0, false)
                .build(),
            ToolRisk.MEDIUM, true, ToolExecutor.TERMINAL,
            CATEGORY_APPEARANCE, R.string.tool_fonts_install, 0, null);
    }

    @NonNull
    public static synchronized LauncherToolRegistry getInstance() {
        if (instance == null) {
            instance = new LauncherToolRegistry();
        }
        return instance;
    }

    /** Resets the singleton for unit tests. */
    static synchronized void resetForTesting() {
        instance = null;
    }

    @NonNull
    public List<ToolMetadata> getTools() {
        return new ArrayList<>(tools.values());
    }

    @Nullable
    public ToolMetadata getTool(@Nullable String name) {
        if (name == null) return null;
        // The surface editor used to be listed as the glass lab; old bindings and scripts that
        // still say so resolve to the same tool rather than to nothing.
        if ("appearance.glass_lab".equals(name)) name = TOOL_APPEARANCE_SURFACE_EDITOR;
        return tools.get(name);
    }

    /**
     * Whether only the Terl desktop runs {@code name} (#439): float, full screen, move up and down,
     * tab group, the bar's search, edit mode, and go to / send to Workspace N. They are UI tools
     * (palette, extra keys, Settings, bindings) only while the Terl switch is on.
     */
    public static boolean isTerlOnlyTool(@Nullable String name) {
        if (name == null) return false;
        switch (name) {
            case TOOL_WINDOW_FLOAT:
            case TOOL_WINDOW_FULLSCREEN:
            case TOOL_WINDOW_MOVE_UP:
            case TOOL_WINDOW_MOVE_DOWN:
            case TOOL_WINDOW_TAB:
            case TOOL_WINDOW_NEW_BAY:
            case TOOL_WINDOW_NEW_LEFT:
            case TOOL_WINDOW_SPLIT:
            case TOOL_WINDOW_SPLIT_OTHER:
            case TOOL_WINDOW_CONSUME_LEFT:
            case TOOL_WINDOW_CONSUME_RIGHT:
            case TOOL_WINDOW_WIDTH_NEXT:
            case TOOL_WINDOW_WIDTH_PREVIOUS:
            case TOOL_WINDOW_NARROWER:
            case TOOL_WINDOW_WIDER:
            case TOOL_WINDOW_SHORTER:
            case TOOL_WINDOW_TALLER:
            case TOOL_WINDOW_FOCUS_UP:
            case TOOL_WINDOW_FOCUS_DOWN:
            case TOOL_WORKSPACE_PREVIOUS:
            case TOOL_WORKSPACE_NEXT:
            case TOOL_WINDOW_POP_OUT:
            case TOOL_WINDOW_FULL_WIDTH:
            case TOOL_WINDOW_CENTRE:
            case TOOL_WINDOW_FOCUS_FIRST:
            case TOOL_WINDOW_FOCUS_LAST:
            case TOOL_WORKSPACE_LAYOUT_TOGGLE:
            case TOOL_BAR_SEARCH:
            case TOOL_EDIT_MODE_OPEN:
                return true;
            default:
                return name.startsWith(TOOL_WORKSPACE_GO_PREFIX) || name.startsWith(TOOL_WINDOW_SEND_PREFIX)
                    || name.startsWith(TOOL_WINDOW_GO_PREFIX);
        }
    }

    /**
     * The title a tool wears where bindings are named (hint card, Settings, the hint after a key):
     * with the Terl desktop on, the keys it rebinds say what they do there: Overview, Focus left.
     */
    @StringRes
    public static int titleRes(@NonNull ToolMetadata tool) {
        if (!sTerlTools) return tool.titleRes;
        switch (tool.name) {
            case TOOL_SESSION_BROWSER: return R.string.tool_terl_overview;
            case TOOL_WINDOW_PREVIOUS: return R.string.tool_terl_focus_left;
            case TOOL_WINDOW_NEXT: return R.string.tool_terl_focus_right;
            case TOOL_SESSION_PREVIOUS: return R.string.tool_terl_focus_up;
            case TOOL_SESSION_NEXT: return R.string.tool_terl_focus_down;
            default: return tool.titleRes;
        }
    }

    /**
     * The tools Terl retires: every shell is a window there (ADR 0037), so no pane is split
     * inside one, and {@code window.new_left} is gone for {@code window.new_bay} (ADR 0050).
     * Whether they are retired now is {@link #retired}'s to say.
     */
    public static boolean isRetiredUnderTerl(@Nullable String name) {
        return TOOL_PANE_SPLIT.equals(name) || TOOL_PANE_SPLIT_VERTICAL.equals(name)
            || TOOL_PANE_SPLIT_HORIZONTAL.equals(name) || TOOL_WINDOW_NEW_LEFT.equals(name);
    }

    /**
     * The one owner of "retired now": {@code name} is one Terl retires and Terl's table is in
     * force ({@code terlTable}, the running desktop's, not the switch alone). The key resolver asks
     * it for the table it builds; the palette and Settings ask it through {@link #getUiTools()}
     * with the flag the resolver sets ({@link #setTerlDesktop}), so a split that does not resolve
     * is never offered, and one that resolves (the switch flipped, the desktop not yet running) is.
     */
    public static boolean retired(@Nullable String name, boolean terlTable) {
        return terlTable && isRetiredUnderTerl(name);
    }

    /**
     * Whether {@code name} is retired by the table in force now ({@link #setTerlDesktop}): for a
     * list built outside {@link #getUiTools()}, such as the Dock's picker.
     */
    public static boolean retiredNow(@Nullable String name) {
        return retired(name, sTerlTools);
    }

    /** Whether {@code name} is listed with Terl's table in force or not. */
    private static boolean listedUnder(@NonNull String name, boolean terlTable) {
        return terlTable ? !retired(name, true) : !isTerlOnlyTool(name);
    }

    /** Whether Terl's table is in force, which decides which tools are listed. */
    private static volatile boolean sTerlTools;

    /**
     * Set by the key resolver with the table it builds (the running desktop's): the lists below
     * follow it, so they and the resolver never disagree.
     */
    public static void setTerlDesktop(boolean on) {
        sTerlTools = on;
    }

    /** Tools carrying UI metadata, in registration order; the Terl-only ones while the switch is on. */
    @NonNull
    public List<ToolMetadata> getUiTools() {
        return getUiTools(sTerlTools);
    }

    /** As {@link #getUiTools()} with the Terl switch given. */
    @NonNull
    public List<ToolMetadata> getUiTools(boolean terlDesktop) {
        List<ToolMetadata> out = new ArrayList<>();
        for (ToolMetadata tool : tools.values()) {
            if (tool.hasUiMetadata() && listedUnder(tool.name, terlDesktop)) {
                out.add(tool);
            }
        }
        return out;
    }

    /**
     * UI tools grouped by {@link ToolMetadata#category}, preserving registration
     * order both between and within groups. Tools without a category are omitted.
     */
    @NonNull
    public Map<String, List<ToolMetadata>> getUiToolsByCategory() {
        Map<String, List<ToolMetadata>> grouped = new LinkedHashMap<>();
        for (ToolMetadata tool : tools.values()) {
            if (tool.category == null) continue;
            if (!listedUnder(tool.name, sTerlTools)) continue;
            List<ToolMetadata> group = grouped.get(tool.category);
            if (group == null) {
                group = new ArrayList<>();
                grouped.put(tool.category, group);
            }
            group.add(tool);
        }
        return grouped;
    }

    private static void add(
        @NonNull Map<String, ToolMetadata> map,
        @NonNull String name,
        @NonNull String description,
        @NonNull JSONObject schema,
        @NonNull ToolRisk risk,
        boolean requiresConfirmation,
        @NonNull ToolExecutor executor
    ) {
        map.put(name, new ToolMetadata(name, description, schema, risk, requiresConfirmation, executor));
    }

    /**
     * Registers a tool that is also exposed in the command palette / action sheet.
     *
     * <p>Only add a tool here once {@code TerminalActionDispatcher} can execute
     * it, otherwise the palette advertises an action that answers 501.
     */
    /** A Terl desktop tool with no arguments, listed by Settings and the palette only with the switch on. */
    private static void terlTool(@NonNull Map<String, ToolMetadata> map, @NonNull String name,
                                 @NonNull String description, int title, @NonNull ToolRisk risk) {
        addUi(map, name, description, schemaEmpty(), risk, risk != ToolRisk.LOW, ToolExecutor.TERMINAL,
            CATEGORY_WINDOW, title, 0, null, REQUIRES_TERL);
    }

    private static void addUi(
        @NonNull Map<String, ToolMetadata> map,
        @NonNull String name,
        @NonNull String description,
        @NonNull JSONObject schema,
        @NonNull ToolRisk risk,
        boolean requiresConfirmation,
        @NonNull ToolExecutor executor,
        @NonNull String category,
        @StringRes int titleRes,
        @StringRes int descriptionRes,
        @Nullable List<Binding> defaultBindings
    ) {
        addUi(map, name, description, schema, risk, requiresConfirmation, executor,
            category, titleRes, descriptionRes, defaultBindings, null);
    }

    private static void addUi(
        @NonNull Map<String, ToolMetadata> map,
        @NonNull String name,
        @NonNull String description,
        @NonNull JSONObject schema,
        @NonNull ToolRisk risk,
        boolean requiresConfirmation,
        @NonNull ToolExecutor executor,
        @NonNull String category,
        @StringRes int titleRes,
        @StringRes int descriptionRes,
        @Nullable List<Binding> defaultBindings,
        @Nullable AvailabilityPredicate availability
    ) {
        map.put(name, new ToolMetadata(name, description, schema, risk, requiresConfirmation, executor,
            category, titleRes, descriptionRes, defaultBindings, availability));
    }

    /** Pane and window actions are meaningless while compatibility mode is on. */
    private static final AvailabilityPredicate REQUIRES_SPLITS = context ->
        context.isSplitPanesEnabled()
            ? Availability.available()
            : Availability.unavailable(R.string.palette_unavailable_splits_disabled);

    private static final int[] WORKSPACE_GO_TITLES = {
        R.string.tool_workspace_go_1, R.string.tool_workspace_go_2, R.string.tool_workspace_go_3,
        R.string.tool_workspace_go_4, R.string.tool_workspace_go_5, R.string.tool_workspace_go_6,
        R.string.tool_workspace_go_7, R.string.tool_workspace_go_8, R.string.tool_workspace_go_9,
        R.string.tool_workspace_go_10};
    private static final int[] WINDOW_GO_TITLES = {
        R.string.tool_window_go_1, R.string.tool_window_go_2, R.string.tool_window_go_3,
        R.string.tool_window_go_4, R.string.tool_window_go_5, R.string.tool_window_go_6,
        R.string.tool_window_go_7, R.string.tool_window_go_8, R.string.tool_window_go_9,
        R.string.tool_window_go_10};
    private static final int[] WINDOW_SEND_TITLES = {
        R.string.tool_window_send_1, R.string.tool_window_send_2, R.string.tool_window_send_3,
        R.string.tool_window_send_4, R.string.tool_window_send_5, R.string.tool_window_send_6,
        R.string.tool_window_send_7, R.string.tool_window_send_8, R.string.tool_window_send_9,
        R.string.tool_window_send_10};

    /** Actions only the Terl desktop runs. */
    private static final AvailabilityPredicate REQUIRES_TERL = context ->
        context.isTerlDesktopEnabled()
            ? Availability.available()
            : Availability.unavailable(R.string.palette_unavailable_terl_off);

    /** Actions that run a command as root. */
    private static final AvailabilityPredicate REQUIRES_ROOT = context ->
        com.termux.privileged.PrivilegedBackendManager.getInstance().isRootActive()
            ? Availability.available()
            : Availability.unavailable(R.string.palette_unavailable_no_root);

    /** Actions that need a root shell and a pane to put it in. */
    private static final AvailabilityPredicate REQUIRES_ROOT_AND_SPLITS = context ->
        !com.termux.privileged.PrivilegedBackendManager.getInstance().isRootActive()
            ? Availability.unavailable(R.string.palette_unavailable_no_root)
            : REQUIRES_SPLITS.evaluate(context);

    /** Actions that operate on the current text selection. */
    private static final AvailabilityPredicate REQUIRES_SELECTION = context ->
        context.hasSelectedText()
            ? Availability.available()
            : Availability.unavailable(R.string.palette_unavailable_no_selection);

    /** Actions that act on the focused shell. */
    private static final AvailabilityPredicate REQUIRES_IN_APP_KEYBOARD = context ->
        context.isInAppKeyboardEnabled()
            ? Availability.available()
            : Availability.unavailable(R.string.palette_unavailable_no_in_app_keyboard);

    private static final AvailabilityPredicate REQUIRES_SESSION = context ->
        context.hasCurrentSession()
            ? Availability.available()
            : Availability.unavailable(R.string.palette_unavailable_no_session);

    /**
     * An argument a tool used to take and no longer does: older keybind files and callers still
     * pass it, and it is accepted and ignored rather than rejected. {@code workspace.save} had
     * {@code captureCommands}, {@code workspace.load} had {@code runCommands}; both now always
     * happen.
     */
    public static boolean isRetiredArgument(@NonNull String tool, @NonNull String argument) {
        return (TOOL_WORKSPACE_SAVE.equals(tool) && "captureCommands".equals(argument))
            || (TOOL_WORKSPACE_LOAD.equals(tool) && "runCommands".equals(argument));
    }

    private static JSONObject schemaEmpty() {
        JSONObject schema = new JSONObject();
        try {
            schema.put("type", "object");
            schema.put("properties", new JSONObject());
            schema.put("additionalProperties", false);
        } catch (JSONException ignored) {
        }
        return schema;
    }

    private static SchemaBuilder schemaObject() {
        return new SchemaBuilder();
    }

    private static final class SchemaBuilder {
        private final JSONObject properties = new JSONObject();
        private final JSONArray required = new JSONArray();

        SchemaBuilder withString(@NonNull String name, @NonNull String description, boolean required) {
            return withString(name, description, required, null);
        }

        SchemaBuilder withString(@NonNull String name, @NonNull String description, boolean required, @Nullable String defaultValue) {
            try {
                JSONObject prop = new JSONObject();
                prop.put("type", "string");
                prop.put("description", description);
                if (defaultValue != null) {
                    prop.put("default", defaultValue);
                }
                properties.put(name, prop);
                if (required) {
                    this.required.put(name);
                }
            } catch (JSONException ignored) {
            }
            return this;
        }

        SchemaBuilder withInteger(@NonNull String name, @NonNull String description, boolean required) {
            return withInteger(name, description, 0, Integer.MAX_VALUE, 0, required);
        }

        SchemaBuilder withInteger(@NonNull String name, int minimum, int maximum, int defaultValue, boolean required) {
            return withInteger(name, "", minimum, maximum, defaultValue, required);
        }

        SchemaBuilder withInteger(@NonNull String name, @NonNull String description, int minimum, int maximum, int defaultValue, boolean required) {
            try {
                JSONObject prop = new JSONObject();
                prop.put("type", "integer");
                prop.put("minimum", minimum);
                prop.put("maximum", maximum);
                prop.put("default", defaultValue);
                if (!description.isEmpty()) {
                    prop.put("description", description);
                }
                properties.put(name, prop);
                if (required) {
                    this.required.put(name);
                }
            } catch (JSONException ignored) {
            }
            return this;
        }

        SchemaBuilder withLong(@NonNull String name, @NonNull String description, long minimum, long maximum, long defaultValue, boolean required) {
            try {
                JSONObject prop = new JSONObject();
                prop.put("type", "integer");
                prop.put("minimum", minimum);
                prop.put("maximum", maximum);
                prop.put("default", defaultValue);
                if (!description.isEmpty()) {
                    prop.put("description", description);
                }
                properties.put(name, prop);
                if (required) {
                    this.required.put(name);
                }
            } catch (JSONException ignored) {
            }
            return this;
        }

        SchemaBuilder withBoolean(@NonNull String name, @NonNull String description, boolean required, boolean defaultValue) {
            try {
                JSONObject prop = new JSONObject();
                prop.put("type", "boolean");
                prop.put("description", description);
                prop.put("default", defaultValue);
                properties.put(name, prop);
                if (required) {
                    this.required.put(name);
                }
            } catch (JSONException ignored) {
            }
            return this;
        }

        SchemaBuilder withObject(@NonNull String name, @NonNull String description, boolean required) {
            try {
                JSONObject prop = new JSONObject();
                prop.put("type", "object");
                prop.put("description", description);
                properties.put(name, prop);
                if (required) {
                    this.required.put(name);
                }
            } catch (JSONException ignored) {
            }
            return this;
        }

        SchemaBuilder withEnum(@NonNull String name, @NonNull String[] values, boolean required, @NonNull String defaultValue) {
            try {
                JSONObject prop = new JSONObject();
                prop.put("type", "string");
                JSONArray enumArray = new JSONArray();
                for (String value : values) {
                    enumArray.put(value);
                }
                prop.put("enum", enumArray);
                prop.put("default", defaultValue);
                properties.put(name, prop);
                if (required) {
                    this.required.put(name);
                }
            } catch (JSONException ignored) {
            }
            return this;
        }

        JSONObject build() {
            JSONObject schema = new JSONObject();
            try {
                schema.put("type", "object");
                schema.put("properties", properties);
                if (required.length() > 0) {
                    schema.put("required", required);
                }
                schema.put("additionalProperties", false);
            } catch (JSONException ignored) {
            }
            return schema;
        }
    }

}
