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

    @Test
    public void theStageIsDarkInEveryTheme() {
        // A dark theme stands on its own surface and primary.
        EditSurfaceLook.StageLook dark = EditSurfaceLook.stageLook(true, 0xFF111111, 0xFFEEEEEE,
            0xFFAAAAFF, 0xFF000033, 0xFFEEEEEE, 0xFF222222, 0xFF3333AA);
        assertEquals(0xFF111111, dark.ground);
        assertEquals(0xFFEEEEEE, dark.ink);
        assertEquals(0xFFAAAAFF, dark.accent);
        assertEquals(0xFF000033, dark.onAccent);
        // A light theme stands on its inverse roles: a dark ground, light ink, the pastel accent.
        EditSurfaceLook.StageLook light = EditSurfaceLook.stageLook(false, 0xFFFFFFFF, 0xFF111111,
            0xFF3333AA, 0xFFFFFFFF, 0xFF222222, 0xFFEEEEEE, 0xFFAAAAFF);
        assertEquals(0xFF222222, light.ground);
        assertEquals(0xFFEEEEEE, light.ink);
        assertEquals(0xFFAAAAFF, light.accent);
        assertEquals("the glyph on the accent is the dark ground", 0xFF222222, light.onAccent);
    }
}
