package com.termux.ai;

import android.os.Build;
import android.os.Process;
import android.util.Log;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * libtlphonon.so: Gradium's Phonon engine behind four calls (phonon-host/ in the repo, built by
 * scripts/build-phonon-host.sh). {@link PhononTtsRuntime} is its only caller and serialises them. A
 * failure is an {@link IllegalStateException} with the engine's own words.
 */
final class PhononNative {
    private static final String TAG = "TaiTts";

    /** Called from native code, on the thread that called {@link #speak}. */
    @Keep
    interface Sink {
        /** The next piece of 24 kHz mono audio; false ends the speech there. */
        boolean onAudio(@NonNull float[] samples);
    }

    /** Whether this phone can run it; read once, as it cannot change. */
    private static final class Support {
        static final boolean HERE = Process.is64Bit() && supported(Build.SUPPORTED_64_BIT_ABIS, readCpuInfo());
    }

    /**
     * Cores known to have the dot product, as {@code implementer:part}. Kernels before 4.15, which phones of
     * 2019 and 2020 still run, leave it out of the features they name. From pytorch/cpuinfo's list for the
     * same purpose (aarch64-isa.c), the ones in phones: Cortex-A65, A76, A77 and A76AE, HiSilicon's A76, Kryo
     * 485 and its relatives, Exynos M4 and M5.
     */
    private static final Set<String> DOT_PRODUCT_CORES = new HashSet<>(Arrays.asList(
        "0x41:0xd06", "0x41:0xd0b", "0x41:0xd0d", "0x41:0xd0e", "0x48:0xd40", "0x51:0x804", "0x51:0x805",
        "0x53:0x003", "0x53:0x004"));

    private static boolean loaded;

    private PhononNative() {}

    /** What is said where {@link #supported} answers no. */
    static final String UNSUPPORTED = "This phone's processor can't run Phonon.";

    static boolean supported() {
        return Support.HERE;
    }

    /**
     * The engine has no 32-bit build, and its arm64 one is compiled for processors with half-precision
     * arithmetic and the dot product ({@code fphp}, {@code asimdhp} and {@code asimddp} in
     * {@code /proc/cpuinfo}; most phones since 2019, but not the ones with only Cortex-A53 and A73
     * cores). On another it would not be slow, it would crash.
     */
    @VisibleForTesting
    static boolean supported(@NonNull String[] abis64, @NonNull String cpuInfo) {
        if (abis64.length == 0) return false;
        if ("x86_64".equals(abis64[0])) return true;
        if (!"arm64-v8a".equals(abis64[0])) return false;
        List<String> features = Collections.emptyList();
        boolean everyCoreKnown = true;
        int cores = 0;
        String implementer = "";
        int variant = 0;
        // One block a core, in the order implementer, variant, part.
        for (String line : cpuInfo.toLowerCase(Locale.ROOT).split("\n")) {
            int colon = line.indexOf(':');
            if (colon < 0) continue;
            String value = line.substring(colon + 1).trim();
            switch (line.substring(0, colon).trim()) {
                case "features":
                    if (features.isEmpty()) features = Arrays.asList(value.split("\\s+"));
                    break;
                case "cpu implementer":
                    implementer = value;
                    break;
                case "cpu variant":
                    variant = value.matches("0x[0-9a-f]") ? Integer.parseInt(value.substring(2), 16) : 0;
                    break;
                case "cpu part":
                    cores++;
                    everyCoreKnown &= hasDotProduct(implementer + ":" + value, variant);
                    break;
                default:
                    break;
            }
        }
        // A thread may move to any core, so one without it is one too many.
        boolean dotProduct = features.contains("asimddp") || cores > 0 && everyCoreKnown;
        return dotProduct && features.contains("fphp") && features.contains("asimdhp");
    }

    private static boolean hasDotProduct(@NonNull String core, int variant) {
        // The Cortex-A55 has it from its first revision on, the A75 from its second.
        if (core.equals("0x41:0xd05")) return variant >= 1;
        if (core.equals("0x41:0xd0a")) return variant >= 2;
        return DOT_PRODUCT_CORES.contains(core);
    }

    @NonNull
    private static String readCpuInfo() {
        StringBuilder out = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/cpuinfo"))) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) out.append(line).append('\n');
        } catch (IOException | SecurityException e) {
            Log.w(TAG, "could not read /proc/cpuinfo", e);
        }
        return out.toString();
    }

    /** Loads the library the first time; throws {@link IllegalStateException} where it cannot be. */
    static synchronized void ensureLibrary() {
        if (loaded) return;
        if (!supported()) throw new IllegalStateException(UNSUPPORTED);
        try {
            System.loadLibrary("tlphonon");
        } catch (UnsatisfiedLinkError e) {
            Log.w(TAG, "libtlphonon.so did not load", e);
            throw new IllegalStateException("The Phonon engine is missing from this build of the app.");
        }
        loaded = true;
    }

    /** Opens the model in {@code folder}; the answer goes to the other calls until {@link #close}. */
    static native long open(@NonNull String folder, @NonNull String weights, int threads);

    static native void addVoice(long handle, @NonNull String name, @NonNull String path);

    /** Speaks {@code text} into {@code sink}; returns when it is said or the sink has answered false. */
    static native void speak(long handle, @NonNull String text, @NonNull String voice, @NonNull Sink sink);

    static native void close(long handle);
}
