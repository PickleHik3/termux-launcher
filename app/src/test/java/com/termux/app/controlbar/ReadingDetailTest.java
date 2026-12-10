package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A reading's value as written beside its glyph, and the redraws its numbers ask for. */
public class ReadingDetailTest {

    @Test
    public void aValueReadsAsAPercentOrADash() {
        assertEquals("23%", ReadingDetail.text(23));
        assertEquals("100%", ReadingDetail.text(140));
        assertEquals("–", ReadingDetail.text(ReadingGlyphs.UNKNOWN));
    }

    @Test
    public void withValuesAWholePercentRedraws() {
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(40, 50, 60, false, null);
        assertFalse(glyphs.update(41, 50, 60, false, null));
        glyphs.setValues(true);
        assertTrue(glyphs.update(42, 50, 60, false, null));
        assertEquals("42%", glyphs.cpuText());
    }
}
