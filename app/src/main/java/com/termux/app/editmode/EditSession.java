package com.termux.app.editmode;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.journal.EditJournal;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxProperty;
import com.termux.app.look.TrmxSurface;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * One visit to edit mode: every change applies at once, and this keeps the history of the visit
 * (spec "Edit mode and Settings", History). One slider drag is one Undo step, from where the finger
 * landed to where it lifted; Follow Global, a Tint colour, an icon pack, Revert and a Look pick are
 * one step each, so Undo right after Revert brings the session back and Undo after a Look pick
 * restores the old Look and every own value it cleared. The history ends with the session.
 *
 * <p>The stores stay the truth (ADR 0041): the look store, and the launcher's text size and icon
 * pack through {@link Launcher}. A setting the session wrote that now holds something else was
 * written from outside (launcherctl, terl.conf, Settings, the Assistant) and is the outside's: Undo
 * and Revert skip it, it leaves {@link #changeCount()}, and it is counted in
 * {@link #keptElsewhereCount()} until the session changes it again.
 *
 * <p>Pure: no views, no Android. Used from the main thread.
 */
public final class EditSession {

    /** The launcher's settings the Global card changes beside the look. */
    public interface Launcher {
        /** The icon pack's package, "" for the system's icons. */
        @NonNull
        String iconPack();

        /** Writes the icon pack and has the launcher's icons follow at once. */
        void setIconPack(@NonNull String pack);
    }

    /**
     * Home's settings the Home card changes: its grid (columns and the label size, for icons,
     * folders and widgets alike), the page dots, and the edge Home's A&#8211;Z letters stand on.
     */
    public interface Home {
        /** The steppers' floor: a step never goes below these. */
        int MIN_COLUMNS = 3;
        int MAX_COLUMNS = 12;
        int MIN_ROWS = 3;
        int MAX_ROWS = 12;
        /**
         * The least the store keeps (an older grid may hold 2): what the setters and the session's
         * Undo and Revert accept, so a stored 2 comes back exactly.
         */
        int STORED_MIN_COLUMNS = com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants
            .TERMUX_APP.MIN_APP_LAUNCHER_WIDGET_GRID_COLUMNS;
        int STORED_MIN_ROWS = com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants
            .TERMUX_APP.MIN_APP_LAUNCHER_WIDGET_GRID_ROWS;
        /** {@link #azEdge} and {@link #setAzEdge}: the letters are not shown. */
        String AZ_OFF = "off";
        String AZ_LEFT = "left";
        String AZ_RIGHT = "right";
        String AZ_BOTTOM = "bottom";
        /** {@link #azEdge} only: v1's top edge, which no chip offers. */
        String AZ_TOP = "top";
        /** {@link #labels}: the label sizes, as Settings stores them. */
        String LABEL_SMALL = "small";
        String LABEL_DEFAULT = "default";
        String LABEL_LARGE = "large";
        /** {@link #numerals}: the face of the numbers on Home's clock and widgets, as Settings stores it. */
        String NUMERALS_SANS = "sans";
        String NUMERALS_MONO = "mono";

        /** Whether the launcher has a Home (it has none under Use Trmx as Terminal). */
        boolean available();

        /** The portrait grid's columns, {@link #MIN_COLUMNS} to {@link #MAX_COLUMNS}. */
        int columns();

        /** Writes the columns, clamped, and has Home follow at once. */
        void setColumns(int columns);

        /** The portrait grid's rows, {@link #MIN_ROWS} to {@link #MAX_ROWS}. */
        int rows();

        /** Writes the rows, clamped, and has Home follow at once. */
        void setRows(int rows);

        /**
         * Whether the screen stands in landscape, whose grid the card then edits: each
         * orientation keeps its own columns and rows (ADR 0020 §13).
         */
        default boolean landscape() { return false; }

        /** Landscape's own columns, or null while they follow portrait's. */
        @Nullable default Integer landscapeColumns() { return null; }

        /** Writes landscape's own columns, clamped, or null to follow portrait's again. */
        default void setLandscapeColumns(@Nullable Integer columns) {}

        /** Landscape's own rows, or null while they follow portrait's. */
        @Nullable default Integer landscapeRows() { return null; }

        /** Writes landscape's own rows, clamped, or null to follow portrait's again. */
        default void setLandscapeRows(@Nullable Integer rows) {}

        /** The columns of the orientation in hand: landscape's own, else portrait's. */
        default int columnsInHand() {
            Integer own = landscape() ? landscapeColumns() : null;
            return own != null ? own : columns();
        }

        /** The rows of the orientation in hand: landscape's own, else portrait's. */
        default int rowsInHand() {
            Integer own = landscape() ? landscapeRows() : null;
            return own != null ? own : rows();
        }

        /**
         * The most columns Home can show in the orientation in hand; {@link #MAX_COLUMNS} when
         * it has no limit.
         */
        default int maxColumns() { return MAX_COLUMNS; }

        /** The most rows Home can show in the orientation in hand; {@link #MAX_ROWS} when it has no limit. */
        default int maxRows() { return MAX_ROWS; }

        /** The label size: {@link #LABEL_SMALL}, {@link #LABEL_DEFAULT} or {@link #LABEL_LARGE}. */
        @NonNull
        String labels();

        void setLabels(@NonNull String size);

        /** The numerals' face: {@link #NUMERALS_SANS} or {@link #NUMERALS_MONO}. */
        @NonNull
        String numerals();

        /** Writes the face and has the clock and widgets redress at once. */
        void setNumerals(@NonNull String face);

        /** Where the A&#8211;Z letters stand: {@link #AZ_OFF}, {@link #AZ_LEFT}, {@link #AZ_RIGHT} or {@link #AZ_BOTTOM}. */
        @NonNull
        String azEdge();

        /** Moves the letters (bare, no glass) and has Home follow at once. */
        void setAzEdge(@NonNull String edge);

        /** Calls {@code tap} when a finger taps empty Home (not a drag, not an icon or widget); null stops. */
        void onEmptyTap(@Nullable Runnable tap);

        /** Switches Use Trmx as back to Home screen; Home comes back at once. */
        void change();
    }

    /**
     * The control bar's settings the Dock card changes beside the look: the reading slot, the rail's side in landscape, and the tools each place holds, in order. The
     * Drawer tool is one of Home's tools. Opacity and Blur are the look store's ({@code control-bar}).
     */
    public interface Bar {
        /** The places that keep their own tools: {@link #tools} and {@link #setTools}. */
        String PLACE_HOME = "home";
        String PLACE_TERMINAL = "terminal";
        String PLACE_LINUX = "linux";
        /** {@link #railSide} and {@link #setRailSide}. */
        String RAIL_RIGHT = "right";
        String RAIL_LEFT = "left";

        /** Whether the bar's reading slot stands. */
        boolean reading();

        void setReading(boolean on);

        /** The side the rail stands down in landscape: {@link #RAIL_RIGHT} or {@link #RAIL_LEFT}. */
        @NonNull
        String railSide();

        void setRailSide(@NonNull String side);

        /** Every tool {@code place} may hold, as names, in the bar's own order. */
        @NonNull
        List<String> toolOptions(@NonNull String place);

        /** The tools {@code place} holds as names in order, separated by commas; "-" for none. */
        @NonNull
        String tools(@NonNull String place);

        /** Writes the tools {@code place} holds ({@link #tools}'s form) and has the bar follow at once. */
        void setTools(@NonNull String place, @NonNull String tools);

        /** {@link #readingDetail}'s two choices: the glyphs alone, or each with its value. */
        String DETAIL_GLYPHS = "glyphs";
        String DETAIL_VALUES = "values";

        /** How the indicators read: {@link #DETAIL_GLYPHS} or {@link #DETAIL_VALUES} (#493). */
        @NonNull
        default String readingDetail() {
            return DETAIL_GLYPHS;
        }

        /** Writes {@link #readingDetail} and has the bar follow at once. */
        default void setReadingDetail(@NonNull String detail) {}

        /** The readings switched on, as words joined by commas, "-" for none ({@code BarReadingSwitches}). */
        @NonNull
        default String readings() {
            return "cpu,ram,battery,weather,media";
        }

        /** Writes {@link #readings} and has the bar follow at once. */
        default void setReadings(@NonNull String shown) {}

        /** Apps a page of the dock holds as chosen (#501): 0 is as many as fit. */
        default int appsPerPage() {
            return 0;
        }

        /** Writes {@link #appsPerPage} and has the bar follow at once. */
        default void setAppsPerPage(int apps) {}

        /** The most apps a page of the dock holds on this screen; 0 while it is not known. */
        default int appsPerPageCapacity() {
            return 0;
        }

        /** The dock's app icons' size, in percent of their own: 100 is today's. */
        default int appIconSize() {
            return 100;
        }

        /** Writes {@link #appIconSize} and has the bar follow at once. */
        default void setAppIconSize(int percent) {}

        /** The largest {@link #appIconSize} the dock's row holds on this screen; 100 while it is not known. */
        default int largestAppIconSize() {
            return 100;
        }

        /** Whether a taller Apps item shows a row of apps a line (true) or one row of bigger icons. */
        default boolean appRows() {
            return true;
        }

        /** Writes {@link #appRows} and has the bar follow at once. */
        default void setAppRows(boolean rows) {}

        /** {@link #appGap}'s even spread: no set space. */
        int GAP_AUTO = -1;

        /** The space between the dock's app icons, in dp, or {@link #GAP_AUTO} to spread them evenly. */
        default int appGap() {
            return GAP_AUTO;
        }

        /** Writes {@link #appGap} and has the bar follow at once. */
        default void setAppGap(int dp) {}

        /**
         * Where status stands (#492): {@code StatusPlacement.DOCK}, {@code TOP} or {@code HIDDEN};
         * the host keeps the last place shown for when Hidden is left.
         */
        @NonNull
        default String statusPlace() {
            return "dock";
        }

        /** Writes {@link #statusPlace} and has the screen follow at once. */
        default void setStatusPlace(@NonNull String place) {}
    }

    /** The wallpaper and colour settings the Wallpaper &amp; colours card changes. */
    public interface Wallpaper {
        /** Opens the wallpaper picker; the picture it sets is not part of the session's history. */
        void changePicture();

        /** The app's theme: "system", "false" (light) or "true" (dark), as night-mode stores it. */
        @NonNull
        String theme();

        /** Wears the theme at once; the screen may be recreated for it. */
        void setTheme(@NonNull String theme);

        /** The Workspaces' Wallpaper tint: the dim over the wallpaper behind them, 0 to 100. */
        int dim();

        /** Writes the dim, clamped, and has the screen follow at once. */
        void setDim(int percent);

        /** Home's Wallpaper tint: the dim over the wallpaper behind Home and the AI page, 0 to 100. */
        int homeDim();

        /** Writes Home's dim, clamped, and has the screen follow at once. */
        void setHomeDim(int percent);

        /** Whether the wallpaper drifts as you move between pages. */
        boolean drift();

        void setDrift(boolean on);

        /** Whether the chrome takes its colours from the wallpaper (off: from the terminal scheme). */
        boolean coloursFromWallpaper();

        /** Writes the choice; the screen may be recreated for it. */
        void setColoursFromWallpaper(boolean on);
    }

    /**
     * The cards' settings outside the look store, read and written by name (#451): the Panes
     * card's Rim and Unfocused dim, the Global card's Margin, its Text tab's text, colours, cursor and effects, the
     * keyboard's extra-keys row, height and key spacing, and the Home card's icon size, monochrome
     * icons and labels. A number is an Integer (a switch is 1 or 0), a choice a String. Each write
     * is made where Settings writes it and has the
     * screen follow at once. See the keys below.
     */
    public interface Keyed {
        /**
         * The one Margin, in dp (number, #499): the gap between panes and the control bar's air
         * at the screen's edges. Stored where the panes' Gap was, so an install keeps its Gap.
         */
        String MARGIN = "margin";
        /** The gap between panes, in dp (number); the Margin is the dock's. */
        String TILE_GAP = "tile_gap";
        /** The panes' own corner radius, in dp (number); Global's Corners rule everything else. */
        String PANE_CORNERS = "window_corners";
        /** The side of its pane the titlebar sits on: "top", "bottom" or "off" (choice). */
        String TITLE_BAR = "title_bar";
        /** Whether a terminal alone in its window keeps its frame: "on" or "off" (choice, {@code windows.frame_single_pane}). */
        String FRAME_SINGLE_PANE = "frame_single_pane";
        /** {@link #FRAME_SINGLE_PANE} for a Linux app or the X11 Display ({@code windows.frame_single_display}). */
        String FRAME_SINGLE_DISPLAY = "frame_single_display";
        /** Where the Workspaces stand against Home: "below" or "beside" (choice, {@code workspaces.place}). */
        String WORKSPACES_PLACE = "workspaces_place";
        /** Whether the other windows fold into tabs while the keyboard is up (number 0/1, {@code windows.keyboard}). */
        String FOLD_TABS = "fold_tabs";
        /** The Dock clock's face key (choice, {@code dock.clock_face}); its card's Face row. */
        String DOCK_CLOCK_FACE = "dock_clock_face";
        /** How the Dock's navigation item looks: "arrows" or "line" (choice, {@code dock.navigation_look}). */
        String DOCK_NAVIGATION_LOOK = "dock_navigation_look";
        /** The rim's colour name (choice). */
        String RIM_COLOUR = "rim_colour";
        /** How much an unfocused pane is dimmed, in percent (number). */
        String UNFOCUSED_DIM = "unfocused_dim";
        /** The terminal palette's contrast level (choice). */
        String CONTRAST = "contrast";
        /** The cursor trail: a style, or "off" / "off:style" when it is off (choice). */
        String CURSOR_TRAIL = "cursor_trail";
        /** The terminal's screen effect (choice). */
        String EFFECT = "effect";
        /** How strong the screen effect is, 0 to 100 (number). */
        String EFFECT_STRENGTH = "effect_strength";
        /** How far a CRT's picture bends, 0 to 100 (number). */
        String EFFECT_CURVE = "effect_curve";
        /** The terminal font family's catalog id; empty is the font the user's own config names (choice). */
        String FONT = "font";
        /** Whether the focused pane wears its rim, 1 or 0 (number, a switch). */
        String RIM = "rim";
        /** The colour scheme: Wallpaper colours, the user's own or a built-in scheme ({@code TerminalColours}, choice). */
        String SCHEME = "scheme";
        /** The cursor's shape: block, bar or underline (choice). */
        String CURSOR_STYLE = "cursor_style";
        /** Whether the cursor blinks: "off", or "on" / "on:rate" with the rate in force (choice, a switch). */
        String CURSOR_BLINK = "cursor_blink";
        /** Every terminal's font size, in dp (number). */
        String FONT_SIZE = "font_size";
        /** Whether the bell and other events flicker the screen effect, 1 or 0 (number, a switch). */
        String SCREEN_EVENTS = "screen_events";
        /** Whether the screen effect is blended into the terminal's colours, 1 or 0 (number, a switch). */
        String COMPOSITE = "composite";
        /** Whether an idle terminal plays small glitches, 1 or 0 (number, a switch). */
        String IDLE_ANIMATIONS = "idle_animations";
        /** How often an idle terminal glitches: rare, sometimes or often (choice). */
        String IDLE_TEAR_RATE = "idle_tear_rate";
        /** Whether the terminal's colours move with what is behind the glass, 1 or 0 (number, a switch). */
        String ADAPTIVE_LEGIBILITY = "adaptive_legibility";
        /**
         * The Global card's Shape tab: whether Android's status and navigation bars are hidden, so
         * the app takes the whole screen, 1 or 0 (number, a switch).
         */
        String FULL_SCREEN = "full_screen";
        /** The Workspace card's Display tab: the Display's touch mode, "1" trackpad, "2" touch, "3" direct (choice). */
        String TOUCH_MODE = "touch_mode";
        /** The Display tab: whether Linux apps type with the phone's own keyboard, 1 or 0 (number, a switch). */
        String DISPLAY_ANDROID_KEYBOARD = "display_android_keyboard";
        /**
         * The Display tab: the Display's scale in percent (number), 100 being the screen's own
         * pixels; absent while the Display is set to a fixed or custom size, where scale does nothing.
         */
        String DISPLAY_SCALE = "display_scale";
        /** The Display tab: whether the keyboard opens on a tap in a text field, 1 or 0 (number, a switch); absent until Linux apps are set up. */
        String DISPLAY_AUTO_KEYBOARD = "display_auto_keyboard";
        /**
         * The Display tab: what the keyboard does over the Display, {@code overlay} or {@code resize}
         * for both orientations, or {@code portrait,landscape} while they differ (choice).
         */
        String DISPLAY_KEYBOARD_MODE = "display_keyboard_mode";
        /** The Keyboard card: the keyboard's height, in percent of the standard height (number). */
        String KEYBOARD_HEIGHT = "keyboard_height";
        /** The Keyboard card: the space between keys, in tenths of the key margin scale (number). */
        String KEY_SPACING = "key_spacing";
        /** The Keyboard card: the keys' own corner radius in dp, or -1 while they follow Global's Corners (number). */
        String KEY_CORNERS = "key_corners";
        /** The Keyboard card: the keyboard's form, {@code docked}, {@code floating} or {@code split}, for the orientation in hand (choice). */
        String KEYBOARD_FORM = "keyboard_form";
        /** The Keyboard card: the air under the last key row, in dp, for the orientation in hand (number). */
        String KEYBOARD_BOTTOM_PADDING = "keyboard_bottom_padding";
        /** The Keyboard card, Floating: the keyboard's width, in percent of the room (number). */
        String KEYBOARD_WIDTH = "keyboard_width";
        /** The Keyboard card, Floating: its height, in percent of the standard height (number). */
        String KEYBOARD_FLOAT_HEIGHT = "keyboard_float_height";
        /** The Keyboard card, Split: the gap between the halves, in percent of the width (number). */
        String KEYBOARD_SPLIT_GAP = "keyboard_split_gap";
        /** Home's icon size, one of {@link EditSession#HOME_ICON_SIZES} (choice). */
        String ICON_SIZE = "icon_size";
        /** Monochrome icons: {@link EditSession#ON} or {@link EditSession#OFF} (choice). */
        String MONOCHROME = "monochrome";
        /** Home's labels under its icons: {@link EditSession#ON} or {@link EditSession#OFF} (choice). */
        String LABELS_SHOWN = "labels_shown";
        /** The Dock card: the Dock's form, {@link #DOCK_DOCKED} or {@link #DOCK_FLOATING} (choice). */
        String DOCK_FORM = "dock_form";
        /** {@link #DOCK_FORM}'s two choices, as the {@code dock.style} setting stores them. */
        String DOCK_DOCKED = "docked";
        String DOCK_FLOATING = "floating";

        /** The setting's value: an Integer or a String; null when {@code key} is not known. */
        @Nullable
        Object get(@NonNull String key);

        /** Writes the value and has the screen follow at once. */
        void set(@NonNull String key, @NonNull Object value);
    }

    /** A {@link Keyed} switch's two choices. */
    public static final String ON = "on";
    public static final String OFF = "off";
    /** The icon sizes the Home card offers ({@link Keyed#ICON_SIZE}), smallest first, as the layout's sizes store them. */
    public static final List<String> HOME_ICON_SIZES = java.util.Collections.unmodifiableList(
        java.util.Arrays.asList("s", "m", "l", "xl"));

    /** One setting a card row changes. */
    public static final class Setting {
        private enum Kind { KEYED_NUMBER, KEYED_CHOICE, OWN, CUSTOM, CUSTOM_TINT, CORNERS, TINT, DEPTH, SHINE, EDGE_WIDTH, GRAIN, READABLE_GLASS, LOOK, ICON_PACK, THEME, DIM, HOME_DIM, DRIFT,
            COLOURS,
            COLUMNS, ROWS, LANDSCAPE_COLUMNS, LANDSCAPE_ROWS, LABELS, NUMERALS, AZ_EDGE, BAR_READING, BAR_RAIL, BAR_TOOLS_HOME,
            BAR_TOOLS_TERMINAL, BAR_TOOLS_LINUX, BAR_STATUS, BAR_APPS, BAR_ICON_SIZE, BAR_GAP, BAR_APP_ROWS, BAR_DETAIL,
            BAR_READINGS }

        /** Custom's Tint, in percent (#497). */
        public static final Setting CUSTOM_TINT = new Setting(Kind.CUSTOM_TINT, null, null);
        /** Global's corner radius, in dp. */
        public static final Setting CORNERS = new Setting(Kind.CORNERS, null, null);
        static final Setting TINT = new Setting(Kind.TINT, null, null);
        /** The glass's Depth, 0 to 100, app-wide (ADR 0033). */
        public static final Setting DEPTH = new Setting(Kind.DEPTH, null, null);
        /** The glass's Shine, 0 to 100, app-wide (ADR 0033). */
        public static final Setting SHINE = new Setting(Kind.SHINE, null, null);
        /** The glass's Edge width, percent of a surface's short side, app-wide. */
        public static final Setting EDGE_WIDTH = new Setting(Kind.EDGE_WIDTH, null, null);
        /** The glass's Grain, one of Blur's stops, app-wide; null while it follows Blur. */
        public static final Setting GRAIN = new Setting(Kind.GRAIN, null, null);
        /** Whether the glass behind text is thickened for reading, 1 or 0, app-wide. */
        public static final Setting READABLE_GLASS = new Setting(Kind.READABLE_GLASS, null, null);
        static final Setting LOOK = new Setting(Kind.LOOK, null, null);
        static final Setting ICON_PACK = new Setting(Kind.ICON_PACK, null, null);
        /** The app's theme (light, dark or the system's). */
        static final Setting THEME = new Setting(Kind.THEME, null, null);
        /** The Workspaces' Wallpaper tint, in percent. */
        public static final Setting DIM = new Setting(Kind.DIM, null, null);
        /** Home's Wallpaper tint, in percent. */
        public static final Setting HOME_DIM = new Setting(Kind.HOME_DIM, null, null);
        static final Setting DRIFT = new Setting(Kind.DRIFT, null, null);
        static final Setting COLOURS = new Setting(Kind.COLOURS, null, null);
        /** Home's grid columns. */
        public static final Setting COLUMNS = new Setting(Kind.COLUMNS, null, null);
        /** Home's grid rows. */
        public static final Setting ROWS = new Setting(Kind.ROWS, null, null);
        /** Landscape's own grid columns; null while they follow portrait's (ADR 0020 §13). */
        public static final Setting LANDSCAPE_COLUMNS =
            new Setting(Kind.LANDSCAPE_COLUMNS, null, null);
        /** Landscape's own grid rows; null while they follow portrait's. */
        public static final Setting LANDSCAPE_ROWS = new Setting(Kind.LANDSCAPE_ROWS, null, null);

        /** The columns setting of the orientation the screen stands in. */
        @NonNull
        public static Setting columns(boolean landscape) {
            return landscape ? LANDSCAPE_COLUMNS : COLUMNS;
        }

        /** The rows setting of the orientation the screen stands in. */
        @NonNull
        public static Setting rows(boolean landscape) {
            return landscape ? LANDSCAPE_ROWS : ROWS;
        }

        /** Whether it is a grid's columns, either orientation's. */
        public boolean isGridColumns() {
            return kind == Kind.COLUMNS || kind == Kind.LANDSCAPE_COLUMNS;
        }
        static final Setting LABELS = new Setting(Kind.LABELS, null, null);
        static final Setting NUMERALS = new Setting(Kind.NUMERALS, null, null);
        static final Setting AZ_EDGE = new Setting(Kind.AZ_EDGE, null, null);
        static final Setting BAR_READING = new Setting(Kind.BAR_READING, null, null);
        static final Setting BAR_RAIL = new Setting(Kind.BAR_RAIL, null, null);
        static final Setting BAR_TOOLS_HOME = new Setting(Kind.BAR_TOOLS_HOME, null, null);
        static final Setting BAR_TOOLS_TERMINAL = new Setting(Kind.BAR_TOOLS_TERMINAL, null, null);
        static final Setting BAR_TOOLS_LINUX = new Setting(Kind.BAR_TOOLS_LINUX, null, null);
        static final Setting BAR_STATUS = new Setting(Kind.BAR_STATUS, null, null);
        /** Apps a page of the dock holds (#501). */
        public static final Setting BAR_APPS = new Setting(Kind.BAR_APPS, null, null);
        /** The dock's app icons' size, in percent, and the space between them, in dp (-1: spread evenly). */
        public static final Setting BAR_ICON_SIZE = new Setting(Kind.BAR_ICON_SIZE, null, null);
        public static final Setting BAR_GAP = new Setting(Kind.BAR_GAP, null, null);
        /** Rows of apps in a taller Apps item, {@link EditSession#ON} or {@link EditSession#OFF}. */
        public static final Setting BAR_APP_ROWS = new Setting(Kind.BAR_APP_ROWS, null, null);
        static final Setting BAR_DETAIL = new Setting(Kind.BAR_DETAIL, null, null);
        /** The five reading switches. */
        static final Setting BAR_READINGS = new Setting(Kind.BAR_READINGS, null, null);

        @NonNull private final Kind kind;
        @Nullable private final TrmxSurface surface;
        @Nullable private final TrmxProperty property;
        /** A {@link Keyed} setting's name; else null. */
        @Nullable private final String key;

        private Setting(@NonNull Kind kind, @Nullable TrmxSurface surface,
                        @Nullable TrmxProperty property) {
            this(kind, surface, property, null);
        }

        private Setting(@NonNull Kind kind, @Nullable TrmxSurface surface,
                        @Nullable TrmxProperty property, @Nullable String key) {
            this.kind = kind;
            this.surface = surface;
            this.property = property;
            this.key = key;
        }

        /** A {@link Keyed} number: a slider writes it. */
        @NonNull
        public static Setting keyedNumber(@NonNull String key) {
            return new Setting(Kind.KEYED_NUMBER, null, null, key);
        }

        /** A {@link Keyed} choice: a chip writes it. */
        @NonNull
        public static Setting keyedChoice(@NonNull String key) {
            return new Setting(Kind.KEYED_CHOICE, null, null, key);
        }

        /** A surface's own value; following Global when it holds none. */
        @NonNull
        public static Setting own(@NonNull TrmxSurface surface, @NonNull TrmxProperty property) {
            return new Setting(Kind.OWN, surface, property);
        }

        /** Custom's Opacity or Blur, for all glass. */
        @NonNull
        public static Setting custom(@NonNull TrmxProperty property) {
            return new Setting(Kind.CUSTOM, null, property);
        }

        /** Whether it is an Opacity or Blur slider, which the legibility meter follows. */
        public boolean changesGlassLegibility() {
            // The meter measures the keyboard's band: the bar's own sliders do not drive it.
            return ((kind == Kind.OWN && surface == TrmxSurface.KEYBOARD) || kind == Kind.CUSTOM)
                && (property == TrmxProperty.OPACITY || property == TrmxProperty.BLUR);
        }

        /** Whether it is a Blur slider, which moves in Blur's eight stops (#498). */
        public boolean movesInBlurStops() {
            return (kind == Kind.OWN || kind == Kind.CUSTOM) && property == TrmxProperty.BLUR;
        }

        /**
         * Whether a drag's effect waits for a pause ({@link SliderSettle}): every number whose write
         * re-dresses glass, lays a surface out, resizes a terminal or runs a fan-out over the chrome,
         * which is all of them: even the Unfocused dim's key restyles every pane and renders the desktop.
         */
        public boolean settlesOnPause() {
            return isNumber();
        }

        /** Whether it is kept in the look store, whose listeners hear each write. */
        public boolean writesLookStore() {
            return kind == Kind.OWN || kind == Kind.CUSTOM || kind == Kind.CUSTOM_TINT
                || kind == Kind.CORNERS || kind == Kind.TINT || kind == Kind.DEPTH || kind == Kind.SHINE
                || kind == Kind.EDGE_WIDTH || kind == Kind.GRAIN || kind == Kind.READABLE_GLASS
                || kind == Kind.LOOK;
        }

        /** Whether a slider writes it, a number at a time. */
        private boolean isNumber() {
            return kind == Kind.KEYED_NUMBER || kind == Kind.OWN || kind == Kind.CUSTOM
                || kind == Kind.CUSTOM_TINT || kind == Kind.CORNERS || kind == Kind.DEPTH || kind == Kind.SHINE
                || kind == Kind.EDGE_WIDTH || kind == Kind.GRAIN
                || kind == Kind.DIM || kind == Kind.HOME_DIM || kind == Kind.COLUMNS || kind == Kind.ROWS
                || kind == Kind.LANDSCAPE_COLUMNS || kind == Kind.LANDSCAPE_ROWS
                || kind == Kind.BAR_APPS || kind == Kind.BAR_ICON_SIZE || kind == Kind.BAR_GAP;
        }

        /** The setting as text, for {@link EditSession#save()} and a search hit's door. */
        @NonNull
        String encode() {
            return kind.name() + (surface == null ? "" : ":" + surface.name())
                + (property == null ? "" : ":" + property.name()) + (key == null ? "" : ":" + key);
        }

        @Nullable
        private static Setting decode(@NonNull String text) {
            String[] parts = text.split(":");
            try {
                Kind kind = Kind.valueOf(parts[0]);
                switch (kind) {
                    case KEYED_NUMBER:
                    case KEYED_CHOICE:
                        return parts.length == 2 ? new Setting(kind, null, null, parts[1]) : null;
                    case OWN:
                        return parts.length == 3
                            ? new Setting(kind, TrmxSurface.valueOf(parts[1]),
                                TrmxProperty.valueOf(parts[2])) : null;
                    case CUSTOM:
                        return parts.length == 2
                            ? new Setting(kind, null, TrmxProperty.valueOf(parts[1])) : null;
                    case CUSTOM_TINT: return CUSTOM_TINT;
                    case CORNERS: return CORNERS;
                    case TINT: return TINT;
                    case DEPTH: return DEPTH;
                    case SHINE: return SHINE;
                    case EDGE_WIDTH: return EDGE_WIDTH;
                    case GRAIN: return GRAIN;
                    case READABLE_GLASS: return READABLE_GLASS;
                    case LOOK: return LOOK;
                    case ICON_PACK: return ICON_PACK;
                    case THEME: return THEME;
                    case DIM: return DIM;
                    case HOME_DIM: return HOME_DIM;
                    case DRIFT: return DRIFT;
                    case COLOURS: return COLOURS;
                    case COLUMNS: return COLUMNS;
                    case ROWS: return ROWS;
                    case LANDSCAPE_COLUMNS: return LANDSCAPE_COLUMNS;
                    case LANDSCAPE_ROWS: return LANDSCAPE_ROWS;
                    case LABELS: return LABELS;
                    case NUMERALS: return NUMERALS;
                    case AZ_EDGE: return AZ_EDGE;
                    case BAR_READING: return BAR_READING;
                    case BAR_RAIL: return BAR_RAIL;
                    case BAR_TOOLS_HOME: return BAR_TOOLS_HOME;
                    case BAR_TOOLS_TERMINAL: return BAR_TOOLS_TERMINAL;
                    case BAR_TOOLS_LINUX: return BAR_TOOLS_LINUX;
                    case BAR_STATUS: return BAR_STATUS;
                    case BAR_APPS: return BAR_APPS;
                    case BAR_ICON_SIZE: return BAR_ICON_SIZE;
                    case BAR_GAP: return BAR_GAP;
                    case BAR_APP_ROWS: return BAR_APP_ROWS;
                    case BAR_DETAIL: return BAR_DETAIL;
                    case BAR_READINGS: return BAR_READINGS;
                    default: return null;
                }
            } catch (IllegalArgumentException e) {
                return null;
            }
        }

        @Override
        public boolean equals(@Nullable Object other) {
            if (!(other instanceof Setting)) return false;
            Setting that = (Setting) other;
            return kind == that.kind && surface == that.surface && property == that.property
                && Objects.equals(key, that.key);
        }

        @Override
        public int hashCode() {
            return Objects.hash(kind, surface, property, key);
        }
    }

    /** One Undo step: each setting it moved, from (index 0) and to (index 1). */
    private static final class Step {
        final Map<Setting, Object[]> rows = new LinkedHashMap<>();
        /** The handle {@link EditJournal} knows this step by; 0 until it is pushed. */
        long token;
    }

    @NonNull private final TrmxLookStore mStore;
    @Nullable private final Launcher mLauncher;
    @Nullable private final Wallpaper mWallpaper;
    @Nullable private final Home mHome;
    @Nullable private final Bar mBar;
    @Nullable private final Keyed mKeyed;
    /**
     * What each setting the session touched held when the session (or the outside) last owned it.
     * A value is an Integer or a String; null is an own value's absence (it follows Global).
     */
    private final Map<Setting, Object> mBaseline = new HashMap<>();
    /** What the session last wrote to each setting it still owns. */
    private final Map<Setting, Object> mLastWritten = new HashMap<>();
    /** Settings the session changed that were written from outside since. */
    private final Set<Setting> mKeptElsewhere = new HashSet<>();
    private final Deque<Step> mUndo = new ArrayDeque<>();
    @Nullable private EditJournal mJournal;
    private long mNextToken = 1;
    /** The journal's order as {@link #save()} left it, until {@link #attachJournal} takes it. */
    @Nullable private String mCarriedJournal;
    /** Drags in progress: where each started. */
    private final Map<Setting, Object> mDragStart = new HashMap<>();
    private boolean mEnded;
    /** A write of the session's own is landing in a store. */
    private boolean mWriting;

    private EditSession(@NonNull TrmxLookStore store, @Nullable Launcher launcher,
                        @Nullable Wallpaper wallpaper, @Nullable Home home, @Nullable Bar bar,
                        @Nullable Keyed keyed) {
        mStore = store;
        mLauncher = launcher;
        mWallpaper = wallpaper;
        mHome = home;
        mBar = bar;
        mKeyed = keyed;
    }

    /** Opens a session over the look store alone: text size and icon pack are left alone. */
    @NonNull
    public static EditSession begin(@NonNull TrmxLookStore store) {
        return new EditSession(store, null, null, null, null, null);
    }

    /** Opens a session over {@code store} and the launcher's settings: nothing changed yet. */
    @NonNull
    public static EditSession begin(@NonNull TrmxLookStore store, @Nullable Launcher launcher) {
        return new EditSession(store, launcher, null, null, null, null);
    }

    /** Opens a session that also changes the wallpaper's dim and drift, the theme and the colours. */
    @NonNull
    public static EditSession begin(@NonNull TrmxLookStore store, @Nullable Launcher launcher,
                                    @Nullable Wallpaper wallpaper) {
        return new EditSession(store, launcher, wallpaper, null, null, null);
    }

    /** Opens a session that also changes Home's grid, page dots and A&#8211;Z edge. */
    @NonNull
    public static EditSession begin(@NonNull TrmxLookStore store, @Nullable Launcher launcher,
                                    @Nullable Wallpaper wallpaper, @Nullable Home home) {
        return new EditSession(store, launcher, wallpaper, home, null, null);
    }

    /** Opens a session that also changes the control bar's reading slot, rail side and tools. */
    @NonNull
    public static EditSession begin(@NonNull TrmxLookStore store, @Nullable Launcher launcher,
                                    @Nullable Wallpaper wallpaper, @Nullable Home home,
                                    @Nullable Bar bar) {
        return new EditSession(store, launcher, wallpaper, home, bar, null);
    }

    /** As above, and the Workspace card's {@link Keyed} settings too. */
    @NonNull
    public static EditSession begin(@NonNull TrmxLookStore store, @Nullable Launcher launcher,
                                    @Nullable Wallpaper wallpaper, @Nullable Home home,
                                    @Nullable Bar bar, @Nullable Keyed keyed) {
        return new EditSession(store, launcher, wallpaper, home, bar, keyed);
    }

    // ---------------------------------------------------------------- sliders

    /** A finger landed on the setting's slider: the start of one Undo step. */
    public void dragStarted(@NonNull Setting setting) {
        if (!editable(setting) || !setting.isNumber()) return;
        reconcile();
        mDragStart.put(setting, read(setting));
    }

    /**
     * Writes {@code value} to the setting, at once. Inside a drag it moves the drag along; on its
     * own it is a step of its own.
     */
    public void set(@NonNull Setting setting, int value) {
        if (!editable(setting) || !setting.isNumber()) return;
        if (makesCustom(setting)) {
            // Opacity, Blur and Tint show under every Look: the first move from a shipped Look
            // makes Custom of what is worn, then moves it. A touch that changes nothing switches nothing.
            if (Integer.valueOf(value).equals(worn(setting))) return;
            adoptCustom();
            if (mDragStart.containsKey(setting)) mDragStart.put(setting, read(setting));
        }
        boolean alone = !mDragStart.containsKey(setting);
        if (alone) dragStarted(setting);
        else reconcile();
        write(setting, value);
        if (alone) dragEnded(setting);
    }

    /** Whether {@code setting} is one of Custom's (Opacity, Blur, Tint) while a shipped Look is worn. */
    private boolean makesCustom(@NonNull Setting setting) {
        return (setting.kind == Setting.Kind.CUSTOM || setting.kind == Setting.Kind.CUSTOM_TINT)
            && !TrmxLookStore.CUSTOM.equals(mStore.look());
    }

    /** What every glass wears now for one of Custom's settings: the worn Look's number. */
    @NonNull
    private Integer worn(@NonNull Setting setting) {
        return setting.kind == Setting.Kind.CUSTOM_TINT ? mStore.tintAmountPercent()
            : mStore.global(setting.property);
    }

    /**
     * Custom takes the worn Look's Opacity, Blur and Tint and is worn, as one step; own values,
     * Depth and Edge brightness stay as they are, so nothing on screen moves.
     */
    private void adoptCustom() {
        reconcile();
        Map<Setting, Object[]> moves = new LinkedHashMap<>();
        List<Setting> customs = new ArrayList<>();
        for (TrmxProperty property : TrmxProperty.values()) customs.add(Setting.custom(property));
        customs.add(Setting.CUSTOM_TINT);
        for (Setting custom : customs) {
            Object now = read(custom);
            Object to = worn(custom);
            if (!to.equals(now)) moves.put(custom, new Object[] {now, to});
        }
        moves.put(Setting.LOOK, new Object[] {read(Setting.LOOK), TrmxLookStore.CUSTOM});
        for (Map.Entry<Setting, Object[]> move : moves.entrySet()) claim(move.getKey(), move.getValue()[1]);
        mWriting = true;
        try {
            for (Map.Entry<Setting, Object[]> move : moves.entrySet()) apply(move.getKey(), move.getValue()[1]);
        } finally {
            mWriting = false;
        }
        Step step = new Step();
        for (Map.Entry<Setting, Object[]> move : moves.entrySet()) {
            Object to = read(move.getKey());
            mLastWritten.put(move.getKey(), to);
            step.rows.put(move.getKey(), new Object[] {move.getValue()[0], to});
        }
        pushStep(step);
    }

    /** The finger lifted: the drag becomes one Undo step, unless it ended where it started. */
    public void dragEnded(@NonNull Setting setting) {
        if (!editable(setting)) return;
        reconcile();
        if (!mDragStart.containsKey(setting)) return;
        Object from = mDragStart.remove(setting);
        if (!mLastWritten.containsKey(setting)) return;
        Object to = read(setting);
        if (Objects.equals(to, from)) return;
        push(setting, from, to);
    }

    public void dragStarted(@NonNull TrmxSurface surface, @NonNull TrmxProperty property) {
        dragStarted(Setting.own(surface, property));
    }

    /** Gives the surface an own value: {@link #set(Setting, int)} on {@link Setting#own}. */
    public void set(@NonNull TrmxSurface surface, @NonNull TrmxProperty property, int value) {
        set(Setting.own(surface, property), value);
    }

    public void dragEnded(@NonNull TrmxSurface surface, @NonNull TrmxProperty property) {
        dragEnded(Setting.own(surface, property));
    }

    // ---------------------------------------------------------------- one-step changes

    /** Clears the surface's own value, as one step. One already following Global is left alone. */
    public void followGlobal(@NonNull TrmxSurface surface, @NonNull TrmxProperty property) {
        Setting setting = Setting.own(surface, property);
        if (!editable(setting)) return;
        reconcile();
        if (read(setting) == null) return;
        oneStep(setting, null);
    }

    /** Sets Global's Tint colour, as one step. */
    public void setTint(@NonNull String tint) {
        if (!editable(Setting.TINT)) return;
        reconcile();
        oneStep(Setting.TINT, tint);
    }

    /** Sets the icon pack ("" for the system's icons), as one step. */
    public void setIconPack(@NonNull String pack) {
        if (!editable(Setting.ICON_PACK)) return;
        reconcile();
        oneStep(Setting.ICON_PACK, pack);
    }

    /** Wears the theme ("system", "false" for light, "true" for dark), as one step. */
    public void setTheme(@NonNull String theme) {
        if (!editable(Setting.THEME)) return;
        reconcile();
        oneStep(Setting.THEME, theme);
    }

    /** Thickens the glass behind text for reading, or wears each Look as it is, as one step. */
    public void setReadableGlass(boolean on) {
        if (!editable(Setting.READABLE_GLASS)) return;
        reconcile();
        oneStep(Setting.READABLE_GLASS, on ? 1 : 0);
    }

    /** Switches the wallpaper's drift, as one step. */
    public void setDrift(boolean on) {
        if (!editable(Setting.DRIFT)) return;
        reconcile();
        oneStep(Setting.DRIFT, on ? 1 : 0);
    }

    /** Sets the label size on Home's grid, as one step. */
    public void setLabels(@NonNull String size) {
        if (!editable(Setting.LABELS)) return;
        reconcile();
        oneStep(Setting.LABELS, size);
    }

    /** Sets the numerals' face on Home's clock and widgets ({@link Home#NUMERALS_SANS} or mono), as one step. */
    public void setNumerals(@NonNull String face) {
        if (!editable(Setting.NUMERALS)) return;
        reconcile();
        oneStep(Setting.NUMERALS, face);
    }

    /** Moves Home's A&#8211;Z letters ({@link Home#AZ_OFF}, left, right or bottom), as one step. */
    public void setAzEdge(@NonNull String edge) {
        if (!editable(Setting.AZ_EDGE)) return;
        reconcile();
        oneStep(Setting.AZ_EDGE, edge);
    }

    /** Switches the control bar's reading slot, as one step. */
    public void setBarReading(boolean on) {
        if (!editable(Setting.BAR_READING)) return;
        reconcile();
        oneStep(Setting.BAR_READING, on ? 1 : 0);
    }

    /** Picks a {@link Keyed} choice (a rim colour, a contrast, a trail, an effect), as one step. */
    public void setKeyedChoice(@NonNull String key, @NonNull String value) {
        Setting setting = Setting.keyedChoice(key);
        if (!editable(setting)) return;
        reconcile();
        oneStep(setting, value);
    }

    /** Picks how the dock's indicators read, {@link Bar#DETAIL_GLYPHS} or {@link Bar#DETAIL_VALUES}, as one step. */
    public void setBarReadingDetail(@NonNull String value) {
        if (!editable(Setting.BAR_DETAIL)) return;
        reconcile();
        oneStep(Setting.BAR_DETAIL, value);
    }

    /** Switches the dock's readings ({@link Bar#readings}'s form) as one step. */
    public void setBarReadings(@NonNull String value) {
        if (!editable(Setting.BAR_READINGS)) return;
        reconcile();
        oneStep(Setting.BAR_READINGS, value);
    }

    /** Sets how many apps a page of the dock holds, 0 for as many as fit, as one step. */
    public void setBarAppsPerPage(int value) {
        if (!editable(Setting.BAR_APPS)) return;
        reconcile();
        oneStep(Setting.BAR_APPS, value);
    }

    /** Sets the dock's app icon size, in percent, as one step. */
    public void setBarIconSize(int percent) {
        if (!editable(Setting.BAR_ICON_SIZE)) return;
        reconcile();
        oneStep(Setting.BAR_ICON_SIZE, percent);
    }

    /** Shows rows of apps in a taller Apps item, or one row of bigger icons, as one step. */
    public void setBarAppRows(boolean rows) {
        if (!editable(Setting.BAR_APP_ROWS)) return;
        reconcile();
        oneStep(Setting.BAR_APP_ROWS, rows ? ON : OFF);
    }

    /** Sets the space between the dock's app icons, in dp ({@link Bar#GAP_AUTO}: spread evenly), as one step. */
    public void setBarGap(int dp) {
        if (!editable(Setting.BAR_GAP)) return;
        reconcile();
        oneStep(Setting.BAR_GAP, dp);
    }

    /** Moves status into the dock, to the top or hides it ({@code StatusPlacement}), as one step. */
    public void setBarStatusPlace(@NonNull String value) {
        if (!editable(Setting.BAR_STATUS)) return;
        reconcile();
        oneStep(Setting.BAR_STATUS, value);
    }

    /** Moves the rail to {@link Bar#RAIL_LEFT} or {@link Bar#RAIL_RIGHT}, as one step. */
    public void setBarRailSide(@NonNull String side) {
        if (!editable(Setting.BAR_RAIL)) return;
        reconcile();
        oneStep(Setting.BAR_RAIL, side);
    }

    /**
     * Sets the tools {@code place} ({@link Bar#PLACE_HOME} and the others) holds, in order, as one
     * step: a tool switched on or off, or one dropped into a new place in the order.
     */
    public void setBarTools(@NonNull String place, @NonNull String tools) {
        Setting setting = toolsSetting(place);
        if (setting == null || !editable(setting)) return;
        reconcile();
        oneStep(setting, tools);
    }

    @Nullable
    private static Setting toolsSetting(@NonNull String place) {
        switch (place) {
            case Bar.PLACE_HOME: return Setting.BAR_TOOLS_HOME;
            case Bar.PLACE_TERMINAL: return Setting.BAR_TOOLS_TERMINAL;
            case Bar.PLACE_LINUX: return Setting.BAR_TOOLS_LINUX;
            default: return null;
        }
    }

    /** Switches the colours from the wallpaper, as one step. */
    public void setColoursFromWallpaper(boolean on) {
        if (!editable(Setting.COLOURS)) return;
        reconcile();
        oneStep(Setting.COLOURS, on ? 1 : 0);
    }

    /**
     * Picks a Look ({@link TrmxLookStore#pick}): unconfirmed while a surface holds an own value it
     * changes nothing and names what it would clear, so the card can ask. Applied, it is one step:
     * the Look and every own value it cleared, which Undo puts back together.
     */
    @NonNull
    public TrmxLookStore.Pick pick(@NonNull String lookId, boolean confirmed) {
        if (mEnded) return mStore.pick(lookId, confirmed);
        reconcile();
        Object fromLook = read(Setting.LOOK);
        List<TrmxLookStore.OwnValue> own = mStore.ownValues();
        boolean applies = mStore.lookIds().contains(lookId) && (confirmed || own.isEmpty());
        if (!applies) return mStore.pick(lookId, confirmed);

        // The settings the pick moves, with what each will hold, recorded before the store writes
        // and tells its listeners.
        Map<Setting, Object[]> moves = new LinkedHashMap<>();
        if (!lookId.equals(fromLook)) moves.put(Setting.LOOK, new Object[] {fromLook, lookId});
        for (TrmxLookStore.OwnValue value : own) {
            moves.put(Setting.own(value.surface, value.property), new Object[] {value.value, null});
        }
        // A shipped Look sets its preset's Depth, Shine and Edge width too (ADR 0033), in the same step.
        com.termux.app.look.TrmxLookSource.Look preset = mStore.preset(lookId);
        if (preset != null) {
            Object depth = com.termux.shared.termux.settings.preferences.GlassMaterial.depthForBend(preset.bendDp);
            Object depthNow = read(Setting.DEPTH);
            if (!depth.equals(depthNow)) moves.put(Setting.DEPTH, new Object[] {depthNow, depth});
            Object shineNow = read(Setting.SHINE);
            if (!Integer.valueOf(preset.shine).equals(shineNow)) {
                moves.put(Setting.SHINE, new Object[] {shineNow, preset.shine});
            }
            Object edgeNow = read(Setting.EDGE_WIDTH);
            if (!Integer.valueOf(preset.edgeWidth).equals(edgeNow)) {
                moves.put(Setting.EDGE_WIDTH, new Object[] {edgeNow, preset.edgeWidth});
            }
            // And its grain is its Blur's again.
            Object grainNow = read(Setting.GRAIN);
            if (grainNow != null) moves.put(Setting.GRAIN, new Object[] {grainNow, null});
        }
        if (moves.isEmpty()) return mStore.pick(lookId, true);
        for (Map.Entry<Setting, Object[]> move : moves.entrySet()) {
            claim(move.getKey(), move.getValue()[1]);
        }
        TrmxLookStore.Pick pick;
        mWriting = true;
        try {
            pick = mStore.pick(lookId, true);
        } finally {
            mWriting = false;
        }
        Step step = new Step();
        for (Map.Entry<Setting, Object[]> move : moves.entrySet()) {
            Object to = read(move.getKey());
            mLastWritten.put(move.getKey(), to);
            step.rows.put(move.getKey(), new Object[] {move.getValue()[0], to});
        }
        if (!step.rows.isEmpty()) pushStep(step);
        return pick;
    }

    // ---------------------------------------------------------------- history

    /** Set while the journal's Revert drives the session: the step it takes is not reported. */
    private boolean mQuiet;

    /** Keeps a step as the next Undo and tells the journal, which orders it among the other domains'. */
    private void pushStep(@NonNull Step step) {
        step.token = mNextToken++;
        mUndo.push(step);
        if (mJournal != null && !mQuiet) mJournal.recorded(mDomain, step.token);
    }

    /**
     * Reports every step to {@code journal} from now on (the "looks" domain), and takes its order
     * back from the carry string this session was restored from. This session's own {@link #undo}
     * and {@link #revert} keep working; the journal skips what they took. Null detaches.
     */
    public void attachJournal(@Nullable EditJournal journal) {
        if (mJournal != null && mJournal != journal) mJournal.unregister(mDomain);
        mJournal = journal;
        if (journal == null) return;
        String carried = mCarriedJournal;
        mCarriedJournal = null;
        if (carried != null) journal.restore(carried);
        journal.register(mDomain);
    }

    private final EditJournal.Domain mDomain = new EditJournal.Domain() {
        @NonNull @Override public String id() {
            return EditJournal.DOMAIN_LOOKS;
        }

        @Override public boolean hasStep(long token) {
            if (mEnded) return false;
            // A step whose settings were all written from outside since is gone (and stays there).
            reconcile();
            for (Step step : mUndo) if (step.token == token) return true;
            return false;
        }

        @Override public boolean undoLast() {
            if (!canUndo()) return false;
            undo();
            return true;
        }

        @Override public boolean revertAsStep() {
            revert();
            return true;
        }

        @Override public boolean revertAll() {
            // The journal's Revert ends the history at the start: it is no step of its own.
            mQuiet = true;
            try {
                revert();
            } finally {
                mQuiet = false;
            }
            mUndo.clear();
            return true;
        }

        @Override public void forget(long token) {
            Iterator<Step> steps = mUndo.iterator();
            while (steps.hasNext()) {
                if (steps.next().token == token) {
                    steps.remove();
                    return;
                }
            }
        }

        @Override public boolean survivesRebuild() {
            return true;
        }
    };

    public boolean canUndo() {
        if (mEnded) return false;
        reconcile();
        return !mUndo.isEmpty();
    }

    /** Reverses the latest step still the session's; settings written from outside since are skipped. */
    public void undo() {
        if (mEnded) return;
        reconcile();
        Step step = mUndo.poll();
        if (step == null) return;
        for (Map.Entry<Setting, Object[]> entry : step.rows.entrySet()) {
            write(entry.getKey(), entry.getValue()[0]);
        }
    }

    /**
     * Puts every setting the session changed back to what it held when the session opened, as one
     * step. Settings written from outside since are skipped.
     */
    public void revert() {
        if (mEnded) return;
        reconcile();
        Step step = new Step();
        for (Map.Entry<Setting, Object> entry : new HashMap<>(mLastWritten).entrySet()) {
            Setting setting = entry.getKey();
            if (!mBaseline.containsKey(setting)) continue;
            Object base = mBaseline.get(setting);
            Object now = entry.getValue();
            if (Objects.equals(base, now)) continue;
            step.rows.put(setting, new Object[] {now, base});
            write(setting, base);
        }
        if (!step.rows.isEmpty()) pushStep(step);
    }

    /**
     * How many settings this session changed and still holds changed, as the screen shows them: a
     * setting that follows another (a surface following Global, landscape's grid following
     * portrait's) and one holding the very number it follows look the same, so moving between the
     * two is no change.
     */
    public int changeCount() {
        if (mEnded) return 0;
        reconcile();
        int count = 0;
        for (Map.Entry<Setting, Object> entry : mLastWritten.entrySet()) {
            Setting setting = entry.getKey();
            if (!Objects.equals(inEffect(setting, entry.getValue()),
                    inEffect(setting, mBaseline.get(setting)))) count++;
        }
        return count;
    }

    /** What {@code value} gives the screen: a follow (null) as the number it follows now. */
    @Nullable
    private Object inEffect(@NonNull Setting setting, @Nullable Object value) {
        if (value != null) return value;
        switch (setting.kind) {
            case OWN: return setting.property == null ? null : mStore.global(setting.property);
            case LANDSCAPE_COLUMNS: return mHome == null ? null : mHome.columns();
            case LANDSCAPE_ROWS: return mHome == null ? null : mHome.rows();
            default: return null;
        }
    }

    /** How many settings this session changed were then set elsewhere, and kept as set there. */
    public int keptElsewhereCount() {
        if (mEnded) return 0;
        reconcile();
        return mKeptElsewhere.size();
    }

    /** Edit mode closed: the changes stay, the history goes. */
    public void end() {
        mEnded = true;
        mUndo.clear();
        mBaseline.clear();
        mLastWritten.clear();
        mKeptElsewhere.clear();
        mDragStart.clear();
    }

    // ---------------------------------------------------------------- surviving a recreate

    /**
     * The visit as text, for the window that is about to be rebuilt (a theme change recreates it):
     * the history, the baselines and what is kept elsewhere. Null once the session has ended.
     */
    @Nullable
    public String save() {
        if (mEnded) return null;
        reconcile();
        try {
            JSONObject out = new JSONObject();
            out.put("baseline", pairs(mBaseline));
            out.put("written", pairs(mLastWritten));
            JSONArray kept = new JSONArray();
            for (Setting setting : mKeptElsewhere) kept.put(setting.encode());
            out.put("kept", kept);
            JSONArray steps = new JSONArray();
            for (Step step : mUndo) {
                JSONArray rows = new JSONArray();
                for (Map.Entry<Setting, Object[]> row : step.rows.entrySet()) {
                    JSONArray one = new JSONArray();
                    one.put(row.getKey().encode());
                    one.put(row.getValue()[0] == null ? JSONObject.NULL : row.getValue()[0]);
                    one.put(row.getValue()[1] == null ? JSONObject.NULL : row.getValue()[1]);
                    rows.put(one);
                }
                steps.put(rows);
            }
            out.put("undo", steps);
            JSONArray tokens = new JSONArray();
            for (Step step : mUndo) tokens.put(step.token);
            out.put("tokens", tokens);
            out.put("nextToken", mNextToken);
            if (mJournal != null) out.put("journal", mJournal.save());
            else if (mCarriedJournal != null) out.put("journal", mCarriedJournal);
            return out.toString();
        } catch (JSONException e) {
            return null;
        }
    }

    /**
     * Opens a session over the stores as {@link #save()} left it: the same history and baselines.
     * What the stores hold now is checked as for any session, so a setting written elsewhere in
     * between is the outside's. Null when {@code saved} cannot be read.
     */
    @Nullable
    public static EditSession restore(@NonNull String saved, @NonNull TrmxLookStore store,
                                      @Nullable Launcher launcher, @Nullable Wallpaper wallpaper) {
        return restore(saved, store, launcher, wallpaper, null);
    }

    /** As {@link #restore(String, TrmxLookStore, Launcher, Wallpaper)}, with Home's settings too. */
    @Nullable
    public static EditSession restore(@NonNull String saved, @NonNull TrmxLookStore store,
                                      @Nullable Launcher launcher, @Nullable Wallpaper wallpaper,
                                      @Nullable Home home) {
        return restore(saved, store, launcher, wallpaper, home, null);
    }

    /** As {@link #restore(String, TrmxLookStore, Launcher, Wallpaper, Home)}, with the control bar's settings too. */
    @Nullable
    public static EditSession restore(@NonNull String saved, @NonNull TrmxLookStore store,
                                      @Nullable Launcher launcher, @Nullable Wallpaper wallpaper,
                                      @Nullable Home home, @Nullable Bar bar) {
        return restore(saved, store, launcher, wallpaper, home, bar, null);
    }

    /** As above, with the Workspace card's {@link Keyed} settings too. */
    @Nullable
    public static EditSession restore(@NonNull String saved, @NonNull TrmxLookStore store,
                                      @Nullable Launcher launcher, @Nullable Wallpaper wallpaper,
                                      @Nullable Home home, @Nullable Bar bar, @Nullable Keyed keyed) {
        EditSession session = new EditSession(store, launcher, wallpaper, home, bar, keyed);
        try {
            JSONObject in = new JSONObject(saved);
            if (!session.readPairs(in.getJSONArray("baseline"), session.mBaseline)
                || !session.readPairs(in.getJSONArray("written"), session.mLastWritten)) return null;
            JSONArray kept = in.getJSONArray("kept");
            for (int i = 0; i < kept.length(); i++) {
                Setting setting = Setting.decode(kept.getString(i));
                if (setting == null) return null;
                session.mKeptElsewhere.add(setting);
            }
            JSONArray steps = in.getJSONArray("undo");
            for (int i = 0; i < steps.length(); i++) {
                Step step = new Step();
                JSONArray rows = steps.getJSONArray(i);
                for (int j = 0; j < rows.length(); j++) {
                    JSONArray one = rows.getJSONArray(j);
                    Setting setting = Setting.decode(one.getString(0));
                    if (setting == null) return null;
                    step.rows.put(setting, new Object[] {value(one, 1), value(one, 2)});
                }
                session.mUndo.addLast(step);
            }
            // Steps carried before the journal existed get fresh tokens.
            JSONArray tokens = in.optJSONArray("tokens");
            long next = in.optLong("nextToken", 1);
            int index = 0;
            for (Step step : session.mUndo) {
                step.token = tokens != null && index < tokens.length()
                    ? tokens.getLong(index) : next++;
                index++;
            }
            session.mNextToken = Math.max(next, 1);
            for (Step step : session.mUndo) {
                session.mNextToken = Math.max(session.mNextToken, step.token + 1);
            }
            session.mCarriedJournal = in.optString("journal", null);
        } catch (JSONException e) {
            return null;
        }
        session.reconcile();
        return session;
    }

    @NonNull
    private static JSONArray pairs(@NonNull Map<Setting, Object> map) throws JSONException {
        JSONArray out = new JSONArray();
        for (Map.Entry<Setting, Object> entry : map.entrySet()) {
            JSONArray one = new JSONArray();
            one.put(entry.getKey().encode());
            one.put(entry.getValue() == null ? JSONObject.NULL : entry.getValue());
            out.put(one);
        }
        return out;
    }

    private boolean readPairs(@NonNull JSONArray in, @NonNull Map<Setting, Object> into)
            throws JSONException {
        for (int i = 0; i < in.length(); i++) {
            JSONArray one = in.getJSONArray(i);
            Setting setting = Setting.decode(one.getString(0));
            if (setting == null) return false;
            into.put(setting, value(one, 1));
        }
        return true;
    }

    /** An Integer, a String or null. */
    @Nullable
    private static Object value(@NonNull JSONArray row, int index) throws JSONException {
        if (row.isNull(index)) return null;
        Object raw = row.get(index);
        if (raw instanceof Number) return ((Number) raw).intValue();
        return raw.toString();
    }

    // ---------------------------------------------------------------- the stores

    private boolean editable(@NonNull Setting setting) {
        if (mEnded) return false;
        switch (setting.kind) {
            case KEYED_NUMBER:
            case KEYED_CHOICE: return mKeyed != null;
            case OWN: return setting.surface != null && setting.surface.acceptsOwn;
            case ICON_PACK: return mLauncher != null;
            case THEME:
            case DIM:
            case HOME_DIM:
            case DRIFT:
            case COLOURS: return mWallpaper != null;
            case COLUMNS:
            case ROWS:
            case LANDSCAPE_COLUMNS:
            case LANDSCAPE_ROWS:
            case LABELS:
            case NUMERALS:
            case AZ_EDGE: return mHome != null && mHome.available();
            case BAR_READING:
            case BAR_RAIL:
            case BAR_TOOLS_HOME:
            case BAR_TOOLS_TERMINAL:
            case BAR_TOOLS_LINUX:
            case BAR_APPS:
            case BAR_ICON_SIZE:
            case BAR_GAP:
            case BAR_APP_ROWS:
            case BAR_STATUS:
            case BAR_DETAIL:
            case BAR_READINGS: return mBar != null;
            default: return true;
        }
    }

    /** What the setting holds now: an Integer, a String, or null for an own value's absence. */
    @Nullable
    private Object read(@NonNull Setting setting) {
        switch (setting.kind) {
            case KEYED_NUMBER:
            case KEYED_CHOICE: return mKeyed == null || setting.key == null ? null : mKeyed.get(setting.key);
            case OWN:
                return mStore.holdsOwn(setting.surface, setting.property)
                    ? (Object) mStore.value(setting.surface, setting.property) : null;
            case CUSTOM: return mStore.customValue(setting.property);
            case CUSTOM_TINT: return mStore.customTint();
            case CORNERS: return mStore.cornerRadiusDp();
            case TINT: return mStore.tint();
            case DEPTH: return mStore.depth();
            case SHINE: return mStore.shine();
            case EDGE_WIDTH: return mStore.edgeWidth();
            case GRAIN: return mStore.grainSet() ? Integer.valueOf(mStore.grainStop()) : null;
            case READABLE_GLASS: return mStore.readableGlass() ? 1 : 0;
            case LOOK: return mStore.look();
            case ICON_PACK: return mLauncher == null ? null : mLauncher.iconPack();
            case THEME: return mWallpaper == null ? null : mWallpaper.theme();
            case DIM: return mWallpaper == null ? null : mWallpaper.dim();
            case HOME_DIM: return mWallpaper == null ? null : mWallpaper.homeDim();
            case DRIFT: return mWallpaper == null ? null : (mWallpaper.drift() ? 1 : 0);
            case COLOURS:
                return mWallpaper == null ? null : (mWallpaper.coloursFromWallpaper() ? 1 : 0);
            case COLUMNS: return mHome == null ? null : mHome.columns();
            case ROWS: return mHome == null ? null : mHome.rows();
            case LANDSCAPE_COLUMNS: return mHome == null ? null : mHome.landscapeColumns();
            case LANDSCAPE_ROWS: return mHome == null ? null : mHome.landscapeRows();
            case LABELS: return mHome == null ? null : mHome.labels();
            case NUMERALS: return mHome == null ? null : mHome.numerals();
            case AZ_EDGE: return mHome == null ? null : mHome.azEdge();
            case BAR_READING: return mBar == null ? null : (mBar.reading() ? 1 : 0);
            case BAR_RAIL: return mBar == null ? null : mBar.railSide();
            case BAR_TOOLS_HOME: return mBar == null ? null : mBar.tools(Bar.PLACE_HOME);
            case BAR_TOOLS_TERMINAL: return mBar == null ? null : mBar.tools(Bar.PLACE_TERMINAL);
            case BAR_TOOLS_LINUX: return mBar == null ? null : mBar.tools(Bar.PLACE_LINUX);
            case BAR_STATUS: return mBar == null ? null : mBar.statusPlace();
            case BAR_APPS: return mBar == null ? null : mBar.appsPerPage();
            case BAR_ICON_SIZE: return mBar == null ? null : mBar.appIconSize();
            case BAR_GAP: return mBar == null ? null : mBar.appGap();
            case BAR_APP_ROWS: return mBar == null ? null : mBar.appRows() ? ON : OFF;
            case BAR_DETAIL: return mBar == null ? null : mBar.readingDetail();
            case BAR_READINGS: return mBar == null ? null : mBar.readings();
            default: return null;
        }
    }

    private void apply(@NonNull Setting setting, @Nullable Object value) {
        switch (setting.kind) {
            case KEYED_NUMBER:
            case KEYED_CHOICE:
                if (mKeyed != null && setting.key != null && value != null) mKeyed.set(setting.key, value);
                break;
            case OWN:
                if (value == null) mStore.followGlobal(setting.surface, setting.property);
                else mStore.setOwn(setting.surface, setting.property, (Integer) value);
                break;
            case CUSTOM: mStore.setCustomValue(setting.property, (Integer) value); break;
            case CUSTOM_TINT: mStore.setCustomTint((Integer) value); break;
            case CORNERS: mStore.setCornerRadiusDp((Integer) value); break;
            case TINT: mStore.setTint((String) value); break;
            case DEPTH: mStore.setDepth((Integer) value); break;
            case SHINE: mStore.setShine((Integer) value); break;
            case EDGE_WIDTH: mStore.setEdgeWidth((Integer) value); break;
            case GRAIN:
                if (value == null) mStore.clearGrain();
                else mStore.setGrainStop((Integer) value);
                break;
            case READABLE_GLASS: mStore.setReadableGlass((Integer) value != 0); break;
            case LOOK: mStore.wear((String) value); break;
            case ICON_PACK: if (mLauncher != null) mLauncher.setIconPack((String) value); break;
            case THEME: if (mWallpaper != null) mWallpaper.setTheme((String) value); break;
            case DIM: if (mWallpaper != null) mWallpaper.setDim((Integer) value); break;
            case HOME_DIM: if (mWallpaper != null) mWallpaper.setHomeDim((Integer) value); break;
            case DRIFT: if (mWallpaper != null) mWallpaper.setDrift((Integer) value != 0); break;
            case COLOURS:
                if (mWallpaper != null) mWallpaper.setColoursFromWallpaper((Integer) value != 0);
                break;
            case COLUMNS: if (mHome != null) mHome.setColumns((Integer) value); break;
            case ROWS: if (mHome != null) mHome.setRows((Integer) value); break;
            case LANDSCAPE_COLUMNS: if (mHome != null) mHome.setLandscapeColumns((Integer) value); break;
            case LANDSCAPE_ROWS: if (mHome != null) mHome.setLandscapeRows((Integer) value); break;
            case LABELS: if (mHome != null) mHome.setLabels((String) value); break;
            case NUMERALS: if (mHome != null) mHome.setNumerals((String) value); break;
            case AZ_EDGE: if (mHome != null) mHome.setAzEdge((String) value); break;
            case BAR_READING: if (mBar != null) mBar.setReading((Integer) value != 0); break;
            case BAR_RAIL: if (mBar != null) mBar.setRailSide((String) value); break;
            case BAR_TOOLS_HOME: if (mBar != null) mBar.setTools(Bar.PLACE_HOME, (String) value); break;
            case BAR_TOOLS_TERMINAL:
                if (mBar != null) mBar.setTools(Bar.PLACE_TERMINAL, (String) value);
                break;
            case BAR_TOOLS_LINUX: if (mBar != null) mBar.setTools(Bar.PLACE_LINUX, (String) value); break;
            case BAR_STATUS: if (mBar != null) mBar.setStatusPlace((String) value); break;
            case BAR_APPS: if (mBar != null) mBar.setAppsPerPage((Integer) value); break;
            case BAR_ICON_SIZE: if (mBar != null) mBar.setAppIconSize((Integer) value); break;
            case BAR_GAP: if (mBar != null) mBar.setAppGap((Integer) value); break;
            case BAR_APP_ROWS: if (mBar != null) mBar.setAppRows(!OFF.equals(value)); break;
            case BAR_DETAIL: if (mBar != null) mBar.setReadingDetail((String) value); break;
            case BAR_READINGS: if (mBar != null) mBar.setReadings((String) value); break;
            default: break;
        }
    }

    /** What a write of {@code value} will leave, as near as the session can tell before it lands. */
    @Nullable
    private static Object expected(@NonNull Setting setting, @Nullable Object value) {
        if (value instanceof Integer && setting.property != null) {
            return setting.property.fit((Integer) value);
        }
        if (value instanceof Integer && (setting.kind == Setting.Kind.DEPTH
                || setting.kind == Setting.Kind.SHINE)) {
            return Math.max(0, Math.min(100, (Integer) value));
        }
        if (value instanceof Integer && setting.kind == Setting.Kind.EDGE_WIDTH) {
            return com.termux.shared.termux.settings.preferences.GlassMaterial.clampEdgeWidth((Integer) value);
        }
        if (value instanceof Integer && setting.kind == Setting.Kind.GRAIN) {
            return Math.max(0, Math.min(com.termux.app.look.TrmxBlurStops.COUNT - 1, (Integer) value));
        }
        if (value instanceof Integer && setting.kind == Setting.Kind.CUSTOM_TINT) {
            return Math.max(0, Math.min(TrmxLookStore.MAX_CUSTOM_TINT, (Integer) value));
        }
        if (value instanceof Integer && (setting.kind == Setting.Kind.DIM
                || setting.kind == Setting.Kind.HOME_DIM)) {
            return Math.max(0, Math.min(100, (Integer) value));
        }
        if (value instanceof Integer && (setting.kind == Setting.Kind.COLUMNS
                || setting.kind == Setting.Kind.LANDSCAPE_COLUMNS)) {
            return Math.max(Home.STORED_MIN_COLUMNS, Math.min(Home.MAX_COLUMNS, (Integer) value));
        }
        if (value instanceof Integer && (setting.kind == Setting.Kind.ROWS
                || setting.kind == Setting.Kind.LANDSCAPE_ROWS)) {
            return Math.max(Home.STORED_MIN_ROWS, Math.min(Home.MAX_ROWS, (Integer) value));
        }
        return value;
    }

    /** The session takes the setting over: its baseline is kept, and it is no longer the outside's. */
    private void claim(@NonNull Setting setting, @Nullable Object expected) {
        if (!mBaseline.containsKey(setting)) mBaseline.put(setting, read(setting));
        mKeptElsewhere.remove(setting);
        mLastWritten.put(setting, expected(setting, expected));
    }

    private void write(@NonNull Setting setting, @Nullable Object value) {
        // The stores tell their listeners during the write, and the screen asks this session then:
        // what the write will leave is recorded first, and nothing is reconciled until it lands.
        claim(setting, value);
        mWriting = true;
        try {
            apply(setting, value);
        } finally {
            mWriting = false;
        }
        // What the store holds after the write, so it compares equal later.
        mLastWritten.put(setting, read(setting));
    }

    private void oneStep(@NonNull Setting setting, @Nullable Object value) {
        Object from = read(setting);
        write(setting, value);
        Object to = read(setting);
        if (!Objects.equals(from, to)) push(setting, from, to);
    }

    private void push(@NonNull Setting setting, @Nullable Object from, @Nullable Object to) {
        Step step = new Step();
        step.rows.put(setting, new Object[] {from, to});
        pushStep(step);
    }

    /**
     * Hands every setting written from outside since the session last wrote it to the outside: its
     * baseline becomes what it holds now, and every step forgets it.
     */
    private void reconcile() {
        if (mWriting) return;
        Iterator<Map.Entry<Setting, Object>> written = mLastWritten.entrySet().iterator();
        List<Setting> handed = new ArrayList<>();
        while (written.hasNext()) {
            Map.Entry<Setting, Object> entry = written.next();
            Setting setting = entry.getKey();
            Object now = read(setting);
            if (Objects.equals(now, entry.getValue())) continue;
            written.remove();
            mBaseline.put(setting, now);
            mKeptElsewhere.add(setting);
            if (mDragStart.containsKey(setting)) mDragStart.put(setting, now);
            handed.add(setting);
        }
        if (handed.isEmpty()) return;
        Iterator<Step> steps = mUndo.iterator();
        while (steps.hasNext()) {
            Step step = steps.next();
            for (Setting setting : handed) step.rows.remove(setting);
            if (step.rows.isEmpty()) steps.remove();
        }
    }
}
