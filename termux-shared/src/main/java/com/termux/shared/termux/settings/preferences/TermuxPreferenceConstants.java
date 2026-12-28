package com.termux.shared.termux.settings.preferences;

/*
 * Version: v0.17.0
 *
 * Changelog
 *
 * - 0.1.0 (2021-03-12)
 *      - Initial Release.
 *
 * - 0.2.0 (2021-03-13)
 *      - Added `KEY_LOG_LEVEL` and `KEY_TERMINAL_VIEW_LOGGING_ENABLED`.
 *
 * - 0.3.0 (2021-03-16)
 *      - Changed to per app scoping of variables so that the same file can store all constants of
 *          Termux app and its plugins. This will allow {@link com.termux.app.TermuxSettings} to
 *          manage preferences of plugins as well if they don't have launcher activity themselves
 *          and also allow plugin apps to make changes to preferences from background.
 *      - Added following to `TERMUX_TASKER_APP`:
 *           `KEY_LOG_LEVEL`.
 *
 * - 0.4.0 (2021-03-13)
 *      - Added following to `TERMUX_APP`:
 *          `KEY_PLUGIN_ERROR_NOTIFICATIONS_ENABLED` and `DEFAULT_VALUE_PLUGIN_ERROR_NOTIFICATIONS_ENABLED`.
 *
 * - 0.5.0 (2021-03-24)
 *      - Added following to `TERMUX_APP`:
 *          `KEY_LAST_NOTIFICATION_ID` and `DEFAULT_VALUE_KEY_LAST_NOTIFICATION_ID`.
 *
 * - 0.6.0 (2021-03-24)
 *      - Change `DEFAULT_VALUE_KEEP_SCREEN_ON` value to `false` in `TERMUX_APP`.
 *
 * - 0.7.0 (2021-03-27)
 *      - Added following to `TERMUX_APP`:
 *          `KEY_SOFT_KEYBOARD_ENABLED` and `DEFAULT_VALUE_KEY_SOFT_KEYBOARD_ENABLED`.
 *
 * - 0.8.0 (2021-04-06)
 *      - Added following to `TERMUX_APP`:
 *          `KEY_CRASH_REPORT_NOTIFICATIONS_ENABLED` and `DEFAULT_VALUE_CRASH_REPORT_NOTIFICATIONS_ENABLED`.
 *
 * - 0.9.0 (2021-04-07)
 *      - Updated javadocs.
 *
 * - 0.10.0 (2021-05-12)
 *      - Added following to `TERMUX_APP`:
 *          `KEY_SOFT_KEYBOARD_ENABLED_ONLY_IF_NO_HARDWARE` and `DEFAULT_VALUE_KEY_SOFT_KEYBOARD_ENABLED_ONLY_IF_NO_HARDWARE`.
 *
 * - 0.11.0 (2021-07-08)
 *      - Added following to `TERMUX_APP`:
 *          `KEY_DISABLE_TERMINAL_MARGIN_ADJUSTMENT`.
 *
 * - 0.12.0 (2021-08-27)
 *      - Added `TERMUX_API_APP.KEY_LOG_LEVEL`, `TERMUX_BOOT_APP.KEY_LOG_LEVEL`,
 *          `TERMUX_FLOAT_APP.KEY_LOG_LEVEL`, `TERMUX_STYLING_APP.KEY_LOG_LEVEL`,
 *          `TERMUX_Widget_APP.KEY_LOG_LEVEL`.
 *
 * - 0.13.0 (2021-09-02)
 *      - Added following to `TERMUX_FLOAT_APP`:
 *          `KEY_WINDOW_X`, `KEY_WINDOW_Y`, `KEY_WINDOW_WIDTH`, `KEY_WINDOW_HEIGHT`, `KEY_FONTSIZE`,
 *          `KEY_TERMINAL_VIEW_KEY_LOGGING_ENABLED`.
 *
 * - 0.14.0 (2021-09-04)
 *      - Added `TERMUX_WIDGET_APP.KEY_TOKEN`.
 *
 * - 0.15.0 (2021-09-05)
 *      - Added following to `TERMUX_TASKER_APP`:
 *          `KEY_LAST_PENDING_INTENT_REQUEST_CODE` and `DEFAULT_VALUE_KEY_LAST_PENDING_INTENT_REQUEST_CODE`.
 *
 * - 0.16.0 (2022-06-11)
 *      - Added following to `TERMUX_APP`:
 *          `KEY_APP_SHELL_NUMBER_SINCE_BOOT` and `KEY_TERMINAL_SESSION_NUMBER_SINCE_BOOT`.
 *
 * - 0.16.5 (2022-08-18)
 *      - Add `KEY_ACTIVITY_FINISH_REMOVE_TASK`.
 */
import com.termux.shared.shell.command.ExecutionCommand;

/**
 * A class that defines shared constants of the SharedPreferences used by Termux app and its plugins.
 * This class will be hosted by termux-shared lib and should be imported by other termux plugin
 * apps as is instead of copying constants to random classes. The 3rd party apps can also import
 * it for interacting with termux apps. If changes are made to this file, increment the version number
 * and add an entry in the Changelog section above.
 */
public final class TermuxPreferenceConstants {

    /**
     * Termux app constants.
     */
    public static final class TERMUX_APP {

        /**
         * Defines the key for whether terminal view margin adjustment that is done to prevent soft
         * keyboard from covering bottom part of terminal view on some devices is enabled or not.
         * Margin adjustment may cause screen flickering on some devices and so should be disabled.
         */
        public static final String KEY_TERMINAL_MARGIN_ADJUSTMENT = "terminal_margin_adjustment";

        public static final boolean DEFAULT_TERMINAL_MARGIN_ADJUSTMENT = true;

        /**
         * Defines a one-time migration marker for restoring terminal margin adjustment default after
         * temporary workaround builds forced it off.
         */
        public static final String KEY_TERMINAL_MARGIN_ADJUSTMENT_DEFAULT_MIGRATION_DONE =
            "terminal_margin_adjustment_default_migration_done";

        public static final boolean DEFAULT_TERMINAL_MARGIN_ADJUSTMENT_DEFAULT_MIGRATION_DONE = false;

        /**
         * Defines the key for whether to show terminal toolbar containing extra keys and text input field.
         */
        public static final String KEY_SHOW_TERMINAL_TOOLBAR = "show_extra_keys";

        public static final boolean DEFAULT_VALUE_SHOW_TERMINAL_TOOLBAR = true;

        /**
         * Defines the key for app launcher button count.
         */
        public static final String KEY_APP_LAUNCHER_BUTTON_COUNT = "app_launcher_button_count";

        public static final int DEFAULT_APP_LAUNCHER_BUTTON_COUNT = 7;

        /**
         * Defines the key for app launcher input split character.
         */
        public static final String KEY_APP_LAUNCHER_INPUT_CHAR = "app_launcher_input_char";

        public static final String DEFAULT_APP_LAUNCHER_INPUT_CHAR = "%";

        /** Defines the key for whether typing the app search prefix starts app search. */
        public static final String KEY_APP_LAUNCHER_INPUT_CHAR_ENABLED = "app_launcher_input_char_enabled";

        public static final boolean DEFAULT_APP_LAUNCHER_INPUT_CHAR_ENABLED = true;

        /**
         * Defines the key for app launcher default buttons.
         */
        public static final String KEY_APP_LAUNCHER_DEFAULT_BUTTONS = "app_launcher_default_buttons";

        public static final String DEFAULT_APP_LAUNCHER_DEFAULT_BUTTONS = "";

        /**
         * Defines the key for enabling the launcher app icons row.
         */
        public static final String KEY_APP_LAUNCHER_APPS_ROW_ENABLED = "app_launcher_apps_row_enabled";

        public static final boolean DEFAULT_APP_LAUNCHER_APPS_ROW_ENABLED = true;

        /**
         * Defines the key for which screen edge the landscape dock rail is docked to. The app
         * drawer's pull runs away from that edge, so this also picks the swipe that opens it.
         */
        public static final String KEY_APP_LAUNCHER_DOCK_RAIL_SIDE = "app_launcher_dock_rail_side";

        public static final String APP_LAUNCHER_DOCK_RAIL_SIDE_LEFT = "left";

        public static final String APP_LAUNCHER_DOCK_RAIL_SIDE_RIGHT = "right";

        public static final String DEFAULT_APP_LAUNCHER_DOCK_RAIL_SIDE =
            APP_LAUNCHER_DOCK_RAIL_SIDE_LEFT;

        /**
         * Defines the key for enabling the terminal extra-keys dock row.
         */
        public static final String KEY_APP_LAUNCHER_EXTRA_KEYS_ROW_ENABLED =
            "app_launcher_extra_keys_row_enabled";

        public static final boolean DEFAULT_APP_LAUNCHER_EXTRA_KEYS_ROW_ENABLED = true;

        /**
         * Defines the key for enabling the home widget pane reached by the status bar pull-down.
         */
        public static final String KEY_APP_LAUNCHER_WIDGET_PANE_ENABLED =
            "app_launcher_widget_pane_enabled";

        public static final boolean DEFAULT_APP_LAUNCHER_WIDGET_PANE_ENABLED = true;

        /** The numerals of the launcher's own widgets: {@code sans} or {@code mono}. */
        public static final String KEY_APP_LAUNCHER_BUILTIN_WIDGET_STYLE =
            "app_launcher_builtin_widget_style";
        public static final String DEFAULT_APP_LAUNCHER_BUILTIN_WIDGET_STYLE = "sans";

        /** The widget pane's grid: how many columns across and rows down a page has. */
        public static final String KEY_APP_LAUNCHER_WIDGET_GRID_COLUMNS = "app_launcher_widget_grid_columns";

        public static final int DEFAULT_APP_LAUNCHER_WIDGET_GRID_COLUMNS = 4;

        public static final int MIN_APP_LAUNCHER_WIDGET_GRID_COLUMNS = 2;

        public static final int MAX_APP_LAUNCHER_WIDGET_GRID_COLUMNS = 12;

        public static final String KEY_APP_LAUNCHER_WIDGET_GRID_ROWS = "app_launcher_widget_grid_rows";

        public static final int DEFAULT_APP_LAUNCHER_WIDGET_GRID_ROWS = 5;

        public static final int MIN_APP_LAUNCHER_WIDGET_GRID_ROWS = 2;

        public static final int MAX_APP_LAUNCHER_WIDGET_GRID_ROWS = 12;

        /**
         * The retired Display switch: the display comes up on demand now (ADR 0008). Removed by
         * {@code WallReworkMigration}; nothing reads it.
         */
        public static final String KEY_X11_DISPLAY_ENABLED = "x11_display_enabled";

        /** Command line the "Start display" button and the start-up opt-in run. */
        public static final String KEY_X11_DISPLAY_COMMAND = "x11_display_command";

        public static final String DEFAULT_X11_DISPLAY_COMMAND = "termux-x11 :0";

        /** Run the start command when the launcher's service comes up. Off: a home screen that never asked for a display pays nothing for one. */
        public static final String KEY_X11_DISPLAY_AUTOSTART = "x11_display_autostart";

        public static final boolean DEFAULT_X11_DISPLAY_AUTOSTART = false;

        /**
         * Put {@code DISPLAY} into new shells while a display is running. On: an X app started
         * from a launcher terminal finds the display rather than running with no window.
         */
        public static final String KEY_X11_SET_DISPLAY_ENV = "x11_set_display_env";

        public static final boolean DEFAULT_X11_SET_DISPLAY_ENV = true;

        /** The X screen's dots per inch when the launcher starts the server; 0 leaves it to the server. */
        public static final String KEY_X11_DISPLAY_DPI = "x11_display_dpi";

        public static final int DEFAULT_X11_DISPLAY_DPI = 0;

        /**
         * Raise the keyboard when a tap on the display lands on a text field, and put it down
         * when the next tap lands elsewhere. Only read while the touch mode is Touchscreen.
         */
        public static final String KEY_X11_KEYBOARD_FOLLOWS_TEXT = "x11_keyboard_follows_text";

        public static final boolean DEFAULT_X11_KEYBOARD_FOLLOWS_TEXT = true;

        /**
         * Type into the display with the phone's own keyboard instead of the launcher's. Read on
         * the Display place only; the terminal keeps the launcher's keyboard either way.
         */
        public static final String KEY_X11_ANDROID_KEYBOARD = "x11_android_keyboard";

        public static final boolean DEFAULT_X11_ANDROID_KEYBOARD = false;

        /** Pass {@code -legacy-drawing} when the launcher starts the server. */
        public static final String KEY_X11_LEGACY_DRAWING = "x11_legacy_drawing";

        public static final boolean DEFAULT_X11_LEGACY_DRAWING = false;

        /** Pass {@code -force-bgra} when the launcher starts the server. */
        public static final String KEY_X11_FORCE_BGRA = "x11_force_bgra";

        public static final boolean DEFAULT_X11_FORCE_BGRA = false;

        /** Whether launcherctl may restart the phone (restart, recovery, bootloader). */
        public static final String KEY_LAUNCHERCTL_ROOT_REBOOT = "launcherctl_root_reboot";
        public static final boolean DEFAULT_LAUNCHERCTL_ROOT_REBOOT = false;

        /** List the prefix's Linux apps in the app drawer, to be run on the display. */
        public static final String KEY_X11_DRAWER_APPS = "x11_drawer_apps";

        public static final boolean DEFAULT_X11_DRAWER_APPS = true;

        /**
         * The launcher's own PulseAudio server for every terminal session, Linux app and proot
         * distro, started when something first may want sound.
         */
        public static final String KEY_LAUNCHER_SOUND = "launcher_sound";

        public static final boolean DEFAULT_LAUNCHER_SOUND = true;

        /** Mirror Linux media players into Android's media controls, and hold audio focus. */
        public static final String KEY_LAUNCHER_MEDIA_CONTROLS = "launcher_media_controls";

        public static final boolean DEFAULT_LAUNCHER_MEDIA_CONTROLS = true;

        /** The window manager the launcher starts with the server, so windows open full size. Empty for none. */
        public static final String KEY_X11_WINDOW_MANAGER = "x11_window_manager";

        public static final String DEFAULT_X11_WINDOW_MANAGER = "openbox";

        /**
         * What the display starts with when it comes up: empty for nothing, {@code desktop:<distro>}
         * for that distro's XFCE desktop, or {@code command} for {@link #KEY_X11_START_WITH_COMMAND}.
         */
        public static final String KEY_X11_START_WITH = "x11_start_with";

        public static final String DEFAULT_X11_START_WITH = "";

        /** The shell command the display starts with when {@link #KEY_X11_START_WITH} is {@code command}. */
        public static final String KEY_X11_START_WITH_COMMAND = "x11_start_with_command";

        public static final String DEFAULT_X11_START_WITH_COMMAND = "";

        /**
         * Which display Linux apps tapped in the drawer open under: {@code x11} (X11 Display) or
         * {@code wayland} (Wayland Display). A build without the Wayland host always uses
         * {@code x11}, whatever is stored.
         */
        public static final String KEY_LINUX_DISPLAY_BACKEND = "linux_display_backend";

        /**
         * Wayland Display for a new install on Android 13 and up (the developer, 2026-12-25); one from before it keeps
         * X11 Display ({@link #KEY_LINUX_DISPLAY_BACKEND_KEPT}).
         */
        public static final String DEFAULT_LINUX_DISPLAY_BACKEND =
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU ? "wayland" : "x11";

        /**
         * Written once at start-up, true where the stored X11 Display is the default the install came with and not a
         * choice, so Set up Linux apps still recommends Wayland Display there. False from the first choice on.
         */
        public static final String KEY_LINUX_DISPLAY_BACKEND_KEPT = "linux_display_backend_kept";

        /** Set once the phone-sized defaults (text size, touch mode) have been written on first turn-on. */
        public static final String KEY_X11_DEFAULTS_APPLIED = "x11_defaults_applied";

        /**
         * Whether the keyboard was up the last time the user left the Display place. Retired: every
         * place remembers its own, and this is read once to carry the old answer over.
         */
        public static final String KEY_X11_KEYBOARD_SHOWN = "x11_keyboard_shown";

        /**
         * The mark the status bar's Display badge wears: the Termux X11 glyph for native apps, or
         * the glyph of the proot distribution the display is used for.
         */
        public static final String KEY_X11_RUNTIME_BADGE = "x11_runtime_badge";

        /**
         * Where the extra keys sit while the Display place is showing: along the bottom as usual,
         * or as a column on one screen edge so the display keeps its height. The Display page's row
         * still carries this key, but the answer lives in the per-place layout store.
         */
        public static final String KEY_X11_EXTRA_KEYS_SIDE = "x11_extra_keys_side";

        public static final String X11_EXTRA_KEYS_SIDE_BOTTOM = "bottom";

        public static final String X11_EXTRA_KEYS_SIDE_LEFT = "left";

        public static final String X11_EXTRA_KEYS_SIDE_RIGHT = "right";

        public static final String DEFAULT_X11_EXTRA_KEYS_SIDE = X11_EXTRA_KEYS_SIDE_BOTTOM;

        public static final String DEFAULT_X11_RUNTIME_BADGE = "termux";

        /**
         * The place the pane wall last rested on; read by nothing since Start in (ADR 0008), kept
         * so {@code WallReworkMigration} can remove it.
         */
        public static final String KEY_WALL_LAST_PAGE = "wall_last_page";

        /**
         * Set once the Assistant page's own extra-keys row has been written to termux.properties
         * (every page follows Global unless it has a row, so Assistant keeps the row it had built
         * in). Never cleared: a user who later makes Assistant follow Global stays that way.
         */
        public static final String KEY_EXTRA_KEYS_ASSISTANT_ROW_WRITTEN = "extra_keys_assistant_row_written";

        /** The version {@code WallReworkMigration} last brought this install to; absent is 0. */
        public static final String KEY_WALL_MIGRATION_VERSION = "wall_migration_version";

        /**
         * Start in: the page a cold start shows, Home, the Terminal (ADR 0008) or the display
         * window, which only holds while the display starts with the launcher.
         */
        public static final String KEY_LAUNCHER_START_IN = "app_launcher_start_in";
        public static final String LAUNCHER_START_IN_HOME = "home";
        public static final String LAUNCHER_START_IN_TERMINAL = "workspace";
        public static final String LAUNCHER_START_IN_DISPLAY = "display";
        public static final String DEFAULT_LAUNCHER_START_IN = LAUNCHER_START_IN_HOME;

