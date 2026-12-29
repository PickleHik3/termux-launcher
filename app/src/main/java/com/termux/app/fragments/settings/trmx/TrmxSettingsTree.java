package com.termux.app.fragments.settings.trmx;

import androidx.annotation.ArrayRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.fragments.settings.RegistryPreferenceDataStore;
import com.termux.app.fragments.settings.SettingsTree;
import com.termux.app.settings.InputMethodAdapter;
import com.termux.app.settings.EffectsPresetAdapter;
import com.termux.app.settings.SearchPrefixSettingAdapter;
import com.termux.app.settings.UseAsAdapter;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Trmx's Settings as plain data (spec "Edit mode and Settings", ADR 0040; decided again
 * 2026-11-28, round 3): Home, Workspace, AI, Keyboard &amp; input and System, each one page holding
 * everything about its place. A group's page holds setting rows, each a registry id whose
 * declaration gives its title, summary, kind and choices; links to v1 pages kept as they are (the
 * On-device AI pages among them); and card rows, which open edit mode on the card where a look is
 * changed. Nothing is deeper than two levels: the root lists the groups, a group's page lists its
 * rows and links.
 *
 * <p>Settings holds behaviour only; looks are changed in edit mode. Rows that retire with v1's
 * surfaces (page transition, dock styles, status bar rows, pinned notifications, the floating and
 * split keyboard, Autocorrect) are not here.
 */
public final class TrmxSettingsTree {

    private TrmxSettingsTree() {}

    private static final String PAGES = "com.termux.app.fragments.settings.termux.";
    private static final String SETTINGS = "com.termux.app.fragments.settings.";

    /** What a row needs from the phone or the build before it is shown. */
    public enum Need {
        NOTHING,
        /** A build with the X server: Workspace's Linux apps rows. */
        X11_SERVER,
        /** A build with the Wayland host: the display server row. */
        WAYLAND,
        /** A phone that can load libghostty: Terminal core. */
        TERMINAL_ENGINE,
        /** An Android that can draw the glass effects: System's Glass rows. */
        GLASS_EFFECTS
    }

    /** The groups, in the order the root lists them. */
    public enum Group {
        HOME("home", R.string.trmx_settings_group_home, R.string.trmx_settings_group_home_summary,
            R.drawable.ic_symbol_home, Need.NOTHING),
        GESTURES("gestures", R.string.trmx_settings_group_gestures,
            R.string.trmx_settings_group_gestures_summary, R.drawable.ic_ms_swipe, Need.NOTHING),
        WORKSPACE("workspace", R.string.trmx_settings_group_workspace,
            R.string.trmx_settings_group_workspace_summary, R.drawable.ic_symbol_stacks, Need.NOTHING),
        AI("ai", R.string.trmx_settings_group_ai, R.string.trmx_settings_group_ai_summary,
            R.drawable.ic_symbol_smart_toy, Need.NOTHING),
        KEYBOARD("keyboard", R.string.trmx_settings_group_keyboard,
            R.string.trmx_settings_group_keyboard_summary, R.drawable.ic_symbol_keyboard, Need.NOTHING),
        SYSTEM("system", R.string.trmx_settings_group_system,
            R.string.trmx_settings_group_system_summary, R.drawable.ic_symbol_tune, Need.NOTHING);

        /** The key of the group's row on the root. */
        @NonNull public final String key;
        @StringRes public final int titleRes;
        @StringRes public final int summaryRes;
        @DrawableRes public final int iconRes;
        @NonNull public final Need need;

        Group(@NonNull String key, @StringRes int titleRes, @StringRes int summaryRes,
              @DrawableRes int iconRes, @NonNull Need need) {
            this.key = key;
            this.titleRes = titleRes;
            this.summaryRes = summaryRes;
            this.iconRes = iconRes;
            this.need = need;
        }
    }

