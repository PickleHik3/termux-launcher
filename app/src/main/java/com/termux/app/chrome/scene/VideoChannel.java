package com.termux.app.chrome.scene;

import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.PorterDuff;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.media.MediaPlayer;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.WallVideo;

import java.io.File;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A video or GIF file as a channel: a {@link SurfaceTexture} over a {@code GL_TEXTURE_EXTERNAL_OES}
 * texture that the platform decoder ({@link VideoDecoder}: the picture only, looping) or an
 * {@link AnimatedImageDrawable} drawn on the surface's canvas feeds. One player, one texture, one
 * surface; {@link #release} frees all three.
 *
 * <p>A video is pulled ({@link #selfPaced}): the layer asks {@link #frameDue} on its own frame and
 * {@link #update} takes in the frame the decoder sent ahead when it is due, so the layer draws
 * exactly the frames the file holds, each on its vsync. A GIF, and a video on the platform's
 * player ({@code debug.tl.video_player} = {@code mediaplayer}, kept to measure against, and the
 * way out when no decoder can be made directly), push their frames: {@link #update} takes in
 * what arrived since the last tick and {@link #frameWaiting} tells the layer whether drawing
 * would show anything new.</p>
 */
final class VideoChannel implements SceneChannel {

    private static final String TAG = "VideoChannel";
    /**
     * {@code debug.tl.video_player}: {@code codec} (default) decodes the picture only
     * ({@link VideoDecoder}); {@code mediaplayer} plays the file through {@link MediaPlayer},
     * muted, which also decodes and plays out its sound track. Read when the channel is made.
     */
    private static final com.termux.terminal.DebugChoice PLAYER = new com.termux.terminal.DebugChoice(
        "debug.tl.video_player", "codec", com.termux.terminal.DebugSwitch.SYSTEM_PROPERTIES);
    /** Frames of the layer a sent frame may take to reach the texture before it is given up on. */
    private static final int LATCH_TRIES = 3;
    /** The longest side a GIF is decoded and drawn at. */
    static final int GIF_MAX_SIDE_PX = 1920;
    /** Frames taken in per tick at most (a 60 fps file drawn at 30 delivers two). */
    private static final int MAX_DRAIN = 8;

    @NonNull private final File mFile;
    private final boolean mGif;
    private int mTexture;
    @Nullable private SurfaceTexture mSurfaceTexture;
    @Nullable private Surface mSurface;
    @Nullable private Handler mHandler;
    private int mWidth, mHeight;

    /** Frames queued by the decoder that {@link #update} has not taken yet (video only). */
    @NonNull private final AtomicInteger mPending = new AtomicInteger();
    private volatile boolean mFailed;
    /** The transform of the latest frame, reused; identity until the first one. */
    @NonNull private final float[] mTransform = new float[16];
    @NonNull private final float[] mRect = new float[4];
    @NonNull private final float[] mPoint = new float[2];
    /**
     * A framed video's home view as fractions of its frame (ADR 0047), or null for the centre cover
     * of the whole frame; and the pan in screens the window is moved by. The window and the sample
     * rectangle are scratch, reused.
     */
    @Nullable private float[] mHome;
    private volatile float mPan;
    /** Trmx's stack pan down, in screen heights ({@link #setPanDown}). */
    private volatile float mPanDown;
    @NonNull private final float[] mWindow = new float[4];
    /** The container's rotation in degrees (video only), and the frame's own size as decoded. */
    private int mRotation;
    private int mRawW, mRawH;

    // Video, pulled: the decoder, and a frame sent that the texture has not taken in yet.
    @Nullable private VideoDecoder mDecoder;
    private int mLatchTries;
    private int mMaxRateHz;
    /** When the decoder first had no frame ready, on the monotonic clock; 0 while it has one. */
    private long mEmptySinceNs;

    // Video, on the platform's player.
    @Nullable private MediaPlayer mPlayer;
    private boolean mPrepared;
    /** The layer is drawing: the player should be running once it is prepared. */
    private boolean mWantPlay;

    // GIF.
    @Nullable private AnimatedImageDrawable mDrawable;
    @NonNull private final GifFlow mGifFlow = new GifFlow();
    private int mGifW, mGifH;

    VideoChannel(@NonNull File file) {
        mFile = file;
        mGif = VideoImport.isGif(file.getName());
        android.opengl.Matrix.setIdentityM(mTransform, 0);
    }

    @Override
    public void attach() {
        if (mTexture != 0) return;
        int[] tex = new int[1];
        GLES20.glGenTextures(1, tex, 0);
        mTexture = tex[0];
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, mTexture);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        // The scene thread has a Looper; callbacks come back on it.
        Looper looper = Looper.myLooper();
        mHandler = new Handler(looper != null ? looper : Looper.getMainLooper());
        SurfaceTexture st = new SurfaceTexture(mTexture);
        mSurfaceTexture = st;
        if (mGif) {
            st.setOnFrameAvailableListener(t -> mGifFlow.onFrameAvailable(), mHandler);
        } else {
            st.setOnFrameAvailableListener(t -> mPending.incrementAndGet(), mHandler);
        }
        mSurface = new Surface(st);
        mWantPlay = true;
        try {
            if (mGif) startGif(st); else startVideo();
        } catch (java.io.IOException | RuntimeException e) {
            Log.w(TAG, "could not start " + mFile.getName(), e);
            mFailed = true;
        }
    }

    // ---- Video -----------------------------------------------------------------------------

    private void startVideo() throws java.io.IOException {
        mRotation = readRotation();
        Surface surface = mSurface;
        Handler handler = mHandler;
        if (surface != null && handler != null
                && !"mediaplayer".equals(PLAYER.get(android.os.SystemClock.uptimeMillis()))) {
            VideoDecoder decoder = new VideoDecoder(mFile, surface, handler);
            try {
                decoder.start();
                decoder.setMaxRateHz(mMaxRateHz);
                mDecoder = decoder;
                setFrameSize(decoder.width(), decoder.height());
                return;
            } catch (java.io.IOException e) {
                Log.w(TAG, "no decoder of our own for " + mFile.getName() + ", the platform's player plays it", e);
                decoder.release();
            }
        }
        MediaPlayer mp = new MediaPlayer();
        mPlayer = mp;
        mp.setDataSource(mFile.getPath());
        mp.setSurface(mSurface);
        mp.setLooping(true);
        mp.setVolume(0f, 0f);
        mp.setOnVideoSizeChangedListener((p, w, h) -> setFrameSize(w, h));
        mp.setOnPreparedListener(p -> {
            mPrepared = true;
            setFrameSize(p.getVideoWidth(), p.getVideoHeight());
            if (mWantPlay) p.start();
        });
        mp.setOnErrorListener((p, what, extra) -> {
            Log.w(TAG, "player error " + what + "/" + extra + " on " + mFile.getName());
            mFailed = true;
            return true;
        });
        mp.prepareAsync();
    }

    /** The decoded frame's size; the size shown is turned by the container's rotation. */
    private void setFrameSize(int w, int h) {
        if (w == mRawW && h == mRawH) return;
        mRawW = w;
        mRawH = h;
        boolean turned = mRotation == 90 || mRotation == 270;
        mWidth = turned ? h : w;
        mHeight = turned ? w : h;
    }

    /** The container's rotation (0, 90, 180 or 270); MediaPlayer's size and the surface matrix do not apply it. */
    private int readRotation() {
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        try {
            r.setDataSource(mFile.getPath());
            String s = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            int deg = s == null ? 0 : Integer.parseInt(s.trim());
            return ((deg % 360) + 360) % 360;
        } catch (RuntimeException e) {
            return 0;
        } finally {
            try {
                r.release();
            } catch (java.io.IOException ignored) {
                // Nothing left to free.
            }
        }
    }

    // ---- GIF -------------------------------------------------------------------------------

    private void startGif(@NonNull SurfaceTexture st) throws java.io.IOException {
        Drawable d = ImageDecoder.decodeDrawable(ImageDecoder.createSource(mFile), (decoder, info, src) -> {
            int w = info.getSize().getWidth(), h = info.getSize().getHeight();
            int longest = Math.max(w, h);
            if (longest > GIF_MAX_SIDE_PX) {
                float k = GIF_MAX_SIDE_PX / (float) longest;
                decoder.setTargetSize(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)));
            }
        });
        if (!(d instanceof AnimatedImageDrawable)) {
            // A one-frame GIF decodes as a still drawable: draw it once, nothing moves.
            mGifW = Math.max(1, d.getIntrinsicWidth());
            mGifH = Math.max(1, d.getIntrinsicHeight());
            mWidth = mGifW;
            mHeight = mGifH;
            st.setDefaultBufferSize(mGifW, mGifH);
            mStill = d;
            mGifFlow.markDue();
            return;
        }
        AnimatedImageDrawable a = (AnimatedImageDrawable) d;
        mGifW = Math.max(1, a.getIntrinsicWidth());
        mGifH = Math.max(1, a.getIntrinsicHeight());
        mWidth = mGifW;
        mHeight = mGifH;
        st.setDefaultBufferSize(mGifW, mGifH);
        a.setBounds(0, 0, mGifW, mGifH);
        a.setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
        // The drawable advances by its own clock when drawn and asks (through scheduleSelf, then
        // invalidateSelf) to be drawn again when its next frame is due: the callback marks that.
        a.setCallback(mGifCallback);
        mDrawable = a;
        mGifFlow.markDue();
        a.start();
    }

    @Nullable private Drawable mStill;

    private final Drawable.Callback mGifCallback = new Drawable.Callback() {
        @Override
        public void invalidateDrawable(@NonNull Drawable who) {
            mGifFlow.markDue();
        }

        @Override
        public void scheduleDrawable(@NonNull Drawable who, @NonNull Runnable what, long when) {
            Handler h = mHandler;
            if (h != null) h.postAtTime(what, who, when);
        }

        @Override
        public void unscheduleDrawable(@NonNull Drawable who, @NonNull Runnable what) {
            Handler h = mHandler;
            if (h != null) h.removeCallbacks(what, who);
        }
    };

    private boolean mSoftwareCanvas;

    /** A hardware canvas (no CPU copy of the frame); the software one once the hardware one has thrown. */
    @NonNull
    private Canvas lockCanvas(@NonNull Surface surface) {
        if (!mSoftwareCanvas) {
            try {
                return surface.lockHardwareCanvas();
            } catch (IllegalStateException | IllegalArgumentException | Surface.OutOfResourcesException e) {
                Log.w(TAG, "hardware canvas unavailable, drawing the GIF in software", e);
                mSoftwareCanvas = true;
            }
        }
        return surface.lockCanvas(null);
    }

    /** Draws the GIF's current frame into the surface and takes it into the texture. */
    private void drawGif() {
        Surface surface = mSurface;
        SurfaceTexture st = mSurfaceTexture;
        Drawable d = mDrawable != null ? mDrawable : mStill;
        if (surface == null || st == null || d == null) return;
        Canvas canvas = null;
        try {
            canvas = lockCanvas(surface);
            canvas.drawColor(0, PorterDuff.Mode.CLEAR);
            d.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
            d.draw(canvas);
        } catch (IllegalArgumentException | IllegalStateException | Surface.OutOfResourcesException e) {
            Log.w(TAG, "could not draw the GIF frame", e);
            mGifFlow.drawFailed();
            return;
        } finally {
            if (canvas != null) surface.unlockCanvasAndPost(canvas);
        }
        if (d == mStill) mStill = null;   // a still is drawn once
        // The buffer arrives later (the hardware canvas renders asynchronously): update() takes it in.
        mGifFlow.posted();
    }

    private void takeGifFrame(@NonNull SurfaceTexture st) {
        try {
            st.updateTexImage();
            st.getTransformMatrix(mTransform);
        } catch (RuntimeException e) {
            Log.w(TAG, "could not take in the GIF frame", e);
        } finally {
            mGifFlow.taken();
        }
    }

    // ---- SceneChannel ------------------------------------------------------------------------

    @Override
    public int textureId() {
        return mTexture;
    }

    @Override
    public boolean external() {
        return true;
    }

    /** True when a frame is waiting: drawing the scene now would show something new. */
    boolean frameWaiting() {
        return mGif ? mGifFlow.waiting() : mPending.get() > 0;
    }

    /** True for a video the layer pulls frame by frame ({@link #frameDue}); false for one that pushes ({@link #frameWaiting}). */
    boolean selfPaced() {
        return mDecoder != null;
    }

    /** Pulled video: whether {@link #update} on the layer's frame at {@code frameTimeNanos} would show a new frame. */
    boolean frameDue(long frameTimeNanos) {
        VideoDecoder d = mDecoder;
        return d != null && d.frameDue(frameTimeNanos);
    }

    /**
     * Pulled video: how long the layer may sleep before its next frame, in milliseconds; 0 while a
     * frame is due, on its way to the texture, or only late (the layer then looks again on the
     * next vsync); a video with no frame coming is looked at {@link VideoPacer#IDLE_LOOK_MS} apart.
     */
    long nextFrameDelayMs(long nowNs) {
        VideoDecoder d = mDecoder;
        if (d == null) return 0L;
        long due = d.nextDueNs(nowNs);
        if (due != Long.MAX_VALUE) {
            mEmptySinceNs = 0L;
            return VideoPacer.delayMs(due, nowNs);
        }
        if (mEmptySinceNs == 0L) mEmptySinceNs = nowNs;
        return VideoPacer.idleDelayMs(nowNs - mEmptySinceNs);
    }

    /** Shows at most {@code hz} of a pulled video's frames a second (the chosen rate); 0 for all. */
    void setMaxRateHz(int hz) {
        mMaxRateHz = hz;
        VideoDecoder d = mDecoder;
        if (d != null) d.setMaxRateHz(hz);
    }

    /** The player or the decoder broke: the layer should go back to photo. */
    boolean failed() {
        VideoDecoder d = mDecoder;
        return mFailed || (d != null && d.failed());
    }

    /**
     * Pulled video: takes in the frame the decoder sent ahead, on the layer's frame it is due.
     * A frame still on its way is looked for again on the next few frames, then given up.
     */
    private boolean updatePulled(@NonNull VideoDecoder d, @NonNull SurfaceTexture st, long frameTimeNanos) {
        try {
            // A frame of a decoder since replaced: out of the way of the new one's.
            if (d.takeStale()) st.updateTexImage();
            if (!d.frameDue(frameTimeNanos)) return false;
            setFrameSize(d.width(), d.height());
            long before = st.getTimestamp();
            st.updateTexImage();
            if (st.getTimestamp() == before) {
                if (++mLatchTries >= LATCH_TRIES) {
                    mLatchTries = 0;
                    d.skipped();
                }
                return false;
            }
            mLatchTries = 0;
            // A frame shown: the decoder is keeping up, however empty its queue is behind it.
            mEmptySinceNs = 0L;
            st.getTransformMatrix(mTransform);
            d.shown(frameTimeNanos);
        } catch (RuntimeException e) {
            Log.w(TAG, "could not take in a video frame", e);
            mLatchTries = 0;
            return false;
        }
        return true;
    }

    @Override
    public boolean update(long frameTimeNanos) {
        SurfaceTexture st = mSurfaceTexture;
        if (st == null) return false;
        if (mGif) {
            if (mGifFlow.shouldTake()) {
                takeGifFrame(st);
                return true;
            }
            if (mGifFlow.shouldDraw()) drawGif();
            return false;
        }
        VideoDecoder d = mDecoder;
        if (d != null) return updatePulled(d, st, frameTimeNanos);
        int n = Math.min(mPending.getAndSet(0), MAX_DRAIN);
        if (n <= 0) return false;
        try {
            for (int i = 0; i < n; i++) st.updateTexImage();
            st.getTransformMatrix(mTransform);
        } catch (RuntimeException e) {
            Log.w(TAG, "could not take in a video frame", e);
            return false;
        }
        return true;
    }

    /** The framed video's home view, or null for the whole frame's centre cover. */
    void setHome(@Nullable float[] home) {
        mHome = home == null ? null : home.clone();
    }

    /** The pan, in screens from Home page 1's view; takes effect at the next draw. */
    void setPan(float screens) {
        mPan = screens;
    }

    /** The stack's pan down, in screen heights from Home's view; takes effect at the next draw. */
    void setPanDown(float screens) {
        mPanDown = screens;
    }

    @Override
    public boolean transform(@NonNull float[] out16, int targetW, int targetH) {
        float[] home = mHome;
        if (home != null && mWidth > 0 && mHeight > 0) {
            WallVideo.windowInto(home, mPan, mPanDown, mWindow);
            // A landscape layer keeps the centre cover of the whole frame: no parallax there.
            if (WallVideo.fitsTarget(mWindow, mWidth, mHeight, targetW, targetH)) {
                WallVideo.coverWithin(mWindow, mWidth, mHeight, targetW, targetH);
                WallVideo.uvRectInto(mWindow, mRect);
                VideoCrop.fillFromRect(out16, mTransform, mGif ? 0 : mRotation, mRect, mPoint);
                return true;
            }
        }
        VideoCrop.fill(out16, mTransform, mWidth, mHeight, mGif ? 0 : mRotation, targetW, targetH,
            mRect, mPoint);
        return true;
    }

    /**
     * The part of the picture on screen, in the video's own pixels, as the last {@link #transform}
     * framed it; 0 before the first.
     */
    float visibleWidth() {
        return (mRect[2] - mRect[0]) * mWidth;
    }

    float visibleHeight() {
        return (mRect[3] - mRect[1]) * mHeight;
    }

    @Override
    public int width() {
        return mWidth;
    }

    @Override
    public int height() {
        return mHeight;
    }

    @Override
    public void pause() {
        mWantPlay = false;
        mEmptySinceNs = 0L;
        VideoDecoder d = mDecoder;
        if (d != null) d.pause();
        MediaPlayer p = mPlayer;
        if (p != null && mPrepared) {
            try {
                if (p.isPlaying()) p.pause();
            } catch (IllegalStateException e) {
                Log.w(TAG, "pause failed", e);
            }
        }
        AnimatedImageDrawable a = mDrawable;
        if (a != null) a.stop();
    }

    @Override
    public void resume() {
        mWantPlay = true;
        mEmptySinceNs = 0L;
        VideoDecoder d = mDecoder;
        if (d != null) d.resume();
        MediaPlayer p = mPlayer;
        if (p != null && mPrepared) {
            try {
                if (!p.isPlaying()) p.start();
            } catch (IllegalStateException e) {
                Log.w(TAG, "resume failed", e);
            }
        }
        AnimatedImageDrawable a = mDrawable;
        if (a != null && !a.isRunning()) {
            a.start();
            mGifFlow.markDue();
        }
    }

    @Override
    public void release() {
        VideoDecoder d = mDecoder;
        mDecoder = null;
        mLatchTries = 0;
        if (d != null) d.release();
        MediaPlayer p = mPlayer;
        mPlayer = null;
        mPrepared = false;
        mWantPlay = false;
        if (p != null) {
            p.setOnPreparedListener(null);
            p.setOnErrorListener(null);
            p.setOnVideoSizeChangedListener(null);
            try {
                p.release();
            } catch (RuntimeException e) {
                Log.w(TAG, "player release failed", e);
            }
        }
        AnimatedImageDrawable a = mDrawable;
        mDrawable = null;
        mStill = null;
        if (a != null) {
            a.stop();
            a.setCallback(null);
        }
        Handler h = mHandler;
        if (h != null) h.removeCallbacksAndMessages(null);
        mHandler = null;
        Surface s = mSurface;
        mSurface = null;
        if (s != null) s.release();
        SurfaceTexture st = mSurfaceTexture;
        mSurfaceTexture = null;
        if (st != null) {
            st.setOnFrameAvailableListener(null);
            st.release();
        }
        if (mTexture != 0) {
            GLES20.glDeleteTextures(1, new int[] {mTexture}, 0);
            mTexture = 0;
        }
    }
}
