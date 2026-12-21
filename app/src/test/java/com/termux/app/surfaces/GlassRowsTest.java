package com.termux.app.surfaces;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.surfaces.EditorRows.Row;
import com.termux.shared.termux.settings.preferences.FrostStops;
import com.termux.shared.termux.settings.preferences.LookGrid;

import org.junit.Test;

/** The one glass row set, the rows that edit the chips' cell, and a Look at one cell. */
public class GlassRowsTest {

    @Test
    public void theCellRowsAreTheGridsProperties() {
        assertEquals(LookGrid.Property.SHINE, GlassRows.cellProperty(Row.SHINE));
        assertEquals(LookGrid.Property.DEPTH, GlassRows.cellProperty(Row.DEPTH));
        assertEquals("Colour has an element column", LookGrid.Property.TINT_HUE,
            GlassRows.cellProperty(Row.TINT_HUE));
        assertNull("Opacity goes through the surface properties",
            GlassRows.cellProperty(Row.OPACITY));
    }

    /** The realistic slab reads as Depth's default position on the card, as in the editor. */
    @Test
    public void theRealisticSlabReadsAsTheDefaultDepth() {
        int realistic = GlassEdgeControls.bendForDepth(com.termux.shared.termux.settings.preferences.GlassMaterial.DEPTH_DEFAULT);
        assertEquals(com.termux.shared.termux.settings.preferences.GlassMaterial.DEPTH_DEFAULT, GlassRows.toRow(Row.DEPTH, realistic));
    }

    @Test
    public void depthRoundTripsThroughItsBend() {
        for (int depth = GlassEdgeControls.MIN; depth <= GlassEdgeControls.MAX; depth++) {
            int bend = GlassRows.toCell(Row.DEPTH, depth);
            assertEquals(bend, GlassRows.toCell(Row.DEPTH, GlassRows.toRow(Row.DEPTH, bend)));
        }
    }

    @Test
    public void aLookWritesItsFrostOpacityAndTintAndIsReadBack() {
        // One owner: the shipped Looks on dark glass, as SurfacePresets answers them.
        for (int stop = 0; stop < AppearanceLooks.CUSTOM_STOP; stop++) {
            SurfacePresets.ShippedLook shipped = SurfacePresets.shippedLook(stop);
            assertNotNull(stop + ": a shipped Look", shipped);
            int[] cell = GlassRows.lookCell(stop);
            assertEquals(stop + ": its Frost stop", shipped.frostStop, cell[0]);
            assertEquals(stop + ": its opacity", shipped.opacity, cell[1]);
            assertEquals(stop + ": its tint", shipped.tint, cell[2]);
            assertEquals(stop, GlassRows.lookStopFor(cell[0], cell[1], cell[2]));
        }
        assertNull("Custom writes nothing", GlassRows.lookCell(AppearanceLooks.CUSTOM_STOP));
        assertEquals("a cell off every Look reads Custom", AppearanceLooks.CUSTOM_STOP,
            GlassRows.lookStopFor(5, 61, 0));
    }

    @Test
    public void aPickerOptionIsEightyDpWideAtLeast() {
        assertEquals(80, com.termux.app.surfaces.rows.PreviewTilesRow.tileWidth(80, 20, 6, 4));
        assertTrue(com.termux.app.surfaces.rows.PreviewTilesRow.tileWidth(80, 90, 6, 4) > 80);
    }

    @Test
    public void pictureGridLinesAreBalanced() {
        // A phone card: room for five 64dp tiles 8dp apart (379 px at 1x).
        assertEquals(3, com.termux.app.surfaces.rows.PreviewTilesRow.columns(379, 64, 8, 6));
        assertEquals(4, com.termux.app.surfaces.rows.PreviewTilesRow.columns(379, 64, 8, 7));
        assertEquals(5, com.termux.app.surfaces.rows.PreviewTilesRow.columns(379, 64, 8, 5));
        assertEquals(4, com.termux.app.surfaces.rows.PreviewTilesRow.columns(379, 64, 8, 4));
        // Large text: three fit, so seven is 3 + 3 + 1 at worst, never wider than the fit.
        assertEquals(3, com.termux.app.surfaces.rows.PreviewTilesRow.columns(379, 120, 8, 7));
        assertEquals(1, com.termux.app.surfaces.rows.PreviewTilesRow.columns(60, 120, 8, 5));
    }

    @Test
    public void vibrancyIsTheWhereChipsAllGlassWhateverWhatNames() {
        assertTrue("Depth and Shine are app-wide", GlassRows.allGlassOnly(Row.DEPTH));
        assertTrue(GlassRows.allGlassOnly(Row.SHINE));
        assertFalse(GlassRows.allGlassOnly(Row.OPACITY));
        EditorChips dock = new EditorChips(LookGrid.Element.DOCK);
        LookGrid.Key shine = dock.cell(GlassRows.cellProperty(Row.SHINE));
        assertNull(shine.element);
        assertEquals(LookGrid.NO_PAGE, shine.page);
    }

}