    /** One line of a group's page. */
    public static final class Item {
        public enum Kind {
            /** A section title over the rows after it. */
            HEADING,
            /** A setting: a registry id. */
            SETTING,
            /** A v1 page (or one of Trmx's own), opened as it is. */
            LINK,
            /** Edit mode, opened on a card: a look is changed where it is (ADR 0040). */
            CARD,
            /** A one-off action that is no setting (Reset usage ranking), run from its row. */
            ACTION,
            /**
             * One of v1's Home rows ({@code home_preferences.xml}), built here as it is there: its
             * key, title and store are v1's, and the gestures' choices are filled in code
             * ({@code HomeGesturesRows}).
             */
            HOME_ROW
        }

        @NonNull public final Kind kind;
        @NonNull public final Group group;
        /** A setting's registry id, or a Home row's v1 key; null otherwise. */
        @Nullable public final String id;
        /**
         * A link's page, by class name, a card row's card ({@code EditModeController.Card}) or an
         * action's name. For a setting, the page under its group that holds its row, when the group's
         * own page does not ({@link #rowKey} is that row); null otherwise.
         */
        @Nullable public final String page;
        /** A heading's, a link's or a card row's title; 0 for a setting, which {@link TrmxSettingWords} names. */
        @StringRes public final int titleRes;
        /** A link's or card row's one-line summary, or 0. */
        @StringRes public final int summaryRes;
        /** A choice's labels, in the declaration's order, or 0 to show its names. */
        @ArrayRes public final int labelsRes;
        @NonNull public final Need need;

        Item(@NonNull Kind kind, @NonNull Group group, @Nullable String id, @Nullable String page,
             @StringRes int titleRes, @StringRes int summaryRes, @ArrayRes int labelsRes,
             @NonNull Need need) {
            this.kind = kind;
            this.group = group;
            this.id = id;
            this.page = page;
            this.titleRes = titleRes;
            this.summaryRes = summaryRes;
            this.labelsRes = labelsRes;
            this.need = need;
        }

        /** The key the row goes by on its page: the setting's id, the linked page's name, the card's. */
        @NonNull
        public String key() {
            if (id != null) return id;
            if (kind == Kind.CARD) return CARD_KEY_PREFIX + page;
            if (kind == Kind.ACTION) return ACTION_KEY_PREFIX + page;
            if (page != null) return page;
            return "terl_heading_" + titleRes;
        }
    }

    /** Words people type for a linked page beside its title and summary, old names of it among them, or 0. */
    @StringRes
    static int searchWords(@Nullable String page) {
        return (PAGES + "KeyboardVoicePreferencesFragment").equals(page) ? R.string.help_topic_voice_aliases : 0;
    }

    /** A card row's key: this, then the card's name. */
    public static final String CARD_KEY_PREFIX = "terl_card_";

    /** An action row's key: this, then the action's name. */
    public static final String ACTION_KEY_PREFIX = "terl_action_";

    /** The action that closes Settings and opens the Dock editor over the live desktop. */
    public static final String ACTION_ARRANGE_DOCK = "ARRANGE_DOCK";
    /** Android's own choice of the phone's home app. */
    public static final String ACTION_HOME_APP = "HOME_APP";

    /** The action that clears the learned app-use ranking (the drawer's A-Z and search order). */
    public static final String ACTION_RESET_USAGE_RANKING = "RESET_USAGE_RANKING";

    /**
     * The key of Workspace's Linux apps heading: where the Display's own settings button lands,
     * Linux apps having one page in Settings.
     */
    @NonNull
    public static String linuxAppsHeadingKey() {
        return "terl_heading_" + R.string.trmx_settings_heading_linux_apps;
    }

    /** The page v1 already has for a group, opened as the group's own page: Settings › AI, for AI. */
    @Nullable
    public static String hostedPage(@NonNull Group group) {
        return group == Group.AI ? PAGES + "TaiPreferencesFragment" : null;
    }

    /** Trmx's own page under Keyboard &amp; input (not one of v1's): each action's key after the leader. */
    public static final String BINDINGS_PAGE =
        "com.termux.app.fragments.settings.trmx.TrmxKeyBindingsFragment";

