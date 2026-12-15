package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLookStore;

import org.junit.Test;

/** The Home card's settings in the edit session: each applies at once and is one Undo step. */
public class EditSessionHomeTest {

    private static final class Fake implements EditSession.Home {
        boolean available = true;
        int columns = 4;
        int rows = 6;
        String labels = LABEL_DEFAULT;
        String az = AZ_BOTTOM;
        String numerals = NUMERALS_SANS;
        boolean landscape;
        /** Landscape's own counts; null while they follow portrait's. */
        Integer landscapeColumns;
        Integer landscapeRows;

        @Override public boolean available() { return available; }
        @Override public boolean landscape() { return landscape; }
        @Nullable @Override public Integer landscapeColumns() { return landscapeColumns; }
        @Override public void setLandscapeColumns(@Nullable Integer c) {
            landscapeColumns = c == null ? null : Math.max(STORED_MIN_COLUMNS, Math.min(MAX_COLUMNS, c));
        }
        @Nullable @Override public Integer landscapeRows() { return landscapeRows; }
        @Override public void setLandscapeRows(@Nullable Integer r) {
            landscapeRows = r == null ? null : Math.max(STORED_MIN_ROWS, Math.min(MAX_ROWS, r));
        }
        @Override public int columns() { return columns; }
        @Override public void setColumns(int c) { columns = Math.max(STORED_MIN_COLUMNS, Math.min(MAX_COLUMNS, c)); }
        @Override public int rows() { return rows; }
        @Override public void setRows(int r) { rows = Math.max(STORED_MIN_ROWS, Math.min(MAX_ROWS, r)); }
        @NonNull @Override public String labels() { return labels; }
        @Override public void setLabels(@NonNull String size) { labels = size; }
        @NonNull @Override public String numerals() { return numerals; }
        @Override public void setNumerals(@NonNull String face) { numerals = face; }
        @NonNull @Override public String azEdge() { return az; }
        @Override public void setAzEdge(@NonNull String edge) { az = edge; }
        @Override public void onEmptyTap(@Nullable Runnable tap) { }
        @Override public void change() { }
    }

    private final TrmxLookStore store = new StoredTrmxLookStore(new MemoryLookStore());
    private final Fake fake = new Fake();

    private EditSession begin() {
        return EditSession.begin(store, null, null, fake);
    }

    @Test
    public void columnsApplyAtOnceAndOneDragIsOneStep() {
        EditSession session = begin();
        session.dragStarted(EditSession.Setting.COLUMNS);
        session.set(EditSession.Setting.COLUMNS, 5);
        session.set(EditSession.Setting.COLUMNS, 6);
        assertEquals(6, fake.columns);
        session.dragEnded(EditSession.Setting.COLUMNS);
        session.undo();
        assertEquals(4, fake.columns);
        assertFalse(session.canUndo());
    }

    @Test
    public void aStoredTwoComesBackExactlyOnUndoAndRevert() {
        // The store keeps 2 (an older grid); the stepper's floor is 3.
        fake.columns = 2;
        fake.rows = 2;
        fake.landscapeColumns = 2;
        EditSession session = begin();
        session.set(EditSession.Setting.COLUMNS, 3);
        session.set(EditSession.Setting.ROWS, 3);
        session.set(EditSession.Setting.columns(true), 3);
        session.undo();
        assertEquals(Integer.valueOf(2), fake.landscapeColumns);
        session.undo();
        assertEquals(2, fake.rows);
        session.undo();
        assertEquals(2, fake.columns);
        assertFalse(session.canUndo());

        session.set(EditSession.Setting.COLUMNS, 3);
        session.set(EditSession.Setting.ROWS, 3);
        session.revert();
        assertEquals(2, fake.columns);
        assertEquals(2, fake.rows);
    }

    @Test
    public void columnsAreClampedAndCountedOnce() {
        EditSession session = begin();
        session.set(EditSession.Setting.COLUMNS, 99);
        assertEquals(EditSession.Home.MAX_COLUMNS, fake.columns);
        assertEquals(1, session.changeCount());
    }

    @Test
    public void aGridOutsideTheOldChoicesShowsItsRealValues() {
        fake.columns = 6;
        fake.rows = 8;
        EditSession session = begin();
        // Revert returns to the grid as it stood, not to a rounded choice.
        session.set(EditSession.Setting.COLUMNS, 3);
        session.set(EditSession.Setting.ROWS, 3);
        session.revert();
        assertEquals(6, fake.columns);
        assertEquals(8, fake.rows);
    }

    /** ADR 0020 §13: each orientation its own count, and Revert covers both. */
    @Test
    public void revertPutsBackBothOrientationsGrids() {
        EditSession session = begin();
        session.set(EditSession.Setting.COLUMNS, 5);
        fake.landscape = true;
        assertEquals("landscape starts from portrait's count", 5, fake.columnsInHand());
        session.set(EditSession.Setting.columns(true), 8);
        session.set(EditSession.Setting.rows(true), 3);
        assertEquals(5, fake.columns);
        assertEquals(Integer.valueOf(8), fake.landscapeColumns);
        assertEquals(8, fake.columnsInHand());
        assertEquals(3, fake.rowsInHand());
        assertEquals(3, session.changeCount());

        session.revert();
        assertEquals(4, fake.columns);
        assertEquals(6, fake.rows);
        assertNull("landscape follows portrait again, as it did", fake.landscapeColumns);
        assertNull(fake.landscapeRows);
        assertEquals(0, session.changeCount());
    }

