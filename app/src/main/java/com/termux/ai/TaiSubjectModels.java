package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Which model makes a Layered photo's subject mask, and which accelerators it may be asked to run
 * on. One model today (BiRefNet-Lite, 175 MB fp32): the chooser takes the RAM class so a smaller
 * graph can be added without changing its callers.
 */
public final class TaiSubjectModels {
    private TaiSubjectModels() {}

    /** The catalogue id to use on a device whose RAM class is {@code ramClassBytes}. */
    @NonNull
    public static String choose(long ramClassBytes) {
        return TaiModelCatalog.BIREFNET_LITE_ID;
    }

    /** True for a subject model id the maker runs. */
    public static boolean isSubjectModel(@Nullable String modelId) {
        return TaiModelCatalog.BIREFNET_LITE_ID.equals(modelId);
    }

    /** {@code "cpu"} or {@code "gpu"} for a request's accelerator (blank means cpu); {@code null} for anything else. */
    @Nullable
    public static String accelerator(@Nullable String value) {
        if (value == null || value.trim().isEmpty()) return SubjectMaker.ACCELERATOR_CPU;
        String v = value.trim().toLowerCase(java.util.Locale.ROOT);
        if (SubjectMaker.ACCELERATOR_CPU.equals(v) || SubjectMaker.ACCELERATOR_GPU.equals(v)) return v;
        return null;
    }
}