        /**
         * Use as: the launcher is the phone's Home screen ({@code home}: Home pages, widgets and
         * the Terminal) or the terminal only ({@code terminal}: no Home page, no Home settings,
         * no Home in Start in). Asked on the welcome sheet's first page; an install that never
         * answered is Home screen. Independent of whether the app is the system's home app.
         */
        public static final String KEY_USE_AS = "use_as";
        public static final String USE_AS_HOME = "home";
        public static final String USE_AS_TERMINAL = "terminal";
        /** Use as Terminal first: the home screen, opening on Workspace 1. */
        public static final String USE_AS_TERMINAL_HOME = "terminal_home";
        public static final String DEFAULT_USE_AS = USE_AS_HOME;

        /**
         * The palette gesture on Home: the keyboard swipe up from a Home page's bottom edge opens
         * the command palette with the keyboard ({@code swipe_up}, the default), or nothing
         * ({@code off}).
         */
        public static final String KEY_HOME_PALETTE_GESTURE = "app_launcher_home_palette_gesture";
        public static final String HOME_PALETTE_GESTURE_SWIPE_UP = "swipe_up";
        public static final String HOME_PALETTE_GESTURE_OFF = "off";
        public static final String DEFAULT_HOME_PALETTE_GESTURE = HOME_PALETTE_GESTURE_SWIPE_UP;

        /**
         * The retired usage mode: the terminal alone, the terminal with the home screen, or both
         * with the Linux display; {@link #APP_LAUNCHER_USE_CASE_MODE_LAUNCHER} is what the older
         * two-way switch wrote. Read once by {@code WallReworkMigration}, which maps it to Start in
         * and removes it; nothing else reads or writes it (ADR 0008).
         */
        public static final String KEY_APP_LAUNCHER_USE_CASE_MODE = "app_launcher_use_case_mode";

        public static final String APP_LAUNCHER_USE_CASE_MODE_LAUNCHER = "launcher";
        public static final String APP_LAUNCHER_USE_CASE_MODE_TERMINAL = "terminal";
        public static final String APP_LAUNCHER_USE_CASE_MODE_HOME = "home";
        public static final String APP_LAUNCHER_USE_CASE_MODE_DISPLAY = "display";

        /**
         * The retired usage mode's snapshot of the home surfaces, taken on the way into the
         * terminal alone. Removed by {@code WallReworkMigration}; nothing reads it.
         */
        public static final String KEY_APP_LAUNCHER_USE_CASE_SNAPSHOT =
            "app_launcher_use_case_snapshot";

        /**
         * Defines the key for showing active-notification dots on apps bar icons.
         */
        public static final String KEY_APP_LAUNCHER_NOTIFICATION_DOTS = "app_launcher_notification_dots";

        public static final boolean DEFAULT_APP_LAUNCHER_NOTIFICATION_DOTS = false;

        /**
         * Defines the key for the packages whose notifications are written to the history under
         * {@code ~/.launcherctl}. A string set, empty by default.
         *
         * <p>History is opt-in per app and separate from notification access itself. Notification
         * access is granted for dots, the status bar and the top pane, all of which only need
         * notifications in memory. Writing their contents -- titles, texts, expanded texts, so SMS
         * bodies, email previews and 2FA codes -- into the Termux home puts them inside the shell's
         * trust domain, where every package and script running under the app UID can read them.
         * That is a second, larger decision, so it is asked separately and only for the apps the
         * user names; an empty set records nothing.
         */
        public static final String KEY_APP_NOTIFICATION_HISTORY_PACKAGES =
            "app_notification_history_packages";

        /**
         * Defines the key for how many days a recorded notification is kept before it is pruned.
         * Allowed values are {@link #MIN_APP_NOTIFICATION_HISTORY_RETENTION_DAYS} to
         * {@link #MAX_APP_NOTIFICATION_HISTORY_RETENTION_DAYS}.
         */
        public static final String KEY_APP_NOTIFICATION_HISTORY_RETENTION_DAYS =
            "app_notification_history_retention_days";

        public static final int DEFAULT_APP_NOTIFICATION_HISTORY_RETENTION_DAYS = 30;
        public static final int MIN_APP_NOTIFICATION_HISTORY_RETENTION_DAYS = 1;
        public static final int MAX_APP_NOTIFICATION_HISTORY_RETENTION_DAYS = 365;

        /**
         * Defines the key for masking one-time codes (4-8 digits next to words like code, OTP or
         * PIN) before a notification is written to the history. On by default.
         */
        public static final String KEY_APP_NOTIFICATION_HISTORY_MASK_CODES =
            "app_notification_history_mask_codes";

        public static final boolean DEFAULT_APP_NOTIFICATION_HISTORY_MASK_CODES = true;

        /**
         * Defines the key for app launcher bar height scale.
         */
        public static final String KEY_APP_LAUNCHER_BAR_HEIGHT = "app_launcher_bar_height";

        public static final float DEFAULT_APP_LAUNCHER_BAR_HEIGHT = 2.18f;

        public static final float MIN_APP_LAUNCHER_BAR_HEIGHT = 0.4f;

        public static final float MAX_APP_LAUNCHER_BAR_HEIGHT = 3.0f;

        /**
         * Defines the Style of the whole chrome: {@code docked} or {@code floating}. The key keeps
         * its old name; the values were {@code default} / {@code rounded} until the one-time
         * migration of the Style rework ({@link #KEY_LAYOUT_STYLE_MIGRATED}).
         */
        public static final String KEY_APP_LAUNCHER_DOCK_STYLE = "app_launcher_dock_style";

        public static final String APP_LAUNCHER_DOCK_STYLE_DOCKED = "docked";

        public static final String APP_LAUNCHER_DOCK_STYLE_FLOATING = "floating";

        /** Old name of {@link #APP_LAUNCHER_DOCK_STYLE_DOCKED}; same stored value. */
        @Deprecated
        public static final String APP_LAUNCHER_DOCK_STYLE_DEFAULT = APP_LAUNCHER_DOCK_STYLE_DOCKED;

        /** Old name of {@link #APP_LAUNCHER_DOCK_STYLE_FLOATING}; same stored value. */
        @Deprecated
        public static final String APP_LAUNCHER_DOCK_STYLE_ROUNDED = APP_LAUNCHER_DOCK_STYLE_FLOATING;

        /** Stored value of Docked before the Style rework. Read by the migration only. */
        public static final String APP_LAUNCHER_DOCK_STYLE_LEGACY_DEFAULT = "default";

        /** Stored value of Floating before the Style rework. Read by the migration only. */
        public static final String APP_LAUNCHER_DOCK_STYLE_LEGACY_ROUNDED = "rounded";

        /** Pre-unification persisted value. Read for migration, but never write it again. */
        public static final String APP_LAUNCHER_DOCK_STYLE_LEGACY_VALARIE_CAPSULE = "valarie_capsule";

        public static final String DEFAULT_APP_LAUNCHER_DOCK_STYLE = APP_LAUNCHER_DOCK_STYLE_DOCKED;

        /** Retired with the Style rework: Docked covers it. Removed by the migration, never read. */
        public static final String KEY_LEGACY_TERMINAL_FLUSH_DOCK = "terminal_flush_dock";

        /** Set once the Style migration has renamed the style values and dropped the retired keys. */
        public static final String KEY_LAYOUT_STYLE_MIGRATED = "layout_style_migrated";

        /**
         * Home's own Style, Corners and Margin (ADR 0008): what the Home pages' chrome wears, apart
         * from the Terminal's {@link #KEY_APP_LAUNCHER_DOCK_STYLE},
         * {@link #KEY_SURFACE_GLOBAL_CORNER_RADIUS} and {@link #KEY_SURFACE_GLOBAL_SIDE_GAP}, in the same
         * stored forms. While one is unset it reads the Terminal's value, so an upgrade changes
         * nothing on screen; the first write to it pins it.
         */
        public static final String KEY_HOME_LAYOUT_STYLE = "home_layout_style";
        public static final String KEY_HOME_SURFACE_CORNER_RADIUS = "home_surface_corner_radius";
        public static final String KEY_HOME_SURFACE_SIDE_GAP = "home_surface_side_gap";

        /** Custom capsule corner radius in dp, or -1 to follow the selected dock style. */
        public static final String KEY_APP_LAUNCHER_DOCK_CORNER_RADIUS =
            "app_launcher_dock_corner_radius";
        public static final int DEFAULT_APP_LAUNCHER_DOCK_CORNER_RADIUS = -1;
        public static final int MAX_APP_LAUNCHER_DOCK_CORNER_RADIUS = 40;

        /** Whether swiping up on a badged dock icon opens its quick reply. */
        public static final String KEY_APP_LAUNCHER_QUICK_REPLY_SWIPE = "app_launcher_quick_reply_swipe";

        public static final boolean DEFAULT_APP_LAUNCHER_QUICK_REPLY_SWIPE = true;

        public static final String KEY_APP_LAUNCHER_DRAWER_VIEW_TYPE =
            "app_launcher_drawer_view_type";
        public static final String APP_LAUNCHER_DRAWER_VIEW_TYPE_VERTICAL = "vertical";
        public static final String APP_LAUNCHER_DRAWER_VIEW_TYPE_HORIZONTAL = "horizontal";
        public static final String APP_LAUNCHER_DRAWER_VIEW_TYPE_CATEGORIES = "categories";
        public static final String APP_LAUNCHER_DRAWER_VIEW_TYPE_DEFAULT = "default";
        public static final String DEFAULT_APP_LAUNCHER_DRAWER_VIEW_TYPE =
            APP_LAUNCHER_DRAWER_VIEW_TYPE_DEFAULT;
        /** One-time marker: existing installs without a stored drawer type were pinned to Vertical. */
        public static final String KEY_APP_LAUNCHER_DRAWER_VIEW_TYPE_PINNED =
            "app_launcher_drawer_view_type_pinned";

        /** Drawer: Bottom search bar. On until chosen; read through the drawer's own settings. */
        public static final String KEY_APP_LAUNCHER_DRAWER_SEARCH_BOTTOM =
            "app_launcher_drawer_search_bottom";
        /**
         * One-time marker: the bottom-bar value stored before the default became "bottom" was
         * forgotten (the page wrote {@code false} unasked when it attached).
         */
        public static final String KEY_APP_LAUNCHER_DRAWER_SEARCH_BOTTOM_FORGOTTEN =
            "app_launcher_drawer_search_bottom_forgotten";

        /**
         * Drawer icon size, columns and rows: "auto" or a number as text. Auto is the sizing the
         * drawer always had; the numbers are the steps Settings offers.
         */
        public static final String KEY_APP_LAUNCHER_DRAWER_ICON_SIZE = "app_launcher_drawer_icon_size";
        public static final String KEY_APP_LAUNCHER_DRAWER_COLUMNS = "app_launcher_drawer_columns";
        public static final String KEY_APP_LAUNCHER_DRAWER_ROWS = "app_launcher_drawer_rows";
        public static final String APP_LAUNCHER_DRAWER_GRID_AUTO = "auto";
        public static final String DEFAULT_APP_LAUNCHER_DRAWER_ICON_SIZE = APP_LAUNCHER_DRAWER_GRID_AUTO;
        public static final String DEFAULT_APP_LAUNCHER_DRAWER_COLUMNS = APP_LAUNCHER_DRAWER_GRID_AUTO;
        public static final String DEFAULT_APP_LAUNCHER_DRAWER_ROWS = APP_LAUNCHER_DRAWER_GRID_AUTO;

        /** Default drawer type's remembered section: "apps" or "categories". Remembered state, not a setting. */
        public static final String KEY_APP_LAUNCHER_DRAWER_SECTION = "app_launcher_drawer_section";
        public static final String APP_LAUNCHER_DRAWER_SECTION_APPS = "apps";
        public static final String APP_LAUNCHER_DRAWER_SECTION_CATEGORIES = "categories";
        public static final String DEFAULT_APP_LAUNCHER_DRAWER_SECTION = APP_LAUNCHER_DRAWER_SECTION_APPS;

        /**
         * Defines the key for opening the keyboard as soon as the app drawer opens, so the drawer
         * arrives ready to search instead of waiting for the pill to be tapped.
         */
        public static final String KEY_APP_LAUNCHER_DRAWER_SEARCH_ON_OPEN =
            "app_launcher_drawer_search_on_open";

        public static final boolean DEFAULT_APP_LAUNCHER_DRAWER_SEARCH_ON_OPEN = false;

        /**
         * Defines the key for searching the app drawer with the Android keyboard through a real text
         * field, so its suggestions and swipe typing apply, instead of the built-in keyboard's key
         * stream.
         */
        public static final String KEY_APP_LAUNCHER_DRAWER_SEARCH_ANDROID_KEYBOARD =
            "app_launcher_drawer_search_android_keyboard";

        public static final boolean DEFAULT_APP_LAUNCHER_DRAWER_SEARCH_ANDROID_KEYBOARD = false;

        /** Custom drawer corner radius in dp, or -1 to follow the shared rounded-surface token. */
        public static final String KEY_APP_LAUNCHER_DRAWER_CORNER_RADIUS =
            "app_launcher_drawer_corner_radius";
        public static final int DEFAULT_APP_LAUNCHER_DRAWER_CORNER_RADIUS = -1;
        public static final int MAX_APP_LAUNCHER_DRAWER_CORNER_RADIUS = 40;

        /**
         * Radius a Floating surface takes when its own radius is left on -1 (follow the style):
         * the dock capsule, the drawer and the terminal border all read this. The one resolver for
         * the sentinel is {@code TermuxAppSharedPreferences.resolveAutoCornerRadiusDp}.
         */
        public static final int DEFAULT_ROUNDED_SURFACE_CORNER_RADIUS_DP = 20;

        /**
         * The floating status surface shipped with its own adaptive answer to the -1 sentinel -
         * between these bounds, capped at half the pane height - instead of the shared 20dp above.
         * Kept as shipped: an upgrade must not reshape the pane. At the expanded pane height the
         * cap never bites, so the MAX is the number the surface actually shows and the number the
         * editor displays for it.
         */
        public static final int STATUS_AUTO_CORNER_RADIUS_MIN_DP = 16;
        public static final int STATUS_AUTO_CORNER_RADIUS_MAX_DP = 26;

        /*
         * There is no per-session "last section" key any more: the editor became one page when its
         * five tabs were dissolved, so there is no section to remember. A stored
         * "surface_tuning_last_section" from an older build is ignored.
         */

        /** Independent status-surface glass controls used by the live surface editor. */
        public static final String KEY_STATUS_BAR_BLUR_RADIUS = "status_bar_blur_radius";
        public static final int DEFAULT_STATUS_BAR_BLUR_RADIUS = 8;
        public static final String KEY_STATUS_BAR_OPACITY = "status_bar_opacity";
        public static final int DEFAULT_STATUS_BAR_OPACITY = 34;
        public static final String KEY_STATUS_BAR_GRAIN = "status_bar_grain";
        public static final int DEFAULT_STATUS_BAR_GRAIN = 18;
        public static final String KEY_STATUS_BAR_CORNER_RADIUS = "status_bar_corner_radius";
        public static final int DEFAULT_STATUS_BAR_CORNER_RADIUS = -1;
        public static final int MAX_STATUS_BAR_CORNER_RADIUS = 40;

        /**
         * Corner radius (dp) of the two chips on the status row — the sessions indicator and the
         * window pills — which wear one shape between them.
         *
         * <p>Outside the Global cascade, like the terminal frame's radius: this is the shape of two
         * pieces of content inside the status surface, not the shape of a surface. {@code -1} is
         * the shipped "follow the bar" state, which is square while Docked and the capsule's own
         * radius while Floating; any value the user dials in holds in both styles.
         */
        public static final String KEY_STATUS_INDICATOR_CORNER_RADIUS =
            "status_indicator_corner_radius";
        public static final int DEFAULT_STATUS_INDICATOR_CORNER_RADIUS = -1;
        public static final int MAX_STATUS_INDICATOR_CORNER_RADIUS = 16;

        /**
         * Corner radius (dp) of the Docked terminal's bordered frame. Not part of the Global
         * cascade: Floating derives the frame radius from the capsule, so this only exists where
         * the user can actually see it act — Docked with the border on. Defaults to the flush
         * square frame Docked always drew.
         */
        public static final String KEY_TERMINAL_CORNER_RADIUS = "terminal_corner_radius";
        public static final int DEFAULT_TERMINAL_CORNER_RADIUS = 24;
        public static final int MAX_TERMINAL_CORNER_RADIUS = 40;

        /**
         * Terminal glass pane, available while the terminal border is on: wallpaper blur radius
         * (dp, 0 disables) and film grain (percent) localised to the bordered terminal area.
         * Both default off so the border alone stays the plain outline it always was.
         */
        public static final String KEY_TERMINAL_GLASS_BLUR_RADIUS = "terminal_glass_blur_radius";
        public static final int DEFAULT_TERMINAL_GLASS_BLUR_RADIUS = 8;
        public static final String KEY_TERMINAL_GLASS_GRAIN = "terminal_glass_grain";
        public static final int DEFAULT_TERMINAL_GLASS_GRAIN = 18;

        /**
         * The Terminal's Background (ADR 0031 §4): the panes' Opacity and Blur and the Wallpaper
         * dim of the Terminal's pages (Display and Assistant pages included). Keys of their own,
         * outside the look grid: nothing set on Global or by a preset reaches them, and an unset
         * key reads the Terminal's shipped value below, never Global's.
         */
        public static final String KEY_TERMINAL_BG_OPACITY = "terminal_bg_opacity";
        /**
         * The Terminal's shipped pane Opacity, percent. Provisional (#287): clearly darker than
         * Global's shipped glass (10% on a fresh install), so a fresh terminal reads darker than
         * the bars; the developer picks the real number on pong.
         */
        public static final int DEFAULT_TERMINAL_BG_OPACITY = 40;
        public static final String KEY_TERMINAL_BG_BLUR = "terminal_bg_blur";
        /** The Terminal's shipped pane Blur, dp. */
        public static final int DEFAULT_TERMINAL_BG_BLUR = DEFAULT_TERMINAL_GLASS_BLUR_RADIUS;
        /** The pane Blur's ceiling, dp: what a pane can render. */
        public static final int MAX_TERMINAL_BG_BLUR = 48;
        public static final String KEY_TERMINAL_WALLPAPER_DIM = "terminal_wallpaper_dim";
        /** The Terminal's shipped Wallpaper dim, percent: the wallpaper as it is. */
        public static final int DEFAULT_TERMINAL_WALLPAPER_DIM = 0;
        /** Home's Wallpaper tint: black over the wallpaper behind Home and the AI page, percent. */
        public static final String KEY_HOME_WALLPAPER_DIM = "home_wallpaper_dim";
        /** Home's shipped Wallpaper tint, percent: the wallpaper as it is. */
        public static final int DEFAULT_HOME_WALLPAPER_DIM = 0;

