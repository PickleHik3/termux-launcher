package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;

import com.termux.app.surfaces.EditorCard;

import org.junit.Test;

public class AppearanceDoorMapTest {

    @Test public void eachCardLeadsToItsEditModeCard() {
        assertEquals(EditModeController.Card.GLOBAL, AppearanceDoorMap.cardFor(EditorCard.APPEARANCE));
        assertEquals(EditModeController.Card.BAR, AppearanceDoorMap.cardFor(EditorCard.DOCK));
        assertEquals(EditModeController.Card.BAR, AppearanceDoorMap.cardFor(EditorCard.STATUS));
        assertEquals(EditModeController.Card.KEYBOARD, AppearanceDoorMap.cardFor(EditorCard.KEYBOARD));
        assertEquals(EditModeController.Card.WINDOWS, AppearanceDoorMap.cardFor(EditorCard.TERMINAL));
    }

    @Test public void homeLeadsToTheHomeCardAndNoCardOpensGlobal() {
        assertEquals(EditModeController.Card.HOME, AppearanceDoorMap.cardFor(EditorCard.HOME));
        assertEquals(EditModeController.Card.GLOBAL, AppearanceDoorMap.cardFor(null));
    }
}
