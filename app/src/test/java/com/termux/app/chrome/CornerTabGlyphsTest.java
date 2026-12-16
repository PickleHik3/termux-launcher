package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;

import com.termux.shared.termux.font.NerdFontSpans;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The corner tabs' marks. A glyph nobody can see is a tofu box on the home screen, so each one is
 * checked to be in the blocks the bundled symbols face covers — a
 * typo in a Private Use Area escape is otherwise invisible until it ships.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class CornerTabGlyphsTest {

    @Test
    public void everyGlyphIsOneNerdFontCodePoint() {
        assertGlyph(CornerTabGlyphs.SETTINGS);
        assertGlyph(CornerTabGlyphs.EDIT);
        assertGlyph(CornerTabGlyphs.POWER);
        // nf-md-palette: the same mark the Appearance editor wears, so the button matches what it opens.
        assertGlyph(CornerTabGlyphs.APPEARANCE);
        // nf-md-view_dashboard, in the plane-15 block the Material Design icons sit in.
        assertGlyph(CornerTabGlyphs.LAYOUT);
    }

    private static void assertGlyph(String glyph) {
        assertEquals("one code point per glyph", 1, glyph.codePointCount(0, glyph.length()));
        assertTrue("U+" + Integer.toHexString(glyph.codePointAt(0)) + " is not a Nerd Font symbol",
            NerdFontSpans.isNerdSymbol(glyph.codePointAt(0)));
    }
}
