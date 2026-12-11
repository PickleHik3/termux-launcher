package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** The doors' card names (#442): a card's name opens it, the rest open edit mode at rest. */
public class EditModeDoorTest {

    @Test
    public void aCardsNameOpensThatCard() {
        assertEquals(EditModeController.Card.HOME, EditModeDoor.cardOf("HOME"));
        assertEquals(EditModeController.Card.BAR, EditModeDoor.cardOf("BAR"));
    }

    @Test
    public void restOpensAtRestAndTheWindowsDoorOpensTheWindowsCard() {
        assertNull(EditModeDoor.cardOf(EditModeDoor.AT_REST));
        assertEquals(EditModeController.Card.WINDOWS, EditModeDoor.cardOf(EditModeDoor.WINDOWS));
    }

    @Test
    public void aSearchHitCarriesTheCardName() {
        String screen = EditModeDoor.screenOf(EditModeDoor.WINDOWS);
        assertEquals(true, EditModeDoor.isDoor(screen));
        assertEquals(EditModeDoor.WINDOWS, EditModeDoor.extraOf(screen));
    }

    /** A door at rest opens Global from Home and the Workspace's card from a Workspace (2026-12-11). */
    @Test
    public void aDoorAtRestOpensGlobalFromHomeAndTheWorkspaceFromAWorkspace() {
        assertEquals(com.termux.app.things.ThingIds.GLOBAL, EditModeDoor.thingAtRest(true));
        assertEquals(com.termux.app.things.ThingIds.WORKSPACE, EditModeDoor.thingAtRest(false));
    }

    /** One edit mode: every door names a thing; the earlier card names still open their thing. */
    @Test
    public void everyDoorNamesAThing() {
        assertNull("at rest: nothing selected", EditModeDoor.thingOf(EditModeDoor.AT_REST));
        assertNull(EditModeDoor.thingOf((String) null));
        assertEquals(com.termux.app.things.ThingIds.WORKSPACE, EditModeDoor.thingOf(EditModeDoor.WINDOWS));
        assertEquals(com.termux.app.things.ThingIds.DOCK, EditModeDoor.thingOf("BAR"));
        assertEquals(com.termux.app.things.ThingIds.WALLPAPER, EditModeDoor.thingOf("WALLPAPER"));
        assertEquals("a thing id passes as it is", "widget:3", EditModeDoor.thingOf("widget:3"));
        for (EditModeController.Card card : EditModeController.Card.values()) {
            assertEquals(card, EditModeDoor.cardOfThing(EditModeDoor.thingOf(card)));
            assertEquals("a carried thing id opens the same card", card,
                EditModeDoor.cardOf(EditModeDoor.thingOf(card)));
        }
        assertNull(EditModeDoor.cardOfThing("widget:3"));
    }
}
