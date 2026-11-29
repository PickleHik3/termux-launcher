package com.termux.ai;

import androidx.annotation.NonNull;

/**
 * The pure half of the subject maker ({@link SubjectMaker}): the Layered photo's subject model
 * (BiRefNet-Lite) takes the photo resized to its input with the ImageNet normalisation, and
 * answers a 0..1 foreground probability that becomes an 8-bit grey mask (white = subject) at the
 * photo's aspect. The resize, the normalisation, the resample and the PNG are {@link DepthMath}'s.
 */
final class SubjectMath {
    private SubjectMath() {}

    /** The model's square input side. */
    static final int INPUT_SIDE = 1024;

    /**
     * Planar {@code [1,3,H,W]} floats for the graph: the photo resized BILINEAR to
     * {@code inW x inH}, divided by 255 and normalised with the ImageNet mean and standard deviation.
     */
    @NonNull
    static float[] preprocess(@NonNull int[] argb, int photoW, int photoH, int inW, int inH) {
        return preprocess(argb, photoW, photoH, inW, inH, SubjectModelProfile.Scale.DIVIDE_255);
    }

    /**
     * As above with the model's scale rule: 255, or the picture's own largest value (a picture
     * with no value above 0 is divided by 255).
     */
    @NonNull
    static float[] preprocess(@NonNull int[] argb, int photoW, int photoH, int inW, int inH,
                              @NonNull SubjectModelProfile.Scale scale) {
        return preprocess(argb, photoW, photoH, inW, inH, scale, SubjectModelProfile.Norm.IMAGENET);
    }

    /** The photo prepared for {@code profile}: its scale rule and its normalisation. */
    @NonNull
    static float[] preprocess(@NonNull int[] argb, int photoW, int photoH, int inW, int inH,
                              @NonNull SubjectModelProfile profile) {
        return preprocess(argb, photoW, photoH, inW, inH, profile.scale, profile.norm);
    }

    @NonNull
    static float[] preprocess(@NonNull int[] argb, int photoW, int photoH, int inW, int inH,
                              @NonNull SubjectModelProfile.Scale scale, @NonNull SubjectModelProfile.Norm norm) {
        float[] hwc = DepthMath.resizeRgb(argb, photoW, photoH, inW, inH, DepthMath.Filter.BILINEAR);
        float divisor = 255f;
        if (scale == SubjectModelProfile.Scale.DIVIDE_MAX) {
            float max = 0f;
            for (float v : hwc) max = Math.max(max, v);
            if (max > 0f) divisor = max;
        }
        float inv = 1f / divisor;
        int plane = inW * inH;
        float[] out = new float[3 * plane];
        for (int i = 0; i < plane; i++) {
            for (int c = 0; c < 3; c++) {
                float v = hwc[i * 3 + c] * inv;
                if (norm == SubjectModelProfile.Norm.IMAGENET) v = (v - DepthMath.MEAN[c]) / DepthMath.STD[c];
                else if (norm == SubjectModelProfile.Norm.MINUS_HALF) v -= 0.5f;
                out[c * plane + i] = v;
            }
        }
        return out;
    }

    /**
     * The graph's output plane after the model's output rule, in place: {@code AS_IS} leaves it,
     * {@code MIN_MAX} subtracts the minimum and divides by the range (a flat plane becomes all zero).
     */
    @NonNull
    static float[] applyOutput(@NonNull float[] plane, @NonNull SubjectModelProfile.Output rule) {
        if (rule != SubjectModelProfile.Output.MIN_MAX || plane.length == 0) return plane;
        float min = Float.POSITIVE_INFINITY;
        float max = Float.NEGATIVE_INFINITY;
        for (float v : plane) {
            if (v < min) min = v;
            if (v > max) max = v;
        }
        float range = max - min;
        if (!(range > 0f)) {
            java.util.Arrays.fill(plane, 0f);
            return plane;
        }
        for (int i = 0; i < plane.length; i++) plane[i] = (plane[i] - min) / range;
        return plane;
    }

    /**
     * The PNG bytes of an 8-bit grey mask from the graph's {@code rawW x rawH} foreground
     * probability (already through a sigmoid): 255 where the subject is certain, at
     * {@link DepthMath#outputSize} of the photo. Values outside 0..1 are clipped.
     */
    @NonNull
    static byte[] maskPng(@NonNull float[] probability, int rawW, int rawH, int photoW, int photoH) {
        int[] size = DepthMath.outputSize(photoW, photoH);
        float[] resampled = DepthMath.resamplePlane(probability, rawW, rawH, size[0], size[1]);
        return DepthMath.encodePng(DepthMath.toGray8(resampled), size[0], size[1], 1);
    }
}
