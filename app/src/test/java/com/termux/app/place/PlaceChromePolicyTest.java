package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import com.termux.app.place.PlaceLayout.Edge;
import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.app.place.PlaceLayout.KeyboardMode;
import com.termux.app.place.PlaceLayout.RowPlacement;

import org.junit.Test;

/** What the dock draws for one arrangement — the derivation the chrome spec is built from. */
public class PlaceChromePolicyTest {

    private static PlaceLayout layout(RowPlacement appsRow, boolean azRowShown) {
        return layout(appsRow, azRowShown, Edge.BOTTOM);
    }

    private static PlaceLayout layout(RowPlacement appsRow, boolean azRowShown, Edge azBarEdge) {
        return new PlaceLayout(Edge.TOP, appsRow, azRowShown, azBarEdge,
            KeyboardMode.RESIZE, KeyboardForm.DOCKED, 4, 5);
    }

    @Test
    public void theLettersStandOnTheirOwnStoredEdge() {
        PlaceLayout apart = layout(RowPlacement.BOTTOM, true, Edge.LEFT);
        assertEquals(Edge.LEFT, PlaceChromePolicy.azBarEdge(apart));

        for (Edge edge : Edge.values()) {
            PlaceLayout standalone = layout(RowPlacement.HIDDEN, true, edge);
            assertEquals(edge, PlaceChromePolicy.azBarEdge(standalone));
        }

        // The switch off: there is no index to place.
        PlaceLayout off = layout(RowPlacement.BOTTOM, false, Edge.BOTTOM);
        assertFalse(PlaceChromePolicy.azRowShown(off));
    }

}
