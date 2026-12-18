package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;

import com.termux.app.look.TrmxGlass;

import org.junit.Test;

/**
 * A search result reads over any wallpaper: under a see-through sheet (Prism, Clear) its row wears
 * just enough more of the sheet's glass to stand at the sheets' legible floor, the glass the
 * command palette reads on; on a sheet already that thick it adds nothing.
 */
public class AppDrawerResultVeilTest {

    private static final float FLOOR = TrmxGlass.SHEETS_OPACITY_FLOOR_PERCENT / 100f;

    /** The sheet and the row's veil laid over each other, as the eye sees them. */
    private static float together(float sheet, float veil) {
        return 1f - (1f - sheet) * (1f - veil);
    }

    @Test
    public void underPrismTheRowStandsAtTheFloor() {
        assertEquals(FLOOR, together(0f, AppDrawerResultVeil.alphaFor(0f)), 0.001f);
    }

    @Test
    public void underClearTheRowAddsOnlyWhatTheSheetLacks() {
        float veil = AppDrawerResultVeil.alphaFor(0.08f);
        assertEquals(FLOOR, together(0.08f, veil), 0.001f);
    }

    @Test
    public void aSheetAtOrPastTheFloorAddsNothing() {
        assertEquals(0f, AppDrawerResultVeil.alphaFor(FLOOR), 0f);
        assertEquals(0f, AppDrawerResultVeil.alphaFor(1f), 0f);
    }
}