    /** Trmx's own pages, linked from a group as v1's are, each with its title. */
    public static boolean isTrmxPage(@Nullable String page) {
        return BINDINGS_PAGE.equals(page) || TrmxChangedFragment.class.getName().equals(page);
    }

    private static final Map<Group, List<Item>> ITEMS = new EnumMap<>(Group.class);

    private static List<Item> sGroup;
    private static Group sCurrent;
    /** What the rows after the current heading need (a Linux apps section needs the X server). */
    private static Need sSection = Need.NOTHING;

    private static void group(@NonNull Group group) {
        sCurrent = group;
        sGroup = new ArrayList<>();
        sSection = Need.NOTHING;
        ITEMS.put(group, sGroup);
    }

    private static void heading(@StringRes int titleRes) {
        heading(titleRes, Need.NOTHING);
    }

    /** A heading whose section shows only where {@code need} is met. */
    private static void heading(@StringRes int titleRes, @NonNull Need need) {
        sSection = need;
        sGroup.add(new Item(Item.Kind.HEADING, sCurrent, null, null, titleRes, 0, 0, need));
    }

    private static void row(@NonNull String id) {
        row(id, 0, Need.NOTHING);
    }

    private static void row(@NonNull String id, @ArrayRes int labelsRes) {
        row(id, labelsRes, Need.NOTHING);
    }

    private static void row(@NonNull String id, @ArrayRes int labelsRes, @NonNull Need need) {
        sGroup.add(new Item(Item.Kind.SETTING, sCurrent, id, null, 0, 0, labelsRes, need(need)));
    }

    /**
     * A setting of this group whose row stands on {@code page}, one of the group's older pages. It is
     * a setting like any other (search finds it by its words, Changed settings lists and resets it);
     * only its row is drawn there.
     */
    private static void rowOn(@NonNull String id, @NonNull String page) {
        sGroup.add(new Item(Item.Kind.SETTING, sCurrent, id, page, 0, 0, 0, need(Need.NOTHING)));
    }

    /** The key of the row that holds {@code setting} on its {@link Item#page}; null for a group page's own row. */
    @Nullable
    public static String rowKey(@NonNull Item setting) {
        if (setting.kind != Item.Kind.SETTING || setting.page == null) return null;
        for (Map.Entry<String, String> row : RegistryPreferenceDataStore.ROWS.entrySet()) {
            if (row.getValue().equals(setting.id)) return row.getKey();
        }
        return null;
    }

    /** A link titled as v1 titles the page. */
    private static void link(@NonNull String page, @StringRes int summaryRes) {
        SettingsTree.Screen screen = SettingsTree.find(page);
        if (screen == null) throw new IllegalStateException("not a v1 page: " + page);
        link(page, screen.titleRes, summaryRes);
    }

    private static void link(@NonNull String page, @StringRes int titleRes, @StringRes int summaryRes) {
        sGroup.add(new Item(Item.Kind.LINK, sCurrent, null, page, titleRes, summaryRes, 0,
            need(Need.NOTHING)));
    }

    /** A row opening edit mode on {@code card}, an {@code EditModeController.Card}'s name. */
    private static void card(@NonNull String card, @StringRes int titleRes, @StringRes int summaryRes) {
        sGroup.add(new Item(Item.Kind.CARD, sCurrent, null, card, titleRes, summaryRes, 0,
            need(Need.NOTHING)));
    }

    /** One of v1's Home rows, by its key in {@code home_preferences.xml}. */
    private static void homeRow(@NonNull String key) {
        sGroup.add(new Item(Item.Kind.HOME_ROW, sCurrent, key, null, 0, 0, 0, need(Need.NOTHING)));
    }

    /** The group holding v1's Home row {@code key}, or null when no group builds it. */
    @Nullable
    public static Group groupHoldingHomeRow(@Nullable String key) {
        if (key == null) return null;
        for (Group group : Group.values()) {
            for (Item item : items(group)) {
                if (item.kind == Item.Kind.HOME_ROW && key.equals(item.id)) return group;
            }
        }
        return null;
    }

