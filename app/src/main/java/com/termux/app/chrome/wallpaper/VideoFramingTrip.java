package com.termux.app.chrome.wallpaper;

import android.net.Uri;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A picked video out at the framing step. The activity launches the step under a fixed key and
 * keeps the video here, across a rebuild of the activity too ({@link #save}, {@link #restore}),
 * so the answer reaches the picker up when it returns, or the one opened again for it, rather
 * than the host that launched the step (which the launcher may have let go while it was behind
 * the step).
 */
public final class VideoFramingTrip {

    /** Where the answer goes. */
    public enum Route {
        /** To the picker that is up now. */
        DELIVER,
        /** No picker is up: one opens again on Video and takes it ({@link #takeWaiting}). */
        REOPEN,
        /** No video was out (a stale answer): nothing to do but drop the step's file. */
        NONE
    }

    /** A framing answer waiting for the picker opened again for it. */
    public static final class Answer {
        @NonNull public final Uri video;
        @Nullable public final Integer resultCode;

        Answer(@NonNull Uri video, @Nullable Integer resultCode) {
            this.video = video;
            this.resultCode = resultCode;
        }
    }

    static final String STATE_VIDEO = "tl_wallpaper_video_framing";
    static final String STATE_WAITING = "tl_wallpaper_video_framed";
    static final String STATE_WAITING_CODE = "tl_wallpaper_video_framed_code";

    @Nullable private Uri mOut;
    @Nullable private Answer mWaiting;

    /** Where an answer goes: to the picker up now, to one opened again, or nowhere. */
    @NonNull
    public static Route route(boolean videoOut, boolean pickerUp) {
        if (!videoOut) return Route.NONE;
        return pickerUp ? Route.DELIVER : Route.REOPEN;
    }

    /** The step for {@code video} was launched. */
    public void launched(@NonNull Uri video) {
        mOut = video;
    }

    /** Whether a video is out at the step: the picker must stay up while the launcher is stopped. */
    public boolean isOut() {
        return mOut != null;
    }

    /**
     * The step answered: where the answer goes. Unless {@link Route#NONE}, it waits in
     * {@link #takeWaiting} for the picker up now or, without one ({@code pickerUp} false), the
     * next one built.
     */
    @NonNull
    public Route onResult(@Nullable Integer resultCode, boolean pickerUp) {
        Uri video = mOut;
        mOut = null;
        Route route = route(video != null, pickerUp);
        mWaiting = route == Route.NONE || video == null ? null : new Answer(video, resultCode);
        return route;
    }

    /** The answer the route left, taken once: by the picker up ({@link Route#DELIVER}) or the next one built. */
    @Nullable
    public Answer takeWaiting() {
        Answer waiting = mWaiting;
        mWaiting = null;
        return waiting;
    }

    /** Carries the video out, and an answer still waiting, to the activity a rebuild makes next. */
    public void save(@NonNull Bundle out) {
        if (mOut != null) out.putParcelable(STATE_VIDEO, mOut);
        Answer waiting = mWaiting;
        if (waiting != null) {
            out.putParcelable(STATE_WAITING, waiting.video);
            if (waiting.resultCode != null) out.putInt(STATE_WAITING_CODE, waiting.resultCode);
        }
    }

    /** Takes up what {@link #save} carried; nothing when {@code in} is null. */
    @SuppressWarnings("deprecation")
    public void restore(@Nullable Bundle in) {
        if (in == null) return;
        Uri out = in.getParcelable(STATE_VIDEO);
        if (out != null) mOut = out;
        Uri waiting = in.getParcelable(STATE_WAITING);
        if (waiting != null) {
            mWaiting = new Answer(waiting,
                in.containsKey(STATE_WAITING_CODE) ? in.getInt(STATE_WAITING_CODE) : null);
        }
    }
}
