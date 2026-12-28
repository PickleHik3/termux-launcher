package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.KeyboardMove;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** The fold during the keyboard's move (#490) reads the move's own keyboard top. */
public class KeyboardMoveFoldParityTest {

    private static final float EPS = 1e-3f;

    /**
     * Parity: the fold read at the move's end is the fold of the keyboard-up rest; its tabs stand
     * in the bar's row (decision 7), which rides the keyboard itself.
     */
    @Test
    public void theFoldTheMoveShowsIsTheUpRests() {
        float density = 2f;
        float width = 800f;
        float down = 1600f;
        float up = 1000f;
        float gap = 16f;
        ScrollingLayoutPolicy.Layout layout = twoPanes(width, down, gap);
        KeyboardFold.Arranged rest = KeyboardFold.arrange(KeyboardFold.Mode.FOLD, layout, 1L, 0f, width, down,
            up, gap, density);
        KeyboardFold.Arranged moving = KeyboardFold.arrange(KeyboardFold.Mode.FOLD, layout, 1L, 0f, width, down,
            KeyboardMove.roomBottomPx(down, down - up, 0f, down - up), gap, density);
        assertNotNull(rest);
        assertNotNull(moving);
        assertTrue(moving.folded());
        assertEquals(rest.tabs, moving.tabs);
        assertEquals(rest.layout.placements.get(0).bottom, moving.layout.placements.get(0).bottom, EPS);
    }

    /** Shortening at the move's endpoint is the keyboard-up rest: same bounds, nothing covered or folded. */
    @Test
    public void theShorteningTheMoveShowsIsTheUpRests() {
        float width = 800f;
        float down = 1600f;
        float up = 1000f;
        float gap = 16f;
        List<ScrollingLayoutPolicy.Placement> placements = new ArrayList<>();
        placements.add(new ScrollingLayoutPolicy.Placement(1L, 0, 0, 0f, 0f, width, 780f));
        placements.add(new ScrollingLayoutPolicy.Placement(2L, 0, 1, 0f, 796f, width, down));
        ScrollingLayoutPolicy.Layout layout = new ScrollingLayoutPolicy.Layout(placements, width);
        KeyboardFold.Arranged rest = KeyboardFold.arrange(KeyboardFold.Mode.SHORTEN, layout, 1L, 0f, width, down,
            up, gap, 2f);
        KeyboardFold.Arranged moving = KeyboardFold.arrange(KeyboardFold.Mode.SHORTEN, layout, 1L, 0f, width, down,
            KeyboardMove.roomBottomPx(down, down - up, 0f, down - up), gap, 2f);
        assertNotNull(rest);
        assertNotNull(moving);
        for (KeyboardFold.Arranged a : new KeyboardFold.Arranged[] {rest, moving}) {
            assertTrue(a.covers.isEmpty());
            assertTrue(a.tabs.isEmpty());
        }
        for (int i = 0; i < placements.size(); i++) {
            ScrollingLayoutPolicy.Placement r = rest.layout.placements.get(i);
            ScrollingLayoutPolicy.Placement m = moving.layout.placements.get(i);
            assertEquals(r.top, m.top, EPS);
            assertEquals(r.bottom, m.bottom, EPS);
            assertEquals(r.left, m.left, EPS);
            assertEquals(r.right, m.right, EPS);
        }
        assertEquals(up, rest.layout.placements.get(1).bottom, EPS);
    }

    private static ScrollingLayoutPolicy.Layout twoPanes(float width, float height, float gap) {
        float half = (width - gap) / 2f;
        List<ScrollingLayoutPolicy.Placement> placements = new ArrayList<>();
        placements.add(new ScrollingLayoutPolicy.Placement(1L, 0, 0, 0f, 0f, half, height));
        placements.add(new ScrollingLayoutPolicy.Placement(2L, 1, 0, half + gap, 0f, width, height));
        return new ScrollingLayoutPolicy.Layout(placements, width);
    }
}
