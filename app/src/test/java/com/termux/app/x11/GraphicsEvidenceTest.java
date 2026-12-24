package com.termux.app.x11;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** What Automatic draws with, given what the phone has shown. How it chooses among drivers that passed is in {@link X11GpuBenchmarkContractTest}. */
public class GraphicsEvidenceTest {

    private static final String BOTH_PASSED = "software\tok\t15\tllvmpipe\nturnip-zink\tok\t192\tzink\nvirgl\tok\t180\tvirgl\n";
    private static final String TURNIP_CRASHED = "software\tok\t15\tllvmpipe\nturnip-zink\tcrashed\t0\t\nvirgl\tcrashed\t0\t\n";

    /** A phone that never ran the test and never froze. */
    static GraphicsEvidence untested() {
        return new GraphicsEvidence(null, false, null, 0L, Collections.emptySet(), 0L);
    }

    /** A phone on which {@code profile} alone passed the test. */
    static GraphicsEvidence passed(String profile) {
        return new GraphicsEvidence(X11GpuProfileStore.Results.parse("software\tok\t15\tllvmpipe\n" + profile + "\tok\t180\tx\n", 1L),
            false, null, 0L, Collections.emptySet(), 0L);
    }

    private static X11GpuProbe.Result adreno() {
        X11GpuProbe.Inputs in = new X11GpuProbe.Inputs();
        in.kgsl = true;
        in.mesaDri = true;
        in.virglServer = true;
        in.icdFiles = Collections.singletonList("freedreno_icd.aarch64.json");
        return X11GpuProbe.evaluate(in);
    }

    /** {@code froze} froze the phone at 10. */
    private static String automatic(String results, long at, String carried, long carriedAt, String... froze) {
        return automatic(false, results, at, carried, carriedAt, froze);
    }

    private static String automatic(boolean windows, String results, long at, String carried, long carriedAt, String... froze) {
        return new GraphicsEvidence(results == null ? null : X11GpuProfileStore.Results.parse(results, at), windows,
            carried, carriedAt, new java.util.HashSet<>(Arrays.asList(froze)), froze.length == 0 ? 0L : 10L)
            .automatic(adreno()).profile.id;
    }

    @Test public void installedDriversAreNotUsedUntilOnePassesHere() {
        assertEquals("software", automatic(null, 0L, null, 0L));
        assertEquals("turnip-zink", automatic(BOTH_PASSED, 5L, null, 0L));
        assertEquals("software", automatic(TURNIP_CRASHED, 5L, null, 0L));
    }

    @Test public void whatThePhoneUsedBeforeStaysUntilANewerTestSaysOtherwise() {
        assertEquals("virgl", automatic(null, 0L, "virgl", 10L));
        assertEquals("a test from before the update changed nothing then either", "virgl", automatic(BOTH_PASSED, 5L, "virgl", 10L));
        assertEquals("turnip-zink", automatic(BOTH_PASSED, 20L, "virgl", 10L));
        assertEquals("software", automatic(TURNIP_CRASHED, 20L, "virgl", 10L));
        assertEquals("a run that could not try it says nothing about it", "virgl",
            automatic("software\tok\t15\tllvmpipe\nvirgl\tunavailable\t0\t\n", 20L, "virgl", 10L));
    }

    /** The user left the home screen, or the test ran before the switch to Wayland Display. */
    @Test public void aTestThatDidNotReachTheWindowsPassesNoDriverAndFailsNone() {
        assertEquals("software", automatic(true, BOTH_PASSED, 5L, null, 0L));
        assertEquals("virgl", automatic(true, BOTH_PASSED, 20L, "virgl", 10L));
        assertEquals("it failed before any window", "software", automatic(true, TURNIP_CRASHED, 20L, "virgl", 10L));
        String inWindows = "software\tok\t15\tx\tok\t9\tx\nvirgl\tok\t180\tx\tcrashed\t0\t\n";
        assertEquals("software", automatic(true, inWindows, 20L, "virgl", 10L));
    }

    @Test public void aDriverThatFrozeThePhoneIsNeverAutomaticAndNoOtherTakesItsPlaceUntilATest() {
        assertEquals("software", automatic(BOTH_PASSED, 5L, null, 0L, "turnip-zink"));
        assertEquals("a test since then", "virgl", automatic(BOTH_PASSED, 15L, null, 0L, "turnip-zink"));
        assertEquals("software", automatic(null, 0L, "virgl", 10L, "virgl"));
        assertEquals("the one in use did not freeze it", "turnip-zink", automatic(BOTH_PASSED, 5L, null, 0L, "virgl"));
    }
}
