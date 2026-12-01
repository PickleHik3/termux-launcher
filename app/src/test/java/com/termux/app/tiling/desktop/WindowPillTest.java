package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The window pill (spec "The tiling wall", The window pill): a 44 x 5 dp pill centred on a
 * window's top border with a 44 dp tall touch area; a tap opens a 40 dp capsule of minimize,
 * maximize, close and the chevron, the glyph under the finger is the one lifting acts on, and
 * sliding off the capsule cancels.
 */
public class WindowPillTest {

    private static final float D = 2f;
    private static final float EPS = 0.01f;
    private static final float WIDTH = 360f * D;

    @Test
    public void theRestingPillIs44By5dpCentredOnTheTopBorder() {
        WindowPill.Box pill = WindowPill.rest(WIDTH, D);
        assertEquals(44f * D, pill.width(), EPS);
        assertEquals(5f * D, pill.height(), EPS);
        assertEquals(WIDTH / 2f, pill.centerX(), EPS);
        assertTrue("the pill sits on the border", pill.top >= 0f && pill.top <= 4f * D);
    }

    @Test
    public void theRestingTouchAreaIs44dpTallAndTakesNothingElse() {
        float cx = WIDTH / 2f;
        assertTrue(WindowPill.takesTouch(false, WIDTH, cx, 1f, D));
        assertTrue(WindowPill.takesTouch(false, WIDTH, cx, 21f * D, D));
        assertFalse("below the half of the 44dp area inside the window", WindowPill.takesTouch(false, WIDTH, cx, 23f * D, D));
        assertFalse("the terminal keeps the rest of the top", WindowPill.takesTouch(false, WIDTH, 10f * D, 4f * D, D));
    }

    @Test
    public void theMinimizeGlyphIsADashOnTheCentreLine() throws Exception {
        java.io.File file = new java.io.File("src/main/res/drawable/ic_pill_minimise.xml");
        String xml = new String(java.nio.file.Files.readAllBytes(file.toPath()), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue("a level dash at y=12 of 24", xml.contains("pathData=\"M7,12h10\""));
        assertTrue(xml.contains("android:viewportHeight=\"24\""));
    }

    @Test
    public void theExpandedCapsuleHoldsMinimizeMaximizeCloseAndTheChevronInThatOrder() {
        WindowPill.Box capsule = WindowPill.expanded(WIDTH, D);
        assertEquals(40f * D, capsule.height(), EPS);
        assertEquals(WIDTH / 2f, capsule.centerX(), EPS);
        assertEquals(4, WindowPill.GLYPHS.length);
        assertEquals(TilingTabStrip.Button.MINIMISE, WindowPill.GLYPHS[0]);
        assertEquals(TilingTabStrip.Button.MAXIMISE, WindowPill.GLYPHS[1]);
        assertEquals(TilingTabStrip.Button.CLOSE, WindowPill.GLYPHS[2]);
        assertEquals(TilingTabStrip.Button.MORE, WindowPill.GLYPHS[3]);
        for (int k = 1; k < 4; k++) {
            assertTrue("left to right", WindowPill.glyphCentre(capsule, k) > WindowPill.glyphCentre(capsule, k - 1));
        }
    }

    @Test
    public void theGlyphUnderTheFingerIsTheOneLiftingActsOn() {
        WindowPill.Box capsule = WindowPill.expanded(WIDTH, D);
        float y = capsule.centerY();
        for (int k = 0; k < 4; k++) {
            assertEquals(k, WindowPill.glyphAt(capsule, WindowPill.glyphCentre(capsule, k), y, D));
        }
    }

    @Test
    public void slidingOffTheCapsuleCancels() {
        WindowPill.Box capsule = WindowPill.expanded(WIDTH, D);
        assertEquals(WindowPill.NONE, WindowPill.glyphAt(capsule, capsule.centerX(), capsule.bottom + 40f * D, D));
        assertEquals(WindowPill.NONE, WindowPill.glyphAt(capsule, capsule.left - 40f * D, capsule.centerY(), D));
        // A finger a little past the edge still holds its glyph: lifting there acts.
        assertEquals(3, WindowPill.glyphAt(capsule, capsule.right + 4f * D, capsule.centerY(), D));
    }

    @Test
    public void theExpandedPillTakesItsCapsulesTouches() {
        WindowPill.Box capsule = WindowPill.expanded(WIDTH, D);
        assertTrue(WindowPill.takesTouch(true, WIDTH, capsule.left + 2f, capsule.centerY(), D));
        assertFalse(WindowPill.takesTouch(true, WIDTH, capsule.left - 20f * D, capsule.centerY(), D));
    }

    @Test
    public void aNarrowWindowKeepsTheCapsuleInside() {
        float narrow = 120f * D;
        WindowPill.Box capsule = WindowPill.expanded(narrow, D);
        assertTrue(capsule.left >= 0f);
        assertTrue(capsule.right <= narrow);
        for (int k = 1; k < 4; k++) {
            assertTrue(WindowPill.glyphCentre(capsule, k) > WindowPill.glyphCentre(capsule, k - 1));
        }
    }

    @Test
    public void thePillSettlesAboutTwoPointSixSecondsAfterTheLastTouch() {
        assertEquals(2600L, WindowPill.SETTLE_MS);
    }
}
