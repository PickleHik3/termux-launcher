package com.termux.app.upgrade;

import android.app.Application;
import android.content.SharedPreferences;
import android.os.Build;

import com.termux.app.place.layout.LayoutStore;
import com.termux.app.terminal.TerminalWorkspaceStore;
import com.termux.app.tiling.TilingDesktopStore;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TrmxUpgradeTest {

    @Rule public final TemporaryFolder home = new TemporaryFolder();

    private Application app;
    private TermuxAppSharedPreferences prefs;
    private SharedPreferences store;

    /** v1 values the upgrade keeps. */
    private static final Map<String, Object> CARRIED = new HashMap<>();
    static {
        CARRIED.put(TERMUX_APP.KEY_IN_APP_KEYBOARD_LAYOUTS, "latn_qwerty_us");
        CARRIED.put(SettingDeclarations.KEYBOARD_KEY_SOUND.key, true);
        CARRIED.put(TERMUX_APP.KEY_TERMINAL_ENGINE, "ghostty");
        CARRIED.put(TERMUX_APP.KEY_X11_DISPLAY_DPI, 220);
        CARRIED.put(TERMUX_APP.KEY_APP_NOTIFICATION_HISTORY_PACKAGES, "a.b,c.d");
        CARRIED.put(TERMUX_APP.KEY_LAUNCHERCTL_ROOT_REBOOT, true);
        CARRIED.put(TERMUX_APP.KEY_APP_LAUNCHER_PINNED_ITEMS_V2, "[{\"pkg\":\"a.b\"}]");
        CARRIED.put(TERMUX_APP.KEY_APP_LAUNCHER_ICON_PACK_PACKAGE, "com.icons");
        CARRIED.put(TERMUX_APP.KEY_USE_AS, "launcher");
        CARRIED.put(TERMUX_APP.KEY_FIRST_RUN_CHAIN_DONE, true);
    }

    /** v1 values the upgrade removes: the look, the layout, retired rows, Trmx's own look. */
    private static final Map<String, Object> REMOVED = new HashMap<>();
    static {
        REMOVED.put(TERMUX_APP.KEY_TERMINAL_CORNER_RADIUS, 14);
        REMOVED.put(TERMUX_APP.KEY_SURFACE_MATERIAL, "glass");
        REMOVED.put(TERMUX_APP.KEY_APP_LAUNCHER_DOCK_STYLE, "floating");
        REMOVED.put(TERMUX_APP.KEY_APP_LAUNCHER_BAR_HEIGHT, 60);
        REMOVED.put(TERMUX_APP.KEY_CURRENT_SESSION, "a-session");
        REMOVED.put(SettingDeclarations.QUICK_REPLY_SWIPE.key, false);
        REMOVED.put(SettingDeclarations.STATUS_WEATHER.key, true);
        REMOVED.put(TERMUX_APP.KEY_TERMINAL_BODY_SWIPE, true);
        REMOVED.put("terl.look.id", "frost");
    }

    @Before
    public void setUp() {
        app = RuntimeEnvironment.getApplication();
        LayoutStore.prefs(app).edit().clear().commit();
        LayoutStore.shared(app).load();
        prefs = TermuxAppSharedPreferences.build(app, false);
        assertNotNull(prefs);
        store = prefs.getSharedPreferences();
        SharedPreferences.Editor editor = store.edit().clear();
        for (Map<String, Object> values : java.util.Arrays.asList(CARRIED, REMOVED)) {
            for (Map.Entry<String, Object> entry : values.entrySet()) put(editor, entry);
        }
        editor.commit();
    }

    /**
     * #492: an install from before the Status row whose Reading switch was off reads Hidden, and
     * the registry ({@code launcherctl config get bar.status_place}) reads the same place.
     */
    @Test
    public void aStatusPlaceNeverChosenFollowsTheReadingSwitchInTheRegistryToo() {
        store.edit().remove(TERMUX_APP.KEY_TRMX_BAR_STATUS_PLACE)
            .putBoolean(TERMUX_APP.KEY_TRMX_BAR_READING, false).commit();
        assertEquals(TERMUX_APP.TRMX_BAR_STATUS_HIDDEN, prefs.getTrmxBarStatusPlace());
        assertEquals(TERMUX_APP.TRMX_BAR_STATUS_HIDDEN, SettingDeclarations.BAR_STATUS_PLACE
            .storedChoiceOrDefault(store.getString(TERMUX_APP.KEY_TRMX_BAR_STATUS_PLACE, null)));

        store.edit().remove(TERMUX_APP.KEY_TRMX_BAR_STATUS_PLACE)
            .putBoolean(TERMUX_APP.KEY_TRMX_BAR_READING, true).commit();
        assertEquals(TERMUX_APP.TRMX_BAR_STATUS_TOP, prefs.getTrmxBarStatusPlace());

        // A chosen place wins over the old switch.
        store.edit().putString(TERMUX_APP.KEY_TRMX_BAR_STATUS_PLACE, TERMUX_APP.TRMX_BAR_STATUS_TOP)
            .putBoolean(TERMUX_APP.KEY_TRMX_BAR_READING, false).commit();
        assertEquals(TERMUX_APP.TRMX_BAR_STATUS_TOP, prefs.getTrmxBarStatusPlace());
    }

    @Test
    public void anUpgradedInstallKeepsItsBehaviourAndStartsTheLookFresh() throws IOException {
        File autosave = write(TerminalWorkspaceStore.AUTOSAVE_FILE);
        File desktop = write(TilingDesktopStore.FILE_NAME);
        File saved = write("work.json");

        assertTrue(TrmxUpgrade.run(app, prefs, home.getRoot()));

        Map<String, ?> after = store.getAll();
        for (Map.Entry<String, Object> entry : CARRIED.entrySet())
            assertEquals(entry.getKey(), entry.getValue(), after.get(entry.getKey()));
        for (String key : REMOVED.keySet())
            assertFalse(key + " is still stored", after.containsKey(key));
        assertEquals(TrmxUpgradePlan.VERSION, after.get(TrmxUpgradePlan.KEY_DONE));
        assertFalse(autosave.exists());
        assertFalse(desktop.exists());
        assertTrue("a saved file stays", saved.exists());
    }

    /**
     * A user's own keyboard stays theirs (#513): with a layout.xml and no layout chosen, Custom
     * is chosen, the layout that reads the file, once per install, even one that took the v1
     * upgrade before this step existed; one already chosen is kept.
     */
    @Test
    public void anInstallWithItsOwnKeyboardFileKeepsIt() throws IOException {
        File termux = new File(home.getRoot(), ".termux");
        File keyboard = new File(termux, "keyboard");
        assertTrue(keyboard.isDirectory() || keyboard.mkdirs());
        try (FileOutputStream out = new FileOutputStream(new File(keyboard, "layout.xml"))) {
            out.write("<keyboard/>".getBytes(StandardCharsets.UTF_8));
        }
        // A pre-release install: the v1 upgrade already ran before this step existed.
        store.edit().remove(com.termux.app.terminal.inappkeyboard.TrmxKeyboardLayout.KEY)
            .putInt(TrmxUpgradePlan.KEY_DONE, TrmxUpgradePlan.VERSION).commit();

        TrmxUpgrade.keepOwnKeyboardOnce(store, false, termux);
        assertFalse("the user's file is the layout",
            com.termux.app.terminal.inappkeyboard.TrmxKeyboardLayout.ignoresMainFile(app));

        // Once only: a user who went back to no choice since is not moved to Custom again.
        store.edit().remove(com.termux.app.terminal.inappkeyboard.TrmxKeyboardLayout.KEY).commit();
        TrmxUpgrade.keepOwnKeyboardOnce(store, false, termux);
        assertFalse(store.contains(com.termux.app.terminal.inappkeyboard.TrmxKeyboardLayout.KEY));

        // A layout the user had already chosen is theirs too.
        setUp();
        store.edit().putString(com.termux.app.terminal.inappkeyboard.TrmxKeyboardLayout.KEY, "dvorak").commit();
        TrmxUpgrade.keepOwnKeyboardOnce(store, false, termux);
        assertEquals("dvorak", com.termux.app.terminal.inappkeyboard.TrmxKeyboardLayout.choice(app));
    }

    /** A pre-release install with the old switch on is Trmx's already: its look and desktop stay. */
    @Test
    public void anInstallAlreadyOnTrmxKeepsEverythingAndIsMarkedOnce() throws IOException {
        store.edit().putBoolean(TERMUX_APP.KEY_TRMX_DESKTOP, true).commit();
        File desktop = write(TilingDesktopStore.FILE_NAME);
        Map<String, ?> before = new HashMap<>(store.getAll());

        assertFalse(TrmxUpgrade.run(app, prefs, home.getRoot()));

        Map<String, Object> expected = new HashMap<>(before);
        expected.put(TrmxUpgradePlan.KEY_DONE, TrmxUpgradePlan.VERSION);
        assertEquals(expected, store.getAll());
        assertTrue(desktop.exists());
        // The marker holds from then on, whatever the old switch says later.
        store.edit().putBoolean(TERMUX_APP.KEY_TRMX_DESKTOP, false).commit();
        assertFalse(TrmxUpgrade.run(app, prefs, home.getRoot()));
        assertEquals("frost", store.getString("terl.look.id", null));
    }

    @Test
    public void aNewInstallIsOnlyMarked() {
        store.edit().clear().commit();
        assertFalse(TrmxUpgrade.runOnce(app, true));
        assertEquals(java.util.Collections.singletonMap(TrmxUpgradePlan.KEY_DONE, TrmxUpgradePlan.VERSION),
            store.getAll());
    }

    @Test
    public void aSecondStartChangesNothing() throws IOException {
        assertTrue(TrmxUpgrade.run(app, prefs, home.getRoot()));
        Map<String, ?> once = new HashMap<>(store.getAll());
        // Trmx writes its own look and desktop after the upgrade; a second start keeps them.
        store.edit().putString("terl.look.id", "clear").commit();
        File desktop = write(TilingDesktopStore.FILE_NAME);
        Map<String, ?> before = new HashMap<>(store.getAll());

        assertFalse(TrmxUpgrade.run(app, prefs, home.getRoot()));

        assertEquals(before, store.getAll());
        assertTrue(desktop.exists());
        assertEquals(once.size() + 1, before.size());
    }

    @Test
    public void startInIsCarriedFromTheWallNotTheStaleKey() throws IOException {
        wallStartsIn("workspace");
        store.edit().putString(TERMUX_APP.KEY_LAUNCHER_START_IN, "home").commit();
        assertTrue(TrmxUpgrade.run(app, prefs, home.getRoot()));
        assertEquals(com.termux.app.tiling.HomePlacePolicy.StartIn.WORKSPACE,
            com.termux.app.tiling.HomePlacePolicy.StartIn.read(
                store.getString(TERMUX_APP.KEY_LAUNCHER_START_IN, null)));
    }

    @Test
    public void aHomeStartOnTheWallBeatsAStaleTerminalKey() throws IOException {
        wallStartsIn("home");
        store.edit().putString(TERMUX_APP.KEY_LAUNCHER_START_IN, "workspace").commit();
        assertTrue(TrmxUpgrade.run(app, prefs, home.getRoot()));
        assertEquals(com.termux.app.tiling.HomePlacePolicy.StartIn.HOME,
            com.termux.app.tiling.HomePlacePolicy.StartIn.read(
                store.getString(TERMUX_APP.KEY_LAUNCHER_START_IN, null)));
    }

    @Test
    public void noWallLeavesTheStartInKeyAlone() throws IOException {
        app.getSharedPreferences(com.termux.app.wall.WallPagesStore.PREFS, 0).edit().clear().commit();
        store.edit().putString(TERMUX_APP.KEY_LAUNCHER_START_IN, "workspace").commit();
        assertTrue(TrmxUpgrade.run(app, prefs, home.getRoot()));
        assertEquals("workspace", store.getString(TERMUX_APP.KEY_LAUNCHER_START_IN, null));
    }

    @Test
    public void theWallsStartInIsCarriedOnceWithoutTheUpgrade() {
        // Trmx switched on over a v1 install: the wall says Workspace, the old key still says Home.
        wallStartsIn(com.termux.app.wall.WallRow.START_IN_TERMINAL);
        store.edit().putString(TERMUX_APP.KEY_LAUNCHER_START_IN, "home").commit();
        TrmxUpgrade.carryStartInOnce(app, prefs);
        assertEquals(com.termux.app.tiling.HomePlacePolicy.StartIn.WORKSPACE,
            com.termux.app.tiling.HomePlacePolicy.StartIn.read(
                store.getString(TERMUX_APP.KEY_LAUNCHER_START_IN, null)));
        // Chosen again under Trmx, it is the user's: a later start does not put the wall's back.
        store.edit().putString(TERMUX_APP.KEY_LAUNCHER_START_IN, "home").commit();
        TrmxUpgrade.carryStartInOnce(app, prefs);
        assertEquals("home", store.getString(TERMUX_APP.KEY_LAUNCHER_START_IN, null));
        // Nor does the upgrade, when it runs after the carry.
        TrmxUpgrade.run(app, prefs, home.getRoot());
        assertEquals("home", store.getString(TERMUX_APP.KEY_LAUNCHER_START_IN, null));
    }

    @Test
    public void carryingStartInToleratesNoPreferences() {
        TrmxUpgrade.carryStartInOnce(app, null);
    }

    @Test
    public void explicitStartInBeforeDesktopWins() {
        // The wall says Workspace; the user picks Home in Settings before the desktop first opens.
        wallStartsIn(com.termux.app.wall.WallRow.START_IN_TERMINAL);
        store.edit().putBoolean(TERMUX_APP.KEY_TRMX_DESKTOP, true)
            .putString(TERMUX_APP.KEY_LAUNCHER_START_IN, "workspace").commit();
        com.termux.app.settings.StartInAdapter.over(app).write("home");
        TrmxUpgrade.carryStartInOnce(app, prefs);
        assertEquals("home", store.getString(TERMUX_APP.KEY_LAUNCHER_START_IN, null));
    }

    @Test
    public void aChoiceThatMatchesTheShownValueWinsToo() {
        // Nothing stored reads as Home; choosing Home through the setting is still a choice.
        wallStartsIn(com.termux.app.wall.WallRow.START_IN_TERMINAL);
        store.edit().putBoolean(TERMUX_APP.KEY_TRMX_DESKTOP, true)
            .remove(TERMUX_APP.KEY_LAUNCHER_START_IN).commit();
        com.termux.app.settings.StartInAdapter adapter =
            new com.termux.app.settings.StartInAdapter(com.termux.app.settings.StartInAdapter.over(app));
        org.junit.Assert.assertNull(adapter.set(com.termux.app.settings.StartInAdapter.DECLARATION, "home").refusal());
        TrmxUpgrade.carryStartInOnce(app, prefs);
        assertEquals("home", store.getString(TERMUX_APP.KEY_LAUNCHER_START_IN, null));
    }

    @Test
    public void startInIsRegistered() {
        boolean offered = false;
        for (com.termux.shared.termux.settings.registry.SettingAdapter adapter :
                com.termux.app.settings.LauncherSettingsAdapters.forDevice(app, () -> {})) {
            if (adapter.declaration(com.termux.app.settings.StartInAdapter.ID) != null) offered = true;
        }
        assertTrue(offered);
    }

    private void wallStartsIn(String startIn) {
        com.termux.app.wall.WallPages pages = com.termux.app.look.WallPagesMigration.seed(startIn, 0, "home", 2);
        new com.termux.app.wall.WallPagesStore(new com.termux.app.wall.WallPagesStore.PrefsStorage(app))
            .replace(pages);
    }

    private File write(String name) throws IOException {
        File dir = new File(new File(home.getRoot(), ".termux"), "workspaces");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        File file = new File(dir, name);
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write("{}".getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }

    private static void put(SharedPreferences.Editor editor, Map.Entry<String, Object> entry) {
        Object value = entry.getValue();
        if (value instanceof Boolean) editor.putBoolean(entry.getKey(), (Boolean) value);
        else if (value instanceof Integer) editor.putInt(entry.getKey(), (Integer) value);
        else editor.putString(entry.getKey(), (String) value);
    }
}
