package com.termux.app.upgrade;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.leader.LeaderChordSettingAdapter;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.settings.DockLayoutSettingsAdapter;
import com.termux.app.settings.LayoutSettingsAdapter;
import com.termux.app.settings.EffectsPresetAdapter;
import com.termux.app.settings.StartInAdapter;
import com.termux.app.settings.UseAsAdapter;
import com.termux.app.surfaces.AppearanceReset;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.registry.FontSizeSettingsAdapter;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * What the upgrade from v1 to Trmx does with each stored setting ({@link TrmxUpgradePlan}): every
 * key and every registry id v1 knows has a fate here, and {@code TrmxUpgradeFatesTest} fails on
 * one that has none, so a ticket that adds a key decides its fate.
 *
 * <ul>
 *   <li>{@link Fate#CARRY}: a behaviour setting that still has a row in Trmx (keyboard, terminal,
 *   Linux apps, the Assistant, notification history, permissions, Home's icons and pinned apps),
 *   the wallpaper, and every one-time marker. Its v1 value stays.</li>
 *   <li>{@link Fate#DROP}: a setting whose row retires in Trmx. Removed.</li>
 *   <li>{@link Fate#FRESH}: the look and the layout (what the Appearance editor owns, the dock,
 *   the status bar, panes, sessions) and Trmx's own look ({@code terl.look.*}). Removed, so
 *   Trmx's defaults show.</li>
 * </ul>
 *
 * <p>A key named below wins over its family: the status bar's chips and the dock style are in
 * the Appearance editor's set, but their rows retire, so they are {@link Fate#DROP}.
 */
public final class TrmxUpgradeFates {

    private TrmxUpgradeFates() {}

    public enum Fate { CARRY, DROP, FRESH }

    // SETTINGS first: the keys' table reads it.
    private static final Map<String, Fate> SETTINGS = settings();
    private static final Map<String, Fate> KEYS = keys();

    /**
     * The fate of a stored preference key: the key's own entry, else its family (Trmx's look,
     * then the Appearance editor's set), else {@code null} for a key v1 does not name, which the
     * upgrade leaves alone.
     */
    @Nullable
    public static Fate ofKey(@NonNull String key) {
        Fate named = KEYS.get(key);
        if (named != null) return named;
        if (key.startsWith(StoredTrmxLookStore.PREFIX)) return Fate.FRESH;
        if (AppearanceReset.isAppearanceKey(key)) return Fate.FRESH;
        if (key.startsWith(com.termux.app.x11.X11AppSettingsStore.PREFS_KEY_OPACITY_PREFIX)) return Fate.FRESH;
        return null;
    }

    /**
     * The fate of a registry id ({@code launcherctl config}): its own entry, else its adapter's
     * family (the look grid's {@code look.*}, the layouts' {@code layout.*}), else {@code null}.
     */
    @Nullable
    public static Fate ofSetting(@NonNull String id) {
        Fate named = SETTINGS.get(id);
        if (named != null) return named;
        // The Dock layouts (ADR 0051) are new under Trmx: v1 holds none, so there is nothing to remove.
        if (DockLayoutSettingsAdapter.claims(id)) return Fate.CARRY;
        if (id.equals("look") || id.startsWith("look.") || id.startsWith(LayoutSettingsAdapter.PREFIX)) return Fate.FRESH;
        return null;
    }

    /** Whether the upgrade removes {@code key}. */
    public static boolean removes(@NonNull String key) {
        Fate fate = ofKey(key);
        return fate == Fate.DROP || fate == Fate.FRESH;
    }

    @NonNull
    private static Map<String, Fate> settings() {
        Map<String, Fate> m = new HashMap<>();
        // termux.properties lives in $HOME, which the upgrade never touches.
        m.put(SettingDeclarations.THEME_MODE.id, Fate.CARRY);
        m.put(SettingDeclarations.TERMINAL_SCROLLBACK.id, Fate.CARRY);
        m.put(SettingDeclarations.TERMINAL_BELL.id, Fate.CARRY);
        m.put(SettingDeclarations.TERMINAL_CURSOR_STYLE.id, Fate.CARRY);
        m.put(SettingDeclarations.TERMINAL_CURSOR_BLINK.id, Fate.CARRY);
        m.put(SettingDeclarations.TERMINAL_CURSOR_ANIMATION.id, Fate.CARRY);
        m.put(SettingDeclarations.TERMINAL_CURSOR_COMMANDS.id, Fate.CARRY);
        // The colour scheme: Wallpaper colours (a preference) or colors.properties (in $HOME).
        m.put(com.termux.app.settings.TerminalColoursAdapter.ID, Fate.CARRY);
        // The Appearance editor's values, owned by edit mode in Trmx: start fresh.
        m.put(SettingDeclarations.TERMINAL_CONTRAST.id, Fate.FRESH);
        m.put(SettingDeclarations.CURSOR_TRAIL.id, Fate.FRESH);
        m.put(SettingDeclarations.TERMINAL_EFFECT.id, Fate.FRESH);
        m.put(SettingDeclarations.TERMINAL_CONTROL_STYLE.id, Fate.FRESH);
        m.put(SettingDeclarations.TERMINAL_EFFECT_STRENGTH.id, Fate.FRESH);
        m.put(SettingDeclarations.TERMINAL_EFFECT_CURVE.id, Fate.FRESH);
        m.put(SettingDeclarations.TERMINAL_EFFECT_ASSISTANT.id, Fate.FRESH);
        m.put(SettingDeclarations.TERMINAL_SCREEN_EVENTS.id, Fate.FRESH);
        m.put(SettingDeclarations.TERMINAL_EFFECT_COMPOSITE.id, Fate.FRESH);
        m.put(SettingDeclarations.TERMINAL_ADAPTIVE_LEGIBILITY.id, Fate.FRESH);
        m.put(com.termux.app.settings.KeySpacingAdapter.ID, Fate.FRESH);
        m.put(FontSizeSettingsAdapter.FONT_SIZE, Fate.FRESH);
        m.put(FontSizeSettingsAdapter.COMPACT_FONT_SIZE, Fate.FRESH);
        m.put(FontSizeSettingsAdapter.SCRATCHPAD_FONT_SIZE, Fate.FRESH);
        // Motion, battery and glass behaviour.
        m.put(SettingDeclarations.ANIMATION_SPEED.id, Fate.CARRY);
        m.put(SettingDeclarations.IDLE_ANIMATIONS.id, Fate.CARRY);
        m.put(SettingDeclarations.IDLE_TEAR_RATE.id, Fate.CARRY);
        m.put(SettingDeclarations.WALLPAPER_PARALLAX.id, Fate.CARRY);
        m.put(SettingDeclarations.REDUCE_IDLE.id, Fate.CARRY);
        m.put(SettingDeclarations.VIBRATION.id, Fate.CARRY);
        m.put(SettingDeclarations.LAUNCHER_VIBRATION.id, Fate.CARRY);
        m.put(SettingDeclarations.SHOW_IN_RECENTS.id, Fate.CARRY);
        m.put(SettingDeclarations.SOUND.id, Fate.CARRY);
        m.put(SettingDeclarations.MEDIA_CONTROLS.id, Fate.CARRY);
        m.put(SettingDeclarations.GLASS_REFRACTION.id, Fate.CARRY);
        m.put(com.termux.app.settings.LiveBlurSettingAdapter.ID, Fate.CARRY);
        m.put(EffectsPresetAdapter.ID, Fate.CARRY);
        // Home, the drawer and notifications.
        m.put(SettingDeclarations.NOTIFICATION_DOTS.id, Fate.CARRY);
        m.put(SettingDeclarations.DRAWER_SEARCH_ON_OPEN.id, Fate.CARRY);
        // App search's two rows (Workspace › Search) kept their v1 keys.
        m.put(SettingDeclarations.OPEN_ONLY_MATCH.id, Fate.CARRY);
        m.put(SettingDeclarations.PALETTE_GLANCE.id, Fate.CARRY);
        m.put(com.termux.app.settings.SearchPrefixSettingAdapter.ID, Fate.CARRY);
        m.put(SettingDeclarations.SEARCH_PREFIX_ENABLED.id, Fate.CARRY);
        m.put(UseAsAdapter.ID, Fate.CARRY);
        m.put(StartInAdapter.ID, Fate.CARRY);
        // Terminals, Linux apps, the camera cutout, the keyboard, keys.
        m.put(SettingDeclarations.TERMINAL_CORE.id, Fate.CARRY);
        m.put(SettingDeclarations.LINUX_DISPLAY_SERVER.id, Fate.CARRY);
        m.put(SettingDeclarations.LINUX_APPS_ALONE.id, Fate.CARRY);
        m.put(SettingDeclarations.CUTOUT_MODE.id, Fate.CARRY);
        m.put(SettingDeclarations.CUTOUT_INSET.id, Fate.CARRY);
        m.put(SettingDeclarations.KEYBOARD_KEY_SOUND.id, Fate.CARRY);
        m.put(SettingDeclarations.KEYBOARD_KEY_POPUP.id, Fate.CARRY);
        m.put(SettingDeclarations.KEYBOARD_HAPTICS.id, Fate.CARRY);
        m.put(SettingDeclarations.TRMX_DRAWER_TOOL.id, Fate.CARRY);
        m.put(SettingDeclarations.BAR_RAIL_SIDE.id, Fate.CARRY);
        m.put(SettingDeclarations.BAR_RAIL_SIZE.id, Fate.CARRY);
        m.put(SettingDeclarations.BAR_READING.id, Fate.CARRY);
        // The Dock card's own behaviour (#492, #493, #501) is Trmx's, kept as bar.* always is.
        m.put(SettingDeclarations.BAR_SHOW_CPU.id, Fate.CARRY);
        m.put(SettingDeclarations.BAR_SHOW_RAM.id, Fate.CARRY);
        m.put(SettingDeclarations.BAR_SHOW_BATTERY.id, Fate.CARRY);
        m.put(SettingDeclarations.BAR_SHOW_WEATHER.id, Fate.CARRY);
        m.put(SettingDeclarations.BAR_SHOW_MEDIA.id, Fate.CARRY);
        m.put(SettingDeclarations.BAR_APPS_PER_PAGE.id, Fate.CARRY);
        m.put(SettingDeclarations.BAR_APP_ICON_SIZE.id, Fate.CARRY);
        m.put(SettingDeclarations.BAR_APP_GAP.id, Fate.CARRY);
        m.put(SettingDeclarations.DOCK_HINTS.id, Fate.CARRY);
        m.put(SettingDeclarations.DOCK_NAMES.id, Fate.CARRY);
        m.put(SettingDeclarations.DOCK_SWIPE_NAVIGATES.id, Fate.CARRY);
        m.put(SettingDeclarations.DOCK_SWIPE_DIRECTION.id, Fate.CARRY);
        m.put(SettingDeclarations.BAR_STATUS_PLACE.id, Fate.CARRY);
        // Home's icons and labels: behaviour of Home's grid with a row in Settings › Home, carried.
        m.put(SettingDeclarations.HOME_LABELS.id, Fate.CARRY);
        m.put(SettingDeclarations.HOME_LABEL_SIZE.id, Fate.CARRY);
        m.put(SettingDeclarations.HOME_LABEL_SHADOW.id, Fate.CARRY);
        m.put(SettingDeclarations.HOME_LABEL_TWO_LINES.id, Fate.CARRY);
        m.put(SettingDeclarations.HOME_FOLDERS.id, Fate.CARRY);
        // The numerals start at Trmx's default as the widgets' looks do (their key is the look's).
        m.put(SettingDeclarations.HOME_NUMERALS.id, Fate.FRESH);
        // Pane looks (#423) are look values: fresh with the Trmx look.
        m.put(SettingDeclarations.WINDOWS_GAP.id, Fate.FRESH);
        m.put(SettingDeclarations.WINDOWS_TILE_GAP.id, Fate.FRESH);
        m.put(SettingDeclarations.WINDOWS_CORNERS.id, Fate.FRESH);
        m.put(SettingDeclarations.KEYBOARD_KEY_CORNERS.id, Fate.FRESH);
        m.put(SettingDeclarations.WINDOWS_TITLE_BAR.id, Fate.FRESH);
        // New with bare single windows: an existing install is pinned framed by PaneLookPin.
        m.put(SettingDeclarations.WINDOWS_FRAME_SINGLE_PANE.id, Fate.FRESH);
        m.put(SettingDeclarations.WINDOWS_FRAME_SINGLE_DISPLAY.id, Fate.FRESH);
        m.put(SettingDeclarations.WINDOWS_RIM.id, Fate.FRESH);
        m.put(SettingDeclarations.WINDOWS_RIM_COLOUR.id, Fate.FRESH);
        m.put(SettingDeclarations.WINDOWS_UNFOCUSED_DIM.id, Fate.FRESH);
        m.put(SettingDeclarations.LINUX_OPACITY.id, Fate.FRESH);
        // What the keyboard does to the panes (#487) is Trmx's own behaviour, as the AI page is.
        m.put(SettingDeclarations.WINDOWS_KEYBOARD.id, Fate.CARRY);
        // Where the Workspaces stand against Home is Trmx's own behaviour.
        m.put(SettingDeclarations.WORKSPACES_PLACE.id, Fate.FRESH);
        // The Dock clock's face is new with sized Dock items.
        m.put(SettingDeclarations.DOCK_CLOCK_FACE.id, Fate.FRESH);
        m.put(SettingDeclarations.DOCK_NAVIGATION_LOOK.id, Fate.FRESH);
        m.put(SettingDeclarations.KEYBOARD_LAYOUT.id, Fate.CARRY);
        m.put(SettingDeclarations.KEYS_LEADER.id, Fate.CARRY);
        m.put(LeaderChordSettingAdapter.ID, Fate.CARRY);
        // Settings by place (round 3): the AI page is Trmx's own; monochrome icons and the
        // keyboard choice carry, as their keys always did.
        m.put(SettingDeclarations.HOME_AI_PAGE.id, Fate.CARRY);
        m.put(SettingDeclarations.HOME_LOCK_LAYOUT.id, Fate.CARRY);
        // The Assistant's agent is new with Trmx: v1 holds none of these.
        m.put(SettingDeclarations.ASSISTANT_ASK_BEFORE.id, Fate.CARRY);
        m.put(SettingDeclarations.ASSISTANT_MOODS.id, Fate.CARRY);
        m.put(SettingDeclarations.ASSISTANT_TEMPERATURE.id, Fate.CARRY);
        m.put(SettingDeclarations.ASSISTANT_THINKING.id, Fate.CARRY);
        m.put(SettingDeclarations.ASSISTANT_CONTEXT_WINDOW.id, Fate.CARRY);
        m.put(SettingDeclarations.ASSISTANT_SUMMARISE.id, Fate.CARRY);
        m.put(SettingDeclarations.ASSISTANT_SUMMARISE_AT.id, Fate.CARRY);
        m.put(SettingDeclarations.HOME_MONOCHROME_ICONS.id, Fate.CARRY);
        m.put(com.termux.app.settings.InputMethodAdapter.ID, Fate.CARRY);
        // Rows that retire in Trmx (#453's list).
        m.put(SettingDeclarations.DOCK_STYLE.id, Fate.DROP);
        m.put(SettingDeclarations.STATUS_BATTERY.id, Fate.DROP);
        m.put(SettingDeclarations.STATUS_MEDIA.id, Fate.DROP);
        m.put(SettingDeclarations.STATUS_WEATHER.id, Fate.DROP);
        m.put(SettingDeclarations.STATUS_CLOCK_AM_PM.id, Fate.DROP);
        m.put(SettingDeclarations.NOTIFICATION_BADGE_STYLE.id, Fate.DROP);
        m.put(SettingDeclarations.QUICK_REPLY_SWIPE.id, Fate.DROP);
        return Collections.unmodifiableMap(m);
    }

    @NonNull
    private static Map<String, Fate> keys() {
        Map<String, Fate> m = new HashMap<>();
        // A declaration's key has its declaration's fate.
        for (SettingDeclaration each : SettingDeclarations.ALL) {
            Fate fate = SETTINGS.get(each.id);
            if (fate != null && each.store == SettingDeclaration.Store.APP_PREFERENCES)
                m.put(each.key, fate);
        }
        m.put(LeaderChordSettingAdapter.KEY, Fate.CARRY);
        // The pre-releases' switch for Trmx: nothing follows it now.
        m.put(TERMUX_APP.KEY_TRMX_DESKTOP, Fate.DROP);
        m.put(com.termux.app.settings.SearchPrefixSettingAdapter.KEY, Fate.CARRY);
        // Home's A–Z edge retired into the layout's A-Z item; a v1 value never reaches the migration.
        m.put(TERMUX_APP.KEY_TRMX_HOME_AZ_EDGE, Fate.FRESH);
        // Home's Wallpaper tint is Trmx's own look, as the Workspaces' is: Trmx's default shows.
        m.put(TERMUX_APP.KEY_HOME_WALLPAPER_DIM, Fate.FRESH);
        // The Docks drawn for a new install's look come with it.
        m.put(TERMUX_APP.KEY_TRMX_DOCK_SETS_SHIPPED, Fate.FRESH);
        // The drawer's Remember position and Start in the lower half went with their code.
        m.put("app_launcher_drawer_remember_position", Fate.DROP);
        m.put("app_launcher_drawer_lower_start", Fate.DROP);
        // The control bar's own margin retired into the one Margin, the windows' Gap (#499).
        m.put(TERMUX_APP.KEY_TRMX_BAR_MARGIN, Fate.DROP);
        // The Dock's Reflection knob retired: the reflection is always at full strength (2026-12-11).
        m.put("dock_peek_reflection", Fate.DROP);
        // The status items' Minimal look retired: they draw Classic only (2026-12-12).
        m.put("terl_bar_status_style", Fate.DROP);
        // Home's page transition and the indicators' percentages went with their ids (2026-12-28).
        m.put("app_launcher_home_page_transition", Fate.DROP);
        m.put("terl_bar_reading_detail", Fate.DROP);
        // The old extra keys row: still read to tell an upgraded user where the keys went.
        carry(m, TERMUX_APP.KEY_TRMX_EXTRA_KEYS);
        // Live blur answers through its adapter now (its default follows the phone); a choice the
        // user made in v1 is carried, as its registry id is.
        carry(m, TERMUX_APP.KEY_LIVE_BLUR);
        // The control bar's tools per place (#452): Trmx's own, kept through the upgrade.
        carry(m, TERMUX_APP.KEY_TRMX_BAR_TOOLS_HOME, TERMUX_APP.KEY_TRMX_BAR_TOOLS_TERMINAL,
            TERMUX_APP.KEY_TRMX_BAR_TOOLS_LINUX);
        // The first-run hints already seen stay seen.
        carry(m, TERMUX_APP.KEY_TRMX_TIPS_DONE, TERMUX_APP.KEY_TRMX_DOCK_CUES_SHOWN);
        // Where status stood before Hidden (#492) goes with where it stands.
        carry(m, TERMUX_APP.KEY_TRMX_BAR_STATUS_LAST);
        // The AI page's one-time tip, once shown, stays shown.
        carry(m, TERMUX_APP.KEY_TRMX_AI_PAGE_NUDGED);
        carry(m, TERMUX_APP.KEY_ASSISTANT_INSTRUCTIONS);
        // The new default Docks, once adopted, are not adopted again.
        carry(m, TERMUX_APP.KEY_TRMX_DOCK_SETS, TERMUX_APP.KEY_TRMX_DOCK_AZ_MIGRATED);
        // Wallpaper colours, the keyboard's theme and its per-key colours (its typeface, the
        // font path, is carried below): in the Appearance editor's set, but Trmx keeps them.
        carry(m, TERMUX_APP.KEY_TERMINAL_DYNAMIC_COLORS_ENABLED, TERMUX_APP.KEY_IN_APP_KEYBOARD_THEME,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_COLOR_SCHEME);
        // Fold panes into tabs.
        carry(m, TERMUX_APP.KEY_TRMX_WINDOWS_FOLD_TABS);

        carry(m,
            // The keyboard: on or off, layouts, extra keys, key edits, font, typing, voice input.
            TERMUX_APP.KEY_IN_APP_KEYBOARD_ENABLED, TERMUX_APP.KEY_IN_APP_KEYBOARD_ACTIVE_LAYOUT,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_LAYOUTS, TERMUX_APP.KEY_IN_APP_KEYBOARD_EXTRA_KEYS,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_EDITS,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_FONT_PATH, TERMUX_APP.KEY_IN_APP_KEYBOARD_TAP_CORRECTION,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_BOTTOM_PADDING, TERMUX_APP.KEY_KEYBOARD_TURNED_OFF,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_ENGINE, TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_LANGUAGE,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_MIC_SENSITIVITY,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_PAUSE_MS, TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_POLISH,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_POLISH_LEVEL,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_POLISH_MODEL,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_SILENCE_TIMEOUT_MS,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_SOUNDS, TERMUX_APP.KEY_SOFT_KEYBOARD_ENABLED,
            TERMUX_APP.KEY_SOFT_KEYBOARD_ENABLED_ONLY_IF_NO_HARDWARE,
            TERMUX_APP.KEY_PASS_CTRL_SPACE_TO_ANDROID, TERMUX_APP.KEY_SHOW_TERMINAL_TOOLBAR,
            // The terminal: clipboard, margins, logging, the session counters.
            TERMUX_APP.KEY_TERMINAL_CLIPBOARD_CLEANUP, TERMUX_APP.KEY_TERMINAL_CLIPBOARD_READ_ALWAYS,
            TERMUX_APP.KEY_TERMINAL_OSC52_CLIPBOARD_READ_ENABLED,
            TERMUX_APP.KEY_TERMINAL_MARGIN_ADJUSTMENT, TERMUX_APP.KEY_TERMINAL_VIEW_KEY_LOGGING_ENABLED,
            TERMUX_APP.KEY_TERMINAL_SESSION_NUMBER_SINCE_BOOT, TERMUX_APP.KEY_APP_SHELL_NUMBER_SINCE_BOOT,
            TERMUX_APP.KEY_THEME_TEMPLATES_ENABLED,
            // Linux apps.
            TERMUX_APP.KEY_X11_ANDROID_KEYBOARD, TERMUX_APP.KEY_X11_DISPLAY_AUTOSTART,
            TERMUX_APP.KEY_X11_DISPLAY_COMMAND, TERMUX_APP.KEY_X11_DISPLAY_DPI,
            TERMUX_APP.KEY_X11_DISPLAY_ENABLED, TERMUX_APP.KEY_X11_DRAWER_APPS,
            TERMUX_APP.KEY_X11_EXTRA_KEYS_SIDE, TERMUX_APP.KEY_X11_FORCE_BGRA,
            TERMUX_APP.KEY_X11_KEYBOARD_FOLLOWS_TEXT, TERMUX_APP.KEY_X11_KEYBOARD_SHOWN,
            TERMUX_APP.KEY_X11_LEGACY_DRAWING, TERMUX_APP.KEY_X11_RUNTIME_BADGE,
            TERMUX_APP.KEY_X11_SET_DISPLAY_ENV, TERMUX_APP.KEY_X11_START_WITH,
            TERMUX_APP.KEY_X11_START_WITH_COMMAND, TERMUX_APP.KEY_X11_WINDOW_MANAGER,
            TERMUX_APP.KEY_LAUNCHER_SOUND, TERMUX_APP.KEY_LAUNCHER_MEDIA_CONTROLS,
            // Notifications and their history.
            TERMUX_APP.KEY_APP_NOTIFICATION_HISTORY_MASK_CODES,
            TERMUX_APP.KEY_APP_NOTIFICATION_HISTORY_PACKAGES,
            TERMUX_APP.KEY_APP_NOTIFICATION_HISTORY_RETENTION_DAYS,
            TERMUX_APP.KEY_LAST_NOTIFICATION_ID,
            TERMUX_APP.KEY_CRASH_REPORT_NOTIFICATIONS_ENABLED,
            TERMUX_APP.KEY_PLUGIN_ERROR_NOTIFICATIONS_ENABLED,
            // Permissions and the system.
            TERMUX_APP.KEY_LAUNCHERCTL_ROOT_REBOOT, TERMUX_APP.KEY_ACTIVITY_FINISH_REMOVE_TASK,
            TERMUX_APP.KEY_SHOW_IN_RECENTS_WHEN_NOT_DEFAULT, TERMUX_APP.KEY_KEEP_SCREEN_ON,
            TERMUX_APP.KEY_LOG_LEVEL, TERMUX_APP.KEY_MOTION_LOG_ENABLED,
            TERMUX_APP.KEY_APP_HAPTICS_ENABLED, TERMUX_APP.KEY_APP_LAUNCHER_ROW_HAPTICS,
            TERMUX_APP.KEY_LOW_MEMORY_PRESET,
            TERMUX_APP.KEY_LOW_MEMORY_PRESET_SNAPSHOT, TERMUX_APP.KEY_APP_LAUNCHER_ANIMATIONS_ENABLED,
            TERMUX_APP.KEY_APP_LAUNCHER_ANIMATION_SAFE_MODE, TERMUX_APP.KEY_USE_AS,
            // Start in (ADR 0051): a v1 start in the terminal stays a Workspace start.
            TERMUX_APP.KEY_LAUNCHER_START_IN,
            // Home's icons, pinned apps, widgets' grid, the drawer and search.
            TERMUX_APP.KEY_APP_LAUNCHER_PINNED_ITEMS_V2,
            TERMUX_APP.KEY_APP_LAUNCHER_PINNED_ITEMS_SCHEMA_VERSION,
            TERMUX_APP.KEY_APP_LAUNCHER_DEFAULT_BUTTONS, TERMUX_APP.KEY_APP_LAUNCHER_ICON_PACK_PACKAGE,
            TERMUX_APP.KEY_APP_LAUNCHER_PINNED_ICON_PACK_PACKAGE,
            TERMUX_APP.KEY_APP_LAUNCHER_ICON_PACK_PINNED_ONLY, TERMUX_APP.KEY_APP_LAUNCHER_BW_ICONS,
            TERMUX_APP.KEY_APP_LAUNCHER_DISPLAY_APP_NAMES,
            TERMUX_APP.KEY_APP_LAUNCHER_WIDGET_GRID_COLUMNS,
            TERMUX_APP.KEY_APP_LAUNCHER_WIDGET_GRID_ROWS, TERMUX_APP.KEY_HOME_PALETTE_GESTURE,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_COLUMNS, TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_ROWS,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_ICON_SIZE, TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_SECTION,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_VIEW_TYPE,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_VIEW_TYPE_PINNED,
            TERMUX_APP.KEY_TRMX_DOCK_NAMES_PINNED, TERMUX_APP.KEY_LINUX_APPS_ALONE_PINNED,
            TERMUX_APP.KEY_TERMINAL_RETRO_ASSISTANT_PINNED,
            TERMUX_APP.KEY_LINUX_DISPLAY_BACKEND_KEPT,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_SEARCH_BOTTOM,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_SEARCH_BOTTOM_FORGOTTEN,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_SEARCH_ANDROID_KEYBOARD,
            TERMUX_APP.KEY_APP_LAUNCHER_INPUT_CHAR, TERMUX_APP.KEY_WEB_SEARCH_ENGINE,
            TERMUX_APP.KEY_WEB_SEARCH_CUSTOM_URL, TERMUX_APP.KEY_WALL_LAST_PAGE,
            // Where the weather is for (the weather moves to Home's widget).
            TERMUX_APP.KEY_STATUS_WIDGET_WEATHER_LOCATION,
            TERMUX_APP.KEY_STATUS_WIDGET_WEATHER_LOCATION_COORDS,
            // The wallpaper itself (the Appearance reset keeps it too).
            TERMUX_APP.KEY_USE_SYSTEM_WALLPAPER, TERMUX_APP.KEY_WALLPAPER_ALSO_SET_PHONE,
            TERMUX_APP.KEY_WALLPAPER_APP_ONLY, TERMUX_APP.KEY_WALLPAPER_APP_ONLY_SEED,
            TERMUX_APP.KEY_WALLPAPER_APP_ONLY_SEED_STAMP, TERMUX_APP.KEY_WALLPAPER_LOCK_CHOICE,
            TERMUX_APP.KEY_WALLPAPER_MOTION, TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO,
            TERMUX_APP.KEY_WALLPAPER_DEPTH_LOOK,
            TERMUX_APP.KEY_MANAGED_WALLPAPER_LOCK_ID,
            TERMUX_APP.KEY_MANAGED_WALLPAPER_SYSTEM_ID, TERMUX_APP.KEY_LIVE_WALLPAPER_DENSITY,
            TERMUX_APP.KEY_LIVE_WALLPAPER_PALETTE, TERMUX_APP.KEY_LIVE_WALLPAPER_RATE_HZ,
            TERMUX_APP.KEY_LIVE_WALLPAPER_SCENE, TERMUX_APP.KEY_LIVE_WALLPAPER_SPEED,
            // One-time markers and first-run flags: what they guard has already happened.
            TERMUX_APP.KEY_TERMINAL_MARGIN_ADJUSTMENT_DEFAULT_MIGRATION_DONE,
            TERMUX_APP.KEY_STATUS_BAR_CUTOUT_MIGRATED, TERMUX_APP.KEY_WALL_MIGRATION_VERSION,
            TERMUX_APP.KEY_KEYBOARD_OPACITY_SENTINEL_HEALED, TERMUX_APP.KEY_X11_DEFAULTS_APPLIED,
            TERMUX_APP.KEY_TRMX_WINDOW_LOOK_PINNED, TERMUX_APP.KEY_TRMX_FRAME_SINGLE_PANE_PINNED,
            TERMUX_APP.KEY_TRMX_FRAME_SINGLE_DISPLAY_PINNED,
            TERMUX_APP.KEY_TRMX_WINDOWS_RIM_FOLDED,
            TERMUX_APP.KEY_OLD_SHAPE_KEYS_DROPPED,
            TERMUX_APP.KEY_DISPLAY_ENABLE_PROMPTED, TERMUX_APP.KEY_WALLPAPER_READ_PERMISSION_PROMPTED,
            TERMUX_APP.KEY_EXTRA_KEYS_ASSISTANT_ROW_WRITTEN, TERMUX_APP.KEY_EXTRA_KEYS_DEFAULT_OFFERED,
            TERMUX_APP.KEY_FIRST_BOOT_TOUR_COMPLETED_VERSION,
            TERMUX_APP.KEY_APPEARANCE_THEME_HINT_SEEN, TERMUX_APP.KEY_FIRST_RUN_CHAIN_DONE,
            TERMUX_APP.KEY_FIRST_RUN_PERMISSIONS_CARD_SEEN, TERMUX_APP.KEY_SETUP_WIZARD_VERSION,
            AppearanceReset.KEY_SEEN, AppearanceReset.KEY_CARD);

        put(m, Fate.FRESH,
            // The look outside the Appearance editor's set.
            TERMUX_APP.KEY_SESSIONS_OPACITY, TERMUX_APP.KEY_SURFACE_GLASS_SHINE,
            TERMUX_APP.KEY_SURFACE_GLASS_EDGE_SHARE,
            TERMUX_APP.KEY_PAGE_BAR_GLASS_STYLE, TERMUX_APP.KEY_STATUS_INDICATOR_CORNER_RADIUS,
            TERMUX_APP.KEY_WIDGETS_ON_GLASS, TERMUX_APP.KEY_WALLPAPER_BACKDROP_OPACITY,
            TERMUX_APP.KEY_APP_LAUNCHER_BUILTIN_WIDGET_STYLE,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_CORNER_RADIUS, TERMUX_APP.KEY_COMPACT_FONTSIZE,
            // The layout: the dock's rows, height and rail, the session in front.
            TERMUX_APP.KEY_APP_LAUNCHER_APPS_ROW_ENABLED, TERMUX_APP.KEY_APP_LAUNCHER_AZ_ROW_ENABLED,
            TERMUX_APP.KEY_APP_LAUNCHER_EXTRA_KEYS_ROW_ENABLED, TERMUX_APP.KEY_APP_LAUNCHER_BAR_HEIGHT,
            TERMUX_APP.KEY_APP_LAUNCHER_DOCK_RAIL_SIDE, TERMUX_APP.KEY_CURRENT_SESSION);

        put(m, Fate.DROP,
            // The dock's A-Z strip and app row.
            TERMUX_APP.KEY_APP_LAUNCHER_AZ_LOCK_METHOD, TERMUX_APP.KEY_APP_LAUNCHER_AZ_DOUBLE_TAP_LOCK,
            // The status bar's widget pane and its camera Move and Size (Automatic or Custom
            // with an inset stay).
            TERMUX_APP.KEY_APP_LAUNCHER_WIDGET_PANE_ENABLED, TERMUX_APP.KEY_STATUS_BAR_CUTOUT_CENTER,
            TERMUX_APP.KEY_STATUS_BAR_CUTOUT_OFFSET_X, TERMUX_APP.KEY_STATUS_BAR_CUTOUT_OFFSET_Y,
            TERMUX_APP.KEY_STATUS_BAR_CUTOUT_SCALE, TERMUX_APP.KEY_STATUS_BAR_CUTOUT_WIDTH,
            // Panes, body swipes, the flush dock, the Ctrl+Alt hint strip, and the usage mode
            // that retired before Trmx.
            TERMUX_APP.KEY_AGENT_PANES_ENABLED, TERMUX_APP.KEY_TERMINAL_BODY_SWIPE,
            TERMUX_APP.KEY_LEGACY_TERMINAL_FLUSH_DOCK, TERMUX_APP.KEY_SHOW_KEY_HINTS,
            TERMUX_APP.KEY_APP_LAUNCHER_USE_CASE_MODE,
            TERMUX_APP.KEY_APP_LAUNCHER_USE_CASE_SNAPSHOT);
        return Collections.unmodifiableMap(m);
    }

    private static void carry(@NonNull Map<String, Fate> m, @NonNull String... keys) {
        put(m, Fate.CARRY, keys);
    }

    private static void put(@NonNull Map<String, Fate> m, @NonNull Fate fate,
                            @NonNull String... keys) {
        for (String key : keys) {
            Fate before = m.put(key, fate);
            if (before != null && before != fate)
                throw new IllegalStateException(key + " is both " + before + " and " + fate);
        }
    }
}
