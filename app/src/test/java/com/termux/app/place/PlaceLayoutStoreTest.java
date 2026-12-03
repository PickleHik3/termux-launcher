package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import com.termux.app.dock.DockStyle;
import com.termux.app.dock.DrawerTilePolicy;
import com.termux.app.page.PageKind;
import com.termux.app.place.PlaceLayout.Edge;
import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.app.place.PlaceLayout.KeyboardMode;
import com.termux.app.place.PlaceLayout.RowPlacement;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.LayoutStyle;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Arrays;

/**
 * The layout store: what the shared layout resolves to before anything is written, what the old
 * global keys become, that a write is what every place reads back, and what the one thing a place
 * still remembers of its own — its keyboard — answers. The fold from per-place layouts and looks
 * into the shared ones has its own test, {@link PlaceLayoutSharedMigrationTest}.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PlaceLayoutStoreTest {

    /** What a migrated store says it has folded. Bumped with {@code MIGRATION_VERSION}. */
    private static final int MIGRATED = 17;

    private Application app;
    private SharedPreferences prefs;
    private TermuxAppSharedPreferences launcher;

    @Before
    public void setUp() {
        app = RuntimeEnvironment.getApplication();
        prefs = app.getSharedPreferences("place-layout-store-test", Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        launcher = new TermuxAppSharedPreferences(app, prefs, null);
    }

    /** The Home page in front (the only one) and its own layout, where HOME stood before v16. */
    private static final int HOME_ID = 2;
    private static final LayoutVariant HOME_PAGE =
        LayoutVariant.HOME;

    private PlaceLayoutStore store() {
        PlaceLayoutStore store = KindFixtures.dockOnTheTerminal(routed(new PlaceLayoutStore(launcher)));
        store.setShownPages(KindFixtures.pages(HOME_ID, 1, HOME_ID));
        return store;
    }

    /** A Display page is its own page to the store: the bound one, never the Terminal (C2). */
    @Test
    public void theDisplayPageShownIsTheBoundDisplayPageNotTheTerminal() {
        PlaceLayoutStore store = store();
        assertEquals("no Display page said", -1, store.shownPageId(PageKind.DISPLAY));
        store.setShownPages(new PlaceLayoutStore.ShownPages() {
            @Override public int homePageInFront() { return HOME_ID; }
            @Override public int terminalPage() { return 1; }
            @Override public int displayPage() { return 5; }
            @androidx.annotation.NonNull @Override public java.util.List<Integer> homePageIds() {
                return Arrays.asList(HOME_ID);
            }
        });
        assertEquals(5, store.shownPageId(PageKind.DISPLAY));
        assertEquals(1, store.shownPageId(PageKind.TERMINAL));
        assertEquals(HOME_ID, store.shownPageId(PageKind.HOME));
    }

    // ------------------------------------------------------------------ the dictation pill

    @Test
    public void theDictationPillsPlaceIsKeptPerOrientationAndForgottenOutsideItsRange() {
        PlaceLayoutStore store = store();
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET, store.voicePillX(PlaceOrientation.PORTRAIT), 0f);
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET, store.voicePillY(PlaceOrientation.PORTRAIT), 0f);

        store.setVoicePillPosition(PlaceOrientation.PORTRAIT, 0.25f, 0.8f);
        assertEquals(0.25f, store().voicePillX(PlaceOrientation.PORTRAIT), 0f);
        assertEquals(0.8f, store().voicePillY(PlaceOrientation.PORTRAIT), 0f);
        // The other orientation has a place of its own, and the floating keyboard's is untouched.
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET, store.voicePillX(PlaceOrientation.LANDSCAPE), 0f);
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET, store.floatingKeyboardX(PlaceOrientation.PORTRAIT), 0f);

        // The handle's double tap forgets it.
        store.setVoicePillPosition(PlaceOrientation.PORTRAIT, -1f, -1f);
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET, store.voicePillX(PlaceOrientation.PORTRAIT), 0f);
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET, store.voicePillY(PlaceOrientation.PORTRAIT), 0f);
    }

    // ------------------------------------------------------------------ defaults

    @Test
    public void freshInstallResolvesTheArrangementTheLauncherAlreadyHad() {
        PlaceLayoutStore store = store();
        PlaceLayout portrait = store.resolve(PlaceOrientation.PORTRAIT);
        assertEquals(Edge.TOP, portrait.slot(Element.STATUS).edge);
        assertEquals(RowPlacement.BOTTOM, rowOf(portrait, Element.APPS));
        assertFalse(portrait.slot(Element.AZ).hidden);
        assertEquals(RowPlacement.BOTTOM, rowOf(portrait, Element.EXTRA_KEYS));
        assertEquals(KeyboardMode.OVERLAY, portrait.keyboardMode);
        assertEquals(4, portrait.widgetColumns);
        assertEquals(5, portrait.widgetRows);

        // Landscape stands the pinned apps on the left edge: today's rail.
        PlaceLayout landscape = store.resolve(PlaceOrientation.LANDSCAPE);
        assertEquals(RowPlacement.LEFT, rowOf(landscape, Element.APPS));
        assertEquals(RowPlacement.BOTTOM, rowOf(landscape, Element.EXTRA_KEYS));
    }

    @Test
    public void theKeyboardFloatsOverTheDisplayInBothOrientationsUntilAskedOtherwise() {
        // Only the display reads the mode (KeyboardOverlayPolicy); it floats there in both
        // orientations, so the X screen keeps its size however the keyboard came up.
        PlaceLayoutStore store = store();
        assertEquals(KeyboardMode.OVERLAY, store.resolve(PlaceOrientation.LANDSCAPE).keyboardMode);
        assertEquals(KeyboardMode.OVERLAY, store.resolve(PlaceOrientation.PORTRAIT).keyboardMode);
    }

    @Test
    public void aStoredResizeIsStillReadInEitherOrientation() {
        PlaceLayoutStore store = store();
        store.setKeyboardMode(PlaceOrientation.PORTRAIT, KeyboardMode.RESIZE);
        store.setKeyboardMode(PlaceOrientation.LANDSCAPE, KeyboardMode.RESIZE);
        assertEquals(KeyboardMode.RESIZE, store().resolve(PlaceOrientation.PORTRAIT).keyboardMode);
        assertEquals(KeyboardMode.RESIZE, store().resolve(PlaceOrientation.LANDSCAPE).keyboardMode);
    }

    // ------------------------------------------------------------------ the Overlay reset

    /**
     * An older Layout editor's revert stored the portrait Resize it fell back to; the reset takes
     * that away once, in every layout, and leaves a stored Overlay and landscape as they are.
     */
    @Test
    public void aStoredPortraitResizeIsResetToOverlayOnce() {
        // A version-16 store: the reset runs on the flat keys before step 17 folds them.
        prefs.edit()
            .putInt(PlaceLayoutStore.KEY_MIGRATED, PlaceLayoutStore.FLAT_MIGRATION_VERSION)
            .putString("layout.portrait.keyboard_mode", "resize")
            .putString("layout.minimal.portrait.keyboard_mode", "resize")
            .putString("layout.home.portrait.keyboard_mode", "overlay")
            .putString("layout.landscape.keyboard_mode", "resize")
            .commit();

        PlaceLayoutStore store = store();

        assertFalse(prefs.contains("layout.portrait.keyboard_mode"));
        assertFalse(prefs.contains("layout.minimal.portrait.keyboard_mode"));
        assertEquals(KeyboardMode.OVERLAY, store.keyboardMode(PlaceOrientation.PORTRAIT));
        assertEquals("a stored Overlay is kept",
            "overlay", prefs.getString("layout.home.portrait.keyboard_mode", null));
        assertEquals("landscape always defaulted to Overlay, so its Resize was chosen",
            KeyboardMode.RESIZE, store.keyboardMode(PlaceOrientation.LANDSCAPE));
        assertTrue(prefs.getBoolean(PlaceLayoutStore.KEY_KEYBOARD_OVERLAY_RESET_DONE, false));

        // A Resize picked after the reset is the user's, and a later start keeps it.
        store.setKeyboardMode(PlaceOrientation.PORTRAIT, KeyboardMode.RESIZE);
        assertEquals(KeyboardMode.RESIZE, store().keyboardMode(PlaceOrientation.PORTRAIT));
    }

    /** A fresh install takes the flag on its first start, so the reset never runs on it later. */
    @Test
    public void aFreshInstallIsMarkedAsReset() {
        store();
        assertTrue(prefs.getBoolean(PlaceLayoutStore.KEY_KEYBOARD_OVERLAY_RESET_DONE, false));
        assertEquals("the flag is a flag of its own, not a migration step",
            MIGRATED, prefs.getInt(PlaceLayoutStore.KEY_MIGRATED, 0));
    }

    // ------------------------------------------------------------------ the global fallback

    @Test
    public void aMissingKeyFallsBackToTheGlobalValue() {
        launcher.setAppLauncherWidgetGridColumns(6);
        launcher.setAppLauncherWidgetGridRows(7);
        launcher.setAppLauncherAzRowEnabled(false);
        PlaceLayout layout = store().resolve(PlaceOrientation.PORTRAIT);
        assertEquals(6, layout.widgetColumns);
        assertEquals(7, layout.widgetRows);
        assertTrue(layout.slot(Element.AZ).hidden);
    }

    @Test
    public void aMasterSwitchedOffBeforeTheMigrationIsHiddenThenStopsGating() {
        launcher.setAppLauncherAppsRowEnabled(false);
        launcher.setAppLauncherExtraKeysRowEnabled(false);
        PlaceLayoutStore store = store();
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            PlaceLayout layout = store.resolve(orientation);
            assertEquals(orientation.toString(), RowPlacement.HIDDEN, rowOf(layout, Element.APPS));
            assertEquals(orientation.toString(), RowPlacement.HIDDEN,
                rowOf(layout, Element.EXTRA_KEYS));
        }
        // The migration folded the master into Hidden once; a write afterwards is a real
        // placement, not a value the master can still veto.
        store.setAppsRow(PlaceOrientation.LANDSCAPE, RowPlacement.RIGHT);
        assertEquals(RowPlacement.RIGHT,
            rowOf(store.resolve(PlaceOrientation.LANDSCAPE), Element.APPS));
    }

    @Test
    public void placingTheExtraKeysLiftsTheToolbarToggleThatHidThem() {
        launcher.setShowTerminalToolbar(false);
        PlaceLayoutStore store = store();
        assertEquals(RowPlacement.HIDDEN,
            rowOf(store.resolve(PlaceOrientation.PORTRAIT), Element.EXTRA_KEYS));

        store.setExtraKeys(PlaceOrientation.PORTRAIT, RowPlacement.BOTTOM);
        assertTrue("a placement is a request to see them", launcher.shouldShowTerminalToolbar());
        assertEquals(RowPlacement.BOTTOM,
            rowOf(store.resolve(PlaceOrientation.PORTRAIT), Element.EXTRA_KEYS));

        // Hiding them again is a placement of its own and leaves the toggle alone.
        store.setExtraKeys(PlaceOrientation.PORTRAIT, RowPlacement.HIDDEN);
        assertTrue(launcher.shouldShowTerminalToolbar());
        assertEquals(RowPlacement.HIDDEN,
            rowOf(store.resolve(PlaceOrientation.PORTRAIT), Element.EXTRA_KEYS));
    }

    // ------------------------------------------------------------------ writes

    @Test
    public void aWriteWinsAndReachesNoOtherOrientation() {
        PlaceLayoutStore store = store();
        store.setExtraKeys(PlaceOrientation.LANDSCAPE, RowPlacement.RIGHT);
        assertEquals(RowPlacement.RIGHT,
            rowOf(store.resolve(PlaceOrientation.LANDSCAPE), Element.EXTRA_KEYS));
        assertEquals(RowPlacement.BOTTOM,
            rowOf(store.resolve(PlaceOrientation.PORTRAIT), Element.EXTRA_KEYS));
    }

    @Test
    public void everyFieldRoundTripsThroughItsOwnKey() {
        PlaceLayoutStore store = store();
        PlaceOrientation orientation = PlaceOrientation.LANDSCAPE;
        store.setStatusBarEdge(orientation, Edge.LEFT);
        store.setAppsRow(orientation, RowPlacement.HIDDEN);
        store.setAzRowShown(orientation, false);
        store.setAzBarEdge(orientation, Edge.RIGHT);
        store.setExtraKeys(orientation, RowPlacement.LEFT);
        store.setKeyboardMode(orientation, KeyboardMode.OVERLAY);
        store.setWidgetColumns(orientation, 6);
        store.setWidgetRows(orientation, 3);

        PlaceLayout layout = store.resolve(orientation);
        assertEquals(new PlaceLayout(Edge.LEFT, RowPlacement.HIDDEN, false, Edge.RIGHT,
            RowPlacement.LEFT, KeyboardMode.OVERLAY, KeyboardForm.DOCKED, 6, 3), layout);
        assertTrue(layout.toString().contains("grid=6x3"));
        assertNotEquals(layout, store.resolve(PlaceOrientation.PORTRAIT));
    }

    @Test
    public void aGridBeyondWhatTheGridCanLayOutIsClamped() {
        PlaceLayoutStore store = store();
        store.setWidgetColumns(PlaceOrientation.PORTRAIT, 99);
        store.setWidgetRows(PlaceOrientation.PORTRAIT, 0);
        PlaceLayout layout = store.resolve(PlaceOrientation.PORTRAIT);
        assertEquals(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants
            .TERMUX_APP.MAX_APP_LAUNCHER_WIDGET_GRID_COLUMNS, layout.widgetColumns);
        assertEquals(2, layout.widgetRows);
    }

    /** ADR 0020 §13: landscape keeps its own grid, and follows portrait's until it has one. */
    @Test
    public void landscapeFollowsPortraitsGridUntilItHoldsItsOwn() {
        PlaceLayoutStore store = store();
        store.setWidgetColumns(PlaceOrientation.PORTRAIT, 5);
        store.setWidgetRows(PlaceOrientation.PORTRAIT, 6);
        assertEquals(0, store.ownLandscapeWidgetColumns());
        assertEquals(0, store.ownLandscapeWidgetRows());
        assertEquals(5, store.widgetColumns(PlaceOrientation.LANDSCAPE));
        assertEquals(6, store.widgetRows(PlaceOrientation.LANDSCAPE));

        store.setWidgetColumns(PlaceOrientation.LANDSCAPE, 8);
        assertEquals(8, store.ownLandscapeWidgetColumns());
        assertEquals(8, store.widgetColumns(PlaceOrientation.LANDSCAPE));
        assertEquals("rows still follow portrait", 6, store.widgetRows(PlaceOrientation.LANDSCAPE));
        assertEquals("portrait is not touched", 5, store.widgetColumns(PlaceOrientation.PORTRAIT));
        store.setWidgetColumns(PlaceOrientation.PORTRAIT, 4);
        assertEquals(8, store().widgetColumns(PlaceOrientation.LANDSCAPE));

        store.clearLandscapeWidgetColumns();
        assertEquals(0, store.ownLandscapeWidgetColumns());
        assertEquals(4, store.widgetColumns(PlaceOrientation.LANDSCAPE));
    }

    /**
     * An upgrade shows no change: a landscape count left in the Home document while one grid
     * served both orientations was never read, and goes once, so landscape follows portrait.
     */
    @Test
    public void aStaleLandscapeGridIsDroppedOnceOnUpgrade() {
        PlaceLayoutStore store = store();
        store.setWidgetColumns(PlaceOrientation.PORTRAIT, 4);
        store.setWidgetRows(PlaceOrientation.PORTRAIT, 5);
        prefs.edit().putInt("layout.home.landscape.widget_columns", 7)
            .putInt("layout.home.landscape.widget_rows", 3)
            .remove(PlaceLayoutStore.KEY_LANDSCAPE_GRID_RESET_DONE).commit();

        PlaceLayoutStore upgraded = store();
        assertEquals(0, upgraded.ownLandscapeWidgetColumns());
        assertEquals(0, upgraded.ownLandscapeWidgetRows());
        assertEquals(4, upgraded.widgetColumns(PlaceOrientation.LANDSCAPE));
        assertEquals(5, upgraded.widgetRows(PlaceOrientation.LANDSCAPE));

        // Once: a landscape grid set after the upgrade stays.
        upgraded.setWidgetColumns(PlaceOrientation.LANDSCAPE, 7);
        assertEquals(7, store().widgetColumns(PlaceOrientation.LANDSCAPE));
    }

    @Test
    public void clearingPutsOneOrientationBackAndLeavesTheOtherAlone() {
        PlaceLayoutStore store = store();
        store.setAppsRow(PlaceOrientation.PORTRAIT, RowPlacement.RIGHT);
        store.setAppsRow(PlaceOrientation.LANDSCAPE, RowPlacement.RIGHT);
        store.setStatusBarEdge(PlaceOrientation.PORTRAIT, Edge.BOTTOM);
        store.setAzBarEdge(PlaceOrientation.LANDSCAPE, Edge.LEFT);

        store.clear(PlaceOrientation.PORTRAIT);
        PlaceLayout portrait = store.resolve(PlaceOrientation.PORTRAIT);
        assertEquals(RowPlacement.BOTTOM, rowOf(portrait, Element.APPS));
        assertEquals(Edge.TOP, portrait.slot(Element.STATUS).edge);
        assertEquals(RowPlacement.RIGHT,
            rowOf(store.resolve(PlaceOrientation.LANDSCAPE), Element.APPS));
        // az_bar is in ARRANGEMENT_KEYS but for the untouched orientation, so it survives the clear.
        assertEquals(Edge.LEFT, store.resolve(PlaceOrientation.LANDSCAPE).slot(Element.AZ).edge);
    }

    @Test
    public void azBarEdgeDefaultsToBottomAndStandsOnEveryEdge() {
        PlaceLayoutStore store = store();
        assertEquals(Edge.BOTTOM, store.resolve(PlaceOrientation.PORTRAIT).slot(Element.AZ).edge);
        assertEquals(Edge.BOTTOM, store.resolve(PlaceOrientation.LANDSCAPE).slot(Element.AZ).edge);

        store.setAzBarEdge(PlaceOrientation.PORTRAIT, Edge.LEFT);
        store.setAzBarEdge(PlaceOrientation.LANDSCAPE, Edge.LEFT);
        assertEquals("portrait stands a column of its own now", Edge.LEFT,
            store.resolve(PlaceOrientation.PORTRAIT).slot(Element.AZ).edge);
        assertEquals(Edge.LEFT, store.resolve(PlaceOrientation.LANDSCAPE).slot(Element.AZ).edge);

        store.setAzBarEdge(PlaceOrientation.PORTRAIT, Edge.TOP);
        assertEquals(Edge.TOP, store.resolve(PlaceOrientation.PORTRAIT).slot(Element.AZ).edge);
    }

    @Test
    public void clearingRemovesTheAzBarEdge() {
        PlaceLayoutStore store = store();
        store.setAzBarEdge(PlaceOrientation.LANDSCAPE, Edge.RIGHT);
        store.clear(PlaceOrientation.LANDSCAPE);
        assertEquals(Edge.BOTTOM, store.resolve(PlaceOrientation.LANDSCAPE).slot(Element.AZ).edge);
    }

    @Test
    public void everyWriteMovesTheRevisionSoACachedLayoutIsRetired() {
        PlaceLayoutStore store = store();
        int before = store.revision();
        store.setAppsRow(PlaceOrientation.PORTRAIT, RowPlacement.LEFT);
        assertNotEquals(before, store.revision());
    }

    // ------------------------------------------------------------------ memory

    @Test
    public void theTerminalAndTheDisplayEachRememberTheirKeyboardAndHomeNeverDoes() {
        PlaceLayoutStore store = store();
        for (PageKind place : PageKind.values())
            assertFalse(place.toString(), store.wasKeyboardOpen(place));

        store.setKeyboardOpen(PageKind.DISPLAY, true);
        assertTrue(store.wasKeyboardOpen(PageKind.DISPLAY));
        assertFalse("the terminal keeps its own", store.wasKeyboardOpen(PageKind.TERMINAL));

        store.setKeyboardOpen(PageKind.TERMINAL, true);
        store.setKeyboardOpen(PageKind.DISPLAY, false);
        assertTrue(store.wasKeyboardOpen(PageKind.TERMINAL));
        assertFalse(store.wasKeyboardOpen(PageKind.DISPLAY));

        // Home remembers its own, as the terminal does.
        assertFalse(store.wasKeyboardOpen(PageKind.HOME));
        store.setKeyboardOpen(PageKind.HOME, true);
        assertTrue(store.wasKeyboardOpen(PageKind.HOME));
        assertTrue("the terminal keeps its own", store.wasKeyboardOpen(PageKind.TERMINAL));
        store.setKeyboardOpen(PageKind.HOME, false);
        assertFalse(store.wasKeyboardOpen(PageKind.HOME));
    }

    /** Minimal mode is read once per revision, and follows every write that moves it. */
    @Test
    public void minimalModeFollowsWritesFromAnywhere() {
        PlaceLayoutStore store = store();
        PlaceLayoutStore view = store.forVariant(LayoutVariant.NORMAL);
        assertFalse(store.isMinimal());
        assertFalse(view.isMinimal());
        store.setMinimal(true);
        assertTrue("a variant view reads the root's write", view.isMinimal());
        // Another store over the same preferences, as the settings screens keep.
        store().setMinimal(false);
        assertFalse(store.isMinimal());
        // And a write to the preferences themselves.
        prefs.edit().putBoolean("place.minimal", true).commit();
        assertTrue(store.isMinimal());
        assertTrue(view.isMinimal());
    }

    @Test
    public void minimalModeIsOneFlagForTheWholeLauncherBesideTheKeyboardMemory() {
        PlaceLayoutStore store = store();
        assertFalse(store.isMinimal());

        store.setKeyboardOpen(PageKind.TERMINAL, true);
        store.setMinimal(true);
        assertTrue(store.isMinimal());
        assertTrue("one key, no place's", prefs.contains("place.minimal"));
        for (PageKind place : PageKind.values())
            assertFalse(place.toString(), prefs.contains("place." + PlaceLayoutStore.placeKey(place) + ".minimal"));
        // The mode does not overwrite the keyboard the place remembers; it only overrides it.
        assertTrue(store.wasKeyboardOpen(PageKind.TERMINAL));
        assertFalse(MinimalMode.keyboardOnEnter(store.wasKeyboardOpen(PageKind.TERMINAL),
            store.isMinimal()));

        // Remembered until it is turned off, across a new store over the same preferences.
        assertTrue(store().isMinimal());

        store.setMinimal(false);
        assertFalse(store.isMinimal());
        assertTrue("off again, the keyboard comes back as it was",
            MinimalMode.keyboardOnEnter(store.wasKeyboardOpen(PageKind.TERMINAL),
                store.isMinimal()));
    }

    /**
     * Version 7: the per-place flags fold into the one flag. The terminal's decides; a terminal
     * that never stored one defers to the display's; and every place's own flag goes.
     */
    @Test
    public void thePerPlaceMinimalFlagsFoldIntoOne() {
        prefs.edit().putInt("place.migrated", 6)
            .putBoolean("place.terminal.minimal", true)
            .putBoolean("place.display.minimal", false)
            .commit();
        assertTrue("the terminal's flag decides", store().isMinimal());
        assertFalse(prefs.contains("place.terminal.minimal"));
        assertFalse(prefs.contains("place.display.minimal"));
        assertEquals(MIGRATED, prefs.getInt("place.migrated", 0));

        prefs.edit().clear().putInt("place.migrated", 6)
            .putBoolean("place.terminal.minimal", false)
            .putBoolean("place.display.minimal", true)
            .commit();
        assertFalse("a terminal that said no wins over a display that said yes",
            store().isMinimal());

        prefs.edit().clear().putInt("place.migrated", 6)
            .putBoolean("place.display.minimal", true)
            .commit();
        assertTrue("with no word from the terminal, the display's flag decides",
            store().isMinimal());

        prefs.edit().clear().putInt("place.migrated", 6).commit();
        assertFalse(store().isMinimal());
        assertFalse("nothing to fold writes nothing", prefs.contains("place.minimal"));

        // An install already on version 7 keeps its flag: the fold does not run again.
        prefs.edit().clear().putInt("place.migrated", 7)
            .putBoolean("place.minimal", true)
            .putBoolean("place.terminal.minimal", false)
            .commit();
        assertTrue(store().isMinimal());
    }

    /**
     * Version 8: the A–Z index's minimised pull tab is gone. Its flag is deleted from both layouts
     * in both orientations, and an index that was minimised reads as shown, on the edge it held.
     */
    @Test
    public void aMinimisedIndexComesBackAsShown() {
        prefs.edit().putInt("place.migrated", 7)
            .putBoolean("layout.portrait.az_row", true)
            .putBoolean("layout.portrait.az_minimised", true)
            .putString("layout.portrait.az_bar", "right")
            .putBoolean("layout.minimal.landscape.az_minimised", true)
            .commit();
        PlaceLayoutStore store = store();
        assertEquals(MIGRATED, prefs.getInt("place.migrated", 0));
        assertFalse(prefs.contains("layout.portrait.az_minimised"));
        assertFalse(prefs.contains("layout.minimal.landscape.az_minimised"));
        Slot az = store.slot(PlaceOrientation.PORTRAIT, Element.AZ);
        assertFalse("a minimised index reads as shown", az.hidden);
        assertEquals(Edge.RIGHT, az.edge);
        assertTrue(EdgeStackPolicy.claimsBand(store.resolve(PlaceOrientation.PORTRAIT),
            Element.AZ));
    }

    @Test
    public void theBarRestsOncePerOrientationForEveryPlace() {
        PlaceLayoutStore store = store();
        // Portrait starts compact, the way the launcher's one status bar always has.
        assertTrue(store.isStatusCompact(PlaceOrientation.PORTRAIT));
        store.setStatusCompact(PlaceOrientation.PORTRAIT, false);
        // Portrait opened the bar; the landscape screen it never opened it on is untouched.
        assertFalse(store.isStatusCompact(PlaceOrientation.PORTRAIT));
        assertTrue(store.isStatusCompact(PlaceOrientation.LANDSCAPE));
        // And the other way about: a landscape bar left open stays open there and nowhere else.
        store.setStatusCompact(PlaceOrientation.LANDSCAPE, false);
        store.setStatusCompact(PlaceOrientation.PORTRAIT, true);
        assertFalse(store.isStatusCompact(PlaceOrientation.LANDSCAPE));
        assertTrue(store.isStatusCompact(PlaceOrientation.PORTRAIT));
    }

    @Test
    public void anExplicitlyOpenedBarBeatsEveryDefaultAndSurvivesAReopen() {
        PlaceLayoutStore store = store();
        // The landscape default is compact. A user who says otherwise is not asked again — not by
        // the default, and not by the next store built over the same preferences.
        store.setStatusCompact(PlaceOrientation.LANDSCAPE, false);
        assertFalse(store.isStatusCompact(PlaceOrientation.LANDSCAPE));
        assertFalse(store().isStatusCompact(PlaceOrientation.LANDSCAPE));
        assertEquals(MIGRATED, prefs.getInt("place.migrated", 0));
    }

    @Test
    public void portraitKeepsTheStateTheLaunchersOneBarAlwaysRead() {
        // Portrait's default is the old global, unchanged: nothing about portrait moves here.
        prefs.edit().putBoolean("top_pane_clock_collapsed", false).commit();
        PlaceLayoutStore store = store();
        assertFalse(store.isStatusCompact(PlaceOrientation.PORTRAIT));
        // The same global with the migration already run seeds landscape too, so the expanded bar
        // the user chose is what landscape reads as well.
        assertFalse(store.isStatusCompact(PlaceOrientation.LANDSCAPE));
    }

    @Test
    public void aRestingStateNobodyChoseIsNeverWrittenDown() {
        PlaceLayoutStore store = store();
        assertTrue(store.isStatusCompact(PlaceOrientation.LANDSCAPE));
        assertTrue(store.isStatusCompact(PlaceOrientation.PORTRAIT));
        // Reading a default must not pin it: the store cannot tell a pinned default from a choice
        // afterwards, so one written here is a choice the user can never be given back.
        assertFalse(prefs.contains("layout.landscape.status_compact"));
        assertFalse(prefs.contains("layout.portrait.status_compact"));
    }

    @Test
    public void theRestingStateIsSeededFromTheTerminalsOneValue() {
        // An install that migrated before the key moved to the orientation: one value per place.
        prefs.edit()
            .putInt("place.migrated", 4)
            .putBoolean("place.terminal.status_compact", false)
            .putBoolean("place.home.status_compact", true)
            .commit();

        PlaceLayoutStore store = store();
        // The terminal's open bar is still open — in both orientations, so the choice is kept
        // wherever the user had it, and the landscape default does not get to overrule it.
        assertFalse(store.isStatusCompact(PlaceOrientation.PORTRAIT));
        assertFalse(store.isStatusCompact(PlaceOrientation.LANDSCAPE));
        // The keys it came from are gone, and the fold does not run again.
        assertFalse(prefs.contains("place.terminal.status_compact"));
        assertFalse(prefs.contains("place.home.status_compact"));
        assertFalse(prefs.contains("place.terminal.landscape.status_compact"));
        assertEquals(MIGRATED, prefs.getInt("place.migrated", 0));

        store.setStatusCompact(PlaceOrientation.LANDSCAPE, true);
        PlaceLayoutStore reopened = store();
        assertTrue(reopened.isStatusCompact(PlaceOrientation.LANDSCAPE));
        assertFalse(reopened.isStatusCompact(PlaceOrientation.PORTRAIT));
    }

    // ------------------------------------------------------------------ migration

    @Test
    public void theOldGlobalKeysAreFoldedExactlyOnce() {
        prefs.edit()
            .putString("app_launcher_dock_rail_side", "right")
            .putString("x11_extra_keys_side", "left")
            .putBoolean("x11_hide_status_bar", true)
            .putBoolean("x11_keyboard_shown", true)
            // Expanded, which is not the shipped default: only the migration can produce it.
            .putBoolean("top_pane_clock_collapsed", false)
            .commit();

        PlaceLayoutStore store = store();
        assertEquals(RowPlacement.RIGHT,
            rowOf(store.resolve(PlaceOrientation.LANDSCAPE), Element.APPS));
        for (PlaceOrientation orientation : PlaceOrientation.values())
            assertFalse("status " + orientation, store.isStatusCompact(orientation));
        // The display's old extra-keys column was the display's alone; the shared layout is the
        // terminal's, which never had one.
        assertEquals(RowPlacement.BOTTOM,
            rowOf(store.resolve(PlaceOrientation.LANDSCAPE), Element.EXTRA_KEYS));
        assertTrue(store.wasKeyboardOpen(PageKind.DISPLAY));
        // There is no hidden status bar any more, and the display's keyboard memory has moved.
        assertFalse(prefs.contains("x11_hide_status_bar"));
        assertFalse(prefs.contains("x11_keyboard_shown"));
        assertEquals(MIGRATED, prefs.getInt("place.migrated", 0));

        // A second store over the same preferences must not fold anything again: the user's own
        // choices since the migration stand.
        store.setAppsRow(PlaceOrientation.LANDSCAPE, RowPlacement.LEFT);
        store.setStatusCompact(PlaceOrientation.LANDSCAPE, true);
        PlaceLayoutStore reopened = store();
        assertEquals(RowPlacement.LEFT,
            rowOf(reopened.resolve(PlaceOrientation.LANDSCAPE), Element.APPS));
        assertTrue(reopened.isStatusCompact(PlaceOrientation.LANDSCAPE));
        assertFalse(reopened.isStatusCompact(PlaceOrientation.PORTRAIT));
    }

    @Test
    public void reachingVersionTwoFromVersionOneOnlyRunsTheStepAddedSince() {
        // An install already migrated to version 1 keeps its own choice — re-running version 1's
        // fold would stomp it with the legacy global it was migrated away from.
        prefs.edit()
            .putInt("place.migrated", 1)
            .putString("app_launcher_dock_rail_side", "right")
            .putString("place.terminal.landscape.apps_row", "left")
            .commit();
        launcher.setAppLauncherExtraKeysRowEnabled(false);

        PlaceLayoutStore store = store();
        assertEquals(RowPlacement.LEFT,
            rowOf(store.resolve(PlaceOrientation.LANDSCAPE), Element.APPS));
        // Version 2 still runs: the extra-keys master was off, so it folds to Hidden.
        assertEquals(RowPlacement.HIDDEN,
            rowOf(store.resolve(PlaceOrientation.PORTRAIT), Element.EXTRA_KEYS));
        assertEquals(MIGRATED, prefs.getInt("place.migrated", 0));
    }

    @Test
    public void aFreshInstallHasNothingToFoldAndSaysSo() {
        PlaceLayoutStore store = store();
        assertEquals(MIGRATED, prefs.getInt("place.migrated", 0));
        assertFalse(prefs.contains("layout.landscape.apps_row"));
        assertEquals(RowPlacement.LEFT,
            rowOf(store.resolve(PlaceOrientation.LANDSCAPE), Element.APPS));
    }

    @Test
    public void theKeysAreNamedTheWayTheSpecNamesThem() {
        assertEquals("layout.portrait.apps_row",
            PlaceLayoutStore.layoutKey(PlaceOrientation.PORTRAIT, "apps_row"));
        assertEquals("layout.landscape.extra_keys",
            PlaceLayoutStore.layoutKey(PlaceOrientation.LANDSCAPE, "extra_keys"));
        assertEquals("layout.landscape.status_compact",
            PlaceLayoutStore.layoutKey(PlaceOrientation.LANDSCAPE, "status_compact"));
        assertEquals("place.display.keyboard_open",
            PlaceLayoutStore.memoryKey(PageKind.DISPLAY, "keyboard_open"));
        // The spellings the fold reads from.
        assertEquals("place.home.portrait.apps_row",
            PlaceLayoutStore.legacyArrangementKey(PageKind.HOME, PlaceOrientation.PORTRAIT,
                "apps_row"));
        assertEquals("place.terminal.look.terminal_corner_radius",
            PlaceLayoutStore.legacyLookKey(PageKind.TERMINAL, "terminal_corner_radius"));
    }

    @Test
    public void portraitKeepsASideStoredForIt() {
        // Portrait used to refuse a column and read a side back as the top. Every edge stands in
        // both orientations now; a canvas too narrow for a column is the Layout editor's to warn
        // about rather than the store's to overrule.
        PlaceLayoutStore store = store();
        store.setStatusBarEdge(PlaceOrientation.PORTRAIT, Edge.RIGHT);
        store.setStatusBarEdge(PlaceOrientation.LANDSCAPE, Edge.RIGHT);

        assertEquals(Edge.RIGHT, store.resolve(PlaceOrientation.PORTRAIT).slot(Element.STATUS).edge);
        assertEquals(Edge.RIGHT,
            store.resolve(PlaceOrientation.LANDSCAPE).slot(Element.STATUS).edge);
        store.setStatusBarEdge(PlaceOrientation.PORTRAIT, Edge.BOTTOM);
        assertEquals(Edge.BOTTOM,
            store.resolve(PlaceOrientation.PORTRAIT).slot(Element.STATUS).edge);
    }

    @Test
    public void portraitKeepsASideRowStoredForIt() {
        // The apps row and the extra keys stand in a column in either orientation now, and hidden
        // still stays hidden.
        PlaceLayoutStore store = store();
        store.setAppsRow(PlaceOrientation.PORTRAIT, RowPlacement.LEFT);
        store.setExtraKeys(PlaceOrientation.PORTRAIT, RowPlacement.RIGHT);
        store.setAppsRow(PlaceOrientation.LANDSCAPE, RowPlacement.RIGHT);
        store.setExtraKeys(PlaceOrientation.LANDSCAPE, RowPlacement.HIDDEN);

        PlaceLayout portrait = store.resolve(PlaceOrientation.PORTRAIT);
        assertEquals(RowPlacement.LEFT, rowOf(portrait, Element.APPS));
        assertEquals(RowPlacement.RIGHT, rowOf(portrait, Element.EXTRA_KEYS));
        assertEquals(RowPlacement.RIGHT,
            rowOf(store.resolve(PlaceOrientation.LANDSCAPE), Element.APPS));
        assertEquals(RowPlacement.HIDDEN,
            rowOf(store.resolve(PlaceOrientation.LANDSCAPE), Element.EXTRA_KEYS));
    }

    // ------------------------------------------------------------------ slots and stack order

    @Test
    public void everySlotReadsBackTheKeyItHasAlwaysBeenStoredUnder() {
        PlaceLayoutStore store = store();
        assertEquals("layout.landscape.status_bar",
            PlaceLayoutStore.layoutKey(PlaceOrientation.LANDSCAPE, Element.STATUS.storageKey()));
        assertEquals("layout.landscape.apps_row",
            PlaceLayoutStore.layoutKey(PlaceOrientation.LANDSCAPE, Element.APPS.storageKey()));
        assertEquals("layout.landscape.az_bar",
            PlaceLayoutStore.layoutKey(PlaceOrientation.LANDSCAPE, Element.AZ.storageKey()));
        assertEquals("layout.landscape.extra_keys",
            PlaceLayoutStore.layoutKey(PlaceOrientation.LANDSCAPE,
                Element.EXTRA_KEYS.storageKey()));
        assertEquals("layout.portrait.apps_row_order",
            PlaceLayoutStore.layoutKey(PlaceOrientation.PORTRAIT,
                PlaceLayoutStore.orderKeyName(Element.APPS)));

        // Written the old way, read back as a slot.
        store.setAppsRow(PlaceOrientation.PORTRAIT, RowPlacement.RIGHT);
        assertEquals(new Slot(false, Edge.RIGHT, Element.APPS.defaultOrder(Edge.RIGHT)),
            store.slot(PlaceOrientation.PORTRAIT, Element.APPS));
        // Written as a slot, read back the old way.
        store.setSlot(PlaceOrientation.PORTRAIT, Element.EXTRA_KEYS, new Slot(false, Edge.LEFT, 1));
        assertEquals(RowPlacement.LEFT, store.extraKeys(PlaceOrientation.PORTRAIT));
        assertEquals("left", prefs.getString("layout.portrait.extra_keys", null));
        assertEquals(1, prefs.getInt("layout.portrait.extra_keys_order", -1));
    }

    @Test
    public void theStatusBarIsStoredHiddenTheWayTheRowsAre() {
        PlaceLayoutStore store = store();
        store.setSlot(PlaceOrientation.PORTRAIT, Element.STATUS, Slot.hiddenFrom(Edge.BOTTOM, 3));
        assertEquals("hidden", prefs.getString("layout.portrait.status_bar", null));
        Slot slot = store.slot(PlaceOrientation.PORTRAIT, Element.STATUS);
        assertTrue(slot.hidden);
        assertEquals("the edge it went away from is remembered, for the tray to bring it back to",
            Edge.BOTTOM, slot.edge);
        assertEquals(3, slot.order);
        assertTrue(store.resolve(PlaceOrientation.PORTRAIT).slot(Element.STATUS).hidden);
        assertFalse("the other orientation keeps its bar",
            store.resolve(PlaceOrientation.LANDSCAPE).slot(Element.STATUS).hidden);
        assertEquals("the placement key itself names no edge while the bar is away",
            Edge.TOP, store.statusBarEdge(PlaceOrientation.PORTRAIT));

        // Hidden with nothing remembered — written before the edge was kept — it reads as the
        // top it started on.
        prefs.edit().putString("layout.landscape.status_bar", "hidden").commit();
        Slot unremembered = store.slot(PlaceOrientation.LANDSCAPE, Element.STATUS);
        assertEquals(Edge.TOP, unremembered.edge);

        // Standing it on an edge brings it back.
        store.setStatusBarEdge(PlaceOrientation.PORTRAIT, Edge.BOTTOM);
        assertFalse(store.slot(PlaceOrientation.PORTRAIT, Element.STATUS).hidden);
        assertEquals(Edge.BOTTOM, store.slot(PlaceOrientation.PORTRAIT, Element.STATUS).edge);
    }

    @Test
    public void aStoredPlacementWidensToEveryEdgeAndToHidden() {
        // The four spellings the rows have always been stored as still read, in both orientations,
        // and "top" — which the old three-way placement had no room for — reads as the top edge.
        store();
        for (String value : new String[] {"bottom", "left", "right", "top", "hidden"}) {
            for (PlaceOrientation orientation : PlaceOrientation.values()) {
                prefs.edit().putString("layout." + orientation.storageValue() + ".apps_row",
                    value).commit();
                Slot slot = store().slot(orientation, Element.APPS);
                if ("hidden".equals(value)) {
                    // Whether it shows is the kind's now; the spelling still names no edge.
                    assertEquals(value, Edge.BOTTOM, slot.edge);
                } else {
                    assertFalse(value, slot.hidden);
                    assertEquals(value, Edge.parse(value, Edge.TOP), slot.edge);
                }
            }
        }
        // A value nobody recognises still falls back to what the launcher has always shown.
        prefs.edit().putString("layout.landscape.apps_row", "sideways").commit();
        assertEquals(Edge.LEFT, store().slot(PlaceOrientation.LANDSCAPE, Element.APPS).edge);
    }

    @Test
    public void anAbsentOrderKeyIsTheStackTheLauncherAlreadyDraws() {
        PlaceLayoutStore store = store();
        PlaceLayout portrait = store.resolve(PlaceOrientation.PORTRAIT);
        // Portrait ships the status bar on the top and the three rows on the bottom.
        assertEquals(new Slot(false, Edge.TOP, 0), portrait.slot(Element.STATUS));
        assertEquals(new Slot(false, Edge.BOTTOM, 0), portrait.slot(Element.EXTRA_KEYS));
        assertEquals(new Slot(false, Edge.BOTTOM, 1), portrait.slot(Element.AZ));
        assertEquals(new Slot(false, Edge.BOTTOM, 2), portrait.slot(Element.APPS));
        assertEquals(java.util.Arrays.asList(Element.EXTRA_KEYS, Element.AZ, Element.APPS),
            EdgeStackPolicy.stack(portrait, Edge.BOTTOM));

        // Landscape ships the pinned apps as the left rail, so they take the rail's band.
        PlaceLayout landscape = store.resolve(PlaceOrientation.LANDSCAPE);
        assertEquals(new Slot(false, Edge.LEFT, 1), landscape.slot(Element.APPS));
        assertEquals(java.util.Arrays.asList(Element.APPS),
            EdgeStackPolicy.stack(landscape, Edge.LEFT));
        assertFalse("nothing is written until something is re-ordered",
            prefs.contains("layout.portrait.apps_row_order"));
    }

    @Test
    public void anOrderFollowsTheEdgeTheElementIsMovedTo() {
        PlaceLayoutStore store = store();
        // No order of its own: the default is read against whichever edge it is standing on.
        assertEquals(Element.AZ.defaultOrder(Edge.BOTTOM),
            store.slotOrder(PlaceOrientation.PORTRAIT, Element.AZ));
        store.setAzBarEdge(PlaceOrientation.PORTRAIT, Edge.RIGHT);
        assertEquals(Element.AZ.defaultOrder(Edge.RIGHT),
            store.slotOrder(PlaceOrientation.PORTRAIT, Element.AZ));

        store.setSlotOrder(PlaceOrientation.PORTRAIT, Element.AZ, 0);
        assertEquals(0, store.slotOrder(PlaceOrientation.PORTRAIT, Element.AZ));
        assertEquals("the other orientation is untouched", Element.AZ.defaultOrder(Edge.BOTTOM),
            store.slotOrder(PlaceOrientation.LANDSCAPE, Element.AZ));
    }

    @Test
    public void clearingPutsAReorderBackToo() {
        PlaceLayoutStore store = store();
        store.setSlot(PlaceOrientation.LANDSCAPE, Element.EXTRA_KEYS,
            new Slot(false, Edge.RIGHT, 0));
        assertTrue(prefs.contains("layout.landscape.extra_keys_order"));
        store.clear(PlaceOrientation.LANDSCAPE);
        assertFalse(prefs.contains("layout.landscape.extra_keys_order"));
        assertEquals(Element.EXTRA_KEYS.defaultOrder(Edge.BOTTOM),
            store.slotOrder(PlaceOrientation.LANDSCAPE, Element.EXTRA_KEYS));
    }

    // ------------------------------------------------------------------ the three sizes

    @Test
    public void theSizeKeysAreNamedTheWayTheSpecNamesThem() {
        assertEquals("layout.portrait.dock_height",
            PlaceLayoutStore.layoutKey(PlaceOrientation.PORTRAIT, "dock_height"));
        assertEquals("layout.landscape.keyboard_height",
            PlaceLayoutStore.layoutKey(PlaceOrientation.LANDSCAPE, "keyboard_height"));
        assertEquals("layout.portrait.keyboard_chin",
            PlaceLayoutStore.layoutKey(PlaceOrientation.PORTRAIT, "keyboard_chin"));
    }

    @Test
    public void aFreshInstallResolvesTheSizesItShippedWith() {
        PlaceLayoutStore store = store();
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            assertEquals(orientation + " dock", TERMUX_APP.DEFAULT_APP_LAUNCHER_BAR_HEIGHT,
                store.dockHeightScale(orientation), 0.0001f);
            assertEquals(orientation + " keyboard",
                TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_HEIGHT_SCALE,
                store.keyboardHeightScale(orientation), 0.0001f);
            assertEquals(orientation + " chin", TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_BOTTOM_PADDING,
                store.keyboardChinDp(orientation));
        }
    }

    @Test
    public void aSizeWrittenForOneOrientationLeavesTheOtherAlone() {
        PlaceLayoutStore store = store();
        store.setKeyboardHeightScale(PlaceOrientation.PORTRAIT, 1.4f);
        store.setDockHeightScale(PlaceOrientation.PORTRAIT, 1.2f);
        store.setKeyboardChinDp(PlaceOrientation.PORTRAIT, 18);

        assertEquals(1.4f, store.keyboardHeightScale(PlaceOrientation.PORTRAIT), 0.0001f);
        assertEquals(1.2f, store.dockHeightScale(PlaceOrientation.PORTRAIT), 0.0001f);
        assertEquals(18, store.keyboardChinDp(PlaceOrientation.PORTRAIT));
        assertEquals("landscape is untouched", TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_HEIGHT_SCALE,
            store.keyboardHeightScale(PlaceOrientation.LANDSCAPE), 0.0001f);
        assertEquals(TERMUX_APP.DEFAULT_APP_LAUNCHER_BAR_HEIGHT,
            store.dockHeightScale(PlaceOrientation.LANDSCAPE), 0.0001f);
        assertEquals(TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_BOTTOM_PADDING,
            store.keyboardChinDp(PlaceOrientation.LANDSCAPE));
    }

    @Test
    public void aSizeIsClampedOnTheWayInAndOnTheWayOut() {
        PlaceLayoutStore store = store();
        store.setKeyboardHeightScale(PlaceOrientation.PORTRAIT, 9f);
        store.setDockHeightScale(PlaceOrientation.PORTRAIT, -3f);
        store.setKeyboardChinDp(PlaceOrientation.PORTRAIT, 400);
        assertEquals(TERMUX_APP.MAX_IN_APP_KEYBOARD_HEIGHT_SCALE,
            store.keyboardHeightScale(PlaceOrientation.PORTRAIT), 0.0001f);
        assertEquals(TERMUX_APP.MIN_APP_LAUNCHER_BAR_HEIGHT,
            store.dockHeightScale(PlaceOrientation.PORTRAIT), 0.0001f);
        assertEquals(TERMUX_APP.MAX_IN_APP_KEYBOARD_BOTTOM_PADDING,
            store.keyboardChinDp(PlaceOrientation.PORTRAIT));

        // And a number written into the file by hand is clamped as it is read back.
        prefs.edit()
            .putFloat("layout.landscape.keyboard_height", 0.01f)
            .putFloat("layout.landscape.dock_height", 99f)
            .putInt("layout.landscape.keyboard_chin", -5)
            .commit();
        assertEquals(TERMUX_APP.MIN_IN_APP_KEYBOARD_HEIGHT_SCALE,
            store.keyboardHeightScale(PlaceOrientation.LANDSCAPE), 0.0001f);
        assertEquals(TERMUX_APP.MAX_APP_LAUNCHER_BAR_HEIGHT,
            store.dockHeightScale(PlaceOrientation.LANDSCAPE), 0.0001f);
        assertEquals(TERMUX_APP.MIN_IN_APP_KEYBOARD_BOTTOM_PADDING,
            store.keyboardChinDp(PlaceOrientation.LANDSCAPE));
    }

    @Test
    public void theFirstRunSeedsEachOrientationFromTheValuesTheTerminalResolvedToBefore() {
        // What an install upgrading into the Layout editor is carrying: a keyboard height per
        // orientation, one chin, a shared dock height, and one place that took a dock height of
        // its own while the look keys could still be scoped.
        prefs.edit()
            .putFloat(TERMUX_APP.KEY_IN_APP_KEYBOARD_HEIGHT_SCALE, 1.2f)
            .putFloat(TERMUX_APP.KEY_IN_APP_KEYBOARD_HEIGHT_SCALE_LANDSCAPE, 0.9f)
            .putInt(TERMUX_APP.KEY_IN_APP_KEYBOARD_BOTTOM_PADDING, 14)
            .putFloat(TERMUX_APP.KEY_APP_LAUNCHER_BAR_HEIGHT, 2.0f)
            .putFloat(PlaceLayoutStore.legacyLookKey(PageKind.DISPLAY,
                TERMUX_APP.KEY_APP_LAUNCHER_BAR_HEIGHT), 1.1f)
            .commit();

        PlaceLayoutStore store = store();

        assertEquals(MIGRATED, prefs.getInt("place.migrated", 0));
        assertEquals(1.2f, store.keyboardHeightScale(PlaceOrientation.PORTRAIT), 0.0001f);
        assertEquals(0.9f, store.keyboardHeightScale(PlaceOrientation.LANDSCAPE), 0.0001f);
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            assertEquals(orientation + " chin", 14, store.keyboardChinDp(orientation));
            // The display kept a dock height of its own; the shared layout is the terminal's,
            // which took the shared one.
            assertEquals(orientation + " dock", 2.0f, store.dockHeightScale(orientation), 0.0001f);
        }
        // Dock height left the scopable look keys, so the old override goes with them.
        assertFalse(prefs.contains(PlaceLayoutStore.legacyLookKey(PageKind.DISPLAY,
            TERMUX_APP.KEY_APP_LAUNCHER_BAR_HEIGHT)));
    }

    @Test
    public void theSizesAreSeededOnceAndNeverAgain() {
        prefs.edit()
            .putFloat(TERMUX_APP.KEY_IN_APP_KEYBOARD_HEIGHT_SCALE, 1.2f)
            .putInt(TERMUX_APP.KEY_IN_APP_KEYBOARD_BOTTOM_PADDING, 14)
            .putFloat(TERMUX_APP.KEY_APP_LAUNCHER_BAR_HEIGHT, 2.0f)
            .commit();
        PlaceLayoutStore store = store();
        store.setKeyboardHeightScale(PlaceOrientation.PORTRAIT, 1.5f);
        store.setKeyboardChinDp(PlaceOrientation.PORTRAIT, 4);
        store.setDockHeightScale(PlaceOrientation.PORTRAIT, 0.8f);

        PlaceLayoutStore reopened = store();

        assertEquals(1.5f, reopened.keyboardHeightScale(PlaceOrientation.PORTRAIT), 0.0001f);
        assertEquals(4, reopened.keyboardChinDp(PlaceOrientation.PORTRAIT));
        assertEquals(0.8f, reopened.dockHeightScale(PlaceOrientation.PORTRAIT), 0.0001f);
    }

    @Test
    public void anInstallAlreadyOnVersionTwoStillGetsTheSizes() {
        prefs.edit()
            .putInt("place.migrated", 2)
            .putFloat(TERMUX_APP.KEY_IN_APP_KEYBOARD_HEIGHT_SCALE, 1.3f)
            .commit();

        PlaceLayoutStore store = store();

        assertEquals(MIGRATED, prefs.getInt("place.migrated", 0));
        assertEquals(1.3f, store.keyboardHeightScale(PlaceOrientation.LANDSCAPE), 0.0001f);
    }

    @Test
    public void landscapeTakesPortraitsKeyboardHeightWhenItNeverHadOneOfItsOwn() {
        // The landscape global fell back to the portrait one, so the seed has to as well.
        prefs.edit().putFloat(TERMUX_APP.KEY_IN_APP_KEYBOARD_HEIGHT_SCALE, 1.35f).commit();

        PlaceLayoutStore store = store();

        assertEquals(1.35f, store.keyboardHeightScale(PlaceOrientation.LANDSCAPE), 0.0001f);
    }

    @Test
    public void clearingAnOrientationGivesTheSizesBackToo() {
        PlaceLayoutStore store = store();
        store.setKeyboardHeightScale(PlaceOrientation.PORTRAIT, 1.5f);
        store.setDockHeightScale(PlaceOrientation.PORTRAIT, 0.8f);
        store.setKeyboardChinDp(PlaceOrientation.PORTRAIT, 12);

        store.clear(PlaceOrientation.PORTRAIT);

        assertEquals(TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_HEIGHT_SCALE,
            store.keyboardHeightScale(PlaceOrientation.PORTRAIT), 0.0001f);
        assertEquals(TERMUX_APP.DEFAULT_APP_LAUNCHER_BAR_HEIGHT,
            store.dockHeightScale(PlaceOrientation.PORTRAIT), 0.0001f);
        assertEquals(TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_BOTTOM_PADDING,
            store.keyboardChinDp(PlaceOrientation.PORTRAIT));
    }

    // ------------------------------------------------------------------ the Wall strip's row

    @Test
    public void theWallStripsRowIsTodaysHeightUntilItIsSet_andNothingIsWrittenForIt() {
        PlaceLayoutStore store = store();
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            assertEquals(orientation + " row", com.termux.app.dock.WallStripRowPolicy
                .DEFAULT_HEIGHT_DP, store.wallStripHeightDp(orientation));
        }
        assertFalse("reading it migrates nothing",
            prefs.contains("layout.portrait.wall_strip_height"));
        assertFalse(prefs.contains("layout.landscape.wall_strip_height"));
    }

    @Test
    public void theWallStripsRowIsTheOrientationsAndClamped() {
        PlaceLayoutStore store = store();
        store.setWallStripHeightDp(PlaceOrientation.PORTRAIT, 104);
        assertEquals(104, store.wallStripHeightDp(PlaceOrientation.PORTRAIT));
        assertEquals(104, prefs.getInt("layout.portrait.wall_strip_height", -1));
        assertEquals("landscape is untouched",
            com.termux.app.dock.WallStripRowPolicy.DEFAULT_HEIGHT_DP,
            store.wallStripHeightDp(PlaceOrientation.LANDSCAPE));

        store.setWallStripHeightDp(PlaceOrientation.PORTRAIT, 4);
        assertEquals(com.termux.app.dock.WallStripRowPolicy.MIN_HEIGHT_DP,
            store.wallStripHeightDp(PlaceOrientation.PORTRAIT));
        prefs.edit().putInt("layout.landscape.wall_strip_height", 999).commit();
        assertEquals(com.termux.app.dock.WallStripRowPolicy.MAX_HEIGHT_DP,
            store.wallStripHeightDp(PlaceOrientation.LANDSCAPE));
    }

    @Test
    public void theWallStripsRowIsTheTerminalLayoutsOwn() {
        PlaceLayoutStore store = store();
        store.setHomeLayout(true);
        PlaceLayoutStore home = store.forVariant(LayoutVariant.HOME);
        home.setWallStripHeightDp(PlaceOrientation.PORTRAIT, 64);
        assertEquals(64, home.wallStripHeightDp(PlaceOrientation.PORTRAIT));
        assertEquals("the Home layout's row is the normal one's (#84)", 64,
            store.forVariant(LayoutVariant.NORMAL).wallStripHeightDp(PlaceOrientation.PORTRAIT));
        assertFalse(store.arrangementsDiffer(LayoutVariant.HOME, LayoutVariant.NORMAL));
        store.forVariant(LayoutVariant.MINIMAL).setWallStripHeightDp(PlaceOrientation.PORTRAIT, 96);
        assertEquals("one size shared by every kind (ADR 0020 §3)", 96,
            home.wallStripHeightDp(PlaceOrientation.PORTRAIT));
    }

    @Test
    public void clearingAnOrientationGivesTheWallStripsRowBack() {
        PlaceLayoutStore store = store();
        store.setWallStripHeightDp(PlaceOrientation.PORTRAIT, 120);
        store.clear(PlaceOrientation.PORTRAIT);
        assertEquals(com.termux.app.dock.WallStripRowPolicy.DEFAULT_HEIGHT_DP,
            store.wallStripHeightDp(PlaceOrientation.PORTRAIT));
    }

    // ------------------------------------------------------------------ under the keyboard

    @Test
    public void anInstallThatNeverPutABandUnderTheKeyboardReadsAsItAlwaysDid() {
        // A store written before the slot existed: a re-ordered bottom and nothing else.
        prefs.edit()
            .putString("layout.portrait.extra_keys", "bottom")
            .putInt("layout.portrait.extra_keys_order", 2)
            .putInt("layout.portrait.apps_row_order", 0)
            .commit();
        PlaceLayout layout = store().resolve(PlaceOrientation.PORTRAIT);
        for (Element element : Element.values())
            assertFalse(element.toString(), layout.slot(element).underKeyboard);
        assertTrue(EdgeStackPolicy.underKeyboard(layout).isEmpty());
        // Reading wrote nothing.
        assertFalse(prefs.contains("layout.portrait."
            + PlaceLayoutStore.underKeyboardKeyName(Element.EXTRA_KEYS)));
    }

    @Test
    public void aBandUnderTheKeyboardIsKeptPerOrientationAndTakenBack() {
        PlaceLayoutStore store = store();
        store.setSlot(PlaceOrientation.PORTRAIT, Element.EXTRA_KEYS,
            new Slot(false, Edge.BOTTOM, 0, true));
        assertEquals(new Slot(false, Edge.BOTTOM, 0, true),
            store().slot(PlaceOrientation.PORTRAIT, Element.EXTRA_KEYS));
        assertFalse("landscape keeps its own",
            store().slot(PlaceOrientation.LANDSCAPE, Element.EXTRA_KEYS).underKeyboard);
        assertEquals(Arrays.asList(Element.EXTRA_KEYS),
            EdgeStackPolicy.underKeyboard(store().resolve(PlaceOrientation.PORTRAIT)));

        // Put away, it remembers the side it comes back to.
        store.setSlot(PlaceOrientation.PORTRAIT, Element.EXTRA_KEYS,
            new Slot(true, Edge.BOTTOM, 0, true));
        assertTrue(store().slot(PlaceOrientation.PORTRAIT, Element.EXTRA_KEYS).underKeyboard);

        store.setSlot(PlaceOrientation.PORTRAIT, Element.EXTRA_KEYS,
            new Slot(false, Edge.BOTTOM, 0));
        assertFalse(store().slot(PlaceOrientation.PORTRAIT, Element.EXTRA_KEYS).underKeyboard);
    }

    @Test
    public void theStatusBarIsNeverWrittenUnderTheKeyboard() {
        PlaceLayoutStore store = store();
        store.setSlot(PlaceOrientation.PORTRAIT, Element.STATUS,
            new Slot(false, Edge.BOTTOM, 0, true));
        assertFalse(store().slot(PlaceOrientation.PORTRAIT, Element.STATUS).underKeyboard);
        assertFalse(store().slotUnderKeyboard(PlaceOrientation.PORTRAIT, Element.STATUS));
    }

    @Test
    public void clearingAnOrientationTakesItsBandsBackOverTheKeyboard() {
        PlaceLayoutStore store = store();
        store.setSlot(PlaceOrientation.PORTRAIT, Element.APPS,
            new Slot(false, Edge.BOTTOM, 0, true));
        store.clear(PlaceOrientation.PORTRAIT);
        assertFalse(store().slotUnderKeyboard(PlaceOrientation.PORTRAIT, Element.APPS));
    }

    /**
     * One element's slot as the terse row placement the old model spelled. Only the tests speak
     * it now: the model itself keeps the slot, so a bar on the top edge is a top edge rather than
     * being folded into the bottom, and this helper says so by refusing to name one.
     */
    static PlaceLayout.RowPlacement rowOf(PlaceLayout layout, Element element) {
        Slot slot = layout.slot(element);
        if (slot.hidden) return PlaceLayout.RowPlacement.HIDDEN;
        switch (slot.edge) {
            case LEFT: return PlaceLayout.RowPlacement.LEFT;
            case RIGHT: return PlaceLayout.RowPlacement.RIGHT;
            case BOTTOM: return PlaceLayout.RowPlacement.BOTTOM;
            default: throw new AssertionError("no row placement for " + slot);
        }
    }

    // ------------------------------------------------------------------ the minimal layout

    /** The normal layout's stored keys, which nothing about the minimal layout may move. */
    private java.util.Map<String, Object> normalKeys() {
        java.util.Map<String, Object> keys = new java.util.TreeMap<>();
        for (java.util.Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            String key = entry.getKey();
            if (key.startsWith("layout.portrait.") || key.startsWith("layout.landscape."))
                keys.put(key, entry.getValue());
        }
        return keys;
    }

    @Test
    public void theMinimalLayoutKeepsItsKeysBesideTheNormalOnes() {
        assertEquals("layout.portrait.apps_row",
            PlaceLayoutStore.layoutKey(LayoutVariant.NORMAL, PlaceOrientation.PORTRAIT, "apps_row"));
        assertEquals("layout.portrait.apps_row",
            PlaceLayoutStore.layoutKey(PlaceOrientation.PORTRAIT, "apps_row"));
        assertEquals("layout.minimal.portrait.apps_row",
            PlaceLayoutStore.layoutKey(LayoutVariant.MINIMAL, PlaceOrientation.PORTRAIT, "apps_row"));
        assertEquals("layout.minimal.landscape.keyboard_form",
            PlaceLayoutStore.layoutKey(LayoutVariant.MINIMAL, PlaceOrientation.LANDSCAPE,
                "keyboard_form"));
    }

    @Test
    public void theMinimalLayoutIsSeededFromTheNormalOneWithMinimalModeTakenOff() {
        PlaceLayoutStore store = store();
        store.setAppsRow(PlaceOrientation.PORTRAIT, RowPlacement.BOTTOM);
        store.setKeyboardForm(PlaceOrientation.PORTRAIT, KeyboardForm.SPLIT);
        store.setWidgetColumns(PlaceOrientation.PORTRAIT, 6);
        java.util.Map<String, Object> before = normalKeys();

        PlaceLayout minimal = store.resolve(PlaceOrientation.PORTRAIT, LayoutVariant.MINIMAL);

        for (Element element : Element.values())
            assertTrue(element.name(), minimal.slot(element).hidden);
        // What is not an element's is the normal layout's, as it stood.
        assertEquals(KeyboardForm.SPLIT, minimal.keyboardForm);
        assertEquals(6, minimal.widgetColumns);
        assertEquals("the normal layout is not touched by reading the minimal one",
            before, normalKeys());
        assertFalse(store.resolve(PlaceOrientation.PORTRAIT, LayoutVariant.NORMAL)
            .slot(Element.APPS).hidden);
        assertTrue(prefs.contains("layout.minimal.portrait.apps_row"));
    }

    @Test
    public void theMinimalLayoutIsSeededOnceAndTheUsersEditsAreItsOwn() {
        PlaceLayoutStore store = store();
        PlaceLayoutStore minimal = store.forVariant(LayoutVariant.MINIMAL);
        // The user brings the apps back into minimal mode.
        minimal.setAppsRow(PlaceOrientation.PORTRAIT, RowPlacement.BOTTOM);
        java.util.Map<String, Object> before = normalKeys();

        // The normal layout moves on afterwards; the minimal one is not re-seeded from it, and
        // its edit does not reach back.
        store.setAppsRow(PlaceOrientation.PORTRAIT, RowPlacement.HIDDEN);
        store.setKeyboardForm(PlaceOrientation.PORTRAIT, KeyboardForm.SPLIT);
        PlaceLayoutStore again = store();
        assertFalse("still shown in minimal",
            again.resolve(PlaceOrientation.PORTRAIT, LayoutVariant.MINIMAL)
                .slot(Element.APPS).hidden);
        assertEquals(KeyboardForm.DOCKED,
            again.resolve(PlaceOrientation.PORTRAIT, LayoutVariant.MINIMAL).keyboardForm);
        assertTrue(again.resolve(PlaceOrientation.PORTRAIT, LayoutVariant.NORMAL)
            .slot(Element.APPS).hidden);
        assertNotEquals(before, normalKeys());
        assertEquals("the other orientation is seeded on its own", true,
            again.resolve(PlaceOrientation.LANDSCAPE, LayoutVariant.MINIMAL)
                .slot(Element.APPS).hidden);
    }

    @Test
    public void aStoreFollowsMinimalModeUnlessItIsPinnedToAVariant() {
        PlaceLayoutStore store = store();
        store.setAppsRow(PlaceOrientation.PORTRAIT, RowPlacement.BOTTOM);
        assertEquals(LayoutVariant.NORMAL, store.activeVariant());
        assertFalse(store.resolve(PlaceOrientation.PORTRAIT).slot(Element.APPS).hidden);

        store.setMinimal(true);
        assertEquals(LayoutVariant.MINIMAL, store.activeVariant());
        assertTrue(store.resolve(PlaceOrientation.PORTRAIT).slot(Element.APPS).hidden);
        // An edit while minimal lands on the minimal layout.
        store.setAppsRow(PlaceOrientation.PORTRAIT, RowPlacement.BOTTOM);
        assertFalse(store.resolve(PlaceOrientation.PORTRAIT).slot(Element.APPS).hidden);
        // A store pinned to the normal layout keeps reading and writing it whatever the mode is.
        PlaceLayoutStore normal = store.forVariant(LayoutVariant.NORMAL);
        normal.setKeyboardForm(PlaceOrientation.PORTRAIT, KeyboardForm.SPLIT);
        assertEquals(KeyboardForm.SPLIT, normal.resolve(PlaceOrientation.PORTRAIT).keyboardForm);
        assertEquals(KeyboardForm.DOCKED, store.resolve(PlaceOrientation.PORTRAIT).keyboardForm);

        store.setMinimal(false);
        assertEquals(KeyboardForm.SPLIT, store.resolve(PlaceOrientation.PORTRAIT).keyboardForm);
    }

    @Test
    public void clearingTheMinimalLayoutSeedsItAgainAndLeavesTheNormalOneBe() {
        PlaceLayoutStore store = store();
        PlaceLayoutStore minimal = store.forVariant(LayoutVariant.MINIMAL);
        minimal.setAppsRow(PlaceOrientation.PORTRAIT, RowPlacement.BOTTOM);
        store.setKeyboardForm(PlaceOrientation.PORTRAIT, KeyboardForm.SPLIT);
        java.util.Map<String, Object> before = normalKeys();

        minimal.clear(PlaceOrientation.PORTRAIT);

        PlaceLayout reset = minimal.resolve(PlaceOrientation.PORTRAIT);
        assertTrue(reset.slot(Element.APPS).hidden);
        assertEquals("re-seeded from the normal layout as it is now", KeyboardForm.SPLIT,
            reset.keyboardForm);
        assertEquals(before, normalKeys());
    }

    @Test
    public void everyArrangementKeyHasAMinimalTwinAfterSeeding() {
        PlaceLayoutStore store = store();
        store.setAppsRow(PlaceOrientation.PORTRAIT, RowPlacement.BOTTOM);
        store.setDockHeightScale(PlaceOrientation.PORTRAIT, 1.3f);
        store.resolve(PlaceOrientation.PORTRAIT, LayoutVariant.MINIMAL);
        assertEquals(1.3f, prefs.getFloat("layout.minimal.portrait.dock_height", 0f), 0f);
        assertEquals(1.3f, store.forVariant(LayoutVariant.MINIMAL)
            .dockHeightScale(PlaceOrientation.PORTRAIT), 0f);
    }

    /** What the chrome reads while minimal: the apps a user added to the layout are shown. */
    @Test
    public void appsAddedToTheMinimalLayoutAreShownWhileMinimal() {
        PlaceLayoutStore store = store();
        store.setMinimal(true);
        PlaceLayout seeded = store.resolve(PlaceOrientation.PORTRAIT);
        assertFalse(PlaceChromePolicy.appsShown(seeded));
        assertFalse(PlaceChromePolicy.dockShown(seeded));

        store.setAppsRow(PlaceOrientation.PORTRAIT, RowPlacement.BOTTOM);

        PlaceLayout edited = store.resolve(PlaceOrientation.PORTRAIT);
        assertTrue(PlaceChromePolicy.appsShown(edited));
        assertTrue(PlaceChromePolicy.dockShown(edited));
        // Out of minimal mode the normal layout answers, untouched by it.
        store.setMinimal(false);
        assertTrue(PlaceChromePolicy.appsShown(store.resolve(PlaceOrientation.PORTRAIT)));
        store.setMinimal(true);
        assertTrue(PlaceChromePolicy.appsShown(store.resolve(PlaceOrientation.PORTRAIT)));
    }

    // ------------------------------------------------------------------ one layout (ADR 0009)

    private static final PlaceOrientation PORTRAIT = PlaceOrientation.PORTRAIT;
    private static final PlaceOrientation LANDSCAPE = PlaceOrientation.LANDSCAPE;

    /**
     * Since version 16 the Home layout switch is off and no longer dresses Home: a Home page wears
     * its page layout while it holds one (ADR 0015 §3), else the shared layout.
     */
    @Test
    public void theHomeLayoutSwitchIsOffAndAPageLayoutDressesHome() {
        PlaceLayoutStore store = store();
        assertFalse(store.hasHomeLayout());
        assertFalse(PlaceLayoutStore.hasHomeLayout(launcher));
        assertEquals(LayoutVariant.HOME, store.variantFor(PageKind.HOME));

        assertSame(HOME_PAGE, store.variantFor(PageKind.HOME));

        assertEquals(LayoutVariant.HOME, store.variantFor(PageKind.HOME));
        store.setHomeLayout(true);
        assertEquals("the old switch is read by no page", LayoutVariant.HOME,
            store.variantFor(PageKind.HOME));
    }

    @Test
    public void minimalModeDoesNotDressHome() {
        PlaceLayoutStore store = store();
        store.setMinimal(true);
        assertEquals(LayoutVariant.MINIMAL, store.variantFor(PageKind.TERMINAL));
        assertEquals("Home keeps its own layout", HOME_PAGE,
            store.variantFor(PageKind.HOME));
        assertEquals("and the shared layout a store before version 14 held", LayoutVariant.HOME,
            store.variantFor(PageKind.HOME));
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
        assertTrue(PlaceLayoutStore.startsOnNewInstallDefault(0, fresh));
        assertFalse("ran the store before", PlaceLayoutStore.startsOnNewInstallDefault(13, fresh));
        assertFalse("ran an early store", PlaceLayoutStore.startsOnNewInstallDefault(1, fresh));
        assertFalse("updated from a build before the store",
            PlaceLayoutStore.startsOnNewInstallDefault(0, updated));
        assertFalse("no install times", PlaceLayoutStore.startsOnNewInstallDefault(0, null));
        assertFalse("unknown install times",
            PlaceLayoutStore.startsOnNewInstallDefault(0, new long[] {0L, 0L}));
    }

    @Test
    public void theDockDesignIsEachLayoutsOwnKey() {
        PlaceLayoutStore store = store();
        for (LayoutVariant variant : LayoutVariant.values())
            assertEquals(DockStyle.GLASS_TRAY, store.forVariant(variant).dockStyle());

        // One design for every page, held by Home's document (ADR 0023 §1): the last pick wins.
        store.forVariant(LayoutVariant.NORMAL).setDockStyle(DockStyle.LENS_BEADS);
        store.forVariant(LayoutVariant.MINIMAL).setDockStyle(DockStyle.WALL_STRIP);
        assertEquals("wall_strip", prefs.getString("layout.home.dock_design", null));
        assertEquals(DockStyle.WALL_STRIP, store().forVariant(LayoutVariant.NORMAL).dockStyle());
        assertEquals(DockStyle.WALL_STRIP, store.forVariant(LayoutVariant.MINIMAL).dockStyle());
        assertEquals(DockStyle.WALL_STRIP, store.forVariant(LayoutVariant.HOME).dockStyle());
        store.setMinimal(true);
        assertEquals("the store follows minimal mode", DockStyle.WALL_STRIP, store.dockStyle());
    }

    /** The Search field is a toggle of its own beside the design, with any design (#96). */
    @Test
    public void theSearchFieldIsAToggleIndependentOfTheDesign() {
        PlaceLayoutStore store = store();
        assertFalse(store.searchField());

        store.setSearchField(true);
        assertTrue(store.searchField());
        assertTrue(prefs.getBoolean("layout.home.search_field", false));
        for (DockStyle style : DockStyle.CHOICES) {
            store.setDockStyle(style);
            assertEquals(style, store.dockStyle());
            assertTrue("a design picked keeps the field: " + style, store.searchField());
        }
        store.setSearchField(false);
        assertFalse(store.searchField());
        assertEquals("the toggle leaves the design",
            DockStyle.CHOICES.get(DockStyle.CHOICES.size() - 1), store.dockStyle());

        store.setSearchField(true);
        assertTrue("every layout reads the one toggle",
            store.forVariant(LayoutVariant.HOME).searchField());
        assertTrue(store.forVariant(LayoutVariant.MINIMAL).searchField());
    }

    /** The Drawer tile is a toggle of its own beside the design, with any design (#97). */
    @Test
    public void theDrawerTileIsAToggleIndependentOfTheDesign() {
        PlaceLayoutStore store = store();
        assertFalse(store.drawerTile());

        store.setDrawerTile(true);
        assertTrue(prefs.getBoolean("layout.drawer_tile", false));
        assertTrue(store.drawerTile());
        assertTrue("read back by a fresh store", store().drawerTile());
        for (DockStyle style : DockStyle.CHOICES) {
            store.setDockStyle(style);
            assertEquals(style, store.dockStyle());
            assertTrue("a design picked keeps the tile: " + style, store.drawerTile());
        }
        assertFalse("the field is not the tile's", store.searchField());
        store.setSearchField(true);
        assertTrue("the field leaves the tile", store.drawerTile());
        store.setDrawerTile(false);
        assertFalse(store.drawerTile());
        assertTrue("the tile leaves the field", store.searchField());
        assertEquals("the toggle leaves the design",
            DockStyle.CHOICES.get(DockStyle.CHOICES.size() - 1), store.dockStyle());

        store.setDrawerTile(true);
        assertTrue("every layout reads the one toggle",
            store.forVariant(LayoutVariant.HOME).drawerTile());
        assertTrue(store.forVariant(LayoutVariant.MINIMAL).drawerTile());
    }

    /** Picking a design writes nothing for the tile: no stray toggle is materialised. */
    @Test
    public void aDesignPickedWritesNoDrawerTile() {
        PlaceLayoutStore store = store();
        store.setDockStyle(DockStyle.LENS_BEADS);
        assertFalse(prefs.contains("layout.drawer_tile"));
        assertFalse(store.drawerTile());
    }

    /** Taskbar users land on the Tray with the Drawer tile on, where they had dragged it (#97). */
    @Test
    public void anUpgradeOnTaskbarLandsOnTheTrayWithTheDrawerTileWhereItStood() {
        // Home's own design is only read with its layout on.
        prefs.edit().putInt("place.migrated", 11).putBoolean("place.home_layout", true)
            .putString("layout.dock_design", "taskbar")
            .putBoolean("layout.drawer_tile", true)
            .putString("layout.drawer_tile_position", "end")
            .putString("layout.minimal.dock_design", "taskbar")
            .putString("layout.minimal.drawer_tile_position", "middle")
            .putString("layout.home.dock_design", "lens_beads")
            .putString("layout.home.drawer_tile_position", "end")
            .commit();
        PlaceLayoutStore store = store();

        assertEquals(MIGRATED, prefs.getInt("place.migrated", 0));
        PlaceLayoutStore normal = store.forVariant(LayoutVariant.NORMAL);
        // Home's dock is every page's (ADR 0023 §1): the Taskbar the Terminal wore is gone.
        assertEquals(DockStyle.LENS_BEADS, normal.dockStyle());
        assertFalse(normal.drawerTile());
        assertEquals(DrawerTilePolicy.Position.END, normal.drawerTilePosition());
        assertFalse("the field is not the tile's", normal.searchField());

        PlaceLayoutStore minimal = store.forVariant(LayoutVariant.MINIMAL);
        assertEquals(DockStyle.LENS_BEADS, minimal.dockStyle());
        assertEquals(DrawerTilePolicy.Position.END, minimal.drawerTilePosition());

        PlaceLayoutStore home = store.forVariant(LayoutVariant.HOME);
        assertEquals("another design is left as it was", DockStyle.LENS_BEADS,
            home.dockStyle());
        assertFalse(home.drawerTile());
        assertEquals("its stored place is kept for when it is turned on",
            DrawerTilePolicy.Position.END, home.drawerTilePosition());
    }

    @Test
    public void anUpgradeOnAnotherDesignKeepsItWithoutTheTile() {
        prefs.edit().putInt("place.migrated", 11)
            .putString("layout.dock_design", "lens_beads")
            .putBoolean("layout.drawer_tile", false)
            .commit();
        PlaceLayoutStore store = store();
        assertEquals(DockStyle.LENS_BEADS, store.dockStyle());
        assertFalse(store.drawerTile());
        assertFalse(store.forVariant(LayoutVariant.MINIMAL).drawerTile());
    }

    /** Prompt line users land on the Tray with the Search field on (#96). */
    @Test
    public void anUpgradeOnPromptLineLandsOnTheTrayWithTheSearchField() {
        // Home's own design is only read with its layout on.
        prefs.edit().putInt("place.migrated", 10).putBoolean("place.home_layout", true)
            .putString("layout.dock_design", "prompt_line")
            .putBoolean("layout.search_field", true)
            .putString("layout.minimal.dock_design", "prompt_line")
            .putString("layout.home.dock_design", "lens_beads")
            .commit();
        PlaceLayoutStore store = store();

        assertEquals(MIGRATED, prefs.getInt("place.migrated", 0));
        // Home's dock is every page's (ADR 0023 §1): the Prompt line the Terminal wore is gone.
        for (LayoutVariant variant : new LayoutVariant[]{LayoutVariant.NORMAL,
            LayoutVariant.MINIMAL, LayoutVariant.HOME}) {
            assertEquals(variant.toString(), DockStyle.LENS_BEADS,
                store.forVariant(variant).dockStyle());
            assertFalse(variant.toString(), store.forVariant(variant).searchField());
        }
    }

    @Test
    public void anUpgradeOnAnotherDesignKeepsItWithoutTheField() {
        prefs.edit().putInt("place.migrated", 10)
            .putString("layout.dock_design", "wall_strip")
            .putBoolean("layout.search_field", false)
            .commit();
        PlaceLayoutStore store = store();
        assertEquals(DockStyle.WALL_STRIP, store.dockStyle());
        assertFalse(store.searchField());
        assertFalse(prefs.getBoolean("layout.minimal.search_field", false));
    }

    @Test
    public void theDrawerTilesPositionIsEachLayoutsOwn() {
        PlaceLayoutStore store = store();
        assertEquals(DrawerTilePolicy.Position.START, store.drawerTilePosition());
        store.setDrawerTilePosition(DrawerTilePolicy.Position.END);
        assertEquals("end", prefs.getString("layout.home.drawer_tile_position", null));
        assertEquals(DrawerTilePolicy.Position.END, store().drawerTilePosition());
        assertEquals("one place for every layout (ADR 0023 §1)", DrawerTilePolicy.Position.END,
            store.forVariant(LayoutVariant.HOME).drawerTilePosition());
        prefs.edit().putString("layout.home.drawer_tile_position", "sideways").commit();
        assertEquals(DrawerTilePolicy.Position.START, store.drawerTilePosition());
    }

    @Test
    public void theDrawerTilesColumnIsEachLayoutsOwn() {
        PlaceLayoutStore store = store();
        PlaceLayoutStore home = store.forVariant(LayoutVariant.HOME);
        assertEquals("never dragged: the start", DrawerTilePolicy.DEFAULT_PLACE,
            store.drawerTilePlace());
        prefs.edit().putString("layout.home.drawer_tile_position", "end").commit();
        assertEquals("an anchor stored before columns reads as it",
            DrawerTilePolicy.Place.of(DrawerTilePolicy.Position.END), store.drawerTilePlace());

        home.setDrawerTileColumn(4);
        assertEquals(DrawerTilePolicy.Place.at(4), home.drawerTilePlace());
        assertEquals(DrawerTilePolicy.Place.at(4),
            store().forVariant(LayoutVariant.HOME).drawerTilePlace());
        assertEquals("the Terminal reads Home's", DrawerTilePolicy.Place.at(4),
            store.drawerTilePlace());

        store.setDrawerTileColumn(2);
        assertEquals("2", prefs.getString("layout.home.drawer_tile_position", null));
        assertEquals(DrawerTilePolicy.Place.at(2), store().drawerTilePlace());
        assertEquals(DrawerTilePolicy.Place.at(2), home.drawerTilePlace());
    }

    @Test
    public void twoArrangementsDifferInTheDockRowsTheyBothWear() {
        PlaceLayoutStore store = store();
        PlaceLayoutStore home = store.forVariant(LayoutVariant.HOME);
        assertFalse("seeded from the normal one", store.arrangementsDiffer(
            LayoutVariant.HOME, LayoutVariant.NORMAL));

        // The extra keys are not Home's to wear, so they never count.
        store.setExtraKeys(PORTRAIT, RowPlacement.HIDDEN);
        assertFalse(store.arrangementsDiffer(LayoutVariant.HOME, LayoutVariant.NORMAL));
        // The status bar is (#90), so where it stands counts.
        // Where the bar stands is every page's (ADR 0023 §1), so moving it is no difference.
        Slot bar = store.slot(PORTRAIT, Element.STATUS);
        store.setSlot(PORTRAIT, Element.STATUS, Slot.on(Edge.BOTTOM, Element.STATUS));
        assertFalse("the bar moved on every layout",
            store.arrangementsDiffer(LayoutVariant.HOME, LayoutVariant.NORMAL));
        store.setSlot(PORTRAIT, Element.STATUS, bar);
        // The design is not an arrangement.
        home.setDockStyle(DockStyle.LENS_BEADS);
        assertFalse(store.arrangementsDiffer(LayoutVariant.HOME, LayoutVariant.NORMAL));

        Slot apps = home.slot(LANDSCAPE, Element.APPS);
        home.setSlot(LANDSCAPE, Element.APPS, apps.withHidden(true));
        assertTrue("a dock row put away, in one orientation",
            store.arrangementsDiffer(LayoutVariant.HOME, LayoutVariant.NORMAL));
        assertTrue("either way round",
            store.arrangementsDiffer(LayoutVariant.NORMAL, LayoutVariant.HOME));
        home.setSlot(LANDSCAPE, Element.APPS, apps);
        assertFalse(store.arrangementsDiffer(LayoutVariant.HOME, LayoutVariant.NORMAL));

        home.setDockHeightScale(PORTRAIT, store.dockHeightScale(PORTRAIT) + 0.2f);
        assertFalse("the dock's height is linked (#84)",
            store.arrangementsDiffer(LayoutVariant.HOME, LayoutVariant.NORMAL));

        home.setSlotOrder(PORTRAIT, Element.AZ, home.slotOrder(PORTRAIT, Element.AZ) + 2);
        assertTrue("the rows' order",
            store.arrangementsDiffer(LayoutVariant.HOME, LayoutVariant.NORMAL));
        home.setSlotOrder(PORTRAIT, Element.AZ, store.slotOrder(PORTRAIT, Element.AZ));
        assertFalse(store.arrangementsDiffer(LayoutVariant.HOME, LayoutVariant.NORMAL));

        home.setSlotUnderKeyboard(PORTRAIT, Element.APPS, true);
        assertTrue("a row under the keyboard",
            store.arrangementsDiffer(LayoutVariant.HOME, LayoutVariant.NORMAL));
    }

    @Test
    public void aHomePagesLayoutResolvesAsThatLayout() {
        PlaceLayoutStore store = store();
        store.forVariant(HOME_PAGE).setSlot(PORTRAIT, Element.APPS,
            Slot.on(Edge.TOP, Element.APPS));
        assertEquals(store.resolve(PORTRAIT, HOME_PAGE),
            store.resolve(PORTRAIT, PageKind.HOME));
    }

    // ------------------------------------------------------------------ migration to one layout

    /** An install on version 8 whose Home layout was seeded from the normal one and left alone. */
    private SharedPreferences.Editor version8WithHomeAsTheTerminal() {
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

    @Test
    public void anUpgradeOnPromptLineOrTaskbarStoresItsToggle() {
        version8WithHomeAsTheTerminal().putString("layout.home.dock_style", "prompt_line")
            .commit();
        PlaceLayoutStore store = store();
        assertTrue(store.searchField());
        assertTrue(prefs.getBoolean("layout.minimal.search_field", false));
        assertEquals("the Prompt line is the Tray with the field", DockStyle.GLASS_TRAY,
            store.dockStyle());
        assertEquals(DockStyle.GLASS_TRAY, store.forVariant(LayoutVariant.HOME).dockStyle());
        assertFalse(store.drawerTile());

        prefs.edit().clear().commit();
        version8WithHomeAsTheTerminal().putString("layout.home.dock_style", "taskbar")
            .putString("layout.home.taskbar_home_tile", "middle").commit();
        store = store();
        assertTrue(store.drawerTile());
        assertTrue(prefs.getBoolean("layout.minimal.drawer_tile", false));
        assertEquals("the Taskbar is the Tray with the tile", DockStyle.GLASS_TRAY,
            store.dockStyle());
        assertEquals(DockStyle.GLASS_TRAY, store.forVariant(LayoutVariant.HOME).dockStyle());
        assertEquals(DrawerTilePolicy.Position.MIDDLE, store.drawerTilePosition());
        assertFalse(store.searchField());
    }

    @Test
    public void anUpgradeWhoseHomeDockRowsDifferKeepsThemAsAHomeLayout() {
        version8WithHomeAsTheTerminal()
            .putString("layout.home.portrait.apps_row", "hidden")
            .putString("layout.home.dock_style", "lens_beads")
            .commit();
        PlaceLayoutStore store = store();
        // The apps row put away is the Home kind's visibility since version 15, and the design
        // is the shared layout's too, so version 16 leaves Home on the shared layout: nothing
        // moves.
        assertHomeWearsTheSharedLayout(store);
        assertEquals("hidden", prefs.getString("layout.home.portrait.apps_row", null));
        assertTrue(store.resolve(PORTRAIT, PageKind.HOME).slot(Element.APPS).hidden);
        assertFalse(store.resolve(PORTRAIT, PageKind.TERMINAL).slot(Element.APPS).hidden);
        assertEquals("Home keeps its design", DockStyle.LENS_BEADS,
            store.resolve(PORTRAIT, PageKind.HOME).dockStyle);
    }

    /** The bar Home never wore is no difference, and a kept Home layout wears the window's (#90). */
    @Test
    public void aKeptHomeLayoutTakesTheTerminalsBarOnTheUpgrade() {
        version8WithHomeAsTheTerminal()
            .putString("layout.home.portrait.apps_row", "hidden")
            .putString("layout.landscape.status_bar", "bottom")
            .commit();
        PlaceLayoutStore store = store();
        // One bar for every page (ADR 0023 §1): Home's, which took the window's at version 10.
        assertEquals(Edge.TOP, store.statusBarEdge(PlaceOrientation.PORTRAIT));
        assertEquals(Edge.BOTTOM, store.statusBarEdge(PlaceOrientation.LANDSCAPE));
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            assertEquals(orientation.name(),
                store.resolve(orientation, PageKind.TERMINAL).slot(Element.STATUS),
                store.resolve(orientation, PageKind.HOME).slot(Element.STATUS));
        }
    }

    /** A store already on version 9 with a seeded Home layout: its bar put away becomes the window's. */
    @Test
    public void aVersion9HomeLayoutTakesTheTerminalsBar() {
        SharedPreferences.Editor editor = prefs.edit().putInt("place.migrated", 9)
            .putBoolean("place.home_layout", true);
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            String o = orientation.storageValue();
            editor.putString("layout." + o + ".status_bar", "top")
                .putString("layout.home." + o + ".status_bar", "hidden")
                .putString("layout.home." + o + ".apps_row", "top");
        }
        editor.commit();
        PlaceLayoutStore store = store();
        assertEquals(MIGRATED, prefs.getInt("place.migrated", 0));
        assertHomeKeepsItsOwnLayout(store);
        PlaceLayout home = store.resolve(PORTRAIT, PageKind.HOME);
        assertFalse(home.slot(Element.STATUS).hidden);
        assertEquals(Edge.TOP, home.slot(Element.STATUS).edge);
        assertEquals("the rest of Home's layout is kept", Edge.TOP,
            home.slot(Element.APPS).edge);
    }

    /** The dock's height is linked (#84): Home's own is no difference, and it goes. */
    @Test
    public void anUpgradeWhoseHomeDockHeightDiffersWearsTheSharedOne() {
        version8WithHomeAsTheTerminal().putFloat("layout.home.landscape.dock_height", 0.8f)
            .commit();
        PlaceLayoutStore store = store();
        // One size for every kind (ADR 0020 §3): Home wears the shared height.
        assertEquals(1.1f, store.forVariant(LayoutVariant.HOME).dockHeightScale(LANDSCAPE),
            0.001f);
        assertEquals(1.1f, store.forVariant(LayoutVariant.NORMAL).dockHeightScale(LANDSCAPE),
            0.001f);
    }

    @Test
    public void anUpgradeWhoseHomeRowOrderDiffersKeepsIt() {
        version8WithHomeAsTheTerminal().putInt("layout.home.portrait.az_bar_order", 3).commit();
        PlaceLayoutStore store = store();
        assertHomeKeepsItsOwnLayout(store);
        assertTrue("Home's own order, not a copy",
            store.arrangementsDiffer(LayoutVariant.HOME, LayoutVariant.NORMAL));
    }

    @Test
    public void anUpgradeWhoseHomeRowStandsUnderTheKeyboardKeepsIt() {
        version8WithHomeAsTheTerminal()
            .putBoolean("layout.home.portrait.apps_row_under_keyboard", true).commit();
        PlaceLayoutStore store = store();
        assertHomeKeepsItsOwnLayout(store);
        assertTrue("Home's own row, not a copy",
            store.arrangementsDiffer(LayoutVariant.HOME, LayoutVariant.NORMAL));
    }

    /** The keyboard's height and chin are linked (#84): no difference even while always on. */
    @Test
    public void anUpgradeWhoseHomeKeyboardHeightOrChinDiffersAndIsAlwaysOnIgnoresIt() {
        version8WithHomeAsTheTerminal()
            .putBoolean("layout.home.keyboard_shown", true)
            .putFloat("layout.home.portrait.keyboard_height", 1.3f)
            .commit();
        assertHomeWearsTheSharedLayout(store());

        prefs.edit().clear().commit();
        version8WithHomeAsTheTerminal()
            .putBoolean("layout.home.keyboard_shown", true)
            .putInt("layout.home.portrait.keyboard_chin", 40)
            .commit();
        assertHomeWearsTheSharedLayout(store());
    }

    @Test
    public void anUpgradeWhoseHomeKeyboardFormDiffersCounts() {
        version8WithHomeAsTheTerminal()
            .putBoolean("layout.home.keyboard_shown", true)
            .putString("layout.home.landscape.keyboard_form", "floating")
            .commit();
        PlaceLayoutStore store = store();
        assertHomeKeepsItsOwnLayout(store);
        assertEquals("Home's own form, not a copy", PlaceLayout.KeyboardForm.FLOATING,
            store.forVariant(HOME_PAGE).keyboardForm(LANDSCAPE));
    }

    /**
     * Under Terl every layout wears Home's form, but the move to one layout compares what each
     * stores: Home Floating against the Terminal's Docked still keeps Home's own.
     */
    @Test
    public void anUpgradeUnderTerlWhoseHomeKeyboardFormDiffersStillCounts() {
        version8WithHomeAsTheTerminal()
            .putBoolean(TERMUX_APP.KEY_TERL_DESKTOP, true)
            .putBoolean("layout.home.keyboard_shown", true)
            .putString("layout.home.landscape.keyboard_form", "floating")
            .putString("layout.landscape.keyboard_form", "docked")
            .commit();
        PlaceLayoutStore store = store();
        assertHomeKeepsItsOwnLayout(store);
        assertEquals(PlaceLayout.KeyboardForm.FLOATING,
            store.forVariant(HOME_PAGE).keyboardForm(LANDSCAPE));
        assertEquals(PlaceLayout.KeyboardForm.FLOATING,
            store.resolve(LANDSCAPE, PageKind.TERMINAL).keyboardForm);
    }

    @Test
    public void anUpgradeWhoseHomeKeyboardDiffersButIsNotAlwaysOnIgnoresIt() {
        version8WithHomeAsTheTerminal()
            .putFloat("layout.home.portrait.keyboard_height", 1.3f)
            .putString("layout.home.landscape.keyboard_form", "floating")
            .commit();
        assertHomeWearsTheSharedLayout(store());
    }

    /** Style, Corners and Margin are linked (#84): Home's own is no difference, and it goes. */
    @Test
    public void anUpgradeWhoseHomeShapeDiffersWearsTheTerminalsShape() {
        version8WithHomeAsTheTerminal()
            .putInt(TERMUX_APP.KEY_HOME_SURFACE_SIDE_GAP, 30)
            .commit();
        PlaceLayoutStore store = store();
        assertHomeWearsTheSharedLayout(store);
        assertEquals(launcher.getLayoutMarginDp(false), store.shape().marginDp);
        assertFalse(prefs.contains(TERMUX_APP.KEY_HOME_SURFACE_SIDE_GAP));
    }

    @Test
    public void anUpgradeWhoseHomeShapeWasSetToTheTerminalsDropsIt() {
        version8WithHomeAsTheTerminal()
            .putInt(TERMUX_APP.KEY_HOME_SURFACE_SIDE_GAP, launcher.getLayoutMarginDp(false))
            .commit();
        PlaceLayoutStore store = store();
        assertHomeWearsTheSharedLayout(store);
        assertFalse(prefs.contains(TERMUX_APP.KEY_HOME_SURFACE_SIDE_GAP));
    }

    @Test
    public void anUpgradeThatNeverSeededAHomeLayoutWearsTheSharedOne() {
        prefs.edit().putInt("place.migrated", 8).putString("layout.portrait.apps_row", "left")
            .commit();
        PlaceLayoutStore store = store();
        assertHomeWearsTheSharedLayout(store);
        assertEquals(Edge.LEFT,
            store.resolve(PORTRAIT, PageKind.HOME).slot(Element.APPS).edge);
    }

    /** A fresh install: every page on the shared layout until one opts in (ADR 0015 §3). */
    @Test
    public void aFreshInstallStartsOnTheSharedLayout() {
        PlaceLayoutStore store = store();
        assertHomeWearsTheSharedLayout(store);
        assertFalse(prefs.getBoolean("place.home_layout", true));
        assertEquals(LayoutVariant.NORMAL, store.variantFor(PageKind.TERMINAL));
    }

    /** Home wears the shared layout: no page layout, the old switch off (version 16). */
    private static void assertHomeWearsTheSharedLayout(PlaceLayoutStore store) {
        assertFalse("the Home layout switch is off", store.hasHomeLayout());
        assertEquals(LayoutVariant.HOME, store.variantFor(PageKind.HOME));
    }

    /** A Home layout that differed lives on as the Home page's own (version 16). */
    private static void assertHomeKeepsItsOwnLayout(PlaceLayoutStore store) {
        assertFalse("the Home layout switch is off", store.hasHomeLayout());
        assertSame(HOME_PAGE, store.variantFor(PageKind.HOME));
    }

    @Test
    public void theMoveToOneLayoutRunsOnce() {
        version8WithHomeAsTheTerminal().commit();
        store();
        // The user sets Home apart afterwards; a later start does not fold it back.
        PlaceLayoutStore again = store();
        again.setHomeLayout(true);
        again.forVariant(LayoutVariant.HOME).setAzRowShown(PORTRAIT, false);
        assertTrue(store().hasHomeLayout());
        assertFalse(store().forVariant(LayoutVariant.HOME).azRowShown(PORTRAIT));
    }

    /** Reads and writes of layout keys go where the store keeps them now: the documents (ADR 0020). */
    private PlaceLayoutStore routed(PlaceLayoutStore store) {
        android.content.SharedPreferences view = store.layoutPreferences();
        if (view != null) prefs = view;
        return store;
    }

    /** Each Home page keeps its own keyboard; a page never written answers with Home's memory. */
    @Test
    public void eachHomePageRemembersItsOwnKeyboard() {
        PlaceLayoutStore store = store();
        assertFalse(store.wasHomePageKeyboardOpen(3));
        store.setKeyboardOpen(PageKind.HOME, true);
        assertTrue("Home's shared memory until the page writes its own",
            store.wasHomePageKeyboardOpen(3));
        store.setHomePageKeyboardOpen(3, false);
        store.setHomePageKeyboardOpen(7, true);
        assertFalse(store.wasHomePageKeyboardOpen(3));
        assertTrue(store.wasHomePageKeyboardOpen(7));
        store.setKeyboardOpen(PageKind.HOME, false);
        assertTrue("the page's own", store.wasHomePageKeyboardOpen(7));
        assertFalse("the terminal keeps its own", store.wasKeyboardOpen(PageKind.TERMINAL));
    }

    /** The Terl control bar hides v1's bars where they are drawn; the extra keys by Terl's switch (#424). */
    @Test
    public void theControlBarHidesV1sBarsAndTheExtraKeysByDefault() {
        PlaceLayoutStore store = new PlaceLayoutStore(launcher);
        store.setExtraKeys(PlaceOrientation.PORTRAIT, RowPlacement.BOTTOM);
        store.setAppsRow(PlaceOrientation.PORTRAIT, RowPlacement.BOTTOM);
        for (PageKind page : new PageKind[] {PageKind.HOME, PageKind.TERMINAL}) {
            ResolvedArrangement drawn = ResolvedArrangement.resolve(store, PlaceOrientation.PORTRAIT,
                com.termux.app.wall.PageRef.of(page, -1)).underControlBar(false);
            for (Element element : Element.values()) {
                // Home's A–Z stands as the Home card set it (see the test below).
                if (page == PageKind.HOME && element == Element.AZ) continue;
                assertTrue(page + " " + element, drawn.layout().slot(element).hidden);
            }
        }
        PlaceLayout keys = ResolvedArrangement.underControlBar(
            store.resolve(PlaceOrientation.PORTRAIT, LayoutVariant.NORMAL), true);
        assertFalse(keys.slot(Element.EXTRA_KEYS).hidden);
        assertTrue(keys.slot(Element.APPS).hidden);
        assertTrue(keys.slot(Element.STATUS).hidden);
        assertTrue(keys.slot(Element.AZ).hidden);
    }

    /**
     * A v1 layout editor reads the store and writes every slot back: with the bar drawn, the store
     * still answers v1's layout, so a write-back cannot store the hidden bars (#424).
     */
    @Test
    public void aWriteBackWhileTheBarIsDrawnStoresNoHiddenBars() {
        PlaceLayoutStore store = new PlaceLayoutStore(launcher);
        store.setAppsRow(PlaceOrientation.PORTRAIT, RowPlacement.BOTTOM);
        store.setExtraKeys(PlaceOrientation.PORTRAIT, RowPlacement.BOTTOM);
        PlaceLayout before = store.resolve(PlaceOrientation.PORTRAIT);
        ResolvedArrangement.resolve(store, PlaceOrientation.PORTRAIT,
            com.termux.app.wall.PageRef.of(PageKind.TERMINAL, -1)).underControlBar(false);

        PlaceLayout read = store.resolve(PlaceOrientation.PORTRAIT);
        for (Element element : Element.values()) store.setSlot(PlaceOrientation.PORTRAIT, element, read.slot(element));

        PlaceLayout after = store.resolve(PlaceOrientation.PORTRAIT);
        assertFalse(after.slot(Element.APPS).hidden);
        assertFalse(after.slot(Element.EXTRA_KEYS).hidden);
        for (Element element : Element.values()) {
            assertEquals(element.toString(), before.slot(element).hidden, after.slot(element).hidden);
        }
    }

    /** Home's A–Z stands under the control bar as the Home card set it; no other page shows it. */
    @Test
    public void underTheControlBarHomeKeepsItsAzAndNoOtherPageDoes() {
        PlaceLayoutStore store = new PlaceLayoutStore(launcher);
        PlaceLayoutStore home = store.forVariant(LayoutVariant.HOME);
        for (PlaceLayout.Edge edge : new PlaceLayout.Edge[] {PlaceLayout.Edge.LEFT,
            PlaceLayout.Edge.RIGHT, PlaceLayout.Edge.BOTTOM}) {
            home.setAzBarEdge(PlaceOrientation.PORTRAIT, edge);
            home.setAzRowShown(PlaceOrientation.PORTRAIT, true);
            PlaceLayout drawn = ResolvedArrangement.resolve(store, PlaceOrientation.PORTRAIT,
                com.termux.app.wall.PageRef.of(PageKind.HOME, -1)).underControlBar(false).layout();
            assertFalse(edge.toString(), drawn.slot(Element.AZ).hidden);
            assertEquals(edge, drawn.slot(Element.AZ).edge);
            assertTrue(drawn.slot(Element.APPS).hidden);
            assertTrue(drawn.slot(Element.STATUS).hidden);
            assertTrue(drawn.slot(Element.EXTRA_KEYS).hidden);
            PlaceLayout terminal = ResolvedArrangement.resolve(store, PlaceOrientation.PORTRAIT,
                com.termux.app.wall.PageRef.of(PageKind.TERMINAL, -1)).underControlBar(false).layout();
            assertTrue(terminal.slot(Element.AZ).hidden);
        }
        home.setAzRowShown(PlaceOrientation.PORTRAIT, false);
        assertTrue(ResolvedArrangement.resolve(store, PlaceOrientation.PORTRAIT,
            com.termux.app.wall.PageRef.of(PageKind.HOME, -1)).underControlBar(false)
            .layout().slot(Element.AZ).hidden);
    }

    /**
     * Under Terl Home's A–Z is Terl's own (home.az_edge, terl-integration-1): off by default
     * whatever v1's layout stores, and along the edge Terl names when it names one.
     */
    @Test
    public void underTerlHomesAzIsTerlsOwnAndOffByDefault() {
        PlaceLayoutStore store = new PlaceLayoutStore(launcher);
        PlaceLayoutStore home = store.forVariant(LayoutVariant.HOME);
        home.setAzBarEdge(PlaceOrientation.PORTRAIT, PlaceLayout.Edge.BOTTOM);
        home.setAzRowShown(PlaceOrientation.PORTRAIT, true);
        com.termux.app.wall.PageRef homePage = com.termux.app.wall.PageRef.of(PageKind.HOME, -1);

        PlaceLayout off = ResolvedArrangement.resolve(store, PlaceOrientation.PORTRAIT, homePage)
            .underControlBar(false, TerlHomeAz.edgeOf(TerlHomeAz.OFF)).layout();
        assertTrue("v1's stored letters are not Terl's", off.slot(Element.AZ).hidden);

        home.setAzRowShown(PlaceOrientation.PORTRAIT, false);
        PlaceLayout right = ResolvedArrangement.resolve(store, PlaceOrientation.PORTRAIT, homePage)
            .underControlBar(false, TerlHomeAz.edgeOf(TerlHomeAz.RIGHT)).layout();
        assertFalse(right.slot(Element.AZ).hidden);
        assertEquals(PlaceLayout.Edge.RIGHT, right.slot(Element.AZ).edge);
        assertTrue(right.slot(Element.APPS).hidden);

        PlaceLayout terminal = ResolvedArrangement.resolve(store, PlaceOrientation.PORTRAIT,
            com.termux.app.wall.PageRef.of(PageKind.TERMINAL, -1))
            .underControlBar(false, PlaceLayout.Edge.RIGHT).layout();
        assertTrue("no other page shows it", terminal.slot(Element.AZ).hidden);
    }

    @Test
    public void terlsHomeAzValuesReadAsTheirEdgesAndAnythingElseIsOff() {
        assertNull(TerlHomeAz.edgeOf(null));
        assertNull(TerlHomeAz.edgeOf("off"));
        assertNull(TerlHomeAz.edgeOf("top"));
        assertEquals(PlaceLayout.Edge.LEFT, TerlHomeAz.edgeOf("left"));
        assertEquals(PlaceLayout.Edge.BOTTOM, TerlHomeAz.edgeOf("bottom"));
        assertEquals("off", TerlHomeAz.valueOf("top"));
        assertEquals("right", TerlHomeAz.valueOf("right"));
    }
}