    /** A row that runs {@code action}, one of the {@code ACTION_} names. */
    private static void action(@NonNull String action, @StringRes int titleRes,
                               @StringRes int summaryRes) {
        sGroup.add(new Item(Item.Kind.ACTION, sCurrent, null, action, titleRes, summaryRes, 0,
            need(Need.NOTHING)));
    }

    /** A row's own need, else its section's. */
    @NonNull
    private static Need need(@NonNull Need own) {
        return own != Need.NOTHING ? own : sSection;
    }

    static {
        // Home: what Home is and holds. Home pages are arranged in edit mode (the Home card).
        // The AI page, left of Home 1 (ADR 0043), is a setting of the AI group.
        group(Group.HOME);
        // Home is chosen in Overview ("Set as home" on a Home page or Workspace 1); no row here.
        heading(R.string.trmx_settings_heading_home_pages);
        row(SettingDeclarations.HOME_LOCK_LAYOUT.id);
        heading(R.string.trmx_settings_heading_icons_labels);
        row(SettingDeclarations.HOME_LABELS.id);
        row(SettingDeclarations.HOME_LABEL_SIZE.id, R.array.trmx_settings_label_size_labels);
        row(SettingDeclarations.HOME_LABEL_TWO_LINES.id);
        row(SettingDeclarations.HOME_LABEL_SHADOW.id);
        row(SettingDeclarations.HOME_FOLDERS.id, R.array.trmx_settings_folders_labels);
        row(SettingDeclarations.HOME_MONOCHROME_ICONS.id);
        card("GLOBAL", R.string.trmx_settings_icon_pack_title, R.string.trmx_settings_icon_pack_summary);
        heading(R.string.trmx_settings_heading_drawer);
        link(PAGES + "AppDrawerPreferencesFragment", R.string.trmx_settings_drawer_title,
            R.string.trmx_settings_drawer_summary);
        row(SettingDeclarations.DRAWER_SEARCH_ON_OPEN.id);
        action(ACTION_RESET_USAGE_RANKING, R.string.settings_reset_usage_ranking_title,
            R.string.settings_reset_usage_ranking_summary);
        heading(R.string.trmx_settings_heading_notifications);
        row(SettingDeclarations.NOTIFICATION_DOTS.id);
        link(PAGES + "NotificationHistoryFragment", R.string.trmx_settings_history_summary);
        heading(R.string.trmx_settings_heading_wallpaper);
        row(SettingDeclarations.WALLPAPER_PARALLAX.id);

        // Gestures: how a swipe on the Dock moves, what a swipe or tap on Home's free space does,
        // and the swipe across a terminal. The Home and terminal rows are v1's, built here (their
        // choices are filled in code, with an app picker). v1's Quick reply switch is not here:
        // under Trmx the Dock's apps row always has its swipe-up, and the A-Z lock gesture is the
        // old bar's.
        group(Group.GESTURES);
        heading(R.string.trmx_settings_heading_gestures_dock);
        row(SettingDeclarations.DOCK_HINTS.id);
        row(SettingDeclarations.DOCK_SWIPE_NAVIGATES.id);
        row(SettingDeclarations.DOCK_SWIPE_DIRECTION.id, R.array.trmx_settings_dock_swipe_direction_labels);
        heading(R.string.trmx_settings_heading_gestures_home);
        homeRow("app_launcher_home_palette_gesture");
        homeRow("app_launcher_home_gesture_swipe_down");
        homeRow("app_launcher_home_gesture_double_tap");
        homeRow("app_launcher_home_gesture_two_finger_up");
        homeRow("app_launcher_home_gesture_two_finger_down");
        // Shown only while an action needs the accessibility service or Shizuku and neither is on.
        homeRow("home_gestures_helper");
        heading(R.string.trmx_settings_heading_gestures_workspace);
        homeRow("terminal_body_swipe");

        // Workspace: windows and what they do, terminals, Linux apps and the display.
        group(Group.WORKSPACE);
        heading(R.string.trmx_settings_heading_windows);
        row(SettingDeclarations.WORKSPACES_PLACE.id, R.array.trmx_settings_workspaces_place_labels);
        row(SettingDeclarations.WINDOWS_KEYBOARD.id);
        heading(R.string.trmx_settings_heading_terminals);
        row(SettingDeclarations.TERMINAL_SCROLLBACK.id);
        row(SettingDeclarations.TERMINAL_BELL.id, R.array.trmx_settings_bell_labels);
        row(SettingDeclarations.TERMINAL_CURSOR_COMMANDS.id);
        link(PAGES + "TermuxFontsPreferencesFragment", R.string.trmx_settings_fonts_summary);
        link(PAGES + "TuiAppThemesPreferencesFragment", R.string.trmx_settings_tool_colours_summary);
        link(PAGES + "TerminalClipboardPreferencesFragment", R.string.settings_terminal_sub_clipboard_title,
            R.string.trmx_settings_clipboard_summary);
        row(SettingDeclarations.TERMINAL_CORE.id, R.array.trmx_settings_terminal_core_labels,
            Need.TERMINAL_ENGINE);
        heading(R.string.trmx_settings_heading_linux_apps, Need.X11_SERVER);
        link(PAGES + "GuiAppsSetupGuideFragment", R.string.trmx_settings_linux_setup_summary);
        row(SettingDeclarations.LINUX_DISPLAY_SERVER.id, R.array.trmx_settings_display_server_labels,
            Need.WAYLAND);
        row(SettingDeclarations.LINUX_APPS_ALONE.id, 0, Need.WAYLAND);
        link(PAGES + "DesktopsPreferencesFragment", R.string.trmx_settings_desktops_summary);
        link(PAGES + "X11AppsPreferencesFragment", R.string.settings_x11_apps_title,
            R.string.trmx_settings_linux_apps_summary);
        link(PAGES + "X11DisplayResolutionPreferencesFragment", R.string.settings_x11_sub_resolution_summary);
        link(PAGES + "GraphicsAccelerationFragment", R.string.trmx_settings_graphics_summary);
        link(PAGES + "X11DisplayStartupPreferencesFragment", R.string.settings_x11_sub_startup_summary);
        link(PAGES + "LinuxEnvironmentFragment", R.string.settings_environment_summary);
        link(PAGES + "X11DisplayTroubleshootingPreferencesFragment",
            R.string.settings_x11_sub_troubleshooting_summary);
        heading(R.string.settings_x11_group_sound);
        row(SettingDeclarations.SOUND.id);
        row(SettingDeclarations.MEDIA_CONTROLS.id);
        heading(R.string.trmx_settings_heading_search);
        row(SettingDeclarations.SEARCH_PREFIX_ENABLED.id);
        row(SearchPrefixSettingAdapter.ID);
        row(SettingDeclarations.OPEN_ONLY_MATCH.id);
        row(SettingDeclarations.PALETTE_GLANCE.id);
        heading(R.string.trmx_settings_heading_cutout);
        row(SettingDeclarations.CUTOUT_MODE.id, R.array.trmx_settings_cutout_labels);
        row(SettingDeclarations.CUTOUT_INSET.id);

        // AI: the group is Settings › AI itself. The AI page, left of Home 1, is the Assistant's page:
        // its switch is the first row of Settings › AI › Assistant (decided 2026-12-29).
        group(Group.AI);
        rowOn(SettingDeclarations.HOME_AI_PAGE.id, PAGES + "AssistantPreferencesFragment");

        // Keyboard & input: every keyboard setting, the shortcuts and the keyboard over the display.
        group(Group.KEYBOARD);
        row(InputMethodAdapter.ID, R.array.trmx_settings_input_method_labels);
        heading(R.string.trmx_settings_heading_shortcuts);
        row(SettingDeclarations.KEYS_LEADER.id);
        link(BINDINGS_PAGE, R.string.trmx_settings_bindings_title, R.string.trmx_settings_bindings_summary);
        heading(R.string.trmx_settings_heading_launcher_keyboard);
        row(SettingDeclarations.KEYBOARD_LAYOUT.id, R.array.trmx_settings_keyboard_layout_labels);
        link(PAGES + "KeyboardLayoutEditorFragment", R.string.settings_keyboard_layout_editor_title,
            R.string.trmx_settings_custom_layout_summary);
        link(PAGES + "KeyboardLayoutPreferencesFragment", R.string.settings_keyboard_sub_layout_title,
            R.string.trmx_settings_layouts_summary);
        card("KEYBOARD", R.string.trmx_settings_keyboard_size_title,
            R.string.trmx_settings_keyboard_size_summary);
        link(PAGES + "KeyboardColorSchemeFragment", R.string.keyboard_theme_title,
            R.string.trmx_settings_keyboard_style_summary);
        row(SettingDeclarations.KEYBOARD_KEY_SOUND.id);
        row(SettingDeclarations.KEYBOARD_KEY_POPUP.id);
        row(SettingDeclarations.KEYBOARD_HAPTICS.id);
        heading(R.string.trmx_settings_heading_dock);
        action(ACTION_ARRANGE_DOCK, R.string.trmx_settings_arrange_dock_title,
            R.string.trmx_settings_arrange_dock_summary);
        row(SettingDeclarations.DOCK_NAMES.id);
        heading(R.string.trmx_settings_heading_voice);
        link(PAGES + "KeyboardVoicePreferencesFragment", R.string.trmx_settings_voice_summary);
        heading(R.string.trmx_settings_heading_hardware_keyboard);
        link(PAGES + "KeyboardHardwarePreferencesFragment", R.string.trmx_settings_hardware_summary);
        heading(R.string.trmx_settings_heading_display_input, Need.X11_SERVER);
        link(PAGES + "X11DisplayInputPreferencesFragment", R.string.trmx_settings_display_input_summary);

        // System: battery, backup, permissions, diagnostics, about and updates.
        group(Group.SYSTEM);
        row(UseAsAdapter.ID, R.array.trmx_settings_use_as_labels);
        action(ACTION_HOME_APP, R.string.first_launch_perm_home_app,
            R.string.settings_set_default_launcher_summary);
        row(SettingDeclarations.SHOW_IN_RECENTS.id);
        heading(R.string.settings_behavior_vibration_header);
        row(SettingDeclarations.VIBRATION.id);
        row(SettingDeclarations.LAUNCHER_VIBRATION.id);
        heading(R.string.trmx_settings_heading_battery);
        row(SettingDeclarations.REDUCE_IDLE.id);
        // The presets name where the switches around them stand; each switch says what it gives on
        // and gives up off (TrmxEffectRows).
        row(EffectsPresetAdapter.ID);
        heading(R.string.settings_performance_glass_header, Need.GLASS_EFFECTS);
        row(SettingDeclarations.GLASS_REFRACTION.id);
        row(com.termux.app.settings.LiveBlurSettingAdapter.ID);
        heading(R.string.settings_performance_motion_header);
        row(SettingDeclarations.ANIMATION_SPEED.id, R.array.trmx_settings_animation_speed_labels);
        heading(R.string.trmx_settings_heading_app);
        link(PAGES + "BackupRestorePreferencesFragment", R.string.settings_destination_backup_restore_summary);
        link(PAGES + "ServicesPermissionsPreferencesFragment",
            R.string.trmx_settings_permissions_summary);
        link(PAGES + "AdvancedDiagnosticsPreferencesFragment",
            R.string.settings_destination_advanced_diagnostics_summary);
        link(SETTINGS + "AboutSupportPreferencesFragment",
            R.string.settings_destination_about_support_summary);
        // The settings that differ from their defaults, shown before a reset (#507).
        link(TrmxChangedFragment.class.getName(), R.string.trmx_settings_changed_row_title,
            R.string.trmx_settings_changed_row_summary);
    }

