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

    /** The group linking v1's (or Trmx's own) {@code page}. */
    private static TrmxSettingsTree.Group groupLinking(String page) {
        TrmxSettingsTree.Group group = TrmxSettingsTree.groupLinking(page);
        assertNotNull(page + " is linked nowhere", group);
        return group;
    }

    @Test
    public void theOldExtraKeysStripIsGone() {
        // The old strip's switch and editor are gone: one action arranges the Dock instead.
        assertNull(TrmxSettingsTree.setting(SettingDeclarations.TRMX_EXTRA_KEYS.id));
        assertNull(TrmxSettingsTree.linkTo(PAGES + "ExtraKeysEditorFragment"));
        assertTrue(keys(TrmxSettingsTree.Group.KEYBOARD).contains(
            TrmxSettingsTree.ACTION_KEY_PREFIX + TrmxSettingsTree.ACTION_ARRANGE_DOCK));
    }

    /** Developer 12-10: home is chosen in Overview ("Set as home"); Settings has no Start in row. */
    @Test
    public void homeIsChosenInOverviewNotOnHomesPage() {
        for (TrmxSettingsTree.Group group : TrmxSettingsTree.Group.values()) {
            org.junit.Assert.assertFalse(group.name(), keys(group).contains(com.termux.app.settings.StartInAdapter.ID));
        }
    }

    /** Rows the 2026-12-03 reorganisation took off a page stay off it. */
    @Test
    public void theReorganisedPagesStayWithoutTheRowsThatMoved() {
        List<String> home = keys(TrmxSettingsTree.Group.HOME);
        assertFalse(home.contains(UseAsAdapter.ID));
        assertFalse(home.contains(TrmxSettingsTree.CARD_KEY_PREFIX + "HOME"));
        assertNull(TrmxSettingsTree.linkTo(PAGES + "LauncherSearchPreferencesFragment"));
        assertFalse(keys(TrmxSettingsTree.Group.WORKSPACE).contains(TrmxSettingsTree.CARD_KEY_PREFIX + "WINDOWS"));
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

    /** Lost once when Settings was rebuilt: nothing else in the app opens setup again. */
    @Test
    public void systemOffersSetupAgain() {
        boolean offered = false;
        for (TrmxSettingsTree.Item item : TrmxSettingsTree.items(TrmxSettingsTree.Group.SYSTEM))
            offered |= item.kind == TrmxSettingsTree.Item.Kind.ACTION
                && TrmxSettingsTree.ACTION_RERUN_SETUP.equals(item.page);
        assertTrue(offered);
    }
}
