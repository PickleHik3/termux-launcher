package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * What Automatic draws with, given what the phone has shown: ADR 0072's promises, held against every
 * mix of test results, installed drivers, the driver used before and a freeze, not a chosen few. How
 * it chooses among drivers that passed is in {@link X11GpuBenchmarkContractTest}.
 */
public class GraphicsEvidenceTest {

    private static final String TURNIP = "turnip-zink";
    private static final String VIRGL = "virgl";
    /** Never in the results: a driver the test did not get to. */
    private static final String WRAPPER = "vulkan-wrapper";
    private static final String SOFTWARE = "software";

    private static final long CARRIED_AT = 10L;
    private static final long FROZE_AT = 20L;

    /** Where a driver was tried, and whether it worked there (software draws 15, 9 and 11). */
    private enum Way {
        ABSENT(null, false, false, false),
        SKIPPED("skipped\t0\t", false, false, false),
        UNAVAILABLE("unavailable\t0\t", false, false, false),
        CRASHED("crashed\t0\t", true, false, false),
        SLOW("ok\t20\tx\tok\t90\tx", true, false, true),
        OFF_SCREEN_ONLY("ok\t180\tx", true, true, false),
        WINDOW_SKIPPED("ok\t180\tx\tskipped\t0\t", true, true, false),
        WINDOW_CRASHED("ok\t180\tx\tcrashed\t0\t", true, true, true),
        WINDOW_SLOW("ok\t180\tx\tok\t12\tx", true, true, true),
        WINDOW_WORKED("ok\t180\tx\tok\t90\tx", true, true, true),
        X11_WINDOW_CRASHED("ok\t180\tx\tok\t90\tx\tcrashed\t0\t", true, true, true),
        WORKED("ok\t180\tx\tok\t90\tx\tok\t80\tx", true, true, true);

        final String row;
        final boolean tried;
        final boolean fastOffScreen;
        final boolean triedInWindow;

        Way(String row, boolean tried, boolean fastOffScreen, boolean triedInWindow) {
            this.row = row;
            this.tried = tried;
            this.fastOffScreen = fastOffScreen;
            this.triedInWindow = triedInWindow;
        }
    }

    /** How far software, which every driver is measured against, got. */
    private enum Baseline {
        ALL("ok\t15\tx\tok\t9\tx\tok\t11\tx"),
        NO_X11_WINDOW("ok\t15\tx\tok\t9\tx"),
        OFF_SCREEN_ONLY("ok\t15\tx"),
        WINDOW_TIMED_OUT("ok\t15\tx\ttimed-out\t0\t"),
        CRASHED("crashed\t0\t");

        final String row;

        Baseline(String row) {
            this.row = row;
        }

        boolean inWindow() {
            return this == ALL || this == NO_X11_WINDOW;
        }
    }

    /** One results file, with what it says. */
    static final class Tested {
        final Baseline baseline;
        final Way turnip;
        final Way virgl;
        final String text;

        Tested(Baseline baseline, Way turnip, Way virgl) {
            this.baseline = baseline;
            this.turnip = turnip;
            this.virgl = virgl;
            text = "software\t" + baseline.row + "\n" + (turnip.row == null ? "" : TURNIP + "\t" + turnip.row + "\n")
                + (virgl.row == null ? "" : VIRGL + "\t" + virgl.row + "\n");
        }

        Way of(String driver) {
            return TURNIP.equals(driver) ? turnip : VIRGL.equals(driver) ? virgl : Way.ABSENT;
        }

        /** It finished, clearly faster than software, everywhere Linux apps open. */
        boolean worked(String driver, boolean windows) {
            Way way = of(driver);
            if (baseline == Baseline.CRASHED || !way.fastOffScreen) return false;
            if (!windows) return true;
            return baseline.inWindow() && (way == Way.WINDOW_WORKED || way == Way.WORKED
                || (way == Way.X11_WINDOW_CRASHED && baseline == Baseline.NO_X11_WINDOW));
        }

