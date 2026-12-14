package com.termux.app.chrome.surface;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The physical surface (#484): a solid tonal fill, a lit top edge and a real two-layer shadow,
 * never see-through, in light, dark, Black, Material You and scheme palettes alike.
 */
public class PhysicalSurfaceTest {

    private static final int DARK_CONTAINER = 0xFF1C2733;
    private static final int DARK_HIGH = 0xFF263442;
    private static final int PRIMARY = 0xFF9BD4FA;

    private static PhysicalSurface.Palette dark(boolean black) {
        return new PhysicalSurface.Palette(DARK_CONTAINER, DARK_HIGH, 0xFFEEF4F9, PRIMARY, true, black);
    }

    private static PhysicalSurface.Palette light() {
        return new PhysicalSurface.Palette(0xFFF0EDF4, 0xFFEAE7EF, 0xFF1B1B1F, 0xFF3B5BA9, false, false);
    }

    private static int alpha(int color) {
        return color >>> 24;
    }

    @Test public void theFillIsAlwaysOpaqueWhateverThePaletteGives() {
        // A palette role with alpha (a translucent override, a wallpaper-derived tone) still fills solid.
        PhysicalSurface.Palette seeThrough = new PhysicalSurface.Palette(0x801C2733, 0x40263442,
            0xFFEEF4F9, PRIMARY, true, false);
        for (PhysicalSurface.Level level : PhysicalSurface.Level.values()) {
            assertEquals(0xFF, alpha(PhysicalSurface.of(seeThrough, level).fill));
            assertEquals(0xFF, alpha(PhysicalSurface.of(light(), level).fill));
            assertEquals(0xFF, alpha(PhysicalSurface.of(dark(true), level).fill));
        }
        assertEquals(0xFF263442, PhysicalSurface.of(seeThrough, PhysicalSurface.Level.RAISED).fill);
    }

    @Test public void raisedTakesTheHighContainerAndBaseTheContainer() {
        assertEquals(DARK_HIGH, PhysicalSurface.of(dark(false), PhysicalSurface.Level.RAISED).fill);
        assertEquals(DARK_CONTAINER, PhysicalSurface.of(dark(false), PhysicalSurface.Level.BASE).fill);
    }

    @Test public void darkWearsAFaintWhiteLitEdgeOverStrongShadows() {
        PhysicalSurface.Spec spec = PhysicalSurface.of(dark(false), PhysicalSurface.Level.RAISED);
        assertEquals(0x1AFFFFFF, spec.edge);
        assertEquals(0x0DFFFFFF, spec.rim);
        assertEquals("the contact shadow", 0x73000000, spec.near.color);
        assertEquals(1f, spec.near.offsetYDp, 0f);
        assertEquals(2f, spec.near.blurDp, 0f);
        assertEquals("the wide shadow", 0x57000000, spec.far.color);
        assertEquals(8f, spec.far.offsetYDp, 0f);
        assertEquals(18f, spec.far.blurDp, 0f);
        assertEquals(2f, spec.far.spreadDp, 0f);
    }

    @Test public void blackLiftsTheEdgeAndRimSoTheShapeReadsOnBlack() {
        PhysicalSurface.Spec black = PhysicalSurface.of(dark(true), PhysicalSurface.Level.RAISED);
        PhysicalSurface.Spec dark = PhysicalSurface.of(dark(false), PhysicalSurface.Level.RAISED);
        assertTrue(alpha(black.edge) > alpha(dark.edge));
        assertTrue(alpha(black.rim) > alpha(dark.rim));
        assertEquals("Black never applies over a light palette",
            PhysicalSurface.of(light(), PhysicalSurface.Level.RAISED).edge,
            PhysicalSurface.of(new PhysicalSurface.Palette(0xFFF0EDF4, 0xFFEAE7EF, 0xFF1B1B1F,
                0xFF3B5BA9, false, true), PhysicalSurface.Level.RAISED).edge);
    }

    @Test public void lightWearsABrightEdgeADarkRimAndSofterShadows() {
        PhysicalSurface.Spec light = PhysicalSurface.of(light(), PhysicalSurface.Level.RAISED);
        PhysicalSurface.Spec dark = PhysicalSurface.of(dark(false), PhysicalSurface.Level.RAISED);
        assertEquals(0xFFFFFF, light.edge & 0xFFFFFF);
        assertTrue(alpha(light.edge) > alpha(dark.edge));
        assertEquals("a dark hairline rim", 0, light.rim & 0xFFFFFF);
        assertTrue(alpha(light.near.color) < alpha(dark.near.color));
        assertTrue(alpha(light.far.color) < alpha(dark.far.color));
    }

    @Test public void thePressedRowWearsTheAccentAsAStateLayer() {
        PhysicalSurface.Spec dark = PhysicalSurface.of(dark(false), PhysicalSurface.Level.RAISED);
        assertEquals(PRIMARY & 0xFFFFFF, dark.pressed & 0xFFFFFF);
        assertEquals("16% as on the board", 0x29, alpha(dark.pressed));
        PhysicalSurface.Spec light = PhysicalSurface.of(light(), PhysicalSurface.Level.RAISED);
        assertEquals(0x3B5BA9, light.pressed & 0xFFFFFF);
        assertTrue(alpha(light.pressed) > 0 && alpha(light.pressed) < 0x40);
    }

    @Test public void theDividerAndInkComeFromOnSurface() {
        PhysicalSurface.Spec spec = PhysicalSurface.of(dark(false), PhysicalSurface.Level.RAISED);
        assertEquals(0xFFEEF4F9, spec.ink);
        assertEquals(0xEEF4F9, spec.divider & 0xFFFFFF);
        assertTrue(alpha(spec.divider) < 0x40);
    }

    @Test public void theShadowInsetsHoldTheWideShadowsReach() {
        // The wide layer (0 8 18 2) reaches 20 dp past the sides, 12 dp above and 28 dp below.
        assertArrayEquals(new float[] {20f, 12f, 20f, 28f},
            PhysicalSurface.of(dark(false), PhysicalSurface.Level.RAISED).shadowInsets(), 0f);
    }
}