    /** The key of System's Tips row (#443): a row of its own, not a declared setting. */
    public static final String TIPS_KEY = "terl_tips";
    /** The row that opens what setup still has going (#529). */
    public static final String SETUP_PROGRESS_KEY = "setup_progress";
    /** The row that starts the first launch's setup over. */
    public static final String SETUP_AGAIN_KEY = "setup_again";

    /** The groups, in root order. */
    @NonNull
    public static List<Group> groups() {
        return Collections.unmodifiableList(Arrays.asList(Group.values()));
    }

    /**
     * A group's page, top to bottom. A group v1 hosts ({@link #hostedPage}) has no page of rows: it
     * holds only the settings whose rows stand on its older pages ({@link Item#page}).
     */
    @NonNull
    public static List<Item> items(@NonNull Group group) {
        List<Item> items = ITEMS.get(group);
        return items == null ? Collections.emptyList() : Collections.unmodifiableList(items);
    }

    /** Every setting row's id, in tree order. */
    @NonNull
    public static List<String> settingIds() {
        Set<String> ids = new LinkedHashSet<>();
        for (Group group : Group.values()) {
            for (Item item : items(group)) if (item.kind == Item.Kind.SETTING) ids.add(item.id);
        }
        return new ArrayList<>(ids);
    }

