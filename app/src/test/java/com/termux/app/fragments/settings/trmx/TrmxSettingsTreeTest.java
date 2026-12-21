package com.termux.app.fragments.settings.trmx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.fragment.app.Fragment;

import com.termux.app.fragments.settings.SettingsTree;
import com.termux.app.settings.InputMethodAdapter;
import com.termux.app.settings.LowMemoryPresetAdapter;
import com.termux.app.settings.UseAsAdapter;
import com.termux.shared.termux.settings.registry.InMemorySettingStore;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Trmx's Settings tree: Home, Workspace, AI, Keyboard &amp; input and System (round 3 of
 * 2026-11-28), each holding everything about its place; no page deeper than two levels, every row
 * a registry declaration, v1's On-device AI pages under AI, and none of the rows that retire with
 * v1's surfaces.
 */
public class TrmxSettingsTreeTest {

    private static final String PAGES = "com.termux.app.fragments.settings.termux.";

    /** The registry the device builds, as far as Trmx's rows reach: the declarations and adapters. */
    static SettingsRegistry registry(InMemorySettingStore store) {
        return new SettingsRegistry(which -> store, SettingDeclarations.ALL, Arrays.asList(
            new LowMemoryPresetAdapter(new LowMemoryPresetAdapter.Preset() {
                boolean on;
                @Override public boolean isOn() { return on; }
                @Override public void turnOn() { on = true; }
                @Override public void turnOff() { on = false; }
            }),
            new com.termux.app.settings.LiveBlurSettingAdapter(
                new com.termux.app.settings.LiveBlurSettingAdapter.Memory(false)),
            new com.termux.app.settings.SearchPrefixSettingAdapter(store),
            new UseAsAdapter(new UseAsAdapter.Store() {
                String held;
                @Override public String read() { return held; }
                @Override public void write(String value) { held = value; }
            }),
            new com.termux.app.settings.StartInAdapter(new com.termux.app.settings.StartInAdapter.Store() {
                String held;
                @Override public String read() { return held; }
                @Override public void write(String value) { held = value; }
            }),
            new InputMethodAdapter(new InputMethodAdapter.Store() {
                boolean builtIn = true;
                boolean android = true;
                @Override public boolean builtIn() { return builtIn; }
                @Override public boolean android() { return android; }
                @Override public void write(boolean b, boolean a) { builtIn = b; android = a; }
            })));
    }

    @Test
    public void sixGroupsInRootOrder() {
        assertEquals(Arrays.asList(TrmxSettingsTree.Group.HOME, TrmxSettingsTree.Group.GESTURES,
            TrmxSettingsTree.Group.WORKSPACE,
            TrmxSettingsTree.Group.AI, TrmxSettingsTree.Group.KEYBOARD,
            TrmxSettingsTree.Group.SYSTEM), TrmxSettingsTree.groups());
    }

    /** Gestures: the Dock's hints and swipe switches head it, then Home's gesture rows, then the terminal swipe. */
    @Test
    public void gesturesHoldTheDockSwitchesThenTheHomeAndTerminalSwipes() {
        assertEquals(TrmxSettingsTree.Group.GESTURES, groupOf(SettingDeclarations.DOCK_SWIPE_NAVIGATES.id));
        List<String> keys = keys(TrmxSettingsTree.Group.GESTURES);
        assertEquals("terl_heading_" + com.termux.R.string.trmx_settings_heading_gestures_dock, keys.get(0));
        assertEquals(SettingDeclarations.DOCK_HINTS.id, keys.get(1));
        assertEquals(SettingDeclarations.DOCK_SWIPE_NAVIGATES.id, keys.get(2));
        assertEquals(SettingDeclarations.DOCK_SWIPE_DIRECTION.id, keys.get(3));
        // Home's rows stand on the page itself, no page deeper; the terminal swipe under Workspace.
        assertEquals("terl_heading_" + com.termux.R.string.trmx_settings_heading_gestures_home, keys.get(4));
        assertEquals(Arrays.asList("app_launcher_home_palette_gesture", "app_launcher_home_gesture_swipe_down",
            "app_launcher_home_gesture_double_tap", "app_launcher_home_gesture_two_finger_up",
            "app_launcher_home_gesture_two_finger_down", "home_gestures_helper"), keys.subList(5, 11));
        assertEquals("terl_heading_" + com.termux.R.string.trmx_settings_heading_gestures_workspace, keys.get(11));
        assertEquals("terminal_body_swipe", keys.get(12));
        assertEquals(13, keys.size());
        for (String key : keys.subList(5, 11))
            assertEquals(key, TrmxSettingsTree.Group.GESTURES, TrmxSettingsTree.groupHoldingHomeRow(key));
        assertEquals(TrmxSettingsTree.Group.GESTURES, TrmxSettingsTree.groupHoldingHomeRow("terminal_body_swipe"));
        assertEquals("true", registry(new InMemorySettingStore()).get(SettingDeclarations.DOCK_SWIPE_NAVIGATES.id));
        assertEquals("a swipe on the Dock follows the finger unless asked otherwise", "natural",
            registry(new InMemorySettingStore()).get(SettingDeclarations.DOCK_SWIPE_DIRECTION.id));
    }

