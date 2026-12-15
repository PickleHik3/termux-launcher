package com.termux.view;

import static org.junit.Assert.assertEquals;

import android.graphics.Typeface;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** configureFont writes a Paint property only when its value changes, not once per run. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ConfigureFontWritesTest {

    private static TerminalRenderer renderer() {
        // No bold or italic face, so bold and italic are both synthesized on the Paint.
        return new TerminalRenderer(24, Typeface.MONOSPACE, null);
    }

    @Test
    public void identicalCallsWriteEachPropertyOnce() {
        TerminalRenderer r = renderer();
        r.mFontStyleWrites = 0;
        for (int i = 0; i < 50; i++) r.configureFont(true, true, null, null, null);
        assertEquals("one write for fake bold, one for skew", 2, r.mFontStyleWrites);
    }

    @Test
    public void aPlainRunWritesNothingOnAFreshPaint() {
        TerminalRenderer r = renderer();
        r.mFontStyleWrites = 0;
        for (int i = 0; i < 50; i++) r.configureFont(false, false, null, null, null);
        assertEquals(0, r.mFontStyleWrites);
    }

    @Test
    public void aStyleChangeWritesAndChangingBackWritesAgain() {
        TerminalRenderer r = renderer();
        r.mFontStyleWrites = 0;
        r.configureFont(true, false, null, null, null);
        assertEquals(1, r.mFontStyleWrites);
        r.configureFont(true, true, null, null, null);
        assertEquals(2, r.mFontStyleWrites);
        r.configureFont(false, false, null, null, null);
        assertEquals(4, r.mFontStyleWrites);
        r.configureFont(false, false, null, null, null);
        assertEquals(4, r.mFontStyleWrites);
    }
}
