package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.shared.termux.TermuxConstants;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;

/** The user's graphics pick, the per-app software switches and the last benchmark, kept. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class X11GpuProfileStoreTest {

    /** The line that names the phone a file was written on. */
    private static final String PHONE = "phone\tacme/one/one:14/AB/1:user/release-keys\t120\t0\n";

    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test public void thePickDefaultsToAutoAndRoundTripsThroughANewInstance() {
        assertEquals(X11GpuProfileStore.AUTO, new X11GpuProfileStore(context).pick());
        new X11GpuProfileStore(context).setPick("virgl");
        assertEquals("virgl", new X11GpuProfileStore(context).pick());
        new X11GpuProfileStore(context).setPick("no-such-profile");
        assertEquals("an unknown id is auto again", X11GpuProfileStore.AUTO,
            new X11GpuProfileStore(context).pick());
    }

    @Test public void anAppsSoftwareSwitchIsKeptPerApp() {
        X11GpuProfileStore store = new X11GpuProfileStore(context);
        store.setDrawsInSoftware("code-oss", true);
        X11GpuProfileStore again = new X11GpuProfileStore(context);
        assertTrue(again.drawsInSoftware("code-oss"));
        assertFalse(again.drawsInSoftware("firefox"));
        again.setDrawsInSoftware("code-oss", false);
        assertFalse(new X11GpuProfileStore(context).drawsInSoftware("code-oss"));
        assertTrue(new X11GpuProfileStore(context).softwareApps().isEmpty());
    }

    @Test public void theScriptsResultsAreParsedKeptAndReadBack() throws Exception {
        File file = temp.newFile("x11-gpu-results.tsv");
        Files.write(file.toPath(), ("# x11-gpu-setup results\n"
            + "software\tok\t120\tllvmpipe (LLVM 17.0.6, 128 bits)\n"
            + "virgl-angle\tok\t812\tvirgl (ANGLE (ARM, Mali-G52 MC2))\n"
            + "vulkan-wrapper\tcrashed\t0\t\n"
            + "virgl\tskipped\t0\n"
            + "bogus\tok\t5\tnothing\n" + PHONE).getBytes(StandardCharsets.UTF_8));
        X11GpuProfileStore store = new X11GpuProfileStore(context);

        assertTrue(store.importResults(file));
        X11GpuProfileStore.Results kept = new X11GpuProfileStore(context).results();
        assertNotNull(kept);
        assertEquals(file.lastModified(), kept.timestamp);
        assertEquals(Arrays.asList("software", "virgl-angle", "vulkan-wrapper", "virgl"),
            new java.util.ArrayList<>(kept.byProfile.keySet()));
        X11GpuProfileStore.Score angle = kept.get("virgl-angle");
        assertNotNull(angle);
        assertEquals(X11GpuProfileStore.Outcome.OK, angle.outcome);
        assertEquals(812, angle.score);
        assertEquals("virgl (ANGLE (ARM, Mali-G52 MC2))", angle.renderer);
        assertEquals(X11GpuProfileStore.Outcome.SKIPPED, kept.get("virgl").outcome);
        assertEquals("", kept.get("virgl").renderer);
        assertFalse("the same file again changes nothing", store.importResults(file));
    }

    /**
     * A run under Windows adds the native window's and the X11 window's results; they survive the
     * store, and the page shows the one for where Linux apps open.
     */
    @Test public void windowResultsAreReadKeptAndShownForWindows() throws Exception {
        File file = temp.newFile("x11-gpu-results.tsv");
        Files.write(file.toPath(), ("software\tok\t15\tllvmpipe\tok\t9\tllvmpipe\tok\t11\tllvmpipe\n"
            + "turnip-zink\tok\t192\tzink Adreno\tok\t160\tzink Adreno\tok\t400\tzink Adreno\n"
            + "virgl\tok\t180\tvirgl\tcrashed\t0\t\t\t\t\n"
            + "vulkan-wrapper\tok\t150\tzink wrapper\tok\t90\tzink wrapper\ttimed-out\t0\t\n"
            + "virgl-angle\tcrashed\t0\t\t\t\t\t\t\t\n" + PHONE).getBytes(StandardCharsets.UTF_8));
        X11GpuProfileStore store = new X11GpuProfileStore(context);
        assertTrue(store.importResults(file));
        X11GpuProfileStore.Results kept = new X11GpuProfileStore(context).results();
        assertNotNull(kept);

        X11GpuProfileStore.Score turnip = kept.get("turnip-zink");
        assertEquals("Single screen shows the off-screen test", 192, turnip.forRoute(false).score);
        assertEquals("Windows shows the native window", 160, turnip.forRoute(true).score);
        assertEquals(400, turnip.xWindow.score);
        assertEquals(X11GpuProfileStore.Outcome.CRASHED, kept.get("virgl").forRoute(true).outcome);
        assertNull("not tried in an X11 window", kept.get("virgl").xWindow);
        assertEquals("an X11 window that did not finish is what Windows shows",
            X11GpuProfileStore.Outcome.TIMED_OUT, kept.get("vulkan-wrapper").forRoute(true).outcome);
        assertEquals("a way that failed off-screen keeps that result for Windows",
            X11GpuProfileStore.Outcome.CRASHED, kept.get("virgl-angle").forRoute(true).outcome);
    }

    /**
     * The benchmark's proof that a profile's frames reach the screen without a copy is its own
     * line; it survives the store, names only profiles that exist, and an older file has none.
     */
    @Test public void aBatteryProofIsReadAndKept() throws Exception {
        File file = temp.newFile("x11-gpu-battery.tsv");
        Files.write(file.toPath(), ("software\tok\t15\tllvmpipe\n"
            + "turnip-zink\tok\t192\tzink Adreno\n"
            + "battery\tturnip-zink\tproven\n"
            + "battery\tvulkan-wrapper\tnot-proven\n"
            + "battery\tno-such-profile\tproven\n" + PHONE).getBytes(StandardCharsets.UTF_8));
        assertTrue(new X11GpuProfileStore(context).importResults(file));
        X11GpuProfileStore.Results kept = new X11GpuProfileStore(context).results();
        assertNotNull(kept);
        assertTrue(kept.provenForBattery("turnip-zink"));
        assertFalse(kept.provenForBattery("vulkan-wrapper"));
        assertFalse(kept.provenForBattery("no-such-profile"));
        assertFalse(X11GpuProfileStore.Results.parse("software\tok\t15\tllvmpipe\n", 1L).provenForBattery("turnip-zink"));
    }

    /** The setup's graphics check on a phone never benchmarked writes only battery lines; they still read. */
    @Test public void aFileWithOnlyBatteryProofsReads() {
        X11GpuProfileStore.Results read = X11GpuProfileStore.Results.parse(
            "# check\nbattery\tturnip-zink\tproven\n", 1L);
        assertNotNull(read);
        assertTrue(read.provenForBattery("turnip-zink"));
        assertNull(read.get("turnip-zink"));
        assertNull(X11GpuProfileStore.Results.parse("# nothing\n", 1L));
    }

    /** The setup's check on a phone never benchmarked: its battery-only file imports and reads back. */
    @Test public void aBatteryOnlyFileImportsAndReadsBack() throws Exception {
        File file = temp.newFile("x11-gpu-lent-only.tsv");
        Files.write(file.toPath(), ("# check\nbattery\tturnip-zink\tproven\n" + PHONE).getBytes(StandardCharsets.UTF_8));
        X11GpuProfileStore store = new X11GpuProfileStore(context);
        assertTrue(store.importResults(file));
        assertNotNull(store.results());
        assertTrue(store.results().provenForBattery("turnip-zink"));
    }

    /** A check after a full benchmark keeps the benchmark's rows and its time, and swaps the proofs. */
    @Test public void aCheckAfterABenchmarkKeepsItsRowsAndTime() throws Exception {
        X11GpuProfileStore store = new X11GpuProfileStore(context);
        File first = temp.newFile("full.tsv");
        Files.write(first.toPath(), ("software\tok\t15\tllvmpipe\nturnip-zink\tok\t192\tzink\n"
            + "battery\tturnip-zink\tproven\n" + PHONE).getBytes(StandardCharsets.UTF_8));
        first.setLastModified(1_000_000L);
        assertTrue(store.importResults(first));
        File second = temp.newFile("lent.tsv");
        Files.write(second.toPath(), ("software\tok\t15\tllvmpipe\nturnip-zink\tok\t192\tzink\n"
            + "battery\tvirgl\tproven\n" + PHONE).getBytes(StandardCharsets.UTF_8));
        second.setLastModified(9_000_000L);
        assertTrue(store.importResults(second));
        X11GpuProfileStore.Results now = store.results();
        assertNotNull(now.get("turnip-zink"));
        assertEquals("the benchmark's own time", 1_000_000L, now.timestamp);
        assertTrue(now.provenForBattery("virgl"));
        assertFalse(now.provenForBattery("turnip-zink"));
    }

    /** A run on Single screen (or by an older script) has four columns: Windows shows the off-screen result. */
    @Test public void fourColumnsShowTheOffScreenResultInAWindow() {
        X11GpuProfileStore.Results read = X11GpuProfileStore.Results.parse(
            "software\tok\t15\tllvmpipe\nturnip-zink\tok\t192\tzink\n", 1L);
        assertNotNull(read);
        assertNull(read.get("turnip-zink").window);
        assertEquals(192, read.get("turnip-zink").forRoute(true).score);
        assertEquals(192, read.get("turnip-zink").forRoute(false).score);
    }

    /** Results saved before the window columns existed still read, with no window result. */
    @Test public void olderSavedResultsStillRead() throws Exception {
        X11GpuProfileStore.Results read = X11GpuProfileStore.Results.fromJson(new org.json.JSONObject(
            "{\"timestamp\":5,\"profiles\":[{\"profile\":\"turnip-zink\",\"outcome\":\"ok\","
                + "\"score\":192,\"renderer\":\"zink\"}]}"));
        assertNotNull(read);
        assertEquals(5L, read.timestamp);
        assertNull(read.get("turnip-zink").window);
        assertNull(read.get("turnip-zink").xWindow);
        assertEquals(192, read.get("turnip-zink").forRoute(true).score);
    }

    /** An older script's file: it may have come with another phone's home folder. */
    @Test public void aFileThatNamesNoPhoneIsLeftAlone() throws Exception {
        File file = temp.newFile("unnamed.tsv");
        Files.write(file.toPath(), "software\tok\t15\tllvmpipe\nvirgl\tok\t192\tvirgl\n".getBytes(StandardCharsets.UTF_8));
        X11GpuProfileStore store = new X11GpuProfileStore(context);
        assertFalse(store.importResults(file));
        assertNull(store.results());
    }

    @Test public void aFileWithNothingReadableIsNoResult() {
        assertNull(X11GpuProfileStore.Results.parse("# only a header\n\n", 1L));
        assertFalse(new X11GpuProfileStore(context).importResults(new File(temp.getRoot(), "missing.tsv")));
    }

    @Test public void theProbesJsonGainsThePickAndWhatAnAppIsStartedWith() throws Exception {
        X11GpuProbe.Inputs adreno = new X11GpuProbe.Inputs();
        adreno.kgsl = true;
        adreno.mesaDri = true;
        adreno.virglServer = true;
        adreno.icdFiles = Collections.singletonList("freedreno_icd.aarch64.json");
        X11GpuProbe.Result gpu = X11GpuProbe.evaluate(adreno);
        X11GpuProfileStore store = new X11GpuProfileStore(context);
        store.setPick("virgl");

        X11LinuxAppRunner.GpuChoice used = X11LinuxAppRunner.installedEnv(gpu, "virgl", false, GraphicsEvidenceTest.untested());
        JSONObject json = gpu.toJson(used);
        store.putChoice(json, used, Collections.singleton("turnip-zink"));

        assertEquals("the probe's own fields stay", "turnip-zink", json.getString("recommended"));
        assertEquals("virgl", json.getString("pick"));
        assertEquals("virgl", json.getString("in_use"));
        assertEquals("GALLIUM_DRIVER=virpipe", json.getJSONArray("in_use_env").getString(0));
        assertEquals("turnip-zink", json.getJSONArray("froze").getString(0));
    }
}
