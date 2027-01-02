package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.R;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.tiling.PaneOutcome;
import com.termux.app.tiling.SplitOutcome;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The pictures of a held button's hint: they show what it would do now. */
public class DockPreviewTest {

    private static DockPreview of(String action, DockModes modes, SplitOutcome split, SplitOutcome other) {
        return DockPreview.of(DockAct.action(action), modes, otherWay -> otherWay ? other : split,
            command -> PaneOutcome.DOES, split != SplitOutcome.BELOW);
    }

    private static DockPreview of(String action, PaneOutcome outcome) {
        return DockPreview.of(DockAct.action(action), DockModes.NONE, otherWay -> SplitOutcome.BESIDE,
            command -> outcome, true);
    }

    private static DockPreview of(String action, SplitOutcome split) {
        return of(action, new DockModes(1L, true, true, false, false), split, split);
    }

    /** The scenes in order, the chosen one marked. */
    private static List<String> scenes(DockPreview preview) {
        List<String> out = new ArrayList<>();
        for (DockPreview.Picture each : preview.pictures) out.add((each.chosen ? "*" : "") + each.scene);
        return out;
    }

    @Test public void splitShowsTheWayItWouldGoBesideNewWindow() {
        assertEquals(Arrays.asList("*JOIN_BELOW", "NEW_WINDOW"), scenes(of("pane.split", SplitOutcome.BELOW)));
        DockPreview other = of("pane.split_other", DockModes.NONE, SplitOutcome.BELOW, SplitOutcome.BESIDE);
        assertEquals(Arrays.asList("*JOIN_BESIDE", "NEW_WINDOW"), scenes(other));
        assertEquals(R.string.dock_hint_split_beside, other.line);
        assertEquals(Arrays.asList("*NEW_WINDOW", "JOIN_BELOW"), scenes(of("window.new", SplitOutcome.BELOW)));
    }

    @Test public void whereNothingSplitsNoSplitIsPictured() {
        assertEquals(Collections.singletonList("NEW_WINDOW"), scenes(of("split", SplitOutcome.NEW_WINDOW)));
        DockPreview refused = of("pane.split", SplitOutcome.NO_ROOM);
        assertTrue(refused.pictures.isEmpty());
        assertEquals(R.string.dock_hint_split_no_room, refused.line);
        assertTrue(of("pane.split", SplitOutcome.NEW_TERMINAL).pictures.isEmpty());
    }

    @Test public void aSwitchMarksTheWayItIsNow() {
        DockModes off = new DockModes(1L, false, true, false, false);
        assertEquals(Arrays.asList("FIT_ON", "*FIT_OFF"),
            scenes(of("pane.fit", off, SplitOutcome.BELOW, SplitOutcome.BELOW)));
        assertEquals("the new pane joins the way it would here", Arrays.asList("*JOIN_BELOW", "NEW_WINDOW"),
            scenes(of("workspace.auto_tile", off, SplitOutcome.BELOW, SplitOutcome.BELOW)));
        assertEquals("Home has no switch to mark", Arrays.asList("FIT_ON", "FIT_OFF"),
            scenes(of("pane.fit", new DockModes(0L, null, null, false, false), SplitOutcome.NEW_WINDOW,
                SplitOutcome.NEW_WINDOW)));
    }

    @Test public void lookalikesAreComparedInOneOrderWithTheHeldOneMarked() {
        assertEquals(Arrays.asList("*FLOAT", "POP_OUT"), scenes(of("pane.float", SplitOutcome.BESIDE)));
        assertEquals(Arrays.asList("FLOAT", "*POP_OUT"), scenes(of("pane.pop_out", SplitOutcome.BESIDE)));
        assertEquals(Arrays.asList("MAXIMISE", "*FULL_SCREEN"), scenes(of("pane.fullscreen", SplitOutcome.BESIDE)));
    }

    @Test public void aPaneThatWouldGoBackOrStayIsNotPicturedChanging() {
        for (PaneOutcome outcome : new PaneOutcome[] {PaneOutcome.PUTS_BACK, PaneOutcome.NO_CHANGE,
            PaneOutcome.REFUSED, PaneOutcome.NO_PANE}) {
            for (String action : new String[] {"pane.float", "pane.pop_out", "pane.maximise", "pane.fullscreen"}) {
                assertTrue(action + " " + outcome, of(action, outcome).pictures.isEmpty());
            }
        }
        assertEquals(R.string.dock_hint_float_back, of("pane.float", PaneOutcome.PUTS_BACK).line);
        assertEquals(R.string.dock_hint_maximise_back, of("pane.maximise", PaneOutcome.PUTS_BACK).line);
        assertEquals(R.string.dock_hint_full_screen_back, of("pane.fullscreen", PaneOutcome.PUTS_BACK).line);
    }

    @Test public void aKeyHasNoPicture() {
        DockPreview.Split split = otherWay -> SplitOutcome.BESIDE;
        assertNull(DockPreview.of(DockAct.key("left"), DockModes.NONE, split, command -> PaneOutcome.DOES, true));
        assertNull(DockPreview.of(DockAct.modifier("ctrl"), DockModes.NONE, split, command -> PaneOutcome.DOES, true));
    }
}
