package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.MakeFailure;

import com.termux.ai.LayeredMaker;

/**
 * What Depth effects shows of a make, decided from what it knows: the make as the engine
 * reports it ({@link LayeredMaker.State}, observed, never copied into a second progress), whether
 * the photo is already made, what a first download would fetch and whether the user agreed to it.
 * Pure; Depth effects applies the answer.
 *
 * <p>The card and the notice can come and go while the make runs: a card opened again on the
 * same make is fed the maker's current state and lands where the make is.</p>
 */
public final class LayeredMaking {

    /** Where the make stands. */
    public enum Kind {
        /** No photo yet: the photo picker and the framing step are up. */
        PICKING,
        /** The models are not on the phone: the size is stated and nothing is fetched yet. */
        ASK_DOWNLOAD,
        DOWNLOADING,
        MAKING,
        /** Made: the front is highlighted and Apply sets it. */
        READY,
        FAILED,
        CANCELLED
    }

    /** The make's named steps. */
    public enum Step { STARTING, DOWNLOAD, DEPTH, SUBJECT, OBJECTS, FILL, SAVE }

    /** The make of the card's photo as the engine reports it. */
    public static final class Make {
        @NonNull final LayeredMaker.Phase phase;
        @NonNull final String step;
        final int stepPercent;
        final int percent;
        @NonNull final String code;
        @NonNull final String front;
        final boolean empty;

        public Make(@NonNull LayeredMaker.Phase phase, @NonNull String step, int stepPercent, int percent,
                    @NonNull String code, @NonNull String front, boolean empty) {
            this.phase = phase;
            this.step = step;
            this.stepPercent = stepPercent;
            this.percent = percent;
            this.code = code;
            this.front = front;
            this.empty = empty;
        }

        @NonNull
        public static Make of(@NonNull LayeredMaker.State state) {
            return new Make(state.phase, state.step, state.stepPercent, state.percent, state.code, state.front,
                state.empty);
        }
    }

    /** What the Depth card's row shows of the make. */
    public static final class Shown {
        @NonNull public final Kind kind;
        @NonNull public final Step step;
        /** The step's percent while downloading or making, 0-100. */
        public final int percent;
        /** The bytes the first download fetches, in {@link Kind#ASK_DOWNLOAD}. */
        public final long downloadBytes;
        /** Why the make did not finish, in {@link Kind#FAILED}. */
        @Nullable public final MakeFailure failure;

        Shown(@NonNull Kind kind, @NonNull Step step, int percent, long downloadBytes, @Nullable MakeFailure failure) {
            this.kind = kind;
            this.step = step;
            this.percent = percent;
            this.downloadBytes = downloadBytes;
            this.failure = failure;
        }
    }

    private LayeredMaking() {}

    /**
     * @param make          the make as the engine reports it, or null when none ran for this photo
     * @param hasPhoto      a framed photo is waiting to be made (or one is being made)
     * @param missingBytes  what the first download would fetch; 0 when everything is on the phone,
     *                      negative when not known yet
     * @param agreed        the user agreed to the download
     */
    @NonNull
    public static Shown of(@Nullable Make make, boolean hasPhoto, long missingBytes, boolean agreed) {
        if (make != null) {
            switch (make.phase) {
                case RUNNING:
                    Step step = stepOf(make.step);
                    return new Shown(step == Step.DOWNLOAD ? Kind.DOWNLOADING : Kind.MAKING, step,
                        clamp(make.stepPercent), 0L, null);
                case DONE:
                    return new Shown(Kind.READY, Step.SAVE, 100, 0L, null);
                case FAILED:
                    return new Shown(Kind.FAILED, stepOf(make.step), make.stepPercent, 0L, MakeFailure.of(make.code));
                case CANCELLED:
                    return new Shown(Kind.CANCELLED, Step.STARTING, 0, 0L, null);
                default:
                    break;
            }
        }
        if (!hasPhoto) return new Shown(Kind.PICKING, Step.STARTING, 0, 0L, null);
        if (missingBytes > 0L && !agreed) return new Shown(Kind.ASK_DOWNLOAD, Step.DOWNLOAD, 0, missingBytes, null);
        // About to start: the make's first report replaces this.
        return new Shown(Kind.MAKING, Step.STARTING, 0, 0L, null);
    }

    /** The engine's step label as a named step; an unknown or empty one is the start. */
    @NonNull
    static Step stepOf(@NonNull String label) {
        switch (label) {
            case "download": return Step.DOWNLOAD;
            case "depth": return Step.DEPTH;
            case "subject": return Step.SUBJECT;
            case "objects": return Step.OBJECTS;
            case "fill": return Step.FILL;
            case "save": return Step.SAVE;
            default: return Step.STARTING;
        }
    }

    private static int clamp(int percent) {
        return Math.max(0, Math.min(100, percent));
    }
}
