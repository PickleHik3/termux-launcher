package com.termux.ai;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Which subject model a phone uses, decided by trying: ormbg on the GPU first; where the GPU cannot
 * open it, or a run of it ends for want of memory, U-2-Net on the CPU; where U-2-Net also ends for
 * want of memory the phone has no subject model (the caller cuts the depth map instead). Pure rules
 * on result codes plus the one remembered answer, so a later run does not retry a model known not
 * to work. The answer is forgotten when the model set is deleted and when the app's version changes.
 */
final class TaiSubjectChoice {
    /** What the phone is known to run: nothing yet, ormbg, U-2-Net, or neither. */
    enum Outcome {
        UNKNOWN(""),
        ORMBG("ormbg"),
        U2NET("u2net"),
        NONE("none");

        @NonNull final String stored;

        Outcome(@NonNull String stored) {
            this.stored = stored;
        }

        /** The outcome a stored string names; anything unknown reads as {@link #UNKNOWN}. */
        @NonNull
        static Outcome parse(@Nullable String value) {
            if (value == null) return UNKNOWN;
            String v = value.trim().toLowerCase(Locale.ROOT);
            for (Outcome outcome : values()) {
                if (outcome.stored.equals(v)) return outcome;
            }
            return UNKNOWN;
        }
    }

    /** One model on one accelerator. */
    static final class Attempt {
        @NonNull final String modelId;
        @NonNull final String accelerator;

        private Attempt(@NonNull String modelId, @NonNull String accelerator) {
            this.modelId = modelId;
            this.accelerator = accelerator;
        }

        @Override
        public String toString() {
            return modelId + "/" + accelerator;
        }
    }

    static final Attempt ORMBG_ON_GPU = new Attempt(TaiModelCatalog.ORMBG_ID, SubjectMaker.ACCELERATOR_GPU);
    static final Attempt U2NET_ON_CPU = new Attempt(TaiModelCatalog.U2NET_SUBJECT_ID, SubjectMaker.ACCELERATOR_CPU);

    static final String KEY_OUTCOME = "tai_subject_choice";
    static final String KEY_VERSION = "tai_subject_choice_version";

    private TaiSubjectChoice() {}

    /** What to try first: ormbg on the GPU, unless that is known not to work; null when no model runs. */
    @Nullable
    static Attempt first(@NonNull Outcome remembered) {
        switch (remembered) {
            case U2NET:
                return U2NET_ON_CPU;
            case NONE:
                return null;
            default:
                return ORMBG_ON_GPU;
        }
    }

    /**
     * What to try after {@code failed} ended with {@code code}: U-2-Net on the CPU after ormbg could
     * not open on the GPU or ran out of memory; nothing after anything else (a bad photo or a
     * cancel says nothing about the model), and nothing after U-2-Net.
     */
    @Nullable
    static Attempt next(@NonNull Attempt failed, @Nullable String code) {
        if (failed != ORMBG_ON_GPU) return null;
        if (SubjectMaker.CODE_GPU_UNAVAILABLE.equals(code) || SubjectMaker.CODE_INSUFFICIENT_MEMORY.equals(code)) {
            return U2NET_ON_CPU;
        }
        return null;
    }

    /**
     * What an attempt that ended with {@code ok} and {@code code} teaches: ormbg or U-2-Net running
     * is remembered; U-2-Net out of memory means no model; everything else teaches nothing
     * ({@link Outcome#UNKNOWN}, keep what is remembered).
     */
    @NonNull
    static Outcome learned(@NonNull Attempt attempt, boolean ok, @Nullable String code) {
        if (ok) return attempt == ORMBG_ON_GPU ? Outcome.ORMBG : Outcome.U2NET;
        if (attempt == U2NET_ON_CPU && SubjectMaker.CODE_INSUFFICIENT_MEMORY.equals(code)) return Outcome.NONE;
        return Outcome.UNKNOWN;
    }

    /** Runs one attempt: the caller's download-then-make. */
    interface Runner {
        @NonNull SubjectMaker.Result run(@NonNull Attempt attempt);
    }

    /** What {@link #follow} did. */
    static final class Followed {
        /** The last run's result; null when the phone is known to have no subject model and nothing ran. */
        @Nullable final SubjectMaker.Result result;
        /** What the runs taught, {@link Outcome#UNKNOWN} for nothing new: to be remembered. */
        @NonNull final Outcome learned;

        Followed(@Nullable SubjectMaker.Result result, @NonNull Outcome learned) {
            this.result = result;
            this.learned = learned;
        }
    }

    /**
     * Follows the policy from {@code remembered}: the first attempt, then the fallback while
     * {@link #next} names one and {@code cancelled} is false. Remembering what was learned is the
     * caller's.
     */
    @NonNull
    static Followed follow(@NonNull Outcome remembered, @NonNull Runner runner,
                           @NonNull java.util.function.BooleanSupplier cancelled) {
        Attempt attempt = first(remembered);
        if (attempt == null) return new Followed(null, Outcome.UNKNOWN);
        Outcome learned = Outcome.UNKNOWN;
        while (true) {
            SubjectMaker.Result result = runner.run(attempt);
            Outcome now = learned(attempt, result.ok, result.code);
            if (now != Outcome.UNKNOWN) learned = now;
            Attempt next = result.ok || result.cancelled || cancelled.getAsBoolean() ? null : next(attempt, result.code);
            if (next == null) return new Followed(result, learned);
            attempt = next;
        }
    }

    /** The two strings the remembered answer lives in. */
    interface Store {
        @Nullable String get(@NonNull String key);

        void put(@NonNull String key, @NonNull String value);

        void remove(@NonNull String key);
    }

    /** The AI module's shared preferences as a {@link Store}. */
    @NonNull
    static Store inPreferences(@NonNull SharedPreferences prefs) {
        return new Store() {
            @Override
            public String get(@NonNull String key) {
                return prefs.getString(key, null);
            }

            @Override
            public void put(@NonNull String key, @NonNull String value) {
                prefs.edit().putString(key, value).apply();
            }

            @Override
            public void remove(@NonNull String key) {
                prefs.edit().remove(key).apply();
            }
        };
    }

    /** The remembered outcome; {@link Outcome#UNKNOWN} when none, or when it was learned under another app version. */
    @NonNull
    static Outcome recall(@NonNull Store store, @NonNull String appVersion) {
        if (!appVersion.equals(store.get(KEY_VERSION))) return Outcome.UNKNOWN;
        return Outcome.parse(store.get(KEY_OUTCOME));
    }

    /** Remembers {@code outcome} under {@code appVersion}; {@link Outcome#UNKNOWN} remembers nothing and changes nothing. */
    static void remember(@NonNull Store store, @NonNull Outcome outcome, @NonNull String appVersion) {
        if (outcome == Outcome.UNKNOWN) return;
        store.put(KEY_OUTCOME, outcome.stored);
        store.put(KEY_VERSION, appVersion);
    }

    /** Forgets the remembered outcome. */
    static void forget(@NonNull Store store) {
        store.remove(KEY_OUTCOME);
        store.remove(KEY_VERSION);
    }
}