    @Test
    public void undoStepsBackALandscapeStepAlone() {
        fake.landscape = true;
        fake.landscapeRows = 4;
        EditSession session = begin();
        session.set(EditSession.Setting.rows(true), 5);
        assertEquals(Integer.valueOf(5), fake.landscapeRows);
        assertEquals("portrait untouched", 6, fake.rows);
        session.undo();
        assertEquals(Integer.valueOf(4), fake.landscapeRows);
        assertFalse(session.canUndo());
    }

    @Test
    public void aLandscapeStepSurvivesARecreate() {
        fake.landscape = true;
        EditSession session = begin();
        session.set(EditSession.Setting.columns(true), 7);
        String saved = session.save();
        EditSession again = EditSession.restore(saved, store, null, null, fake);
        again.revert();
        assertNull(fake.landscapeColumns);
    }

    @Test
    public void rowsAreHeldToWhatTheStoreKeepsAndRevertRestoresThem() {
        // The stepper's floor of 3 is gridStepTarget's (below); the setters hold the store's 2.
        EditSession session = begin();
        session.set(EditSession.Setting.ROWS, 99);
        assertEquals(12, fake.rows);
        session.set(EditSession.Setting.ROWS, 0);
        assertEquals(EditSession.Home.STORED_MIN_ROWS, fake.rows);
        session.revert();
        assertEquals(6, fake.rows);
    }

    @Test
    public void aStepIsHeldBetweenTheMinimumAndWhatHomeCanShow() {
        assertEquals(5, EditModeController.gridStepTarget(4, 1, 3, 12));
        assertEquals(3, EditModeController.gridStepTarget(3, -1, 3, 12));
        assertEquals(12, EditModeController.gridStepTarget(12, 1, 3, 12));
        assertEquals(5, EditModeController.gridStepTarget(5, 1, 3, 5));
        assertEquals(7, EditModeController.gridStepTarget(7, 0, 3, 7));
    }

    @Test
    public void labelsAndAzEdgeAreOneStepEachAndUndo() {
        EditSession session = begin();
        session.setLabels(EditSession.Home.LABEL_LARGE);
        session.setAzEdge(EditSession.Home.AZ_LEFT);
        assertEquals(2, session.changeCount());
        assertEquals("large", fake.labels);
        assertEquals("left", fake.az);
        session.undo();
        assertEquals("bottom", fake.az);
        session.undo();
        assertEquals("default", fake.labels);
    }

    @Test
    public void numeralsAreOneStepAndUndo() {
        EditSession session = begin();
        session.setNumerals(EditSession.Home.NUMERALS_MONO);
        assertEquals(1, session.changeCount());
        assertEquals("mono", fake.numerals);
        session.undo();
        assertEquals("sans", fake.numerals);
    }

    @Test
    public void numeralsChosenAgainChangeNothing() {
        EditSession session = begin();
        session.setNumerals(EditSession.Home.NUMERALS_SANS);
        assertFalse(session.canUndo());
    }

    @Test
    public void aSettingChosenAgainChangesNothing() {
        EditSession session = begin();
        session.setAzEdge(EditSession.Home.AZ_BOTTOM);
        assertFalse(session.canUndo());
    }

    @Test
    public void revertPutsHomeBack() {
        EditSession session = begin();
        session.setAzEdge(EditSession.Home.AZ_OFF);
        session.set(EditSession.Setting.COLUMNS, 3);
        session.revert();
        assertEquals("bottom", fake.az);
        assertEquals(4, fake.columns);
    }

    @Test
    public void aWriteFromOutsideIsTheOutsidesAndUndoSkipsIt() {
        EditSession session = begin();
        session.setAzEdge(EditSession.Home.AZ_RIGHT);
        fake.az = EditSession.Home.AZ_LEFT; // Settings or launcherctl
        session.undo();
        assertEquals("left", fake.az);
        assertEquals(1, session.keptElsewhereCount());
    }

    @Test
    public void withoutAHomeTheSettingsAreLeftAlone() {
        fake.available = false;
        EditSession session = begin();
        session.setAzEdge(EditSession.Home.AZ_OFF);
        session.set(EditSession.Setting.COLUMNS, 2);
        assertEquals("bottom", fake.az);
        assertEquals(4, fake.columns);
        assertFalse(session.canUndo());
    }

    @Test
    public void aSavedSessionComesBackWithHomeInIt() {
        EditSession session = begin();
        session.setAzEdge(EditSession.Home.AZ_RIGHT);
        session.set(EditSession.Setting.COLUMNS, 6);
        String saved = session.save();
        assertNotNull(saved);
        EditSession again = EditSession.restore(saved, store, null, null, fake);
        assertNotNull(again);
        assertEquals(2, again.changeCount());
        again.undo();
        assertEquals(4, fake.columns);
        again.revert();
        assertEquals("bottom", fake.az);
    }

    @Test
    public void aStoredTopEdgeCanBeMovedToBottom() {
        fake.az = EditSession.Home.AZ_TOP;
        EditSession session = begin();
        session.setAzEdge(EditSession.Home.AZ_BOTTOM);
        assertEquals("bottom", fake.az);
        assertEquals(1, session.changeCount());
        session.undo();
        assertEquals("top", fake.az);
    }

    @Test
    public void homeSwitchedOnAfterTheSessionBeganIsEditable() {
        fake.available = false;
        EditSession session = begin();
        fake.available = true;
        session.setAzEdge(EditSession.Home.AZ_LEFT);
        assertEquals("left", fake.az);
    }
}
