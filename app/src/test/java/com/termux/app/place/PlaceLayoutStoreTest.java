package com.termux.app.place;

import static com.termux.app.place.PlaceOrientation.LANDSCAPE;
import static com.termux.app.place.PlaceOrientation.PORTRAIT;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import com.termux.app.page.PageKind;
import com.termux.app.place.PlaceLayout.Edge;
import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.app.place.PlaceLayout.KeyboardMode;
import com.termux.app.place.layout.LayoutKind;
import com.termux.app.place.layout.LayoutStore;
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

/**
 * What the layout store answers before anything is written, that a write is what the next start
 * reads back, and that one orientation or page never answers for another. What an older install
 * becomes has its own test, {@link PlaceLayoutUpgradeTest}.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PlaceLayoutStoreTest {

    private Application app;
    private TermuxAppSharedPreferences launcher;

    @Before
    public void setUp() {
        app = RuntimeEnvironment.getApplication();
        SharedPreferences prefs =
            app.getSharedPreferences("place-layout-store-test", Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        LayoutStore.prefs(app).edit().clear().commit();
        LayoutStore.shared(app).load();
        launcher = new TermuxAppSharedPreferences(app, prefs, null);
    }

    /** A start of the launcher: a store over what is on disk. */
    private PlaceLayoutStore store() {
        return new PlaceLayoutStore(launcher);
    }

    // ------------------------------------------------------------------ how a page is laid out

    @Test
    public void onlyHomeStandsItsLetters() {
        PlaceLayoutStore store = store();
        launcher.setLayoutStyle(LayoutStyle.FLOATING);
        PlaceLayout home = store.layout(LANDSCAPE, true, Edge.RIGHT, false);
        assertEquals(Edge.RIGHT, home.azEdge);
        assertTrue(home.azColumnShown());
        assertTrue(home.floating);
        assertFalse(store.layout(LANDSCAPE, true, null, false).azColumnShown());
        assertFalse("a Workspace has no letters of its own",
            store.layout(LANDSCAPE, false, Edge.RIGHT, false).azColumnShown());
    }

    /** Home's always-on keyboard is Home's; the palette's Keyboard on/off is every other page's. */
    @Test
    public void homesAlwaysOnAndTheKeyboardSwitchAreTwoThings() {
        PlaceLayoutStore store = store();
        assertFalse(store.layout(PORTRAIT, true, null, false).keyboardShown);
        assertTrue(store.layout(PORTRAIT, false, null, false).keyboardShown);

        store.setHomeKeyboardAlwaysOn(true);
        store.setHomeKeyboardRows(2);
        assertTrue(store().layout(PORTRAIT, true, null, false).keyboardShown);
        assertTrue("one value for both orientations",
            store().layout(LANDSCAPE, true, null, false).keyboardShown);
        assertEquals(2, store().homeKeyboardRows());
        assertFalse("the keyboard switch is not touched", launcher.isKeyboardTurnedOff());

        store.setKeyboardShown(false);
        assertTrue(launcher.isKeyboardTurnedOff());
        assertFalse(store.layout(PORTRAIT, false, null, false).keyboardShown);
        assertTrue(store.layout(PORTRAIT, true, null, false).keyboardShown);
    }

    // ------------------------------------------------------------------ writes from elsewhere

    /**
     * A value written by {@code launcherctl layout set}, or by another store as the settings screens
     * hold, is what a running store answers next, and its revision says so.
     */
    @Test
    public void aWriteFromOutsideMovesTheRevisionAndTheAnswer() {
        PlaceLayoutStore store = store();
        int before = store.revision();
        LayoutStore.shared(app).update(LayoutKind.HOME, layout ->
            layout.with(PORTRAIT, "keyboard_form", "floating"));
        assertNotEquals(before, store.revision());
        assertEquals(KeyboardForm.FLOATING, store.placeKeyboardForm(PORTRAIT));

        before = store.revision();
        store().setWidgetColumns(PORTRAIT, 6);
        assertNotEquals(before, store.revision());
        assertEquals(6, store.widgetColumns(PORTRAIT));
    }

    /** A write keeps what the document holds and nothing here reads, for a downgrade. */
    @Test
    public void aWriteKeepsTheFieldsNothingReads() {
        PlaceLayoutStore store = store();
        LayoutStore documents = LayoutStore.shared(app);
        documents.update(LayoutKind.TERMINAL, kind -> kind
            .with(PORTRAIT, "extra_keys", "bottom").with(PORTRAIT, "apps_row", "left"));
        store.setKeyboardMode(PORTRAIT, KeyboardMode.RESIZE);
        assertEquals("bottom", documents.current().kind(LayoutKind.TERMINAL)
            .orientation(PORTRAIT).get("extra_keys"));
        assertEquals("left", documents.current().kind(LayoutKind.TERMINAL)
            .orientation(PORTRAIT).get("apps_row"));
    }

    // ------------------------------------------------------------------ the keyboard over a display

    @Test
    public void theKeyboardFloatsOverADisplayUntilThatOrientationIsSetToResize() {
        PlaceLayoutStore store = store();
        for (PlaceOrientation orientation : PlaceOrientation.values())
            assertEquals(KeyboardMode.OVERLAY, store.keyboardMode(orientation));
        store.setKeyboardMode(LANDSCAPE, KeyboardMode.RESIZE);
        assertEquals(KeyboardMode.RESIZE, store().keyboardMode(LANDSCAPE));
        assertEquals(KeyboardMode.OVERLAY, store().keyboardMode(PORTRAIT));
    }

    // ------------------------------------------------------------------ keyboard memory

    @Test
    public void eachKindOfPageRemembersItsOwnKeyboard() {
        for (PageKind kind : PageKind.values()) {
            PlaceLayoutStore store = store();
            assertFalse(kind.toString(), store.wasKeyboardOpen(kind));
            store.setKeyboardOpen(kind, true);
            for (PageKind other : PageKind.values())
                assertEquals(kind + " set, " + other + " asked", other == kind,
                    store().wasKeyboardOpen(other));
            store.setKeyboardOpen(kind, false);
        }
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
        store.setKeyboardOpen(PageKind.HOME, false);
        assertTrue("the page's own", store.wasHomePageKeyboardOpen(7));
    }

    // ------------------------------------------------------------------ Home's widget grid

    @Test
    public void aGridNeverSetIsTheLaunchersOwnPreference() {
        launcher.setAppLauncherWidgetGridColumns(6);
        launcher.setAppLauncherWidgetGridRows(7);
        PlaceLayoutStore store = store();
        assertEquals(6, store.widgetColumns(PORTRAIT));
        assertEquals(7, store.widgetRows(LANDSCAPE));
    }

    @Test
    public void aGridBeyondWhatTheGridCanLayOutIsClamped() {
        PlaceLayoutStore store = store();
        store.setWidgetColumns(PORTRAIT, 99);
        store.setWidgetRows(PORTRAIT, 0);
        assertEquals(TERMUX_APP.MAX_APP_LAUNCHER_WIDGET_GRID_COLUMNS, store.widgetColumns(PORTRAIT));
        assertEquals(TERMUX_APP.MIN_APP_LAUNCHER_WIDGET_GRID_ROWS, store.widgetRows(PORTRAIT));
    }

    /** ADR 0020 §13: landscape keeps its own grid, and follows portrait's until it has one. */
    @Test
    public void landscapeFollowsPortraitsGridUntilItHoldsItsOwn() {
        PlaceLayoutStore store = store();
        store.setWidgetColumns(PORTRAIT, 5);
        store.setWidgetRows(PORTRAIT, 6);
        assertEquals(0, store.ownLandscapeWidgetColumns());
        assertEquals(0, store.ownLandscapeWidgetRows());
        assertEquals(5, store.widgetColumns(LANDSCAPE));
        assertEquals(6, store.widgetRows(LANDSCAPE));

        store.setWidgetColumns(LANDSCAPE, 8);
        assertEquals(8, store.ownLandscapeWidgetColumns());
        assertEquals(8, store.widgetColumns(LANDSCAPE));
        assertEquals("rows still follow portrait", 6, store.widgetRows(LANDSCAPE));
        assertEquals("portrait is not touched", 5, store.widgetColumns(PORTRAIT));
        store.setWidgetColumns(PORTRAIT, 4);
        assertEquals(8, store().widgetColumns(LANDSCAPE));

        store.clearLandscapeWidgetColumns();
        assertEquals(0, store.ownLandscapeWidgetColumns());
        assertEquals(4, store.widgetColumns(LANDSCAPE));
    }

    // ------------------------------------------------------------------ the three sizes

    @Test
    public void aSizeWrittenForOneOrientationLeavesTheOtherAlone() {
        PlaceLayoutStore store = store();
        store.setKeyboardHeightScale(PORTRAIT, 1.4f);
        store.setDockHeightScale(PORTRAIT, 1.2f);
        store.setKeyboardChinDp(PORTRAIT, 18);

        assertEquals(1.4f, store().keyboardHeightScale(PORTRAIT), 0.0001f);
        assertEquals(1.2f, store().dockHeightScale(PORTRAIT), 0.0001f);
        assertEquals(18, store().keyboardChinDp(PORTRAIT));
        assertEquals("landscape is untouched", TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_HEIGHT_SCALE,
            store.keyboardHeightScale(LANDSCAPE), 0.0001f);
        assertEquals(TERMUX_APP.DEFAULT_APP_LAUNCHER_BAR_HEIGHT,
            store.dockHeightScale(LANDSCAPE), 0.0001f);
        assertEquals(TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_BOTTOM_PADDING,
            store.keyboardChinDp(LANDSCAPE));
    }

    /** Set by hand from the command line, a size is clamped as it is read back too. */
    @Test
    public void aSizeIsClampedOnTheWayInAndOnTheWayOut() {
        PlaceLayoutStore store = store();
        store.setKeyboardHeightScale(PORTRAIT, 9f);
        store.setDockHeightScale(PORTRAIT, -3f);
        store.setKeyboardChinDp(PORTRAIT, 400);
        LayoutStore.shared(app).updateSizes(sizes -> sizes.with(LANDSCAPE, "keyboard_height", 0.01)
            .with(LANDSCAPE, "dock_height", 99.0).with(LANDSCAPE, "keyboard_chin", -5));

        assertEquals(TERMUX_APP.MAX_IN_APP_KEYBOARD_HEIGHT_SCALE,
            store.keyboardHeightScale(PORTRAIT), 0.0001f);
        assertEquals(TERMUX_APP.MIN_APP_LAUNCHER_BAR_HEIGHT,
            store.dockHeightScale(PORTRAIT), 0.0001f);
        assertEquals(TERMUX_APP.MAX_IN_APP_KEYBOARD_BOTTOM_PADDING, store.keyboardChinDp(PORTRAIT));
        assertEquals(TERMUX_APP.MIN_IN_APP_KEYBOARD_HEIGHT_SCALE,
            store.keyboardHeightScale(LANDSCAPE), 0.0001f);
        assertEquals(TERMUX_APP.MAX_APP_LAUNCHER_BAR_HEIGHT,
            store.dockHeightScale(LANDSCAPE), 0.0001f);
        assertEquals(TERMUX_APP.MIN_IN_APP_KEYBOARD_BOTTOM_PADDING, store.keyboardChinDp(LANDSCAPE));
    }

    // ------------------------------------------------------------------ where things were left

    @Test
    public void theFloatingKeyboardAndTheDictationPillAreEachLeftWhereTheyWereDraggedPerOrientation() {
        PlaceLayoutStore store = store();
        store.setVoicePillPosition(PORTRAIT, 0.25f, 0.8f);
        // The edges of the room are places too.
        store.setFloatingKeyboardPosition(LANDSCAPE, 0f, 1f);

        store = store();
        assertEquals(0.25f, store.voicePillX(PORTRAIT), 0f);
        assertEquals(0.8f, store.voicePillY(PORTRAIT), 0f);
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET, store.voicePillX(LANDSCAPE), 0f);
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET, store.floatingKeyboardX(PORTRAIT), 0f);
        assertEquals(0f, store.floatingKeyboardX(LANDSCAPE), 0f);
        assertEquals(1f, store.floatingKeyboardY(LANDSCAPE), 0f);
    }

    /** The pill's double tap: a fraction outside the room forgets the place, never clamps it. */
    @Test
    public void aPositionOutsideTheRoomIsForgotten() {
        PlaceLayoutStore store = store();
        store.setVoicePillPosition(PORTRAIT, 0.25f, 0.8f);
        store.setVoicePillPosition(PORTRAIT, -1f, -1f);
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET, store.voicePillX(PORTRAIT), 0f);
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET, store.voicePillY(PORTRAIT), 0f);

        store.setFloatingKeyboardPosition(PORTRAIT, 0.5f, 0.5f);
        store.setFloatingKeyboardPosition(PORTRAIT, -0.2f, 1.4f);
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET, store.floatingKeyboardX(PORTRAIT), 0f);
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET, store.floatingKeyboardY(PORTRAIT), 0f);
    }
}
