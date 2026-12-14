package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Which models make a Layered photo's subject mask, and which accelerators they may be asked to run
 * on. The models are ormbg, U-2-Net and the SAM 2.1 Tiny image encoder (a timing-only run):
 * {@link #model} turns the shell's short name (or a catalogue id) into the catalogue id. Which of
 * ormbg and U-2-Net a phone uses when none is named is {@link TaiSubjectChoice}'s.
 */
public final class TaiSubjectModels {
    /** The shell's short names. */
    public static final String NAME_U2NET = "u2net";
    public static final String NAME_SAM2_ENCODER = "sam2-encoder";
    public static final String NAME_ORMBG = "ormbg";

    private TaiSubjectModels() {}

    /**
     * The catalogue id a request's {@code model} names: blank means ormbg, the model a phone tries
     * first; the short names {@code ormbg}, {@code u2net}, {@code sam2-encoder} and the catalogue
     * ids are known; anything else is {@code null}.
     */
    @Nullable
    public static String model(@Nullable String value) {
        if (value == null || value.trim().isEmpty()) return TaiModelCatalog.ORMBG_ID;
        String v = value.trim().toLowerCase(Locale.ROOT);
        if (NAME_U2NET.equals(v)) return TaiModelCatalog.U2NET_SUBJECT_ID;
        if (NAME_SAM2_ENCODER.equals(v)) return TaiModelCatalog.SAM2_TINY_ENCODER_ID;
        if (NAME_ORMBG.equals(v)) return TaiModelCatalog.ORMBG_ID;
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
