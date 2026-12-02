package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WallpaperDoorPlanTest {

    @Test public void terlOffIsAlwaysThePicker() {
        assertEquals(WallpaperDoorPlan.Action.PICKER, WallpaperDoorPlan.of(false, true));
        assertEquals(WallpaperDoorPlan.Action.PICKER, WallpaperDoorPlan.of(false, false));
    }

    @Test public void terlOnOpensTheCardAndAPickerDoorAlsoStartsChange() {
        assertEquals(WallpaperDoorPlan.Action.CARD_AND_CHANGE, WallpaperDoorPlan.of(true, true));
        assertEquals(WallpaperDoorPlan.Action.CARD, WallpaperDoorPlan.of(true, false));
    }
}