        /** It was tried and compared, and did not work; not reached, or nothing to compare with, says nothing. */
        boolean failed(String driver, boolean windows) {
            Way way = of(driver);
            if (!way.tried || worked(driver, windows)) return false;
            return !way.fastOffScreen || (windows && way.triedInWindow && baseline.inWindow());
        }
    }

    /** Every results file two drivers can leave. Where software itself fails, the script stops before any driver. */
    static List<Tested> everyResult() {
        List<Tested> all = new ArrayList<>();
        for (Baseline baseline : Baseline.values())
            for (Way turnip : Way.values())
                for (Way virgl : Way.values())
                    if (baseline != Baseline.CRASHED || !(turnip.tried || virgl.tried)) all.add(new Tested(baseline, turnip, virgl));
        return all;
    }

    /** A phone that never ran the test and never froze. */
    static GraphicsEvidence untested() {
        return new GraphicsEvidence(null, false, null, 0L, Collections.emptySet(), 0L);
    }

    /** A phone on which {@code profile} alone passed the test. */
    static GraphicsEvidence passed(String profile) {
        return new GraphicsEvidence(X11GpuProfileStore.Results.parse("software\tok\t15\tllvmpipe\n" + profile + "\tok\t180\tx\n", 1L),
            false, null, 0L, Collections.emptySet(), 0L);
    }

    /** An Adreno phone with {@code installed} drivers. */
    static X11GpuProbe.Result adreno(List<String> installed) {
        X11GpuProbe.Inputs in = new X11GpuProbe.Inputs();
        in.kgsl = true;
        in.vulkanVendor = "adreno";
        in.mesaDri = true;
        in.virglServer = installed.contains(VIRGL);
        in.icdFiles = new ArrayList<>();
        if (installed.contains(TURNIP)) in.icdFiles.add("freedreno_icd.aarch64.json");
        if (installed.contains(WRAPPER)) in.icdFiles.add("wrapper_icd.aarch64.json");
        return X11GpuProbe.evaluate(in);
    }

    private static String automatic(X11GpuProbe.Result gpu, X11GpuProfileStore.Results results, boolean windows,
                                    String carried, String froze) {
        return new GraphicsEvidence(results, windows, carried, carried == null ? 0L : CARRIED_AT,
            froze == null ? Collections.emptySet() : Collections.singleton(froze), froze == null ? 0L : FROZE_AT)
            .automatic(gpu).profile.id;
    }

    @Test public void automaticKeepsItsPromisesInEveryCase() {
        List<List<String>> installs = Arrays.asList(Arrays.asList(TURNIP, VIRGL, WRAPPER), Arrays.asList(TURNIP, VIRGL),
            Arrays.asList(TURNIP), Arrays.asList(VIRGL), Arrays.asList(WRAPPER), Collections.emptyList());
        List<Tested> results = everyResult();
        results.add(null);
        for (List<String> installed : installs) {
            X11GpuProbe.Result gpu = adreno(installed);
            for (Tested test : results) for (long at : new long[] {CARRIED_AT - 5, CARRIED_AT + 5, FROZE_AT + 5}) {
                X11GpuProfileStore.Results parsed = test == null ? null : X11GpuProfileStore.Results.parse(test.text, at);
                for (boolean windows : new boolean[] {false, true})
                    for (String carried : new String[] {null, TURNIP, VIRGL, WRAPPER})
                        for (String froze : new String[] {null, TURNIP, VIRGL, WRAPPER})
                            check(gpu, installed, test, parsed, at, windows, carried, froze);
            }
        }
    }