        /**
         * Legacy key for the wallpaper backdrop, counted as the wallpaper's own visibility: 100
         * showed the wallpaper as-is and lower values dimmed it. Read only to migrate; every
         * reader now uses {@link #KEY_WALLPAPER_BACKDROP_DIM}, which counts the way the slider
         * reads — right is more backdrop, not less.
         */
        public static final String KEY_WALLPAPER_BACKDROP_OPACITY = "wallpaper_backdrop_opacity";

        /**
         * Opacity of the black backdrop drawn over the wallpaper, behind every surface (percent):
         * 0 shows the wallpaper as-is, 100 hides it completely, before any surface tint is painted
         * over it. Needed once the terminal tint could be localised to its own glass pane — until
         * then the terminal opacity doubled as the whole-window dim.
         */
        public static final String KEY_WALLPAPER_BACKDROP_DIM = "wallpaper_backdrop_dim";
        public static final int DEFAULT_WALLPAPER_BACKDROP_DIM = 0;

        /**
         * Magnification (percent) of the wallpaper copy the glass surfaces blur while the system
         * draws the wallpaper, so it lands where the ROM composites it. Not a setting: the ROM's
         * measured zoom, resolved by
         * {@link TermuxAppSharedPreferences#defaultWallpaperRenderZoom(String)}. Nothing OS
         * measured 103 for one wallpaper and about 108 for another; 103 is the closer common case.
         */
        public static final int DEFAULT_WALLPAPER_RENDER_ZOOM = 100;
        public static final int DEFAULT_WALLPAPER_RENDER_ZOOM_NOTHING_OS = 103;

        /**
         * Gap between tiled terminal panes in dp — the surface editor's Inner padding. The old
         * fixed 1dp hairline is the default; with the glass panes on, the gap is what makes each
         * pane read as its own floating terminal rather than a cell of one sheet.
         */
        public static final String KEY_TERMINAL_PANE_GAP = "terminal_pane_gap";
        public static final int DEFAULT_TERMINAL_PANE_GAP = 4;
        public static final int MAX_TERMINAL_PANE_GAP = 24;

        /**
         * Pane border colour choices, terminal panes only. A mode id (outline, primary, secondary,
         * tertiary, custom; the glow also takes same_as_border) and, for custom, a stored ARGB.
         */
        public static final String KEY_TERMINAL_PANE_BORDER_COLOUR = "terminal_pane_border_colour";
        public static final String DEFAULT_TERMINAL_PANE_BORDER_COLOUR = "outline";
        public static final String KEY_TERMINAL_PANE_BORDER_CUSTOM = "terminal_pane_border_custom";
        public static final String KEY_TERMINAL_PANE_FOCUS_COLOUR = "terminal_pane_focus_colour";
        public static final String DEFAULT_TERMINAL_PANE_FOCUS_COLOUR = "primary";
        public static final String KEY_TERMINAL_PANE_FOCUS_CUSTOM = "terminal_pane_focus_custom";
        public static final String KEY_TERMINAL_PANE_GLOW = "terminal_pane_glow";
        public static final boolean DEFAULT_TERMINAL_PANE_GLOW = false;
        public static final String KEY_TERMINAL_PANE_GLOW_COLOUR = "terminal_pane_glow_colour";
        public static final String DEFAULT_TERMINAL_PANE_GLOW_COLOUR = "same_as_border";
        public static final String KEY_TERMINAL_PANE_GLOW_CUSTOM = "terminal_pane_glow_custom";

        /**
         * Symmetric left/right inset in dp between a surface and the physical screen edges. The
         * default matches the floating capsule's redline outer margin; the edge-to-edge default
         * shape only honours whatever is configured beyond that baseline.
         */
        public static final int DEFAULT_SURFACE_HORIZONTAL_INSET = 12;
        /** The keyboard sits slightly further in than the other surfaces; tuned on Pong. */
        public static final int DEFAULT_IN_APP_KEYBOARD_HORIZONTAL_INSET = 12;
        public static final int MAX_SURFACE_HORIZONTAL_INSET = 48;
        public static final String KEY_DOCK_HORIZONTAL_INSET = "dock_horizontal_inset";
        public static final String KEY_IN_APP_KEYBOARD_HORIZONTAL_INSET =
            "in_app_keyboard_horizontal_inset";
        public static final String KEY_STATUS_BAR_HORIZONTAL_INSET = "status_bar_horizontal_inset";

        /**
         * Optional trailing system widgets on the status row.
         *
         * <p>CPU and RAM default off. Both read best on a device with the privileged backend
         * connected — without it the CPU figure is a best-effort /proc estimate that several ROMs
         * refuse outright — so they are opt-in, and turning either on walks the user past a Shizuku
         * check first. Existing installs keep whatever they already chose; only a fresh install
         * starts with them off.
         */
        public static final String KEY_STATUS_WIDGET_CPU = "status_widget_cpu";
        public static final boolean DEFAULT_STATUS_WIDGET_CPU = false;

        /** The GPU load in the status bar: off by default, shown only where a phone reports it. */
        public static final String KEY_STATUS_WIDGET_GPU = "status_widget_gpu";
        public static final boolean DEFAULT_STATUS_WIDGET_GPU = false;

        /** The Compact font toggle in the status bar: off by default, shown where a pane has focus. */
        public static final String KEY_STATUS_WIDGET_FONT_TOGGLE = "status_widget_font_toggle";
        public static final boolean DEFAULT_STATUS_WIDGET_FONT_TOGGLE = false;

        /**
         * The order the status bar's row draws its items in: a comma list of item keys.
         * Empty, the default, is the shipped order. Read by nothing since the row went; kept for the
         * migrations and the appearance reset.
         */
        public static final String KEY_STATUS_ROW_ORDER = "status_row_order";
        public static final String DEFAULT_STATUS_ROW_ORDER = "";

        /**
         * How the status bar marks the pages: {@link #PAGE_BAR_LOOK_GLYPHS} (the window chips) or
         * {@link #PAGE_BAR_LOOK_MARKS} (a line of marks, one per page). One global value. Absent
         * reads Glyphs, which is what every existing install keeps; a new install is written Marks
         * by the shipped-defaults step.
         */
        public static final String KEY_PAGE_BAR_LOOK = "page_bar_look";
        public static final String PAGE_BAR_LOOK_GLYPHS = "glyphs";
        public static final String PAGE_BAR_LOOK_MARKS = "marks";
        public static final String DEFAULT_PAGE_BAR_LOOK = PAGE_BAR_LOOK_GLYPHS;

        /**
         * Where the status bar stands: {@link #STATUS_PLACE_STRIP} (its own strip) or
         * {@link #STATUS_PLACE_PANE} (a thin row inside the top pane). One global value; absent
         * reads the strip, which an existing install keeps. A new install, and the appearance
         * reset, write the pane ({@code adoptShippedSurfaceDefaults}).
         */
        public static final String KEY_STATUS_PLACE = "status_place";
        public static final String STATUS_PLACE_STRIP = "strip";
        public static final String STATUS_PLACE_PANE = "pane";
        public static final String DEFAULT_STATUS_PLACE = STATUS_PLACE_STRIP;

        public static final String KEY_STATUS_WIDGET_RAM = "status_widget_ram";
        public static final boolean DEFAULT_STATUS_WIDGET_RAM = false;

        public static final String KEY_STATUS_WIDGET_BATTERY = "status_widget_battery";
        public static final boolean DEFAULT_STATUS_WIDGET_BATTERY = false;

        /**
         * Whether the media row may take the status bar's widget slot while something plays. On by
         * default, as the row always was; off, the slot keeps the clock (and any pinned cards).
         */
        public static final String KEY_STATUS_WIDGET_MEDIA = "status_widget_media";
        public static final boolean DEFAULT_STATUS_WIDGET_MEDIA = true;

        public static final String KEY_STATUS_WIDGET_WEATHER = "status_widget_weather";
        public static final boolean DEFAULT_STATUS_WIDGET_WEATHER = true;

        /** Show weather temperatures in Fahrenheit instead of the default Celsius. */
        public static final String KEY_STATUS_WIDGET_WEATHER_FAHRENHEIT = "status_widget_weather_fahrenheit";
        public static final boolean DEFAULT_STATUS_WIDGET_WEATHER_FAHRENHEIT = false;

        /**
         * Whether the status bar shows a small bell, with the count, while notifications are
         * waiting: the same notifications the dock badges its icons with. Off by default.
         */
        public static final String KEY_STATUS_WIDGET_NOTIFICATIONS = "status_widget_notifications";
        public static final boolean DEFAULT_STATUS_WIDGET_NOTIFICATIONS = false;

        /**
         * Whether the status bar's clock draws its seconds (the bar's own clock, the clock the Wall
         * strip borrows from it, and the editor's preview of them). On by default: the bar has
         * always drawn them.
         */
        public static final String KEY_STATUS_CLOCK_SECONDS = "status_clock_seconds";
        public static final boolean DEFAULT_STATUS_CLOCK_SECONDS = true;

        /** Whether the status bar shows its clock (the Status bar card's Clock toggle). */
        public static final String KEY_STATUS_CLOCK_SHOWN = "status_clock_shown";
        public static final boolean DEFAULT_STATUS_CLOCK_SHOWN = true;

        /**
         * Whose box the status row leaves its camera gap for when it shares the camera's band
         * (#163): {@link #STATUS_BAR_CUTOUT_AUTO} follows Android's display cutout,
         * {@link #STATUS_BAR_CUTOUT_CUSTOM} Android's shape nudged by the values below, {@link #STATUS_BAR_CUTOUT_OFF}
         * leaves none.
         */
        public static final String KEY_STATUS_BAR_CUTOUT_MODE = "status_bar_cutout_mode";
        public static final String STATUS_BAR_CUTOUT_AUTO = "auto";
        public static final String STATUS_BAR_CUTOUT_CUSTOM = "custom";
        public static final String STATUS_BAR_CUTOUT_OFF = "off";
        public static final String DEFAULT_STATUS_BAR_CUTOUT_MODE = STATUS_BAR_CUTOUT_AUTO;

        /**
         * The camera gap's nudges on Android's shape, Custom only: sideways in dp (left negative),
         * down in dp, and size in percent. The margin is the air kept from the camera on each side
         * and below, for Auto and Custom alike.
         */
        public static final String KEY_STATUS_BAR_CUTOUT_OFFSET_X = "status_bar_cutout_offset_x";
        public static final int DEFAULT_STATUS_BAR_CUTOUT_OFFSET_X = 0;
        public static final int MIN_STATUS_BAR_CUTOUT_OFFSET_X = -200;
        public static final int MAX_STATUS_BAR_CUTOUT_OFFSET_X = 200;

        public static final String KEY_STATUS_BAR_CUTOUT_OFFSET_Y = "status_bar_cutout_offset_y";
        public static final int DEFAULT_STATUS_BAR_CUTOUT_OFFSET_Y = 0;
        public static final int MIN_STATUS_BAR_CUTOUT_OFFSET_Y = -24;
        public static final int MAX_STATUS_BAR_CUTOUT_OFFSET_Y = 24;

        public static final String KEY_STATUS_BAR_CUTOUT_SCALE = "status_bar_cutout_scale";
        public static final int DEFAULT_STATUS_BAR_CUTOUT_SCALE = 100;
        public static final int MIN_STATUS_BAR_CUTOUT_SCALE = 50;
        public static final int MAX_STATUS_BAR_CUTOUT_SCALE = 200;

        public static final String KEY_STATUS_BAR_CUTOUT_MARGIN = "status_bar_cutout_margin";
        public static final int DEFAULT_STATUS_BAR_CUTOUT_MARGIN = 4;
        public static final int MIN_STATUS_BAR_CUTOUT_MARGIN = 0;
        public static final int MAX_STATUS_BAR_CUTOUT_MARGIN = 24;

        /**
         * The camera gap's first centre and width (dp from the screen's centre; full width). No
         * longer read: {@link #KEY_STATUS_BAR_CUTOUT_MIGRATED} says they were turned into the
         * nudges above, once.
         */
        public static final String KEY_STATUS_BAR_CUTOUT_CENTER = "status_bar_cutout_center";
        public static final String KEY_STATUS_BAR_CUTOUT_WIDTH = "status_bar_cutout_width";
        public static final String KEY_STATUS_BAR_CUTOUT_MIGRATED = "status_bar_cutout_migrated";

        /**
         * The label of a place picked in Settings ("Salmiya, Hawalli") that the weather is fetched
         * for instead of the device's location. Empty means the device's last known location, which
         * is what needs the location permission; a place picked here never does.
         */
        public static final String KEY_STATUS_WIDGET_WEATHER_LOCATION = "status_widget_weather_location";
        public static final String DEFAULT_STATUS_WIDGET_WEATHER_LOCATION = "";

        /**
         * The picked place's coordinates as "latitude,longitude" (Locale.ROOT decimals), stored with
         * the label so the forecast is fetched without searching for the place again. Kept as one
         * string because a float preference would round the coordinates.
         */
        public static final String KEY_STATUS_WIDGET_WEATHER_LOCATION_COORDS = "status_widget_weather_location_coords";
        public static final String DEFAULT_STATUS_WIDGET_WEATHER_LOCATION_COORDS = "";

        /** Animate the terminal cursor between its old and new cell instead of jumping. */
        public static final String KEY_TERMINAL_CURSOR_TRAIL = "terminal_cursor_trail";
        public static final boolean DEFAULT_TERMINAL_CURSOR_TRAIL = true;

        /** Cursor trail style id (default, motion_blur, railgun, torpedo, pixiedust, comet). */
        public static final String KEY_TERMINAL_CURSOR_TRAIL_STYLE = "terminal_cursor_trail_style";
        public static final String DEFAULT_TERMINAL_CURSOR_TRAIL_STYLE = "default";

        /** Retro terminal effect id (none, crt, crt_green, crt_amber, crt_material, tft, starfield). Global, API 33+. */
        public static final String KEY_TERMINAL_RETRO_EFFECT = "terminal_retro_effect";
        public static final String DEFAULT_TERMINAL_RETRO_EFFECT = "none";

        /** What a CRT effect makes the Dock, the keyboard and the command palette of: graphite, ink or stone. */
        public static final String KEY_TERMINAL_RETRO_CONTROLS = "terminal_retro_controls";
        public static final String DEFAULT_TERMINAL_RETRO_CONTROLS = "graphite";

        /** How much of the terminal effect is drawn, 0 to 100; 50 is the look as designed. */
        public static final String KEY_TERMINAL_RETRO_STRENGTH = "terminal_retro_strength";
        public static final int DEFAULT_VALUE_TERMINAL_RETRO_STRENGTH = 50;

        /** How far a CRT effect bends the terminal's picture, 0 (flat) to 100. */
        public static final String KEY_TERMINAL_RETRO_CURVE = "terminal_retro_curve";
        public static final int DEFAULT_VALUE_TERMINAL_RETRO_CURVE = 35;

        /**
         * Engine for panes opened from now on: standard or ghostty. Standard for every install, new
         * and existing, so nothing is adopted or migrated.
         */
        public static final String KEY_TERMINAL_ENGINE = "terminal_engine";
        public static final String DEFAULT_TERMINAL_ENGINE = "standard";

        /**
         * Whether CRT panes play their short screen events (bell tear, power on, focus wobble,
         * death static). Default true.
         */
        public static final String KEY_TERMINAL_SCREEN_EVENTS = "terminal_screen_events";
        public static final boolean DEFAULT_VALUE_TERMINAL_SCREEN_EVENTS = true;

        /**
         * Whether CRT panes blend neighbouring pixels sideways like a composite video cable, so
         * dithering and pixel art read as shades. Default false.
         */
        public static final String KEY_TERMINAL_RETRO_COMPOSITE = "terminal_retro_composite";
        public static final boolean DEFAULT_VALUE_TERMINAL_RETRO_COMPOSITE = false;

        /**
         * Whether CRT panes play their ambient parts (a gentle flicker, a tear every few
         * minutes) while nothing happens. Costs battery. Default false.
         */
        public static final String KEY_IDLE_ANIMATIONS = "idle_animations";
        public static final boolean DEFAULT_VALUE_IDLE_ANIMATIONS = false;

        /**
         * How often an idle CRT pane plays its ambient tear under Idle animations: "rare" (every
         * 2 to 5 minutes), "sometimes" (30 to 90 seconds) or "often" (10 to 30 seconds).
         */
        public static final String KEY_IDLE_TEAR_RATE = "idle_tear_rate";
        public static final String DEFAULT_VALUE_IDLE_TEAR_RATE = "rare";

        /** Whether an OSC 52 query ("ESC ] 52 ; c ; ? BEL") may read the Android clipboard. */
        public static final String KEY_TERMINAL_OSC52_CLIPBOARD_READ_ENABLED = "terminal_osc52_clipboard_read_enabled";
        public static final boolean DEFAULT_TERMINAL_OSC52_CLIPBOARD_READ_ENABLED = true;

        /** The names of the programs the user chose to always let read the clipboard (a string set). */
        public static final String KEY_TERMINAL_CLIPBOARD_READ_ALWAYS = "terminal_clipboard_read_always";

        /**
         * Whether copy drops a line's trailing spaces and tabs and trailing blank lines, and a
         * single-line paste drops its trailing whitespace and newline.
         */
        public static final String KEY_TERMINAL_CLIPBOARD_CLEANUP = "terminal_clipboard_cleanup";
        public static final boolean DEFAULT_TERMINAL_CLIPBOARD_CLEANUP = true;

        /**
         * Defines the key for showing focused app names while scrubbing the dock.
         */
        public static final String KEY_APP_LAUNCHER_DISPLAY_APP_NAMES = "app_launcher_display_app_names";

        public static final boolean DEFAULT_APP_LAUNCHER_DISPLAY_APP_NAMES = true;

