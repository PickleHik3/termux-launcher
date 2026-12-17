package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.wayland.LinuxDisplayBackend;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

/** What the setup's graphics check picks and says, and which display the guide shows as chosen. */
public class GraphicsCheckPolicyTest {

    private static final List<String> ADRENO = Arrays.asList("turnip-zink", "virgl", "software");
    private static final List<String> MALI = Arrays.asList("virgl-angle", "virgl", "software");

    private static HashSet<String> set(String... ids) {
        return new HashSet<>(Arrays.asList(ids));
    }

    @Test
    public void theBestRankedProvenWayIsPicked() {
        assertEquals("turnip-zink", GraphicsCheckPolicy.bestProven(ADRENO, set("virgl", "turnip-zink")));
        assertEquals("virgl", GraphicsCheckPolicy.bestProven(ADRENO, set("virgl")));
    }

    @Test
    public void maliPrefersTheCompatibleWayThenVirgl() {
        assertEquals("virgl-angle", GraphicsCheckPolicy.bestProven(MALI, set("virgl", "virgl-angle")));
        assertEquals("virgl", GraphicsCheckPolicy.bestProven(MALI, set("virgl")));
    }

    @Test
    public void aWayThisPhoneDoesNotRankIsNeverPicked() {
        assertNull(GraphicsCheckPolicy.bestProven(MALI, set("turnip-zink")));
        assertNull(GraphicsCheckPolicy.bestProven(ADRENO, set("software")));
    }

    @Test
    public void nothingProvenLeavesThePickAlone() {
        GraphicsCheckPolicy.Answer answer = GraphicsCheckPolicy.decide(LinuxDisplayBackend.WAYLAND, ADRENO,
            Collections.emptySet());
        assertEquals(GraphicsCheckPolicy.Kind.NOTHING, answer.kind);
        assertNull(answer.profile);
    }

    @Test
    public void x11DisplayIsToldWaylandIsNeededWhateverWasProven() {
        GraphicsCheckPolicy.Answer answer = GraphicsCheckPolicy.decide(LinuxDisplayBackend.X11, ADRENO,
            set("turnip-zink"));
        assertEquals(GraphicsCheckPolicy.Kind.NEEDS_WAYLAND, answer.kind);
        assertNull(answer.profile);
    }

    @Test
    public void aProvenWayUnderWaylandIsPicked() {
        GraphicsCheckPolicy.Answer answer = GraphicsCheckPolicy.decide(LinuxDisplayBackend.WAYLAND, ADRENO,
            set("turnip-zink"));
        assertEquals(GraphicsCheckPolicy.Kind.PICKED, answer.kind);
        assertEquals("turnip-zink", answer.profile);
    }

    @Test
    public void theCheckRunsOnlyUnderWaylandOnAReadyPhone() {
        assertTrue(GraphicsCheckPolicy.shouldRun(LinuxDisplayBackend.WAYLAND, "ready"));
        assertFalse(GraphicsCheckPolicy.shouldRun(LinuxDisplayBackend.WAYLAND, "sdk"));
        assertFalse(GraphicsCheckPolicy.shouldRun(LinuxDisplayBackend.WAYLAND, "no-program"));
        assertFalse(GraphicsCheckPolicy.shouldRun(LinuxDisplayBackend.X11, "ready"));
    }

    @Test
    public void theGuideShowsWaylandUntilAChoiceWasStored() {
        assertEquals(LinuxDisplayBackend.WAYLAND, GuiAppsSetupGuide.chosenDisplay(true, false, null));
        assertEquals(LinuxDisplayBackend.X11, GuiAppsSetupGuide.chosenDisplay(true, true, "x11"));
        assertEquals(LinuxDisplayBackend.WAYLAND, GuiAppsSetupGuide.chosenDisplay(true, true, "wayland"));
        assertEquals("a build without the Wayland host has only X11 Display",
            LinuxDisplayBackend.X11, GuiAppsSetupGuide.chosenDisplay(false, false, null));
    }

    @Test
    public void theArmedCheckRunsOnlyOnTheHomeScreenOnceTheInstallIsDone() {
        assertEquals(GraphicsCheckPolicy.Next.NOTHING, GraphicsCheckPolicy.next(false, true, false, false));
        assertEquals("waits for home", GraphicsCheckPolicy.Next.NOTHING,
            GraphicsCheckPolicy.next(true, false, false, false));
        assertEquals(GraphicsCheckPolicy.Next.RETRY, GraphicsCheckPolicy.next(true, true, false, true));
        assertEquals(GraphicsCheckPolicy.Next.NOTHING, GraphicsCheckPolicy.next(true, true, true, false));
        assertEquals(GraphicsCheckPolicy.Next.RUN, GraphicsCheckPolicy.next(true, true, false, false));
    }
}
