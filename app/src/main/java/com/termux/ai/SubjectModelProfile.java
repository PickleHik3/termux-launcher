package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What {@link SubjectMaker} needs to know about one subject model, as data: the square side of its
 * input, how the picture is scaled and normalised on the way in, what is done to the output, and
 * whether the output is a mask to write or only a run to time. {@link SubjectMath} applies each
 * rule; nothing else branches on a model.
 */
final class SubjectModelProfile {
    /** How the resized 0..255 picture is scaled before it is normalised. */
    enum Scale {
        /** Divide by 255. */
        DIVIDE_255,
        /** Divide by the picture's own largest value (U-2-Net's own preprocessing). */
        DIVIDE_MAX
    }

    /** What is done to the scaled 0..1 values. */
    enum Norm {
        /** Subtract the ImageNet mean and divide by its standard deviation, per channel. */
        IMAGENET,
        /** Subtract 0.5. */
        MINUS_HALF,
        /** Nothing. */
        NONE
    }

    /** What is done to the graph's output plane before it becomes a mask. */
    enum Output {
        /** Used as it is (already 0..1). */
        AS_IS,
        /** Subtract the plane's minimum and divide by its range; a flat plane becomes all zero. */
        MIN_MAX
    }

    static final SubjectModelProfile BIREFNET_LITE = new SubjectModelProfile(
        TaiModelCatalog.BIREFNET_LITE_ID, 1024, Scale.DIVIDE_255, Norm.IMAGENET, Output.AS_IS, true);
    static final SubjectModelProfile U2NET = new SubjectModelProfile(
        TaiModelCatalog.U2NET_SUBJECT_ID, 320, Scale.DIVIDE_MAX, Norm.IMAGENET, Output.AS_IS, true);
    static final SubjectModelProfile ORMBG = new SubjectModelProfile(
        TaiModelCatalog.ORMBG_ID, 1024, Scale.DIVIDE_255, Norm.NONE, Output.MIN_MAX, true);
    static final SubjectModelProfile DIS_ISNET = new SubjectModelProfile(
        TaiModelCatalog.DIS_ISNET_ID, 1024, Scale.DIVIDE_255, Norm.MINUS_HALF, Output.AS_IS, true);
    /** The SAM 2.1 Tiny image encoder: three feature maps, discarded this round, so a timing-only run. */
    static final SubjectModelProfile SAM2_ENCODER = new SubjectModelProfile(
        TaiModelCatalog.SAM2_TINY_ENCODER_ID, 1024, Scale.DIVIDE_255, Norm.IMAGENET, Output.AS_IS, false);

    private static final SubjectModelProfile[] ALL = {BIREFNET_LITE, U2NET, ORMBG, DIS_ISNET, SAM2_ENCODER};

    @NonNull final String id;
    /** The input's width and height. */
    final int inputSide;
    @NonNull final Scale scale;
    @NonNull final Norm norm;
    @NonNull final Output output;
    /** True when the output is a 0..1 foreground plane that becomes a mask file. */
    final boolean producesMask;

    private SubjectModelProfile(@NonNull String id, int inputSide, @NonNull Scale scale, @NonNull Norm norm,
                                @NonNull Output output, boolean producesMask) {
        this.id = id;
        this.inputSide = inputSide;
        this.scale = scale;
        this.norm = norm;
        this.output = output;
        this.producesMask = producesMask;
    }

    /** The profile of a catalogue id, or {@code null} for a model that is not a subject model. */
    @Nullable
    static SubjectModelProfile forId(@Nullable String modelId) {
        for (SubjectModelProfile profile : ALL) {
            if (profile.id.equals(modelId)) return profile;
        }
        return null;
    }
}
