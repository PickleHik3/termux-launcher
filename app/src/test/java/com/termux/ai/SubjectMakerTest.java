package com.termux.ai;

import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class SubjectMakerTest {
    private static final long MB = 1024L * 1024L;
    private static final long GB = 1024L * MB;
    private static final String MODEL_ID = TaiModelCatalog.U2NET_SUBJECT_ID;

    @Rule public TemporaryFolder folder = new TemporaryFolder();

    /** A graph whose probability rises left to right (0 at the left edge, 1 at the right). */
    private static class FakeGraph implements DepthMaker.Graph {
        final int w = 16;
        final int h = 8;
        volatile int closed;
        volatile boolean cancelled;
        boolean fail;
        boolean waitForCancel;
        Runnable duringRun = () -> { };

        @Override public int[] inputSize() { return new int[] {w, h}; }
        @Override public int[] outputPlane() { return new int[] {h, w}; }

        @Override
        public float[] run(float[] nchw) throws IOException {
            assertEquals(3 * w * h, nchw.length);
            duringRun.run();
            if (waitForCancel) {
                long end = System.nanoTime() + 5_000_000_000L;
                while (!cancelled && System.nanoTime() < end) {
                    try {
                        Thread.sleep(2L);
                    } catch (InterruptedException e) {
                        throw new IOException(e);
                    }
                }
            }
            if (fail) throw new IOException("boom");
            if (cancelled) throw new IOException("cancelled inside the run");
            float[] out = new float[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) out[y * w + x] = x / (float) (w - 1);
            }
            return out;
        }

        @Override public void cancel() { cancelled = true; }
        @Override public void close() { closed++; }
    }

    private static final class FakeProbe implements SubjectMemoryGuard.Probe {
        volatile long available;
        volatile boolean low;

        FakeProbe(long available) {
            this.available = available;
        }

        @Override public long availableBytes() { return available; }
        @Override public boolean lowMemory() { return low; }
    }

    private static final SubjectMaker.ProcessMemory PROCESS = new SubjectMaker.ProcessMemory() {
        @Override public long rssBytes() { return 120L * MB; }
        @Override public long peakRssBytes() { return 2100L * MB; }
    };

    private static DepthMaker.PhotoDecoder photo(int w, int h) {
        return file -> new DepthMaker.Photo(new int[w * h], w, h);
    }

    private static final DepthMaker.Progress QUIET = (stage, percent) -> { };

    private File model() throws IOException {
        return folder.newFile("model.tflite");
    }

    private File out() {
        return new File(folder.getRoot(), "mask.png");
    }

    private SubjectMaker maker(FakeGraph graph, FakeProbe probe, List<String> asked) {
        return new SubjectMaker((accelerator, profile) -> {
            if (asked != null) asked.add(accelerator);
            return f -> graph;
        }, photo(400, 300), PROCESS, probe, SubjectMemoryGuard.FLOOR_BYTES, 2L);
    }

    private static int guardThreads() {
        int alive = 0;
        for (Thread t : Thread.getAllStackTraces().keySet()) {
            if ("tai-subject-guard".equals(t.getName()) && t.isAlive()) alive++;
        }
        return alive;
    }

    @Test
    public void makesAMaskWhiteWhereTheSubjectAndReportsTheMeasurements() throws Exception {
        FakeGraph graph = new FakeGraph();
        List<String> asked = new ArrayList<>();
        List<String> stages = new ArrayList<>();
        SubjectMaker.Result result = maker(graph, new FakeProbe(4L * GB), asked)
            .make(MODEL_ID, folder.newFile("p.jpg"), model(), out(), "cpu", (stage, percent) -> stages.add(stage));
        assertTrue(result.code + " " + result.message, result.ok);
        assertFalse(result.cancelled);
        assertEquals(SubjectMaker.CODE_OK, result.code);
        assertEquals(MODEL_ID, result.model);
        assertEquals("cpu", result.acceleratorRequested);
        assertEquals("cpu", result.acceleratorUsed);
        assertEquals(java.util.Collections.singletonList("cpu"), asked);
        assertTrue(result.loadMs >= 0L && result.inferenceMs >= 0L);
        assertTrue(result.totalMs >= result.loadMs + result.inferenceMs);
        assertEquals(120L * MB, result.rssBeforeBytes);
        assertEquals(2100L * MB, result.hwmAfterBytes);
        assertEquals(4L * GB, result.lowestAvailableBytes);
        assertEquals(1, graph.closed);
        assertEquals(java.util.Arrays.asList("loading", "running", "writing", "writing"), stages);
        SubjectMathTest.Grey mask = SubjectMathTest.readGrey(Files.readAllBytes(out().toPath()));
        // The photo is 400x300, so the mask is too; probability rises to the right, so the right is white.
        assertEquals(400, mask.width);
        assertEquals(300, mask.height);
        assertTrue((mask.pixels[150 * 400 + 2] & 0xFF) < 15);
        assertTrue((mask.pixels[150 * 400 + 397] & 0xFF) > 240);
        assertFalse(new File(out().getPath() + ".tmp").exists());
        assertEquals(0, guardThreads());
    }

    @Test
    public void aGpuRunAsksTheGpuOpener() throws Exception {
        List<String> asked = new ArrayList<>();
        SubjectMaker.Result result = maker(new FakeGraph(), new FakeProbe(4L * GB), asked)
            .make(MODEL_ID, folder.newFile("p.jpg"), model(), out(), "gpu", QUIET);
        assertTrue(result.ok);
        assertEquals("gpu", result.acceleratorRequested);
        assertEquals("gpu", result.acceleratorUsed);
        assertEquals(java.util.Collections.singletonList("gpu"), asked);
    }

    @Test
    public void aGpuGraphThatCannotBeMadeIsReportedAndNeverFallsBackToTheCpu() throws Exception {
        List<String> asked = new ArrayList<>();
        SubjectMaker maker = new SubjectMaker((accelerator, profile) -> {
            asked.add(accelerator);
            return f -> {
                throw new IOException("OpenCL not available");
            };
        }, photo(400, 300), PROCESS, new FakeProbe(4L * GB), SubjectMemoryGuard.FLOOR_BYTES, 2L);
        SubjectMaker.Result result = maker.make(MODEL_ID, folder.newFile("p.jpg"), model(), out(), "gpu", QUIET);
        assertFalse(result.ok);
        assertEquals(SubjectMaker.CODE_GPU_UNAVAILABLE, result.code);
        assertTrue(result.message.contains("OpenCL not available"));
        assertEquals("gpu", result.acceleratorRequested);
        assertEquals("", result.acceleratorUsed);
        assertEquals(java.util.Collections.singletonList("gpu"), asked);
        assertTrue(result.loadMs >= 0L);
        assertEquals(2100L * MB, result.hwmAfterBytes);
        assertFalse(out().exists());
    }

    @Test
    public void aNativeLinkageErrorFromTheGraphIsAFailureNotACrash() throws Exception {
        SubjectMaker maker = new SubjectMaker((accelerator, profile) -> f -> {
            throw new UnsatisfiedLinkError("libLiteRt.so");
        }, photo(400, 300), PROCESS, new FakeProbe(4L * GB), SubjectMemoryGuard.FLOOR_BYTES, 2L);
        SubjectMaker.Result result = maker.make(MODEL_ID, folder.newFile("p.jpg"), model(), out(), "gpu", QUIET);
        assertEquals(SubjectMaker.CODE_GPU_UNAVAILABLE, result.code);
        assertTrue(result.message.contains("libLiteRt.so"));
    }

    @Test
    public void cancelBeforeTheRunLeavesNoFile() throws Exception {
        FakeGraph graph = new FakeGraph();
        SubjectMaker maker = maker(graph, new FakeProbe(4L * GB), null);
        maker.cancel();
        SubjectMaker.Result result = maker.make(MODEL_ID, folder.newFile("p.jpg"), model(), out(), "cpu", QUIET);
        assertFalse(result.ok);
        assertTrue(result.cancelled);
        assertEquals(SubjectMaker.CODE_CANCELLED, result.code);
        assertFalse(out().exists());
        assertFalse(new File(out().getPath() + ".tmp").exists());
        assertEquals(0, graph.closed);
        assertEquals(0, guardThreads());
    }

    @Test
    public void cancelDuringTheRunStopsTheGraphAndLeavesNoFile() throws Exception {
        FakeGraph graph = new FakeGraph();
        SubjectMaker maker = maker(graph, new FakeProbe(4L * GB), null);
        graph.duringRun = maker::cancel;
        SubjectMaker.Result result = maker.make(MODEL_ID, folder.newFile("p.jpg"), model(), out(), "cpu", QUIET);
        assertTrue(result.cancelled);
        assertEquals(SubjectMaker.CODE_CANCELLED, result.code);
        assertTrue(graph.cancelled);
        assertEquals(1, graph.closed);
        assertFalse(out().exists());
        assertFalse(new File(out().getPath() + ".tmp").exists());
        // The measurements are there on a cancel too.
        assertEquals(120L * MB, result.rssBeforeBytes);
        assertTrue(result.inferenceMs >= 0L);
    }

    @Test
    public void aFailedRunLeavesNoFileAndKeepsItsMeasurements() throws Exception {
        FakeGraph graph = new FakeGraph();
        graph.fail = true;
        SubjectMaker.Result result = maker(graph, new FakeProbe(4L * GB), null)
            .make(MODEL_ID, folder.newFile("p.jpg"), model(), out(), "cpu", QUIET);
        assertFalse(result.ok);
        assertEquals(SubjectMaker.CODE_RUN_FAILED, result.code);
        assertEquals("boom", result.message);
        assertEquals(1, graph.closed);
        assertFalse(out().exists());
        assertEquals(2100L * MB, result.hwmAfterBytes);
        assertEquals(4L * GB, result.lowestAvailableBytes);
    }

    @Test
    public void anUnreadablePhotoIsReported() throws Exception {
        SubjectMaker maker = new SubjectMaker((accelerator, profile) -> f -> new FakeGraph(), file -> {
            throw new IOException("Not an image: p.jpg");
        }, PROCESS, new FakeProbe(4L * GB), SubjectMemoryGuard.FLOOR_BYTES, 2L);
        SubjectMaker.Result result = maker.make(MODEL_ID, folder.newFile("p.jpg"), model(), out(), "cpu", QUIET);
        assertEquals(SubjectMaker.CODE_PHOTO_UNREADABLE, result.code);
        assertFalse(out().exists());
    }

    @Test
    public void lowMemoryAtTheStartRefusesTheRunWithAPlainMessage() throws Exception {
        FakeGraph graph = new FakeGraph();
        SubjectMaker.Result result = maker(graph, new FakeProbe(900L * MB), null)
            .make(MODEL_ID, folder.newFile("p.jpg"), model(), out(), "cpu", QUIET);
        assertFalse(result.ok);
        assertFalse(result.cancelled);
        assertEquals(SubjectMaker.CODE_INSUFFICIENT_MEMORY, result.code);
        assertTrue(result.message.toLowerCase().contains("memory"));
        assertEquals(900L * MB, result.lowestAvailableBytes);
        assertFalse(out().exists());
        assertEquals(0, graph.closed);
        assertEquals(0, guardThreads());
    }

    @Test
    public void memoryFallingDuringTheRunCancelsTheGraph() throws Exception {
        FakeGraph graph = new FakeGraph();
        FakeProbe probe = new FakeProbe(4L * GB);
        graph.waitForCancel = true;
        graph.duringRun = () -> probe.available = 800L * MB;
        SubjectMaker.Result result = maker(graph, probe, null)
            .make(MODEL_ID, folder.newFile("p.jpg"), model(), out(), "cpu", QUIET);
        assertFalse(result.ok);
        assertEquals(SubjectMaker.CODE_INSUFFICIENT_MEMORY, result.code);
        assertTrue(graph.cancelled);
        assertEquals(1, graph.closed);
        assertEquals(800L * MB, result.lowestAvailableBytes);
        assertFalse(out().exists());
        assertEquals(0, guardThreads());
    }

    @Test
    public void memoryUnderTheHardFloorEndsTheProcessThroughTheInjectedKiller() throws Exception {
        FakeGraph graph = new FakeGraph();
        FakeProbe probe = new FakeProbe(4L * GB);
        graph.waitForCancel = false;
        java.util.concurrent.atomic.AtomicInteger kills = new java.util.concurrent.atomic.AtomicInteger();
        graph.duringRun = () -> {
            probe.available = 500L * MB;
            long end = System.nanoTime() + 2_000_000_000L;
            while (kills.get() == 0 && System.nanoTime() < end) {
                try {
                    Thread.sleep(2L);
                } catch (InterruptedException e) {
                    return;
                }
            }
        };
        SubjectMaker maker = new SubjectMaker((accelerator, profile) -> f -> graph, photo(400, 300), PROCESS, probe,
            SubjectMemoryGuard.FLOOR_BYTES, SubjectMemoryGuard.HARD_FLOOR_BYTES, SubjectMemoryGuard.GRACE_MS, 2L,
            kills::incrementAndGet);
        SubjectMaker.Result result = maker.make(MODEL_ID, folder.newFile("p.jpg"), model(), out(), "gpu", QUIET);
        assertEquals(1, kills.get());
        assertEquals(SubjectMaker.CODE_INSUFFICIENT_MEMORY, result.code);
        assertFalse(out().exists());
        assertEquals(0, guardThreads());
    }

    @Test
    public void theSystemLowMemoryFlagStopsTheRunToo() throws Exception {
        FakeProbe probe = new FakeProbe(4L * GB);
        probe.low = true;
        SubjectMaker.Result result = maker(new FakeGraph(), probe, null)
            .make(MODEL_ID, folder.newFile("p.jpg"), model(), out(), "cpu", QUIET);
        assertEquals(SubjectMaker.CODE_INSUFFICIENT_MEMORY, result.code);
    }

    @Test
    public void theResultSurvivesItsJsonRoundTripWithEveryMeasurement() throws Exception {
        SubjectMaker.Result result = new SubjectMaker.Result(false, false, SubjectMaker.CODE_INSUFFICIENT_MEMORY,
            "Not enough free memory", MODEL_ID, "gpu", "gpu", 4100L, 2300L, 6600L, 120L * MB, 2100L * MB, 900L * MB, true, 600L * MB, 300L * MB);
        JSONObject json = new JSONObject(result.toJson().toString());
        for (String key : new String[] {"ok", "cancelled", "code", "message", "model", "acceleratorRequested",
            "acceleratorUsed", "loadMs", "inferenceMs", "totalMs", "rssBeforeBytes", "hwmAfterBytes",
            "lowestAvailableBytes", "maskWritten", "floorBytes", "hardFloorBytes"}) {
            assertTrue(key, json.has(key));
        }
        SubjectMaker.Result back = SubjectMaker.Result.fromJson(json, "x", "cpu");
        assertFalse(back.ok);
        assertEquals(SubjectMaker.CODE_INSUFFICIENT_MEMORY, back.code);
        assertEquals("Not enough free memory", back.message);
        assertEquals(MODEL_ID, back.model);
        assertEquals("gpu", back.acceleratorRequested);
        assertEquals("gpu", back.acceleratorUsed);
        assertEquals(4100L, back.loadMs);
        assertEquals(2300L, back.inferenceMs);
        assertEquals(6600L, back.totalMs);
        assertEquals(120L * MB, back.rssBeforeBytes);
        assertEquals(2100L * MB, back.hwmAfterBytes);
        assertEquals(900L * MB, back.lowestAvailableBytes);
        assertEquals(600L * MB, back.floorBytes);
        assertEquals(300L * MB, back.hardFloorBytes);
        assertTrue(back.maskWritten);
    }

    @Test
    public void aMissingResultBecomesAnIncompleteFailureNotACrash() {
        SubjectMaker.Result result = SubjectMaker.Result.fromJson(null, MODEL_ID, "cpu");
        assertFalse(result.ok);
        assertEquals(TaiSubjectRuns.CODE_INCOMPLETE, result.code);
        assertEquals(MODEL_ID, result.model);
        assertEquals(SubjectMaker.UNKNOWN, result.totalMs);
        assertNotNull(result.message);
    }

    @Test
    public void theEncoderIsTimedAndWritesNoFileWhateverTheOutputShape() throws Exception {
        // The encoder's outputs are not a mask plane: the graph hands back nothing and no check rejects it.
        FakeGraph graph = new FakeGraph() {
            @Override public float[] run(float[] nchw) { return new float[0]; }
        };
        List<String> asked = new ArrayList<>();
        File missing = new File(folder.getRoot(), "none.png");
        SubjectMaker.Result result = maker(graph, new FakeProbe(4L * GB), asked)
            .make(TaiModelCatalog.SAM2_TINY_ENCODER_ID, folder.newFile("p.jpg"), model(), null, "auto", QUIET);
        assertTrue(result.code + " " + result.message, result.ok);
        assertFalse(result.maskWritten);
        assertEquals("auto", result.acceleratorRequested);
        assertEquals("gpu+cpu", result.acceleratorUsed);
        assertEquals(java.util.Collections.singletonList("auto"), asked);
        assertTrue(result.inferenceMs >= 0L && result.loadMs >= 0L);
        assertEquals(1, graph.closed);
        assertFalse(missing.exists());
        assertEquals(0, folder.getRoot().listFiles((d, n) -> n.endsWith(".png") || n.endsWith(".tmp")).length);
    }

    @Test
    public void theEncoderGivenAnOutputSavesItsFeaturesForTheTaps() throws Exception {
        FakeGraph graph = new FakeGraph() {
            @Override public float[] run(float[] nchw) {
                float[] all = new float[SamEmbedding.VALUES];
                all[0] = 1.5f;
                all[all.length - 1] = -2f;
                return all;
            }
        };
        File features = new File(folder.getRoot(), SamEmbedding.FILE);
        SubjectMaker.Result result = maker(graph, new FakeProbe(4L * GB), null)
            .make(TaiModelCatalog.SAM2_TINY_ENCODER_ID, folder.newFile("p.jpg"), model(), features, "gpu", QUIET);
        assertTrue(result.code + " " + result.message, result.ok);
        assertTrue(result.maskWritten);
        assertEquals(SamEmbedding.BYTES, features.length());
        float[][] maps = SamEmbedding.read(features);
        assertEquals(1.5f, maps[0][0], 0f);
        assertEquals(-2f, maps[2][maps[2].length - 1], 0f);
        assertFalse(new File(features.getPath() + ".tmp").exists());
    }

    @Test
    public void theEncoderWithTheWrongNumberOfValuesWritesNothing() throws Exception {
        FakeGraph graph = new FakeGraph() {
            @Override public float[] run(float[] nchw) { return new float[12]; }
        };
        File features = new File(folder.getRoot(), SamEmbedding.FILE);
        SubjectMaker.Result result = maker(graph, new FakeProbe(4L * GB), null)
            .make(TaiModelCatalog.SAM2_TINY_ENCODER_ID, folder.newFile("p.jpg"), model(), features, "cpu", QUIET);
        assertFalse(result.ok);
        assertEquals(SubjectMaker.CODE_WRITE_FAILED, result.code);
        assertFalse(features.exists());
        assertFalse(new File(features.getPath() + ".tmp").exists());
    }

    @Test
    public void theResultSaysWhichFloorsTheRunHadAndALoweredFloorLetsAnOrdinaryDipThrough() throws Exception {
        // 1.2 GB free: under the default 1.5 GB soft floor, over a 1 GB floor (hard 512 MB).
        FakeProbe probe = new FakeProbe(GB + 200L * MB);
        probe.low = true;
        SubjectMaker.Result lowered = maker(new FakeGraph(), probe, null)
            .make(MODEL_ID, folder.newFile("p.jpg"), model(), out(), "cpu", 1024L, QUIET);
        assertTrue(lowered.code + " " + lowered.message, lowered.ok);
        assertEquals(1024L * MB, lowered.floorBytes);
        assertEquals(512L * MB, lowered.hardFloorBytes);
        SubjectMaker.Result plain = maker(new FakeGraph(), probe, null)
            .make(MODEL_ID, folder.newFile("q.jpg"), new File(folder.getRoot(), "model.tflite"), out(), "cpu", QUIET);
        assertEquals(SubjectMaker.CODE_INSUFFICIENT_MEMORY, plain.code);
        assertEquals(SubjectMemoryGuard.FLOOR_BYTES, plain.floorBytes);
        assertEquals(SubjectMemoryGuard.HARD_FLOOR_BYTES, plain.hardFloorBytes);
    }

    @Test
    public void aMaskModelWritesAMaskAndSaysSo() throws Exception {
        SubjectMaker.Result result = maker(new FakeGraph(), new FakeProbe(4L * GB), null)
            .make(TaiModelCatalog.U2NET_SUBJECT_ID, folder.newFile("p.jpg"), model(), out(), "gpu", QUIET);
        assertTrue(result.code + " " + result.message, result.ok);
        assertTrue(result.maskWritten);
        assertTrue(out().exists());
    }

    @Test
    public void aMaskModelWithNoOutputPathIsRefusedAndANonSubjectModelToo() throws Exception {
        SubjectMaker maker = maker(new FakeGraph(), new FakeProbe(4L * GB), null);
        File model = model();
        assertFalse(maker.make(TaiModelCatalog.U2NET_SUBJECT_ID, folder.newFile("p.jpg"), model, null, "cpu", QUIET).ok);
        assertEquals(SubjectMaker.CODE_MODEL_UNUSABLE,
            maker.make("u2net", folder.newFile("q.jpg"), model, out(), "cpu", QUIET).code);
    }

    @Test
    public void processMemoryIsReadFromTheStatusLines() {
        String status = "Name:\tapp\nVmPeak:\t 9999 kB\nVmHWM:\t  2048 kB\nVmRSS:\t  1024 kB\n";
        assertEquals(1024L * 1024L, SubjectMaker.parseKb(status, "VmRSS"));
        assertEquals(2048L * 1024L, SubjectMaker.parseKb(status, "VmHWM"));
        assertEquals(SubjectMaker.UNKNOWN, SubjectMaker.parseKb(status, "VmSwap"));
        assertEquals(SubjectMaker.UNKNOWN, SubjectMaker.parseKb(null, "VmRSS"));
        assertEquals(SubjectMaker.UNKNOWN, SubjectMaker.parseKb("VmRSS: lots kB", "VmRSS"));
    }
}