        /**
         * Defines the key for app launcher black and white icons.
         */
        public static final String KEY_APP_LAUNCHER_BW_ICONS = "app_launcher_bw_icons";

        public static final boolean DEFAULT_APP_LAUNCHER_BW_ICONS = false;

        /**
         * Defines the selected launcher icon-pack package.
         */
        public static final String KEY_APP_LAUNCHER_ICON_PACK_PACKAGE = "app_launcher_icon_pack_package";

        public static final String DEFAULT_APP_LAUNCHER_ICON_PACK_PACKAGE = "";

        /**
         * Defines the selected launcher icon-pack package for pinned apps only.
         */
        public static final String KEY_APP_LAUNCHER_PINNED_ICON_PACK_PACKAGE = "app_launcher_pinned_icon_pack_package";

        public static final String DEFAULT_APP_LAUNCHER_PINNED_ICON_PACK_PACKAGE = "";

        /**
         * Defines where the Appearance editor's "Pinned app icons only" switch was left; read only
         * when no icon pack is stored in either key.
         */
        public static final String KEY_APP_LAUNCHER_ICON_PACK_PINNED_ONLY = "app_launcher_icon_pack_pinned_only";

        public static final boolean DEFAULT_APP_LAUNCHER_ICON_PACK_PINNED_ONLY = true;

        /**
         * Defines the key for typed pinned apps/folders launcher configuration.
         */
        public static final String KEY_APP_LAUNCHER_PINNED_ITEMS_V2 = "app_launcher_pinned_items_v2";

        public static final String DEFAULT_APP_LAUNCHER_PINNED_ITEMS_V2 = "";

        /**
         * Defines the key for typed pinned items config schema version.
         */
        public static final String KEY_APP_LAUNCHER_PINNED_ITEMS_SCHEMA_VERSION = "app_launcher_pinned_items_schema_version";

        public static final int DEFAULT_APP_LAUNCHER_PINNED_ITEMS_SCHEMA_VERSION = 0;

        /**
         * Defines the key for enabling A-Z scrub row for launcher.
         */
        public static final String KEY_APP_LAUNCHER_AZ_ROW_ENABLED = "app_launcher_az_row_enabled";

        public static final boolean DEFAULT_APP_LAUNCHER_AZ_ROW_ENABLED = true;

        /** Master switch for every haptic the app raises; the per-feature haptics are ANDed with it. */
        public static final String KEY_APP_HAPTICS_ENABLED = "app_haptics_enabled";

        public static final boolean DEFAULT_APP_HAPTICS_ENABLED = true;

        /** Defines whether A-Z and app-row focus changes emit subtle haptic ticks. */
        public static final String KEY_APP_LAUNCHER_ROW_HAPTICS = "app_launcher_row_haptics";

        public static final boolean DEFAULT_APP_LAUNCHER_ROW_HAPTICS = true;

        /**
         * Defines the key for enabling double-tap on A-Z row to lock screen.
         */
        public static final String KEY_APP_LAUNCHER_AZ_DOUBLE_TAP_LOCK = "app_launcher_az_double_tap_lock";

        public static final boolean DEFAULT_APP_LAUNCHER_AZ_DOUBLE_TAP_LOCK = false;

        /**
         * Defines the selected backend for double-tap on A-Z row to lock screen.
         */
        public static final String KEY_APP_LAUNCHER_AZ_LOCK_METHOD = "app_launcher_az_lock_method";

        public static final String APP_LAUNCHER_AZ_LOCK_METHOD_OFF = "off";

        public static final String APP_LAUNCHER_AZ_LOCK_METHOD_SHIZUKU = "shizuku";

        public static final String APP_LAUNCHER_AZ_LOCK_METHOD_ROOT = "root";

        public static final String APP_LAUNCHER_AZ_LOCK_METHOD_ACCESSIBILITY = "accessibility";

        public static final String DEFAULT_APP_LAUNCHER_AZ_LOCK_METHOD = APP_LAUNCHER_AZ_LOCK_METHOD_OFF;

        /**
         * Defines the key for enabling launcher app open/close animations.
         */
        public static final String KEY_APP_LAUNCHER_ANIMATIONS_ENABLED = "app_launcher_animations_enabled";

        public static final boolean DEFAULT_APP_LAUNCHER_ANIMATIONS_ENABLED = true;

        /**
         * Defines the key for launcher animation safe mode auto-fallback.
         */
        public static final String KEY_APP_LAUNCHER_ANIMATION_SAFE_MODE = "app_launcher_animation_safe_mode";

        public static final boolean DEFAULT_APP_LAUNCHER_ANIMATION_SAFE_MODE = false;

        /**
         * Defines the key for whether the soft keyboard will be enabled, for cases where users want
         * to use a hardware keyboard instead.
         */
        public static final String KEY_SOFT_KEYBOARD_ENABLED = "soft_keyboard_enabled";

        public static final boolean DEFAULT_VALUE_KEY_SOFT_KEYBOARD_ENABLED = true;

        /**
         * Defines the key for whether the in-app keyboard will be enabled.
         *
         * <p>Defaults to enabled: with the system IME as the fresh-install default, first launch
         * raced the IME's inset animation against the launcher's own keyboard chrome — an extra
         * band of padding and a flickering terminal until the two settled. The embedded keyboard
         * suppresses the system IME outright, so a fresh install never enters that race.
         */
        public static final String KEY_IN_APP_KEYBOARD_ENABLED = "in_app_keyboard_enabled";

        public static final boolean DEFAULT_IN_APP_KEYBOARD_ENABLED = true;

        /**
         * Whether the user has switched the keyboard off. Off, a tap on the terminal or a text
         * field taking focus no longer raises either keyboard; only the keyboard key, or the
         * palette's on/off action, brings it back. Unlike the input method choice this is a
         * temporary stance, so it keeps whichever keyboard the user picked in Settings.
         */
        public static final String KEY_KEYBOARD_TURNED_OFF = "keyboard_turned_off";

        public static final boolean DEFAULT_KEYBOARD_TURNED_OFF = false;

        /**
         * Defines the key for the in-app keyboard color theme.
         */
        public static final String KEY_IN_APP_KEYBOARD_THEME = "in_app_keyboard_theme";

        public static final String DEFAULT_IN_APP_KEYBOARD_THEME = "system";

        /** JSON containing user-edited swatches and per-key keyboard color assignments. */
        public static final String KEY_IN_APP_KEYBOARD_COLOR_SCHEME =
            "in_app_keyboard_color_scheme";

        public static final String DEFAULT_IN_APP_KEYBOARD_COLOR_SCHEME = "";

        /** Defines the key for whether keypresses trigger haptic feedback. */
        public static final String KEY_IN_APP_KEYBOARD_HAPTICS_ENABLED =
            "in_app_keyboard_haptics_enabled";

        public static final boolean DEFAULT_IN_APP_KEYBOARD_HAPTICS_ENABLED = true;

        /** Defines the key for whether keypresses play the system keypress sound. */
        public static final String KEY_IN_APP_KEYBOARD_KEY_SOUND_ENABLED =
            "in_app_keyboard_key_sound_enabled";

        public static final boolean DEFAULT_IN_APP_KEYBOARD_KEY_SOUND_ENABLED = false;

        /**
         * Defines the key for whether a pressed key is shown floating above the finger, with the
         * key's other characters around it.
         */
        public static final String KEY_IN_APP_KEYBOARD_KEY_POPUP =
            "in_app_keyboard_key_popup";

        public static final boolean DEFAULT_IN_APP_KEYBOARD_KEY_POPUP = true;

        /**
         * Defines the key for whether the built-in keyboard learns where the user's taps land
         * and nudges presses near a key boundary onto the key they usually mean. Off by
         * default: it is the home screen's keyboard, and the model is learned from the user's
         * own typing, so it has to be asked for.
         */
        public static final String KEY_IN_APP_KEYBOARD_TAP_CORRECTION =
            "in_app_keyboard_tap_correction";

        public static final boolean DEFAULT_IN_APP_KEYBOARD_TAP_CORRECTION = false;

        /**
         * Which engine the in-app keyboard's voice key uses: {@code system} (the Android
         * recognizer, an activity) or {@code on_device} (the installed Whisper speech model in the
         * TAI runtime). The system engine stays the default: it needs no model download.
         */
        public static final String KEY_IN_APP_KEYBOARD_VOICE_ENGINE = "keyboard_voice_engine";

        public static final String IN_APP_KEYBOARD_VOICE_ENGINE_SYSTEM = "system";

        public static final String IN_APP_KEYBOARD_VOICE_ENGINE_ON_DEVICE = "on_device";

        public static final String DEFAULT_IN_APP_KEYBOARD_VOICE_ENGINE = IN_APP_KEYBOARD_VOICE_ENGINE_SYSTEM;

        /**
         * The language a multilingual speech model is forced to, as an ISO 639-1 code, or
         * {@code auto} for the keyboard layout's language, then the system locale.
         */
        public static final String KEY_IN_APP_KEYBOARD_VOICE_LANGUAGE = "keyboard_voice_language";

        public static final String DEFAULT_IN_APP_KEYBOARD_VOICE_LANGUAGE = "auto";

        /** The pause, in milliseconds, that closes a spoken phrase and sends it for transcription. */
        public static final String KEY_IN_APP_KEYBOARD_VOICE_PAUSE_MS = "keyboard_voice_pause_ms";

        public static final int DEFAULT_IN_APP_KEYBOARD_VOICE_PAUSE_MS = 600;

        public static final int[] IN_APP_KEYBOARD_VOICE_PAUSE_MS_CHOICES = {400, 600, 800, 1200};

        /**
         * How long without speech ends a voice-input session: 5 s, 10 s (default), 30 s, or 0 for
         * "Until tap" (no timeout; only a tap, hiding the keyboard, or a failure ends it).
         */
        public static final String KEY_IN_APP_KEYBOARD_VOICE_SILENCE_TIMEOUT_MS =
            "keyboard_voice_silence_timeout_ms";

        public static final int DEFAULT_IN_APP_KEYBOARD_VOICE_SILENCE_TIMEOUT_MS = 5_000;

        /** 0 is "Until tap": no timeout. */
        public static final int[] IN_APP_KEYBOARD_VOICE_SILENCE_TIMEOUT_MS_CHOICES =
            {5_000, 10_000, 30_000, 0};

        /**
         * Whether on-device voice input plays a short blip when the microphone opens and another
         * when the session ends (haptics follow {@link #KEY_IN_APP_KEYBOARD_HAPTICS_ENABLED}).
         */
        public static final String KEY_IN_APP_KEYBOARD_VOICE_SOUNDS = "keyboard_voice_sounds";

        public static final boolean DEFAULT_IN_APP_KEYBOARD_VOICE_SOUNDS = true;

        /**
         * Whether a dictation session's text (never a short command) is cleaned up by the local
         * Gemma chat model for punctuation, casing and mis-hearings in one pass once the session
         * ends; the phrases are typed as heard first and the line is swapped when it is untouched.
         * Off by default: it costs a model load and a few seconds at the end.
         */
        public static final String KEY_IN_APP_KEYBOARD_VOICE_POLISH = "keyboard_voice_polish";

        public static final boolean DEFAULT_IN_APP_KEYBOARD_VOICE_POLISH = true;

        /**
         * The installed chat model "Polish dictation" is pinned to, or an empty string for
         * Automatic (Gemma 4 E4B when the phone meets its RAM recommendation, or E2B is not there
         * to fall back on, else E2B).
         */
        public static final String KEY_IN_APP_KEYBOARD_VOICE_POLISH_MODEL = "keyboard_voice_polish_model";

        public static final String DEFAULT_IN_APP_KEYBOARD_VOICE_POLISH_MODEL = "";

        /**
         * How far the dictation cleanup goes: {@code light} (punctuation, capitals, fillers and
         * self-corrections only) or {@code polished} (also grammar and awkward phrasing, in the
         * speaker's words; the default).
         */
        public static final String KEY_IN_APP_KEYBOARD_VOICE_POLISH_LEVEL = "keyboard_voice_polish_level";

        public static final String IN_APP_KEYBOARD_VOICE_POLISH_LEVEL_LIGHT = "light";

        public static final String IN_APP_KEYBOARD_VOICE_POLISH_LEVEL_POLISHED = "polished";

        public static final String DEFAULT_IN_APP_KEYBOARD_VOICE_POLISH_LEVEL = IN_APP_KEYBOARD_VOICE_POLISH_LEVEL_POLISHED;

        /**
         * How readily quiet speech opens a phrase in on-device dictation: {@code normal} (the
         * default, which keeps background talk out) or {@code high} (for speaking softly; it may
         * hear a TV or a conversation close by). See {@code VoiceMicSensitivity}.
         */
        public static final String KEY_IN_APP_KEYBOARD_VOICE_MIC_SENSITIVITY = "keyboard_voice_mic_sensitivity";

        public static final String IN_APP_KEYBOARD_VOICE_MIC_SENSITIVITY_NORMAL = "normal";

        public static final String IN_APP_KEYBOARD_VOICE_MIC_SENSITIVITY_HIGH = "high";

        public static final String DEFAULT_IN_APP_KEYBOARD_VOICE_MIC_SENSITIVITY = IN_APP_KEYBOARD_VOICE_MIC_SENSITIVITY_NORMAL;

        /**
         * Defines the key for the absolute path of a user-imported label font file,
         * or an empty string for the system default typeface.
         */
        public static final String KEY_IN_APP_KEYBOARD_FONT_PATH = "in_app_keyboard_font_path";

        public static final String DEFAULT_IN_APP_KEYBOARD_FONT_PATH = "";

        /**
         * Defines the key for the comma-joined list of extra key names merged into the in-app
         * keyboard layout. An empty string means "none enabled"; the
         * {@link #DEFAULT_IN_APP_KEYBOARD_EXTRA_KEYS} sentinel means the user never chose a
         * selection and the built-in defaults apply.
         */
        public static final String KEY_IN_APP_KEYBOARD_EXTRA_KEYS = "in_app_keyboard_extra_keys";

        public static final String DEFAULT_IN_APP_KEYBOARD_EXTRA_KEYS = "__default__";

        /**
         * Defines the key for the user's own edits to the in-app keyboard's keys (a key's tap and
         * swipes, set from edit mode's key card), one {@code <key> <slot> <value>} line each.
         * Empty: every key as its layout ships it.
         */
        public static final String KEY_IN_APP_KEYBOARD_KEY_EDITS = "in_app_keyboard_key_edits";

        /**
         * Defines the key for the comma-joined ids of the text layouts the in-app keyboard
         * hot-swaps between, in cycle order. {@code main} is the launcher's own layout — the
         * user's {@code ~/.termux/keyboard/layout.xml} when it exists, the bundled QWERTY
         * otherwise — and every other id names a bundled layout resource.
         */
        /**
         * Defines the key for the id of the search engine the launcher hands web queries to.
         * {@code custom} reads its URL template from {@link #KEY_WEB_SEARCH_CUSTOM_URL}.
         */
        public static final String KEY_WEB_SEARCH_ENGINE = "web_search_engine";

        public static final String DEFAULT_WEB_SEARCH_ENGINE = "duckduckgo";

        /** A user-supplied search URL with one {@code %s} where the encoded query goes. */
        public static final String KEY_WEB_SEARCH_CUSTOM_URL = "web_search_custom_url";

        public static final String DEFAULT_WEB_SEARCH_CUSTOM_URL = "";

        public static final String KEY_IN_APP_KEYBOARD_LAYOUTS = "in_app_keyboard_layouts";

        public static final String DEFAULT_IN_APP_KEYBOARD_LAYOUTS = "main";

        /**
         * Defines the key for the layout the hot-swap ring is currently on, so a swap survives
         * a process restart the way the rest of the keyboard's state does.
         */
        public static final String KEY_IN_APP_KEYBOARD_ACTIVE_LAYOUT =
            "in_app_keyboard_active_layout";

        public static final String DEFAULT_IN_APP_KEYBOARD_ACTIVE_LAYOUT = "main";

        /** Defines the persisted height scale for the in-app keyboard. */
        public static final String KEY_IN_APP_KEYBOARD_HEIGHT_SCALE = "in_app_keyboard_height_scale";

        /**
         * Defines the persisted height scale for the in-app keyboard while the device is in
         * landscape, so adjusting one orientation never changes the other.
         */
        public static final String KEY_IN_APP_KEYBOARD_HEIGHT_SCALE_LANDSCAPE = "in_app_keyboard_height_scale_landscape";

        // Default-dock baseline tuned on Pong (1080x2412). Height is drag-based, so retain the
        // exact confirmed value; spacing and radius below are discrete slider steps.
        public static final float DEFAULT_IN_APP_KEYBOARD_HEIGHT_SCALE = 1.0423018f;

        /** Default keyboard height for the Rounded dock, tuned on Pong. */
        public static final float DEFAULT_ROUNDED_IN_APP_KEYBOARD_HEIGHT_SCALE = 1.0830541f;

        public static final float MIN_IN_APP_KEYBOARD_HEIGHT_SCALE = 0.5f;

        public static final float MAX_IN_APP_KEYBOARD_HEIGHT_SCALE = 1.6f;

        /** Defines the persisted multiplier for both in-app keyboard key-margin ratios. */
        public static final String KEY_IN_APP_KEYBOARD_KEY_MARGIN_SCALE =
            "in_app_keyboard_key_margin_scale";

        public static final float DEFAULT_IN_APP_KEYBOARD_KEY_MARGIN_SCALE = 2.96f;

        /** Default key spacing for the Rounded dock, tuned on Pong. */
        public static final float DEFAULT_ROUNDED_IN_APP_KEYBOARD_KEY_MARGIN_SCALE = 2.96f;

        public static final float MIN_IN_APP_KEYBOARD_KEY_MARGIN_SCALE = 0.0f;

        // The default margin ratios are ~2-3px on a 1080p-wide keyboard, so a small multiplier
        // ceiling is visually imperceptible; 8x tops out around a clearly visible 18-24px gap.
        public static final float MAX_IN_APP_KEYBOARD_KEY_MARGIN_SCALE = 8.0f;

        /** Defines the persisted key corner radius in dp, or -1 for the palette default. */
        public static final String KEY_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP =
            "in_app_keyboard_key_corner_radius_dp";

        public static final float DEFAULT_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP = 10.8f;

