package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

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

    @Test public void shaderDoorRaisesThePickerUnderTerlAndTheOldPathOff() {
        assertEquals(WallpaperDoorPlan.Action.CARD_AND_CHANGE,
            WallpaperDoorPlan.of(true, WallpaperDoorPlan.SHADER_DOOR_PICKS_PICTURE));
        assertEquals(WallpaperDoorPlan.Action.PICKER,
            WallpaperDoorPlan.of(false, WallpaperDoorPlan.SHADER_DOOR_PICKS_PICTURE));
    }

    @Test public void everyPickerDoorStartsChangeUnderTerlAndOtherDoorsOnlyOpenTheCard() {
        for (com.termux.app.surfaces.EditorDoor door : com.termux.app.surfaces.EditorDoor.values()) {
            boolean picks = door.opensWallpaperPicker();
            assertEquals(door.name(), picks ? WallpaperDoorPlan.Action.CARD_AND_CHANGE
                : WallpaperDoorPlan.Action.CARD, WallpaperDoorPlan.of(true, picks));
            assertEquals(door.name(), WallpaperDoorPlan.Action.PICKER,
                WallpaperDoorPlan.of(false, picks));
        }
        assertTrue(com.termux.app.surfaces.EditorDoor.HOME_SHEET_WALLPAPER.opensWallpaperPicker());
        assertTrue(com.termux.app.surfaces.EditorDoor.TERMINAL_SHEET_WALLPAPER.opensWallpaperPicker());
        assertTrue(com.termux.app.surfaces.EditorDoor.LAUNCHERCTL_WALLPAPER.opensWallpaperPicker());
    }
}
