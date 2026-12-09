package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.RectF;
import android.os.Build;

import com.termux.app.controlbar.DockItemForm.Form;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The waiting apps fill the row before "+n" takes the last slot; the newest notifications take a line each. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DockNotesLayoutTest {

    private static final float DENSITY = 2.75f;
    private static final float CELL = 46f * DENSITY;
    private static final float LINE = 44f * DENSITY;

    private static RectF cell(int cells, int lines) {
        return new RectF(0f, 0f, cells * CELL, lines * LINE);
    }

    @Test public void appsThatFitAllShow() {
        DockNotesLayout l = new DockNotesLayout();
        l.place(Form.NOTE_APPS, cell(2, 1), DENSITY, 3, 5);
        assertEquals(3, l.icons.size());
        assertTrue(l.more.isEmpty());
        for (RectF icon : l.icons) assertTrue(cell(2, 1).contains(icon));
    }

    @Test public void moreAppsThanFitEndInACount() {
        DockNotesLayout l = new DockNotesLayout();
        l.place(Form.NOTE_APPS, cell(2, 1), DENSITY, 9, 12);
        int fit = l.icons.size() + 1;
        assertTrue("the row is full", fit >= 3);
        assertEquals(9 - l.icons.size(), l.moreCount);
        assertTrue(l.more.left >= l.icons.get(l.icons.size() - 1).right);
        DockNotesLayout wider = new DockNotesLayout();
        wider.place(Form.NOTE_APPS, cell(4, 1), DENSITY, 9, 12);
        assertTrue("wider shows more apps", wider.icons.size() > l.icons.size());
    }

    @Test public void theNewestTakeALineEach() {
        DockNotesLayout two = new DockNotesLayout();
        two.place(Form.NOTE_TWO, cell(4, 2), DENSITY, 3, 5);
        assertEquals(2, two.lines.size());
        assertEquals(0, two.lineAt(10f, two.lines.get(0).centerY()));
        assertEquals(1, two.lineAt(10f, two.lines.get(1).centerY()));
        DockNotesLayout three = new DockNotesLayout();
        three.place(Form.NOTE_THREE, cell(5, 3), DENSITY, 3, 5);
        assertEquals(3, three.lines.size());
        DockNotesLayout one = new DockNotesLayout();
        one.place(Form.NOTE_THREE, cell(5, 3), DENSITY, 1, 1);
        assertEquals("only what waits", 1, one.lines.size());
        assertEquals(-1, one.lineAt(10f, cell(5, 3).bottom - 1f));
        for (RectF words : three.lineWords) assertTrue(words.left > three.lineIcons.get(0).right);
    }

    @Test public void nothingWaitingPlacesNothing() {
        DockNotesLayout l = new DockNotesLayout();
        l.place(Form.NOTE_APPS, cell(3, 1), DENSITY, 0, 0);
        assertTrue(l.icons.isEmpty() && l.more.isEmpty());
    }
}