    /** The group a setting row stands in. */
    private static TrmxSettingsTree.Group groupOf(String id) {
        TrmxSettingsTree.Item item = TrmxSettingsTree.setting(id);
        assertNotNull(id + " has no row", item);
        return item.group;
    }

    /** The group linking v1's (or Trmx's own) {@code page}. */
    private static TrmxSettingsTree.Group groupLinking(String page) {
        TrmxSettingsTree.Group group = TrmxSettingsTree.groupLinking(page);
        assertNotNull(page + " is linked nowhere", group);
        return group;
    }

    @Test
    public void everyRowStandsUnderThePlaceItAffects() {
        // Home: the drawer, notifications, wallpaper, the AI page, icons and labels.
        for (String id : Arrays.asList(SettingDeclarations.HOME_AI_PAGE.id,
                SettingDeclarations.DRAWER_SEARCH_ON_OPEN.id,
                SettingDeclarations.HOME_LABEL_SIZE.id, SettingDeclarations.HOME_LABEL_TWO_LINES.id,
                SettingDeclarations.HOME_LABEL_SHADOW.id, SettingDeclarations.HOME_FOLDERS.id,
                SettingDeclarations.HOME_MONOCHROME_ICONS.id,
                SettingDeclarations.NOTIFICATION_DOTS.id,
                SettingDeclarations.WALLPAPER_PARALLAX.id)) {
            assertEquals(id, TrmxSettingsTree.Group.HOME, groupOf(id));
        }
        assertEquals(TrmxSettingsTree.Group.HOME, groupLinking(PAGES + "AppDrawerPreferencesFragment"));
        assertEquals(TrmxSettingsTree.Group.HOME, groupLinking(PAGES + "NotificationHistoryFragment"));
        // Workspace: windows, terminals, Linux apps and the display.
        for (String id : Arrays.asList(SettingDeclarations.TERMINAL_SCROLLBACK.id,
                SettingDeclarations.TERMINAL_BELL.id, SettingDeclarations.TERMINAL_CORE.id,
                SettingDeclarations.LINUX_DISPLAY_SERVER.id, SettingDeclarations.WINDOWS_KEYBOARD.id,
                SettingDeclarations.WORKSPACES_PLACE.id,
                SettingDeclarations.SEARCH_PREFIX_ENABLED.id,
                com.termux.app.settings.SearchPrefixSettingAdapter.ID,
                SettingDeclarations.OPEN_ONLY_MATCH.id)) {
            assertEquals(id, TrmxSettingsTree.Group.WORKSPACE, groupOf(id));
        }
        for (String page : Arrays.asList("TerminalClipboardPreferencesFragment",
                "GraphicsAccelerationFragment", "DesktopsPreferencesFragment",
                "TermuxFontsPreferencesFragment")) {
            assertEquals(page, TrmxSettingsTree.Group.WORKSPACE, groupLinking(PAGES + page));
        }
        // AI: v1's On-device AI pages and the free online assistant.
        assertEquals(TrmxSettingsTree.Group.AI, groupLinking(PAGES + "TaiPreferencesFragment"));
        assertEquals(TrmxSettingsTree.Group.AI, groupLinking(TrmxSettingsTree.FREE_ASSISTANT_PAGE));
        // Keyboard & input: every keyboard setting and the keyboard over the display.
        for (String id : Arrays.asList(InputMethodAdapter.ID, SettingDeclarations.KEYS_LEADER.id,
                SettingDeclarations.KEYBOARD_LAYOUT.id, SettingDeclarations.KEYBOARD_HAPTICS.id)) {
            assertEquals(id, TrmxSettingsTree.Group.KEYBOARD, groupOf(id));
        }
        // The old strip's switch and editor are gone: one action arranges the Dock instead.
        assertNull(TrmxSettingsTree.setting(SettingDeclarations.TRMX_EXTRA_KEYS.id));
        assertNull(TrmxSettingsTree.linkTo(PAGES + "ExtraKeysEditorFragment"));
        assertTrue(keys(TrmxSettingsTree.Group.KEYBOARD).contains(
            TrmxSettingsTree.ACTION_KEY_PREFIX + TrmxSettingsTree.ACTION_ARRANGE_DOCK));
        for (String page : Arrays.asList("KeyboardColorSchemeFragment",
                "KeyboardVoicePreferencesFragment", "KeyboardHardwarePreferencesFragment",
                "X11DisplayInputPreferencesFragment")) {
            assertEquals(page, TrmxSettingsTree.Group.KEYBOARD, groupLinking(PAGES + page));
        }
        assertEquals(TrmxSettingsTree.Group.KEYBOARD, groupLinking(TrmxSettingsTree.BINDINGS_PAGE));
        // System: the rest.
        assertEquals(TrmxSettingsTree.Group.SYSTEM, groupOf(LowMemoryPresetAdapter.ID));
        for (String id : Arrays.asList(UseAsAdapter.ID, SettingDeclarations.LIVE_WINDOWS.id,
                com.termux.app.settings.LiveBlurSettingAdapter.ID,
                SettingDeclarations.GLASS_REFRACTION.id, SettingDeclarations.ANIMATION_SPEED.id)) {
            assertEquals(id, TrmxSettingsTree.Group.SYSTEM, groupOf(id));
        }
        assertEquals(TrmxSettingsTree.Group.SYSTEM,
            groupLinking(PAGES + "BackupRestorePreferencesFragment"));
    }

