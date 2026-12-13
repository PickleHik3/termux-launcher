package com.termux.app.chrome.scene;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * A video file's pictures on a {@link Surface}, round and round, with nothing else of the file
 * played: the platform decoder ({@link MediaCodec}) fed from the file's video track only. A
 * wallpaper is silent, and a player that is only muted still decodes the sound track and keeps
 * the phone's sound output running for it (pong: about a third of a core, and the sound
 * hardware awake, for as long as the wallpaper showed).
 *
 * <p>The layer pulls frames: the decoder runs a few frames ahead and holds them, with the next
 * one already sent on to the surface's queue ({@link #send}); the layer takes that one in on its
 * own frame when it is due ({@link VideoPacer}, {@link #frameDue}, {@link #shown}), so every
 * frame decoded is a frame shown and each lands on the vsync it belongs to.
 * While nothing is taken the decoder stands still at no cost. The end of the file is never told
 * to the decoder: the first sample follows the last, so a loop has no gap.</p>
 *
 * <p>Two threads. The decoder has one of its own ({@link #THREAD}): its callbacks, feeding it and
 * sending frames on all wait on the decoder, and on the scene thread they stood in the queue ahead
 * of the glass frame's hand-over, which then missed its vsync (pong: glass frames 5, 6 or 7 vsyncs
 * apart). The scene thread only asks ({@link #frameDue}, {@link #nextDueNs}) and tells
 * ({@link #shown}, {@link #pause}, {@link #resume}, {@link #release}); what the two share is the
 * frame sent on and its time (volatile), and the clock ({@link VideoPacer}, synchronized). A
 * decoder the system took away (another app needed it) or that failed is made again once from the
 * sync frame before where it was; a second failure within {@link #RESTART_WINDOW_MS} is final
 * ({@link #failed}).</p>
 */
final class VideoDecoder {

    private static final String TAG = "VideoDecoder";
    /** Decoded frames held ahead, beside the one sent on to the texture; the decoder is fed no further while this many wait. */
    static final int AHEAD = 2;
    /** Room for the frames a decoder may still hand over after feeding stopped. */
    private static final int RING = 32;
    /** A second failure this soon after a restart ends playback. */
    static final long RESTART_WINDOW_MS = 10_000L;

    private static final String THREAD = "SceneVideo";
    /** The longest the scene thread waits for the decoder's thread to open or let go of a decoder. */
    private static final long HANDOFF_WAIT_MS = 2000L;

    @NonNull private final File mFile;
    @NonNull private final Surface mSurface;
    /** The decoder's own thread: everything that touches the decoder or the file runs on it. */
    @NonNull private final HandlerThread mThread;
    @NonNull private final Handler mHandler;
    @NonNull private final VideoPacer mPacer = new VideoPacer();
    @Nullable private VideoPacer.Loop mLoop;
    @Nullable private MediaExtractor mExtractor;
    @Nullable private MediaCodec mCodec;
    /** Counts the decoders made: a callback from one already let go is ignored. */
    private int mGeneration;

    /** Decoded frames not yet sent or dropped, oldest first: the codec's buffer index and the frame's time. */
    private final int[] mReadyIndex = new int[RING];
    private final long[] mReadyPts = new long[RING];
    private int mReadyHead, mReadyCount;
    /** Input buffers the decoder offered while it was not to be fed. */
    private final int[] mFreeInput = new int[RING];
    private int mFreeCount;

    /** A frame sent on to the texture's queue that the channel has not taken in yet, and its time. */
    private volatile boolean mSent;
    private volatile long mSentPts;
    private volatile boolean mStale;

    private volatile int mWidth, mHeight;
    private volatile boolean mPlaying;
    private boolean mStill;
    private volatile boolean mFailed;
    private volatile boolean mReleased;
    /** The decoder was lost while nothing played: it is made again when playback goes on. */
    private boolean mRestartOnResume;
    private long mRestartedAtMs = Long.MIN_VALUE / 2;
    /** The file's own time of the sample fed last, where a decoder made anew picks up. */
    private long mLastFedSampleUs;

    VideoDecoder(@NonNull File file, @NonNull Surface surface) {
        mFile = file;
        mSurface = surface;
        mThread = new HandlerThread(THREAD);
        mThread.start();
        mHandler = new Handler(mThread.getLooper());
    }

    /**
     * Opens the file and starts the decoder; returns once it runs.
     *
     * @throws IOException when the file has no video track or no decoder takes it
     */
    void start() throws IOException {
        java.util.concurrent.FutureTask<Void> open = new java.util.concurrent.FutureTask<>(() -> {
            open(0L);
            mPlaying = true;
            return null;
        });
        mHandler.post(open);
        try {
            open.get(HANDOFF_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof IOException) throw (IOException) cause;
            throw new IOException("no decoder for " + mFile.getName(), cause);
        } catch (java.util.concurrent.TimeoutException e) {
            throw new IOException("the decoder for " + mFile.getName() + " did not start in time", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while starting the decoder", e);
        }
    }

    private void open(long fromSampleUs) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(mFile.getPath());
            int track = -1;
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/")) {
                    track = i;
                    format = f;
                    break;
                }
            }
            if (format == null) throw new IOException("no video track in " + mFile.getName());
            // Only the picture is read: the file's other tracks are never selected.
            extractor.selectTrack(track);
            if (fromSampleUs > 0L) extractor.seekTo(fromSampleUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            float fps = 0f;
            if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                try {
                    fps = format.getInteger(MediaFormat.KEY_FRAME_RATE);
                } catch (ClassCastException e) {
                    fps = format.getFloat(MediaFormat.KEY_FRAME_RATE);
                }
            }
            if (mLoop == null) mLoop = new VideoPacer.Loop(fps);
            if (mWidth == 0 && format.containsKey(MediaFormat.KEY_WIDTH) && format.containsKey(MediaFormat.KEY_HEIGHT)) {
                mWidth = format.getInteger(MediaFormat.KEY_WIDTH);
                mHeight = format.getInteger(MediaFormat.KEY_HEIGHT);
            }
            // The frames arrive as decoded: the channel turns them by the container's rotation
            // itself (VideoCrop), so the decoder is told there is none.
            format.setInteger(MediaFormat.KEY_ROTATION, 0);
            if (fps > 0f) format.setFloat(MediaFormat.KEY_OPERATING_RATE, fps);
            String mime = format.getString(MediaFormat.KEY_MIME);
            codec = MediaCodec.createDecoderByType(mime);
            final int generation = ++mGeneration;
            codec.setCallback(new Callback(generation), mHandler);
            codec.configure(format, mSurface, null, 0);
            codec.start();
        } catch (IOException | RuntimeException e) {
            if (codec != null) {
                try {
                    codec.release();
                } catch (RuntimeException ignored) {
                    // Already gone.
                }
            }
            extractor.release();
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException("no decoder for " + mFile.getName(), e);
        }
        mExtractor = extractor;
        mCodec = codec;
        mReadyHead = 0;
        mReadyCount = 0;
        mFreeCount = 0;
    }

    private final class Callback extends MediaCodec.Callback {
        private final int mMine;

        Callback(int generation) {
            mMine = generation;
        }

        @Override
        public void onInputBufferAvailable(@NonNull MediaCodec codec, int index) {
            if (mMine != mGeneration || mReleased) return;
            if (mFreeCount < RING) mFreeInput[mFreeCount++] = index;
            feed();
        }

        @Override
        public void onOutputBufferAvailable(@NonNull MediaCodec codec, int index,
                                            @NonNull MediaCodec.BufferInfo info) {
            if (mMine != mGeneration || mReleased) return;
            if (mReadyCount >= RING || !mPacer.accept(info.presentationTimeUs)) {
                // A frame replayed up to where a new decoder picks up, or one the rate cap thins out.
                drop(index);
                feed();
                return;
            }
            int at = (mReadyHead + mReadyCount) % RING;
            mReadyIndex[at] = index;
            mReadyPts[at] = info.presentationTimeUs;
            mReadyCount++;
            send(System.nanoTime());
        }

        @Override
        public void onOutputFormatChanged(@NonNull MediaCodec codec, @NonNull MediaFormat format) {
            if (mMine != mGeneration || mReleased) return;
            int w = format.containsKey(MediaFormat.KEY_WIDTH) ? format.getInteger(MediaFormat.KEY_WIDTH) : 0;
            int h = format.containsKey(MediaFormat.KEY_HEIGHT) ? format.getInteger(MediaFormat.KEY_HEIGHT) : 0;
            // The picture is the crop of the coded frame, when the format names one.
            if (format.containsKey("crop-left") && format.containsKey("crop-right")) {
                w = format.getInteger("crop-right") + 1 - format.getInteger("crop-left");
            }
            if (format.containsKey("crop-top") && format.containsKey("crop-bottom")) {
                h = format.getInteger("crop-bottom") + 1 - format.getInteger("crop-top");
            }
            if (w > 0 && h > 0) {
                mWidth = w;
                mHeight = h;
            }
        }

        @Override
        public void onError(@NonNull MediaCodec codec, @NonNull MediaCodec.CodecException e) {
            if (mMine != mGeneration || mReleased) return;
            Log.w(TAG, "decoder error on " + mFile.getName() + ": " + e.getDiagnosticInfo());
            lost();
        }
    }

    /** Feeds the decoder while it has room and fewer than {@link #AHEAD} frames wait. */
    private void feed() {
        MediaCodec codec = mCodec;
        MediaExtractor extractor = mExtractor;
        VideoPacer.Loop loop = mLoop;
        if (codec == null || extractor == null || loop == null || !mPlaying || mStill) return;
        try {
            while (mFreeCount > 0 && mReadyCount < AHEAD) {
                int index = mFreeInput[mFreeCount - 1];
                ByteBuffer buffer = codec.getInputBuffer(index);
                if (buffer == null) {
                    mFreeCount--;
                    continue;
                }
                int size = extractor.readSampleData(buffer, 0);
                if (size < 0) {
                    // The end of the file: the first sample follows the last.
                    if (!loop.wrap()) {
                        mStill = true;
                        return;
                    }
                    extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
                    size = extractor.readSampleData(buffer, 0);
                    if (size < 0) {
                        mStill = true;
                        return;
                    }
                }
                long sampleUs = extractor.getSampleTime();
                mLastFedSampleUs = sampleUs;
                mFreeCount--;
                codec.queueInputBuffer(index, 0, size, loop.pts(sampleUs), 0);
                extractor.advance();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "feeding the decoder failed on " + mFile.getName(), e);
            lost();
        }
    }

    private void drop(int index) {
        MediaCodec codec = mCodec;
        if (codec == null) return;
        try {
            codec.releaseOutputBuffer(index, false);
        } catch (RuntimeException e) {
            Log.w(TAG, "dropping a frame failed", e);
            lost();
        }
    }

    /**
     * Sends the oldest decoded frame on to the texture's queue, ahead of its time, when none is
     * waiting there: the layer then only has to take it in on the frame it is due, with no wait
     * on the decoder inside its draw. A frame the layer was too late for (a newer one is due as
     * well) is dropped unseen.
     */
    private void send(long nowNs) {
        MediaCodec codec = mCodec;
        if (codec == null || !mPlaying || mSent) return;
        try {
            while (mReadyCount > 0) {
                long pts = mReadyPts[mReadyHead];
                int index = mReadyIndex[mReadyHead];
                mReadyHead = (mReadyHead + 1) % RING;
                mReadyCount--;
                boolean newerAlsoDue = mReadyCount > 0 && VideoPacer.dueBy(mPacer.dueNs(pts, nowNs), nowNs)
                    && VideoPacer.dueBy(mPacer.dueNs(mReadyPts[mReadyHead], nowNs), nowNs);
                if (newerAlsoDue) {
                    codec.releaseOutputBuffer(index, false);
                    continue;
                }
                // The stamp only has to differ from frame to frame: the channel sees by it that
                // the frame arrived.
                codec.releaseOutputBuffer(index, pts * 1000L + 1L);
                mSentPts = pts;
                mSent = true;
                break;
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "sending a frame failed on " + mFile.getName(), e);
            lost();
            return;
        }
        feed();
    }

    /**
     * When the frame waiting in the texture's queue is due, on the monotonic clock;
     * {@link Long#MAX_VALUE} while none waits there.
     */
    long nextDueNs(long nowNs) {
        if (!mSent || !mPlaying) return Long.MAX_VALUE;
        return mPacer.dueNs(mSentPts, nowNs);
    }

    /** How long the layer may sleep before it looks for a frame again, in milliseconds ({@link VideoPacer#sleepMs}). */
    long nextFrameDelayMs(long nowNs) {
        if (!mPlaying) return VideoPacer.IDLE_LOOK_MS;
        return mPacer.sleepMs(nextDueNs(nowNs), nowNs);
    }

    /** Whether the frame waiting in the texture's queue is to be taken in on the layer's frame at {@code frameTimeNs}. */
    boolean frameDue(long frameTimeNs) {
        long due = nextDueNs(frameTimeNs);
        return due != Long.MAX_VALUE && VideoPacer.dueBy(due, frameTimeNs);
    }

    /** The channel took the waiting frame in on the layer's frame at {@code frameTimeNs}: the next one goes out. */
    void shown(long frameTimeNs) {
        if (!mSent) return;
        mPacer.shown(mSentPts, frameTimeNs);
        mSent = false;
        // After the layer's draw, not inside it: sending waits on the decoder.
        mHandler.post(mSendNext);
    }

    /** The waiting frame never arrived in the texture: it is given up and the next one goes out. */
    void skipped() {
        mSent = false;
        mHandler.post(mSendNext);
    }

    private final Runnable mSendNext = () -> {
        if (!mReleased) send(System.nanoTime());
    };

    /**
     * True once after a decoder was let go with a frame still waiting in the texture's queue: the
     * channel takes that frame out, so the new decoder's frames are not each shown one late.
     */
    boolean takeStale() {
        boolean stale = mStale;
        mStale = false;
        return stale;
    }

    /** Shows at most {@code hz} of the file's frames a second; 0 for all of them. */
    void setMaxRateHz(int hz) {
        mPacer.setMaxRateHz(hz);
    }

    /** The decoded picture's size, before the container's rotation; 0 until known. */
    int width() {
        return mWidth;
    }

    int height() {
        return mHeight;
    }

    /** Playback cannot go on: the layer should go back to photo. */
    boolean failed() {
        return mFailed;
    }

    /** The layer stopped drawing: nothing more is decoded, the frames held stay held. */
    void pause() {
        mPlaying = false;
        mPacer.pause();
    }

    /** The layer draws again: playback goes on from the frame it stopped at. */
    void resume() {
        if (mReleased || mFailed || mPlaying) return;
        mPlaying = true;
        mHandler.post(() -> {
            if (mReleased || !mPlaying) return;
            if (mRestartOnResume) {
                mRestartOnResume = false;
                restart();
                return;
            }
            send(System.nanoTime());
            feed();
        });
    }

    /** The decoder is gone (taken by the system, or broken): once more from where it was, or give up. */
    private void lost() {
        closeCodec();
        if (mReleased || mFailed) return;
        if (!mPlaying) {
            // Nothing shows: the decoder is made again when playback goes on, and not before.
            mRestartOnResume = true;
            return;
        }
        restart();
    }

    private void restart() {
        long now = SystemClock.uptimeMillis();
        if (now - mRestartedAtMs < RESTART_WINDOW_MS) {
            Log.w(TAG, "the decoder failed again within " + RESTART_WINDOW_MS + " ms: giving up on " + mFile.getName());
            mFailed = true;
            return;
        }
        mRestartedAtMs = now;
        mPacer.pause();
        try {
            open(mLastFedSampleUs);
        } catch (IOException e) {
            Log.w(TAG, "the decoder could not be made again for " + mFile.getName(), e);
            mFailed = true;
        }
    }

    private void closeCodec() {
        mGeneration++;
        MediaCodec codec = mCodec;
        mCodec = null;
        mReadyCount = 0;
        mFreeCount = 0;
        if (mSent) mStale = true;
        mSent = false;
        if (codec != null) {
            try {
                codec.release();
            } catch (RuntimeException e) {
                Log.w(TAG, "decoder release failed", e);
            }
        }
        MediaExtractor extractor = mExtractor;
        mExtractor = null;
        if (extractor != null) extractor.release();
    }

    /**
     * Frees the decoder, the file and the thread; the surface is the caller's. It waits for the
     * decoder's thread to let go of the surface, but no longer than {@link #HANDOFF_WAIT_MS}: a
     * decoder that takes longer to close is logged and closes behind the caller's back.
     */
    void release() {
        mReleased = true;
        mPlaying = false;
        mHandler.removeCallbacksAndMessages(null);
        java.util.concurrent.CountDownLatch closed = new java.util.concurrent.CountDownLatch(1);
        mHandler.post(() -> {
            try {
                closeCodec();
            } finally {
                closed.countDown();
            }
        });
        mThread.quitSafely();
        try {
            if (!closed.await(HANDOFF_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                Log.w(TAG, "the decoder's thread did not let go of " + mFile.getName() + " in time");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
