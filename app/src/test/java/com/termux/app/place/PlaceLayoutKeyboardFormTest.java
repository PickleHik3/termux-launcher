package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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

    // ------------------------------------------------------------------ under Terl: one keyboard

    private static final PlaceOrientation P = PlaceOrientation.PORTRAIT;
    /** Every page the keyboard is worn on: Home, a Workspace's terminal, the AI page. */
    private static final PageKind[] PAGES = {PageKind.HOME, PageKind.TERMINAL, PageKind.ASSISTANT};

    private void setTerl(boolean on) {
        launcher.getSharedPreferences().edit().putBoolean(com.termux.shared.termux.settings
            .preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_TERL_DESKTOP, on).commit();
    }

    /** The Keyboard card's own path: a plan entered on the page edit mode was opened over. */
    private static com.termux.app.layouteditor.LayoutEditorPlan card(PlaceLayoutStore store,
                                                                      PageKind opened) {
        return com.termux.app.layouteditor.LayoutEditorPlan.enter(store, opened, P);
    }

    /** Every page resolves {@code form}, the card reads it, and the keyboard room agrees. */
    private static void assertEveryPageWears(String why, PlaceLayoutStore store, KeyboardForm form) {
        for (PageKind page : PAGES) {
            KeyboardForm worn = store.resolve(P, page).keyboardForm;
            assertEquals(why + " on " + page, form, worn);
            // The floating frame follows the resolved form, and the room asks the frame.
            assertEquals(why + " room on " + page, form != KeyboardForm.FLOATING,
                com.termux.app.tiling.KeyboardRoom.takesRoom(true,
                    worn == KeyboardForm.FLOATING, false));
            assertEquals(why + " card on " + page, form, card(store, page).keyboardForm());
        }
    }

    /**
     * Under Terl the form is the one keyboard's: the card writes it from Home, a Workspace's
     * terminal or the AI page, and every page resolves it, the keyboard room with them. Fails
     * where the card writes the opened page's layout and the wall reads Home's.
     */
    @Test
    public void underTerlTheCardFromAnyPageWritesTheOneFormEveryPageWears() {
        setTerl(true);
        PlaceLayoutStore store = store();
        for (PageKind opened : PAGES) {
            assertEquals(com.termux.app.layouteditor.LayoutEditorPlan.Drop.LIVE,
                card(store, opened).setKeyboardForm(KeyboardForm.FLOATING));
            assertEveryPageWears("Floating from " + opened, store, KeyboardForm.FLOATING);
            card(store, opened).setKeyboardForm(KeyboardForm.DOCKED);
            assertEveryPageWears("Docked from " + opened, store, KeyboardForm.DOCKED);
        }
    }

    /** The Home layout switch moves nothing: the one form is Home's document's either way. */
    @Test
    public void underTerlTheHomeLayoutSwitchKeepsTheForm() {
        setTerl(true);
        PlaceLayoutStore store = store();
        card(store, PageKind.TERMINAL).setKeyboardForm(KeyboardForm.FLOATING);
        for (boolean on : new boolean[] {true, false, true}) {
            store.setHomeLayout(on);
            assertEquals(on, store.hasHomeLayout());
            assertEveryPageWears("Home layout " + on, store, KeyboardForm.FLOATING);
            assertEveryPageWears("Home layout " + on + ", fresh store", store(),
                KeyboardForm.FLOATING);
        }
    }

    /** The Home layout switch writes no form where Home had none: Docked is never written. */
    @Test
    public void underTerlTurningTheHomeLayoutOnWritesNoFormKeyWhereHomeHadNone() {
        setTerl(true);
        PlaceLayoutStore store = store();
        store.setKeyboardForm(PlaceOrientation.PORTRAIT, KeyboardForm.SPLIT);
        store.forVariant(LayoutVariant.HOME).setKeyboardForm(PlaceOrientation.LANDSCAPE,
            KeyboardForm.FLOATING);
        store.setHomeLayout(true);
        assertEquals(KeyboardForm.FLOATING, store.forVariant(LayoutVariant.HOME)
            .keyboardForm(PlaceOrientation.LANDSCAPE));
        assertFalse(prefs.contains("layout.home.portrait.keyboard_form"));
    }

    /** A Split stored before Terl reads as Docked on the card, and Docked is then no change. */
    @Test
    public void underTerlAStoredSplitReadsAsDockedThroughThePlan() {
        PlaceLayoutStore store = store();
        store.setPlaceKeyboardForm(P, LayoutVariant.HOME, KeyboardForm.SPLIT);
        assertEquals(KeyboardForm.SPLIT, card(store, PageKind.HOME).keyboardForm());
        setTerl(true);
        com.termux.app.layouteditor.LayoutEditorPlan plan = card(store, PageKind.HOME);
        assertEquals(KeyboardForm.DOCKED, plan.keyboardForm());
        assertEquals(com.termux.app.layouteditor.LayoutEditorPlan.Drop.NONE,
            plan.setKeyboardForm(KeyboardForm.DOCKED));
        assertEquals(KeyboardForm.SPLIT, store.placeKeyboardForm(P, LayoutVariant.HOME));
    }

    /**
     * The Appearance editor's Discard, after the card was used from a Workspace: the form went
     * into the draft with the rest, so it counts as unsaved and Discard puts it back.
     */
    @Test
    public void underTerlDiscardFromAWorkspacePutsTheFormBack() {
        setTerl(true);
        PlaceLayoutStore store = store();
        com.termux.app.place.layout.LayoutStore documents = store.layouts();
        documents.beginDraft();
        com.termux.app.layouteditor.LayoutEditorPlan plan = card(store, PageKind.TERMINAL);
        plan.setKeyboardForm(KeyboardForm.FLOATING);
        assertEveryPageWears("drafted", store, KeyboardForm.FLOATING);
        org.junit.Assert.assertTrue("unsaved", plan.isDirty());
        documents.discardDraft();
        assertEveryPageWears("discarded", store, KeyboardForm.DOCKED);
    }

    /** Edit mode's Revert, after the card was used from a Workspace, writes the form back. */
    @Test
    public void underTerlEditModeRevertFromAWorkspacePutsTheFormBack() {
        setTerl(true);
        PlaceLayoutStore store = store();
        // The card's form as the launcher keys it: through a plan on the page in front.
        com.termux.app.editmode.EditSession.Keyed keyed =
            new com.termux.app.editmode.EditSession.Keyed() {
                @Override public Object get(String key) {
                    return KEYBOARD_FORM.equals(key)
                        ? card(store, PageKind.TERMINAL).keyboardForm().storageValue() : null;
                }

                @Override public void set(String key, Object value) {
                    if (KEYBOARD_FORM.equals(key))
                        card(store, PageKind.TERMINAL).setKeyboardForm(
                            KeyboardForm.parse((String) value, KeyboardForm.DOCKED));
                }
            };
        com.termux.app.editmode.EditSession session = com.termux.app.editmode.EditSession.begin(
            new com.termux.app.look.StoredTerlLookStore(new com.termux.app.look.MemoryLookStore()),
            null, null, null, null, keyed);
        session.setKeyedChoice(com.termux.app.editmode.EditSession.Keyed.KEYBOARD_FORM,
            KeyboardForm.FLOATING.storageValue());
        assertEveryPageWears("chosen", store, KeyboardForm.FLOATING);
        session.revert();
        assertEveryPageWears("reverted", store, KeyboardForm.DOCKED);
    }

    /**
     * Terl off and on again: the one form lives in Home's layout, so Home keeps it with Terl off
     * while every other layout wears its own again; Terl back on, every page wears it again.
     */
    @Test
    public void switchingTerlOffGivesEachLayoutItsOwnFormBackAndHomeKeepsTheOne() {
        PlaceLayoutStore store = store();
        card(store, PageKind.TERMINAL).setKeyboardForm(KeyboardForm.SPLIT);
        setTerl(true);
        card(store, PageKind.TERMINAL).setKeyboardForm(KeyboardForm.FLOATING);
        assertEveryPageWears("Terl on", store, KeyboardForm.FLOATING);
        setTerl(false);
        assertEquals(KeyboardForm.FLOATING, store.resolve(P, PageKind.HOME).keyboardForm);
        assertEquals(KeyboardForm.SPLIT, store.resolve(P, PageKind.TERMINAL).keyboardForm);
        assertEquals(KeyboardForm.SPLIT, card(store, PageKind.TERMINAL).keyboardForm());
        setTerl(true);
        assertEveryPageWears("Terl on again", store, KeyboardForm.FLOATING);
    }

    @Test
    public void withTerlOffEachPageKeepsItsOwnForm() {
        PlaceLayoutStore store = store();
        card(store, PageKind.TERMINAL).setKeyboardForm(KeyboardForm.FLOATING);
        assertEquals(KeyboardForm.FLOATING, store.resolve(P, PageKind.TERMINAL).keyboardForm);
        assertEquals(KeyboardForm.DOCKED, store.resolve(P, PageKind.HOME).keyboardForm);
        card(store, PageKind.HOME).setKeyboardForm(KeyboardForm.SPLIT);
        assertEquals(KeyboardForm.SPLIT, store.resolve(P, PageKind.HOME).keyboardForm);
        assertEquals(KeyboardForm.FLOATING, store.resolve(P, PageKind.TERMINAL).keyboardForm);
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
