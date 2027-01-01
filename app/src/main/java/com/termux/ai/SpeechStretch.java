package com.termux.ai;

import androidx.annotation.NonNull;

/**
 * Speech faster or slower at the same pitch, for a voice whose engine has one pace: waveform-similarity
 * overlap-add (WSOLA). The output is built from 30 ms pieces, each faded into the next over half its
 * length. The pieces are taken from the input {@code speed} times as far apart as they are laid down,
 * each moved by up to 8 ms to where it continues the one before most closely, so the voice's own
 * periods line up and nothing buzzes. Audio goes in as it is made and comes out as soon as it is settled.
 */
final class SpeechStretch {
    private final float speed;
    /** Half a piece: how far apart pieces are laid down, and how long two overlap. */
    private final int hop;
    private final int reach;
    private final float[] fadeIn;
    /** The input not needed any more is dropped; {@link #dropped} counts it. */
    private float[] input = new float[0];
    private int length;
    private long dropped;
    /** Pieces laid down so far. */
    private long pieces;
    /** Where in the input the last piece's second half begins, which the next one fades out of. */
    private long tail;

    SpeechStretch(int sampleRate, float speed) {
        this.speed = speed;
        hop = sampleRate * 15 / 1000;
        reach = sampleRate * 8 / 1000;
        fadeIn = new float[hop];
        for (int i = 0; i < hop; i++) fadeIn[i] = (float) (0.5 - 0.5 * Math.cos(Math.PI * (i + 0.5) / hop));
    }

    /** What {@code samples} settles of the output; the last few hundredths of a second wait for more. */
    @NonNull
    float[] feed(@NonNull float[] samples) {
        if (speed == 1f) return samples;
        append(samples, samples.length);
        return run(dropped + length);
    }

    /** The rest, once no more input comes. */
    @NonNull
    float[] finish() {
        if (speed == 1f || length == 0) return new float[0];
        long end = dropped + length;
        // Silence for the last pieces to reach into, cut off again by the length asked for.
        append(new float[2 * (hop + reach)], 2 * (hop + reach));
        float[] out = run(dropped + length);
        long wanted = Math.round(end / (double) speed) - (pieces * hop - out.length);
        length = 0;
        return java.util.Arrays.copyOf(out, (int) Math.max(0, Math.min(out.length, wanted)));
    }

    /** Lays down every piece the input up to {@code end} covers. */
    @NonNull
    private float[] run(long end) {
        int count = 0;
        while (ideal(pieces + count) + reach + 2L * hop <= end) count++;
        float[] out = new float[count * hop];
        for (int n = 0; n < count; n++) {
            long at = pieces == 0 ? 0 : closest(ideal(pieces));
            for (int i = 0; i < hop; i++) {
                float next = at(at + i);
                out[n * hop + i] = pieces == 0 ? next : at(tail + i) * (1f - fadeIn[i]) + next * fadeIn[i];
            }
            tail = at + hop;
            pieces++;
        }
        drop(Math.min(tail, ideal(pieces) - reach));
        return out;
    }

    private long ideal(long piece) {
        return Math.round(piece * (double) hop * speed);
    }

    /** The place within {@link #reach} of {@code ideal} whose sound is most like what follows the last piece. */
    private long closest(long ideal) {
        long from = Math.max(dropped, ideal - reach), best = Math.max(from, ideal);
        double bestLikeness = Double.NEGATIVE_INFINITY;
        for (long at = from; at <= ideal + reach; at++) {
            double product = 0, energy = 1e-9;
            for (int i = 0; i < hop; i += 2) {
                float sample = at(at + i);
                product += sample * at(tail + i);
                energy += sample * sample;
            }
            double likeness = product / Math.sqrt(energy);
            if (likeness > bestLikeness) {
                bestLikeness = likeness;
                best = at;
            }
        }
        return best;
    }

    private float at(long position) {
        return input[(int) (position - dropped)];
    }

    private void append(@NonNull float[] samples, int count) {
        if (length + count > input.length) input = java.util.Arrays.copyOf(input, Math.max(length + count, input.length * 2));
        System.arraycopy(samples, 0, input, length, count);
        length += count;
    }

    private void drop(long before) {
        int gone = (int) Math.max(0, Math.min(length, before - dropped));
        System.arraycopy(input, gone, input, 0, length - gone);
        length -= gone;
        dropped += gone;
    }
}
