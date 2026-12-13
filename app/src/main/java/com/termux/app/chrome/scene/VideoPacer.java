package com.termux.app.chrome.scene;

/**
 * When each decoded frame of a looping video is shown: pure arithmetic over presentation times, so
 * it is tested without a decoder. {@link VideoDecoder} asks it from its own thread (which frames
 * are kept) and from the scene thread (which is due), so the clock's methods are synchronized.
 *
 * <p>A frame's presentation time (microseconds, rising through every loop: {@link Loop}) maps onto
 * the monotonic clock through one base, set when the first frame is ready and set again whenever
 * playback fell behind or was paused. A wallpaper has no sound to stay in step with, so a late
 * clock is never caught up by rushing frames: it starts again from the frame at hand.</p>
 */
final class VideoPacer {

    /** A frame may be shown this much before it is due: vsync jitter, as the layer's own slack. */
    static final long SLACK_NS = SceneFramePolicy.SLACK_NS;
    /** Later than this, playback did not keep up (a stall, a hold): the clock starts again. */
    static final long STALL_NS = 250_000_000L;
    /** A rate cap lets a frame through when it is at least this share of the cap's period after the last one shown. */
    static final float CAP_SHARE = 0.75f;

    /**
     * Two frames in a row shown this close to the same lateness: the video's frame time is a whole
     * number of the display's frames, near enough ({@link #shown}).
     */
    static final long LOCK_STEP_NS = 1_000_000L;

    private long mBaseNs;
    private boolean mBased;
    /** How late the last frame was shown, or {@link Long#MIN_VALUE} for none since the clock was set. */
    /** When the layer first looked and found no frame coming, since the last frame shown; 0 while one is. */
    private long mEmptySinceNs;
    private long mLastLateNs = Long.MIN_VALUE;
    private long mLastKeptUs = Long.MIN_VALUE;
    /** The least media time between two frames shown, 0 for every frame ({@link #setMaxRateHz}). */
    private long mMinSpacingUs;

    /**
     * Shows at most {@code hz} frames of media time a second (0 or less: every frame). The cap is
     * counted in the video's own time, so a 60 fps file capped at 30 shows exactly every other
     * frame whatever the display's refresh rate.
     */
    synchronized void setMaxRateHz(int hz) {
        mMinSpacingUs = hz <= 0 ? 0L : (long) (1_000_000L / hz * CAP_SHARE);
    }

    /**
     * Whether a decoded frame is kept to be shown, and if so notes it as the last one kept: it
     * must come after that one (a decoder started again replays frames up to where it was), and
     * no closer to it than the rate cap allows. A frame turned away is dropped unseen.
     */
    synchronized boolean accept(long ptsUs) {
        if (mLastKeptUs != Long.MIN_VALUE
            && (ptsUs <= mLastKeptUs || ptsUs - mLastKeptUs < mMinSpacingUs)) {
            return false;
        }
        mLastKeptUs = ptsUs;
        return true;
    }

    /**
     * The monotonic time the frame at {@code ptsUs}, the next one to show, is due. Sets the clock
     * when there is none, and again when the frame is more than {@link #STALL_NS} overdue: it is
     * then due now.
     */
    synchronized long dueNs(long ptsUs, long nowNs) {
        long due = mBaseNs + ptsUs * 1000L;
        if (!mBased || nowNs - due > STALL_NS) {
            mBaseNs = nowNs - ptsUs * 1000L;
            mBased = true;
            mLastLateNs = Long.MIN_VALUE;
            due = nowNs;
        }
        return due;
    }

    /**
     * The frame at {@code ptsUs} went out on the layer's frame at {@code frameTimeNs}. When it was
     * as late as the one before it, give or take {@link #LOCK_STEP_NS}, the video's frame time
     * fits the display's (30 a second on 90 Hz) and the clock is set to this frame: the video then
     * keeps step with the display, one frame every so many of its frames, in place of drifting
     * across a vsync and showing a short frame and a long one each time it does. A display is
     * never exactly its nominal rate, so the video runs a hair fast or slow; a wallpaper has no
     * sound to stay in step with. A video that does not fit (24 a second on 90 Hz) is never as
     * late twice running, and keeps its own time.
     */
    synchronized void shown(long ptsUs, long frameTimeNs) {
        mEmptySinceNs = 0L;
        long late = frameTimeNs - (mBaseNs + ptsUs * 1000L);
        if (mLastLateNs != Long.MIN_VALUE && Math.abs(late - mLastLateNs) < LOCK_STEP_NS) {
            mBaseNs += late;
            late = 0L;
        }
        mLastLateNs = late;
    }