    /** Developer 12-10: home is chosen in Overview ("Set as home"); Settings has no Start in row. */
    @Test
    public void homeIsChosenInOverviewNotOnHomesPage() {
        for (TrmxSettingsTree.Group group : TrmxSettingsTree.Group.values()) {
            org.junit.Assert.assertFalse(group.name(), keys(group).contains(com.termux.app.settings.StartInAdapter.ID));
        }
    }

    /** The rows that moved in the 2026-12-03 reorganisation stand where it put them, in order. */
    @Test
    public void theReorganisedPagesListTheirRowsInOrder() {
        List<String> system = keys(TrmxSettingsTree.Group.SYSTEM);
        assertEquals(UseAsAdapter.ID, system.get(0));
        int battery = system.indexOf("terl_heading_" + com.termux.R.string.trmx_settings_heading_battery);
        assertEquals(1, battery);
        assertEquals(Arrays.asList(SettingDeclarations.REDUCE_IDLE.id, LowMemoryPresetAdapter.ID,
            "terl_heading_" + com.termux.R.string.settings_performance_glass_header,
            SettingDeclarations.GLASS_REFRACTION.id, com.termux.app.settings.LiveBlurSettingAdapter.ID,
            "terl_heading_" + com.termux.R.string.settings_performance_motion_header,
            SettingDeclarations.LIVE_WINDOWS.id, SettingDeclarations.ANIMATION_SPEED.id),
            system.subList(battery + 1, battery + 9));

        List<String> home = keys(TrmxSettingsTree.Group.HOME);
        assertFalse(home.contains(UseAsAdapter.ID));
        assertFalse(home.contains(SettingDeclarations.MOST_USED_PAGE.id));
        assertFalse(home.contains(TrmxSettingsTree.CARD_KEY_PREFIX + "HOME"));
        int drawer = home.indexOf(PAGES + "AppDrawerPreferencesFragment");
        assertEquals(Arrays.asList(PAGES + "AppDrawerPreferencesFragment",
            SettingDeclarations.DRAWER_SEARCH_ON_OPEN.id,
            TrmxSettingsTree.ACTION_KEY_PREFIX + TrmxSettingsTree.ACTION_RESET_USAGE_RANKING),
            home.subList(drawer, drawer + 3));
        assertNull(TrmxSettingsTree.linkTo(PAGES + "LauncherSearchPreferencesFragment"));

        List<String> workspace = keys(TrmxSettingsTree.Group.WORKSPACE);
        assertFalse(workspace.contains(TrmxSettingsTree.CARD_KEY_PREFIX + "WINDOWS"));
        int search = workspace.indexOf("terl_heading_" + com.termux.R.string.trmx_settings_heading_search);
        assertTrue(search > workspace.indexOf(PAGES + "X11DisplayTroubleshootingPreferencesFragment"));
        assertEquals(Arrays.asList(SettingDeclarations.SEARCH_PREFIX_ENABLED.id,
            com.termux.app.settings.SearchPrefixSettingAdapter.ID,
            SettingDeclarations.OPEN_ONLY_MATCH.id,
            SettingDeclarations.PALETTE_GLANCE.id,
            "terl_heading_" + com.termux.R.string.trmx_settings_heading_cutout),
            workspace.subList(search + 1, search + 6));
    }

