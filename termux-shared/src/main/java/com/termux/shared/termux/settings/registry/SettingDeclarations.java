package com.termux.shared.termux.settings.registry;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.preferences.TerminalContrastLevel;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;
import com.termux.shared.theme.NightMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The launcher's setting declarations. Each is a constant the store's getter clamps with, so a
 * range or a list of choices is written once. Adding a setting is one constant here plus its place
 * in {@link #ALL}; the registry's index is built from {@link #ALL} only when something asks.
 */
public final class SettingDeclarations {

    private SettingDeclarations() {}

    /**
     * Theme: System, Light, Dark or Black, kept in termux.properties as night-mode system, false,
     * true or black.
     */
    @NonNull
    public static final SettingDeclaration THEME_MODE = SettingDeclaration.choice("theme.mode",
        SettingDeclaration.Store.PROPERTIES, "night-mode",
        Arrays.asList("system", "light", "dark", "black"),
        Arrays.asList(NightMode.SYSTEM.getName(), NightMode.FALSE.getName(), NightMode.TRUE.getName(),
            NightMode.BLACK.getName()),
        "system", false, SettingRefresh.THEME).described("Theme",
        "Whether the launcher follows the system's light or dark setting, stays light or dark, or goes dark on true black.")
        .saidAs("too bright", "my eyes hurt at night", "eyes hurt at night", "dark mode",
            "light mode", "switch to the dark theme", "the screen is blinding");

    /** The terminal palette's contrast, Softer to Harder ({@link TerminalContrastLevel}). */
    @NonNull
    public static final SettingDeclaration TERMINAL_CONTRAST = SettingDeclaration.choice(
        "terminal.contrast", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TERMINAL_CONTRAST_LEVEL, contrastLevels(), contrastLevels(),
        TERMUX_APP.DEFAULT_VALUE_TERMINAL_CONTRAST_LEVEL, true, SettingRefresh.RESTYLE).resetBy(SettingDeclaration.ResetGroup.APPEARANCE)
        .described("Terminal contrast",
            "How hard the terminal's colours are, from soft pastels to the deepest background and brightest text.")
        .saidAs("hard to read", "text is hard to read on my wallpaper", "colours are too harsh",
            "colours look washed out", "my eyes hurt at night");



    // ---- Motion: how the launcher moves ----

    /** How fast the launcher's own motion runs; the phone's reduce-motion setting still wins. */
    @NonNull
    public static final SettingDeclaration ANIMATION_SPEED = SettingDeclaration.choice(
        "motion.animation_speed", SettingDeclaration.Store.APP_PREFERENCES, "animation_speed",
        Arrays.asList("slower", "normal", "faster", "off"),
        Arrays.asList("slower", "normal", "faster", "off"), "normal", true,
        SettingRefresh.LISTENER).described("Animation speed",
        "How fast the launcher's own animations run, or whether they play at all.")
        .saidAs("animations are too slow", "animations are too fast", "my phone feels slow",
            "turn the animations off", "the motion makes me dizzy");

    /** How a page turns on Home: Slide is the one way left (#513). */
    @NonNull
    public static final SettingDeclaration PAGE_TRANSITION = SettingDeclaration.choice(
        "motion.page_transition", SettingDeclaration.Store.APP_PREFERENCES,
        "app_launcher_home_page_transition",
        Arrays.asList("slide"),
        Arrays.asList("slide"), "slide", false,
        SettingRefresh.LISTENER).described("Page transition",
        "How Home's pages turn. Slide is the only way left; an older choice is read as Slide.")
        .saidAs("swiping between pages looks odd", "change the page animation",
            "pages slide too much", "swiping between pages is laggy");

    /**
     * Choice names that were retired and still apply, as the choice they now mean: an old terl.conf
     * naming the Carousel page effect gets Slide instead of being refused. Not listed, not exported.
     */
    @Nullable
    static String retiredChoice(@NonNull String id, @NonNull String name) {
        // Slide only since #513: every retired page effect reads as Slide.
        if (PAGE_TRANSITION.id.equals(id) && java.util.Arrays.asList("carousel", "depth", "fade",
            "stack").contains(name)) return "slide";
        return null;
    }

    /** Little glitches that play on an idle terminal. */
    @NonNull
    public static final SettingDeclaration IDLE_ANIMATIONS = SettingDeclaration.bool(
        "motion.idle_animations", SettingDeclaration.Store.APP_PREFERENCES, "idle_animations",
        false, SettingRefresh.LISTENER).described("Idle animations",
        "Lets the retro screen effect play small glitches while the terminal sits idle.")
        .saidAs("the screen keeps moving", "my battery drains too fast", "stop the glitching")
        .notOffered();

    /** How often an idle terminal glitches. */
    @NonNull
    public static final SettingDeclaration IDLE_TEAR_RATE = SettingDeclaration.choice(
        "motion.idle_tear_rate", SettingDeclaration.Store.APP_PREFERENCES, "idle_tear_rate",
        Arrays.asList("rare", "sometimes", "often"), Arrays.asList("rare", "sometimes", "often"),
        "rare", true, SettingRefresh.LISTENER).described("Idle glitch rate",
        "How often the idle animations glitch the terminal.")
        .saidAs("the glitches happen too often", "glitch less", "glitch more");

    /** The streak that follows the terminal's cursor. */
    @NonNull
    public static final SettingDeclaration CURSOR_TRAIL = SettingDeclaration.bool(
        "motion.cursor_trail", SettingDeclaration.Store.APP_PREFERENCES, "terminal_cursor_trail",
        true, SettingRefresh.RESTYLE).described("Cursor trail",
        "Draws a trail behind the terminal's cursor as it moves.")
        .saidAs("the cursor leaves a streak", "my phone feels slow", "turn off the cursor effect")
        .resetBy(SettingDeclaration.ResetGroup.APPEARANCE);

    /** Whether the wallpaper pans a little as pages and windows slide. */
    @NonNull
    public static final SettingDeclaration WALLPAPER_PARALLAX = SettingDeclaration.bool(
        "motion.wallpaper_parallax", SettingDeclaration.Store.APP_PREFERENCES, "wallpaper_parallax",
        true, SettingRefresh.RESTYLE).described("Wallpaper parallax",
        "Moves the wallpaper a little as pages and windows slide.")
        .saidAs("swiping between pages is laggy", "the wallpaper moves when I swipe",
            "my phone feels slow");

    // ---- Battery and performance ----

    /** Lets the launcher do less while nothing is happening. */
    @NonNull
    public static final SettingDeclaration REDUCE_IDLE = SettingDeclaration.bool(
        "battery.reduce_idle", SettingDeclaration.Store.APP_PREFERENCES, "lazy_mode", false,
        SettingRefresh.LISTENER).described("Reduce idle activity",
        "Lets the launcher do less in the background while you are not using it.")
        .saidAs("my battery drains too fast", "my phone feels slow", "save battery");

    /** Every vibration the launcher and its keyboard make. */
    @NonNull
    public static final SettingDeclaration VIBRATION = SettingDeclaration.bool(
        "system.vibration", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_APP_HAPTICS_ENABLED,
        true, SettingRefresh.LISTENER).described("Allow vibration",
        "Lets the launcher and its keyboard vibrate. Off silences both.")
        .saidAs("stop all vibration", "my phone buzzes when I touch it");

    /** The Dock's and the A-Z row's ticks, under {@link #VIBRATION}. */
    @NonNull
    public static final SettingDeclaration LAUNCHER_VIBRATION = SettingDeclaration.bool(
        "system.launcher_vibration", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_APP_LAUNCHER_ROW_HAPTICS, TERMUX_APP.DEFAULT_APP_LAUNCHER_ROW_HAPTICS,
        SettingRefresh.RESTYLE).described("Launcher vibration",
        "Gives a light tick as you slide over the Dock and the app index.")
        .saidAs("the dock vibrates when I swipe", "stop the buzz when I scroll through letters");

    /** The launcher's card in Recents while another app is the phone's home. */
    @NonNull
    public static final SettingDeclaration SHOW_IN_RECENTS = SettingDeclaration.bool(
        "system.show_in_recents", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_SHOW_IN_RECENTS_WHEN_NOT_DEFAULT,
        TERMUX_APP.DEFAULT_VALUE_KEY_SHOW_IN_RECENTS_WHEN_NOT_DEFAULT, SettingRefresh.LISTENER).described(
        "Show in Recents when not the default launcher",
        "Keeps the launcher in the Recents screen while another app is your home screen.")
        .saidAs("I cannot find the launcher in my recent apps", "hide the launcher from recents");

    /** The launcher's own sound server, for terminals and Linux apps. */
    @NonNull
    public static final SettingDeclaration SOUND = SettingDeclaration.bool(
        "sound.enabled", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_LAUNCHER_SOUND,
        TERMUX_APP.DEFAULT_LAUNCHER_SOUND, SettingRefresh.LISTENER).described("Sound",
        "Plays sound from the terminal and Linux apps.")
        .saidAs("linux apps have no sound", "I hear nothing from the terminal", "mute linux apps");

    /** What a terminal or Linux app plays, as a media notification; needs {@link #SOUND}. */
    @NonNull
    public static final SettingDeclaration MEDIA_CONTROLS = SettingDeclaration.bool(
        "sound.media_controls", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_LAUNCHER_MEDIA_CONTROLS, TERMUX_APP.DEFAULT_LAUNCHER_MEDIA_CONTROLS,
        SettingRefresh.LISTENER).described("Media controls",
        "Shows what is playing in the terminal or a Linux app and lets you control it from notifications.")
        .saidAs("pause linux music from the notification", "show what my linux player is playing");

    /** Glass that bends what is behind it. */
    @NonNull
    public static final SettingDeclaration GLASS_REFRACTION = SettingDeclaration.bool(
        "glass.refraction", SettingDeclaration.Store.APP_PREFERENCES, "fancier_glass", true,
        SettingRefresh.LISTENER).described("Glass refraction",
        "Makes glass surfaces bend and shine the way real glass does.")
        .saidAs("swiping between pages is laggy", "my phone feels slow",
            "the glass looks too fancy");

    // Live blur (glass.live_blur) answers through the app's LiveBlurSettingAdapter: its default
    // depends on the desktop and the phone's RAM (ADR 0041), which no plain declaration can hold.

    /** The retro look of the terminal screen. */
    @NonNull
    public static final SettingDeclaration TERMINAL_EFFECT = SettingDeclaration.choice(
        "terminal.effect", SettingDeclaration.Store.APP_PREFERENCES, "terminal_retro_effect",
        Arrays.asList("none", "crt", "crt_green", "crt_amber", "crt_material", "tft", "starfield"),
        Arrays.asList("none", "crt", "crt_green", "crt_amber", "crt_material", "tft", "starfield"),
        "none",
        false, SettingRefresh.RESTYLE).described("Terminal effect",
        "Gives the terminal an old monitor look, stars in its glass, or none.")
        .saidAs("I don't like the retro screen effect", "the screen looks like an old TV",
            "remove the scanlines", "I want a retro look")
        .resetBy(SettingDeclaration.ResetGroup.APPEARANCE);

    /** What a CRT effect makes the launcher's controls of. */
    @NonNull
    public static final SettingDeclaration TERMINAL_CONTROL_STYLE = SettingDeclaration.choice(
        "terminal.control_style", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TERMINAL_RETRO_CONTROLS,
        Arrays.asList("graphite", "ink", "stone"), Arrays.asList("graphite", "ink", "stone"),
        TERMUX_APP.DEFAULT_TERMINAL_RETRO_CONTROLS, false, SettingRefresh.RESTYLE)
        .described("Control style", "How the Dock, keyboard and search look with a CRT effect.")
        .saidAs("make the keyboard pale with the CRT effect", "I want the CRT controls all black")
        .resetBy(SettingDeclaration.ResetGroup.APPEARANCE);

    /** How much of the terminal effect is drawn. */
    @NonNull
    public static final SettingDeclaration TERMINAL_EFFECT_STRENGTH = SettingDeclaration.integer(
        "terminal.effect_strength", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TERMINAL_RETRO_STRENGTH, 0, 100, 5,
        TERMUX_APP.DEFAULT_VALUE_TERMINAL_RETRO_STRENGTH, SettingRefresh.RESTYLE)
        .described("Effect strength", "How strong the terminal effect looks, in percent.")
        .saidAs("make the scanlines weaker", "the retro effect is too strong")
        .resetBy(SettingDeclaration.ResetGroup.APPEARANCE);

    /** How far a CRT effect bends the picture. */
    @NonNull
    public static final SettingDeclaration TERMINAL_EFFECT_CURVE = SettingDeclaration.integer(
        "terminal.effect_curve", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TERMINAL_RETRO_CURVE, 0, 100, 5,
        TERMUX_APP.DEFAULT_VALUE_TERMINAL_RETRO_CURVE, SettingRefresh.RESTYLE)
        .described("Screen curve", "How far a CRT effect bends the terminal, in percent.")
        .saidAs("make the CRT screen flat", "the terminal text is bent")
        .resetBy(SettingDeclaration.ResetGroup.APPEARANCE);

    /** Whether the terminal's bell and other events flash the screen effect. */
    @NonNull
    public static final SettingDeclaration TERMINAL_SCREEN_EVENTS = SettingDeclaration.bool(
        "terminal.screen_events", SettingDeclaration.Store.APP_PREFERENCES,
        "terminal_screen_events", true, SettingRefresh.LISTENER).described("Screen events",
        "Lets the terminal's bell and other events flicker the screen effect.")
        .saidAs("the screen flickers when something beeps", "stop the flashing")
        .resetBy(SettingDeclaration.ResetGroup.APPEARANCE);

    /** The extra layer that blends the retro effect into the terminal. */
    @NonNull
    public static final SettingDeclaration TERMINAL_EFFECT_COMPOSITE = SettingDeclaration.bool(
        "terminal.effect_composite", SettingDeclaration.Store.APP_PREFERENCES,
        "terminal_retro_composite", false, SettingRefresh.LISTENER).described("Effect blending",
        "Blends the retro effect into the terminal's colours.")
        .saidAs("my battery drains too fast", "my phone feels slow").notOffered()
        .resetBy(SettingDeclaration.ResetGroup.APPEARANCE);

    // ---- The old status bar's switches ----
    // The launcher draws no status bar of its own; its readings are Dock items. The ids stay, so a
    // terl.conf that names one still applies, and the Assistant offers none of them.

    @NonNull
    public static final SettingDeclaration STATUS_BATTERY = SettingDeclaration.bool(
        "status.battery", SettingDeclaration.Store.APP_PREFERENCES, "status_widget_battery", false,
        SettingRefresh.RESTYLE).described("Battery in the status bar",
        "The old status bar's battery. It never shows: Battery is a Dock item, placed in the Dock editor.")
        .saidAs("show the battery", "I can't see my battery level", "show the battery percentage")
        .notOffered()
        .resetBy(SettingDeclaration.ResetGroup.APPEARANCE);

    @NonNull
    public static final SettingDeclaration STATUS_MEDIA = SettingDeclaration.bool(
        "status.media", SettingDeclaration.Store.APP_PREFERENCES, "status_widget_media", true,
        SettingRefresh.RESTYLE).described("Media in the status bar",
        "The old status bar's song. It never shows: Now playing is a Dock item, placed in the Dock editor.")
        .saidAs("show what's playing", "I can't see the song", "hide the music from the status bar")
        .notOffered()
        .resetBy(SettingDeclaration.ResetGroup.APPEARANCE);

    @NonNull
    public static final SettingDeclaration STATUS_WEATHER = SettingDeclaration.bool(
        "status.weather", SettingDeclaration.Store.APP_PREFERENCES, "status_widget_weather", true,
        SettingRefresh.RESTYLE).described("Weather in the status bar",
        "The old status bar's weather. It never shows: Weather is a Dock item, placed in the Dock editor.")
        .saidAs("I want to see the weather up top", "show the weather", "hide the weather")
        .notOffered()
        .resetBy(SettingDeclaration.ResetGroup.APPEARANCE);

    @NonNull
    public static final SettingDeclaration STATUS_CLOCK_AM_PM = SettingDeclaration.bool(
        "status.clock_am_pm", SettingDeclaration.Store.APP_PREFERENCES, "top_pane_clock_am_pm",
        true, SettingRefresh.RESTYLE).described("AM and PM on a new clock",
        "Whether a Clock you add to Home starts on 12 hours. Each Clock has its own setting after that.")
        .saidAs("the clock should show am/pm", "I can't tell morning from evening",
            "remove am/pm from the clock")
        .notOffered()
        .resetBy(SettingDeclaration.ResetGroup.APPEARANCE);

    // ---- Dock, Home and notifications ----

    /** Docked fills the screen's edge; Floating is a card with a gap around it. */
    @NonNull
    public static final SettingDeclaration DOCK_STYLE = SettingDeclaration.choice(
        "dock.style", SettingDeclaration.Store.APP_PREFERENCES, "app_launcher_dock_style",
        Arrays.asList("docked", "floating"), Arrays.asList("docked", "floating"), "docked", false,
        SettingRefresh.RESTYLE).readingStoredAs(
        TermuxAppSharedPreferences
            ::normalizeAppLauncherDockStyle).described("Dock style",
        "Whether the dock and bars sit on the screen's edge or float as cards.")
        .saidAs("the dock should float", "the dock touches the edge of the screen",
            "I want rounded cards", "make the dock square")
        .resetBy(SettingDeclaration.ResetGroup.APPEARANCE);

    @NonNull
    public static final SettingDeclaration NOTIFICATION_DOTS = SettingDeclaration.bool(
        "notifications.dots", SettingDeclaration.Store.APP_PREFERENCES,
        "app_launcher_notification_dots", false, SettingRefresh.RESTYLE).described(
        "Notification dots", "Marks app icons that have notifications.")
        .saidAs("I can't tell which apps have messages", "show a dot on apps with notifications");

    @NonNull
    public static final SettingDeclaration NOTIFICATION_BADGE_STYLE = SettingDeclaration.choice(
        "notifications.badge_style", SettingDeclaration.Store.APP_PREFERENCES,
        "app_launcher_notification_badge_style", Arrays.asList("dot", "count"),
        Arrays.asList("dot", "count"), "dot", false, SettingRefresh.LISTENER).described(
        "Notification badge", "Whether an app icon shows a dot or the number of notifications.")
        .saidAs("I want to see how many notifications", "the dot is not enough");

    @NonNull
    public static final SettingDeclaration QUICK_REPLY_SWIPE = SettingDeclaration.bool(
        "home.quick_reply_swipe", SettingDeclaration.Store.APP_PREFERENCES,
        "app_launcher_quick_reply_swipe", true, SettingRefresh.RESTYLE).described(
        "Quick reply swipe", "Swipe up on an app icon that has a notification to reply from the dock.")
        .saidAs("I swipe up by accident", "icons open a reply when I swipe");

    @NonNull
    public static final SettingDeclaration DRAWER_SEARCH_ON_OPEN = SettingDeclaration.bool(
        "drawer.search_on_open", SettingDeclaration.Store.APP_PREFERENCES,
        "app_launcher_drawer_search_on_open", false, SettingRefresh.LISTENER).described(
        "Auto-open keyboard", "Automatically show the keyboard when opening the app drawer.")
        .saidAs("the keyboard pops up by itself when I open the drawer",
            "I want to search as soon as the drawer opens");

    /** Whether a drawer search that finds one app opens it by itself. */
    @NonNull
    public static final SettingDeclaration OPEN_ONLY_MATCH = SettingDeclaration.bool(
        "drawer.open_only_match", SettingDeclaration.Store.APP_PREFERENCES,
        "app_launcher_drawer_open_only_match", false, SettingRefresh.LISTENER).described(
        "Open the only match", "Opens the app by itself when a search finds just one.")
        .saidAs("I have to press enter to open the app I searched for",
            "open the app when only one matches");

    /** Whether the command palette shows its Glance line before anything is typed. */
    @NonNull
    public static final SettingDeclaration PALETTE_GLANCE = SettingDeclaration.bool(
        "search.glance", SettingDeclaration.Store.APP_PREFERENCES,
        "app_launcher_palette_glance", true, SettingRefresh.LISTENER).described(
        "Glance in search", "Shows the date, the weather and what is next when search opens.")
        .saidAs("I do not want the date and weather in search",
            "show my next event when I open search");

    /** Whether typing the app search prefix in the terminal starts app search. */
    @NonNull
    public static final SettingDeclaration SEARCH_PREFIX_ENABLED = SettingDeclaration.bool(
        "drawer.search_prefix_enabled", SettingDeclaration.Store.APP_PREFERENCES,
        "app_launcher_input_char_enabled", true, SettingRefresh.RESTYLE).described(
        "Search apps from the terminal", "Type the prefix in the terminal to search your apps.")
        .saidAs("typing the search character in the terminal gets in my way",
            "turn off app search from the terminal");

    // ---- Terminals ----

    /** The engine a new terminal runs on: Termux's own, or libghostty where this phone can load it. */
    @NonNull
    public static final SettingDeclaration TERMINAL_CORE = SettingDeclaration.choice(
        "terminal.core", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_TERMINAL_ENGINE,
        Arrays.asList("termux", "libghostty"), Arrays.asList("standard", "ghostty"), "termux", false,
        SettingRefresh.LISTENER).described("Terminal core",
        "Which engine new terminals run on.")
        .saidAs("the terminal is slow", "use ghostty", "switch the terminal engine",
            "the terminal draws some glyphs wrong").notOffered();

    /** How many lines a terminal keeps, in termux.properties. */
    @NonNull
    public static final SettingDeclaration TERMINAL_SCROLLBACK = SettingDeclaration.integer(
        "terminal.scrollback", SettingDeclaration.Store.PROPERTIES,
        TermuxPropertyConstants.KEY_TERMINAL_TRANSCRIPT_ROWS,
        TermuxPropertyConstants.IVALUE_TERMINAL_TRANSCRIPT_ROWS_MIN,
        TermuxPropertyConstants.IVALUE_TERMINAL_TRANSCRIPT_ROWS_MAX, 1000,
        TermuxPropertyConstants.DEFAULT_IVALUE_TERMINAL_TRANSCRIPT_ROWS, SettingRefresh.RESTYLE)
        .described("Scrollback", "How many lines a terminal keeps for scrolling back.")
        .saidAs("I can't scroll back far enough", "keep more history in the terminal",
            "the terminal forgets old output");

    /** What the terminal bell does, in termux.properties. */
    @NonNull
    public static final SettingDeclaration TERMINAL_BELL = SettingDeclaration.choice(
        "terminal.bell", SettingDeclaration.Store.PROPERTIES,
        TermuxPropertyConstants.KEY_BELL_BEHAVIOUR,
        Arrays.asList("vibrate", "beep", "ignore"),
        Arrays.asList(TermuxPropertyConstants.VALUE_BELL_BEHAVIOUR_VIBRATE,
            TermuxPropertyConstants.VALUE_BELL_BEHAVIOUR_BEEP,
            TermuxPropertyConstants.VALUE_BELL_BEHAVIOUR_IGNORE),
        TermuxPropertyConstants.DEFAULT_VALUE_BELL_BEHAVIOUR, false, SettingRefresh.RESTYLE)
        .described("Bell", "What a terminal does when a program rings its bell.")
        .saidAs("the phone vibrates when I press tab", "stop the terminal beeping",
            "turn off the bell");

    /** The terminal cursor's shape, in termux.properties; a program may still change it. */
    @NonNull
    public static final SettingDeclaration TERMINAL_CURSOR_STYLE = SettingDeclaration.choice(
        "terminal.cursor_style", SettingDeclaration.Store.PROPERTIES,
        TermuxPropertyConstants.KEY_TERMINAL_CURSOR_STYLE, Arrays.asList("block", "bar", "underline"),
        Arrays.asList(TermuxPropertyConstants.VALUE_TERMINAL_CURSOR_STYLE_BLOCK,
            TermuxPropertyConstants.VALUE_TERMINAL_CURSOR_STYLE_BAR,
            TermuxPropertyConstants.VALUE_TERMINAL_CURSOR_STYLE_UNDERLINE),
        "block", false, SettingRefresh.CURSOR)
        .described("Cursor", "The terminal cursor's shape: a block, a bar or an underline.")
        .saidAs("I want a thin cursor", "the cursor is too big", "use a bar cursor",
            "I can't see the cursor");

    /** How often a blinking cursor blinks, in termux.properties; what On writes. */
    public static final int CURSOR_BLINK_ON_RATE = 600;

    /**
     * Whether the terminal cursor blinks, in termux.properties: a rate the terminal blinks at reads
     * on, anything else off ({@link #cursorBlinkRate}), and On writes {@link #CURSOR_BLINK_ON_RATE}.
     */
    @NonNull
    public static final SettingDeclaration TERMINAL_CURSOR_BLINK = SettingDeclaration.choice(
        "terminal.cursor_blink", SettingDeclaration.Store.PROPERTIES,
        TermuxPropertyConstants.KEY_TERMINAL_CURSOR_BLINK_RATE, Arrays.asList("off", "on"),
        Arrays.asList("0", Integer.toString(CURSOR_BLINK_ON_RATE)), "off", false,
        SettingRefresh.CURSOR)
        .readingStoredAs(SettingDeclarations::cursorBlinkStored)
        .described("Cursor blink", "Whether the terminal cursor blinks.")
        .saidAs("the cursor blinking is distracting", "make the cursor blink",
            "stop the cursor blinking");

    /**
     * What the cursor does while it waits in an empty spot, in termux.properties: a
     * {@code CursorAnimation}'s id, or none. One that is set moves whether or not the blink is on.
     */
    @NonNull
    public static final SettingDeclaration TERMINAL_CURSOR_ANIMATION = SettingDeclaration.choice(
        "terminal.cursor_animation", SettingDeclaration.Store.PROPERTIES,
        TermuxPropertyConstants.KEY_TERMINAL_CURSOR_ANIMATION,
        Arrays.asList("none", "breathe", "comet", "pixel_stack", "echo"),
        Arrays.asList("none", "breathe", "comet", "pixel_stack", "echo"), "none", false, SettingRefresh.CURSOR)
        .described("Cursor animation", "What the cursor does while it waits: breathe, a comet along an underline, "
            + "a stack of pixels lighting up, a bar with an echo, or none.")
        .saidAs("animate the cursor", "make the cursor breathe", "I want a fancier cursor",
            "stop the cursor moving");

    /** The cursor shows a command running, and once how it ended, from the shell's own marks (OSC 133). */
    @NonNull
    public static final SettingDeclaration TERMINAL_CURSOR_COMMANDS = SettingDeclaration.bool(
        "terminal.cursor_commands", SettingDeclaration.Store.PROPERTIES,
        TermuxPropertyConstants.KEY_TERMINAL_CURSOR_COMMANDS, false, SettingRefresh.CURSOR)
        .described("Command status on the cursor", "Shows when a command runs, finishes or fails. Bash and zsh "
            + "need one line from the guide first.")
        .saidAs("show on the cursor that a command is running", "tell me when a command has finished",
            "show me when a command failed", "the cursor shakes red");

    /** Lets the terminal's colours move with what is behind the glass, to stay readable. */
    @NonNull
    public static final SettingDeclaration TERMINAL_ADAPTIVE_LEGIBILITY = SettingDeclaration.bool(
        "terminal.adaptive_legibility", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_ADAPTIVE_LEGIBILITY, false, SettingRefresh.RESTYLE)
        .described("Keep text readable",
            "Shifts the terminal's colours with what is behind the glass, so text stays readable.")
        .saidAs("text is hard to read on my wallpaper", "the terminal text gets lost on the glass")
        .resetBy(SettingDeclaration.ResetGroup.APPEARANCE);

    // ---- Linux apps ----

    /** Which display Linux apps open on, in a build with the Wayland host. */
    @NonNull
    public static final SettingDeclaration LINUX_DISPLAY_SERVER = SettingDeclaration.choice(
        "linux.display_server", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_LINUX_DISPLAY_BACKEND, Arrays.asList("x11", "wayland"),
        Arrays.asList("x11", "wayland"), TERMUX_APP.DEFAULT_LINUX_DISPLAY_BACKEND, false,
        SettingRefresh.LISTENER).described("Display server",
        "Whether Linux apps open on X11 or on Wayland, each app in its own window.")
        .shownAs("", "x11; wayland on a new install, Android 13 or later")
        .saidAs("open linux apps in their own windows", "use wayland", "go back to x11")
        .notOffered();

    /** Linux apps open full size, and nothing opens beside one unasked; read when a pane opens. */
    @NonNull
    public static final SettingDeclaration LINUX_APPS_ALONE = SettingDeclaration.bool(
        "linux.one_at_a_time", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_LINUX_APPS_ALONE, TERMUX_APP.DEFAULT_VALUE_LINUX_APPS_ALONE,
        SettingRefresh.LISTENER).described("One Linux app at a time",
        "Opens each Linux app full size. You can still split or float it yourself.")
        .saidAs("open linux apps full screen", "linux apps are too small",
            "stop putting linux apps side by side");

    // ---- Camera cutout ----

    /** How the bar's rail and Floats keep clear of the camera: the phone's own report, or Custom. */
    @NonNull
    public static final SettingDeclaration CUTOUT_MODE = SettingDeclaration.choice(
        "cutout.mode", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_STATUS_BAR_CUTOUT_MODE, Arrays.asList("automatic", "custom"),
        Arrays.asList(TERMUX_APP.STATUS_BAR_CUTOUT_AUTO, TERMUX_APP.STATUS_BAR_CUTOUT_CUSTOM),
        "automatic", false, SettingRefresh.RESTYLE).described("Camera cutout",
        "Keeps clear of the camera where the phone reports it, or where you place it.")
        .saidAs("the camera covers the bar", "something is hidden under the camera",
            "my phone reports the camera in the wrong place");

    /** The room kept around the camera cutout, in dp. */
    @NonNull
    public static final SettingDeclaration CUTOUT_INSET = SettingDeclaration.integer(
        "cutout.inset", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_STATUS_BAR_CUTOUT_MARGIN, TERMUX_APP.MIN_STATUS_BAR_CUTOUT_MARGIN,
        TERMUX_APP.MAX_STATUS_BAR_CUTOUT_MARGIN, 2, TERMUX_APP.DEFAULT_STATUS_BAR_CUTOUT_MARGIN,
        SettingRefresh.RESTYLE).described("Room around the camera",
        "How much space is kept clear around the camera cutout, in dp.")
        .saidAs("things sit too close to the camera", "leave more room around the camera");

    // ---- Keyboard: typing ----

    @NonNull
    public static final SettingDeclaration KEYBOARD_KEY_SOUND = SettingDeclaration.bool(
        "keyboard.key_sound", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_SOUND_ENABLED,
        TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_SOUND_ENABLED, SettingRefresh.LISTENER)
        .described("Key sound", "Plays a click as you type on the launcher keyboard.")
        .saidAs("the keyboard is silent", "turn off the typing sound", "keys should click");

    @NonNull
    public static final SettingDeclaration KEYBOARD_KEY_POPUP = SettingDeclaration.bool(
        "keyboard.key_popup", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_POPUP, TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_POPUP,
        SettingRefresh.LISTENER).described("Key preview",
        "Shows the letter above your finger as you press a key.")
        .saidAs("I can't see which key I pressed", "hide the key popups");

    @NonNull
    public static final SettingDeclaration KEYBOARD_HAPTICS = SettingDeclaration.bool(
        "keyboard.haptics", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_IN_APP_KEYBOARD_HAPTICS_ENABLED,
        TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_HAPTICS_ENABLED, SettingRefresh.LISTENER)
        .described("Vibrate on keypress", "Gives a short vibration for each key you press.")
        .saidAs("the keyboard vibrates too much", "stop the keyboard buzzing",
            "I want to feel the keys");

    /**
     * Under the Trmx desktop, the extra-keys row above the keyboard; off by default (#424). Not
     * offered by the Assistant.
     */
    @NonNull
    public static final SettingDeclaration TRMX_EXTRA_KEYS = SettingDeclaration.bool(
        "terl.extra_keys", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_TRMX_EXTRA_KEYS,
        TERMUX_APP.DEFAULT_VALUE_TRMX_EXTRA_KEYS, SettingRefresh.RESTYLE).described("Extra keys row",
        "The old extra-keys strip. It never shows: its keys are Dock buttons, arranged in the Dock editor.")
        .saidAs("show the extra keys", "bring back the key row above the keyboard").notOffered();

    /**
     * Under the Trmx desktop, the control bar's Drawer item in Home's row; on by default (#436).
     * Not offered by the Assistant.
     */
    @NonNull
    public static final SettingDeclaration TRMX_DRAWER_TOOL = SettingDeclaration.bool(
        "terl.drawer_tool", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_TRMX_DRAWER_TOOL,
        TERMUX_APP.DEFAULT_VALUE_TRMX_DRAWER_TOOL, SettingRefresh.RESTYLE).described("Drawer item",
        "Shows the drawer's button in Home's bottom row.")
        .saidAs("show the drawer button", "hide the drawer button").notOffered();

    /**
     * Under the Trmx desktop, the side the control bar's rail stands down in landscape (#427). Its
     * row comes with the Control bar card (#452); it is not offered by the Assistant.
     */
    @NonNull
    public static final SettingDeclaration BAR_RAIL_SIDE = SettingDeclaration.choice(
        "bar.rail_side", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TRMX_BAR_RAIL_SIDE, Arrays.asList("right", "left"),
        Arrays.asList(TERMUX_APP.TRMX_BAR_RAIL_SIDE_RIGHT, TERMUX_APP.TRMX_BAR_RAIL_SIDE_LEFT),
        "right", false, SettingRefresh.RESTYLE).described("Dock side in landscape",
        "Which side of the screen the Dock stands on when the phone is turned sideways.")
        .saidAs("move the dock to the left in landscape", "put the dock on the other side")
        .notOffered();

    /** The side Dock's size in landscape: its icons, letters and buttons, and its width. The Dock card's slider writes it. */
    @NonNull
    public static final SettingDeclaration BAR_RAIL_SIZE = SettingDeclaration.integer(
        "bar.rail_size", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_TRMX_BAR_RAIL_SIZE,
        TERMUX_APP.MIN_TRMX_BAR_RAIL_SIZE, TERMUX_APP.MAX_TRMX_BAR_RAIL_SIZE, TERMUX_APP.STEP_TRMX_BAR_RAIL_SIZE,
        TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_RAIL_SIZE, SettingRefresh.RESTYLE).described("Dock size in landscape",
        "How big the Dock and its icons are when the phone is turned sideways, in percent; smaller leaves more room for your windows.")
        .saidAs("make the dock smaller in landscape", "bigger dock icons when the phone is sideways",
            "the dock takes too much room in landscape")
        .notOffered();

    /**
     * Under the Trmx desktop, the AI page: the Assistant as a page to the left of Home 1 (ADR 0043),
     * off by default. Its row is Trmx Settings › Home; not offered by the Assistant.
     */
    @NonNull
    public static final SettingDeclaration HOME_AI_PAGE = SettingDeclaration.bool(
        "home.ai_page", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_TRMX_AI_PAGE,
        TERMUX_APP.DEFAULT_VALUE_TRMX_AI_PAGE, SettingRefresh.LISTENER).described("AI page",
        "Adds the Assistant as a page to the left of your first Home page.")
        .saidAs("where is the assistant", "add the AI page", "I want to chat with the assistant",
            "remove the assistant page").notOffered();

    /** Home's icons, widgets and pages stay as they are placed until this is off again. */
    @NonNull
    public static final SettingDeclaration HOME_LOCK_LAYOUT = SettingDeclaration.bool(
        "home.lock_layout", SettingDeclaration.Store.APP_PREFERENCES,
        "app_launcher_home_layout_locked", false, SettingRefresh.RESTYLE).described(
        "Lock Home layout",
        "Stops icons and widgets from being moved by accident. Taps still open them.")
        .saidAs("unlock Home", "I can't move the icons on Home", "Home is locked",
            "stop my icons from moving by accident");

    // ---- Home's icons and labels (Settings › Home; the Home card holds Labels too) ----

    /** Whether Home's icons and folders carry their names (the Home card's Labels). */
    @NonNull
    public static final SettingDeclaration HOME_LABELS = SettingDeclaration.bool(
        "home.labels", SettingDeclaration.Store.APP_PREFERENCES, "app_launcher_home_labels_shown",
        true, SettingRefresh.RESTYLE).described("Labels",
        "Shows the names under Home's icons and folders.")
        .saidAs("hide the app names on Home", "show the names under the icons",
            "no text under the icons");

    /** The size of the names under Home's icons and folders. */
    @NonNull
    public static final SettingDeclaration HOME_LABEL_SIZE = SettingDeclaration.choice(
        "home.label_size", SettingDeclaration.Store.APP_PREFERENCES, "app_launcher_home_label_size",
        Arrays.asList("small", "default", "large"), Arrays.asList("small", "default", "large"),
        "default", true, SettingRefresh.RESTYLE).described("Label size",
        "How large the names under Home's icons and folders are.")
        .saidAs("the names on Home are too small", "make the icon labels bigger",
            "make the app names smaller");

    /** A soft shadow under Home's names. */
    @NonNull
    public static final SettingDeclaration HOME_LABEL_SHADOW = SettingDeclaration.bool(
        "home.label_shadow", SettingDeclaration.Store.APP_PREFERENCES,
        "app_launcher_home_label_shadow", true, SettingRefresh.RESTYLE).described("Label shadow",
        "Puts a soft shadow under Home's names, so they read on a light wallpaper.")
        .saidAs("can't read the app names on a light wallpaper", "remove the shadow under the labels");

    /** A long name under a Home icon may take a second line. */
    @NonNull
    public static final SettingDeclaration HOME_LABEL_TWO_LINES = SettingDeclaration.bool(
        "home.label_two_lines", SettingDeclaration.Store.APP_PREFERENCES,
        "app_launcher_home_label_two_lines", false, SettingRefresh.RESTYLE).described(
        "Two-line labels", "Lets a long name under a Home icon take a second line.")
        .saidAs("app names are cut off", "show the whole app name");

    /** How tightly a Home folder packs its apps. */
    @NonNull
    public static final SettingDeclaration HOME_FOLDERS = SettingDeclaration.choice(
        "home.folders", SettingDeclaration.Store.APP_PREFERENCES, "app_launcher_home_folder_density",
        Arrays.asList("compact", "default", "comfortable"),
        Arrays.asList("compact", "default", "comfortable"), "default", true,
        SettingRefresh.RESTYLE).described("Folders", "How tightly a Home folder packs its apps.")
        .saidAs("folders are too crowded", "fit more apps in a folder");

    /** The face of the numbers on Home's clock and widgets. */
    @NonNull
    public static final SettingDeclaration HOME_NUMERALS = SettingDeclaration.choice(
        "home.numerals", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_APP_LAUNCHER_BUILTIN_WIDGET_STYLE, Arrays.asList("sans", "mono"),
        Arrays.asList("sans", "mono"), TERMUX_APP.DEFAULT_APP_LAUNCHER_BUILTIN_WIDGET_STYLE, false,
        SettingRefresh.RESTYLE).described("Widget numerals",
        "Whether Home's clock and widgets draw their numbers in a sans or a monospaced face.")
        .saidAs("change the clock's font", "use monospaced numbers on the widgets");

    /** App icons drawn in grey. */
    @NonNull
    public static final SettingDeclaration HOME_MONOCHROME_ICONS = SettingDeclaration.bool(
        "home.monochrome_icons", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_APP_LAUNCHER_BW_ICONS, TERMUX_APP.DEFAULT_APP_LAUNCHER_BW_ICONS,
        SettingRefresh.RESTYLE).described("Monochrome icons", "Draws every app icon in grey.")
        .saidAs("make the icons black and white", "the icons are too colourful");

    // ---- Keys: the leader every desktop binding starts from ----

    /**
     * The leader (ADR 0042): the Trmx key, Ctrl+Alt, or a Custom chord ({@code keys.leader_chord},
     * which the app's adapter judges). The launcher's preference listener re-reads it.
     */
    @NonNull
    public static final SettingDeclaration KEYS_LEADER = SettingDeclaration.choice("keys.leader",
        SettingDeclaration.Store.APP_PREFERENCES, "keys_leader",
        Arrays.asList("terl", "ctrl+alt", "custom"), Arrays.asList("terl", "ctrl+alt", "custom"),
        "terl", false, SettingRefresh.LISTENER).described("Leader",
        "What starts every shortcut: the Trmx key (Ctrl+Alt on a hardware keyboard), Ctrl+Alt, "
            + "or keys you choose.")
        .saidAs("my shortcuts clash with an app", "Ctrl+Alt shortcuts get in the way",
            "change the shortcut key", "use a different key for shortcuts");

    /**
     * The launcher keyboard's layout under Trmx. Custom is the user's own layout.xml; the app's
     * TrmxKeyboardLayout holds the same names.
     */
    @NonNull
    public static final SettingDeclaration KEYBOARD_LAYOUT = SettingDeclaration.choice(
        "keyboard.layout", SettingDeclaration.Store.APP_PREFERENCES, "terl_keyboard_layout",
        Arrays.asList("qwerty", "qwertz", "azerty", "dvorak", "colemak", "custom"),
        Arrays.asList("qwerty", "qwertz", "azerty", "dvorak", "colemak", "custom"), "qwerty", false,
        SettingRefresh.LISTENER).described("Keyboard layout",
        "The letters the launcher keyboard types: QWERTY, QWERTZ, AZERTY, Dvorak, Colemak, or "
            + "your own layout.")
        .saidAs("I use a different keyboard layout", "switch to dvorak", "use azerty",
            "the keys are in the wrong place");

    /**
     * The old Reading switch (#428), kept so scripts and terl.conf lines still work: an alias of
     * {@link #BAR_STATUS_PLACE} (#492) that {@code SettingAliases} reads and writes. Off hides
     * status and keeps its last place; on puts it back there; it reads off exactly while status is
     * hidden. Not offered by the Assistant.
     */
    @NonNull
    public static final SettingDeclaration BAR_READING = SettingDeclaration.bool(
        "bar.reading", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_TRMX_BAR_READING,
        TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_READING, SettingRefresh.RESTYLE).described("Status shown",
        "Shows status where it last stood, or hides it. Status says where.")
        .saidAs("show the battery on the bar", "hide the reading on the bar").notOffered();

    /**
     * How the dock's indicators read (#493): the glyphs alone, or each with its percentage where
     * the dock has the room. The Dock card's Indicators row writes it.
     */
    @NonNull
    public static final SettingDeclaration BAR_READING_DETAIL = SettingDeclaration.choice(
        "bar.reading_detail", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TRMX_BAR_READING_DETAIL,
        Arrays.asList(TERMUX_APP.TRMX_BAR_READING_DETAIL_GLYPHS, TERMUX_APP.TRMX_BAR_READING_DETAIL_VALUES),
        Arrays.asList(TERMUX_APP.TRMX_BAR_READING_DETAIL_GLYPHS, TERMUX_APP.TRMX_BAR_READING_DETAIL_VALUES),
        TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_READING_DETAIL, false, SettingRefresh.RESTYLE).described("Indicators",
        "Shows the processor, memory and battery as glyphs, or with their percentage beside them.")
        .saidAs("show the battery percentage in the dock", "show numbers beside the dock's glyphs")
        .notOffered();

    /** The processor reading in the dock's status, on by default. The Dock card's Readings row writes it. */
    @NonNull
    public static final SettingDeclaration BAR_SHOW_CPU = barReading("bar.show_processor",
        TERMUX_APP.KEY_TRMX_BAR_SHOW_CPU, "Processor", "Shows how busy the processor is in the dock's status.",
        "hide the processor in the dock");

    /** The memory reading in the dock's status, on by default. */
    @NonNull
    public static final SettingDeclaration BAR_SHOW_RAM = barReading("bar.show_memory",
        TERMUX_APP.KEY_TRMX_BAR_SHOW_RAM, "Memory", "Shows how much memory is in use in the dock's status.",
        "hide the memory in the dock");

    /** The battery reading in the dock's status, on by default. */
    @NonNull
    public static final SettingDeclaration BAR_SHOW_BATTERY = barReading("bar.show_battery",
        TERMUX_APP.KEY_TRMX_BAR_SHOW_BATTERY, "Battery", "Shows the battery's charge in the dock's status.",
        "hide the battery in the dock");

    /** The weather reading in the dock's status, on by default. */
    @NonNull
    public static final SettingDeclaration BAR_SHOW_WEATHER = barReading("bar.show_weather",
        TERMUX_APP.KEY_TRMX_BAR_SHOW_WEATHER, "Weather", "Shows the weather and temperature in the dock's status.",
        "hide the weather in the dock");

    /** What is playing, in the weather's place while something plays; on by default. */
    @NonNull
    public static final SettingDeclaration BAR_SHOW_MEDIA = barReading("bar.show_media",
        TERMUX_APP.KEY_TRMX_BAR_SHOW_MEDIA, "Now playing",
        "Shows what is playing in the dock's status, in the weather's place.",
        "hide the music in the dock");

    /** Swiping on the Dock moves between places, as a flick on the four-arrow button does; on by default. */
    @NonNull
    public static final SettingDeclaration DOCK_SWIPE_NAVIGATES = SettingDeclaration.bool(
        "gestures.dock_swipe", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TRMX_DOCK_SWIPE_NAVIGATES, TERMUX_APP.DEFAULT_VALUE_TRMX_DOCK_SWIPE_NAVIGATES,
        SettingRefresh.LISTENER).described("Swipe on the Dock to move",
            "Swipe the Dock or a window's title bar to move to the next window or Workspace.")
        .saidAs("I want to swipe on the dock to switch windows", "move between windows from the dock");

    /** Holding a Dock button shows what it does; on by default. */
    @NonNull
    public static final SettingDeclaration DOCK_HINTS = SettingDeclaration.bool(
        "gestures.dock_hints", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TRMX_DOCK_HINTS, TERMUX_APP.DEFAULT_VALUE_TRMX_DOCK_HINTS,
        SettingRefresh.LISTENER).described("Button hints",
            "Hold a Dock button to see what it does. Turn this off to hold the key itself, as in Termux.")
        .saidAs("what does this dock button do", "stop showing hints when I hold a dock key",
            "hold ctrl on the dock");

    /** A small name under each of the Dock's icon buttons; on for a new install. */
    @NonNull
    public static final SettingDeclaration DOCK_NAMES = SettingDeclaration.bool(
        "dock.button_names", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TRMX_DOCK_NAMES, TERMUX_APP.DEFAULT_VALUE_TRMX_DOCK_NAMES,
        SettingRefresh.LISTENER).described("Button names",
            "Shows a small name under each icon on the Dock.")
        .saidAs("label the dock buttons", "hide the text under the dock icons");

    /** Which way a swipe on the Dock moves: with the finger (the default), or the way it points. */
    @NonNull
    public static final SettingDeclaration DOCK_SWIPE_DIRECTION = SettingDeclaration.choice(
        "gestures.dock_swipe_direction", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TRMX_DOCK_SWIPE_DIRECTION,
        Arrays.asList(TERMUX_APP.TRMX_DOCK_SWIPE_NATURAL, TERMUX_APP.TRMX_DOCK_SWIPE_DIRECTIONAL),
        Arrays.asList(TERMUX_APP.TRMX_DOCK_SWIPE_NATURAL, TERMUX_APP.TRMX_DOCK_SWIPE_DIRECTIONAL),
        TERMUX_APP.DEFAULT_VALUE_TRMX_DOCK_SWIPE_DIRECTION, false, SettingRefresh.LISTENER)
        .described("Swipe direction",
            "Whether a swipe on the Dock moves the screen with your finger, as Home's pages do, or goes the way you swipe.")
        .saidAs("swiping on the dock goes the wrong way", "invert the dock swipe",
            "natural swiping on the dock", "dock swipe feels backwards");

    @NonNull
    private static SettingDeclaration barReading(@NonNull String id, @NonNull String key, @NonNull String title,
                                                 @NonNull String description, @NonNull String said) {
        return SettingDeclaration.bool(id, SettingDeclaration.Store.APP_PREFERENCES, key,
            TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_SHOW_READING, SettingRefresh.RESTYLE).described(title, description)
            .saidAs(said).notOffered();
    }

    /**
     * How many apps a page of the dock's app row holds (#501); 0 is as many as fit, and a number is
     * held to what fits. The Dock card's Apps per page writes it.
     */
    @NonNull
    public static final SettingDeclaration BAR_APPS_PER_PAGE = SettingDeclaration.integer(
        "bar.apps_per_page", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_TRMX_BAR_APPS_PER_PAGE,
        TERMUX_APP.MIN_TRMX_BAR_APPS_PER_PAGE, TERMUX_APP.MAX_TRMX_BAR_APPS_PER_PAGE, 1,
        TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_APPS_PER_PAGE, SettingRefresh.RESTYLE).described("Apps per page",
        "How many apps each page of the dock holds; 0 fits as many as the dock has room for.")
        .saidAs("fewer apps in the dock", "show five apps in the dock").notOffered();

    /** How big the dock's app icons are, in percent of their own size; the Pinned apps item's Icon size writes it. */
    @NonNull
    public static final SettingDeclaration BAR_APP_ICON_SIZE = SettingDeclaration.integer(
        "bar.app_icon_size", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_TRMX_BAR_APP_ICON_SIZE,
        TERMUX_APP.MIN_TRMX_BAR_APP_ICON_SIZE, TERMUX_APP.MAX_TRMX_BAR_APP_ICON_SIZE, 10,
        TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_APP_ICON_SIZE, SettingRefresh.RESTYLE).described("Dock icon size",
        "How big the app icons in the dock are, in percent; 200 makes them as big as the dock has room for.")
        .saidAs("bigger icons in the dock", "make the dock icons smaller", "make the dock icons as big as they go").notOffered();

    /** The space between two of the dock's app icons, in dp; -1 spreads them evenly. The Pinned apps item's Spacing writes it. */
    @NonNull
    public static final SettingDeclaration BAR_APP_GAP = SettingDeclaration.integer(
        "bar.app_gap", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_TRMX_BAR_APP_GAP,
        TERMUX_APP.MIN_TRMX_BAR_APP_GAP, TERMUX_APP.MAX_TRMX_BAR_APP_GAP, 1,
        TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_APP_GAP, SettingRefresh.RESTYLE).described("Dock icon spacing",
        "The space between the app icons in the dock, in dp; -1 spreads them evenly across it.")
        .saidAs("more space between dock icons", "pack the dock icons closer").notOffered();

    /**
     * Where status stands (#492): in the dock, on top under Android's status bar, or hidden. The
     * Dock card's Status row writes it.
     */
    @NonNull
    public static final SettingDeclaration BAR_STATUS_PLACE = SettingDeclaration.choice(
        "bar.status_place", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TRMX_BAR_STATUS_PLACE,
        Arrays.asList(TERMUX_APP.TRMX_BAR_STATUS_DOCK, TERMUX_APP.TRMX_BAR_STATUS_TOP, TERMUX_APP.TRMX_BAR_STATUS_HIDDEN),
        Arrays.asList(TERMUX_APP.TRMX_BAR_STATUS_DOCK, TERMUX_APP.TRMX_BAR_STATUS_TOP, TERMUX_APP.TRMX_BAR_STATUS_HIDDEN),
        TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_STATUS_PLACE, false, SettingRefresh.RESTYLE).described("Status",
        "Shows the indicators and weather in the dock, in a bar at the top, or not at all.")
        .saidAs("move the status to the top", "hide the status bar in the dock").notOffered();


    /**
     * Under the Trmx desktop, the one Margin in dp (#499; the windows' Gap of #423, whose id and key
     * it keeps): the air between windows and between the control bar and the screen's edges; 0
     * stands the bar flush. Not offered by the Assistant.
     */
    @NonNull
    public static final SettingDeclaration WINDOWS_GAP = SettingDeclaration.integer(
        "windows.gap", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_TRMX_WINDOWS_GAP,
        TERMUX_APP.MIN_TRMX_WINDOWS_GAP, TERMUX_APP.MAX_TRMX_WINDOWS_GAP, 1,
        TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_GAP, SettingRefresh.RESTYLE).described("Margin",
        "The air around the dock at the screen's edges, in dp. 0 stands the dock flush.")
        .saidAs("make the bar flush",
            "the bar floats too far from the edge").notOffered();

    /**
     * The control bar's own margin before #499 folded it into the one Margin: a retired id that
     * {@code SettingAliases} answers as {@link #WINDOWS_GAP}, so an old terl.conf or Copy as config
     * line still applies. Not in {@link #ALL}: nothing lists, exports or offers it.
     */
    @NonNull
    public static final SettingDeclaration BAR_MARGIN = SettingDeclaration.integer(
        "bar.margin", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_TRMX_WINDOWS_GAP,
        TERMUX_APP.MIN_TRMX_WINDOWS_GAP, TERMUX_APP.MAX_TRMX_WINDOWS_GAP, 1,
        TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_GAP, SettingRefresh.RESTYLE).described("Margin",
        "The same Margin as windows.gap.").notOffered();

    /** Whether the focused window wears a rim (#423). */
    @NonNull
    public static final SettingDeclaration WINDOWS_RIM = SettingDeclaration.bool(
        "windows.rim", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_TRMX_WINDOWS_RIM,
        TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_RIM, SettingRefresh.RESTYLE).described("Rim",
        "A line round the window that has the keys.").saidAs("I can't tell which window is focused")
        .notOffered();

    /**
     * The rim's colour (#423): the primary, secondary or tertiary colour of the theme. Edit mode
     * also stores a custom colour here ({@code #RRGGBBAA}, its last pair the opacity), which is not
     * one of the names; no name is offered for it.
     */
    @NonNull
    public static final SettingDeclaration WINDOWS_RIM_COLOUR = SettingDeclaration.choice(
        "windows.rim_colour", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TRMX_WINDOWS_RIM_COLOUR,
        Arrays.asList("primary", "secondary", "tertiary"),
        Arrays.asList("primary", "secondary", "tertiary"),
        "primary", false, SettingRefresh.RESTYLE).orFreeform(SettingDeclarations::rimColourStored)
        .described("Border colour",
        "The colour of the focused window's border: one of the theme's colours, or a custom colour in edit mode.")
        .saidAs("change the window border colour", "the focused window outline colour").notOffered();

    private static final String[] LEGACY_RIM_NAMES = {"white", "red", "orange", "green", "blue"};
    private static final String[] LEGACY_RIM_HEX = {"#FFFFFFFF", "#EF5350FF", "#FFA726FF", "#66BB6AFF", "#42A5F5FF"};

    /**
     * The rim colour a text stands for, as stored: {@code #RRGGBB} or {@code #RRGGBBAA} (upper
     * case, opaque when no alpha is given), the earlier format's {@code accent} as {@code primary}
     * and its five named colours as their hex; null for anything else.
     */
    @Nullable
    static String rimColourStored(@NonNull String text) {
        String name = text.trim().toLowerCase(Locale.ROOT);
        if (name.equals("accent")) return "primary";
        for (int i = 0; i < LEGACY_RIM_NAMES.length; i++) {
            if (LEGACY_RIM_NAMES[i].equals(name)) return LEGACY_RIM_HEX[i];
        }
        String hex = name.startsWith("#") ? name.substring(1) : name;
        if (hex.length() != 6 && hex.length() != 8) return null;
        for (int i = 0; i < hex.length(); i++) {
            if (Character.digit(hex.charAt(i), 16) < 0) return null;
        }
        return "#" + hex.toUpperCase(Locale.ROOT) + (hex.length() == 6 ? "FF" : "");
    }

    /** The gap between windows in dp: desktop tiles, apart from the Margin the dock keeps. */
    @NonNull
    public static final SettingDeclaration WINDOWS_TILE_GAP = SettingDeclaration.integer(
        "windows.tile_gap", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_TRMX_WINDOWS_TILE_GAP,
        TERMUX_APP.MIN_TRMX_WINDOWS_TILE_GAP, TERMUX_APP.MAX_TRMX_WINDOWS_TILE_GAP, 1,
        TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_TILE_GAP, SettingRefresh.RESTYLE).described("Gap",
        "The air between windows, in dp.")
        .saidAs("windows are too close together", "put more space between the windows").notOffered()
        .resetBy(SettingDeclaration.ResetGroup.APPEARANCE);

    /** The windows' corner radius in dp: Global's Corners (-1) until they take their own. */
    @NonNull
    public static final SettingDeclaration WINDOWS_CORNERS = SettingDeclaration.integer(
        "windows.corners", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_TRMX_WINDOWS_CORNERS,
        TERMUX_APP.TRMX_WINDOWS_CORNERS_FOLLOW_GLOBAL, TERMUX_APP.MAX_TRMX_WINDOWS_CORNERS, 1,
        TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_CORNERS, SettingRefresh.RESTYLE).described("Corners",
        "How round the windows' corners are, in dp; -1 follows Global's Corners.")
        .saidAs("make the windows square", "the windows are too round").notOffered()
        .resetBy(SettingDeclaration.ResetGroup.APPEARANCE);

    /** The keyboard keys' corner radius in dp: Global's Corners (-1) until they take their own. */
    @NonNull
    public static final SettingDeclaration KEYBOARD_KEY_CORNERS = SettingDeclaration.integer(
        "keyboard.key_corners", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_IN_APP_KEYBOARD_OWN_KEY_CORNERS, TERMUX_APP.IN_APP_KEYBOARD_KEY_CORNERS_FOLLOW_GLOBAL,
        TERMUX_APP.MAX_IN_APP_KEYBOARD_OWN_KEY_CORNERS, 1, TERMUX_APP.IN_APP_KEYBOARD_KEY_CORNERS_FOLLOW_GLOBAL,
        SettingRefresh.RESTYLE).described("Key corners",
        "How round the launcher keyboard's keys are, in dp; -1 follows Global's Corners.")
        .saidAs("make the keys square", "the keys are too round", "round the keyboard keys more")
        .notOffered().resetBy(SettingDeclaration.ResetGroup.APPEARANCE);

    /** Which edge of its window the titlebar sits on. */
    @NonNull
    public static final SettingDeclaration WINDOWS_TITLE_BAR = SettingDeclaration.choice(
        "windows.title_bar", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_TRMX_WINDOWS_TITLE_BAR,
        Arrays.asList("top", "bottom", "off"),
        Arrays.asList(TERMUX_APP.TRMX_WINDOWS_TITLE_BAR_TOP, TERMUX_APP.TRMX_WINDOWS_TITLE_BAR_BOTTOM,
            TERMUX_APP.TRMX_WINDOWS_TITLE_BAR_OFF),
        TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_TITLE_BAR, false, SettingRefresh.RESTYLE)
        .described("Title bar", "Whether each window's title bar sits at its top or its bottom edge, or is off.")
        .saidAs("put the window title bar at the bottom", "move the window title bars", "hide the title bars")
        .notOffered()
        .resetBy(SettingDeclaration.ResetGroup.APPEARANCE);

    /** Whether a terminal alone in its window keeps the frame a split wears (2026-12-16); off leaves it bare. */
    @NonNull
    public static final SettingDeclaration WINDOWS_FRAME_SINGLE_PANE = SettingDeclaration.bool(
        "windows.frame_single_pane", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TRMX_WINDOWS_FRAME_SINGLE_PANE, TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_FRAME_SINGLE_PANE,
        SettingRefresh.RESTYLE).described("Frame a single terminal",
        "Show the border and title bar when a window holds one terminal.")
        .saidAs("put a border round a single window", "make one window fill the screen")
        .notOffered();

    /** {@link #WINDOWS_FRAME_SINGLE_PANE} for a Linux app or the X11 Display (2026-12-23). */
    @NonNull
    public static final SettingDeclaration WINDOWS_FRAME_SINGLE_DISPLAY = SettingDeclaration.bool(
        "windows.frame_single_display", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TRMX_WINDOWS_FRAME_SINGLE_DISPLAY, TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_FRAME_SINGLE_DISPLAY,
        SettingRefresh.RESTYLE).described("Frame a single Display",
        "Show the border and title bar when a window holds one Linux app or the Display.")
        .saidAs("put a border round a single Linux app", "make the Display fill the screen")
        .notOffered();

    /** How much an unfocused window is dimmed, in percent (#423). */
    @NonNull
    public static final SettingDeclaration WINDOWS_UNFOCUSED_DIM = SettingDeclaration.integer(
        "windows.unfocused_dim", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TRMX_WINDOWS_UNFOCUSED_DIM, TERMUX_APP.MIN_TRMX_WINDOWS_UNFOCUSED_DIM,
        TERMUX_APP.MAX_TRMX_WINDOWS_UNFOCUSED_DIM, 5,
        TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_UNFOCUSED_DIM, SettingRefresh.RESTYLE)
        .described("Dim other panes", "How much the panes you are not typing in are darkened, in percent.")
        .saidAs("dim the windows I'm not typing in").notOffered();

    /** A Linux window's opacity in percent (#423); an app may have its own. */
    @NonNull
    public static final SettingDeclaration LINUX_OPACITY = SettingDeclaration.integer(
        "linux.opacity", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_TRMX_LINUX_OPACITY,
        TERMUX_APP.MIN_TRMX_LINUX_OPACITY, TERMUX_APP.MAX_TRMX_LINUX_OPACITY, 5,
        TERMUX_APP.DEFAULT_VALUE_TRMX_LINUX_OPACITY, SettingRefresh.RESTYLE).described("Opacity",
        "How see-through Linux windows are, in percent. An app's own page can set its own.")
        .saidAs("make Linux windows see-through").notOffered();

    /**
     * Fold panes into tabs (#487): the pane in front takes the room and the others wait as
     * capsules above the Dock, keyboard up or down; off keeps every pane as laid out and the
     * keyboard shortens them. Not offered by the Assistant.
     */
    @NonNull
    public static final SettingDeclaration WINDOWS_KEYBOARD = SettingDeclaration.bool(
        "windows.keyboard", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_TRMX_WINDOWS_FOLD_TABS,
        TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_FOLD_TABS, SettingRefresh.RESTYLE)
        .described("Fold panes into tabs", "Shows one pane at a time, full size, with the others as pills above the Dock.")
        .saidAs("the keyboard squashes my windows", "windows get too small when I type",
            "fold the other windows when typing", "one pane at a time").notOffered();

    /** Where the Workspaces stand against Home: under Home's pages, or on one strip beside them. */
    @NonNull
    public static final SettingDeclaration WORKSPACES_PLACE = SettingDeclaration.choice(
        "workspaces.place", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TRMX_WORKSPACES_PLACE,
        Arrays.asList(TERMUX_APP.TRMX_WORKSPACES_PLACE_BELOW, TERMUX_APP.TRMX_WORKSPACES_PLACE_BESIDE),
        Arrays.asList(TERMUX_APP.TRMX_WORKSPACES_PLACE_BELOW, TERMUX_APP.TRMX_WORKSPACES_PLACE_BESIDE),
        TERMUX_APP.DEFAULT_VALUE_TRMX_WORKSPACES_PLACE, false, SettingRefresh.LISTENER)
        .described("Workspaces",
            "Whether Workspaces stand below Home's pages, or beside them on one sideways row.")
        .saidAs("put the workspaces next to home", "swipe sideways between workspaces",
            "workspaces should be below home");

    /** The face the Dock's clock wears from two lines tall; chosen in the clock's card. */
    @NonNull
    public static final SettingDeclaration DOCK_CLOCK_FACE = SettingDeclaration.choice(
        "dock.clock_face", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TRMX_DOCK_CLOCK_FACE, TERMUX_APP.TRMX_DOCK_CLOCK_FACES, TERMUX_APP.TRMX_DOCK_CLOCK_FACES,
        TERMUX_APP.DEFAULT_VALUE_TRMX_DOCK_CLOCK_FACE, false, SettingRefresh.LISTENER)
        .described("Dock clock face",
            "The face the clock in the dock wears when it is two or three rows tall.")
        .saidAs("change the dock clock", "analog clock in the dock");

    /** How the Dock's navigation item looks; chosen in its card. */
    @NonNull
    public static final SettingDeclaration DOCK_NAVIGATION_LOOK = SettingDeclaration.choice(
        "dock.navigation_look", SettingDeclaration.Store.APP_PREFERENCES,
        TERMUX_APP.KEY_TRMX_DOCK_NAVIGATION_LOOK,
        Arrays.asList(TERMUX_APP.TRMX_DOCK_NAVIGATION_ARROWS, TERMUX_APP.TRMX_DOCK_NAVIGATION_LINE),
        Arrays.asList(TERMUX_APP.TRMX_DOCK_NAVIGATION_ARROWS, TERMUX_APP.TRMX_DOCK_NAVIGATION_LINE),
        TERMUX_APP.DEFAULT_VALUE_TRMX_DOCK_NAVIGATION_LOOK, false, SettingRefresh.LISTENER)
        .described("Navigation button look",
            "Whether the navigation button in the dock is four arrows or a line; both point the way you are heading as you swipe.")
        .saidAs("make the dock arrows a line", "change the four arrows in the dock");

    // ---- The Assistant's agent: what an online model's answers are made with. None is offered by the
    // Assistant: it does not set its own terms. ----

    /**
     * When the agent asks before it does something. Not exported either: a settings file it could
     * apply would loosen it unseen.
     */
    @NonNull
    public static final SettingDeclaration ASSISTANT_ASK_BEFORE = SettingDeclaration.choice(
        "assistant.ask_before", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_ASSISTANT_ASK_BEFORE,
        Arrays.asList(TERMUX_APP.ASSISTANT_ASK_EVERY_CHANGE, TERMUX_APP.ASSISTANT_ASK_FILES_AND_SETTINGS,
            TERMUX_APP.ASSISTANT_ASK_DELETING_ONLY),
        Arrays.asList(TERMUX_APP.ASSISTANT_ASK_EVERY_CHANGE, TERMUX_APP.ASSISTANT_ASK_FILES_AND_SETTINGS,
            TERMUX_APP.ASSISTANT_ASK_DELETING_ONLY),
        TERMUX_APP.ASSISTANT_ASK_FILES_AND_SETTINGS, false, SettingRefresh.LISTENER).described("Ask before",
        "What the Assistant asks you about before it does it, with an online model.")
        .saidAs("stop the assistant asking before every command", "the assistant asks too often",
            "ask me before the assistant changes anything").notOffered().notExported();

    /** Whether an online model is asked for its mood. */
    @NonNull
    public static final SettingDeclaration ASSISTANT_MOODS = SettingDeclaration.bool(
        "assistant.moods", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_ASSISTANT_MOODS,
        true, SettingRefresh.LISTENER).described("Moods on the face",
        "The Assistant's face shows how the chat feels to an online model. Adds a few lines to its instructions.")
        .saidAs("the assistant's face shows no emotions", "stop the face from changing its mood").notOffered();

    /** How freely the agent's model picks its words. */
    @NonNull
    public static final SettingDeclaration ASSISTANT_TEMPERATURE = SettingDeclaration.choice(
        "assistant.temperature", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_ASSISTANT_TEMPERATURE,
        temperatures(), temperatures(), TERMUX_APP.ASSISTANT_DEFAULT, false, SettingRefresh.LISTENER)
        .described("Temperature", "How varied an online model's answers are: low is steady, high is surprising.")
        .shownAs("default, 0–2", "default")
        .saidAs("make the assistant more creative", "make the assistant more predictable").notOffered();

    /** How long the agent's model thinks before it answers. */
    @NonNull
    public static final SettingDeclaration ASSISTANT_THINKING = SettingDeclaration.choice(
        "assistant.thinking", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_ASSISTANT_THINKING,
        Arrays.asList(TERMUX_APP.ASSISTANT_DEFAULT, "low", "medium", "high"),
        Arrays.asList(TERMUX_APP.ASSISTANT_DEFAULT, "low", "medium", "high"),
        TERMUX_APP.ASSISTANT_DEFAULT, false, SettingRefresh.LISTENER)
        .described("Thinking", "How long an online model thinks before it answers.")
        .saidAs("the assistant thinks too long", "make the assistant think harder").notOffered();

    /** How much of a chat the agent's model takes. */
    @NonNull
    public static final SettingDeclaration ASSISTANT_CONTEXT_WINDOW = SettingDeclaration.choice(
        "assistant.context_window", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_ASSISTANT_CONTEXT_WINDOW,
        Arrays.asList(TERMUX_APP.ASSISTANT_AUTO, "8k", "16k", "32k", "64k", "128k", "200k", "400k", "1m"),
        Arrays.asList(TERMUX_APP.ASSISTANT_AUTO, "8k", "16k", "32k", "64k", "128k", "200k", "400k", "1m"),
        TERMUX_APP.ASSISTANT_AUTO, false, SettingRefresh.LISTENER)
        .described("Context window", "How much of a chat your online model can take at once, in tokens.")
        .saidAs("the chat is too long for the model", "my model has a larger context window").notOffered();

    /** Whether the agent sums up the older part of a chat that has grown long. */
    @NonNull
    public static final SettingDeclaration ASSISTANT_SUMMARISE = SettingDeclaration.bool(
        "assistant.summarise_long_chats", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_ASSISTANT_SUMMARISE,
        true, SettingRefresh.LISTENER).described("Summarise long chats",
        "Sums up the older part of a long chat, so the Assistant can go on with it.")
        .saidAs("the assistant forgets the start of the chat", "stop summarising my chats").notOffered();

    /** The length, in tokens, at which it does. */
    @NonNull
    public static final SettingDeclaration ASSISTANT_SUMMARISE_AT = SettingDeclaration.choice(
        "assistant.summarise_at", SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_ASSISTANT_SUMMARISE_AT,
        Arrays.asList(TERMUX_APP.ASSISTANT_AUTO, "50k", "100k", "200k", "500k"),
        Arrays.asList(TERMUX_APP.ASSISTANT_AUTO, "50k", "100k", "200k", "500k"),
        TERMUX_APP.ASSISTANT_AUTO, false, SettingRefresh.LISTENER)
        .described("Summarise at", "How long a chat gets before its older part is summed up, in tokens.")
        .saidAs("long chats cost too much", "summarise my chats sooner").notOffered();

    /** The default, then 0 to 2 in tenths. */
    @NonNull
    private static List<String> temperatures() {
        List<String> values = new ArrayList<>();
        values.add(TERMUX_APP.ASSISTANT_DEFAULT);
        for (int tenths = 0; tenths <= 20; tenths++)
            values.add(tenths % 10 == 0 ? String.valueOf(tenths / 10) : tenths / 10 + "." + tenths % 10);
        return values;
    }

    /** A token count as the choices above name it: {@code 200k}, {@code 1m}; 0 for {@code auto} and anything else. */
    public static int tokens(@NonNull String choice) {
        int unit = choice.endsWith("m") ? 1_000_000 : choice.endsWith("k") ? 1_000 : 0;
        try {
            return unit == 0 ? 0 : unit * Integer.parseInt(choice.substring(0, choice.length() - 1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Every declaration, in the order {@code config list} shows them. */
    @NonNull
    public static final List<SettingDeclaration> ALL =
        Collections.unmodifiableList(Arrays.asList(THEME_MODE, TERMINAL_CONTRAST,
            ANIMATION_SPEED, PAGE_TRANSITION, IDLE_ANIMATIONS, IDLE_TEAR_RATE, CURSOR_TRAIL,
            WALLPAPER_PARALLAX, REDUCE_IDLE, GLASS_REFRACTION,
            TERMINAL_EFFECT, TERMINAL_CONTROL_STYLE, TERMINAL_EFFECT_STRENGTH, TERMINAL_EFFECT_CURVE, TERMINAL_SCREEN_EVENTS, TERMINAL_EFFECT_COMPOSITE, STATUS_BATTERY,
            STATUS_MEDIA, STATUS_WEATHER, STATUS_CLOCK_AM_PM, DOCK_STYLE, NOTIFICATION_DOTS,
            NOTIFICATION_BADGE_STYLE, QUICK_REPLY_SWIPE, DRAWER_SEARCH_ON_OPEN, OPEN_ONLY_MATCH,
            PALETTE_GLANCE, SEARCH_PREFIX_ENABLED,
            TERMINAL_CORE, TERMINAL_SCROLLBACK, TERMINAL_BELL, TERMINAL_CURSOR_STYLE,
            TERMINAL_CURSOR_BLINK, TERMINAL_CURSOR_ANIMATION, TERMINAL_CURSOR_COMMANDS, TERMINAL_ADAPTIVE_LEGIBILITY, LINUX_DISPLAY_SERVER, LINUX_APPS_ALONE, CUTOUT_MODE,
            CUTOUT_INSET, KEYBOARD_KEY_SOUND, KEYBOARD_KEY_POPUP, KEYBOARD_HAPTICS,
            TRMX_EXTRA_KEYS, TRMX_DRAWER_TOOL, BAR_RAIL_SIDE, BAR_RAIL_SIZE, BAR_READING, BAR_READING_DETAIL, BAR_SHOW_CPU, BAR_SHOW_RAM, BAR_SHOW_BATTERY, BAR_SHOW_WEATHER, BAR_SHOW_MEDIA, BAR_APPS_PER_PAGE, BAR_APP_ICON_SIZE, BAR_APP_GAP, BAR_STATUS_PLACE, DOCK_HINTS, DOCK_NAMES, DOCK_SWIPE_NAVIGATES, DOCK_SWIPE_DIRECTION,
            HOME_LABELS, HOME_LABEL_SIZE, HOME_LABEL_SHADOW,
            HOME_LABEL_TWO_LINES, HOME_FOLDERS, HOME_NUMERALS, HOME_AI_PAGE, HOME_LOCK_LAYOUT, HOME_MONOCHROME_ICONS,
            WINDOWS_GAP, WINDOWS_TILE_GAP, WINDOWS_CORNERS, KEYBOARD_KEY_CORNERS, WINDOWS_TITLE_BAR, WINDOWS_FRAME_SINGLE_PANE, WINDOWS_FRAME_SINGLE_DISPLAY, WINDOWS_RIM, WINDOWS_RIM_COLOUR, WINDOWS_UNFOCUSED_DIM, WINDOWS_KEYBOARD,
            WORKSPACES_PLACE,
            DOCK_CLOCK_FACE,
            DOCK_NAVIGATION_LOOK,
            ASSISTANT_ASK_BEFORE, ASSISTANT_MOODS, ASSISTANT_TEMPERATURE, ASSISTANT_THINKING, ASSISTANT_CONTEXT_WINDOW,
            ASSISTANT_SUMMARISE, ASSISTANT_SUMMARISE_AT,
            LINUX_OPACITY,
            KEYS_LEADER,
            KEYBOARD_LAYOUT,
            VIBRATION, LAUNCHER_VIBRATION, SHOW_IN_RECENTS, SOUND, MEDIA_CONTROLS));

    /**
     * The app-preferences keys the {@code group} reset removes: its declarations' keys, and the
     * font size families' ({@link FontSizeSettingsAdapter#resetKeyPrefixes}, per display).
     */
    @NonNull
    public static Set<String> resetKeys(@NonNull SettingDeclaration.ResetGroup group) {
        Set<String> keys = new HashSet<>();
        for (SettingDeclaration declaration : ALL) {
            if (declaration.resetGroup == group
                && declaration.store == SettingDeclaration.Store.APP_PREFERENCES)
                keys.add(declaration.key);
        }
        return keys;
    }

    /** Whether the {@code group} reset removes {@code key}, a declared key or a font size's. */
    public static boolean resets(@NonNull SettingDeclaration.ResetGroup group, @NonNull String key) {
        return resetKeys(group).contains(key) || FontSizeSettingsAdapter.resets(group, key);
    }

    /**
     * The declaration whose key is {@code key} in the app preferences, else null. Font sizes are
     * not here: their range depends on the screen ({@link FontSizeSettingsAdapter}).
     */
    @Nullable
    public static SettingDeclaration forPreferenceKey(@NonNull String key) {
        for (SettingDeclaration declaration : ALL) {
            if (declaration.store == SettingDeclaration.Store.APP_PREFERENCES
                && declaration.key.equals(key)) return declaration;
        }
        return null;
    }

    /**
     * The blink rate a stored {@code terminal-cursor-blink-rate} puts in force, read as Termux reads
     * it: a rate inside the terminal's range blinks, anything else (0, too fast, too slow, not a
     * number) is off and reads 0.
     */
    public static int cursorBlinkRate(@Nullable String stored) {
        if (stored == null) return 0;
        try {
            int rate = Integer.parseInt(stored.trim());
            return rate >= TermuxPropertyConstants.IVALUE_TERMINAL_CURSOR_BLINK_RATE_MIN
                && rate <= TermuxPropertyConstants.IVALUE_TERMINAL_CURSOR_BLINK_RATE_MAX ? rate : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** A stored blink rate as the Blink choice reads it ({@link #cursorBlinkRate}): on or off. */
    @NonNull
    static String cursorBlinkStored(@Nullable String stored) {
        return cursorBlinkRate(stored) > 0 ? Integer.toString(CURSOR_BLINK_ON_RATE) : "0";
    }

    @NonNull
    private static List<String> contrastLevels() {
        List<String> values = new ArrayList<>();
        for (TerminalContrastLevel level : TerminalContrastLevel.values()) values.add(level.value);
        return values;
    }
}
