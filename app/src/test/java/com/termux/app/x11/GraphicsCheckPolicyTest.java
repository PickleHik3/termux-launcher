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

    @Test
    public void aPickMadeByHandStaysAndTheCheckSaysNothing() {
        GraphicsCheckPolicy.Answer proven = GraphicsCheckPolicy.decide(LinuxDisplayBackend.WAYLAND, ADRENO, set("turnip-zink"));
        assertEquals(GraphicsCheckPolicy.Kind.QUIET,
            GraphicsCheckPolicy.forPick(proven, "software", X11GpuProfileStore.AUTO).kind);
        GraphicsCheckPolicy.Answer none = GraphicsCheckPolicy.decide(LinuxDisplayBackend.WAYLAND, ADRENO, Collections.emptySet());
        assertEquals("no 'stay on automatic' for a pick that is not automatic", GraphicsCheckPolicy.Kind.QUIET,
            GraphicsCheckPolicy.forPick(none, "virgl", X11GpuProfileStore.AUTO).kind);
    }

    @Test
    public void anAutomaticPickFollowsTheCheck() {
        GraphicsCheckPolicy.Answer proven = GraphicsCheckPolicy.decide(LinuxDisplayBackend.WAYLAND, ADRENO, set("turnip-zink"));
        GraphicsCheckPolicy.Answer told = GraphicsCheckPolicy.forPick(proven, X11GpuProfileStore.AUTO, X11GpuProfileStore.AUTO);
        assertEquals(GraphicsCheckPolicy.Kind.PICKED, told.kind);
        assertEquals("turnip-zink", told.profile);
    }

    @Test
    public void anArmLapsesAfterHalfAnHour() {
        assertFalse(GraphicsCheckPolicy.armLapsed(0L, GraphicsCheckPolicy.ARM_WINDOW_MS));
        assertTrue(GraphicsCheckPolicy.armLapsed(0L, GraphicsCheckPolicy.ARM_WINDOW_MS + 1));
    }

    @Test
    public void aLongInstallDoesNotUseUpTheWindowBeforeTheCheckCanRun() {
        long min = 60_000L;
        long armedAt = 0L;
        armedAt = GraphicsCheckPolicy.armedAt(armedAt, 40 * min, true);
        long done = 41 * min;
        armedAt = GraphicsCheckPolicy.armedAt(armedAt, done, false);
        assertFalse(GraphicsCheckPolicy.armLapsed(armedAt, done));
        assertTrue("without the restart it would have lapsed", GraphicsCheckPolicy.armLapsed(0L, done));
    }

    @Test
    public void aBenchmarkOnHomeSaysWhatHappened() {
        java.util.List<String> ranked = ADRENO;
        java.util.Set<String> proven = set("turnip-zink");
        LinuxDisplayBackend wl = LinuxDisplayBackend.WAYLAND;
        assertEquals(GraphicsCheckPolicy.Kind.INTERRUPTED,
            GraphicsCheckPolicy.afterBenchmark(true, true, wl, ranked, proven).kind);
        assertEquals("a stopped or failed run leaves graphics as they were", GraphicsCheckPolicy.Kind.QUIET,
            GraphicsCheckPolicy.afterBenchmark(false, false, wl, ranked, proven).kind);
        assertEquals("a failed run is not called interrupted", GraphicsCheckPolicy.Kind.QUIET,
            GraphicsCheckPolicy.afterBenchmark(false, true, wl, ranked, proven).kind);
        assertEquals(GraphicsCheckPolicy.Kind.PICKED,
            GraphicsCheckPolicy.afterBenchmark(true, false, wl, ranked, proven).kind);
        // An interrupted run is said even when the pick was made by hand.
        assertEquals(GraphicsCheckPolicy.Kind.INTERRUPTED, GraphicsCheckPolicy.forPick(
            GraphicsCheckPolicy.afterBenchmark(true, true, wl, ranked, proven), "software", X11GpuProfileStore.AUTO).kind);
    }

    @Test
    public void aBenchmarkStillQueuedBehindAnInstallIsNotOverAndOneDroppedFromTheLineIsNotFinished() {
        assertEquals(GraphicsCheckPolicy.BenchmarkEnd.GOING, GraphicsCheckPolicy.benchmarkEnd(true, false, false));
        assertEquals(GraphicsCheckPolicy.BenchmarkEnd.FINISHED, GraphicsCheckPolicy.benchmarkEnd(false, true, true));
        assertEquals(GraphicsCheckPolicy.BenchmarkEnd.NOT_FINISHED, GraphicsCheckPolicy.benchmarkEnd(false, true, false));
        // The install ahead of it was stopped and the line cleared: the last job was not the benchmark, even if it ended DONE.
        assertEquals(GraphicsCheckPolicy.BenchmarkEnd.NOT_FINISHED, GraphicsCheckPolicy.benchmarkEnd(false, false, true));
    }
}
