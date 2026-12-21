package com.termux.app.chrome;

import org.junit.Test;


import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The program's text stays well formed: a shader that fails to compile drops every glass surface
 * to plain on the phone, and the JVM cannot compile AGSL. (Moved from GlassMotionLightTest when
 * the speed spring went, #318.)
 */
public class GlassProgramTextTest {

    @Test
    public void theProgramTextIsBalanced() {
        String agsl = GlassRefraction.AGSL;
        int braces = 0, parens = 0;
        for (int i = 0; i < agsl.length(); i++) {
            char c = agsl.charAt(i);
            if (c == '{') braces++;
            else if (c == '}') braces--;
            else if (c == '(') parens++;
            else if (c == ')') parens--;
            assertTrue("no brace closes before it opens, at " + i, braces >= 0);
            assertTrue("no paren closes before it opens, at " + i, parens >= 0);
        }
        assertEquals(0, braces);
        assertEquals(0, parens);
        assertFalse("no exponent a float printed as Java writes it", agsl.matches("(?s).*[0-9]E-?[0-9].*"));
    }

    @Test
    public void theBandsSharpMixIsGatedByTheInFrameTest() {
        String agsl = GlassRefraction.AGSL;
        assertTrue(agsl.contains("clarityK *= frameClarity(fgRaw);"));
        assertTrue(agsl.contains("clarityK *= frameClarity(fRaw);"));
        assertTrue("the fade runs before the sharp mix",
            agsl.indexOf("clarityK *= frameClarity(fRaw);") < agsl.indexOf("mix(col, sharp.eval(f), half(clarityK))"));
        assertTrue("the fade runs before the dispersed sharp mix",
            agsl.indexOf("clarityK *= frameClarity(fgRaw);") < agsl.indexOf("mix(col, clear, half(clarityK))"));
        assertFalse("no band tap reads the frame uncovered",
            agsl.contains("float2 fg = framePx(sampleCoord);") || agsl.contains("float2 f = framePx(sampleCoord);"));
    }
}
