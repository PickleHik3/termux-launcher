package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.RectF;

import com.termux.app.controlbar.dock.editor.DockEditorStage.Box;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Row;
import com.termux.app.controlbar.dock.model.DockLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The drag preview covers the lines the item would take, not the whole band. */
@RunWith(RobolectricTestRunner.class)
public class DockEditorOverlayTest {

    /** One cell of the ten 40 px cells these geometries draw, in units. */
    private static final int C = DockLayout.UNITS / 10;

    /** A band of two lines from y 100 to 180, ten cells 40 wide from x 20. */
    private static Row band() {
        return new Row(0, new Box(20, 100, 420, 180), 0, 1, Collections.<DockEditorStage.Item>emptyList(), 2);
    }

    @Test
    public void aOneLineButtonDraggedToTheLowerLineIsPreviewedOnThatLineOnly() {
        RectF ghost = DockEditorOverlay.span(band(), 3 * C, C, 1, 1);
        assertEquals(new RectF(140, 140, 180, 180), ghost);
        assertEquals(1, band().lineAt(ghost.centerY()));
    }

    @Test
    public void emptyMarkersFollowEachLine() {
        // The band with an item on the lower line of cell 1 only, one on the upper line of cell 3
        // only, and one covering both lines of cell 5 (a cell is a tenth of the line here).
        List<DockEditorStage.Item> items = new ArrayList<>();
        items.add(new DockEditorStage.Item(com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(0, 0, C, 1),
            new Box(60, 140, 100, 180), C, 1));
        items.add(new DockEditorStage.Item(com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(0, 0, 3 * C, 0),
            new Box(140, 100, 180, 140), C, 1));
        items.add(new DockEditorStage.Item(com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(0, 0, 5 * C, 0),
            new Box(220, 100, 260, 180), C, 2));
        Row row = new Row(0, new Box(20, 100, 420, 180), 0, 1, items, 2);
        List<Float> dots = new ArrayList<>();
        DockEditorOverlay.addEmptyMarks(row, dots);
        // One dot per standard item's worth of free room: line 0 has 3 + 1 + 4 cells free (1, 1 and 2
        // dots), line 1 has 1 + 3 + 4 (1, 1 and 2).
        assertEquals(2 * 8, dots.size());
        java.util.Set<String> marked = new java.util.HashSet<>();
        for (int i = 0; i < dots.size(); i += 2) {
            float x = dots.get(i);
            float y = dots.get(i + 1);
            int line = row.lineAt(y);
            // A tap where the mark stands opens Add on that very free room.
            assertEquals(null, row.itemAt(line, row.unitAt(x)));
            marked.add(line + ":" + (int) ((x - 20) / 40));
        }
        assertTrue("the free upper room over a lower-line item is marked", marked.contains("0:1"));
        assertTrue("the free lower room under an upper-line item is marked", marked.contains("1:3"));
        assertFalse(marked.contains("1:1"));
        assertFalse(marked.contains("0:3"));
        assertFalse("a tall item covers both lines", marked.contains("0:5") || marked.contains("1:5"));
        assertEquals(120f, row.lineCenterY(0), 1e-3f);
        assertEquals(160f, row.lineCenterY(1), 1e-3f);
    }

    @Test
    public void aTallItemIsPreviewedOverItsLinesAndHeldInsideTheBand() {
        assertEquals(new RectF(20, 100, 100, 180), DockEditorOverlay.span(band(), 0, 2 * C, 0, 2));
        // Two lines tall from the lower line: held to the band's last line.
        assertEquals(new RectF(20, 140, 60, 180), DockEditorOverlay.span(band(), 0, C, 1, 2));
    }
}