        /** Default key radius for the Rounded dock, tuned on Pong. */
        public static final float DEFAULT_ROUNDED_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP = 12.5f;

        public static final float MIN_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP = 0.0f;

        public static final float MAX_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP = 24.0f;

        /**
         * The keys' own corner radius in dp, set on the edit-mode Keyboard card: {@link
         * #IN_APP_KEYBOARD_KEY_CORNERS_FOLLOW_GLOBAL} while the keys follow Global's Corners, else
         * their own value. Absent reads as following. (The older {@link
         * #KEY_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP} is v1's and is not read for the keys.)
         */
        public static final String KEY_IN_APP_KEYBOARD_OWN_KEY_CORNERS = "in_app_keyboard_own_key_corners";
        public static final int IN_APP_KEYBOARD_KEY_CORNERS_FOLLOW_GLOBAL = -1;
        public static final int MAX_IN_APP_KEYBOARD_OWN_KEY_CORNERS =
            Math.round(MAX_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP);

        /**
         * Defines how wide a floating keyboard is, as a fraction of the width it could take.
         * Landscape and portrait keep their own value: the fraction that leaves a landscape
         * keyboard comfortably thumb-sized leaves a portrait one too narrow to type on, so each
         * orientation has both its own key and its own default rather than falling back to the
         * other's.
         */
        public static final String KEY_IN_APP_KEYBOARD_FLOATING_WIDTH_SCALE =
            "in_app_keyboard_floating_width_scale";

        public static final String KEY_IN_APP_KEYBOARD_FLOATING_WIDTH_SCALE_LANDSCAPE =
            "in_app_keyboard_floating_width_scale_landscape";

        public static final float DEFAULT_IN_APP_KEYBOARD_FLOATING_WIDTH_SCALE = 0.90f;

        public static final float DEFAULT_IN_APP_KEYBOARD_FLOATING_WIDTH_SCALE_LANDSCAPE = 0.60f;

        // Narrower than a third of the screen stops being a keyboard, and a full-width float is a
        // docked keyboard that has left the edge — both ends are reachable on purpose.
        public static final float MIN_IN_APP_KEYBOARD_FLOATING_WIDTH_SCALE = 0.35f;

        public static final float MAX_IN_APP_KEYBOARD_FLOATING_WIDTH_SCALE = 1.0f;

        /**
         * Defines how tall a floating keyboard's rows are, as a multiplier on the height the
         * keyboard would have docked. Per orientation for the same reason as the width: a float
         * sized for a landscape thumb-reach is not the one a portrait float wants. Multiplies the
         * height scale rather than replacing it, so the height the user set for the docked
         * keyboard is still the starting point a float is grown or shrunk from.
         */
        public static final String KEY_IN_APP_KEYBOARD_FLOATING_HEIGHT_SCALE =
            "in_app_keyboard_floating_height_scale";

        public static final String KEY_IN_APP_KEYBOARD_FLOATING_HEIGHT_SCALE_LANDSCAPE =
            "in_app_keyboard_floating_height_scale_landscape";

        public static final float DEFAULT_IN_APP_KEYBOARD_FLOATING_HEIGHT_SCALE = 1.0f;

        public static final float DEFAULT_IN_APP_KEYBOARD_FLOATING_HEIGHT_SCALE_LANDSCAPE = 1.0f;

        // A float is the keyboard the user has already sized, nudged: far enough either way to
        // matter, not far enough to make the keys untappable or to fill the screen.
        public static final float MIN_IN_APP_KEYBOARD_FLOATING_HEIGHT_SCALE = 0.6f;

        public static final float MAX_IN_APP_KEYBOARD_FLOATING_HEIGHT_SCALE = 1.6f;

        /**
         * Defines the gap a split keyboard parts its rows by, as a fraction of the keyboard's
         * width. Per orientation for the same reason as the floating width: a landscape keyboard
         * is wide enough to give a quarter of itself away, a portrait one is not.
         */
        public static final String KEY_IN_APP_KEYBOARD_SPLIT_GAP_FRACTION =
            "in_app_keyboard_split_gap_fraction";

        public static final String KEY_IN_APP_KEYBOARD_SPLIT_GAP_FRACTION_LANDSCAPE =
            "in_app_keyboard_split_gap_fraction_landscape";

        public static final float DEFAULT_IN_APP_KEYBOARD_SPLIT_GAP_FRACTION = 0.12f;

        public static final float DEFAULT_IN_APP_KEYBOARD_SPLIT_GAP_FRACTION_LANDSCAPE = 0.25f;

        /** No gap is a docked keyboard; half the width would leave nothing to type on. */
        public static final float MIN_IN_APP_KEYBOARD_SPLIT_GAP_FRACTION = 0.0f;

        public static final float MAX_IN_APP_KEYBOARD_SPLIT_GAP_FRACTION = 0.45f;

        /**
         * Defines the extra air in dp under the last key row, inside the keyboard's own surface.
         * The slab keeps its bounds, so the material still runs to the screen edge; only the keys
         * move up — which is what clears a gesture bar without leaving a bare strip under the
         * glass. Lives in Settings rather than the surface editor: it is a fit against one
         * device's chin, not part of a look.
         */
        public static final String KEY_IN_APP_KEYBOARD_BOTTOM_PADDING =
            "in_app_keyboard_bottom_padding";

        public static final int DEFAULT_IN_APP_KEYBOARD_BOTTOM_PADDING = 0;

        public static final int MIN_IN_APP_KEYBOARD_BOTTOM_PADDING = 0;

        public static final int MAX_IN_APP_KEYBOARD_BOTTOM_PADDING = 48;

        /**
         * Defines the absolute key cap opacity in percent (0 = invisible caps, 100 = fully
         * opaque), or -1 to keep the keyboard theme's own key translucency. Unlike the theme
         * value, this is independent of the surface/glass opacity stack.
         */
        public static final String KEY_IN_APP_KEYBOARD_KEY_OPACITY =
            "in_app_keyboard_key_opacity";

        public static final int DEFAULT_IN_APP_KEYBOARD_KEY_OPACITY = -1;

        public static final int MIN_IN_APP_KEYBOARD_KEY_OPACITY = 0;

        public static final int MAX_IN_APP_KEYBOARD_KEY_OPACITY = 100;

        /**
         * Defines whether the Appearance editor moves the keyboard's key opacity and its
         * background opacity together: a move of either slider moves the other by the same
         * amount. Unlinking leaves both values where they are.
         */
        public static final String KEY_IN_APP_KEYBOARD_OPACITY_LINKED =
            "in_app_keyboard_opacity_linked";

        public static final boolean DEFAULT_IN_APP_KEYBOARD_OPACITY_LINKED = false;

        /**
         * Defines the opacity in percent of the keyboard's own background surface — the glass
         * tint, or the color-scheme background override when one is set. Independent of the key
         * caps ({@link #KEY_IN_APP_KEYBOARD_KEY_OPACITY}); 100 keeps the surface as the theme
         * renders it.
         */
        public static final String KEY_IN_APP_KEYBOARD_BACKGROUND_OPACITY =
            "in_app_keyboard_background_opacity";

        public static final int DEFAULT_IN_APP_KEYBOARD_BACKGROUND_OPACITY = 34;

        public static final int MIN_IN_APP_KEYBOARD_BACKGROUND_OPACITY = 0;

        public static final int MAX_IN_APP_KEYBOARD_BACKGROUND_OPACITY = 100;

        /**
         * The keyboard's own blur radius (dp), read only while the KEYBOARD slot's blur is detached
         * from Global. Legacy installs stored {@code -1} here for "same as the dock".
         */
        public static final String KEY_IN_APP_KEYBOARD_BLUR_RADIUS = "in_app_keyboard_blur_radius";

        public static final int DEFAULT_IN_APP_KEYBOARD_BLUR_RADIUS = -1;

        public static final int MIN_IN_APP_KEYBOARD_BLUR_RADIUS = 0;

        public static final int MAX_IN_APP_KEYBOARD_BLUR_RADIUS = 48;

        /**
         * The keyboard's own film-grain strength (percent), read only while the KEYBOARD slot's
         * grain is detached from Global. Legacy installs stored {@code -1} here for "same as the dock".
         */
        public static final String KEY_IN_APP_KEYBOARD_GRAIN = "in_app_keyboard_grain";

        public static final int DEFAULT_IN_APP_KEYBOARD_GRAIN = -1;

        public static final int MIN_IN_APP_KEYBOARD_GRAIN = 0;

        public static final int MAX_IN_APP_KEYBOARD_GRAIN = 100;

        /**
         * Opacity in percent of the keyboard's whole backdrop stack — the blurred wallpaper crop
         * and the tint above it together — as opposed to {@link #KEY_IN_APP_KEYBOARD_BACKGROUND_OPACITY},
         * which is only the tint's own colour intensity. {@code -1} renders the stack fully opaque,
         * exactly as every keyboard has until now; a lower value lets the plain wallpaper show
         * through the whole slab.
         */
        public static final String KEY_IN_APP_KEYBOARD_BACKDROP_OPACITY =
            "in_app_keyboard_backdrop_opacity";

        public static final int DEFAULT_IN_APP_KEYBOARD_BACKDROP_OPACITY = -1;

        public static final int MIN_IN_APP_KEYBOARD_BACKDROP_OPACITY = 0;

        public static final int MAX_IN_APP_KEYBOARD_BACKDROP_OPACITY = 100;

        /**
         * Defines the key for whether the soft keyboard will be enabled only if no hardware keyboard
         * attached, for cases where users want to use a hardware keyboard instead.
         */
        public static final String KEY_SOFT_KEYBOARD_ENABLED_ONLY_IF_NO_HARDWARE = "soft_keyboard_enabled_only_if_no_hardware";

        public static final boolean DEFAULT_VALUE_KEY_SOFT_KEYBOARD_ENABLED_ONLY_IF_NO_HARDWARE = false;

        /**
         * Defines the key for whether a hardware keyboard Ctrl+Space is passed to Android instead
         * of being sent to the terminal, so the system can switch the hardware keyboard language.
         */
        public static final String KEY_PASS_CTRL_SPACE_TO_ANDROID = "pass_ctrl_space_to_android";

        public static final boolean DEFAULT_VALUE_KEY_PASS_CTRL_SPACE_TO_ANDROID = false;

        /**
         * Defines the key for whether termux will remove itself from the recent apps screen when
         * it closes itself.
         */
        public static final String KEY_ACTIVITY_FINISH_REMOVE_TASK = "activity_finish_remove_task";

        public static final boolean DEFAULT_VALUE_KEY_ACTIVITY_FINISH_REMOVE_TASK = true;

        /**
         * Defines the key for whether the launcher stays visible in the recents screen while it is
         * not the default home app. Distinct from {@link #KEY_ACTIVITY_FINISH_REMOVE_TASK}: that
         * one governs task removal on finish, this one governs recents visibility while running.
         */
        public static final String KEY_SHOW_IN_RECENTS_WHEN_NOT_DEFAULT = "show_in_recents_when_not_default";

        public static final boolean DEFAULT_VALUE_KEY_SHOW_IN_RECENTS_WHEN_NOT_DEFAULT = true;

        /**
         * Defines the key for whether to always keep screen on.
         */
        public static final String KEY_KEEP_SCREEN_ON = "screen_always_on";

        public static final boolean DEFAULT_VALUE_KEEP_SCREEN_ON = false;

        /**
         * Defines the key for "compatibility mode": when enabled, all custom window/pane
         * splitting behaviour and tmux-style keybinds are disabled and native Termux
         * single-pane behaviour is used.
         */
        public static final String KEY_COMPATIBILITY_MODE = "compatibility_mode";

        public static final boolean DEFAULT_VALUE_COMPATIBILITY_MODE = false;

        /**
         * Trades the launcher's idle animation for battery: the clock swaps its digits instead of
         * folding them and the busy-window rim stops breathing, so nothing repaints the window while
         * you are only looking at it. Sampling also backs off. Off by default.
         */
        public static final String KEY_LAZY_MODE = "lazy_mode";
        public static final boolean DEFAULT_VALUE_LAZY_MODE = false;

        /**
         * The pre-releases' switch for Trmx's tiling desktop, from before Trmx became the only
         * desktop. Nothing follows it now; the upgrade from v1 reads it once, to tell an install
         * that already ran Trmx ({@code TrmxUpgradePlan}).
         */
        public static final String KEY_TRMX_DESKTOP = "terl_desktop";

        /**
         * Under the Trmx desktop, whether the extra-keys row shows above the keyboard. Off by
         * default: the launcher keyboard has Ctrl, Alt, Esc, Tab and arrows (#424). v1's own
         * extra-keys placement is untouched by it.
         */
        public static final String KEY_TRMX_EXTRA_KEYS = "terl_extra_keys";
        public static final boolean DEFAULT_VALUE_TRMX_EXTRA_KEYS = false;

        /**
         * Under the Trmx desktop, the control bar's Drawer item in Home's row (#436); off by
         * default (the new default Docks, 2026-12-10: swipe up opens all apps). The item opens
         * the drawer sheet.
         */
        public static final String KEY_TRMX_DRAWER_TOOL = "terl_drawer_tool";
        public static final boolean DEFAULT_VALUE_TRMX_DRAWER_TOOL = false;

        /**
         * The default Docks this install adopted once ({@link #KEY_TRMX_DOCK_SETS_SHIPPED} at the time): every
         * saved Dock was replaced by its set, status moved to the top, the Drawer item went. A Dock
         * never edited goes on coming from the sets named here.
         */
        public static final String KEY_TRMX_DOCK_SETS = "terl_dock_sets";

        /**
         * The default Docks that go with the look this install started on, written with that look.
         * Absent on an install whose look is older: it adopts the first ones.
         */
        public static final String KEY_TRMX_DOCK_SETS_SHIPPED = "terl_dock_sets_shipped";

        /**
         * Set once Home's Dock layout has read the stored {@code home.az_edge} into the A-Z strip's
         * row (spec az-engine-2026-12-10); the setting is not read for the layout after that.
         */
        public static final String KEY_TRMX_DOCK_AZ_MIGRATED = "terl_dock_az_migrated";

        /**
         * Under the Trmx desktop, the AI page: the Assistant as a page to the left of Home 1 (ADR
         * 0043). Off by default, and nothing offers it by itself: the user turns it on.
         */
        public static final String KEY_TRMX_AI_PAGE = "terl_ai_page";
        public static final boolean DEFAULT_VALUE_TRMX_AI_PAGE = false;

        /**
         * Whether the one-time tip inviting the user to turn the AI page on was shown. The tip is
         * gone (2026-12-13); the key is still carried by an upgrade, so older installs keep it.
         */
        public static final String KEY_TRMX_AI_PAGE_NUDGED = "terl_ai_page_nudged";

        /**
         * Under the Trmx desktop, the side the control bar's rail stands down in landscape (#427):
         * {@code right} (the default) or {@code left}.
         */
        public static final String KEY_TRMX_BAR_RAIL_SIDE = "terl_bar_rail_side";

        /** How big the side Dock stands in landscape, in percent of its own size: everything on it, and its width. */
        public static final String KEY_TRMX_BAR_RAIL_SIZE = "terl_bar_rail_size";
        public static final int MIN_TRMX_BAR_RAIL_SIZE = 60;
        public static final int MAX_TRMX_BAR_RAIL_SIZE = 150;
        public static final int STEP_TRMX_BAR_RAIL_SIZE = 5;
        public static final int DEFAULT_VALUE_TRMX_BAR_RAIL_SIZE = 100;

        /**
         * The edge Home's A–Z letters once stood along ({@code home.az_edge}, retired: the A-Z item
         * of Home's Dock layout says where the letters stand). Read once by {@code AzEdgeMigration}
         * so an existing install keeps what it saw; after that nothing reads or writes it.
         */
        public static final String KEY_TRMX_HOME_AZ_EDGE = "terl_home_az_edge";
        public static final String DEFAULT_VALUE_TRMX_HOME_AZ_EDGE = "off";

        public static final String TRMX_BAR_RAIL_SIDE_RIGHT = "right";
        public static final String TRMX_BAR_RAIL_SIDE_LEFT = "left";
        public static final String DEFAULT_VALUE_TRMX_BAR_RAIL_SIDE = TRMX_BAR_RAIL_SIDE_RIGHT;

        /**
         * Under the Trmx desktop, whether the control bar's reading slot stands (#428); on by
         * default. Off takes the slot out of every shape of the bar and stops the sampling it
         * asked for.
         */
        public static final String KEY_TRMX_BAR_READING = "terl_bar_reading";
        public static final boolean DEFAULT_VALUE_TRMX_BAR_READING = true;

        /**
         * How the dock's indicators read (#493): "glyphs", the filled glyphs alone (the default,
         * today's look), or "values", each glyph with its percentage beside it where the dock has
         * the room; where it has not, the glyphs stand alone.
         */
        public static final String KEY_TRMX_BAR_READING_DETAIL = "terl_bar_reading_detail";
        public static final String TRMX_BAR_READING_DETAIL_GLYPHS = "glyphs";
        public static final String TRMX_BAR_READING_DETAIL_VALUES = "values";
        public static final String DEFAULT_VALUE_TRMX_BAR_READING_DETAIL = TRMX_BAR_READING_DETAIL_GLYPHS;

        /**
         * Which readings the dock's status shows, each on by default: the processor, memory,
         * battery, weather and what is playing. Their own keys under Trmx: the classic status
         * row's switches start off for the processor, memory and battery.
         */
        public static final String KEY_TRMX_BAR_SHOW_CPU = "terl_bar_show_cpu";
        public static final String KEY_TRMX_BAR_SHOW_RAM = "terl_bar_show_ram";
        public static final String KEY_TRMX_BAR_SHOW_BATTERY = "terl_bar_show_battery";
        public static final String KEY_TRMX_BAR_SHOW_WEATHER = "terl_bar_show_weather";
        public static final String KEY_TRMX_BAR_SHOW_MEDIA = "terl_bar_show_media";
        public static final boolean DEFAULT_VALUE_TRMX_BAR_SHOW_READING = true;

        /**
         * Swiping on the Dock itself, not only on the four-arrow button, moves the focus one pane
         * that way. On by default (2026-12-09); off, the Dock's swipes are its keys' alone.
         */
        public static final String KEY_TRMX_DOCK_SWIPE_NAVIGATES = "terl_dock_swipe_navigates";
        public static final boolean DEFAULT_VALUE_TRMX_DOCK_SWIPE_NAVIGATES = true;

