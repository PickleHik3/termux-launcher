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
 * The keyboard's type: one for every page, kept per orientation, that the cycle key's arithmetic
 * comes back round, and that edit mode's Revert puts it back.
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
    public void theKeyboardStartsDockedAndEachOrientationKeepsItsOwnType() {
        PlaceLayoutStore store = store();
        for (PlaceOrientation orientation : PlaceOrientation.values())
            assertEquals(KeyboardForm.DOCKED, store.placeKeyboardForm(orientation));
        store.setPlaceKeyboardForm(PlaceOrientation.LANDSCAPE, KeyboardForm.FLOATING);
        assertEquals(KeyboardForm.FLOATING, store().placeKeyboardForm(PlaceOrientation.LANDSCAPE));
        assertEquals(KeyboardForm.DOCKED, store().placeKeyboardForm(PlaceOrientation.PORTRAIT));
    }

    /** The key the value is under is a contract with {@code launcherctl config}. */
    @Test
    public void theStoredKeyIsTheOneTheSpecNames() {
        store().setPlaceKeyboardForm(PlaceOrientation.PORTRAIT, KeyboardForm.SPLIT);
        assertEquals("split", prefs.getString("layout.home.portrait.keyboard_form", null));
    }

    /** A change to the type has to retire a held layout, or nothing re-runs its geometry. */
    @Test
    public void aTypeChangeMovesTheRevisionAndTheLayout() {
        PlaceLayoutStore store = store();
        PlaceLayout before = store.layout(P, false, null, false);
        int revision = store.revision();
        store.setPlaceKeyboardForm(P, KeyboardForm.FLOATING);
        assertNotEquals(revision, store.revision());
        assertNotEquals(before, store.layout(P, false, null, false));
    }

    // ------------------------------------------------------------------ one keyboard for every page

    private static final PlaceOrientation P = PlaceOrientation.PORTRAIT;
    /** Every page the keyboard is worn on: Home, a Workspace's terminal, the AI page. */
    private static final PageKind[] PAGES = {PageKind.HOME, PageKind.TERMINAL, PageKind.ASSISTANT};

    /** The Keyboard card's own path: the keyboard's options on the page edit mode was opened over. */
    private static KeyboardOptions card(PlaceLayoutStore store, PageKind opened) {
        return new KeyboardOptions(store, opened, P);
    }

    /** Every page wears {@code form}, the card reads it, and the keyboard room agrees. */
    private static void assertEveryPageWears(String why, PlaceLayoutStore store, KeyboardForm form) {
        for (PageKind page : PAGES) {
            KeyboardForm worn = store.layout(P, page == PageKind.HOME, null, false).keyboardForm;
            assertEquals(why + " on " + page, form, worn);
            // The floating frame follows the form worn, and the room asks the frame.
            assertEquals(why + " room on " + page, form != KeyboardForm.FLOATING,
                com.termux.app.tiling.KeyboardRoom.takesRoom(true,
                    worn == KeyboardForm.FLOATING, false));
            assertEquals(why + " card on " + page, form, card(store, page).form());
        }
    }

    /**
     * The form is the one keyboard's: the card writes it from Home, a Workspace's terminal or the
     * AI page, and every page wears it, the keyboard room with them.
     */
    @Test
    public void theCardFromAnyPageWritesTheOneFormEveryPageWears() {
        PlaceLayoutStore store = store();
        for (PageKind opened : PAGES) {
            card(store, opened).setForm(KeyboardForm.FLOATING);
            assertEveryPageWears("Floating from " + opened, store, KeyboardForm.FLOATING);
            card(store, opened).setForm(KeyboardForm.DOCKED);
            assertEveryPageWears("Docked from " + opened, store, KeyboardForm.DOCKED);
        }
    }

    /** A Split stored before Trmx reads as Docked on the card, and Docked is then no change. */
    @Test
    public void aStoredSplitReadsAsDockedOnTheCard() {
        PlaceLayoutStore store = store();
        store.setPlaceKeyboardForm(P, KeyboardForm.SPLIT);
        KeyboardOptions card = card(store, PageKind.HOME);
        assertEquals(KeyboardForm.DOCKED, card.form());
        card.setForm(KeyboardForm.DOCKED);
        assertEquals(KeyboardForm.SPLIT, store.placeKeyboardForm(P));
    }

    /** Edit mode's Revert, after the card was used from a Workspace, writes the form back. */
    @Test
    public void editModeRevertFromAWorkspacePutsTheFormBack() {
        PlaceLayoutStore store = store();
        // The card's form as the launcher keys it: through the page in front.
        com.termux.app.editmode.EditSession.Keyed keyed =
            new com.termux.app.editmode.EditSession.Keyed() {
                @Override public Object get(String key) {
                    return KEYBOARD_FORM.equals(key)
                        ? card(store, PageKind.TERMINAL).form().storageValue() : null;
                }

                @Override public void set(String key, Object value) {
                    if (KEYBOARD_FORM.equals(key))
                        card(store, PageKind.TERMINAL).setForm(
                            KeyboardForm.parse((String) value, KeyboardForm.DOCKED));
                }
            };
        com.termux.app.editmode.EditSession session = com.termux.app.editmode.EditSession.begin(
            new com.termux.app.look.StoredTrmxLookStore(new com.termux.app.look.MemoryLookStore()),
            null, null, null, null, keyed);
        session.setKeyedChoice(com.termux.app.editmode.EditSession.Keyed.KEYBOARD_FORM,
            KeyboardForm.FLOATING.storageValue());
        assertEveryPageWears("chosen", store, KeyboardForm.FLOATING);
        session.revert();
        assertEveryPageWears("reverted", store, KeyboardForm.DOCKED);
    }

    @Test
    public void anUnreadableStoredValueReadsAsDocked() {
        store();
        prefs.edit().putString("layout.home.portrait.keyboard_form", "sideways").commit();
        assertEquals(KeyboardForm.DOCKED, store().placeKeyboardForm(PlaceOrientation.PORTRAIT));
    }

    // ------------------------------------------------------------------ the cycle

    @Test
    public void cyclingForwardGoesDockedFloatingSplitAndRound() {
        assertEquals(KeyboardForm.FLOATING, KeyboardForm.DOCKED.cycled(1));
        assertEquals(KeyboardForm.SPLIT, KeyboardForm.FLOATING.cycled(1));
        assertEquals(KeyboardForm.DOCKED, KeyboardForm.SPLIT.cycled(1));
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

    /** Reads and writes of layout keys go where the store keeps them now: the documents (ADR 0020). */
    private PlaceLayoutStore routed(PlaceLayoutStore store) {
        android.content.SharedPreferences view = store.layoutPreferences();
        if (view != null) prefs = view;
        return store;
    }
}