    private static void check(X11GpuProbe.Result gpu, List<String> installed, Tested test, X11GpuProfileStore.Results parsed,
                              long at, boolean windows, String carried, String froze) {
        String drawn = automatic(gpu, parsed, windows, carried, froze);
        boolean software = SOFTWARE.equals(drawn);
        boolean counts = test != null && (carried == null || at > CARRIED_AT);
        boolean sinceFreeze = froze == null || at > FROZE_AT;
        boolean worked = test != null && !software && test.worked(drawn, windows);
        boolean carriedUsable = carried != null && installed.contains(carried) && !carried.equals(froze);
        String broken = null;

        if (!software && !installed.contains(drawn)) broken = "a driver that is not installed";
        if (drawn.equals(froze)) broken = "the driver that froze the phone";
        if (!software && !worked && !drawn.equals(carried)) broken = "a driver this phone neither tested nor used before";
        if (froze == null && !counts && carriedUsable && !drawn.equals(carried)) broken = "the update changed the driver";
        if (froze != null && (test == null || !sinceFreeze)) {
            String before = automatic(gpu, parsed, windows, carried, null);
            if (!drawn.equals(before.equals(froze) ? SOFTWARE : before)) broken = "a freeze moved it to another driver";
        }
        if (counts && sinceFreeze) {
            boolean any = false;
            for (String driver : installed) any |= !driver.equals(froze) && test.worked(driver, windows);
            if (any && !worked) broken = "a driver that worked was passed over";
            if (carried != null && test.failed(carried, windows) && drawn.equals(carried)) broken = "the driver used before failed and stayed";
            if (!any && carriedUsable && !test.failed(carried, windows) && !drawn.equals(carried))
                broken = "a test that says nothing about the driver used before took it away";
        }
        if (broken != null) {
            throw new AssertionError(broken + ": drew with " + drawn + "\ninstalled " + installed + ", in windows " + windows
                + ", used before " + carried + " (noted at " + CARRIED_AT + "), froze " + froze + " (at " + FROZE_AT
                + ")\ntested at " + at + ":\n" + (test == null ? "never" : test.text));
        }
    }

    /** An update changes nothing: with no test yet, Automatic draws with what apps drew with, whatever the pick was. */
    @Test public void whatAppsDrewWithBeforeStaysWhateverThePickWas() {
        for (int mix = 0; mix < 8; mix++) {
            List<String> installed = new ArrayList<>();
            for (int i = 0; i < 3; i++) if ((mix & 1 << i) != 0) installed.add(new String[] {TURNIP, VIRGL, WRAPPER}[i]);
            X11GpuProbe.Result gpu = adreno(installed);
            for (String pick : new String[] {X11GpuProfileStore.AUTO, SOFTWARE, TURNIP, VIRGL, WRAPPER}) {
                String drew = pick.equals(X11GpuProfileStore.AUTO) ? (installed.isEmpty() ? SOFTWARE : installed.get(0))
                    : installed.contains(pick) ? pick : SOFTWARE;
                String carried = GraphicsEvidence.usedBefore(gpu, pick);
                assertEquals("picked " + pick + " with " + installed, drew, automatic(gpu, null, true, carried, null));
                for (String froze : new String[] {TURNIP, VIRGL, WRAPPER})
                    assertEquals("picked " + pick + " with " + installed + ", then " + froze + " froze the phone",
                        drew.equals(froze) ? SOFTWARE : drew, automatic(gpu, null, true, carried, froze));
            }
        }
    }

    /** Chips whose phones froze (#162) stay on software whatever a test said. */
    @Test public void aChipKnownToFreezeStaysOnSoftware() {
        X11GpuProbe.Inputs in = new X11GpuProbe.Inputs();
        in.glRenderer = "Mali-G52";
        in.vulkanVendor = "mali";
        in.mesaDri = true;
        in.virglServer = true;
        X11GpuProbe.Result gpu = X11GpuProbe.evaluate(in);
        assertTrue(gpu.knownFreeze);
        for (Tested test : everyResult())
            assertEquals(test.text, SOFTWARE, automatic(gpu, X11GpuProfileStore.Results.parse(test.text, 15L), false, VIRGL, null));
    }
}