        /** Holding a Dock button says what it does; off, the hold holds the key itself. */
        public static final String KEY_TRMX_DOCK_HINTS = "terl_dock_hints";
        public static final boolean DEFAULT_VALUE_TRMX_DOCK_HINTS = true;

        /**
         * A small name under each of the Dock's icon buttons. On for a new install; an install from
         * before it keeps its Dock as it was ({@link #KEY_TRMX_DOCK_NAMES_PINNED}).
         */
        public static final String KEY_TRMX_DOCK_NAMES = "terl_dock_names";
        public static final boolean DEFAULT_VALUE_TRMX_DOCK_NAMES = true;
        public static final String KEY_TRMX_DOCK_NAMES_PINNED = "terl_dock_names_pinned";

        /**
         * Whether each Linux app opens in a window of its own and nothing opens beside it unasked. On
         * for a new install; one from before it keeps its Linux apps tiling ({@link #KEY_LINUX_APPS_ALONE_PINNED}).
         */
        public static final String KEY_LINUX_APPS_ALONE = "linux_apps_alone";
        public static final boolean DEFAULT_VALUE_LINUX_APPS_ALONE = true;
        public static final String KEY_LINUX_APPS_ALONE_PINNED = "linux_apps_alone_pinned";

        /**
         * Which way a swipe on the Dock moves (2026-12-12): {@link #TRMX_DOCK_SWIPE_NATURAL} moves the
         * screen with the finger, as Home's pages turn (a swipe left brings the window on the right);
         * {@link #TRMX_DOCK_SWIPE_DIRECTIONAL} goes the way the finger points, as the four-arrow button's
         * flick does. The four-arrow button keeps pointing either way. Not "follow": terl.conf reads
         * that word as following Global.
         */
        public static final String KEY_TRMX_DOCK_SWIPE_DIRECTION = "terl_dock_swipe_direction";
        public static final String TRMX_DOCK_SWIPE_NATURAL = "natural";
        public static final String TRMX_DOCK_SWIPE_DIRECTIONAL = "directional";
        public static final String DEFAULT_VALUE_TRMX_DOCK_SWIPE_DIRECTION = TRMX_DOCK_SWIPE_NATURAL;

        /**
         * How many apps a page of the dock's app row holds (#501): 0, the default and today's
         * look, is as many as fit; a number is held to what fits the dock on this screen.
         */
        public static final String KEY_TRMX_BAR_APPS_PER_PAGE = "terl_bar_apps_per_page";
        public static final int MIN_TRMX_BAR_APPS_PER_PAGE = 0;
        public static final int MAX_TRMX_BAR_APPS_PER_PAGE = 12;
        public static final int DEFAULT_VALUE_TRMX_BAR_APPS_PER_PAGE = 0;

        /**
         * How big the dock's app icons are, in percent of their own size: 100, the default, is
         * today's look. The dock holds a bigger one to what fits, so the most is as big as fits.
         */
        public static final String KEY_TRMX_BAR_APP_ICON_SIZE = "terl_bar_app_icon_size";
        public static final int MIN_TRMX_BAR_APP_ICON_SIZE = 70;
        public static final int MAX_TRMX_BAR_APP_ICON_SIZE = 200;
        public static final int DEFAULT_VALUE_TRMX_BAR_APP_ICON_SIZE = 100;

        /**
         * The space between two of the dock's app icons, in dp: -1, the default and today's look,
         * spreads them evenly over the dock; a number packs them that far apart, centred.
         */
        public static final String KEY_TRMX_BAR_APP_GAP = "terl_bar_app_gap";
        public static final int MIN_TRMX_BAR_APP_GAP = -1;
        public static final int MAX_TRMX_BAR_APP_GAP = 32;
        public static final int DEFAULT_VALUE_TRMX_BAR_APP_GAP = -1;

        /**
         * Where status stands (#492): "dock" (its top row, the default and today's look), "top"
         * (one bar under Android's status bar) or "hidden". {@link #KEY_TRMX_BAR_STATUS_LAST}
         * keeps the last place shown, for when Hidden is left.
         */
        public static final String KEY_TRMX_BAR_STATUS_PLACE = "terl_bar_status_place";
        public static final String KEY_TRMX_BAR_STATUS_LAST = "terl_bar_status_last";
        public static final String TRMX_BAR_STATUS_DOCK = "dock";
        public static final String TRMX_BAR_STATUS_TOP = "top";
        public static final String TRMX_BAR_STATUS_HIDDEN = "hidden";
        public static final String DEFAULT_VALUE_TRMX_BAR_STATUS_PLACE = TRMX_BAR_STATUS_TOP;

        /**
         * Retired (#499): the control bar's own margin. The one Margin, {@link #KEY_TRMX_WINDOWS_GAP},
         * is the bar's air now; this key is no longer read, and the upgrade to Trmx drops it.
         */
        public static final String KEY_TRMX_BAR_MARGIN = "terl_bar_margin";

        /**
         * Under the Trmx desktop, the windows' look (#423), every kind alike: the one Margin in dp
         * (#499: the gap between windows and the control bar's air at the screen's edges; 0 stands
         * the bar flush with square bottom corners), the focused window's rim (on, in the accent unless a colour is chosen),
         * how much an unfocused window is dimmed in percent, and a Linux window's opacity in
         * percent (per app on the app's page; this is the one every app without its own follows).
         */
        public static final String KEY_TRMX_WINDOWS_GAP = "terl_windows_gap";
        /**
         * Global's Corners in dp (spec one-bar-geometry-2026-12-13): the one corner every bar, the
         * keyboard and the windows wear. Kept under the Look's key, so an install keeps what its
         * Dock shows. {@code app}'s {@code StoredTrmxLookStore} owns writing it.
         */
        public static final String KEY_LOOK_CORNERS = "terl.look.corners";
        /** Written once the old Corners and Margin keys are deleted (TermuxAppSharedPreferences#dropOldShapeKeys). */
        public static final String KEY_OLD_SHAPE_KEYS_DROPPED = "old_shape_keys_dropped_2026_12_13";
        public static final int DEFAULT_LOOK_CORNERS_DP = 24;
        public static final int MAX_LOOK_CORNERS_DP = 24;
        public static final int MIN_TRMX_WINDOWS_GAP = 0;
        public static final int MAX_TRMX_WINDOWS_GAP = 24;
        public static final int DEFAULT_VALUE_TRMX_WINDOWS_GAP = 8;
        /**
         * The gap between windows in dp (desktop tiles), apart from the Margin above, which keeps
         * the dock's air at the screen's edges. A new install opens at 4; an existing one is pinned
         * to the Margin it had ({@code WindowLookPin}).
         */
        public static final String KEY_TRMX_WINDOWS_TILE_GAP = "terl_windows_tile_gap";
        public static final int MIN_TRMX_WINDOWS_TILE_GAP = 0;
        public static final int MAX_TRMX_WINDOWS_TILE_GAP = 24;
        public static final int DEFAULT_VALUE_TRMX_WINDOWS_TILE_GAP = 4;
        /**
         * The windows' corner radius in dp (desktop tiles and Home floats): {@link
         * #TRMX_WINDOWS_CORNERS_FOLLOW_GLOBAL} while they follow Global's Corners, else their own
         * value. Absent reads as following.
         */
        public static final String KEY_TRMX_WINDOWS_CORNERS = "terl_windows_corners";
        public static final int TRMX_WINDOWS_CORNERS_FOLLOW_GLOBAL = -1;
        public static final int MIN_TRMX_WINDOWS_CORNERS = 0;
        /** As Global's Corners' most ({@code StoredTrmxLookStore.MAX_CORNER_DP}). */
        public static final int MAX_TRMX_WINDOWS_CORNERS = 24;
        public static final int DEFAULT_VALUE_TRMX_WINDOWS_CORNERS = TRMX_WINDOWS_CORNERS_FOLLOW_GLOBAL;
        /** Which edge of its window the titlebar sits on: {@code top} (the default) or {@code bottom}. */
        public static final String KEY_TRMX_WINDOWS_TITLE_BAR = "terl_windows_title_bar";
        public static final String TRMX_WINDOWS_TITLE_BAR_TOP = "top";
        public static final String TRMX_WINDOWS_TITLE_BAR_BOTTOM = "bottom";
        /** No title bars at all: keys and Overview move, tab and close panes. */
        public static final String TRMX_WINDOWS_TITLE_BAR_OFF = "off";
        /**
         * Whether a terminal alone in its window keeps the frame and title bar a split wears. Off (the
         * default) leaves it bare, edge to edge; existing installs are pinned on ({@code PaneLookPin}).
         */
        public static final String KEY_TRMX_WINDOWS_FRAME_SINGLE_PANE = "terl_windows_frame_single_pane";
        public static final boolean DEFAULT_VALUE_TRMX_WINDOWS_FRAME_SINGLE_PANE = false;
        /** Set once an existing install has Frame a single pane pinned on, as it looked before. */
        public static final String KEY_TRMX_FRAME_SINGLE_PANE_PINNED = "terl_frame_single_pane_pinned";
        /** {@link #KEY_TRMX_WINDOWS_FRAME_SINGLE_PANE} for a Linux app or the X11 Display alone in its window. */
        public static final String KEY_TRMX_WINDOWS_FRAME_SINGLE_DISPLAY = "terl_windows_frame_single_display";
        public static final boolean DEFAULT_VALUE_TRMX_WINDOWS_FRAME_SINGLE_DISPLAY = false;
        /** Set once an existing install's Frame a single Display has started as the switch both shared stood. */
        public static final String KEY_TRMX_FRAME_SINGLE_DISPLAY_PINNED = "terl_frame_single_display_pinned";
        public static final String DEFAULT_VALUE_TRMX_WINDOWS_TITLE_BAR = TRMX_WINDOWS_TITLE_BAR_TOP;
        /** Set once an existing install has its Gap and window Corners pinned to what it wore. */
        public static final String KEY_TRMX_WINDOW_LOOK_PINNED = "terl_window_look_pinned";
        public static final String KEY_TRMX_WINDOWS_RIM = "terl_windows_rim";
        public static final boolean DEFAULT_VALUE_TRMX_WINDOWS_RIM = true;
        public static final String KEY_TRMX_WINDOWS_RIM_COLOUR = "terl_windows_rim_colour";
        /** A Material role ({@code primary}, {@code secondary}, {@code tertiary}) or a custom {@code #RRGGBBAA}. */
        public static final String DEFAULT_VALUE_TRMX_WINDOWS_RIM_COLOUR = "primary";
        /** Set once the rim's switch and colour have been folded into the one colour value (the rim is always drawn). */
        public static final String KEY_TRMX_WINDOWS_RIM_FOLDED = "terl_windows_rim_folded";
        public static final String KEY_TRMX_WINDOWS_UNFOCUSED_DIM = "terl_windows_unfocused_dim";
        public static final int MIN_TRMX_WINDOWS_UNFOCUSED_DIM = 0;
        public static final int MAX_TRMX_WINDOWS_UNFOCUSED_DIM = 60;
        public static final int DEFAULT_VALUE_TRMX_WINDOWS_UNFOCUSED_DIM = 0;
        public static final String KEY_TRMX_LINUX_OPACITY = "terl_linux_opacity";
        public static final int MIN_TRMX_LINUX_OPACITY = 20;
        public static final int MAX_TRMX_LINUX_OPACITY = 100;
        public static final int DEFAULT_VALUE_TRMX_LINUX_OPACITY = 100;

        /**
         * Where Trmx's Workspaces stand against Home ({@code workspaces.place}): {@code below} (the
         * default) stacks them under Home's pages, {@code beside} lays Home's pages and every
         * Workspace's windows on one sideways strip.
         */
        public static final String KEY_TRMX_WORKSPACES_PLACE = "terl_workspaces_place";

        /**
         * The face the Dock's clock wears from two lines tall ({@code dock.clock_face}): a Clock
         * widget face's key ({@code analog}, {@code numerals} or a bar style). Slab by default, as
         * the Home widget's.
         */
        public static final String KEY_TRMX_DOCK_CLOCK_FACE = "terl_dock_clock_face";
        public static final String DEFAULT_VALUE_TRMX_DOCK_CLOCK_FACE = "slab";
        /**
         * Every face the Dock's clock can wear, in the clock card's order: the Clock widget's dial,
         * then the bar styles' values ({@code TOP_PANE_CLOCK_STYLE_*}, declared further down) that
         * read at the Dock's sizes. Numerals and Tape do not, and a stored one wears the default.
         */
        public static final java.util.List<String> TRMX_DOCK_CLOCK_FACES = java.util.Collections.unmodifiableList(
            java.util.Arrays.asList("analog", "slab", "flip", "lcd", "led", "minimal"));

        /** When the Assistant's agent asks before it does something ({@code assistant.ask_before}). */
        public static final String KEY_ASSISTANT_ASK_BEFORE = "assistant_ask_before";
        public static final String ASSISTANT_ASK_EVERY_CHANGE = "every_change";
        public static final String ASSISTANT_ASK_FILES_AND_SETTINGS = "files_and_settings";
        public static final String ASSISTANT_ASK_DELETING_ONLY = "deleting_only";
        /** The user's own opening of the agent's prompt; absent or blank for the app's. */
        public static final String KEY_ASSISTANT_INSTRUCTIONS = "assistant_instructions";
        /** Whether an online model is asked for its mood, which the Assistant's face wears. */
        public static final String KEY_ASSISTANT_MOODS = "assistant_moods";
        /** What an agent's request carries; {@code default} sends nothing. */
        public static final String KEY_ASSISTANT_TEMPERATURE = "assistant_temperature";
        public static final String KEY_ASSISTANT_THINKING = "assistant_thinking";
        public static final String ASSISTANT_DEFAULT = "default";
        /** How much of a chat the agent's model takes, and when a long one is summed up; {@code auto} follows the model. */
        public static final String KEY_ASSISTANT_CONTEXT_WINDOW = "assistant_context_window";
        public static final String KEY_ASSISTANT_SUMMARISE = "assistant_summarise";
        public static final String KEY_ASSISTANT_SUMMARISE_AT = "assistant_summarise_at";
        public static final String ASSISTANT_AUTO = "auto";

        /**
         * How the Dock's navigation item looks ({@code dock.navigation_look}): four arrows, or one
         * line. Either leans the way a swipe on the Dock takes you.
         */
        public static final String KEY_TRMX_DOCK_NAVIGATION_LOOK = "terl_dock_navigation_look";
        public static final String TRMX_DOCK_NAVIGATION_ARROWS = "arrows";
        public static final String TRMX_DOCK_NAVIGATION_LINE = "line";
        public static final String DEFAULT_VALUE_TRMX_DOCK_NAVIGATION_LOOK = TRMX_DOCK_NAVIGATION_ARROWS;

        public static final String TRMX_WORKSPACES_PLACE_BELOW = "below";
        public static final String TRMX_WORKSPACES_PLACE_BESIDE = "beside";
        public static final String DEFAULT_VALUE_TRMX_WORKSPACES_PLACE = TRMX_WORKSPACES_PLACE_BELOW;

        /**
         * Under the Trmx desktop, Fold panes into tabs (#487, {@code windows.keyboard}): the pane in
         * front takes the room and every other pane waits as a capsule above the Dock, with the
         * keyboard up or down; off, panes stand as laid out (the keyboard shortens them). Off for
         * everyone: the switch once folded only with the keyboard up, under
         * {@code terl_windows_fold_tabs} (on by default), and a new key turns it off once on every
         * install (spec dock-folders-workspace-view-2026-12-16).
         */
        public static final String KEY_TRMX_WINDOWS_FOLD_TABS = "terl_windows_fold_mode";
        public static final boolean DEFAULT_VALUE_TRMX_WINDOWS_FOLD_TABS = false;

        /**
         * Under the Trmx desktop, the tools the control bar's bottom row holds for Home, a
         * terminal and a Linux app (#452), as tool names in order, separated by commas. Unset: the
         * bar's own list for that place.
         */
        public static final String KEY_TRMX_BAR_TOOLS_HOME = "terl_bar_tools_home";
        public static final String KEY_TRMX_BAR_TOOLS_TERMINAL = "terl_bar_tools_terminal";
        public static final String KEY_TRMX_BAR_TOOLS_LINUX = "terl_bar_tools_linux";

        /**
         * Under the Trmx desktop, the first-run hints whose gesture is done or that were dismissed
         * (#443), as hint names separated by commas. Unset: none is, so a fresh Trmx shows all
         * three once. Tips in Settings clears it.
         */
        public static final String KEY_TRMX_TIPS_DONE = "terl_tips_done";

        /**
         * The Dock buttons' cues already shown (Fit panes, Auto tile, navigation, the trackpad: what
         * the button changed, played on it once), as cue names separated by commas. Tips in Settings
         * clears it.
         */
        public static final String KEY_TRMX_DOCK_CUES_SHOWN = "trmx_dock_cues_shown";

        /**
         * Low memory of Settings › System › Effects was picked, and keeps the glass from following
         * what moves. {@link #KEY_LOW_MEMORY_PRESET_SNAPSHOT} holds what it replaced.
         */
        public static final String KEY_LOW_MEMORY_PRESET = "low_memory_preset";
        public static final boolean DEFAULT_VALUE_LOW_MEMORY_PRESET = false;

        /** What the preset overwrote, as JSON, so turning it off brings the previous look back. */
        public static final String KEY_LOW_MEMORY_PRESET_SNAPSHOT = "low_memory_preset_snapshot";

        /**
         * Fancier Glass: every glass surface bends the wallpaper at its rim and catches a light
         * along its edge, on top of the frost it already wears. On by default wherever it can run (every Look sets its depth). Needs Android 13
         * and a wallpaper set from inside the launcher; anywhere else the switch is offered
         * disabled, or not at all, and the glass is the default look.
         */
        public static final String KEY_FANCIER_GLASS = "fancier_glass";
        public static final boolean DEFAULT_VALUE_FANCIER_GLASS = true;

        /**
         * Live blur: the glass shows a live, blurred picture of whatever is drawn beneath it
         * (pages, widgets, the terminal) instead of the stored wallpaper frame. Off by default; it
         * costs a re-blur on every frame that draws under the glass. Takes effect only where
         * Glass refraction does (see {@code LiveBlurPolicy}).
         */
        public static final String KEY_LIVE_BLUR = "live_blur";
        public static final boolean DEFAULT_VALUE_LIVE_BLUR = false;

