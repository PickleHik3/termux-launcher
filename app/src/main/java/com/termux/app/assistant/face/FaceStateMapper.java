package com.termux.app.assistant.face;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.AssistantModelStatus;

/**
 * The rule from what the assistant is doing to which face shows. Pure: the page controller feeds it
 * the model status kind, the request phase, the composer's mode and card results, and hands the
 * answer to the director. Three faces are answered separately: the page face (hero and header
 * mini), the status row's mini in the thread, and the one-shot reaction.
 */
public final class FaceStateMapper {
    /** Where a request is, as far as the face cares. {@code NONE} is no request and no error. */
    public enum RequestPhase {
        NONE, WAITING, STREAMING, FINISHED, STOPPED, ERROR
    }

    /** A short mood played on the status row's mini, then back. At most one at a time. */
    public enum Reaction {
        NONE(null, 0L), PLEASED(FaceState.PLEASED, 1670L), UNSURE(FaceState.UNSURE, 1850L);

        @Nullable public final FaceState state;
        public final long durationMs;

        Reaction(@Nullable FaceState state, long durationMs) {
            this.state = state;
            this.durationMs = durationMs;
        }
    }

    /** What a setting-change card reports. */
    public enum CardResult {
        APPLIED, APPLY_FAILED, CHANGED_SINCE, NO_MATCH, UNDONE, NOT_NOW
    }

    /** The composer's focused-field attention, in dots: (0, +1), toward the field. */
    public static final int FIELD_ATTENTION_X = 0;
    public static final int FIELD_ATTENTION_Y = 1;

    private FaceStateMapper() {
    }

    /**
     * The hero and header mini. A running request wins (Send gives THINKING at once), then dictation,
     * then the model: no model or not loaded sleeps, loading and ready rest on READY.
     */
    @NonNull
    public static FaceState forPage(@Nullable AssistantModelStatus.Kind model, boolean dictating,
                                    @NonNull RequestPhase phase) {
        if (phase == RequestPhase.WAITING) return FaceState.THINKING;
        if (dictating) return FaceState.LISTENING;
        return forModel(model);
    }

    /** NONE, NOT_DOWNLOADED, DOWNLOADING, DOWNLOADED and unknown sleep; LOADING and READY rest. */
    @NonNull
    public static FaceState forModel(@Nullable AssistantModelStatus.Kind model) {
        if (model == AssistantModelStatus.Kind.LOADING || model == AssistantModelStatus.Kind.READY) {
            return FaceState.READY;
        }
        return FaceState.ASLEEP;
    }

    /**
     * The status row's mini: THINKING while waiting for the first word, UNSURE on an error (the
     * caller removes the row after {@link Reaction#UNSURE}'s duration), and null, meaning no face
     * and no row, for streaming, finished, stopped and no request.
     */
    @Nullable
    public static FaceState forStatusRow(@NonNull RequestPhase phase) {
        switch (phase) {
            case WAITING:
                return FaceState.THINKING;
            case ERROR:
                return FaceState.UNSURE;
            default:
                return null;
        }
    }

    /** The reaction a card result plays; undo and Not now play none. */
    @NonNull
    public static Reaction forCard(@NonNull CardResult result) {
        switch (result) {
            case APPLIED:
                return Reaction.PLEASED;
            case APPLY_FAILED:
            case CHANGED_SINCE:
            case NO_MATCH:
                return Reaction.UNSURE;
            default:
                return Reaction.NONE;
        }
    }

    /**
     * The one reaction in flight: a new one replaces the old, none queues. Times come from the
     * caller's clock; {@link #current} reads NONE once the reaction's duration has passed.
     */
    public static final class Reactions {
        private Reaction active = Reaction.NONE;
        private long startedMs;

        /** Starts a reaction, replacing any in progress. {@code NONE} leaves the one playing. */
        public void start(@NonNull Reaction reaction, long nowMs) {
            if (reaction == Reaction.NONE) return;
            active = reaction;
            startedMs = nowMs;
        }

        /** Starts the reaction a card result calls for. */
        public void startForCard(@NonNull CardResult result, long nowMs) {
            start(forCard(result), nowMs);
        }

        @NonNull
        public Reaction current(long nowMs) {
            if (active != Reaction.NONE && nowMs - startedMs >= active.durationMs) active = Reaction.NONE;
            return active;
        }

        public void clear() {
            active = Reaction.NONE;
        }
    }
}
