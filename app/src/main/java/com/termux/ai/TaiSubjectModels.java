package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Which model makes a Layered photo's subject mask, and which accelerators it may be asked to run
 * on. The models are BiRefNet-Lite (the default), U-2-Net and the SAM 2.1 Tiny image encoder (a
 * timing-only run): {@link #model} turns the shell's short name (or a catalogue id) into the
 * catalogue id.
 */
public final class TaiSubjectModels {
    /** The shell's short names. */
    public static final String NAME_BIREFNET_LITE = "birefnet-lite";
    public static final String NAME_U2NET = "u2net";
    public static final String NAME_SAM2_ENCODER = "sam2-encoder";
    public static final String NAME_ORMBG = "ormbg";
    public static final String NAME_DIS_ISNET = "dis-isnet";

    private TaiSubjectModels() {}

    /** The catalogue id to use on a device whose RAM class is {@code ramClassBytes}. */
    @NonNull
    public static String choose(long ramClassBytes) {
        return TaiModelCatalog.BIREFNET_LITE_ID;
    }

    /**
     * The catalogue id a request's {@code model} names: blank means BiRefNet-Lite; the short names
     * {@code birefnet-lite}, {@code u2net}, {@code sam2-encoder} and the catalogue ids are known;
     * anything else is {@code null}.
     */
    @Nullable
    public static String model(@Nullable String value) {
        if (value == null || value.trim().isEmpty()) return choose(0L);
        String v = value.trim().toLowerCase(Locale.ROOT);
        if (NAME_BIREFNET_LITE.equals(v)) return TaiModelCatalog.BIREFNET_LITE_ID;
        if (NAME_U2NET.equals(v)) return TaiModelCatalog.U2NET_SUBJECT_ID;
        if (NAME_SAM2_ENCODER.equals(v)) return TaiModelCatalog.SAM2_TINY_ENCODER_ID;
        if (NAME_ORMBG.equals(v)) return TaiModelCatalog.ORMBG_ID;
        if (NAME_DIS_ISNET.equals(v)) return TaiModelCatalog.DIS_ISNET_ID;
        return isSubjectModel(v) ? v : null;
    }

    /** True for a subject model id the maker runs. */
    public static boolean isSubjectModel(@Nullable String modelId) {
        return SubjectModelProfile.forId(modelId) != null;
    }

    /** True when the model's run writes a mask (and so needs an output path); false for a timing-only run. */
    public static boolean writesMask(@Nullable String modelId) {
        SubjectModelProfile profile = SubjectModelProfile.forId(modelId);
        return profile != null && profile.producesMask;
    }

    /**
     * {@code "cpu"}, {@code "gpu"} or {@code "auto"} (GPU with the CPU for what the GPU refuses)
     * for a request's accelerator, blank meaning cpu; {@code null} for anything else.
     */
    @Nullable
    public static String accelerator(@Nullable String value) {
        if (value == null || value.trim().isEmpty()) return SubjectMaker.ACCELERATOR_CPU;
        String v = value.trim().toLowerCase(Locale.ROOT);
        if (SubjectMaker.ACCELERATOR_CPU.equals(v) || SubjectMaker.ACCELERATOR_GPU.equals(v)
            || SubjectMaker.ACCELERATOR_AUTO.equals(v)) {
            return v;
        }
        return null;
    }
}
