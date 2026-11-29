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
        float[] hwc = DepthMath.resizeRgb(argb, photoW, photoH, inW, inH, DepthMath.Filter.BILINEAR);
        return DepthMath.toNchw(hwc, inW, inH);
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