    /** The setting item for {@code id}, wherever its row stands; null for an id that is no setting of any group. */
    @Nullable
    public static Item setting(@Nullable String id) {
        if (id == null) return null;
        for (Group group : Group.values()) {
            for (Item item : items(group)) {
                if (item.kind == Item.Kind.SETTING && id.equals(item.id)) return item;
            }
        }
        return null;
    }

    /** The link to {@code page} on a group's page, or null when no group links it. */
    @Nullable
    public static Item linkTo(@NonNull String page) {
        for (Group group : Group.values()) {
            for (Item item : items(group)) {
                if (item.kind == Item.Kind.LINK && page.equals(item.page)) return item;
            }
        }
        return null;
    }

    /** The group whose page links {@code page} (or hosts it), or null. */
    @Nullable
    public static Group groupLinking(@NonNull String page) {
        for (Group group : Group.values()) {
            if (page.equals(hostedPage(group))) return group;
            for (Item item : items(group)) {
                if (item.kind == Item.Kind.LINK && page.equals(item.page)) return group;
            }
        }
        return null;
    }

    /** The group page's fragment class for {@code group}: v1's page for a hosted group. */
    @NonNull
    public static String pageOf(@NonNull Group group) {
        String hosted = hostedPage(group);
        return hosted != null ? hosted : TrmxSettingsGroupFragment.className(group);
    }

