package com.termux.app.terminal.io;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** A key tile wraps its words onto a second line and never splits a single word. */
public class ExtraKeyActionPickerTileLinesTest {

    @Test
    public void severalWordsMayTakeTwoLines() {
        assertEquals(2, ExtraKeyActionPicker.tileMaxLines("New full-screen window"));
    }

    @Test
    public void aSingleWordStaysOnOneLine() {
        assertEquals(1, ExtraKeyActionPicker.tileMaxLines("Space"));
        assertEquals(1, ExtraKeyActionPicker.tileMaxLines(" Space "));
        assertEquals(1, ExtraKeyActionPicker.tileMaxLines(""));
        assertEquals(1, ExtraKeyActionPicker.tileMaxLines(null));
    }
}
