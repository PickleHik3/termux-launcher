package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;

/**
 * When the tap-to-choose decoder and a photo's features stay loaded between taps
 * ({@link SubjectTapper}): the first tap on a photo loads them, later taps on the same files reuse
 * them, and they are let go when the making screen closes ({@link SubjectTapper#release}), after
 * {@link #IDLE_MS} with no tap, or after a tap that ran short of memory or found the files unusable.
 */
final class TapWarmth {
    /** How long the decoder and features stay loaded after the last tap. */
    static final long IDLE_MS = 30_000L;

    private TapWarmth() {}

    /** What the loaded decoder and features were read from; a change in any file loads again. */
    static final class Key {
        @NonNull final String features;
        final long featuresLength;
        final long featuresModified;
        @NonNull final String decoder;
        final long decoderLength;

        Key(@NonNull String features, long featuresLength, long featuresModified, @NonNull String decoder,
            long decoderLength) {
            this.features = features;
            this.featuresLength = featuresLength;
            this.featuresModified = featuresModified;
            this.decoder = decoder;
            this.decoderLength = decoderLength;
        }

        @NonNull
        static Key of(@NonNull File features, @NonNull File decoder) {
            return new Key(features.getAbsolutePath(), features.length(), features.lastModified(),
                decoder.getAbsolutePath(), decoder.length());
        }

        @Override
        public boolean equals(@Nullable Object o) {
            if (!(o instanceof Key)) return false;
            Key k = (Key) o;
            return features.equals(k.features) && featuresLength == k.featuresLength
                && featuresModified == k.featuresModified && decoder.equals(k.decoder)
                && decoderLength == k.decoderLength;
        }

        @Override
        public int hashCode() {
            return features.hashCode() * 31 + decoder.hashCode();
        }
    }

    /** True when what is loaded ({@code held}, null for nothing) serves a tap on {@code wanted}. */
    static boolean reusable(@Nullable Key held, @NonNull Key wanted) {
        return held != null && held.equals(wanted);
    }

    /** True when loaded state last used at {@code lastUsedMs} has sat idle long enough to let go at {@code nowMs}. */
    static boolean idle(long nowMs, long lastUsedMs) {
        return nowMs - lastUsedMs >= IDLE_MS;
    }

    /**
     * True when a tap that ended with {@code code} leaves the decoder and features loaded: a tap
     * that worked, found nothing, was cancelled or could not write its file keeps them; one that
     * ran short of memory or found the decoder or the features unusable lets them go.
     */
    static boolean keepsAfter(@NonNull String code) {
        return SubjectMaker.CODE_OK.equals(code) || SubjectTapper.CODE_NOTHING_FOUND.equals(code)
            || SubjectMaker.CODE_CANCELLED.equals(code) || SubjectMaker.CODE_WRITE_FAILED.equals(code);
    }

    /** Bytes the warm state holds in this process beyond the decoder graph itself (inputs, outputs, read-back, constants). */
    static long heldBytes() {
        long features = 4L * SamEmbedding.VALUES;
        long prompt = 4L * SamMath.PROMPT_FLOATS;
        long masks = 4L * 3L * SubjectTapper.MASK_SIDE * SubjectTapper.MASK_SIDE;
        long scores = 4L * 3L;
        long readBack = masks;
        long constants = 4L * SamMath.PROMPT_CONSTANTS;
        return features + prompt + masks + scores + readBack + constants;
    }
}