        /**
         * How far the wallpaper is bent under a glass rim, in dp of displacement. The three
         * refraction knobs are global: one look for every glass surface, never per surface. Their
         * defaults are exactly the numbers the dock's refraction always used, so switching Fancier
         * Glass on changes nothing about the dock and only lends the same rim to the other
         * surfaces.
         */
        /**
         * Shine's key in a saved look (format 7): the light on the rim and lens, 0 to 100. It
         * replaces the look's rim string and its dispersion, edge width, light, specular, clarity
         * and face-term keys, which an older saved look still carries and the app now ignores.
         */
        public static final String KEY_SURFACE_GLASS_SHINE = "surface_glass_shine";
        /**
         * Edge width, app-wide: the lens zone's share of a surface's short side, percent
         * ({@code GlassMaterial.EDGE_WIDTH_*}). Not the retired {@link #KEY_FANCIER_GLASS_EDGE_WIDTH},
         * which was a width in dp and is ignored.
         */
        public static final String KEY_SURFACE_GLASS_EDGE_SHARE = "surface_glass_edge_share";
        public static final String KEY_FANCIER_GLASS_BEND = "fancier_glass_bend";
        public static final int DEFAULT_VALUE_FANCIER_GLASS_BEND = 9;
        public static final int MIN_FANCIER_GLASS_BEND = 0;
        public static final int MAX_FANCIER_GLASS_BEND = 45;

        /** How far in from the rim the bend reaches, in dp. */
        public static final String KEY_FANCIER_GLASS_EDGE_WIDTH = "fancier_glass_edge_width";
        public static final int DEFAULT_VALUE_FANCIER_GLASS_EDGE_WIDTH = 20;
        public static final int MIN_FANCIER_GLASS_EDGE_WIDTH = 1;
        public static final int MAX_FANCIER_GLASS_EDGE_WIDTH = 60;

        /** How bright the hairline along the rim is, as a percentage of the brightest it can be. */
        public static final String KEY_FANCIER_GLASS_EDGE_LIGHT = "fancier_glass_edge_light";
        public static final int DEFAULT_VALUE_FANCIER_GLASS_EDGE_LIGHT = 18;
        public static final int MIN_FANCIER_GLASS_EDGE_LIGHT = 0;
        public static final int MAX_FANCIER_GLASS_EDGE_LIGHT = 100;

        /**
         * The bevel: a specular band along the rim, lit from the top-left with a faint shade at the
         * bottom-right, as a percentage of the strongest it can be. 0 (the default, and every Look
         * but Clear and Mist) draws nothing, so the rim is the plain hairline it always was.
         */
        public static final String KEY_FANCIER_GLASS_SPECULAR = "fancier_glass_specular";
        public static final int DEFAULT_VALUE_FANCIER_GLASS_SPECULAR = 0;
        public static final int MIN_FANCIER_GLASS_SPECULAR = 0;
        public static final int MAX_FANCIER_GLASS_SPECULAR = 100;

        /**
         * Chromatic dispersion at the rim: red, green and blue are bent by slightly different
         * amounts, as a percentage of the widest split. 0 (the default) samples all three alike.
         */
        public static final String KEY_FANCIER_GLASS_DISPERSION = "fancier_glass_dispersion";
        public static final int DEFAULT_VALUE_FANCIER_GLASS_DISPERSION = 0;
        public static final int MIN_FANCIER_GLASS_DISPERSION = 0;
        public static final int MAX_FANCIER_GLASS_DISPERSION = 100;

        /**
         * Edge clarity: how clearly the wallpaper shows through the bent edge, as a percentage.
         * A thick glass edge shows what is behind it sharper than the frosted face does; at 100
         * the rim shows the wallpaper itself, at 0 (the default, and the dock's own refraction,
         * which has no clearer picture to show) the edge keeps the surface's frost.
         */
        public static final String KEY_FANCIER_GLASS_CLARITY = "fancier_glass_clarity";
        public static final int DEFAULT_VALUE_FANCIER_GLASS_CLARITY = 0;
        public static final int MIN_FANCIER_GLASS_CLARITY = 0;
        public static final int MAX_FANCIER_GLASS_CLARITY = 100;

        /**
         * Clear's face terms, a Look's own and not a slider (no settings page shows them; each is
         * a percentage and 0, the default, draws the glass as it always was). Face clarity: how
         * much of the clearer picture the face shows where one is handed in. Dim: the dark layer
         * over a bright backdrop and the faint light lift over a dark one. Size lens: larger
         * surfaces bend and reach more.
         */
        public static final String KEY_FANCIER_GLASS_FACE_CLARITY = "fancier_glass_face_clarity";
        public static final String KEY_FANCIER_GLASS_DIM = "fancier_glass_dim";
        public static final String KEY_FANCIER_GLASS_SIZE_LENS = "fancier_glass_size_lens";
        public static final int DEFAULT_VALUE_FANCIER_GLASS_FACE_TERM = 0;
        public static final int MIN_FANCIER_GLASS_FACE_TERM = 0;
        public static final int MAX_FANCIER_GLASS_FACE_TERM = 100;

        /**
         * Widgets on glass: whether the built-in widgets wear the Look's glass (Global's values).
         * A widget's own Glass choice (on or off) still overrides it. On by default, for existing
         * installs too: the key is deliberately not pinned in adoptShippedSurfaceDefaults.
         */
        public static final String KEY_WIDGETS_ON_GLASS = "widgets_on_glass";
        public static final boolean DEFAULT_VALUE_WIDGETS_ON_GLASS = true;

        /**
         * Whether holding a keybind prefix (Ctrl+Alt) automatically shows the key-hint strip.
         * When off, nothing appears on its own: the {@code ?} cap lights up under the prefix and
         * pressing it opens the full table on demand.
         */
        public static final String KEY_SHOW_KEY_HINTS = "show_key_hints";
        public static final boolean DEFAULT_SHOW_KEY_HINTS = true;

        /** New windows start under the dwindle layout (Hyprland-style automatic tiling). */
        public static final String KEY_DWINDLE_DEFAULT_LAYOUT = "pane_dwindle_default";
        public static final boolean DEFAULT_DWINDLE_DEFAULT_LAYOUT = false;

        /** focus.nvim-style: the focused pane takes most of the room, the rest slide aside. */
        public static final String KEY_FOCUSED_PANE_GROWS = "pane_focus_grows";
        public static final boolean DEFAULT_FOCUSED_PANE_GROWS = false;

        /** Whether the local API (`launcherctl pane`, /v1/panes) may open and drive panes. */
        public static final String KEY_AGENT_PANES_ENABLED = "pane_agent_api";
        public static final boolean DEFAULT_AGENT_PANES_ENABLED = true;

        /**
         * Whether a sideways swipe on a terminal window's text pages the wall's row, as its
         * border does (TerminalBodySwipe in the app).
         */
        public static final String KEY_TERMINAL_BODY_SWIPE = "terminal_body_swipe";
        public static final boolean DEFAULT_TERMINAL_BODY_SWIPE = true;


        /** Clock renderer shown in the modular widget slot above the terminal window row. */
        public static final String KEY_TOP_PANE_CLOCK_STYLE = "top_pane_clock_style";

        public static final String TOP_PANE_CLOCK_STYLE_FLIP = "flip";
        public static final String TOP_PANE_CLOCK_STYLE_LCD = "lcd";
        public static final String TOP_PANE_CLOCK_STYLE_MINIMAL = "minimal";
        /**
         * Minimal in a medium weight, for busy wallpapers (#111): set through Minimal's Weight row
         * in the Look's clock picker, never a face row of its own.
         */
        public static final String TOP_PANE_CLOCK_STYLE_MINIMAL_MEDIUM = "minimal_medium";
        public static final String TOP_PANE_CLOCK_STYLE_LED = "led";
        public static final String TOP_PANE_CLOCK_STYLE_TAPE = "tape";
        public static final String TOP_PANE_CLOCK_STYLE_SLAB = "slab";

        public static final String DEFAULT_TOP_PANE_CLOCK_STYLE = TOP_PANE_CLOCK_STYLE_SLAB;

        /** Horizontal alignment of the FULL-form top-pane clock inside the pane. */
        public static final String KEY_TOP_PANE_CLOCK_ALIGNMENT = "top_pane_clock_alignment";

        public static final String TOP_PANE_CLOCK_ALIGNMENT_LEFT = "left";
        public static final String TOP_PANE_CLOCK_ALIGNMENT_CENTER = "center";
        public static final String TOP_PANE_CLOCK_ALIGNMENT_RIGHT = "right";

        public static final String DEFAULT_TOP_PANE_CLOCK_ALIGNMENT = TOP_PANE_CLOCK_ALIGNMENT_LEFT;

        /** Use a 12-hour top-pane clock and append the AM/PM period. */
        public static final String KEY_TOP_PANE_CLOCK_AM_PM = "top_pane_clock_am_pm";
        public static final boolean DEFAULT_TOP_PANE_CLOCK_AM_PM = true;

        /** Persist the user-controlled compact single-row status-bar state. */
        public static final String KEY_TOP_PANE_CLOCK_COLLAPSED = "top_pane_clock_collapsed";
        public static final boolean DEFAULT_TOP_PANE_CLOCK_COLLAPSED = true;

        /**
         * Defines the key for font size of termux terminal view.
         */
        public static final String KEY_FONTSIZE = "fontsize";
        /** The size the font toggle switches a pane to, in the font size's own unit; 0 derives it. */
        public static final String KEY_COMPACT_FONTSIZE = "compact_fontsize";

        /**
         * Defines the key for current termux terminal session.
         */
        public static final String KEY_CURRENT_SESSION = "current_session";

        /**
         * Defines the key for current log level.
         */
        public static final String KEY_LOG_LEVEL = "log_level";

        /**
         * Defines the key for last used notification id.
         */
        public static final String KEY_LAST_NOTIFICATION_ID = "last_notification_id";

        public static final int DEFAULT_VALUE_KEY_LAST_NOTIFICATION_ID = 0;

        /**
         * The {@link ExecutionCommand.Runner#APP_SHELL} number after termux app process since boot.
         */
        public static final String KEY_APP_SHELL_NUMBER_SINCE_BOOT = "app_shell_number_since_boot";

        public static final int DEFAULT_VALUE_APP_SHELL_NUMBER_SINCE_BOOT = 0;

        /**
         * The {@link ExecutionCommand.Runner#TERMINAL_SESSION} number after termux app process since boot.
         */
        public static final String KEY_TERMINAL_SESSION_NUMBER_SINCE_BOOT = "terminal_session_number_since_boot";

        public static final int DEFAULT_VALUE_TERMINAL_SESSION_NUMBER_SINCE_BOOT = 0;

        /**
         * Defines the key for whether termux terminal view key logging is enabled or not
         */
        public static final String KEY_TERMINAL_VIEW_KEY_LOGGING_ENABLED = "terminal_view_key_logging_enabled";

        public static final boolean DEFAULT_VALUE_TERMINAL_VIEW_KEY_LOGGING_ENABLED = false;

        /**
         * Defines the key for whether flashes and notifications for plugin errors are enabled or not.
         */
        public static final String KEY_PLUGIN_ERROR_NOTIFICATIONS_ENABLED = "plugin_error_notifications_enabled";

        public static final boolean DEFAULT_VALUE_PLUGIN_ERROR_NOTIFICATIONS_ENABLED = true;

        /**
         * Defines the key for whether notifications for crash reports are enabled or not.
         */
        public static final String KEY_CRASH_REPORT_NOTIFICATIONS_ENABLED = "crash_report_notifications_enabled";

        public static final boolean DEFAULT_VALUE_CRASH_REPORT_NOTIFICATIONS_ENABLED = true;

        /**
         * Defines the key for terminal background opacity (percentage), where 100 is fully opaque.
         */
        public static final String KEY_TERMINAL_BACKGROUND_OPACITY = "terminal_background_opacity";

        public static final int DEFAULT_VALUE_TERMINAL_BACKGROUND_OPACITY = 34;

        /**
         * Defines the key for sessions menu opacity (percentage), where 100 is fully opaque.
         */
        public static final String KEY_SESSIONS_OPACITY = "sessions_opacity";

        public static final int DEFAULT_VALUE_SESSIONS_OPACITY = 50;

        /**
         * Defines the key for extrakeys/app bar blur radius (dp). 0 disables blur.
         */
        public static final String KEY_EXTRAKEYS_BLUR_RADIUS = "extrakeys_blur_radius";

        public static final int DEFAULT_VALUE_EXTRAKEYS_BLUR_RADIUS = 8;

        /**
         * Defines the key for extrakeys/app bar opacity (percentage), where 100 is fully opaque.
         */
        public static final String KEY_APP_BAR_OPACITY = "app_bar_opacity";

        public static final int DEFAULT_VALUE_APP_BAR_OPACITY = 43;

        /**
         * Defines the key for the dock-glass grain/noise amount (percentage, 0 disables). A subtle
         * film grain over the frosted glass that reads as real glass texture rather than flat blur.
         */
        public static final String KEY_DOCK_GLASS_GRAIN = "dock_glass_grain";

        public static final int DEFAULT_VALUE_DOCK_GLASS_GRAIN = 18;

        /**
         * Defines whether a thin outline border is drawn around the terminal surface.
         */
        public static final String KEY_TERMINAL_BORDER_ENABLED = "terminal_border_enabled";
        /*
         * Surface inheritance. Five properties are shared across the surfaces; each surface either
         * follows the Global value or holds an override of its own. The per-surface value keys already
         * exist above and keep their meaning - they are simply only consulted once a surface has
         * detached. Replaces the old all-or-nothing normalize flag, which could not
         * express "the same everywhere except this one thing".
         */
        public static final String KEY_SURFACE_GLOBAL_BLUR = "surface_base_blur";
        public static final String KEY_SURFACE_GLOBAL_OPACITY = "surface_base_opacity";
        public static final String KEY_SURFACE_GLOBAL_GRAIN = "surface_base_grain";
        /**
         * How much accent colour is mixed into the glass, percent: 0 is the Look's own colour
         * untouched, 35 the Material blend (the Tint Look), 100 the accent's container. Until the
         * glass controls' format 1 it was how much of the Look's own tint family the glass wore,
         * 100 the shipped tint; until format 2 100 was the Material blend. The app's
         * {@code GlassControlsMigration} maps every stored value once per format.
         */
        public static final String KEY_SURFACE_GLOBAL_TINT = "surface_base_tint";
        public static final String KEY_SURFACE_GLOBAL_CORNER_RADIUS = "surface_base_corner_radius";
        public static final String KEY_SURFACE_GLOBAL_SIDE_GAP = "surface_base_side_gap";

        /**
         * The shared layer's shipped values. Deliberately its own set rather than an alias of the
         * dock's: the shipped look gives the dock a slightly denser opacity than the surfaces that
         * follow Global, and folding the two together would drag every other surface along with it.
         */
        public static final int DEFAULT_SURFACE_GLOBAL_BLUR = 8;
        public static final int DEFAULT_SURFACE_GLOBAL_OPACITY = 34;
        public static final int DEFAULT_SURFACE_GLOBAL_GRAIN = 18;
        public static final int DEFAULT_SURFACE_GLOBAL_TINT = 0;
        /** Each surface's own tint amount, consulted once it has detached from Global. */
        public static final String KEY_DOCK_TINT_STRENGTH = "dock_tint_strength";
        public static final String KEY_STATUS_BAR_TINT_STRENGTH = "status_bar_tint_strength";
        public static final String KEY_TERMINAL_TINT_STRENGTH = "terminal_tint_strength";
        public static final String KEY_IN_APP_KEYBOARD_TINT_STRENGTH = "in_app_keyboard_tint_strength";
        public static final int DEFAULT_SURFACE_GLOBAL_CORNER_RADIUS = 24;
        public static final int DEFAULT_SURFACE_GLOBAL_SIDE_GAP = 12;

        /**
         * The Global glass triple said as one decision: a material family plus how much of it.
         * The editor's macro writes blur/opacity/grain through the Global setters like anything
         * else; these two keys only remember which point on which family's curve the triple came
         * from, so the control can show that point again — or "Custom" once the triple no longer
         * matches any point, which is how hand-tuned installs are left untouched.
         */
        public static final String KEY_SURFACE_MATERIAL = "surface_material";
        public static final String KEY_SURFACE_MATERIAL_INTENSITY = "surface_material_intensity";
        public static final String SURFACE_MATERIAL_SOLID = "solid";
        public static final String SURFACE_MATERIAL_GLASS = "glass";
        public static final String SURFACE_MATERIAL_FROST = "frost";
        /** Glass at 50 reproduces the shipped Global triple exactly (8 / 34 / 18). */
        public static final String DEFAULT_SURFACE_MATERIAL = SURFACE_MATERIAL_GLASS;
        public static final int DEFAULT_SURFACE_MATERIAL_INTENSITY = 50;

        /*
         * What a preset carries beyond the numbers: the glass's tint colour, its rim, and how glass
         * surfaces move. Each is a small enum-like string so a preset stays a plain map and the
         * selection ring's match test keeps working; an unknown value reads as the default, so a
         * look written by a newer build degrades to the shipped one.
         */
        public static final String KEY_SURFACE_GLASS_TINT = "surface_glass_tint";
        /** The tint follows the colour scheme's background: what every install has always drawn. */
        public static final String GLASS_TINT_SCHEME = "scheme";
        /** Obsidian-Music's ink-blue glass, a white wash over it; white in a light theme. */
        public static final String GLASS_TINT_OBSIDIAN = "obsidian";
        /**
         * Glass in Material colours. Legacy: since the glass controls' format 1 the Material blend
         * is the tint amount ({@link #KEY_SURFACE_GLOBAL_TINT}) on the scheme tint, so a stored
         * {@code material} is read as {@code scheme} and migrated to it once.
         */
        public static final String GLASS_TINT_MATERIAL = "material";
        public static final String DEFAULT_SURFACE_GLASS_TINT = GLASS_TINT_SCHEME;

