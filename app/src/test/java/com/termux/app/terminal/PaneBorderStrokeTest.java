package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The line a pane paints, which the drawer tab's border and the pane frame both read. */
public class PaneBorderStrokeTest {

    @Test public void paneBorderStroke_isTheLineThePanePaints() {
        assertEquals("the glass rim at 1x density is the shared 1dp rim",
            1f, TerminalPaneController.paneBorderStrokePx(true, false, 1f), .001f);
        assertEquals("and it never thins below a pixel",
            1f, TerminalPaneController.paneBorderStrokePx(true, false, 0.5f), .001f);
        assertEquals("a plain pane sharing the wall wears pane_active_border's 1dp",
            2f, TerminalPaneController.paneBorderStrokePx(false, true, 2f), .001f);
        assertEquals("a lone plain pane paints no border at all",
            0f, TerminalPaneController.paneBorderStrokePx(false, false, 2f), .001f);
    }
}