    /**
     * How to reach v1's page {@code screen} from the root: the group, then the v1 pages from the
     * one the group links (or hosts) down to {@code screen}. Null for a page Trmx's Settings does
     * not reach.
     */
    @Nullable
    public static Route routeTo(@NonNull String screen) {
        List<SettingsTree.Screen> path = SettingsTree.path(screen);
        for (int i = 0; i < path.size(); i++) {
            Group group = groupLinking(path.get(i).className);
            if (group == null) continue;
            return new Route(group, new ArrayList<>(path.subList(i, path.size())));
        }
        return null;
    }

    /** Whether {@code page} is the keyboard's layout editor, which opens on a layout and not as a plain page. */
    public static boolean isLayoutEditor(@Nullable String page) {
        return page != null && page.endsWith(".KeyboardLayoutEditorFragment");
    }

    /** A way down to a v1 page: its group, then the v1 pages to open in order. */
    public static final class Route {
        @NonNull public final Group group;
        /** Starts with the page the group links, or with its hosted page. */
        @NonNull public final List<SettingsTree.Screen> pages;

        Route(@NonNull Group group, @NonNull List<SettingsTree.Screen> pages) {
            this.group = group;
            this.pages = Collections.unmodifiableList(pages);
        }

        /** Whether the first page is the group's own (hosted), not one its page links. */
        public boolean startsAtHostedPage() {
            return !pages.isEmpty() && pages.get(0).className.equals(hostedPage(group));
        }
    }
}
