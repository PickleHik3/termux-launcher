// Ported for Termux Launcher from Mel.kt of github.com/john-rocky/LiteRT-Models (tinyasr), Apache License 2.0.
// See THIRD_PARTY_NOTICES.md.
package com.termux.ai;

import androidx.annotation.NonNull;

import java.util.Arrays;

/**
 * TinyASR's front end: 80 log-mel values every 10 ms from 16 kHz sound in [-1, 1]. Frame {@code k}
 * looks at the 25 ms around {@code 10 ms * k}: the mean is taken off, the sound pre-emphasised
 * (0.97), windowed with a Hann window to the power of 0.85 and put through a 512-point FFT into 80
 * mel bands from 20 to 7600 Hz (the {@code 1127 ln(1 + f / 700)} scale, unnormalised triangles). The
 * start of the sound is mirrored; after its end comes silence. Not thread-safe: it reuses its scratch.
 */
final class TinyAsrFeatures {
    static final int SAMPLE_RATE = 16000;
    static final int HOP = 160;
    static final int BINS = 80;
    /** The value of every band in digital silence: {@code ln(2^-23)}. */
    static final float SILENCE = -15.942385f;
    private static final float FLOOR = 1.1920929e-7f;
    private static final int SIZE = 400;
    private static final int FFT = 512;
    /** How far a frame reaches before {@code k * HOP}. */
    private static final int BEFORE = 120;

    private static final float[] WINDOW = new float[SIZE];
    private static final int[] REVERSE = new int[FFT];
    private static final float[] COS = new float[FFT / 2];
    private static final float[] SIN = new float[FFT / 2];
    private static final int[] FIRST = new int[BINS];
    private static final float[][] WEIGHTS = new float[BINS][];

    static {
        for (int i = 0; i < SIZE; i++) {
            WINDOW[i] = (float) Math.pow(0.5 - 0.5 * Math.cos(2 * Math.PI * i / (SIZE - 1)), 0.85);
        }
        for (int i = 0; i < FFT; i++) REVERSE[i] = Integer.reverse(i) >>> 23;
        for (int i = 0; i < FFT / 2; i++) {
            COS[i] = (float) Math.cos(2 * Math.PI * i / FFT);
            SIN[i] = (float) -Math.sin(2 * Math.PI * i / FFT);
        }
        double low = mel(20.0);
        double step = (mel(7600.0) - low) / (BINS + 1);
        for (int j = 0; j < BINS; j++) {
            double left = low + j * step, centre = left + step, right = centre + step;
            float[] all = new float[FFT / 2];
            int first = -1, last = -1;
            for (int i = 0; i < all.length; i++) {
                double at = mel(i * (double) SAMPLE_RATE / FFT);
                if (at <= left || at >= right) continue;
                all[i] = (float) (at <= centre ? (at - left) / step : (right - at) / step);
                if (first < 0) first = i;
                last = i;
            }
            FIRST[j] = first;
            WEIGHTS[j] = Arrays.copyOfRange(all, first, last + 1);
        }
    }

    private final float[] re = new float[FFT];
    private final float[] im = new float[FFT];
    private final float[] x = new float[SIZE];

    private static double mel(double hz) {
        return 1127.0 * Math.log(1.0 + hz / 700.0);
    }

    /** Writes the first {@code frames} frames of {@code sound} to {@code out}, one after another. */
    void write(@NonNull float[] sound, int frames, @NonNull float[] out) {
        for (int k = 0; k < frames; k++) {
            if (k * HOP - BEFORE < sound.length) frame(sound, k, out, k * BINS);
            else Arrays.fill(out, k * BINS, (k + 1) * BINS, SILENCE);
        }
    }

    private void frame(@NonNull float[] sound, int k, @NonNull float[] out, int at) {
        float mean = 0f;
        for (int i = 0; i < SIZE; i++) {
            int p = k * HOP - BEFORE + i;
            if (p < 0) p = -1 - p;
            x[i] = p < sound.length ? sound[p] : 0f;
            mean += x[i];
        }
        mean /= SIZE;
        for (int i = 0; i < SIZE; i++) x[i] -= mean;
        for (int i = SIZE - 1; i > 0; i--) x[i] -= 0.97f * x[i - 1];
        x[0] *= 0.03f;

        for (int i = 0; i < FFT; i++) {
            int p = REVERSE[i];
            re[i] = p < SIZE ? x[p] * WINDOW[p] : 0f;
            im[i] = 0f;
        }
        for (int half = 1; half < FFT; half *= 2) {
            int stride = FFT / 2 / half;
            for (int a = 0; a < FFT; a += 2 * half) {
                for (int j = 0; j < half; j++) {
                    float c = COS[j * stride], s = SIN[j * stride];
                    int p = a + j, q = p + half;
                    float tr = re[q] * c - im[q] * s;
                    float ti = re[q] * s + im[q] * c;
                    re[q] = re[p] - tr;
                    im[q] = im[p] - ti;
                    re[p] += tr;
                    im[p] += ti;
                }
            }
        }
        for (int j = 0; j < BINS; j++) {
            float sum = 0f;
            float[] weights = WEIGHTS[j];
            for (int i = 0; i < weights.length; i++) {
                int b = FIRST[j] + i;
                sum += weights[i] * (re[b] * re[b] + im[b] * im[b]);
            }
            out[at + j] = (float) Math.log(Math.max(sum, FLOOR));
        }
    }
}
