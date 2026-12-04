package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.LayeredMaker;

/**
 * What the Layered photo making screen shows, decided from what it knows: the make as the engine
 * reports it ({@link LayeredMaker.State}, observed, never copied into a second progress), whether
 * the photo is already made, what a first download would fetch and whether the user agreed to it.
 * Pure; {@link LayeredPhotoActivity} applies the answer.
 *
 * <p>The screen and the notice can come and go while the make runs: a screen opened again on the
 * same make is fed the maker's current state and lands where the make is.</p>
 */
public final class LayeredMaking {

    /** The screen's states. */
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

    /** The named steps the preview shows. */
    public enum Step { STARTING, DOWNLOAD, DEPTH, SUBJECT, OBJECTS, FILL, SAVE }

    /** A failure as the user reads it. */
    public enum Reason { CONNECTION, NO_SPACE, WAITING_FOR_WIFI, BUSY, MEMORY, PHOTO, SAVE, OTHER }

    /** The make of this screen's photo as the engine reports it. */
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

    /** A made Layered photo as its folder holds it. */
    public static final class Made {
        /** The front is the depth map cut at a level: the phone runs no subject model, the slider shows. */
        final boolean depthCut;
        /** No usable front: the clock goes on top. */
        final boolean empty;
        /** The front is the subject model's: tap-to-choose edits it. */
        final boolean tappable;

        public Made(boolean depthCut, boolean empty) {
            this(depthCut, empty, false);
        }

        public Made(boolean depthCut, boolean empty, boolean tappable) {
            this.depthCut = depthCut;
            this.empty = empty;
            this.tappable = tappable;
        }
    }

    /** What the screen shows. */
    public static final class Shown {
        @NonNull public final Kind kind;
        @NonNull public final Step step;
        /** The step's percent while downloading or making, 0-100. */
        public final int percent;
        /** The bytes the first download fetches, in {@link Kind#ASK_DOWNLOAD}. */
        public final long downloadBytes;
        @Nullable public final Reason reason;
        /** The depth map is found: the preview shows it. */
        public final boolean showDepth;
        /** The front is found: the preview highlights it. */
        public final boolean showFront;
        /** The made front is empty: the screen says the clock goes on top. */
        public final boolean frontEmpty;
        /** The "more / less in front" slider. */
        public final boolean slider;
        public final boolean canApply;
        public final boolean canStop;
        public final boolean canRetry;
        /** Tap-to-choose: tapping the preview adds or removes what is in front. */
        public final boolean tapTool;

        Shown(@NonNull Kind kind, @NonNull Step step, int percent, long downloadBytes, @Nullable Reason reason,
              boolean showDepth, boolean showFront, boolean frontEmpty, boolean slider, boolean canApply,
              boolean canStop, boolean canRetry) {
            this.kind = kind;
            this.step = step;
            this.percent = percent;
            this.downloadBytes = downloadBytes;
            this.reason = reason;
            this.showDepth = showDepth;
            this.showFront = showFront;
            this.frontEmpty = frontEmpty;
            this.slider = slider;
            this.canApply = canApply;
            this.canStop = canStop;
            this.canRetry = canRetry;
            this.tapTool = false;
        }

        Shown(@NonNull Shown base, boolean tapTool) {
            this.kind = base.kind;
            this.step = base.step;
            this.percent = base.percent;
            this.downloadBytes = base.downloadBytes;
            this.reason = base.reason;
            this.showDepth = base.showDepth;
            this.showFront = base.showFront || tapTool;
            this.frontEmpty = base.frontEmpty;
            this.slider = base.slider;
            this.canApply = base.canApply;
            this.canStop = base.canStop;
            this.canRetry = base.canRetry;
            this.tapTool = tapTool;
        }

        /**
         * The wallpaper clock's controls show: only once the photo is made, where its front can
         * cut the clock in the preview and Apply saves the choice with it.
         */
        public boolean clockControls() {
            return kind == Kind.READY;
        }
    }

    /**
     * The wallpaper clock the screen opens with for a made photo: the one saved with it, or, for
     * a photo whose choices could not be read, a clock that is off.
     */
    @NonNull
    public static com.termux.ai.LayeredStore.Clock openingClock(@Nullable com.termux.ai.LayeredStore.Clock saved) {
        return saved == null ? com.termux.ai.LayeredStore.Clock.OFF : saved;
    }

    private LayeredMaking() {}

