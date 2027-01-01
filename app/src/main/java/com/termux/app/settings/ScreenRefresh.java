package com.termux.app.settings;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.desktop.PaneLookSettings;
import com.termux.shared.termux.settings.preferences.LookGrid;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Which parts of the launcher's screen a stored setting shows on, said once per setting. It listens to the store, so a part
 * follows whoever wrote: Settings, edit mode, launcherctl, the Assistant or a restore. What was written together refreshes
 * each part once, a moment later and in the order of {@link Part}. A setting listed here declares
 * {@link com.termux.shared.termux.settings.registry.SettingRefresh#LISTENER}, unless the styling reload does more for it.
 */
public final class ScreenRefresh {

    /** A part of the screen that reads its settings again. */
    public enum Part {
        /** Where the Workspaces stand against Home. */
        WORKSPACES_PLACE,
        /** The Dock's shipped layouts, which are made from these settings. */
        DOCK_LAYOUTS,
        /** What the Dock shows for the page in front. */
        DOCK_FRONT,
        /** The tools each place's Dock holds. */
        DOCK_TOOLS,
        /** The windows' look: margins, rim, dim and opacity. */
        PANES,
        /** Where the Dock stands and the air around it, and what ends above it. */
        DOCK_PLACE,
        /** The Dock's icons, names, hints and swipes. */
        DOCK_ITEMS,
        /** The faces of the Dock's clock and navigation. */
        DOCK_FACES,
        /** Whether the status shows, and where. */
        DOCK_STATUS,
        /** Home's icons and folders with their names. */
        HOME_ICONS,
        /** An edit of Home's widgets under way, which ends when the layout is locked. */
        HOME_LOCK,
        /** Home's built-in widgets. */
        HOME_WIDGETS,
        /** The dots on app icons, wherever those show, and the ticks of a finger moving over them. */
        APP_ICONS,
        /** The terminals' effect with all that is dressed for it, and the streak behind their cursor. */
        TERMINALS,
        /** The character that starts app search in a terminal. */
        SEARCH_PREFIX,
        /** How round the launcher keyboard's keys are, and the space between them. */
        KEYS,
        /** What a key of the launcher keyboard does under a finger: its vibration, its sound and its popup. */
        KEYBOARD,
        /** Whether glass bends and shines, on every surface that wears it. */
        GLASS,
        /** What lies between the wallpaper and every surface: how far it is dimmed, and how much glass lifts its colours. */
        CHROME,
        /** Whether the launcher stands among the recent apps. */
        RECENTS,
        /** The room kept round the camera: by a bar at the side, and by what stands along the screen's top. */
        CAMERA,
        /** Home's wallpaper and the glass that shows it: a photo that moves stands larger. */
        WALLPAPER,
        /** How far words must stand out: the terminals' text, and what is written on glass, on the wallpaper and on the keys. */
        READING,
        /** The terminals' colours as edit mode draws them. */
        EDIT_COLOURS,
        /**
         * What an open card of edit mode shows, its Undo with it, after all it shows has moved. Any setting may be on a
         * card, so this follows every write; it is nothing while edit mode is closed.
         */
        EDIT_CARD
    }

    private static final Map<String, EnumSet<Part>> PARTS = new HashMap<>();

    static {
        on(TERMUX_APP.KEY_TRMX_WORKSPACES_PLACE, Part.WORKSPACES_PLACE);
        on(TERMUX_APP.KEY_TRMX_DRAWER_TOOL, Part.DOCK_LAYOUTS, Part.DOCK_FRONT);
        on(TERMUX_APP.KEY_TRMX_BAR_TOOLS_HOME, Part.DOCK_LAYOUTS, Part.DOCK_TOOLS);
        on(TERMUX_APP.KEY_TRMX_BAR_TOOLS_TERMINAL, Part.DOCK_LAYOUTS, Part.DOCK_TOOLS);
        on(TERMUX_APP.KEY_TRMX_BAR_TOOLS_LINUX, Part.DOCK_LAYOUTS, Part.DOCK_TOOLS);
        on(TERMUX_APP.KEY_TRMX_BAR_STATUS_PLACE, Part.DOCK_LAYOUTS, Part.DOCK_STATUS);
        on(TERMUX_APP.KEY_TRMX_BAR_READING, Part.DOCK_STATUS);
        // The one Margin (#499) is the panes' and the Dock's.
        on(TERMUX_APP.KEY_TRMX_WINDOWS_GAP, Part.PANES, Part.DOCK_PLACE);
        on(TERMUX_APP.KEY_TRMX_BAR_RAIL_SIDE, Part.DOCK_PLACE);
        on(TERMUX_APP.KEY_TRMX_BAR_RAIL_SIZE, Part.DOCK_PLACE);
        on(TERMUX_APP.KEY_TRMX_BAR_APPS_PER_PAGE, Part.DOCK_ITEMS);
        on(TERMUX_APP.KEY_TRMX_BAR_APP_ICON_SIZE, Part.DOCK_ITEMS);
        on(TERMUX_APP.KEY_TRMX_BAR_APP_GAP, Part.DOCK_ITEMS);
        on(TERMUX_APP.KEY_TRMX_DOCK_HINTS, Part.DOCK_ITEMS);
        on(TERMUX_APP.KEY_TRMX_DOCK_NAMES, Part.DOCK_ITEMS);
        on(TERMUX_APP.KEY_TRMX_DOCK_SWIPE_NAVIGATES, Part.DOCK_ITEMS);
        on(TERMUX_APP.KEY_TRMX_DOCK_SWIPE_DIRECTION, Part.DOCK_ITEMS);
        on(TERMUX_APP.KEY_TERMINAL_BODY_SWIPE, Part.DOCK_ITEMS);
        on(TERMUX_APP.KEY_TRMX_DOCK_CLOCK_FACE, Part.DOCK_FACES);
        on(TERMUX_APP.KEY_TRMX_DOCK_NAVIGATION_LOOK, Part.DOCK_FACES);
        on(TERMUX_APP.KEY_TERMINAL_CONTRAST_LEVEL, Part.READING);
        on(TERMUX_APP.KEY_ADAPTIVE_LEGIBILITY, Part.READING);
        on(TERMUX_APP.KEY_TERMINAL_DYNAMIC_COLORS_ENABLED, Part.EDIT_COLOURS);
        for (SettingDeclaration each : new SettingDeclaration[] {SettingDeclarations.HOME_LABELS, SettingDeclarations.HOME_LABEL_SIZE,
            SettingDeclarations.HOME_LABEL_SHADOW, SettingDeclarations.HOME_LABEL_TWO_LINES}) on(each.key, Part.HOME_ICONS);
        on(SettingDeclarations.HOME_LOCK_LAYOUT.key, Part.HOME_LOCK);
        on(SettingDeclarations.HOME_NUMERALS.key, Part.HOME_WIDGETS);
        on(SettingDeclarations.NOTIFICATION_DOTS.key, Part.APP_ICONS);
        on(SettingDeclarations.LAUNCHER_VIBRATION.key, Part.APP_ICONS);
        for (String key : new String[] {TERMUX_APP.KEY_TERMINAL_RETRO_EFFECT, TERMUX_APP.KEY_TERMINAL_RETRO_CONTROLS,
            TERMUX_APP.KEY_TERMINAL_RETRO_STRENGTH, TERMUX_APP.KEY_TERMINAL_RETRO_CURVE, TERMUX_APP.KEY_TERMINAL_RETRO_ASSISTANT,
            TERMUX_APP.KEY_TERMINAL_RETRO_COMPOSITE, SettingDeclarations.IDLE_ANIMATIONS.key,
            SettingDeclarations.IDLE_TEAR_RATE.key, TERMUX_APP.KEY_TERMINAL_CURSOR_TRAIL,
            TERMUX_APP.KEY_TERMINAL_CURSOR_TRAIL_STYLE}) on(key, Part.TERMINALS);
        for (String key : new String[] {TERMUX_APP.KEY_STATUS_BAR_CUTOUT_MODE, TERMUX_APP.KEY_STATUS_BAR_CUTOUT_MARGIN,
            TERMUX_APP.KEY_STATUS_BAR_CUTOUT_OFFSET_X, TERMUX_APP.KEY_STATUS_BAR_CUTOUT_OFFSET_Y,
            TERMUX_APP.KEY_STATUS_BAR_CUTOUT_SCALE}) on(key, Part.CAMERA);
        on(SettingDeclarations.WALLPAPER_PARALLAX.key, Part.WALLPAPER);
        on(SettingDeclarations.GLASS_REFRACTION.key, Part.GLASS);
        on(TERMUX_APP.KEY_TERMINAL_WALLPAPER_DIM, Part.CHROME);
        on(TERMUX_APP.KEY_HOME_WALLPAPER_DIM, Part.CHROME);
        on(LookGrid.key(LookGrid.Property.VIBRANCY, null), Part.CHROME);
        // Holds still what moves for its own sake: glass, the terminals' glitches, Home's clocks.
        on(SettingDeclarations.REDUCE_IDLE.key, Part.GLASS, Part.TERMINALS, Part.HOME_WIDGETS);
        on(TERMUX_APP.KEY_SHOW_IN_RECENTS_WHEN_NOT_DEFAULT, Part.RECENTS);
        on(TERMUX_APP.KEY_APP_HAPTICS_ENABLED, Part.KEYBOARD);
        on(TERMUX_APP.KEY_IN_APP_KEYBOARD_HAPTICS_ENABLED, Part.KEYBOARD);
        on(TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_SOUND_ENABLED, Part.KEYBOARD);
        on(TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_POPUP, Part.KEYBOARD);
        on(TERMUX_APP.KEY_IN_APP_KEYBOARD_OWN_KEY_CORNERS, Part.KEYS);
        on(TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_MARGIN_SCALE, Part.KEYS);
        on(TERMUX_APP.KEY_APP_LAUNCHER_INPUT_CHAR, Part.SEARCH_PREFIX);
        on(TERMUX_APP.KEY_APP_LAUNCHER_INPUT_CHAR_ENABLED, Part.SEARCH_PREFIX);
    }

    private static void on(String key, Part first, Part... more) {
        PARTS.put(key, EnumSet.of(first, more));
    }

    /**
     * The parts that show the setting stored under {@code key}, but for {@link Part#EDIT_CARD}, which follows them all;
     * none for null and for one that is read when it is used.
     */
    @NonNull
    static EnumSet<Part> of(@Nullable String key) {
        EnumSet<Part> parts = PARTS.get(key);
        if (parts != null) return EnumSet.copyOf(parts);
        return PaneLookSettings.readsKey(key) ? EnumSet.of(Part.PANES) : EnumSet.noneOf(Part.class);
    }

    private final SharedPreferences store;
    private final Consumer<Runnable> later;
    private final Consumer<Part> refresh;
    /** What waits to be refreshed. The store tells its listeners on the main thread, where {@link #later} runs too. */
    private final EnumSet<Part> due = EnumSet.noneOf(Part.class);
    /** Held here: the store itself holds it weakly. */
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (changed, key) -> onChanged(key);

    /** Refreshes from now on until {@link #close}; {@code later} posts to the main thread. */
    public ScreenRefresh(@NonNull SharedPreferences store, @NonNull Consumer<Runnable> later, @NonNull Consumer<Part> refresh) {
        this.store = store;
        this.later = later;
        this.refresh = refresh;
        store.registerOnSharedPreferenceChangeListener(listener);
    }

    public void close() {
        store.unregisterOnSharedPreferenceChangeListener(listener);
        due.clear();
    }

    private void onChanged(@Nullable String key) {
        boolean asked = !due.isEmpty();
        due.addAll(of(key));
        due.add(Part.EDIT_CARD);
        if (!asked) later.accept(() -> {
            EnumSet<Part> now = EnumSet.copyOf(due);
            due.clear();
            for (Part part : now) refresh.accept(part);
        });
    }
}
