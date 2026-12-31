package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Arrays;

/** What a Workspace's page shows, asked of the Workspace, its windows and the room alone. */
public class ShownLayoutTest {

    private static final PaneSpec SHELL = PaneSpec.shell("/home");
    private static final float HALF = 400f;
    /** A phone's room, a lone pane reaching 8 px past its sides, 40 up and 8 down. */
    private static final Windows.Metrics METRICS = new Windows.Metrics(400f, 800f, 10f, 1f, 0f, 0f).withBare(8f, 40f, 8f, 8f);

    private final TilingStack stack = TilingStack.empty(1);
    private final TilingWorkspace workspace;
    private final long one;
    private final long two;
    private Windows.State windows;

    public ShownLayoutTest() {
        one = stack.open(SHELL);
        two = stack.open(SHELL);
        workspace = stack.workspace(1);
        windows = PaneDrop.windowsOf(workspace, new IdentityHashMap<>(), METRICS);
    }

    private static ShownLayout.Room room(KeyboardFold.Mode mode, float visible) {
        return new ShownLayout.Room(mode, METRICS.width, METRICS.width, METRICS.height, visible, METRICS.gap, 1f, false,
            METRICS.width, 900f);
    }

    private ShownLayout.Shown shown(KeyboardFold.Mode mode, float visible, long fullScreen) {
        return ShownLayout.of(workspace, windows, fullScreen, Float.NaN, METRICS, room(mode, visible));
    }

    @Test
    public void theRowShowsEveryPaneAsLaidOut() {
        ShownLayout.Shown shown = shown(KeyboardFold.Mode.SHORTEN, METRICS.height, TilingStack.NO_PANE);
        assertEquals(ShownLayout.ROW, shown.mode);
        assertTrue(shown.covers().isEmpty());
        assertEquals(METRICS.height, shown.windows.get(0).bottom, 0.5f);
        assertTrue(shown.shows(one) && shown.shows(two));
        assertEquals(new HashSet<>(Arrays.asList(one, two)), shown.clips.keySet());
        assertEquals("the gap between the two", 1, shown.edges.size());
        assertEquals(1f, shown.edgeScaleY, 0f);
        assertTrue("split, neither is bare", shown.bare.isEmpty() && !shown.anyBare);
    }

    @Test
    public void overTheKeyboardWindowsAndClipsShortenWithThePanes() {
        ShownLayout.Shown shown = shown(KeyboardFold.Mode.SHORTEN, HALF, TilingStack.NO_PANE);
        assertEquals(ShownLayout.ROW, shown.mode);
        assertEquals(0.5f, shown.edgeScaleY, 0.001f);
        assertEquals("its gap is still dragged", 1, shown.edges.size());
        assertEquals(HALF, shown.windows.get(0).bottom, 0.5f);
        for (ScrollingLayoutPolicy.Placement p : shown.layout.placements) assertTrue(p.bottom <= HALF + 0.5f);
        for (Windows.Box clip : shown.clips.values()) assertTrue(clip.bottom <= HALF + 0.5f);
        for (ScrollingLayoutPolicy.Placement p : shown.wholeRow().placements) assertTrue(p.bottom <= HALF + 0.5f);
    }

    @Test
    public void foldedThePaneInFrontStandsAloneAndBare() {
        ShownLayout.Shown shown = shown(KeyboardFold.Mode.FOLD, HALF, TilingStack.NO_PANE);
        assertEquals(ShownLayout.FOLDED, shown.mode);
        assertEquals(two, shown.front);
        assertTrue(shown.shows(two));
        assertFalse(shown.shows(one));
        assertEquals(2, shown.tabs().size());
        assertTrue(shown.clips.isEmpty() && shown.edges.isEmpty());
        assertTrue(shown.anyBare && shown.bare.contains(two));
    }

    @Test
    public void aMaximisedPaneIsFramedOverTheRow() {
        assertTrue(stack.setMaximised(two, true));
        for (KeyboardFold.Mode mode : KeyboardFold.Mode.values()) {
            ShownLayout.Shown shown = shown(mode, METRICS.height, TilingStack.NO_PANE);
            assertEquals(ShownLayout.MAXIMISED, shown.mode);
            assertFalse(shown.shows(one));
            assertTrue(shown.bare.isEmpty() && shown.clips.isEmpty() && shown.edges.isEmpty() && shown.tabs().isEmpty());
            assertEquals("the row behind it is known", 2, shown.wholeRow().placements.size());
        }
    }

    @Test
    public void fullScreenLeavesTheKeyboardAndTheRowOut() {
        ShownLayout.Shown shown = shown(KeyboardFold.Mode.FOLD, HALF, one);
        assertEquals(ShownLayout.FULL_SCREEN, shown.mode);
        assertEquals(1, shown.layout.placements.size());
        assertEquals(one, shown.layout.placements.get(0).paneId);
        assertEquals(900f, shown.layout.placements.get(0).bottom, 0f);
        assertTrue(shown.covers().isEmpty() && shown.bare.isEmpty() && !shown.anyBare);
    }

    @Test
    public void aLonePaneIsBareAndASlidStripIsShownFromWhereItWasSlid() {
        TilingStack single = TilingStack.empty(1);
        long alone = single.open(SHELL);
        Windows.State state = PaneDrop.windowsOf(single.workspace(1), new IdentityHashMap<>(), METRICS);
        ShownLayout.Shown shown = ShownLayout.of(single.workspace(1), state, TilingStack.NO_PANE, 25f, METRICS,
            room(KeyboardFold.Mode.SHORTEN, METRICS.height));
        assertEquals(Collections.singleton(alone), shown.bare);
        assertTrue(shown.anyBare);
        assertEquals(25f, shown.scroll, 0f);
    }
}
