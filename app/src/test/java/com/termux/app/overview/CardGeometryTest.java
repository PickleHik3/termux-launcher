package com.termux.app.overview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class CardGeometryTest {

    private static final float W = 100f;
    private static final float H = 200f;
    private static final float GAP = 4f;

    private static CardFacts.Pane term() {
        return new CardFacts.Pane(false);
    }

    private static List<CardGeometry.PaneBox> tiles(CardFacts.Node root) {
        return CardGeometry.workspace(new CardFacts.Workspace(root, null), W, H, GAP);
    }

    @Test public void onePaneFillsTheCard() {
        List<CardGeometry.PaneBox> boxes = tiles(term());
        assertEquals(1, boxes.size());
        CardGeometry.PaneBox box = boxes.get(0);
        assertEquals(0f, box.left, 0f);
        assertEquals(W, box.right, 0f);
        assertEquals(H, box.bottom, 0f);
    }

    @Test public void sideBySideSplitsByWeightAroundTheGap() {
        List<CardGeometry.PaneBox> boxes = tiles(
            new CardFacts.Split(true, 1f, 3f, term(), term()));
        assertEquals(2, boxes.size());
        assertEquals(0f, boxes.get(0).left, 0f);
        assertEquals((W - GAP) * 0.25f, boxes.get(0).right, 0.001f);
        assertEquals(boxes.get(0).right + GAP, boxes.get(1).left, 0.001f);
        assertEquals(W, boxes.get(1).right, 0.001f);
    }

    @Test public void stackedSplitHalvesTheHeight() {
        List<CardGeometry.PaneBox> boxes = tiles(
            new CardFacts.Split(false, 1f, 1f, term(), term()));
        assertEquals((H - GAP) / 2f, boxes.get(0).bottom, 0.001f);
        assertEquals(boxes.get(0).bottom + GAP, boxes.get(1).top, 0.001f);
        assertEquals(H, boxes.get(1).bottom, 0.001f);
    }

    @Test public void zeroWeightsShareEqually() {
        List<CardGeometry.PaneBox> boxes = tiles(
            new CardFacts.Split(true, 0f, 0f, term(), term()));
        assertEquals((W - GAP) / 2f, boxes.get(0).right, 0.001f);
    }

    @Test public void floatsDrawAfterTilesAtTheirFractions() {
        CardFacts.Workspace facts = new CardFacts.Workspace(term(),
            Collections.singletonList(
                new CardFacts.Floating(term(), 0.5f, 0.25f, 1f, 0.75f)));
        List<CardGeometry.PaneBox> boxes = CardGeometry.workspace(facts, W, H, GAP);
        assertEquals(2, boxes.size());
        assertTrue(boxes.get(1).floating);
        assertEquals(50f, boxes.get(1).left, 0.001f);
        assertEquals(50f, boxes.get(1).top, 0.001f);
        assertEquals(150f, boxes.get(1).bottom, 0.001f);
    }

    @Test public void aPaneWithNoPanesHasNoBoxes() {
        assertTrue(tiles(null).isEmpty());
    }

    @Test
    public void pictureSourceCropsTheCentreToTheCardsProportions() {
        int[] out = new int[4];
        // A tall picture in a square card: the middle square.
        CardGeometry.pictureSource(100, 200, 50f, 50f, out);
        assertTrue(Arrays.equals(new int[] {0, 50, 100, 150}, out));
        // A wide picture in a tall card: the middle column.
        CardGeometry.pictureSource(400, 100, 25f, 100f, out);
        assertTrue(Arrays.equals(new int[] {187, 0, 212, 100}, out));
        // The same proportions: the whole picture.
        CardGeometry.pictureSource(260, 475, 52f, 95f, out);
        assertTrue(Arrays.equals(new int[] {0, 0, 260, 475}, out));
        CardGeometry.pictureSource(0, 10, 5f, 5f, out);
        assertTrue(Arrays.equals(new int[] {0, 0, 0, 0}, out));
    }
}
