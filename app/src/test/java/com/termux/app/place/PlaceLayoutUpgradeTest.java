package com.termux.app.place;

import static com.termux.app.place.PlaceOrientation.LANDSCAPE;
import static com.termux.app.place.PlaceOrientation.PORTRAIT;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import com.termux.app.page.PageKind;
import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.app.place.PlaceLayout.KeyboardMode;
import com.termux.app.place.layout.LayoutStore;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/**
 * What an older install's keys become as the launcher starts, one case per step of
 * {@link PlaceLayoutUpgrade}. {@link #after} is what the launcher reads afterwards: the layout keys
 * out of the {@code layouts} documents, everything else out of the preferences. Whole releases'
 * stores are in {@code LayoutUpgradeMatrixTest}, version 6 in {@link PlaceLayoutSharedMigrationTest}.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PlaceLayoutUpgradeTest {

    private SharedPreferences prefs;
    private TermuxAppSharedPreferences launcher;
    private SharedPreferences after;

    @Before
    public void setUp() {
        Application app = RuntimeEnvironment.getApplication();
        prefs = app.getSharedPreferences("place-layout-upgrade-test", Context.MODE_PRIVATE);
        launcher = new TermuxAppSharedPreferences(app, prefs, null);
        anotherPhone();
    }

    private void anotherPhone() {
        prefs.edit().clear().commit();
        LayoutStore.prefs(RuntimeEnvironment.getApplication()).edit().clear().commit();
        LayoutStore.shared(RuntimeEnvironment.getApplication()).load();
    }

    /** A start of the launcher over what is on disk. */
    private PlaceLayoutStore start() {
        PlaceLayoutStore store = new PlaceLayoutStore(launcher);
        after = store.layoutPreferences();
        assertEquals(PlaceLayoutUpgrade.VERSION, after.getInt(PlaceLayoutUpgrade.KEY_MIGRATED, 0));
        return store;
    }

    private Object read(String key) {
        return after.getAll().get(key);
    }

    /** Nothing draws the Dock's height any more; the document still carries it over. */
    private float dockHeight(PlaceOrientation orientation) {
        return ((Number) read("layout." + orientation.storageValue() + ".dock_height")).floatValue();
    }

    // ------------------------------------------------------------------ a new install

    @Test
    public void aNewInstallHasNothingToBringUpToDate() {
        start();
        assertNull(read("layout.landscape.apps_row"));
        assertNull(read("place.dress.home.portrait.apps_row"));
        assertTrue("the resets never run on it later",
            prefs.getBoolean(PlaceLayoutUpgrade.KEY_KEYBOARD_OVERLAY_RESET_DONE, false));
        assertTrue(prefs.getBoolean(PlaceLayoutUpgrade.KEY_LANDSCAPE_GRID_RESET_DONE, false));
    }

    /**
     * Only a new install starts on the new default design: never migrated, installed and never
     * updated. Anything else, an update from a build before the store included, keeps the
     * absent key's tray.
     */
    @Test
    public void onlyANewInstallStartsOnTheNewDefaultDesign() {
        long[] fresh = {1000L, 1000L};
        long[] updated = {1000L, 2000L};
        assertTrue(PlaceLayoutUpgrade.startsOnNewInstallDefault(0, fresh));
        assertFalse("ran the store before", PlaceLayoutUpgrade.startsOnNewInstallDefault(13, fresh));
        assertFalse("ran an early store", PlaceLayoutUpgrade.startsOnNewInstallDefault(1, fresh));
        assertFalse("updated from a build before the store",
            PlaceLayoutUpgrade.startsOnNewInstallDefault(0, updated));
        assertFalse("no install times", PlaceLayoutUpgrade.startsOnNewInstallDefault(0, null));
        assertFalse("unknown install times",
            PlaceLayoutUpgrade.startsOnNewInstallDefault(0, new long[] {0L, 0L}));
    }

    // ------------------------------------------------------------------ versions 1 to 5

    @Test
    public void theOldGlobalKeysAreFoldedExactlyOnce() {
        prefs.edit()
            .putString("app_launcher_dock_rail_side", "right")
            .putString("x11_extra_keys_side", "left")
            .putBoolean("x11_hide_status_bar", true)
            .putBoolean("x11_keyboard_shown", true)
            .commit();
        assertTrue(start().wasKeyboardOpen(PageKind.DISPLAY));
        assertEquals("right", read("layout.landscape.apps_row"));
        // There is no hidden status bar any more, and the display's keyboard memory has moved.
        assertFalse(prefs.contains("x11_hide_status_bar"));
        assertFalse(prefs.contains("x11_keyboard_shown"));

        // A later start folds nothing again: a choice made since stands.
        after.edit().putString("layout.landscape.apps_row", "left").commit();
        start();
        assertEquals("left", read("layout.landscape.apps_row"));
    }

    @Test
    public void anInstallAlreadyAtVersionOneOnlyRunsTheStepsAddedSince() {
        // Running version 1 again would stomp its own choice with the global it moved away from.
        prefs.edit()
            .putInt("place.migrated", 1)
            .putString("app_launcher_dock_rail_side", "right")
            .putString("place.terminal.landscape.apps_row", "left")
            .commit();
        start();
        assertEquals("left", read("layout.landscape.apps_row"));
    }

    @Test
    public void anAppsRowSwitchedOffIsHiddenInBothOrientations() {
        launcher.setAppLauncherAppsRowEnabled(false);
        start();
        assertEquals("hidden", read("layout.portrait.apps_row"));
        assertEquals("hidden", read("layout.landscape.apps_row"));
        assertEquals(false, read("place.dress.home.portrait.apps_row"));
    }

    @Test
    public void eachOrientationsSizesStartWhereTheTerminalStood() {
        // A keyboard height per orientation, one chin, a shared dock height, and one place that
        // took a dock height of its own while the look keys could still be scoped.
        String displaysDock = PlaceLayoutUpgrade.legacyLookKey(PageKind.DISPLAY,
            TERMUX_APP.KEY_APP_LAUNCHER_BAR_HEIGHT);
        prefs.edit()
            .putFloat(TERMUX_APP.KEY_IN_APP_KEYBOARD_HEIGHT_SCALE, 1.2f)
            .putFloat(TERMUX_APP.KEY_IN_APP_KEYBOARD_HEIGHT_SCALE_LANDSCAPE, 0.9f)
            .putInt(TERMUX_APP.KEY_IN_APP_KEYBOARD_BOTTOM_PADDING, 14)
            .putFloat(TERMUX_APP.KEY_APP_LAUNCHER_BAR_HEIGHT, 2.0f)
            .putFloat(displaysDock, 1.1f)
            .commit();
        PlaceLayoutStore store = start();
        assertEquals(1.2f, store.keyboardHeightScale(PORTRAIT), 0.0001f);
        assertEquals(0.9f, store.keyboardHeightScale(LANDSCAPE), 0.0001f);
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            assertEquals(orientation + " chin", 14, store.keyboardChinDp(orientation));
            assertEquals(orientation + " dock", 2.0f, dockHeight(orientation), 0.0001f);
        }
        assertFalse(prefs.contains(displaysDock));

        // Once: a size set since stays.
        store.setKeyboardHeightScale(PORTRAIT, 1.5f);
        store.setKeyboardChinDp(PORTRAIT, 4);
        store = start();
        assertEquals(1.5f, store.keyboardHeightScale(PORTRAIT), 0.0001f);
        assertEquals(4, store.keyboardChinDp(PORTRAIT));
    }

    @Test
    public void anInstallAlreadyOnVersionTwoStillGetsTheSizes() {
        prefs.edit().putInt("place.migrated", 2)
            .putFloat(TERMUX_APP.KEY_IN_APP_KEYBOARD_HEIGHT_SCALE, 1.3f).commit();
        assertEquals(1.3f, start().keyboardHeightScale(LANDSCAPE), 0.0001f);
    }

    /** One value per place, from before the status bar's rest was kept per orientation. */
    @Test
    public void theBarsRestMovesOutOfThePlacesKey() {
        prefs.edit().putInt("place.migrated", 4)
            .putBoolean("place.terminal.status_compact", false)
            .putBoolean("place.home.status_compact", true).commit();
        start();
        assertFalse(prefs.contains("place.terminal.status_compact"));
        assertFalse(prefs.contains("place.home.status_compact"));
        assertFalse(prefs.contains("place.terminal.landscape.status_compact"));
        assertEquals("the terminal's", false, read("layout.home.landscape.status_compact"));
    }

    // ------------------------------------------------------------------ versions 7 and 8

    /** Minimal mode has no way in any more (#513): the flag goes, whichever release left it. */
    @Test
    public void aLauncherLeftInMinimalModeComesOutOfIt() {
        prefs.edit().putInt("place.migrated", 17).putBoolean("place.minimal", true).commit();
        start();
        assertFalse(prefs.contains("place.minimal"));

        anotherPhone();
        prefs.edit().putInt("place.migrated", 6).putBoolean("place.terminal.minimal", true).commit();
        start();
        assertFalse(prefs.contains("place.minimal"));
        assertFalse(prefs.contains("place.terminal.minimal"));
    }

    @Test
    public void minimisedLettersComeBackShownOnTheEdgeTheyHeld() {
        prefs.edit().putInt("place.migrated", 7)
            .putBoolean("layout.portrait.az_row", true)
            .putBoolean("layout.portrait.az_minimised", true)
            .putString("layout.portrait.az_bar", "right")
            .putBoolean("layout.minimal.landscape.az_minimised", true)
            .commit();
        start();
        assertFalse(prefs.contains("layout.portrait.az_minimised"));
        assertFalse(prefs.contains("layout.minimal.landscape.az_minimised"));
        assertEquals(true, read("layout.portrait.az_row"));
        assertEquals("right", read("layout.portrait.az_bar"));
        assertEquals(true, read("place.dress.terminal.portrait.az_bar"));
    }

    // ------------------------------------------------------------------ version 9: one layout

    /** An install on version 8 whose Home layout was seeded from the normal one and left alone. */
    private SharedPreferences.Editor version8WithHomeAsTheTerminal() {
        anotherPhone();
        SharedPreferences.Editor editor = prefs.edit().putInt("place.migrated", 8);
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            String o = orientation.storageValue();
            String apps = orientation == PORTRAIT ? "bottom" : "left";
            editor.putString("layout." + o + ".apps_row", apps)
                .putString("layout.home." + o + ".apps_row", apps)
                .putFloat("layout." + o + ".dock_height", 1.1f)
                .putFloat("layout.home." + o + ".dock_height", 1.1f)
                // The Home layout was seeded with what it does not wear put away.
                .putString("layout." + o + ".status_bar", "top")
                .putString("layout.home." + o + ".status_bar", "hidden")
                .putString("layout.home." + o + ".extra_keys", "hidden")
                .putInt("layout.home." + o + ".widget_columns", 5);
        }
        return editor;
    }

    /** A Home whose rows stood anywhere else keeps all of its layout, its own letters' edge here. */
    @Test
    public void aHomeWhoseRowsDifferKeepsItsLayout() {
        String[][] differences = {
            {"layout.home.portrait.apps_row", "hidden"},
            {"layout.home.landscape.apps_row", "right"},
        };
        for (String[] difference : differences) {
            version8WithHomeAsTheTerminal()
                .putString(difference[0], difference[1])
                .putString("layout.home.portrait.keyboard_form", "floating").commit();
            PlaceLayoutStore store = start();
            assertEquals(difference[0], difference[1], read(difference[0]));
            assertEquals(difference[0] + ": the keyboard's type is kept with it",
                KeyboardForm.FLOATING, store.placeKeyboardForm(PORTRAIT));
        }
        version8WithHomeAsTheTerminal().putInt("layout.home.portrait.az_bar_order", 3).commit();
        start();
        assertEquals(3, read("layout.home.portrait.az_bar_order"));
        version8WithHomeAsTheTerminal()
            .putBoolean("layout.home.portrait.apps_row_under_keyboard", true).commit();
        start();
        assertEquals(true, read("layout.home.portrait.apps_row_under_keyboard"));
    }

    @Test
    public void aHomeLeftAsItWasSeededWearsTheSharedLayout() {
        version8WithHomeAsTheTerminal()
            .putString("layout.portrait.apps_row", "left")
            .putString("layout.home.portrait.apps_row", "left")
            .putString("layout.home.landscape.keyboard_form", "floating").commit();
        PlaceLayoutStore store = start();
        assertEquals("left", read("layout.home.portrait.apps_row"));
        assertEquals("its keyboard was not on, so its type was never seen",
            KeyboardForm.DOCKED, store.placeKeyboardForm(LANDSCAPE));
        assertEquals("the grid is Home's either way", 5, store.widgetColumns(PORTRAIT));
    }

    /** Home's keyboard always on: its type was on screen, so it is a difference. */
    @Test
    public void theTypeOfAnAlwaysOnHomeKeyboardIsKept() {
        version8WithHomeAsTheTerminal()
            .putBoolean("layout.home.keyboard_shown", true)
            .putString("layout.home.landscape.keyboard_form", "floating").commit();
        PlaceLayoutStore store = start();
        assertEquals(KeyboardForm.FLOATING, store.placeKeyboardForm(LANDSCAPE));
        assertTrue(store.isHomeKeyboardAlwaysOn());
    }

    /** Sizes, Style, Corners and Margin are linked (#84): Home's own go. */
    @Test
    public void homesOwnSizesAndShapeGo() {
        version8WithHomeAsTheTerminal().putFloat("layout.home.landscape.dock_height", 0.8f)
            .putInt(TERMUX_APP.KEY_HOME_SURFACE_SIDE_GAP, 30).commit();
        PlaceLayoutStore store = start();
        assertEquals(1.1f, dockHeight(LANDSCAPE), 0.001f);
        assertFalse(prefs.contains(TERMUX_APP.KEY_HOME_SURFACE_SIDE_GAP));
    }

    // ------------------------------------------------------------------ versions 11 and 12

    /** The Prompt line is the Tray with the Search field (#96), the Taskbar with the Drawer tile (#97). */
    @Test
    public void thePromptLineAndTheTaskbarBecomeTheTrayWithTheirPart() {
        prefs.edit().putInt("place.migrated", 10)
            .putString("layout.dock_design", "prompt_line").commit();
        start();
        assertEquals("glass_tray", read("layout.home.dock_design"));
        assertEquals(true, read("layout.home.search_field"));

        anotherPhone();
        prefs.edit().putInt("place.migrated", 11)
            .putString("layout.dock_design", "taskbar")
            .putString("layout.drawer_tile_position", "end").commit();
        start();
        assertEquals("glass_tray", read("layout.home.dock_design"));
        assertEquals(true, read("layout.home.drawer_tile"));
        assertEquals("where it had been dragged", "end", read("layout.home.drawer_tile_position"));

        version8WithHomeAsTheTerminal().putString("layout.home.dock_style", "taskbar")
            .putString("layout.home.taskbar_home_tile", "middle").commit();
        start();
        assertEquals("glass_tray", read("layout.home.dock_design"));
        assertEquals(true, read("layout.home.drawer_tile"));
        assertEquals("middle", read("layout.home.drawer_tile_position"));
    }

    @Test
    public void anotherDesignIsKeptWithoutThem() {
        prefs.edit().putInt("place.migrated", 10)
            .putString("layout.dock_design", "wall_strip").commit();
        start();
        assertEquals("wall_strip", read("layout.home.dock_design"));
        assertFalse(after.getBoolean("layout.home.search_field", false));
        assertFalse(after.getBoolean("layout.home.drawer_tile", false));
    }

    // ------------------------------------------------------------------ version 14: Home's grid

    @Test
    public void aGridTheSharedLayoutHeldIsHomes() {
        prefs.edit().putInt("place.migrated", 13).putInt("layout.portrait.widget_rows", 7).commit();
        assertEquals(7, start().widgetRows(PORTRAIT));
    }

    // ------------------------------------------------------------------ version 15: what each page shows

    @Test
    public void eachKindOfPageShowsWhatItsLayoutShowed() {
        for (boolean homeLayout : new boolean[] {true, false}) {
            for (boolean sharedDock : new boolean[] {true, false}) {
                for (boolean homeDock : new boolean[] {true, false}) {
                    anotherPhone();
                    SharedPreferences.Editor editor = prefs.edit().putInt("place.migrated", 14)
                        .putBoolean(PlaceLayoutUpgrade.KEY_HOME_LAYOUT, homeLayout);
                    for (PlaceOrientation o : PlaceOrientation.values()) {
                        String p = o.storageValue();
                        editor.putString("layout." + p + ".apps_row", sharedDock ? "bottom" : "hidden")
                            .putBoolean("layout." + p + ".az_row", sharedDock)
                            .putString("layout.home." + p + ".apps_row", homeDock ? "top" : "hidden")
                            .putBoolean("layout.home." + p + ".az_row", homeDock);
                    }
                    editor.commit();
                    start();
                    String why = "home layout " + homeLayout + ", shared dock " + sharedDock
                        + ", Home's dock " + homeDock;
                    boolean home = homeLayout ? homeDock : sharedDock;
                    assertEquals(why, home, read("place.dress.home.portrait.apps_row"));
                    assertEquals(why, home, read("place.dress.home.portrait.az_bar"));
                    assertEquals(why, true, read("place.dress.home.portrait.status_bar"));
                    assertEquals(why, sharedDock, read("place.dress.terminal.portrait.apps_row"));
                    assertEquals(why, sharedDock, read("place.dress.terminal.portrait.az_bar"));
                    assertEquals(why, true, read("place.dress.terminal.portrait.status_bar"));
                }
            }
        }
    }

    @Test
    public void whatShowsIsCopiedPerOrientationAndOnce() {
        prefs.edit().putInt("place.migrated", 14).putBoolean(PlaceLayoutUpgrade.KEY_HOME_LAYOUT, true)
            .putString("layout.portrait.apps_row", "hidden")
            .putString("layout.landscape.apps_row", "left")
            .putString("layout.home.landscape.status_bar", "hidden").commit();
        start();
        assertEquals(false, read("place.dress.terminal.portrait.apps_row"));
        assertEquals(true, read("place.dress.terminal.landscape.apps_row"));
        assertEquals(true, read("place.dress.home.portrait.status_bar"));
        assertEquals(false, read("place.dress.home.landscape.status_bar"));

        after.edit().putBoolean("place.dress.terminal.landscape.apps_row", false).commit();
        start();
        assertEquals("a later choice stands", false,
            read("place.dress.terminal.landscape.apps_row"));
    }

    /** A store that ran before but holds no layout key is still an upgrade: nothing moves. */
    @Test
    public void anEarlierInstallWithNothingStoredKeepsItsDockOnTheTerminal() {
        prefs.edit().putInt("place.migrated", 6).commit();
        start();
        assertEquals(true, read("place.dress.terminal.portrait.apps_row"));
    }

    // ------------------------------------------------------------------ the two resets

    /**
     * An older Layout editor's revert stored the portrait Resize it fell back to; the reset takes
     * that away once, in every layout, and leaves a stored Overlay and landscape as they are.
     */
    @Test
    public void aStoredPortraitResizeIsResetToOverlayOnce() {
        // A version-16 store: the reset runs on the flat keys before step 17 folds them.
        prefs.edit().putInt("place.migrated", 16)
            .putString("layout.portrait.keyboard_mode", "resize")
            .putString("layout.minimal.portrait.keyboard_mode", "resize")
            .putString("layout.home.portrait.keyboard_mode", "overlay")
            .putString("layout.landscape.keyboard_mode", "resize").commit();
        PlaceLayoutStore store = start();
        assertFalse(prefs.contains("layout.portrait.keyboard_mode"));
        assertFalse(prefs.contains("layout.minimal.portrait.keyboard_mode"));
        assertEquals(KeyboardMode.OVERLAY, store.keyboardMode(PORTRAIT));
        assertEquals("overlay", read("layout.home.portrait.keyboard_mode"));
        assertEquals("landscape always defaulted to Overlay, so its Resize was chosen",
            KeyboardMode.RESIZE, store.keyboardMode(LANDSCAPE));

        // A Resize picked after the reset is the user's, and a later start keeps it.
        store.setKeyboardMode(PORTRAIT, KeyboardMode.RESIZE);
        assertEquals(KeyboardMode.RESIZE, start().keyboardMode(PORTRAIT));
    }

    /**
     * An upgrade shows no change: a landscape count left in the Home document while one grid
     * served both orientations was never read, and goes once, so landscape follows portrait.
     */
    @Test
    public void aStaleLandscapeGridIsDroppedOnce() {
        PlaceLayoutStore store = start();
        store.setWidgetColumns(PORTRAIT, 4);
        store.setWidgetRows(PORTRAIT, 5);
        store.setWidgetColumns(LANDSCAPE, 7);
        store.setWidgetRows(LANDSCAPE, 3);
        prefs.edit().remove(PlaceLayoutUpgrade.KEY_LANDSCAPE_GRID_RESET_DONE).commit();

        store = start();
        assertEquals(0, store.ownLandscapeWidgetColumns());
        assertEquals(0, store.ownLandscapeWidgetRows());
        assertEquals(4, store.widgetColumns(LANDSCAPE));

        // Once: a landscape grid set after the upgrade stays.
        store.setWidgetColumns(LANDSCAPE, 7);
        assertEquals(7, start().widgetColumns(LANDSCAPE));
    }
}
