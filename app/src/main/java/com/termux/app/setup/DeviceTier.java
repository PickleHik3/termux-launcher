package com.termux.app.setup;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.ai.TaiLoadBudget;
import com.termux.app.fragments.settings.termux.TaiGpuName;
import com.termux.app.x11.X11GpuProbe;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How capable this phone is, as the first launch decides what it starts with ({@link SetupState}).
 * {@link #decide} is pure; {@link #read} is the thin Android reader.
 *
 * <p>Thresholds (the spec's "Device detection and tiers"):
 * <ul>
 * <li>LOW: RAM under 4.5 GB; or a GPU / SoC on the virgl freeze tables of
 *     {@link X11GpuProbe} (Mali-G52, MT6768); or a SoC on the short low list below.</li>
 * <li>HIGH: RAM of 8 GB or more, not LOW, and a GPU that is not {@link #modestGpu}.</li>
 * <li>MID: everything else.</li>
 * </ul>
 * The RAM is the phone's advertised class (an "8 GB" phone reports about 7.4 GB of total memory),
 * which is what {@link TaiLoadBudget#ramClassBytes} rounds to.
 */
final class DeviceTier {

    enum Tier { LOW, MID, HIGH }

    static final long GIB = 1024L * 1024L * 1024L;
    /** Under this is LOW. */
    static final long LOW_RAM_BYTES = 4L * GIB + GIB / 2;
    /** At or above this, and not LOW, is HIGH. */
    static final long HIGH_RAM_BYTES = 8L * GIB;

    /**
     * The low list, matched on the SoC and board strings: these Helio names, and the part numbers of
     * the Exynos 850, 1080 and 1280, which a phone may give in place of the name {@link #EXYNOS} reads.
     */
    private static final String[] LOW_SOCS = {"mt6765", "mt6768", "mt6762", "s5e3830", "s5e9815", "s5e8825"};
    /** Snapdragon SM4xxx and below: SM4350 and under. */
    private static final int LOW_SM_MAX = 4350;
    private static final Pattern SM = Pattern.compile("sm(\\d{4})");
    /** Exynos 850, and the 1xxx line up to the 1280. */
    private static final Pattern EXYNOS = Pattern.compile("exynos\\s*-?(\\d{3,4})");

    private static final Pattern ADRENO = Pattern.compile("adreno\\D*(\\d{3})");
    private static final Pattern MODEST_MALI = Pattern.compile("mali-(t\\d|g(31|51|52|57)(?!\\d))");

    private DeviceTier() {}

    /**
     * @param ramBytes the phone's RAM class in bytes, 0 when unknown
     * @param soc      {@code Build.SOC_MODEL}, may be empty
     * @param hardware {@code Build.HARDWARE}, may be empty
     * @param gpu      the GL renderer, null when no GL context could name it
     */
    @NonNull
    static Tier decide(long ramBytes, @Nullable String soc, @Nullable String hardware,
                       @Nullable String gpu) {
        if (ramBytes > 0 && ramBytes < LOW_RAM_BYTES) return Tier.LOW;
        String platform = ((soc == null ? "" : soc) + " " + (hardware == null ? "" : hardware))
            .toLowerCase(Locale.ROOT);
        String renderer = gpu == null ? "" : gpu.toLowerCase(Locale.ROOT);
        for (String bad : X11GpuProbe.knownFreezeRenderers())
            if (renderer.contains(bad)) return Tier.LOW;
        for (String bad : X11GpuProbe.knownFreezePlatforms())
            if (platform.contains(bad)) return Tier.LOW;
        if (onLowList(platform)) return Tier.LOW;
        return ramBytes >= HIGH_RAM_BYTES && !modestGpu(renderer) ? Tier.HIGH : Tier.MID;
    }

    /**
     * The GPUs of budget phones, however much RAM they come with: Adreno below 630 and the 702,
     * Mali-T, G31, G51, G52 and G57, and PowerVR before the DXT series.
     */
    private static boolean modestGpu(@NonNull String renderer) {
        Matcher adreno = ADRENO.matcher(renderer);
        if (adreno.find()) {
            int number = Integer.parseInt(adreno.group(1));
            return number < 630 || number == 702;
        }
        return MODEST_MALI.matcher(renderer).find()
            || renderer.contains("powervr") && !renderer.contains("dxt");
    }

    private static boolean onLowList(@NonNull String platform) {
        for (String low : LOW_SOCS) if (platform.contains(low)) return true;
        Matcher sm = SM.matcher(platform);
        while (sm.find()) if (Integer.parseInt(sm.group(1)) <= LOW_SM_MAX) return true;
        Matcher exynos = EXYNOS.matcher(platform);
        while (exynos.find()) {
            int number = Integer.parseInt(exynos.group(1));
            if (number == 850 || (number >= 1000 && number <= 1280)) return true;
        }
        return false;
    }

    /**
     * Reads the phone. {@code withGpu} names the GL renderer, which makes a pbuffer context: only
     * from a worker thread. Without it the tier rests on RAM and SoC alone.
     */
    @NonNull
    @WorkerThread
    static Tier read(@NonNull Context context, boolean withGpu) {
        long total = 0L;
        ActivityManager manager = context.getSystemService(ActivityManager.class);
        if (manager != null) {
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            manager.getMemoryInfo(info);
            total = TaiLoadBudget.ramClassBytes(info.totalMem);
        }
        String soc = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && Build.SOC_MODEL != null
            ? Build.SOC_MODEL : "";
        String gpu = withGpu ? TaiGpuName.get() : null;
        return decide(total, soc, Build.HARDWARE, gpu);
    }
}