    /**
     * @param make          this screen's make as the engine reports it, or null when none ran for it
     * @param made          the made Layered photo when its folder holds one, else null
     * @param hasPhoto      a framed photo is waiting to be made (or one is being made)
     * @param missingBytes  what the first download would fetch; 0 when everything is on the phone,
     *                      negative when not known yet
     * @param agreed        the user agreed to the download
     */
    @NonNull
    public static Shown of(@Nullable Make make, @Nullable Made made, boolean hasPhoto, long missingBytes,
                           boolean agreed) {
        if (make != null) {
            switch (make.phase) {
                case RUNNING:
                    return running(make);
                case DONE:
                    boolean depthCut = made != null ? made.depthCut : "depth".equals(make.front);
                    boolean empty = made != null ? made.empty : make.empty;
                    return withTaps(ready(depthCut, empty), made);
                case FAILED:
                    return new Shown(Kind.FAILED, stepOf(make.step), make.stepPercent, 0L, reasonOf(make.code),
                        false, false, false, false, false, false, true);
                case CANCELLED:
                    return new Shown(Kind.CANCELLED, Step.STARTING, 0, 0L, null, false, false, false, false,
                        false, false, hasPhoto);
                default:
                    break;
            }
        }
        if (made != null) return withTaps(ready(made.depthCut, made.empty), made);
        if (!hasPhoto) {
            return new Shown(Kind.PICKING, Step.STARTING, 0, 0L, null, false, false, false, false, false, false,
                false);
        }
        if (missingBytes > 0L && !agreed) {
            return new Shown(Kind.ASK_DOWNLOAD, Step.DOWNLOAD, 0, missingBytes, null, false, false, false, false,
                false, false, false);
        }
        // About to start: the make's first report replaces this.
        return new Shown(Kind.MAKING, Step.STARTING, 0, 0L, null, false, false, false, false, false, true, false);
    }

    @NonNull
    private static Shown running(@NonNull Make make) {
        Step step = stepOf(make.step);
        // The depth map is drawn once its step is behind; the front once the subject's is.
        boolean depth = step == Step.SUBJECT || step == Step.OBJECTS || step == Step.FILL || step == Step.SAVE;
        boolean front = step == Step.OBJECTS || step == Step.FILL || step == Step.SAVE;
        Kind kind = step == Step.DOWNLOAD ? Kind.DOWNLOADING : Kind.MAKING;
        return new Shown(kind, step, clamp(make.stepPercent), 0L, null, depth, front, false, false, false, true,
            false);
    }

    @NonNull
    private static Shown ready(boolean depthCut, boolean empty) {
        return new Shown(Kind.READY, Step.SAVE, 100, 0L, null, true, !empty, empty, depthCut, true, false, false);
    }

    /** A ready photo with the tap tool when its folder says its front is the subject model's; it then always highlights the front. */
    @NonNull
    private static Shown withTaps(@NonNull Shown ready, @Nullable Made made) {
        return made != null && made.tappable && !made.depthCut ? new Shown(ready, true) : ready;
    }

    /** Why a tap did not change the front, as the user reads it. */
    public enum TapReason { NOTHING_FOUND, BUSY, MEMORY, MISSING, TOO_MANY, OTHER }

    /** The tap's failure code as a plain reason. */
    @NonNull
    public static TapReason tapReasonOf(@NonNull String code) {
        switch (code) {
            case "nothing_found":
                return TapReason.NOTHING_FOUND;
            case "depth_busy":
            case "runtime_busy":
            case "make_busy":
                return TapReason.BUSY;
            case "insufficient_memory":
            case "out_of_memory":
                return TapReason.MEMORY;
            case "subject_model_missing":
            case "model_unusable":
            case "download_failed":
            case "download_start_failed":
            case "download_paused":
            case "no_space":
                return TapReason.MISSING;
            case "too_many":
                return TapReason.TOO_MANY;
            default:
                return TapReason.OTHER;
        }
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

    /** The engine's failure code as a plain reason. */
    @NonNull
    static Reason reasonOf(@NonNull String code) {
        switch (code) {
            case "download_failed":
            case "download_start_failed":
            case "hash_mismatch":
            case "runtime_unavailable":
                return Reason.CONNECTION;
            case "no_space":
                return Reason.NO_SPACE;
            case "download_paused":
                return Reason.WAITING_FOR_WIFI;
            case "download_busy":
            case "depth_busy":
            case "runtime_busy":
            case "make_busy":
                return Reason.BUSY;
            case "insufficient_memory":
            case "out_of_memory":
                return Reason.MEMORY;
            case "photo_unreadable":
            case "bad_request":
                return Reason.PHOTO;
            case "write_failed":
                return Reason.SAVE;
            default:
                return Reason.OTHER;
        }
    }

    /**
     * True when the make {@code doneId} that just ended is the one the waiting framed photo was
     * handed to ({@code fedId}; null when none is waiting for a make's end). A finished make is
     * told again whenever the screen starts, also on the way back from choosing the next photo,
     * and the waiting file is then the next photo's: it must not be deleted for the old make.
     */
    public static boolean pendingPhotoMayGo(@NonNull String doneId, @Nullable String fedId) {
        return doneId.equals(fedId);
    }

    /** The slider's place (0: least in front, 1: most) for a depth-cut level, and back. */
    public static float sliderOf(float level) {
        return Float.isNaN(level) ? 0.5f : 1f - Math.max(0f, Math.min(1f, level));
    }

    public static float levelOf(float slider) {
        return 1f - Math.max(0f, Math.min(1f, slider));
    }

    private static int clamp(int percent) {
        return Math.max(0, Math.min(100, percent));
    }
}
