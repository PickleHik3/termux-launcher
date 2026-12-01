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
     * Parity: the fold read at the move's end is the fold of the keyboard-up rest, and its row of
     * tabs, carried by what the keyboard has still to rise, stands on the keyboard's top all the way.
     */
    @Test
    public void theFoldTheMoveShowsIsTheUpRestsAndItsRowRidesTheKeyboard() {
        float density = 2f;
        float width = 800f;
        float down = 1600f;
        float up = 1000f;
        float gap = 16f;
        ScrollingLayoutPolicy.Layout layout = twoWindows(width, down, gap);
        KeyboardFold.Arranged rest = KeyboardFold.arrange(KeyboardFold.Mode.FOLD, layout, 1L, 0f, width, down,
            up, gap, density);
        KeyboardFold.Arranged moving = KeyboardFold.arrange(KeyboardFold.Mode.FOLD, layout, 1L, 0f, width, down,
            KeyboardMove.roomBottomPx(1f, down, up), gap, density);
        assertNotNull(rest);
        assertNotNull(moving);
        assertTrue(moving.folded());
        assertEquals(rest.tabs.get(0).bottom, moving.tabs.get(0).bottom, EPS);
        assertEquals(rest.layout.placements.get(0).bottom, moving.layout.placements.get(0).bottom, EPS);
        float rowBottom = moving.tabs.get(0).bottom;
        for (int i = 0; i <= 10; i++) {
            float reveal = i / 10f;
            assertEquals(KeyboardMove.roomBottomPx(reveal, down, up),
                rowBottom + KeyboardMove.riseLeftPx(reveal, down, up), EPS);
        }
    }

    private static ScrollingLayoutPolicy.Layout twoWindows(float width, float height, float gap) {
        float half = (width - gap) / 2f;
        List<ScrollingLayoutPolicy.Placement> placements = new ArrayList<>();
        placements.add(new ScrollingLayoutPolicy.Placement(1L, 0, 0, 0f, 0f, half, height));
        placements.add(new ScrollingLayoutPolicy.Placement(2L, 1, 0, half + gap, 0f, width, height));
        return new ScrollingLayoutPolicy.Layout(placements, width);
    }
}
