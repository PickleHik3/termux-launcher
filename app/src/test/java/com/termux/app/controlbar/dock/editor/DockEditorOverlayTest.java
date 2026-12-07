package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;

import android.graphics.RectF;

import com.termux.app.controlbar.dock.editor.DockEditorStage.Box;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Row;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The drag preview covers the lines the item would take, not the whole band. */
@RunWith(RobolectricTestRunner.class)
public class DockEditorOverlayTest {

    /** A band of two lines from y 100 to 180, ten cells 40 wide from x 20. */
    private static Row band() {
        List<Box> cells = new ArrayList<>();
        for (int i = 0; i < 10; i++) cells.add(new Box(20 + i * 40, 100, 20 + (i + 1) * 40, 180));
        return new Row(0, new Box(20, 100, 420, 180), 0, 1, cells, Collections.<DockEditorStage.Item>emptyList(), 2);
    }

    @Test
    public void aOneLineButtonDraggedToTheLowerLineIsPreviewedOnThatLineOnly() {
        RectF ghost = DockEditorOverlay.span(band(), 3, 1, 1, 1);
        assertEquals(new RectF(140, 140, 180, 180), ghost);
        assertEquals(1, band().lineAt(ghost.centerY()));
    }

    @Test
    public void aTallItemIsPreviewedOverItsLinesAndHeldInsideTheBand() {
        assertEquals(new RectF(20, 100, 100, 180), DockEditorOverlay.span(band(), 0, 2, 0, 2));
        // Two lines tall from the lower line: held to the band's last line.
        assertEquals(new RectF(20, 140, 60, 180), DockEditorOverlay.span(band(), 0, 1, 1, 2));
    }
}
