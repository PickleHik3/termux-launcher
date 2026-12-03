package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import androidx.annotation.NonNull;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTerlLookStore;

import org.junit.Test;

import java.util.Collections;
import java.util.List;

/** The Dock card's rows added by the overhaul (#493, #501, #492): each is one step of the edit-mode draft. */
public class EditSessionDockCardTest {

    static final class Fake implements EditSession.Bar {
        String detail = DETAIL_GLYPHS;

        @Override public boolean reading() { return true; }
        @Override public void setReading(boolean on) {}
        @NonNull @Override public String railSide() { return RAIL_RIGHT; }
        @Override public void setRailSide(@NonNull String side) {}
        @NonNull @Override public List<String> toolOptions(@NonNull String place) { return Collections.emptyList(); }
        @NonNull @Override public String tools(@NonNull String place) { return "-"; }
        @Override public void setTools(@NonNull String place, @NonNull String tools) {}
        @NonNull @Override public String readingDetail() { return detail; }
        @Override public void setReadingDetail(@NonNull String value) { detail = value; }

        int apps;
        int reflection = REFLECTION_DEFAULT;

        @Override public int appsPerPage() { return apps; }
        @Override public void setAppsPerPage(int value) { apps = value; }
        @Override public int appsPerPageCapacity() { return 6; }
        @Override public int reflection() { return reflection; }
        @Override public void setReflection(int value) { reflection = Math.max(REFLECTION_MIN, Math.min(REFLECTION_MAX, value)); }

        String status = com.termux.app.controlbar.StatusPlacement.DOCK;

        @NonNull @Override public String statusPlace() { return status; }
        @Override public void setStatusPlace(@NonNull String place) { status = place; }
    }

    @Test
    public void statusPlaceIsPartOfTheDraftAndRevertPutsItBack() {
        EditSession session = begin();
        session.setBarStatusPlace(com.termux.app.controlbar.StatusPlacement.TOP);
        session.setBarStatusPlace(com.termux.app.controlbar.StatusPlacement.HIDDEN);
        assertEquals("hidden", fake.status);
        session.undo();
        assertEquals("top", fake.status);
        session.revert();
        assertEquals("dock", fake.status);
    }

    @Test
    public void appsPerPageIsOneStepAndRevertPutsAsManyAsFitBack() {
        EditSession session = begin();
        session.setBarAppsPerPage(5);
        assertEquals(5, fake.apps);
        session.revert();
        assertEquals(0, fake.apps);
    }

    @Test
    public void reflectionIsHeldBetweenOffAndFull() {
        EditSession session = begin();
        session.set(EditSession.Setting.BAR_REFLECTION, 140);
        assertEquals(EditSession.Bar.REFLECTION_MAX, fake.reflection);
        session.undo();
        assertEquals(EditSession.Bar.REFLECTION_DEFAULT, fake.reflection);
    }

    /** The Dock card's Frequent apps in dock: a Keyed switch for the stored preference. */
    @Test
    public void frequentAppsInDockIsOneUndoStepAndTheControlFindsItOnTheDockCard() {
        java.util.Map<String, Object> held = new java.util.HashMap<>();
        held.put(EditSession.Keyed.MOST_USED_PAGE, EditSession.OFF);
        EditSession session = EditSession.begin(new StoredTerlLookStore(new MemoryLookStore()),
            null, null, null, fake, new EditSession.Keyed() {
                @androidx.annotation.Nullable @Override public Object get(@NonNull String key) {
                    return held.get(key);
                }
                @Override public void set(@NonNull String key, @NonNull Object value) {
                    held.put(key, value);
                }
            });
        session.setKeyedChoice(EditSession.Keyed.MOST_USED_PAGE, EditSession.ON);
        assertEquals(EditSession.ON, held.get(EditSession.Keyed.MOST_USED_PAGE));
        assertEquals(1, session.changeCount());
        session.undo();
        assertEquals(EditSession.OFF, held.get(EditSession.Keyed.MOST_USED_PAGE));
        assertEquals(0, session.changeCount());

        EditModeControls.Control control = EditModeControls.of(
            EditSession.Setting.keyedChoice(EditSession.Keyed.MOST_USED_PAGE));
        org.junit.Assert.assertNotNull(control);
        assertEquals("drawer.most_used_page", control.id);
        assertEquals(EditModeController.Card.BAR, control.card);
        assertEquals(EditModeController.Card.BAR, EditModeControls.cardOf("drawer.most_used_page"));
    }

    final Fake fake = new Fake();

    EditSession begin() {
        return EditSession.begin(new StoredTerlLookStore(new MemoryLookStore()), null, null, null, fake);
    }

    @Test
    public void indicatorsChoiceIsOneStepAndUndoPutsGlyphsBack() {
        EditSession session = begin();
        session.setBarReadingDetail(EditSession.Bar.DETAIL_VALUES);
        assertEquals("values", fake.detail);
        assertEquals(1, session.changeCount());
        session.undo();
        assertEquals("glyphs", fake.detail);
        assertFalse(session.canUndo());
    }
}
