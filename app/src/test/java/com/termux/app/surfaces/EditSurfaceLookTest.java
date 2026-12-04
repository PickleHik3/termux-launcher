package com.termux.app.surfaces;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.termux.app.surfaces.EditSurfaceLook.Fill;
import com.termux.app.surfaces.EditSurfaceLook.Role;

/** The role to look decision of {@link EditSurfaceLook}: the pure part. */
public class EditSurfaceLookTest {

    @Test
    public void aSheetWearsGlassWhenTheHostGivesAndTheSolidFillOtherwise() {
        assertEquals(Fill.GLASS, EditSurfaceLook.fill(Role.SHEET, true));
        assertEquals(Fill.SOLID_SHEET, EditSurfaceLook.fill(Role.SHEET, false));
    }

    @Test
    public void raisedIsAlwaysThePhysicalSurfaceAndStrokesNeverFill() {
        for (boolean glass : new boolean[] {true, false}) {
            assertEquals(Fill.PHYSICAL, EditSurfaceLook.fill(Role.RAISED, glass));
            assertEquals(Fill.STROKE, EditSurfaceLook.fill(Role.STROKE, glass));
        }
    }

    @Test
    public void onlyTheSolidSheetInADarkThemeIsOutlined() {
        assertTrue(EditSurfaceLook.sheetOutlined(Fill.SOLID_SHEET, true));
        assertFalse(EditSurfaceLook.sheetOutlined(Fill.SOLID_SHEET, false));
        assertFalse(EditSurfaceLook.sheetOutlined(Fill.GLASS, true));
    }

    @Test
    public void aLitPillIsTheAccentAndAPlainOneTheRaisedFill() {
        assertEquals(0xFF112233, EditSurfaceLook.pillFill(true, 0xFF112233, 0xFF445566));
        assertEquals(0xFF445566, EditSurfaceLook.pillFill(false, 0xFF112233, 0xFF445566));
    }

    @Test
    public void aChosenRingIsTintedAndThickerThanARestingOne() {
        assertEquals(EditSurfaceLook.RING_FILL_ALPHA, EditSurfaceLook.ringFillAlpha(true));
        assertEquals(0, EditSurfaceLook.ringFillAlpha(false));
        assertTrue(EditSurfaceLook.ringStrokeDp(true) > EditSurfaceLook.ringStrokeDp(false));
    }

    @Test
    public void withAlphaKeepsTheColourAndReplacesTheAlpha() {
        assertEquals(0x40ABCDEF, EditSurfaceLook.withAlpha(0xFFABCDEF, 0x40));
    }
}