    private static List<String> keys(TrmxSettingsTree.Group group) {
        List<String> keys = new java.util.ArrayList<>();
        for (TrmxSettingsTree.Item item : TrmxSettingsTree.items(group)) keys.add(item.key());
        return keys;
    }

    @Test
    public void cardRowsOpenEditModeOnARealCard() {
        Set<String> cards = new HashSet<>();
        for (com.termux.app.editmode.EditModeController.Card card
                : com.termux.app.editmode.EditModeController.Card.values()) cards.add(card.name());
        int seen = 0;
        for (TrmxSettingsTree.Group group : TrmxSettingsTree.groups()) {
            for (TrmxSettingsTree.Item item : TrmxSettingsTree.items(group)) {
                if (item.kind != TrmxSettingsTree.Item.Kind.CARD) continue;
                seen++;
                assertTrue(item.page + " is no card", cards.contains(item.page));
                assertTrue(item.key().startsWith(TrmxSettingsTree.CARD_KEY_PREFIX));
            }
        }
        assertTrue(seen > 0);
    }

    @Test
    public void linuxAppsRowsNeedTheXServer() {
        TrmxSettingsTree.Item display = TrmxSettingsTree.linkTo(PAGES + "GraphicsAccelerationFragment");
        assertNotNull(display);
        assertEquals(TrmxSettingsTree.Need.X11_SERVER, display.need);
        TrmxSettingsTree.Item input = TrmxSettingsTree.linkTo(PAGES + "X11DisplayInputPreferencesFragment");
        assertNotNull(input);
        assertEquals(TrmxSettingsTree.Need.X11_SERVER, input.need);
        // The display server keeps its own, stricter need.
        assertEquals(TrmxSettingsTree.Need.WAYLAND,
            TrmxSettingsTree.setting(SettingDeclarations.LINUX_DISPLAY_SERVER.id).need);
        assertEquals(TrmxSettingsTree.Need.NOTHING,
            TrmxSettingsTree.setting(SettingDeclarations.TERMINAL_SCROLLBACK.id).need);
    }

    @Test
    public void noPageIsDeeperThanTwoLevels() throws Exception {
        // Level one is a group's page; everything on it opens a v1 page or is a row of its own.
        Set<String> groupPages = new HashSet<>();
        for (TrmxSettingsTree.Group group : TrmxSettingsTree.groups()) {
            if (TrmxSettingsTree.hostedPage(group) == null) groupPages.add(TrmxSettingsTree.pageOf(group));
        }
        for (TrmxSettingsTree.Group group : TrmxSettingsTree.groups()) {
            for (TrmxSettingsTree.Item item : TrmxSettingsTree.items(group)) {
                if (item.kind != TrmxSettingsTree.Item.Kind.LINK) continue;
                assertFalse(item.page + " is a group page under a group", groupPages.contains(item.page));
                if (!TrmxSettingsTree.isTrmxPage(item.page))
                    assertNotNull(item.page + " is not a v1 page", SettingsTree.find(item.page));
                Class<?> page = Class.forName(item.page, false, getClass().getClassLoader());
                assertTrue(item.page, Fragment.class.isAssignableFrom(page));
            }
        }
        for (String page : groupPages) {
            assertTrue(page, Fragment.class.isAssignableFrom(
                Class.forName(page, false, getClass().getClassLoader())));
        }
    }

