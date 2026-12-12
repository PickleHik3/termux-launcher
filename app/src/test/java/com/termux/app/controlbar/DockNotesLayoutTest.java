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

    /** The row starts at the item's start, so spare width shows more apps and no air before them. */
    @Test public void theRowStartsAtTheItemsStart() {
        DockNotesLayout l = new DockNotesLayout();
        l.place(Form.NOTE_APPS, cell(6, 1), DENSITY, 2, 2);
        assertEquals(DockNotesLayout.EDGE_DP * DENSITY, l.icons.get(0).left, 0.01f);
    }

    /** The list's rows are tight and not tied to the Dock's lines: two lines hold four, three hold six. */
    @Test public void theListHoldsAsManyRowsAsItIsTall() {
        DockNotesLayout two = new DockNotesLayout();
        two.place(Form.NOTE_LIST, cell(4, 2), DENSITY, 3, 9);
        assertEquals(3, two.lines.size());
        assertEquals(0, two.lineAt(10f, two.lines.get(0).centerY()));
        assertEquals(1, two.lineAt(10f, two.lines.get(1).centerY()));
        assertEquals(DockNotesLayout.ROW_DP * DENSITY, two.lines.get(0).height(), 0.01f);
        DockNotesLayout three = new DockNotesLayout();
        three.place(Form.NOTE_LIST, cell(5, 3), DENSITY, 3, 9);
        assertEquals(5, three.lines.size());
        for (RectF line : three.lines) assertTrue(cell(5, 3).contains(line));
        for (RectF words : three.lineWords) assertTrue(words.left > three.lineIcons.get(0).right);
        DockNotesLayout one = new DockNotesLayout();
        one.place(Form.NOTE_LIST, cell(5, 3), DENSITY, 1, 1);
        assertEquals("only what waits", 1, one.lines.size());
        assertEquals("from the top", three.lines.get(0).top, one.lines.get(0).top, 0.01f);
        assertEquals(-1, one.lineAt(10f, cell(5, 3).bottom - 1f));
    }

    @Test public void nothingWaitingPlacesNothing() {
        DockNotesLayout l = new DockNotesLayout();
        l.place(Form.NOTE_APPS, cell(3, 1), DENSITY, 0, 0);
        assertTrue(l.icons.isEmpty() && l.more.isEmpty());
    }
}
