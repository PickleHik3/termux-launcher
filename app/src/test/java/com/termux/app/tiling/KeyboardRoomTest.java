package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/**
 * Keyboard up (spec "The tiling wall", The keyboard): windows keep their places and only the
 * focused one changes its real size. The others are covered: a strip along the top or bottom, or
 * a sliver on their own side, each shown by moving and clipping its frame, never by resizing it.
 */
public class KeyboardRoomTest {

    private static final float EPS = 0.01f;
    /** A 400 x 1000 room at density 1, the keyboard leaving 600 of it; gap 8. */
    private static final float W = 400f;
    private static final float H = 1000f;
    private static final float V = 600f;
    private static final float GAP = 8f;
    private static final float STRIP = KeyboardRoom.STRIP_DP;
    private static final float SLIVER = KeyboardRoom.SLIVER_DP;

    @Test
    public void aFloatingKeyboardTakesNoRoomButADockedOneAndTheImeDo() {
        assertTrue(KeyboardRoom.takesRoom(true, false, false));
        assertFalse(KeyboardRoom.takesRoom(true, true, false));
        assertFalse(KeyboardRoom.takesRoom(false, false, false));
        assertTrue(KeyboardRoom.takesRoom(true, true, true));
        assertTrue(KeyboardRoom.takesRoom(false, false, true));
    }

    private static KeyboardRoom.Window win(long id, float l, float t, float r, float b) {
        return new KeyboardRoom.Window(id, l, t, r, b);
    }

    private static KeyboardRoom.Shown find(List<KeyboardRoom.Shown> shown, long id) {
        for (KeyboardRoom.Shown s : shown) if (s.id == id) return s;
        throw new AssertionError("no window " + id);
    }

    private static List<KeyboardRoom.Shown> arrange(long focused, KeyboardRoom.Window... windows) {
        return KeyboardRoom.arrange(Arrays.asList(windows), focused, 0f, W, V, GAP, 1f);
    }

    private static void assertBounds(KeyboardRoom.Shown s, float l, float t, float r, float b) {
        assertEquals(l, s.left, EPS);
        assertEquals(t, s.top, EPS);
        assertEquals(r, s.right, EPS);
        assertEquals(b, s.bottom, EPS);
    }

    @Test
    public void aLoneWindowTakesTheRoomAboveTheKeyboard() {
        KeyboardRoom.Shown one = arrange(1, win(1, 0, 0, W, H)).get(0);
        assertBounds(one, 0, 0, W, V);
        assertFalse(one.covered());
    }

    @Test
    public void theTopWindowFocusedGrowsDownAndTheBottomRowBecomesAStripAlongTheBottom() {
        List<KeyboardRoom.Shown> shown = arrange(1, win(1, 0, 0, W, 496), win(2, 0, 504, W, H));
        assertBounds(find(shown, 1), 0, 0, W, V - STRIP - GAP);
        KeyboardRoom.Shown bottom = find(shown, 2);
        // Its real bounds stay: nothing in it redraws.
        assertBounds(bottom, 0, 504, W, H);
        assertTrue(bottom.covered());
        assertEquals(V - STRIP - 504f, bottom.dy, EPS);
        assertEquals(0f, bottom.dx, EPS);
        assertEquals(0f, bottom.clipTop, EPS);
        assertEquals(STRIP, bottom.clipBottom, EPS);
        assertEquals(W, bottom.clipRight, EPS);
    }

    @Test
    public void aBottomWindowFocusedLeavesTheTopWindowAStripAlongTheTop() {
        List<KeyboardRoom.Shown> shown = arrange(2, win(1, 0, 0, W, 496), win(2, 0, 504, W, H));
        KeyboardRoom.Shown top = find(shown, 1);
        assertBounds(top, 0, 0, W, 496);
        assertEquals(0f, top.dy, EPS);
        assertEquals(STRIP, top.clipBottom, EPS);
        assertBounds(find(shown, 2), 0, STRIP + GAP, W, V);
    }

    @Test
    public void inATTheFocusedBottomWindowWidensAndItsNeighbourStaysOnItsSideAsASliver() {
        List<KeyboardRoom.Shown> shown = arrange(2,
            win(1, 0, 0, W, 496), win(2, 0, 504, 196, H), win(3, 204, 504, W, H));
        KeyboardRoom.Shown focused = find(shown, 2);
        assertBounds(focused, 0, STRIP + GAP, W - SLIVER - GAP, V);
        KeyboardRoom.Shown sliver = find(shown, 3);
        assertBounds(sliver, 204, 504, W, H);
        // Its far side shows, level with the focused window.
        assertEquals(W - 204f - SLIVER, sliver.clipLeft, EPS);
        assertEquals(W - 204f, sliver.clipRight, EPS);
        assertEquals(STRIP + GAP - 504f, sliver.dy, EPS);
        assertEquals(focused.bottom - focused.top, sliver.clipBottom - sliver.clipTop, EPS);
        assertEquals(STRIP, find(shown, 1).clipBottom, EPS);
    }

    @Test
    public void aLeftNeighbourShowsItsLeftSliver() {
        List<KeyboardRoom.Shown> shown = arrange(3,
            win(1, 0, 0, W, 496), win(2, 0, 504, 196, H), win(3, 204, 504, W, H));
        assertBounds(find(shown, 3), SLIVER + GAP, STRIP + GAP, W, V);
        KeyboardRoom.Shown left = find(shown, 2);
        assertEquals(0f, left.clipLeft, EPS);
        assertEquals(SLIVER, left.clipRight, EPS);
    }

    @Test
    public void withTheKeyboardDownNothingChanges() {
        List<KeyboardRoom.Shown> shown = KeyboardRoom.arrange(Arrays.asList(win(1, 0, 0, W, 496),
            win(2, 0, 504, W, H)), 1, 0f, W, H, GAP, 1f);
        assertNull(shown);
    }

    @Test
    public void windowsOffTheViewAreLeftAlone() {
        // A window scrolled off to the right is not a neighbour and is not touched.
        List<KeyboardRoom.Shown> shown = arrange(1, win(1, 0, 0, W, H), win(2, W + GAP, 0, 2 * W + GAP, H));
        assertBounds(find(shown, 1), 0, 0, W, V);
        KeyboardRoom.Shown off = find(shown, 2);
        assertFalse(off.covered());
        assertBounds(off, W + GAP, 0, 2 * W + GAP, H);
    }
}
