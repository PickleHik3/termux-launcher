package com.termux.app.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.paging.PageTickStrip;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * The Glass tray's geometry against the plain dock's: the tray moves the page dashes out of the
 * icons' air to stand above the slab and leaves the air equal on both sides; the plain dock, which
 * inputs that name no surface get, is exactly what it was for every input. Every page's dock wears
 * its Dock design's spec (#93), so no design maps to the plain dock.
 */
public class DockSurfaceSpecLayoutTest {

    private static final float DENSITY = 2.75f;
    private static final int BASE_TOOLBAR_PX = 103;

    private static DockLayoutPolicy.DockInputs.Builder inputs(boolean capsule, boolean alone,
                                                             boolean nextToCanvas, float preset) {
        return DockLayoutPolicy.DockInputs.builder()
            .capsule(capsule)
            .appsRowAlone(alone)
            .appsRowNextToCanvas(nextToCanvas)
            .density(DENSITY)
            .barHeightScale(preset)
            .configuredCornerRadiusDp(-1)
            .appsRowEnabledPref(true)
            .azRowEnabledPref(!alone)
            .baseToolbarHeightPx(BASE_TOOLBAR_PX);
    }

    /**
     * Every public number of two layouts, field by field, the spec itself aside, and any
     * {@code designOwn} field the design decides by its nature.
     */
    private static void assertSameGeometry(String what, DockLayout expected, DockLayout actual,
                                           String... designOwn)
        throws IllegalAccessException {
        java.util.List<String> skipped = java.util.Arrays.asList(designOwn);
        for (Field field : DockLayout.class.getFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.getName().equals("surface")
                || skipped.contains(field.getName())) continue;
            assertEquals(what + " " + field.getName(), field.get(expected), field.get(actual));
        }
        assertEquals(what, expected.appsRowViewBandPx(), actual.appsRowViewBandPx());
        assertEquals(what, expected.appsRowPaddingBesideTicksPx(), actual.appsRowPaddingBesideTicksPx());
        assertEquals(what, expected.combinedHeight(BASE_TOOLBAR_PX, true),
            actual.combinedHeight(BASE_TOOLBAR_PX, true));
    }

    @Test
    public void thePlainDockIsTheDockAsItWasForEveryInput() throws IllegalAccessException {
        for (boolean capsule : new boolean[] {false, true}) {
            for (boolean alone : new boolean[] {false, true}) {
                for (boolean next : new boolean[] {false, true}) {
                    for (int preset = 0; preset < DockLayoutPolicy.sizePresetCount(); preset++) {
                        float scale = DockLayoutPolicy.sizePreset(preset);
                        DockLayout before = DockLayoutPolicy.compute(
                            inputs(capsule, alone, next, scale).build());
                        DockLayout plain = DockLayoutPolicy.compute(
                            inputs(capsule, alone, next, scale).surface(DockSurfaceSpec.PLAIN).build());
                        assertSameGeometry("capsule=" + capsule + " alone=" + alone + " next=" + next
                            + " preset=" + preset, before, plain);
                        assertSame(DockSurfaceSpec.PLAIN, plain.surface);
                        assertEquals(0, plain.slabTopInsetPx);
                    }
                }
            }
        }
    }

    @Test
    public void noDesignIsThePlainDock() {
        for (DockStyle style : DockStyle.values())
            assertNotSame(style.name(), DockSurfaceSpec.PLAIN, DockSurfaceSpec.forStyle(style));
        assertSame(DockSurfaceSpec.GLASS_TRAY, DockSurfaceSpec.forStyle(DockStyle.GLASS_TRAY));
        assertFalse(DockSurfaceSpec.PLAIN.wearsGlassFeatures());
        assertFalse(DockSurfaceSpec.PLAIN.dashesAboveSlab);
        assertFalse(DockSurfaceSpec.PLAIN.contactShadow);
        assertTrue(DockSurfaceSpec.GLASS_TRAY.wearsGlassFeatures());
    }

    @Test
    public void eachDesignHasItsSpec() {
        assertSame(DockSurfaceSpec.GLASS_TRAY, DockSurfaceSpec.forStyle(DockStyle.GLASS_TRAY));
        assertSame(DockSurfaceSpec.GLASS_TRAY, DockSurfaceSpec.forStyle(null));
        assertTrue(DockSurfaceSpec.GLASS_TRAY.contactShadow);
    }

    /** The Prompt line is the Search field now (#96): a stray stored one draws the tray. */
    @Test
    public void aStrayPromptLineDrawsTheTray() {
        assertSame(DockSurfaceSpec.GLASS_TRAY, DockSurfaceSpec.forStyle(DockStyle.PROMPT_LINE));
    }

    /** The Taskbar is the Drawer tile now (#97), a toggle beside any design: a stray stored one draws the tray. */
    @Test
    public void aStrayTaskbarDrawsTheTray() {
        assertSame(DockSurfaceSpec.GLASS_TRAY, DockSurfaceSpec.forStyle(DockStyle.TASKBAR));
    }


    @Test
    public void theTrayKeepsEqualAirAboveAndBelowTheIcons() {
        for (boolean capsule : new boolean[] {false, true}) {
            for (boolean alone : new boolean[] {false, true}) {
                for (int preset = 0; preset < DockLayoutPolicy.sizePresetCount(); preset++) {
                    DockLayout tray = DockLayoutPolicy.compute(inputs(capsule, alone, true,
                        DockLayoutPolicy.sizePreset(preset)).surface(DockSurfaceSpec.GLASS_TRAY).build());
                    String what = "capsule=" + capsule + " alone=" + alone + " preset=" + preset;
                    // The row's own view keeps this above its icons (the ticks lead the row) ...
                    int above = tray.appsRowPaddingBesideTicksPx();
                    // ... and this below them.
                    int below = tray.appsBottomPaddingPx;
                    assertEquals(what, below, above);
                    assertTrue(what, above > 0);
                    // The row's view is the icon and that air, nothing else: the slab.
                    assertEquals(what, tray.appsRowIconPx + above + below, tray.appsBarHeightPx);
                    // The dashes' band stands above it, and the glass starts below the band.
                    assertEquals(what, tray.appsRowStripBandPx, tray.slabTopInsetPx);
                    assertEquals(what, tray.appsRowStripBandPx, tray.indicatorBandHeightPx);
                    assertEquals(what, tray.appsBarHeightPx + tray.slabTopInsetPx, tray.appsRowBandPx);
                    assertEquals(what, tray.appsRowIconPx, tray.appsRowBandHintPx);
                }
            }
        }
    }

    @Test
    public void theTrayDrawsTheSameIconAsThePlainDock() {
        for (boolean alone : new boolean[] {false, true}) {
            for (int preset = 0; preset < DockLayoutPolicy.sizePresetCount(); preset++) {
                float scale = DockLayoutPolicy.sizePreset(preset);
                DockLayout plain = DockLayoutPolicy.compute(inputs(true, alone, true, scale).build());
                DockLayout tray = DockLayoutPolicy.compute(inputs(true, alone, true, scale)
                    .surface(DockSurfaceSpec.GLASS_TRAY).build());
                assertEquals(plain.appsRowIconPx, tray.appsRowIconPx);
                assertEquals(plain.iconScale, tray.iconScale, 0f);
                // The stack grows by the air the dashes no longer stand in, and the capsules' air
                // over the slab, and nothing else.
                assertEquals(plain.appsRowBandPx + (tray.appsBottomPaddingPx
                        + tray.appsRowStripBandPx - plain.appsRowTickSideAirPx),
                    tray.appsRowBandPx);
            }
        }
    }

    @Test
    public void theDashesKeepTheirAirOverTheSlabOnEveryKind() {
        // The capsules are centred in their band, so the band's own air under them plus what the
        // slab starts below the band is the gap to the slab's top edge . It is PageTickStrip.SURFACE_AIR_DP on every surface,
        // with and without a lone row, to the pixel.
        DockSurfaceSpec[] kinds = {DockSurfaceSpec.GLASS_TRAY};
        for (DockSurfaceSpec kind : kinds) {
            for (boolean alone : new boolean[] {false, true}) {
                DockLayout l = DockLayoutPolicy.compute(inputs(true, alone, true,
                    DockLayoutPolicy.sizePreset(2)).surface(kind).build());
                // Centred in the band less its foot air, then the foot air to the slab's edge.
                float below = PageTickStrip.edgeGapPx(
                    l.appsRowStripBandPx - l.appsRowStripAirPx, DENSITY) + l.appsRowStripAirPx;
                assertEquals(kind.name + " alone=" + alone + ": " + below / DENSITY + "dp",
                    PageTickStrip.SURFACE_AIR_DP * DENSITY, below, 1f);
                assertTrue(kind.name + " alone=" + alone,
                    below >= PageTickStrip.SURFACE_AIR_DP * DENSITY - 1f);
            }
        }
    }

    @Test
    public void whereTheTicksStandUnderTheIconsTheTrayIsThePlainDock() throws IllegalAccessException {
        // Not the band next to the canvas: the ticks stand on the row's outer side, under the
        // icons, and there is no slab top to float them over.
        DockLayout plain = DockLayoutPolicy.compute(inputs(true, false, false, 2.18f).build());
        DockLayout tray = DockLayoutPolicy.compute(inputs(true, false, false, 2.18f)
            .surface(DockSurfaceSpec.GLASS_TRAY).build());
        assertSameGeometry("outer ticks", plain, tray);
        // A rail carries its ticks in a column of its own.
        DockLayout railPlain = DockLayoutPolicy.compute(inputs(true, true, true, 2.18f)
            .appsRowOnEdge(true).appsOnRail(true).appsRowPageStripShown(false).build());
        DockLayout railTray = DockLayoutPolicy.compute(inputs(true, true, true, 2.18f)
            .appsRowOnEdge(true).appsOnRail(true).appsRowPageStripShown(false)
            .surface(DockSurfaceSpec.GLASS_TRAY).build());
        assertSameGeometry("rail", railPlain, railTray);
        assertEquals(0, railTray.slabTopInsetPx);
    }
}
