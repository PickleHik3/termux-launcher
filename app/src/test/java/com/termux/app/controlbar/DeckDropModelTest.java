package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.dock.DockReorderPolicy;

import org.junit.Test;

/** An icon carried over Trmx's App deck: the gap, the page spill and where a release lands. */
public class DeckDropModelTest {

    private static final float SLOT = 10f;
    private static final long PART = DockReorderPolicy.PART_HOVER_MS;

    private final DeckDropModel model = new DeckDropModel();

    @Test
    public void iconFromOutsidePartsTheRowAfterTheHoverAndLandsUnderTheFinger() {
        model.begin(3, 4, 0, -1);
        model.hover(15f, 0f, SLOT, 0L);
        assertEquals(0, model.shift(2));
        assertTrue(model.tick(PART));
        assertEquals(0, model.shift(1));
        assertEquals(1, model.shift(2));
        assertEquals(2, model.release());
    }

    @Test
    public void releaseBeforeThePartingShowedStillLandsUnderTheFinger() {
        model.begin(3, 4, 0, -1);
        model.hover(5f, 0f, SLOT, 0L);
        assertEquals(1, model.release());
    }

    @Test
    public void aFullPageTakesTheIconInItsLastSlotAndPushesItsLastIconOn() {
        model.begin(8, 4, 0, -1);
        model.hover(39f, 0f, SLOT, 0L);
        model.tick(PART);
        assertEquals(1, model.shift(3));
        assertEquals(3, model.release());
    }

    @Test
    public void anIconNeverOverTheDeckLandsNowhere() {
        model.begin(3, 4, 0, -1);
        assertEquals(-1, model.release());
    }

    @Test
    public void aLiftedPinMovesAlongItsOwnPage() {
        model.begin(4, 4, 0, 0);
        assertTrue(model.isSource(0));
        model.hover(35f, 0f, SLOT, 0L);
        model.tick(PART);
        assertEquals(-1, model.shift(1));
        assertEquals(-1, model.shift(3));
        assertEquals(3, model.release());
    }

    @Test
    public void aLiftedPinLetGoOnItsOwnSlotStays() {
        model.begin(4, 4, 0, 1);
        model.hover(15f, 0f, SLOT, 0L);
        assertEquals(-1, model.release());
    }

    @Test
    public void aLiftedPinCarriedToALaterPageLandsBetweenTheIconsUnderTheFinger() {
        // [0 1 2 3 | 4 5]: 1 goes between 4 and 5, which is index 4 once it has left its slot.
        model.begin(6, 4, 0, 1);
        model.turnTo(1);
        model.hover(5f, 0f, SLOT, 0L);
        assertEquals(4, model.release());
    }

    @Test
    public void aLiftedPinCarriedToAnEarlierFullPageTakesTheSlotUnderTheFinger() {
        model.begin(6, 4, 1, 5);
        model.turnTo(0);
        model.hover(5f, 0f, SLOT, 0L);
        assertEquals(1, model.release());
    }

    @Test
    public void restsAtTheEndsTurnPagesOnlyWhereThereIsOne() {
        model.begin(8, 4, 0, -1);
        assertEquals(1, model.edgeDirection(95f, 0f, 100f, 10f));
        assertEquals(0, model.edgeDirection(5f, 0f, 100f, 10f));
        model.turnTo(1);
        assertEquals(-1, model.edgeDirection(5f, 0f, 100f, 10f));
        assertEquals(0, model.edgeDirection(95f, 0f, 100f, 10f));
    }

    @Test
    public void iconsOnOtherPagesNeverMove() {
        model.begin(8, 4, 0, -1);
        model.hover(5f, 0f, SLOT, 0L);
        model.tick(PART);
        assertEquals(0, model.shift(5));
    }

    @Test
    public void anEndedCarryPartsNothing() {
        model.begin(4, 4, 0, 0);
        model.hover(35f, 0f, SLOT, 0L);
        model.tick(PART);
        model.end();
        assertFalse(model.active());
        assertEquals(0, model.shift(1));
        assertFalse(model.isSource(0));
        assertEquals(-1, model.release());
    }

    @Test
    public void aRestOnTheMiddleOfAPinArmsItAndTheReleaseMakesAFolder() {
        model.begin(3, 4, 0, -1, new boolean[]{true, true, true});
        model.hover(15f, 0f, SLOT, 0L);
        assertEquals(-1, model.armed());
        model.tick(DockReorderPolicy.FOLDER_REST_MS);
        assertEquals(1, model.armed());
        assertEquals(0, model.shift(2));
        assertEquals(-1, model.release());
        assertEquals(1, model.mergeTarget());
    }

    @Test
    public void aPinThatTakesNoFolderPartsInstead() {
        model.begin(3, 4, 0, -1, new boolean[]{true, false, true});
        model.hover(15f, 0f, SLOT, 0L);
        model.tick(DockReorderPolicy.FOLDER_REST_MS);
        assertEquals(-1, model.armed());
        assertEquals(2, model.release());
        assertEquals(-1, model.mergeTarget());
    }

    @Test
    public void aLiftedPinNeverMergesIntoItselfAndMergesOnAnotherPage() {
        // Five pins, four a page; pin 0 lifted, page 1 in view: its one pin is index 4.
        model.begin(5, 4, 1, 0, new boolean[]{true, true, true, true, true});
        model.hover(5f, 0f, SLOT, 0L);
        model.tick(DockReorderPolicy.FOLDER_REST_MS);
        assertEquals(4, model.armed());
        assertEquals(-1, model.release());
        assertEquals(4, model.mergeTarget());
        model.begin(3, 4, 0, 0, new boolean[]{true, true, true});
        model.hover(5f, 0f, SLOT, 0L);
        model.tick(DockReorderPolicy.FOLDER_REST_MS);
        assertEquals(-1, model.armed());
    }

    /** A folder carried in from Home (no pin takes it: folders don't nest) parts the row instead. */
    @Test
    public void aCarriedFolderArmsNoPinAndPartsTheRow() {
        model.begin(3, 4, 0, -1, null);
        model.hover(15f, 0f, SLOT, 0L);
        model.tick(DockReorderPolicy.FOLDER_REST_MS);
        assertEquals(-1, model.armed());
        assertTrue(model.release() >= 0);
        assertEquals(-1, model.mergeTarget());
    }

    /** A deck of two rows of four: a carried app over the second row's second slot lands there, parting that row. */
    @Test
    public void hoverSlotOnTheSecondRowInsertsThere() {
        model.begin(8, 8, 0, -1);
        model.hoverSlot(5, 0.2f, 0L);
        assertTrue(model.tick(PART));
        assertEquals("the first row keeps its places", 0, model.shift(3));
        assertEquals(0, model.shift(4));
        assertEquals(1, model.shift(5));
        assertEquals(5, model.release());
    }

    /** Past the first row's last target is the second row's first slot. */
    @Test
    public void hoverSlotPastARowsEndInsertsAtTheNextRowsStart() {
        model.begin(8, 8, 0, -1);
        model.hoverSlot(4, 0f, 0L);
        model.tick(PART);
        assertEquals(0, model.shift(3));
        assertEquals(1, model.shift(4));
        assertEquals(4, model.release());
    }
}
