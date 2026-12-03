package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import com.termux.app.page.PageKind;
import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/**
 * The keyboard type: what every place resolves to before anything is written, that the cycle key's
 * arithmetic comes back round, and that a write is scoped to the one place and orientation the
 * user made it on.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PlaceLayoutKeyboardFormTest {

    private SharedPreferences prefs;
    private TermuxAppSharedPreferences launcher;

    @Before
    public void setUp() {
        Application app = RuntimeEnvironment.getApplication();
        prefs = app.getSharedPreferences("place-layout-keyboard-form-test", Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        launcher = new TermuxAppSharedPreferences(app, prefs, null);
    }

    private PlaceLayoutStore store() {
        return routed(new PlaceLayoutStore(launcher));
    }

    // ------------------------------------------------------------------ the value

    @Test
    public void everyPlaceStartsDockedInBothOrientations() {
        PlaceLayoutStore store = store();
        for (PageKind place : PageKind.values()) {
            for (PlaceOrientation orientation : PlaceOrientation.values()) {
                assertEquals(place + " " + orientation, KeyboardForm.DOCKED,
                    store.keyboardForm(orientation));
                assertEquals(place + " " + orientation, KeyboardForm.DOCKED,
                    store.resolve(orientation).keyboardForm);
            }
        }
    }

    @Test
    public void aWrittenTypeIsWhatThatOrientationReadsBack() {
        PlaceLayoutStore store = store();
        store.setKeyboardForm(PlaceOrientation.LANDSCAPE,
            KeyboardForm.FLOATING);

        assertEquals(KeyboardForm.FLOATING,
            store.resolve(PlaceOrientation.LANDSCAPE).keyboardForm);
        // The other orientation is untouched.
        assertEquals(KeyboardForm.DOCKED,
            store.keyboardForm(PlaceOrientation.PORTRAIT));
    }

    /** The key the value is under is a contract: a tool and the Layout page must find each other. */
    @Test
    public void theStoredKeyIsTheOneTheSpecNames() {
        store().setKeyboardForm(PlaceOrientation.PORTRAIT, KeyboardForm.SPLIT);
        assertEquals("split", prefs.getString("layout.portrait.keyboard_form", null));
    }

    /** A change to the type has to retire a held layout, or nothing re-runs its geometry. */
    @Test
    public void aTypeChangeMovesTheRevisionAndTheResolvedValue() {
        PlaceLayoutStore store = store();
        PlaceLayout before = store.resolve(PlaceOrientation.PORTRAIT);
        int revision = store.revision();

        store.setKeyboardForm(PlaceOrientation.PORTRAIT, KeyboardForm.SPLIT);

        assertNotEquals(revision, store.revision());
        assertNotEquals(before, store.resolve(PlaceOrientation.PORTRAIT));
    }

    /**
     * Under Terl the form is the one keyboard's, held by Home's page: the Keyboard card writes it
     * there from any page, and every layout (Home, a Workspace's Terminal, the AI page) reads it
     * back from there.
     */
    @Test
    public void underTerlEveryPageReadsTheFormTheCardWroteForHome() {
        prefs.edit().putBoolean(com.termux.shared.termux.settings.preferences
            .TermuxPreferenceConstants.TERMUX_APP.KEY_TERL_DESKTOP, true).commit();
        PlaceLayoutStore store = store();
        for (PageKind opened : new PageKind[] {PageKind.HOME, PageKind.TERMINAL, PageKind.ASSISTANT}) {
            // The card's own path: a plan entered on the page edit mode opened over.
            com.termux.app.layouteditor.LayoutEditorPlan plan =
                com.termux.app.layouteditor.LayoutEditorPlan.enter(store, opened,
                    PlaceOrientation.PORTRAIT);
            plan.setKeyboardForm(KeyboardForm.FLOATING);
            assertEquals(KeyboardForm.FLOATING, plan.keyboardForm());
            for (PageKind page : new PageKind[] {PageKind.HOME, PageKind.TERMINAL}) {
                assertEquals(opened + " -> " + page, KeyboardForm.FLOATING,
                    store.resolve(PlaceOrientation.PORTRAIT, page).keyboardForm);
            }
            com.termux.app.layouteditor.LayoutEditorPlan.enter(store, PageKind.HOME,
                PlaceOrientation.PORTRAIT).setKeyboardForm(KeyboardForm.DOCKED);
        }
    }

    @Test
    public void withTerlOffEachPageKeepsItsOwnForm() {
        PlaceLayoutStore store = store();
        com.termux.app.layouteditor.LayoutEditorPlan.enter(store, PageKind.TERMINAL,
            PlaceOrientation.PORTRAIT).setKeyboardForm(KeyboardForm.FLOATING);
        assertEquals(KeyboardForm.FLOATING,
            store.resolve(PlaceOrientation.PORTRAIT, PageKind.TERMINAL).keyboardForm);
        assertEquals(KeyboardForm.DOCKED,
            store.resolve(PlaceOrientation.PORTRAIT, PageKind.HOME).keyboardForm);
    }

    /** Clearing a place's arrangement puts the type back with the rest of it. */
    @Test
    public void clearingThePlaceForgetsTheType() {
        PlaceLayoutStore store = store();
        store.setKeyboardForm(PlaceOrientation.PORTRAIT,
            KeyboardForm.FLOATING);
        store.clear(PlaceOrientation.PORTRAIT);
        assertEquals(KeyboardForm.DOCKED,
            store.keyboardForm(PlaceOrientation.PORTRAIT));
    }

    @Test
    public void anUnreadableStoredValueReadsAsDocked() {
        prefs.edit().putString("layout.portrait.keyboard_form", "sideways").commit();
        assertEquals(KeyboardForm.DOCKED,
            store().keyboardForm(PlaceOrientation.PORTRAIT));
    }

    // ------------------------------------------------------------------ the cycle

    @Test
    public void cyclingForwardGoesDockedFloatingSplitAndRound() {
        assertEquals(KeyboardForm.FLOATING, KeyboardForm.DOCKED.cycled(1));
        assertEquals(KeyboardForm.SPLIT, KeyboardForm.FLOATING.cycled(1));
        assertEquals(KeyboardForm.DOCKED, KeyboardForm.SPLIT.cycled(1));
    }

    @Test
    public void cyclingBackwardWalksTheSameRingTheOtherWay() {
        assertEquals(KeyboardForm.SPLIT, KeyboardForm.DOCKED.cycled(-1));
        assertEquals(KeyboardForm.DOCKED, KeyboardForm.FLOATING.cycled(-1));
        assertEquals(KeyboardForm.FLOATING, KeyboardForm.SPLIT.cycled(-1));
    }

    @Test
    public void aWholeTurnInEitherDirectionLandsWhereItStarted() {
        for (KeyboardForm form : KeyboardForm.values()) {
            assertEquals(form, form.cycled(3));
            assertEquals(form, form.cycled(-3));
            assertEquals(form, form.cycled(0));
            assertEquals(form, form.cycled(1).cycled(-1));
        }
    }

    @Test
    public void storageValuesRoundTripAndAnUnknownOneFallsBack() {
        for (KeyboardForm form : KeyboardForm.values()) {
            assertEquals(form, KeyboardForm.parse(form.storageValue(), KeyboardForm.SPLIT));
        }
        assertEquals(KeyboardForm.DOCKED, KeyboardForm.parse(null, KeyboardForm.DOCKED));
        assertEquals(KeyboardForm.DOCKED, KeyboardForm.parse("", KeyboardForm.DOCKED));
        assertEquals(KeyboardForm.DOCKED, KeyboardForm.parse("FLOATING", KeyboardForm.DOCKED));
    }

    // ------------------------------------------------------------------ remembered position

    @Test
    public void aFloatingKeyboardHasNoRememberedPlaceUntilItIsMoved() {
        PlaceLayoutStore store = store();
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET,
            store.floatingKeyboardX(PlaceOrientation.PORTRAIT), 0f);
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET,
            store.floatingKeyboardY(PlaceOrientation.PORTRAIT), 0f);
    }

    @Test
    public void aRememberedPositionIsScopedToItsOrientation() {
        PlaceLayoutStore store = store();
        store.setFloatingKeyboardPosition(PlaceOrientation.LANDSCAPE,
            0.25f, 0.75f);

        assertEquals(0.25f,
            store.floatingKeyboardX(PlaceOrientation.LANDSCAPE), 1e-6f);
        assertEquals(0.75f,
            store.floatingKeyboardY(PlaceOrientation.LANDSCAPE), 1e-6f);
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET,
            store.floatingKeyboardX(PlaceOrientation.PORTRAIT), 0f);
    }

    /** A fraction from outside the frame is not a position; it forgets rather than clamping. */
    @Test
    public void anOutOfRangePositionIsForgotten() {
        PlaceLayoutStore store = store();
        store.setFloatingKeyboardPosition(PlaceOrientation.PORTRAIT,
            0.5f, 0.5f);
        store.setFloatingKeyboardPosition(PlaceOrientation.PORTRAIT,
            -0.2f, 1.4f);

        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET,
            store.floatingKeyboardX(PlaceOrientation.PORTRAIT), 0f);
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET,
            store.floatingKeyboardY(PlaceOrientation.PORTRAIT), 0f);
    }

    @Test
    public void theEdgesOfTheFrameAreValidPositions() {
        PlaceLayoutStore store = store();
        store.setFloatingKeyboardPosition(PlaceOrientation.LANDSCAPE, 0f, 1f);
        assertEquals(0f,
            store.floatingKeyboardX(PlaceOrientation.LANDSCAPE), 0f);
        assertEquals(1f,
            store.floatingKeyboardY(PlaceOrientation.LANDSCAPE), 0f);
    }

    /** Reads and writes of layout keys go where the store keeps them now: the documents (ADR 0020). */
    private PlaceLayoutStore routed(PlaceLayoutStore store) {
        android.content.SharedPreferences view = store.layoutPreferences();
        if (view != null) prefs = view;
        return store;
    }
}