    /** Whether a frame due at {@code dueNs} is drawn on the frame at {@code frameTimeNs}. */
    static boolean dueBy(long dueNs, long frameTimeNs) {
        return dueNs <= frameTimeNs + SLACK_NS;
    }

    /** How often the layer looks for a frame once none has come for {@link #STALL_NS}. */
    static final long IDLE_LOOK_MS = 100L;

    /**
     * How long the layer may sleep while the decoder has no frame ready, {@code emptyForNs} after
     * it first had none: it looks again on the next vsync while a frame is only late, and
     * {@link #IDLE_LOOK_MS} apart once the video has stalled (a one-frame file, a decoder gone
     * quiet), so a video that will never move does not wake the layer on every vsync.
     */
    static long idleDelayMs(long emptyForNs) {
        return emptyForNs < STALL_NS ? 0L : IDLE_LOOK_MS;
    }

    /**
     * How long the layer may sleep before it looks for the next frame, in milliseconds: until the
     * frame due at {@code dueNs}, or, with none coming ({@link Long#MAX_VALUE}), as
     * {@link #idleDelayMs} says for how long none has come. The wait for a frame starts over with
     * every frame shown and every pause, so a video that keeps pace, its queue empty each time the
     * layer looks, is never taken for a stalled one.
     */
    synchronized long sleepMs(long dueNs, long nowNs) {
        if (dueNs != Long.MAX_VALUE) {
            mEmptySinceNs = 0L;
            return delayMs(dueNs, nowNs);
        }
        if (mEmptySinceNs == 0L) mEmptySinceNs = nowNs;
        return idleDelayMs(nowNs - mEmptySinceNs);
    }

    /** Playback stops: the next frame shown is due the moment playback goes on. */
    synchronized void pause() {
        mBased = false;
        mLastLateNs = Long.MIN_VALUE;
        mEmptySinceNs = 0L;
    }

    /**
     * How long, in whole milliseconds rounded up, until a frame due at {@code dueNs} can be drawn
     * (less the slack); 0 when it already can.
     */
    static long delayMs(long dueNs, long nowNs) {
        long waitNs = dueNs - SLACK_NS - nowNs;
        return waitNs <= 0L ? 0L : (waitNs + 999_999L) / 1_000_000L;
    }

    /**
     * The presentation times of a file played round and round, as one rising line: each sample's
     * own time plus the length of every pass already played. The decoder is never told the file
     * ended; the first frame of the next pass simply follows the last, so a loop shows no gap.
     */
    static final class Loop {
        /** A frame's length when the file gives no way to tell: a thirtieth of a second. */
        static final long DEFAULT_FRAME_US = 33_333L;

        private final long mFrameUs;
        private long mOffsetUs;
        /** The first sample's time in the file, learned from the first pass. */
        private long mStartUs;
        private boolean mStartKnown;
        private long mMaxUs = Long.MIN_VALUE;
        private int mSamples;

        /** {@code frameRate}: the track's, 0 or less when unknown (the length of a pass's frames is then averaged). */
        Loop(float frameRate) {
            mFrameUs = frameRate > 0f ? (long) (1_000_000f / frameRate) : 0L;
        }

        /** The time to give the decoder for a sample whose own time is {@code sampleUs}. */
        long pts(long sampleUs) {
            if (!mStartKnown) {
                mStartUs = sampleUs;
                mStartKnown = true;
            }
            if (sampleUs > mMaxUs) mMaxUs = sampleUs;
            mSamples++;
            return sampleUs - mStartUs + mOffsetUs;
        }

        /**
         * The file ran out and is read again from its start. False when the pass held one sample
         * or none: a single picture, which has nothing to loop.
         */
        boolean wrap() {
            if (mSamples <= 1 || mMaxUs == Long.MIN_VALUE) return false;
            long span = mMaxUs - mStartUs;
            long frame = mFrameUs > 0L ? mFrameUs : Math.max(1L, span / (mSamples - 1));
            if (frame <= 0L) frame = DEFAULT_FRAME_US;
            mOffsetUs += span + frame;
            mMaxUs = Long.MIN_VALUE;
            mSamples = 0;
            return true;
        }
    }
}
