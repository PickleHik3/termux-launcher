package com.termux.ai;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** What Phonon is given to say, how its audio is handed on, which phones it runs on and the files it needs. */
public class PhononTtsRuntimeTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void wrappedLinesAreOneSentenceAndABlankLineEndsOne() {
        assertEquals("The build is done and the tests passed.", PhononTtsRuntime.prose("The build is done\nand the  tests\r\npassed."));
        assertEquals("Results. All good.", PhononTtsRuntime.prose("Results\n\nAll good."));
        assertEquals("Is it done? Yes.", PhononTtsRuntime.prose("Is it done?\n \nYes."));
        assertEquals("He said \"stop.\" Then he left.", PhononTtsRuntime.prose("He said \"stop.\"\n\nThen he left."));
        assertEquals("The files: main.c", PhononTtsRuntime.prose("The files:\n\nmain.c"));
    }

    @Test
    public void aParagraphWithNothingToSayIsLeftOut() {
        assertEquals("", PhononTtsRuntime.prose(" \n--- !!\n\n***"));
        assertEquals("Before. After.", PhononTtsRuntime.prose("Before.\n\n-----\n\nAfter."));
    }

    private final List<float[]> handed = new ArrayList<>();
    private final List<Integer> indexes = new ArrayList<>();
    private int takes = Integer.MAX_VALUE;
    private boolean cancelled;

    private PhononTtsRuntime.Pieces pieces(float speed) {
        return new PhononTtsRuntime.Pieces(speed, (samples, count, index) -> {
            assertEquals(samples.length, count);
            handed.add(samples);
            indexes.add(index);
            return handed.size() < takes;
        }, () -> cancelled);
    }

    private static float[] frame(int at) {
        float[] out = new float[1920];
        for (int i = 0; i < out.length; i++) out[i] = at * out.length + i;
        return out;
    }

    @Test
    public void theFirstPieceComesSoonerThanTheRestAndNoSampleIsLost() {
        PhononTtsRuntime.Pieces pieces = pieces(1f);
        for (int i = 0; i < 20; i++) assertTrue(pieces.onAudio(frame(i)));
        pieces.finish();
        assertEquals(4 * 1920, handed.get(0).length);
        assertTrue(handed.get(1).length >= 12_000);
        List<Integer> counted = new ArrayList<>();
        int next = 0;
        for (float[] piece : handed) {
            counted.add(counted.size());
            for (float sample : piece) assertEquals(next++, sample, 0f);
        }
        // Each piece may become a file named by its number.
        assertEquals(counted, indexes);
        assertEquals(20 * 1920, next);
        assertEquals(next, pieces.samples);
        assertFalse(pieces.stopped);
        assertTrue(pieces.firstAtMs > 0L);
    }

    @Test
    public void aStopIsHeardInTheMiddleOfASentence() {
        PhononTtsRuntime.Pieces pieces = pieces(1f);
        assertTrue(pieces.onAudio(frame(0)));
        cancelled = true;
        // Also while a piece is still being put together, before the next is handed over.
        assertFalse(pieces.onAudio(frame(1)));
        pieces.finish();
        assertTrue(pieces.stopped);
        assertTrue(handed.isEmpty());
    }

    @Test
    public void aSinkThatTakesNoMoreEndsIt() {
        takes = 1;
        PhononTtsRuntime.Pieces pieces = pieces(1f);
        int made = 0;
        while (pieces.onAudio(frame(made))) made++;
        pieces.finish();
        assertEquals(1, handed.size());
        assertTrue(pieces.stopped);
    }

    @Test
    public void nothingSaidHandsOverNothing() {
        pieces(1f).finish();
        pieces(1.5f).finish();
        assertTrue(handed.isEmpty());
    }

    private static final String[] ARM = {"arm64-v8a"};
    private static final String HALF_PRECISION = "fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm lrcpc dcpop";

    /** One core as /proc/cpuinfo writes it. */
    private static String core(String features, String implementer, String variant, String part) {
        return "processor\t: 0\nBogoMIPS\t: 38.40\nFeatures\t: " + features + "\nCPU implementer\t: " + implementer
            + "\nCPU architecture: 8\nCPU variant\t: " + variant + "\nCPU part\t: " + part + "\nCPU revision\t: 14\n\n";
    }

    @Test
    public void aProcessorWhoseKernelNamesTheInstructionsRunsIt() {
        String unknown = core(HALF_PRECISION + " asimddp", "0x99", "0x0", "0x001");
        assertTrue(PhononNative.supported(ARM, unknown));
        assertFalse(PhononNative.supported(new String[0], unknown));
        assertFalse(PhononNative.supported(ARM, core(HALF_PRECISION.replace(" asimdhp", "") + " asimddp", "0x51", "0xd", "0x804")));
        assertFalse(PhononNative.supported(ARM, ""));
        assertTrue(PhononNative.supported(new String[] {"x86_64", "arm64-v8a"}, ""));
    }

    @Test
    public void anOlderKernelsProcessorGoesByItsCores() {
        // The HTC 5G Hub (Snapdragon 855, kernel 4.14): it has the dot product and does not say so.
        String silver = core(HALF_PRECISION, "0x51", "0xd", "0x805"), gold = core(HALF_PRECISION, "0x51", "0xd", "0x804");
        assertTrue(PhononNative.supported(ARM, silver + silver + gold + gold));
        // One core without it is enough to crash on.
        assertFalse(PhononNative.supported(ARM, silver + core(HALF_PRECISION, "0x53", "0x1", "0x002")));
        assertFalse(PhononNative.supported(ARM, core(HALF_PRECISION, "0x41", "0x0", "0xd05")));
        assertTrue(PhononNative.supported(ARM, core(HALF_PRECISION, "0x41", "0x1", "0xd05") + core(HALF_PRECISION, "0x41", "0x2", "0xd0a")));
        assertFalse(PhononNative.supported(ARM, core(HALF_PRECISION, "0x41", "0x1", "0xd0a")));
        // A phone of 2017: neither is named and its cores have neither.
        assertFalse(PhononNative.supported(ARM, core("fp asimd evtstrm aes pmull sha1 sha2 crc32", "0x41", "0x0", "0xd03")));
    }

    @Test
    public void itsDownloadIsTakenForAModelAndAnotherGgufIsNot() throws Exception {
        String architecture = TaiModelCatalog.get(TaiModelCatalog.PHONON_TTS_ID).architecture;
        File weights = new File(tmp.newFolder(), PhononTtsRuntime.WEIGHTS_FILE);
        byte[] bytes = new byte[2 << 20];
        System.arraycopy(new byte[] {'G', 'G', 'U', 'F', 3}, 0, bytes, 0, 5);
        Files.write(weights.toPath(), bytes);
        assertTrue(TaiModelDownloader.looksLikeModelFile(weights, weights.getName(), architecture));
        // One got by its address names no engine.
        assertFalse(TaiModelDownloader.looksLikeModelFile(weights, weights.getName(), ""));
        System.arraycopy("<html>".getBytes(java.nio.charset.StandardCharsets.US_ASCII), 0, bytes, 0, 6);
        Files.write(weights.toPath(), bytes);
        assertFalse(TaiModelDownloader.looksLikeModelFile(weights, weights.getName(), architecture));
    }

    @Test
    public void theCatalogueBringsEveryFileALoadNeeds() throws Exception {
        TaiModelCatalog.CatalogEntry entry = TaiModelCatalog.get(TaiModelCatalog.PHONON_TTS_ID);
        List<String> names = new ArrayList<>();
        for (TaiModelCatalog.CatalogEntry.Sidecar sidecar : entry.sidecars) names.add(sidecar.localName);
        assertEquals(Arrays.asList(PhononTtsRuntime.SIDECAR_FILES), names);
        File model = new File(tmp.newFolder(), PhononTtsRuntime.WEIGHTS_FILE);
        for (String name : names) Files.write(new File(model.getParentFile(), name).toPath(), new byte[] {1});
        assertEquals(Collections.<String>emptyList(), TtsRuntime.missing(model, PhononTtsRuntime.SIDECAR_FILES));
        for (String voice : TaiTtsVoices.PHONON.names()) assertTrue(voice, names.contains(PhononTtsRuntime.voiceFile(voice)));
    }
}