        /** Which accent the tint amount mixes in: the primary, secondary or tertiary pair. */
        public static final String KEY_SURFACE_GLASS_TINT_HUE = "surface_glass_tint_hue";
        public static final String GLASS_TINT_HUE_PRIMARY = "primary";
        public static final String GLASS_TINT_HUE_SECONDARY = "secondary";
        public static final String GLASS_TINT_HUE_TERTIARY = "tertiary";
        public static final String DEFAULT_SURFACE_GLASS_TINT_HUE = GLASS_TINT_HUE_PRIMARY;

        /**
         * Vibrancy: the saturation of the blurred frame the glass samples, percent of today's
         * (100). Baked once into each frame as it is blurred; the bare wallpaper never takes it.
         */
        public static final String KEY_SURFACE_GLASS_VIBRANCY = "surface_glass_vibrancy";
        public static final int DEFAULT_SURFACE_GLASS_VIBRANCY = 100;
        public static final int MIN_SURFACE_GLASS_VIBRANCY = 70;
        public static final int MAX_SURFACE_GLASS_VIBRANCY = 150;


        /**
         * Where the Look editor's Glass slider was left, 0 to 100: Global's under this key, each
         * surface's under the key plus {@code _} and the surface's name. Blur and grain stay the
         * stored glass; this only says which of the positions that write the same pair the slider
         * stood at, and is read only while the pair is still the one it writes. Absent reads as
         * the nearest position.
         */
        public static final String KEY_SURFACE_GLASS_POSITION = "surface_glass_position";
        public static final int MIN_SURFACE_GLASS_POSITION = 0;
        public static final int MAX_SURFACE_GLASS_POSITION = 100;

        /** The glass controls' storage format an install was last brought up to; absent is 0. */
        public static final String KEY_SURFACE_GLASS_CONTROLS_FORMAT = "surface_glass_controls_format";

        public static final String KEY_SURFACE_GLASS_RIM = "surface_glass_rim";
        /** The 1dp containing stroke in the outline colour: what every install has always drawn. */
        public static final String GLASS_RIM_HAIRLINE = "hairline";
        /** The 1dp stroke as a diagonal white gradient, bright top-left and faint bottom-right. */
        public static final String GLASS_RIM_GRADIENT = "gradient";
        public static final String DEFAULT_SURFACE_GLASS_RIM = GLASS_RIM_HAIRLINE;

        public static final String KEY_SURFACE_GLASS_MOTION = "surface_glass_motion";
        /** Glass surfaces move exactly as they always have. */
        public static final String GLASS_MOTION_CLASSIC = "classic";
        /** Obsidian-Music's springs: scale and blur settle in, a slower fade, a deeper scrim. */
        public static final String GLASS_MOTION_MIST = "mist";
        public static final String DEFAULT_SURFACE_GLASS_MOTION = GLASS_MOTION_CLASSIC;

        /**
         * The look last saved as the editor's Custom preset, as the preset format's JSON. Written
         * by Done at the Custom stop; the editor no longer reads it when the slider moves to
         * Custom, which starts from the look on screen.
         */
        public static final String KEY_SURFACE_CUSTOM_PRESET = "surface_custom_preset";

        /** A surface follows Global until the user moves that one control. */
        public static final boolean DEFAULT_VALUE_SURFACE_INHERITS_GLOBAL = true;

        /** Set once the one-time inheritance migration has folded the old per-surface values in. */
        public static final String KEY_SURFACE_INHERITANCE_MIGRATED = "surface_inheritance_migrated";

        /**
         * Set once the install has been told apart as new or existing, and given the shipped
         * Docked look or had the pre-shipped one pinned accordingly. Separate from the
         * inheritance marker above: an install can already have folded and still need this.
         */
        public static final String KEY_SHIPPED_SURFACE_DEFAULTS_ADOPTED =
            "shipped_surface_defaults_adopted";

        /**
         * Set once the keyboard-opacity rows detached at the old sentinel default have been
         * relinked to Global. Before the tuned Docked look, {@code 100} on
         * {@link #KEY_IN_APP_KEYBOARD_BACKGROUND_OPACITY} meant "never touched — render the shared
         * dock material", and the inheritance fold turned that sentinel into a detached override.
         * When the default then changed, those installs silently lost the unified
         * dock/keyboard/nav glass sheet.
         */
        public static final String KEY_KEYBOARD_OPACITY_SENTINEL_HEALED =
            "keyboard_opacity_sentinel_healed";

        /**
         * Set once the keyboard's legacy blur and grain keys have been folded into the KEYBOARD
         * slot of the inheritance model (a stored number detaches, {@code -1} follows).
         */
        public static final String KEY_KEYBOARD_GLASS_SLOT_FOLDED = "keyboard_glass_slot_folded";

        /** The pre-tuned-look keyboard-opacity default, which doubled as the "untouched" sentinel. */
        public static final int LEGACY_IN_APP_KEYBOARD_BACKGROUND_OPACITY_SENTINEL = 100;

        /**
         * The old all-or-nothing "match all surfaces" switch. Read once by
         * {@code migrateSurfaceInheritance} to decide whether an upgrading install starts fully
         * linked, but never written again.
         */
        public static final String KEY_SURFACE_TUNING_NORMALIZED = "surface_tuning_normalized";
        public static final boolean DEFAULT_VALUE_SURFACE_TUNING_NORMALIZED = false;

        public static final boolean DEFAULT_VALUE_TERMINAL_BORDER_ENABLED = true;

        /**
         * Stores the user's preferred terminal opacity while wallpaper mode is enabled so it can
         * be restored after temporarily disabling wallpaper.
         */
        public static final String KEY_WALLPAPER_ENABLED_TERMINAL_BACKGROUND_OPACITY =
            "wallpaper_enabled_terminal_background_opacity";

        public static final int DEFAULT_VALUE_WALLPAPER_ENABLED_TERMINAL_BACKGROUND_OPACITY =
            DEFAULT_TERMINAL_BG_OPACITY;

        /**
         * Stores the user's preferred dock opacity while wallpaper mode is enabled so it can be
         * be restored after temporarily disabling wallpaper.
         */
        public static final String KEY_WALLPAPER_ENABLED_APP_BAR_OPACITY =
            "wallpaper_enabled_app_bar_opacity";

        public static final int DEFAULT_VALUE_WALLPAPER_ENABLED_APP_BAR_OPACITY = 43;

        /**
         * Stores the user's preferred dock blur radius while wallpaper mode is enabled so it can
         * be restored after temporarily disabling wallpaper.
         */
        public static final String KEY_WALLPAPER_ENABLED_EXTRAKEYS_BLUR_RADIUS =
            "wallpaper_enabled_extrakeys_blur_radius";

        public static final int DEFAULT_VALUE_WALLPAPER_ENABLED_EXTRAKEYS_BLUR_RADIUS =
            DEFAULT_VALUE_EXTRAKEYS_BLUR_RADIUS;

        /**
         * Stores the system wallpaper id for the last wallpaper set through the in-app picker, so
         * exact dock blur can be used only while that wallpaper is still active.
         */
        public static final String KEY_MANAGED_WALLPAPER_SYSTEM_ID =
            "managed_wallpaper_system_id";

        public static final int DEFAULT_VALUE_MANAGED_WALLPAPER_SYSTEM_ID = -1;

        /**
         * The system's lock wallpaper id right after the launcher's last wallpaper set, so a lock
         * wallpaper set by another app is noticed. 0 or absent means no baseline yet.
         */
        public static final String KEY_MANAGED_WALLPAPER_LOCK_ID =
            "managed_wallpaper_lock_id";

        public static final int DEFAULT_VALUE_MANAGED_WALLPAPER_LOCK_ID = 0;

        /**
         * The Lock wallpaper slot: {@code same_as_home} (default, follows the Home slot),
         * or {@code photo}.
         */
        public static final String KEY_WALLPAPER_LOCK_CHOICE = "wallpaper_lock_choice";
        public static final String VALUE_WALLPAPER_LOCK_SAME_AS_HOME = "same_as_home";
        public static final String VALUE_WALLPAPER_LOCK_PHOTO = "photo";
        public static final String DEFAULT_VALUE_WALLPAPER_LOCK_CHOICE = VALUE_WALLPAPER_LOCK_SAME_AS_HOME;

        /**
         * What moves behind the launcher: {@code ""} (a photo), {@code shader:<id>} (a shader under
         * {@code files/wallpaper/shaders/<id>/}) or {@code video:<name>} (a file under
         * {@code files/wallpaper/video/}). See {@code WallpaperMotion}.
         */
        public static final String KEY_WALLPAPER_MOTION = "wallpaper_motion";
        public static final String DEFAULT_VALUE_WALLPAPER_MOTION = "";

        /**
         * The Layered photo the wallpaper is drawn from: its id under
         * {@code files/wallpaper/layered/<id>/}, meaningful only while {@link #KEY_WALLPAPER_MOTION}
         * is a photo; empty is none. Written and cleared only by {@code LayeredPhotoWallpaper}.
         */
        public static final String KEY_WALLPAPER_LAYERED_PHOTO = "wallpaper_layered_photo";
        public static final String DEFAULT_VALUE_WALLPAPER_LAYERED_PHOTO = "";

        /**
         * Depth effects' look, the launcher's and not one photo's: what stands behind the subject
         * and where, Tilt, its strength and Lock screen, as JSON. Absent until it is first seeded
         * or set. Written and read only by {@code DepthLookStore}.
         */
        public static final String KEY_WALLPAPER_DEPTH_LOOK = "wallpaper_depth_look";

        /**
         * Retired with the AGSL scenes: read once at start by {@code WallpaperMotion.Migration},
         * which clears it and the four keys below. Kept only as names, so an old install's values
         * can be found and removed.
         */
        public static final String KEY_LIVE_WALLPAPER_SCENE = "live_wallpaper_scene";
        public static final String KEY_LIVE_WALLPAPER_SPEED = "live_wallpaper_speed";
        public static final String KEY_LIVE_WALLPAPER_RATE_HZ = "live_wallpaper_rate_hz";
        public static final String KEY_LIVE_WALLPAPER_DENSITY = "live_wallpaper_density";
        public static final String KEY_LIVE_WALLPAPER_PALETTE = "live_wallpaper_palette";

        /**
         * The launcher wears a picture of its own: the managed exact copy, set from the picker
         * while the launcher was not the home app, which Android's home and lock screens never got.
         * While it is set (and the copy is on disk) the launcher draws that copy itself and the
         * glass treats it as the managed wallpaper, whatever Android shows.
         */
        public static final String KEY_WALLPAPER_APP_ONLY = "wallpaper_app_only";
        public static final boolean DEFAULT_VALUE_WALLPAPER_APP_ONLY = false;

        /**
         * The Material seed colour taken from the app-only picture when it was set, so the theme
         * can wear the picture's colours without decoding it at activity creation. 0 means none
         * could be taken. Only meaningful while {@link #KEY_WALLPAPER_APP_ONLY_SEED_STAMP} matches
         * the exact copy on disk.
         */
        public static final String KEY_WALLPAPER_APP_ONLY_SEED = "wallpaper_app_only_seed";
        public static final int DEFAULT_VALUE_WALLPAPER_APP_ONLY_SEED = 0;

        /**
         * The exact copy the seed above was taken from, as its {@code lastModified()} and
         * {@code length()} folded together; 0 when no seed was ever taken.
         */
        public static final String KEY_WALLPAPER_APP_ONLY_SEED_STAMP = "wallpaper_app_only_seed_stamp";
        public static final long DEFAULT_VALUE_WALLPAPER_APP_ONLY_SEED_STAMP = 0L;

        /**
         * The picker's "Also set as phone wallpaper", remembered. Offered only while the launcher
         * is not the home app; ticked, a pick goes to Android's wallpapers as well.
         */
        public static final String KEY_WALLPAPER_ALSO_SET_PHONE = "wallpaper_also_set_phone";
        public static final boolean DEFAULT_VALUE_WALLPAPER_ALSO_SET_PHONE = false;
        
        /**
         * Defines the key for whether terminal colors should follow Material dynamic colors.
         */
        public static final String KEY_TERMINAL_DYNAMIC_COLORS_ENABLED = "terminal_dynamic_colors_enabled";

        public static final boolean DEFAULT_VALUE_TERMINAL_DYNAMIC_COLORS_ENABLED = true;

        /** Whether motion events are logged (tag TermuxMotion and the in-memory ring buffer). */
        public static final String KEY_MOTION_LOG_ENABLED = "motion_log_enabled";

        public static final boolean DEFAULT_VALUE_MOTION_LOG_ENABLED = false;

        /** How v1's Home page bar drew its glass; the upgrade drops it. */
        public static final String KEY_PAGE_BAR_GLASS_STYLE = "page_bar_glass_style";

        /*
         * There is no key for the launcher chrome's colour source any more. It was a second name
         * for a decision the wallpaper-colours switch already makes, and the two could disagree —
         * chrome on the scheme with the terminal on the wallpaper, or the reverse. The chrome now
         * follows {@link #KEY_TERMINAL_DYNAMIC_COLORS_ENABLED}: off means both take the scheme in
         * ~/.termux/colors.properties. A stored "ui_color_source" from an older build is ignored.
         */

        /** Contrast profile for wallpaper-derived terminal colors. */
        public static final String KEY_TERMINAL_CONTRAST_LEVEL = "terminal_contrast_level";

        public static final String DEFAULT_VALUE_TERMINAL_CONTRAST_LEVEL = "default";

        /** Whether each glass item measures the wallpaper behind itself instead of the one measurement of the whole picture (#297). */
        public static final String KEY_ADAPTIVE_LEGIBILITY = "adaptive_legibility";

        public static final boolean DEFAULT_VALUE_ADAPTIVE_LEGIBILITY = false;

        /**
         * Defines the key for which shipped theme templates the user has turned on, as a set of
         * template ids. Templates the user drops into ~/.termux/theme-templates are not listed here:
         * they apply because they are there.
         */
        public static final String KEY_THEME_TEMPLATES_ENABLED = "theme_templates_enabled";

        /**
         * Defines the key for whether the system wallpaper should be used.
         */
        public static final String KEY_USE_SYSTEM_WALLPAPER = "use_system_wallpaper";

        public static final boolean DEFAULT_VALUE_USE_SYSTEM_WALLPAPER = true;

        /**
         * Defines the key for whether a managed wallpaper pans as the places slide (parallax). Only
         * a wallpaper set through the launcher's own picker can pan, and only in portrait; the
         * system's reduce-motion setting turns it off regardless.
         */
        public static final String KEY_WALLPAPER_PARALLAX = "wallpaper_parallax";

        public static final boolean DEFAULT_VALUE_WALLPAPER_PARALLAX = true;

        /**
         * Defines the key for whether the wallpaper-read storage permission prompt has been shown.
         * Asked at most once, and only after a wallpaper read actually failed.
         */
        public static final String KEY_WALLPAPER_READ_PERMISSION_PROMPTED =
            "wallpaper_read_permission_prompted";

        public static final boolean DEFAULT_VALUE_WALLPAPER_READ_PERMISSION_PROMPTED = false;

        /**
         * Defines the key for whether the first-run "turn on the Linux display" prompt has been
         * shown. Asked at most once, on the first-launch chain only.
         */
        public static final String KEY_DISPLAY_ENABLE_PROMPTED =
            "display_enable_prompted";

        public static final boolean DEFAULT_VALUE_DISPLAY_ENABLE_PROMPTED = false;

        /**
         * Whether the first-run permission chain (wallpaper, display, weather) has run to its end
         * once. It runs on the first launch only; everything it asks is reachable from Settings.
         */
        public static final String KEY_FIRST_RUN_CHAIN_DONE = "first_run_chain_done";

        public static final boolean DEFAULT_VALUE_FIRST_RUN_CHAIN_DONE = false;

        /**
         * Whether the first-run permissions card has been shown and answered. An install that
         * already went through the old chain of dialogs sees the card once, and only while
         * something on it is still ungranted; after Continue it is never offered again.
         */
        public static final String KEY_FIRST_RUN_PERMISSIONS_CARD_SEEN =
            "first_run_permissions_card_seen";

        public static final boolean DEFAULT_VALUE_FIRST_RUN_PERMISSIONS_CARD_SEEN = false;

        /**
         * The version of the first-boot tour the user has been through, or 0. Versioned rather
         * than a flag so a later run can be offered to someone who saw an earlier one; an install
         * that already has a launcher on it is never shown a run it did not opt into.
         */
        /**
         * Whether the one-time card asking whether to take this release's key row has been
         * answered. The trailing number is this release's asking: a later release that wants to
         * ask again bumps it, and everyone is offered the new row once more.
         */
        public static final String KEY_EXTRA_KEYS_DEFAULT_OFFERED = "extra_keys_default_offered_1";

        public static final boolean DEFAULT_VALUE_EXTRA_KEYS_DEFAULT_OFFERED = false;

        /**
         * The key row the user had before they accepted this release's row, one entry per toolbar
         * page, so the editor can offer it back as a preset. Empty until the card is accepted; it
         * survives applying the preset, which only fills the editor's draft.
         */
        public static final String[] KEY_PREVIOUS_EXTRA_KEYS = {
            "previous_extra_keys",
            "previous_extra_keys_2",
        };

        public static final String DEFAULT_VALUE_PREVIOUS_EXTRA_KEYS = "";

        public static final String KEY_FIRST_BOOT_TOUR_COMPLETED_VERSION =
            "first_boot_tour_completed_version";
        public static final int DEFAULT_FIRST_BOOT_TOUR_COMPLETED_VERSION = 0;

        /** The setup wizard version the user has finished or skipped, or 0 for never. */
        public static final String KEY_SETUP_WIZARD_VERSION = "setup_wizard_version";
        public static final int DEFAULT_SETUP_WIZARD_VERSION = 0;

        /** Whether the Appearance editor's "theme, colours and glass" hint has been dismissed. */
        public static final String KEY_APPEARANCE_THEME_HINT_SEEN = "first_run_appearance_theme_hint_seen";
        public static final boolean DEFAULT_APPEARANCE_THEME_HINT_SEEN = false;
    }

    /**
     * Termux:API app constants.
     */
    public static final class TERMUX_API_APP {

        /**
         * Defines the key for current log level.
         */
        public static final String KEY_LOG_LEVEL = "log_level";

        /**
         * Defines the key for last used PendingIntent request code.
         */
        public static final String KEY_LAST_PENDING_INTENT_REQUEST_CODE = "last_pending_intent_request_code";

        public static final int DEFAULT_VALUE_KEY_LAST_PENDING_INTENT_REQUEST_CODE = 0;
    }

}