    @Test
    public void everySettingRowIsADeclarationTheRegistryKnows() {
        SettingsRegistry registry = registry(new InMemorySettingStore());
        List<String> ids = TrmxSettingsTree.settingIds();
        assertFalse(ids.isEmpty());
        for (String id : ids) {
            SettingDeclaration declaration = registry.declaration(id);
            assertNotNull(id + " has no declaration", declaration);
            assertFalse(id + " has no title", declaration.title.isEmpty());
            assertFalse(id + " has no summary", declaration.summary.isEmpty());
            assertFalse(id + " has no phrases", declaration.phrases.isEmpty());
            assertNotNull(id + " reads no value", registry.get(id));
        }
    }

    @Test
    public void v1sOnDeviceAiPagesAreReachedUnderAi() {
        TrmxSettingsTree.Route runtime = TrmxSettingsTree.routeTo(PAGES + "TaiRuntimePreferencesFragment");
        assertNotNull(runtime);
        assertEquals(TrmxSettingsTree.Group.AI, runtime.group);
        assertFalse(runtime.startsAtHostedPage());
        assertEquals(2, runtime.pages.size());
        assertEquals(PAGES + "TaiPreferencesFragment", runtime.pages.get(0).className);
    }

    @Test
    public void aLinkedPagesOwnPagesAreReachedUnderItsGroup() {
        TrmxSettingsTree.Route clipboard = TrmxSettingsTree.routeTo(PAGES + "TerminalClipboardPreferencesFragment");
        assertNotNull(clipboard);
        assertEquals(TrmxSettingsTree.Group.WORKSPACE, clipboard.group);
        assertFalse(clipboard.startsAtHostedPage());
        assertEquals(1, clipboard.pages.size());
        // v1's pages Trmx does not open are not reached.
        assertNull(TrmxSettingsTree.routeTo(PAGES + "StatusBarPreferencesFragment"));
        assertNull(TrmxSettingsTree.routeTo(PAGES + "EssentialNotificationRulesFragment"));
    }

    /** Declarations of rows that retire with v1's surfaces. */
    private static final Set<String> RETIRED_IDS = new HashSet<>(Arrays.asList(
        SettingDeclarations.PAGE_TRANSITION.id, SettingDeclarations.DOCK_STYLE.id,
        SettingDeclarations.STATUS_BATTERY.id, SettingDeclarations.STATUS_MEDIA.id,
        SettingDeclarations.STATUS_WEATHER.id, SettingDeclarations.STATUS_CLOCK_AM_PM.id,
        SettingDeclarations.NOTIFICATION_BADGE_STYLE.id));

    /**
     * v1's pages holding retired rows: Shell and Start in (General), Empty Workspace and the Layout
     * editor rows (Home, Windows), Autocorrect (Typing), pinned notifications, Minimal mode and
     * page transition (General), dock styles (Dock), status bar rows, the floating and split
     * keyboard (Keyboard), and looks (Performance, Appearance).
     */
    private static final Set<String> RETIRED_PAGES = new HashSet<>(Arrays.asList(
        PAGES + "GeneralPreferencesFragment", PAGES + "HomePreferencesFragment",
        PAGES + "TerminalWindowsPreferencesFragment", PAGES + "TerminalPreferencesFragment",
        PAGES + "KeyboardTypingPreferencesFragment", PAGES + "EssentialNotificationRulesFragment",
        PAGES + "LauncherPreferencesFragment", PAGES + "StatusBarPreferencesFragment",
        PAGES + "KeyboardPreferencesFragment", PAGES + "PerformancePreferencesFragment",
        PAGES + "TermuxStylePreferencesFragment", PAGES + "NotificationsPreferencesFragment"));

    @Test
    public void retiredRowsAreGone() {
        for (String id : TrmxSettingsTree.settingIds()) {
            assertFalse(id + " retires", RETIRED_IDS.contains(id));
        }
        for (TrmxSettingsTree.Group group : TrmxSettingsTree.groups()) {
            assertFalse(RETIRED_PAGES.contains(TrmxSettingsTree.pageOf(group)));
            for (TrmxSettingsTree.Item item : TrmxSettingsTree.items(group)) {
                if (item.page != null) assertFalse(item.page + " holds retired rows",
                    RETIRED_PAGES.contains(item.page));
            }
        }
    }

    @Test
    public void everyRowKeyIsUniqueAcrossTheTree() {
        Set<String> keys = new HashSet<>();
        for (TrmxSettingsTree.Group group : TrmxSettingsTree.groups()) {
            for (TrmxSettingsTree.Item item : TrmxSettingsTree.items(group)) {
                assertTrue(item.key() + " twice", keys.add(item.key()));
            }
        }
    }
}
