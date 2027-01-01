package com.termux.app.chrome.scene;

import android.animation.ValueAnimator;
import android.content.Context;
import android.opengl.EGL14;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.os.Trace;
import android.util.Log;
import android.view.Choreographer;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowInsets;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.terminal.FrameProbe;

import java.io.File;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/**
 * The wallpaper scene layer: one full-window {@link SurfaceView} at the default Z order, so the
 * display composites the launcher window over it and a scene frame never repaints the window. The
 * scene is the user's fragment shader ({@link ShaderPrelude}), drawn by OpenGL ES 3 on a context of
 * the layer's own: into a texture at the render scale ({@link ShaderSafety.Quality}), then
 * stretched onto the view's {@code Surface} and swapped. No view of the launcher window is
 * invalidated for a scene frame.
 *
 * <p>Threads. Everything that draws lives on one dedicated {@link HandlerThread} (the
 * <i>scene thread</i>): its own {@link Choreographer}, the EGL context ({@link SceneGl}), the
 * program, the channels, the low-resolution glass pass and its images, and the shader's inputs.
 * The main thread only (a) keeps the gates (visible, screen on, Lazy mode, animations), (b) hands
 * over the pointer through a lock-free {@link SceneEventRing}, (c) polls the keyboard height a few
 * times a second, and (d) marshals surface lifecycle. Config is volatile fields. A touch wakes the
 * scene thread only when it has gone idle ({@link #mAwake}); while it runs, the next frame finds
 * the record.</p>
 *
 * <p>Surface lifecycle: {@code surfaceCreated}/{@code surfaceChanged} post to the scene thread;
 * {@code surfaceDestroyed} and {@link #destroy} post and <b>wait</b> (bounded) for the scene thread
 * to let go of the surface, because the surface must not be touched once they return. A frame
 * callback re-checks the surface flag the scene thread itself owns, so nothing draws to a surface
 * after that runnable has run.</p>
 *
 * <p>Frame policy: a {@link Choreographer} frame callback runs while the layer could be seen and
 * skips frames down to the shader's rate ({@link SceneFramePolicy}). No callback is posted at all
 * while the layer is hidden, the screen is off, Lazy mode is on, or nothing moves (animations off,
 * battery saver, heat, a shader held while typing or for weight). The shader's clock runs only
 * while frames are drawn, so it continues where it paused ({@link ShaderInputs#advance}).</p>
 *
 * <p>Safety (spec decision 8): a lost context is recreated once, a second loss within
 * {@link ShaderSafety#LOSS_WINDOW_MS} reverts to photo through {@link Listener#onRevert}; heavy
 * frames step the quality down and at Quarter hold the still ({@link #heldReason}); after
 * {@link ShaderSafety#PENDING_CLEAR_MS} of drawing the pending marker is cleared.</p>
 */
public final class SceneLayerView extends SurfaceView implements SurfaceHolder.Callback {

    private static final String TAG = "SceneLayer";
    private static final long KEYBOARD_REFRESH_MS = 250L;
    private static final long GATE_REFRESH_MS = 1000L;
    /** The longest the main thread waits for the scene thread to let go of a surface. */
    private static final long HANDOFF_WAIT_MS = 1000L;
    /** How often the debug shader file's time stamp is looked at. */
    private static final long WATCH_MS = 1000L;
    private static final long BATTERY_MS = 30_000L;
    /** "Never": a time field compared as {@code now - field} must not start at Long.MIN_VALUE (it overflows). */
    private static final long NONE_MS = Long.MIN_VALUE;

    /** Why the layer asks to go back to photo. */
    public static final String REVERT_CONTEXT_LOST = "context_lost";
    public static final String REVERT_NO_GLES3 = "no_gles3";
    public static final String REVERT_COMPILE = "compile";
    public static final String REVERT_VIDEO = "video";

    /** What the layer runs: one shader file, its channel image and its quality. Immutable. */
    public static final class Spec {
        /** Two specs with the same key are the same layer (the controller keeps it). */
        @NonNull public final String key;
        @NonNull public final File source;
        @Nullable public final File channel0;
        /** The depth image of the photo in channel 0, or null. */
        @Nullable public final File channel1;
        @NonNull public final ShaderSafety.Quality quality;
        /** Debug route: reload the source when its time stamp moves, and never revert on errors. */
        public final boolean debugFile;
        /** A video or GIF to play through the passthrough program (spec decision 9); null for a shader. */
        @Nullable public final File video;
        /**
         * A framed video's home view as fractions of its frame (ADR 0047), which the layer shows
         * and pans from; null shows the centre cover of the whole frame, as a video always was.
         */
        @Nullable public final float[] videoHome;
        /**
         * A shader photo's home view as fractions of the photo kept whole ({@code {left, top, right,
         * bottom}}, top-left origin; ADR 0047), or null when it was set without framing and the
         * shader is told the centre cover.
         */
        @Nullable public final float[] photoHome;
        /** The subject mask of the photo in channel 0 (iChannel2), or null: the channel then reads zero. */
        @Nullable public final File channel2;
        /** The Layered photo the photo came from, whose clock and front the launcher draws over the shader; or null. */
        @Nullable public final String layeredId;

        /** A video layer: Full quality, the file is its own source. */
        public Spec(@NonNull String key, @NonNull File videoFile, boolean debugFile) {
            this(key, videoFile, debugFile, null);
        }

        /** A framed video layer: {@code videoHome} is {@code {left, top, right, bottom}} of its frame. */
        public Spec(@NonNull String key, @NonNull File videoFile, boolean debugFile,
                    @Nullable float[] videoHome) {
            this.videoHome = videoHome == null ? null : videoHome.clone();
            this.photoHome = null;
            this.key = key;
            this.source = videoFile;
            this.channel0 = null;
            this.channel1 = null;
            this.channel2 = null;
            this.layeredId = null;
            this.quality = ShaderSafety.Quality.FULL;
            this.debugFile = debugFile;
            this.video = videoFile;
        }

        public Spec(@NonNull String key, @NonNull File source, @Nullable File channel0, @Nullable File channel1,
                    @NonNull ShaderSafety.Quality quality, boolean debugFile) {
            this(key, source, channel0, channel1, quality, debugFile, null);
        }

        /** A shader layer whose photo was framed: {@code photoHome} is its home view as fractions of the photo. */
        public Spec(@NonNull String key, @NonNull File source, @Nullable File channel0, @Nullable File channel1,
                    @NonNull ShaderSafety.Quality quality, boolean debugFile, @Nullable float[] photoHome) {
            this(key, source, channel0, channel1, null, null, quality, debugFile, photoHome);
        }

        /** A shader on a Layered photo: {@code channel2} is its subject mask and {@code layeredId} its source. */
        public Spec(@NonNull String key, @NonNull File source, @Nullable File channel0, @Nullable File channel1,
                    @Nullable File channel2, @Nullable String layeredId,
                    @NonNull ShaderSafety.Quality quality, boolean debugFile, @Nullable float[] photoHome) {
            this.channel2 = channel2;
            this.layeredId = layeredId;
            this.photoHome = photoHome == null ? null : photoHome.clone();
            this.key = key;
            this.source = source;
            this.channel0 = channel0;
            this.channel1 = channel1;
            this.quality = quality;
            this.debugFile = debugFile;
            this.video = null;
            this.videoHome = null;
        }
    }

    /** Main-thread callbacks. */
    public interface Listener {
        /** The shader cannot go on: the choice should go back to photo. {@code reason} is a REVERT_* constant. */
        void onRevert(@NonNull String reason);

        /** A program built from {@code source} is now the one this layer draws. */
        default void onBuilt(@NonNull String source) {}
    }

    private static final FrameProbe.Source FRAMES = FrameProbe.source("scene");

    // ---- Main thread ---------------------------------------------------------------------------

    @NonNull private final SceneEventRing mRing = new SceneEventRing();
    @NonNull private final Handler mMain = new Handler(Looper.getMainLooper());
    @NonNull private final BooleanSupplier mLazyMode;
    @NonNull private final Listener mListener;
    @NonNull private final int[] mScreenLoc = new int[2];
    private final float mDensity;
    @NonNull private final Spec mSpec;
    @NonNull private final Context mAppContext;
    @Nullable private Loop mLoop;
    private boolean mAnimatorsOn = true;
    private boolean mLazy;
    private boolean mScreenOn = true;
    private boolean mDestroyed;
    private boolean mMainSurfaceReady;
    private boolean mPolling;
    private long mGateAtMs = Long.MIN_VALUE;
    private boolean mReverted;

    // ---- Shared between the threads ------------------------------------------------------------

    /** The layer could be seen and may draw; written by the main thread, read by the scene thread. */
    private volatile boolean mRun;
    /** Ambient motion may run (animations are on). */
    private volatile boolean mMotion = true;
    private volatile long mPeriodNs = SceneFramePolicy.ambientPeriodNs(SceneFramePolicy.DEFAULT_RATE_HZ);
    private volatile long mGlassPeriodNs = SceneFramePolicy.ambientPeriodNs(SceneFramePolicy.DEFAULT_GLASS_RATE_HZ);
    private volatile boolean mGlassLowRes = true;
    /** Battery saver or severe heat: no motion, the last frame held. */
    private volatile boolean mPowerHold;
    /** Keep moving (ADR 0066): the shader draws at its rate all the time instead of resting. */
    private volatile boolean mKeepMoving;
    /** Uptime of the last wake ({@link #wakeMotion}); read by the scene thread's {@link SceneWake}. */
    private volatile long mWakeAtMs = Long.MIN_VALUE;
    /** The render scale the user chose; the scene thread may step below it for weight. */
    private volatile ShaderSafety.Quality mQuality;
    /** Why the shader holds at its still on its own ({@link ShaderSafety#REASON_TOO_HEAVY}), or null. */
    @Nullable private volatile String mHeldReason;
    private volatile float mPageOffset, mKeyboard;
    /** A framed video's pan, in screens from Home page 1's view ({@link #setWallPan}); and its change count. */
    private volatile float mWallPan;
    /** Trmx's stack pan down, in screen heights from Home's view ({@link #setWallPanDown}). */
    private volatile float mWallPanDown;
    /** The shader declares tlViewOffset, so a pan is worth a draw; set on the scene thread when it builds. */
    private volatile boolean mWantsPan;
    private volatile int mWallPanGen;
    /** The {@link ShaderStore#proofKey} of what this layer was built from; null proves nothing (debug routes). */
    @Nullable private volatile String mProofKey;

    /**
     * The content this layer plays, as {@link ShaderStore#proofKey} names it: after 3 s of drawing
     * it is proven and its pending marker goes. Main thread, right after construction.
     */
    public void setProofKey(@Nullable String key) {
        mProofKey = key;
    }

    /** True once the built shader declares tlViewOffset: it follows the pan, and so does whatever is drawn over it. */
    public boolean followsPan() {
        return mWantsPan;
    }

    /** The look's dark flag and colours (accent, surface, on-surface); applied when {@link #mLookGen} moves. */
    private volatile boolean mDark;
    private volatile int mAccent, mSurface, mOnSurface;
    private volatile int mLookGen;
    /** Moves when the glass wants its frame at another blur: a scene at rest draws it once more. */
    private volatile int mGlassBlurGen;
    @NonNull private final Runnable mGlassBlurMoved = () -> {
        mGlassBlurGen++;
        wake();
    };
    private static final com.termux.terminal.DebugChoice SHADER_GUARD = new com.termux.terminal.DebugChoice(
        SceneFramePolicy.PROP_SHADER_GUARD, "on", com.termux.terminal.DebugSwitch.SYSTEM_PROPERTIES);
    private static final com.termux.terminal.DebugChoice GLASS_DIV = new com.termux.terminal.DebugChoice(
        SceneFramePolicy.PROP_GLASS_DIV, Integer.toString(SceneFramePolicy.DEFAULT_GLASS_DIV),
        com.termux.terminal.DebugSwitch.SYSTEM_PROPERTIES);
    /** The view's size as laid out; a video's surface buffers may be smaller ({@link VideoSurfaceFit}). */
    private volatile int mViewW, mViewH;
    /**
     * {@code debug.tl.scene_video_surface}: {@code fit} (default) gives a video smaller than the
     * screen surface buffers of its own size, which the display scales up; {@code full} keeps them
     * the view's size.
     */
    private static final com.termux.terminal.DebugChoice VIDEO_SURFACE = new com.termux.terminal.DebugChoice(
        "debug.tl.scene_video_surface", "fit", com.termux.terminal.DebugSwitch.SYSTEM_PROPERTIES);
    /** The scene thread has a frame callback pending or is mid-frame: it will see new work by itself. */
    private volatile boolean mAwake;
    /** Speed, Intensity, Colours and own knob values (spec §4); a change draws one frame. */
    @NonNull private volatile ShaderKnobs mKnobs = ShaderKnobs.DEFAULT;
    private volatile int mKnobsGen;
    /** The built shader's own knobs, in order; scene thread. */
    @NonNull private java.util.List<ShaderParams.Param> mParams = java.util.Collections.emptyList();
    /** Written by the scene thread after each step of the clock; read when the layer goes. */
    private volatile double mClockSec;
    private volatile double mStartClockSec;
    /** A fresh layer's first page offset and pans are where it starts, not a slide: they do not wake. */
    private boolean mPageOffsetSet;
    private boolean mWallPanSet;
    private boolean mWallPanDownSet;
    private final AtomicBoolean mKickPending = new AtomicBoolean();
    private volatile long mDrawCount;

    @NonNull private final Runnable mPoll = this::poll;

    public SceneLayerView(@NonNull Context context, @NonNull Spec spec,
                          @NonNull BooleanSupplier lazyMode, @NonNull Listener listener) {
        super(context);
        mSpec = spec;
        mQuality = spec.quality;
        mAppContext = context.getApplicationContext();
        mLazyMode = lazyMode;
        mListener = listener;
        mDensity = context.getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Default Z order on purpose (no setZOrderOnTop / media overlay): the surface sits below
        // the window, which the display composites over it.
        getHolder().addCallback(this);
        addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> publishRect());
    }

    /** Tells the glass where on screen the live frame lies: this layer's rect. */
    private void publishRect() {
        int vw = getWidth(), vh = getHeight();
        if (vw != mViewW || vh != mViewH) {
            mViewW = vw;
            mViewH = vh;
            // The layer frames the picture, and sizes a video's buffers, for the view's size: it is
            // told here, so it draws for the new shape even while nothing moves.
            Loop loop = mLoop;
            if (loop != null) loop.handler.post(loop::viewResized);
        }
        getLocationOnScreen(mScreenLoc);
        LiveSceneFrame.setRoot(getRootView());
        LiveSceneFrame.setBlurListener(mGlassBlurMoved);
        LiveSceneFrame.setRect(mScreenLoc[0], mScreenLoc[1], mScreenLoc[0] + getWidth(),
            mScreenLoc[1] + getHeight());
    }

    // ---- Configuration, from the controller ---------------------------------------------------

    public void setRateHz(int hz) {
        long period = SceneFramePolicy.ambientPeriodNs(hz);
        if (period == mPeriodNs) return;
        mPeriodNs = period;
        kick();
    }

    /** The user's quality; a change clears a hold for weight and redraws. */
    public void setQuality(@NonNull ShaderSafety.Quality quality) {
        if (quality == mSpec.quality && quality == mQuality) return;
        mQuality = quality;
        mHeldReason = null;
        kick();
    }

    /**
     * Battery saver or severe heat (see {@link SceneFramePolicy#holdAtStill}): while set the shader
     * holds its last frame and draws nothing more; when cleared it goes on from where it stopped.
     */
    public void setPowerHold(boolean hold) {
        if (hold == mPowerHold) return;
        mPowerHold = hold;
        kick();
    }

    /** Keep moving: draw at the rate all the time, or rest between wakes (the default). */
    public void setKeepMoving(boolean keepMoving) {
        if (keepMoving == mKeepMoving) return;
        mKeepMoving = keepMoving;
        kick();
    }

    /**
     * Something woke the wallpaper (ADR 0066): a shader plays for {@link SceneWake#AWAKE_MS} after
     * the last wake, then eases to a stop. A wake while the layer cannot be seen counts from now, so
     * an unlock heard before the window shows still plays when it does.
     */
    public void wakeMotion() {
        mWakeAtMs = SystemClock.uptimeMillis();
        kick();
    }

    /**
     * The shader's clock, seconds, as the last frame left it: a layer built again for the same scene
     * starts from here ({@link #startClockAt}), so a return to Home continues where it stopped.
     */
    public double clockSec() {
        return mClockSec;
    }

    /** Before the layer is attached: the clock its first frame starts from. */
    public void startClockAt(double sec) {
        mStartClockSec = Math.max(0d, sec);
        // A layer that rests from its first frame never steps the clock: it still reports where it is.
        mClockSec = mStartClockSec;
    }

    public void setGlassRateHz(int hz) {
        mGlassPeriodNs = SceneFramePolicy.ambientPeriodNs(hz);
    }

    public void setGlassLowRes(boolean lowRes) {
        if (lowRes == mGlassLowRes) return;
        mGlassLowRes = lowRes;
        if (!lowRes) {
            Loop loop = mLoop;
            if (loop != null) loop.handler.post(loop::closeLowRes);
        }
        kick();
    }

    /**
     * {@code tlPageOffset}, 0..1: how far the home screen's pages have slid, from
     * {@code SceneController.setPageOffset}. It stays 0 until a caller sets it.
     */
    public void setPageOffset(float offset) {
        float v = Math.max(0f, Math.min(1f, offset));
        boolean first = !mPageOffsetSet;
        mPageOffsetSet = true;
        if (v == mPageOffset) return;
        mPageOffset = v;
        // Every slide between pages moves it, parallax or not: a slide wakes the scene.
        if (first) return;
        mWakeAtMs = SystemClock.uptimeMillis();
        kick();
    }

    /**
     * The view's pan, in screens: how far the pages have moved the wall from the home view,
     * anchored on Home page 1 ({@code WallMap#acrossPx} over the screen's width). It is
     * {@code tlViewOffset.x} of a shader and the window of a framed video ({@code Spec#videoHome}).
     * Per frame of a slide: stores a number and, when it moved, asks for one draw, for a framed
     * video and for a shader that declares {@code tlViewOffset}; nothing otherwise.
     */
    public void setWallPan(float screens) {
        boolean first = !mWallPanSet;
        mWallPanSet = true;
        if (screens == mWallPan) return;
        mWallPan = screens;
        // A page slide wakes the scene: the launcher is drawing every frame of it anyway.
        if (!first) mWakeAtMs = SystemClock.uptimeMillis();
        if (mSpec.video != null ? mSpec.videoHome == null : !mWantsPan) {
            kick();
            return;
        }
        mWallPanGen++;
        kick();
    }

    /**
     * The stack's pan down under Trmx, in screen heights ({@code WallMap#downPx} over the
     * screen's height): {@code tlViewOffset.y} of a shader and the window's drop for a framed video.
     * Per frame of a move through the stack: as {@link #setWallPan}, one number and one draw.
     */
    public void setWallPanDown(float screens) {
        boolean first = !mWallPanDownSet;
        mWallPanDownSet = true;
        if (screens == mWallPanDown) return;
        mWallPanDown = screens;
        // A move through the stack wakes the scene, as a page slide does.
        if (!first) mWakeAtMs = SystemClock.uptimeMillis();
        if (mSpec.video != null ? mSpec.videoHome == null : !mWantsPan) {
            kick();
            return;
        }
        mWallPanGen++;
        kick();
    }

    /** The scene's knobs; a change is drawn at once, resting or not. */
    public void setKnobs(@NonNull ShaderKnobs knobs) {
        if (knobs.equals(mKnobs)) return;
        mKnobs = knobs;
        mKnobsGen++;
        kick();
    }

    /** {@code tlDark} and {@code tlColor0..2}: the look's accent, surface and on-surface (ARGB). */
    public void setLook(boolean dark, int accent, int surface, int onSurface) {
        if (dark == mDark && accent == mAccent && surface == mSurface && onSurface == mOnSurface
            && mLookGen != 0) {
            return;
        }
        mDark = dark;
        mAccent = accent;
        mSurface = surface;
        mOnSurface = onSurface;
        mLookGen++;
        kick();
    }

    /** Scene frames drawn so far, for the invalidation diagnostic. */
    public long drawCount() {
        return mDrawCount;
    }

    /** {@link ShaderSafety#REASON_TOO_HEAVY} while the shader holds at its still for weight, else null. */
    @Nullable
    public String heldReason() {
        return mHeldReason;
    }

    boolean isVideo() {
        return mSpec.video != null;
    }

    @Nullable
    float[] videoHome() {
        return mSpec.videoHome;
    }

    /** Which shader this layer runs: its {@link Spec#key}. */
    @NonNull
    public String key() {
        return mSpec.key;
    }

    // ---- The pointer: main thread, no lock, no allocation --------------------------------------

    /** A pointer record at screen px: {@link SceneEventRing#DOWN}, {@code MOVE} or {@code UP}. */
    public void touch(int kind, float rawX, float rawY) {
        if (kind == SceneEventRing.DOWN && !motionAllowed()) return;
        mRing.push(kind, rawX - mScreenLoc[0], rawY - mScreenLoc[1]);
        wake();
    }

    public void touchDown(float rawX, float rawY) {
        touch(SceneEventRing.DOWN, rawX, rawY);
    }

    public void touchMove(float rawX, float rawY) {
        touch(SceneEventRing.MOVE, rawX, rawY);
    }

    public void touchUp(float rawX, float rawY) {
        touch(SceneEventRing.UP, rawX, rawY);
    }

    /** How long a shader and the glass pass hold still after a key, so typing never shares the GPU. */
    static final long TYPING_HOLD_MS = 1500L;
    /** Uptime until which a shader's motion and the glass pass hold still; written on main. */
    private volatile long mHoldUntilMs;

    /**
     * A key was committed: a shader's motion and the glass pass stop until the typing pauses for
     * {@link #TYPING_HOLD_MS}; a video plays on ({@link SceneFramePolicy#typingHoldsMotion}).
     * No wake: a running loop sees the hold on its next frame, and an idle one has nothing to stop.
     */
    public void holdForTyping() {
        mHoldUntilMs = SystemClock.uptimeMillis() + TYPING_HOLD_MS;
    }

    private boolean motionAllowed() {
        refreshGates(SystemClock.uptimeMillis());
        return mAnimatorsOn && !mLazy;
    }

    // ---- Gates and waking the scene thread -----------------------------------------------------

    /** Re-reads the gates and wakes the scene thread when there is a reason to run. */
    public void kick() {
        refreshGates(SystemClock.uptimeMillis());
        updateRun();
    }

    /** Lazy mode was switched. A layer that rests for it reads its gates no more, so it is told. */
    void onLazyModeChanged() {
        mGateAtMs = Long.MIN_VALUE;
        kick();
    }

    private void refreshGates(long nowMs) {
        if (mGateAtMs != Long.MIN_VALUE && nowMs - mGateAtMs < GATE_REFRESH_MS && nowMs >= mGateAtMs) {
            return;
        }
        mGateAtMs = nowMs;
        boolean animators = ValueAnimator.areAnimatorsEnabled();
        boolean lazy = mLazyMode.getAsBoolean();
        boolean changed = animators != mAnimatorsOn || lazy != mLazy;
        mAnimatorsOn = animators;
        mLazy = lazy;
        mMotion = animators;
        if (changed) updateRun();
    }

    /** Recomputes whether the layer could be seen; starts the poll and wakes the scene thread when it can. */
    private void updateRun() {
        boolean run = !mDestroyed && mScreenOn && isShown() && getWindowVisibility() == VISIBLE
            && mMainSurfaceReady && !mLazy && SceneController.isSupported();
        mRun = run;
        if (!run) return;
        if (!mPolling) {
            mPolling = true;
            mMain.post(mPoll);
        }
        wake();
    }

    /** The keyboard height can only be read here: poll it a few times a second while the layer runs. */
    private void poll() {
        // mPolling stays set while this runs, so updateRun() does not post a second poll loop.
        refreshGates(SystemClock.uptimeMillis());
        updateRun();
        if (!mRun) {
            mPolling = false;
            return;
        }
        mKeyboard = keyboardFraction();
        mPolling = true;
        mMain.postDelayed(mPoll, KEYBOARD_REFRESH_MS);
    }

    /**
     * {@code tlKeyboard}: the system keyboard's height as a fraction of this layer's (API 30+, else
     * 0). The in-app keyboard is a view of the window, not an IME, and is not counted.
     */
    private float keyboardFraction() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || getHeight() <= 0) return 0f;
        WindowInsets insets = getRootWindowInsets();
        if (insets == null) return 0f;
        int ime = insets.getInsets(WindowInsets.Type.ime()).bottom;
        return Math.max(0f, Math.min(1f, ime / (float) getHeight()));
    }

    /**
     * Tells an idle scene thread there is work. A running one (callback pending) needs nothing: the
     * record is already published. The check is safe against the scene thread going idle at the same
     * time because it clears {@link #mAwake} first and re-reads the ring and the run flag after.
     */
    private void wake() {
        Loop loop = mLoop;
        if (loop == null || !mRun || mAwake) return;
        if (mKickPending.compareAndSet(false, true)) loop.handler.post(loop.kick);
    }

    /** Tells the listener, on the main thread, which source the running program was built from. */
    private void built(@NonNull String source) {
        mMain.post(() -> {
            if (mReverted || mDestroyed) return;
            mListener.onBuilt(source);
        });
    }

    private void revert(@NonNull String reason) {
        mMain.post(() -> {
            if (mReverted || mDestroyed) return;
            mReverted = true;
            mListener.onRevert(reason);
        });
    }

    // ---- The scene thread --------------------------------------------------------------------

    /** Everything that draws. Fields below are touched only on the scene thread unless noted. */
    private final class Loop {
        final HandlerThread thread;
        final Handler handler;
        @Nullable private Choreographer mChoreographer;
        final Runnable kick = () -> {
            mKickPending.set(false);
            start();
        };
        private final Choreographer.FrameCallback mFrame = this::onFrame;
        @NonNull private final SceneTouch mTouch = new SceneTouch();
        @NonNull private final ShaderInputs mIn = new ShaderInputs();
        @NonNull private final SceneWake mWake = new SceneWake();
        private long mSeenWakeAtMs = Long.MIN_VALUE;
        /** Whether the last frame was awake: the frame that comes to rest refreshes the glass. */
        private boolean mWasAwake;
        @NonNull private final ShaderSafety.HeavyFrames mHeavy = new ShaderSafety.HeavyFrames();
        @NonNull private final ShaderSafety.ContextLoss mLoss = new ShaderSafety.ContextLoss();
        @Nullable private SceneGl mGl;
        @Nullable private EGLSurface mWindow;
        @Nullable private android.view.Surface mSurfaceObj;
        @Nullable private SceneLowRes mLowRes;
        /** The video channel while the layer plays one; its frames gate the draws. */
        @Nullable private VideoChannel mVideo;
        /** The surface's size (the view's: the window surface follows the layout). */
        private int mSurfaceW, mSurfaceH;
        private boolean mSurfaceReady;
        /** The surface has no frame of ours yet (new or resized): draw once even when nothing moves. */
        private boolean mSurfaceBlank;
        private boolean mPosted;
        private boolean mChannelsPaused;
        private long mLastDrawNs = Long.MIN_VALUE / 2;
        private long mLastLowNs = Long.MIN_VALUE / 2;
        /** The quality frames are drawn at: the user's, or lower after heavy frames. */
        @Nullable private ShaderSafety.Quality mDrawQuality;
        @Nullable private ShaderSafety.Quality mSeenQuality;
        private int mSeenLookGen = -1;
        private int mSeenGlassBlurGen;
        private int mSeenKnobsGen = -1;
        private int mSeenPanGen = -1;
        private long mSourceMtime = Long.MIN_VALUE;
        /** Uptime of the last battery read; NONE until the first frame reads it. */
        private long mBatteryAtMs = NONE_MS;
        /**
         * Debug route: the file's time stamp is looked at every {@link #WATCH_MS} on this thread's
         * handler, apart from the frame loop, so a change is seen while no program draws or the
         * scene is held. A change rebuilds and draws one frame.
         */
        private final Runnable mWatch = this::watchSource;
        private boolean mWatching;
        private final ShaderSafety.PendingClear mPendingClear = new ShaderSafety.PendingClear();
        private boolean mGaveUp;
        /** The buffer size asked of the surface for a video (0: the view's; -1: nothing asked yet), and scratch for the next. */
        private int mFitW = -1, mFitH = -1;
        private final int[] mFit = new int[2];
        private final int[] mBuffer = new int[2];
        private static final int FIT_SLACK_PX = 4;

        Loop() {
            mIn.timeSec = mStartClockSec;
            thread = new HandlerThread("SceneThread", Process.THREAD_PRIORITY_DISPLAY);
            thread.start();
            handler = new Handler(thread.getLooper());
        }

        @NonNull
        private Choreographer choreographer() {
            Choreographer c = mChoreographer;
            if (c == null) {
                c = Choreographer.getInstance();   // this thread's, as it has its own Looper
                mChoreographer = c;
            }
            return c;
        }

        /** Posts the frame callback if nothing is waiting and there is a reason to run. */
        void start() {
            if (mPosted) return;
            if (!mRun || !mSurfaceReady || mSurfaceW <= 0 || mGaveUp) {
                mAwake = false;
                return;
            }
            mAwake = true;
            mPosted = true;
            choreographer().postFrameCallback(mFrame);
        }

        private void onFrame(long frameTimeNanos) {
            mPosted = false;
            if (!mRun || !mSurfaceReady || mGaveUp) {
                goIdle();
                return;
            }
            VideoChannel video = mVideo;
            if (video != null && video.failed()) {
                Log.w(TAG, "the video cannot play, back to photo");
                giveUp(REVERT_VIDEO);
                goIdle();
                return;
            }
            long nowMs = SystemClock.uptimeMillis();
            boolean touched = false;
            if (!mRing.isEmpty()) {
                mRing.drainInto(mTouch, mIn.timeSec);
                touched = true;
            }
            boolean motion = mMotion;
            long holdUntil = mHoldUntilMs;
            boolean typing = nowMs < holdUntil;
            boolean held = SceneFramePolicy.typingHoldsMotion(typing, video != null);
            boolean powerHold = mPowerHold;
            ShaderSafety.Quality quality = mQuality;
            if (quality != mSeenQuality) {
                // The user's choice wins over an earlier step-down, and a hold for weight ends.
                mSeenQuality = quality;
                mDrawQuality = quality;
                mHeavy.reset();
                mSurfaceBlank = true;
            }
            boolean heavyHold = mHeldReason != null;
            if (mWallPanGen != mSeenPanGen) {
                // A framed video's pan moved: draw the frame again at the new window.
                mSeenPanGen = mWallPanGen;
                if (video != null) {
                    video.setPan(mWallPan);
                    video.setPanDown(mWallPanDown);
                }
                mSurfaceBlank = true;
            }
            if (mLookGen != mSeenLookGen) {
                mSeenLookGen = mLookGen;
                mSurfaceBlank = true;
            }
            if (mKnobsGen != mSeenKnobsGen) {
                mSeenKnobsGen = mKnobsGen;
                mSurfaceBlank = true;
            }
            // The glass pass holds still while the user types, so its new blur waits for that too.
            if (!typing && mGlassBlurGen != mSeenGlassBlurGen) {
                mSeenGlassBlurGen = mGlassBlurGen;
                mSurfaceBlank = true;
            }
            long wakeAt = mWakeAtMs;
            if (wakeAt != mSeenWakeAtMs) {
                mSeenWakeAtMs = wakeAt;
                mWake.wake(wakeAt);
            }
            mWake.setKeepMoving(mKeepMoving);
            // A shader rests between wakes (ADR 0066); a video or GIF plays on.
            boolean awake = video != null || mWake.needsFrames(nowMs);
            // The frame that comes to rest is drawn once more, with the glass, so the glass shows
            // the frozen picture exactly.
            if (mWasAwake && !awake) mSurfaceBlank = true;
            mWasAwake = awake;
            boolean free = motion && !held && !powerHold && !heavyHold;
            boolean moving = free && awake;
            long period = moving ? mPeriodNs : Long.MAX_VALUE;
            if (period == Long.MAX_VALUE) mIn.pause();
            // With no ambient motion (rate 0) a touch still shows: one frame for it, awake or not.
            boolean touchFrame = touched && free && mPeriodNs == Long.MAX_VALUE;
            // A channel paused when the loop went idle plays again before it is asked for a frame:
            // a paused video has none due, and would otherwise wait for a draw that waits for it.
            if (moving) resumeChannels();
            boolean pulled = video != null && video.selfPaced();
            boolean due;
            if (pulled) {
                // A video's own frame times pace it: the layer draws the frame that is due.
                video.setMaxRateHz(SceneFramePolicy.rateHz(mPeriodNs));
                due = period != Long.MAX_VALUE && video.frameDue(frameTimeNanos);
            } else {
                due = SceneFramePolicy.shouldDraw(false, period, mLastDrawNs, frameTimeNanos);
                // A pushed video draws when a frame arrived, not on every tick of the rate cap.
                if (due && video != null && !video.frameWaiting()) due = false;
            }
            boolean eventFrame = mSurfaceBlank || touchFrame;
            if (due || eventFrame) {
                mSurfaceBlank = false;
                mLastDrawNs = frameTimeNanos;
                if (period != Long.MAX_VALUE) {
                    mIn.advance(nowMs, video != null ? 1f : mWake.clockRate(nowMs) * mKnobs.speed);
                    mClockSec = mIn.timeSec;
                } else {
                    mIn.deltaSec = 0f;
                }
                boolean glass = mGlassLowRes && !typing
                    && SceneFramePolicy.glassDue(mPeriodNs == Long.MAX_VALUE || !awake, eventFrame,
                        mGlassPeriodNs, mLastLowNs, frameTimeNanos);
                if (glass) mLastLowNs = frameTimeNanos;
                FRAMES.tick();
                mDrawCount++;
                drawScene(frameTimeNanos, nowMs, glass, period);
            }
            if (period != Long.MAX_VALUE && !mGaveUp) {
                mPosted = true;
                // At rest the thread sleeps until the next frame is due instead of waking on
                // every vsync just to skip it. The sleep is counted from the clock as it is now,
                // after the draw: counted from the frame's own time it ran past the due vsync by
                // however long the draw took, and 30 a second came out as 22.
                long nowNs = System.nanoTime();
                long delayMs = pulled ? video.nextFrameDelayMs(nowNs)
                    : SceneFramePolicy.nextCallbackDelayMs(false, period, mLastDrawNs, nowNs);
                if (delayMs > 0L) choreographer().postFrameCallbackDelayed(mFrame, delayMs);
                else choreographer().postFrameCallback(mFrame);
            } else if (held && motion && !powerHold && !heavyHold
                && (awake || mGlassBlurGen != mSeenGlassBlurGen)) {
                // Typing: sleep until the hold ends, then pick the motion back up.
                mPosted = true;
                choreographer().postFrameCallbackDelayed(mFrame, Math.max(1L, holdUntil - nowMs));
            } else {
                // Going idle. Clear the flag, then look again: a record pushed just before the
                // clear saw the flag set and posted nothing.
                goIdle();
                // A wake or Keep moving set during this frame found the flag still up and posted
                // nothing: they are looked at again like a touch record.
                if (!mRing.isEmpty() || mWakeAtMs != mSeenWakeAtMs || mKeepMoving != mWake.keepMoving()
                    || mKnobsGen != mSeenKnobsGen || (!typing && mGlassBlurGen != mSeenGlassBlurGen)) {
                    start();
                }
            }
        }

        private void goIdle() {
            mAwake = false;
            mIn.pause();
            pauseChannels();
        }

        private void pauseChannels() {
            SceneGl gl = mGl;
            if (gl == null || mChannelsPaused) return;
            mChannelsPaused = true;
            for (SceneChannel ch : gl.channels) if (ch != null) ch.pause();
        }

        private void resumeChannels() {
            SceneGl gl = mGl;
            if (gl == null || !mChannelsPaused) return;
            mChannelsPaused = false;
            for (SceneChannel ch : gl.channels) if (ch != null) ch.resume();
        }

        /** One frame: inputs, the shader into its texture, the glass pass, the blit, the swap. */
        private void drawScene(long frameTimeNanos, long nowMs, boolean glass, long period) {
            SceneGl gl = mGl;
            EGLSurface window = mWindow;
            int w = mSurfaceW, h = mSurfaceH;
            if (gl == null || window == null || !mSurfaceReady || w <= 0 || h <= 0) return;
            Trace.beginSection("Scene.draw");
            long startNs = System.nanoTime();
            try {
                if (!gl.egl.makeCurrent(window)) {
                    if (EGL14.eglGetError() == EGL14.EGL_CONTEXT_LOST) contextLost(nowMs);
                    return;
                }
                resumeChannels();
                ShaderSafety.Quality q = mDrawQuality != null ? mDrawQuality : mQuality;
                int fw = Math.max(1, Math.round(w * q.scale));
                int fh = Math.max(1, Math.round(h * q.scale));
                fillInputs(nowMs, fw / (float) w, fh / (float) h);
                VideoChannel video = mVideo;
                // The view's size: what the picture is framed for and the glass pass is sized by,
                // whatever size the surface's buffers are.
                int vw = mViewW > 0 ? mViewW : w, vh = mViewH > 0 ? mViewH : h;
                boolean drew = video != null ? gl.beginDirect(mIn, vw, vh, frameTimeNanos)
                    : gl.renderScene(mIn, fw, fh, frameTimeNanos);
                if (drew && video != null) video.transform(mIn.texMatrix, vw, vh);
                fitSurface(drew ? video : null, vw, vh, nowMs);
                if (drew && glass) {
                    renderLowRes(gl, nowMs, vw, vh);
                    if (!gl.egl.makeCurrent(window)) return;
                }
                if (drew && video != null) {
                    // A video goes straight onto its surface: no scene texture filled and stretched.
                    // The size of the buffer in hand, which is the video's (fitSurface) from the
                    // frame after it was asked for.
                    if (gl.egl.sizeInto(window, mBuffer)) {
                        int bw = mBuffer[0], bh = mBuffer[1];
                        gl.presentDirect(bw, bh);
                        // A driver that takes its next buffer only with the first draw reported
                        // the last one's size: drawn again at this one's, before it is shown.
                        if (gl.egl.sizeInto(window, mBuffer) && (mBuffer[0] != bw || mBuffer[1] != bh)) {
                            gl.presentDirect(mBuffer[0], mBuffer[1]);
                        }
                    } else {
                        gl.presentDirect(w, h);
                    }
                } else if (drew) {
                    gl.blitScene(w, h, false);
                } else {
                    // No shader (the debug file does not build): black, not a stale frame.
                    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
                    GLES20.glViewport(0, 0, w, h);
                    GLES20.glClearColor(0f, 0f, 0f, 1f);
                    GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
                }
                int swap = gl.egl.swap(window);
                if (swap == EGL14.EGL_CONTEXT_LOST || gl.outOfMemory()) {
                    contextLost(nowMs);
                    return;
                }
                mIn.frame++;
                mTouch.frameDrawn();
                if (drew) afterDrawn(nowMs, System.nanoTime() - startNs, period, q);
            } finally {
                Trace.endSection();
            }
        }

        /** {@code scaleX}/{@code scaleY}: render-target pixels per view pixel, so iMouse shares iResolution's space. */
        private void fillInputs(long nowMs, float scaleX, float scaleY) {
            float viewH = mSurfaceH;
            mTouch.fill(mIn.mouse, viewH, scaleX, scaleY);
            mTouch.fillTouch(mIn.touch, viewH, scaleX, scaleY);
            mIn.pointerCount = mTouch.isDown() ? 1 : 0;
            mIn.pointers[0] = mIn.touch[0];
            mIn.pointers[1] = mIn.touch[1];
            mIn.pointers[2] = 0f;
            mIn.setDate(System.currentTimeMillis());
            if (mBatteryAtMs == NONE_MS || nowMs - mBatteryAtMs >= BATTERY_MS) {
                mBatteryAtMs = nowMs;
                BatteryManager bm = mAppContext.getSystemService(BatteryManager.class);
                int pct = bm == null ? -1 : bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                if (pct >= 0 && pct <= 100) mIn.battery = pct / 100f;
            }
            mIn.pageOffset = mPageOffset;
            mIn.touchAge = mTouch.age(mIn.timeSec);
            mIn.offset[0] = mPageOffset;
            mIn.offset[1] = 0f;
            mIn.viewOffset[0] = mWallPan;
            mIn.viewOffset[1] = mWallPanDown;
            SceneChannel photo = mGl == null ? null : mGl.channels[0];
            mIn.settlePhotoHome(mSpec.photoHome, photo == null ? 0 : photo.width(),
                photo == null ? 0 : photo.height(), mSurfaceW, mSurfaceH);
            mIn.keyboard = mKeyboard;
            mIn.dark = mDark ? 1f : 0f;
            mIn.setColor(0, mAccent);
            mIn.setColor(1, mSurface);
            mIn.setColor(2, mOnSurface);
            mIn.applyKnobs(mKnobs, mParams);
        }

        /** The heavy-frame rule and the pending marker, after a frame the shader drew. */
        private void afterDrawn(long nowMs, long wallNs, long period, @NonNull ShaderSafety.Quality q) {
            if (mPendingClear.onDrawn(nowMs)) {
                String key = mProofKey;
                if (key != null) ShaderStore.proved(mAppContext, key);
            }
            if (mSpec.video != null) return;   // a video's cost is the decoder's, not the shader's
            // debug.tl.shader_guard=off: no step-down or hold (a CPU-rendered emulator is always heavy).
            if (!SceneFramePolicy.shaderGuard(SHADER_GUARD.get(nowMs))) {
                mHeavy.reset();
                return;
            }
            switch (mHeavy.onFrame(wallNs, period, q)) {
                case ShaderSafety.HeavyFrames.STEP_DOWN:
                    mDrawQuality = q.lower();
                    Log.w(TAG, "heavy frames: quality " + q + " -> " + mDrawQuality);
                    break;
                case ShaderSafety.HeavyFrames.HOLD:
                    Log.w(TAG, "heavy frames at quarter: holding the still");
                    mHeldReason = ShaderSafety.REASON_TOO_HEAVY;
                    break;
                default:
                    break;
            }
        }

        /**
         * Surface buffers of the video's own size when it is smaller than the view
         * ({@link VideoSurfaceFit}), the view's size for anything else; the display scales them to
         * the view ({@link SurfaceBuffers}), from this frame on. A size within
         * {@link #FIT_SLACK_PX} of the one held is kept, so a pan cannot flip it.
         */
        private void fitSurface(@Nullable VideoChannel video, int vw, int vh, long nowMs) {
            android.view.Surface surface = mSurfaceObj;
            if (surface == null) return;
            int fitW = 0, fitH = 0;
            if (video != null && !"full".equals(VIDEO_SURFACE.get(nowMs))
                    && VideoSurfaceFit.size(vw, vh, video.visibleWidth(), video.visibleHeight(), mFit)) {
                fitW = mFit[0];
                fitH = mFit[1];
            }
            if (fitW == mFitW && fitH == mFitH) return;
            if (fitW > 0 && mFitW > 0 && Math.abs(fitW - mFitW) <= FIT_SLACK_PX
                    && Math.abs(fitH - mFitH) <= FIT_SLACK_PX) {
                return;
            }
            // Asked once for each size, taken or refused: a surface that refuses keeps the
            // view's size and is not asked again on every frame.
            mFitW = fitW;
            mFitH = fitH;
            boolean set = SurfaceBuffers.setSize(surface, fitW, fitH);
            Log.i(TAG, "surface buffers " + (fitW > 0 ? fitW + "x" + fitH : "the view's size")
                + (set ? "" : " (refused: the view's size)"));
        }

        /** {@code w} x {@code h}: the view's size, which the glass frame covers at 1/divisor. */
        private void renderLowRes(@NonNull SceneGl gl, long nowMs, int w, int h) {
            if (w <= 0 || h <= 0) return;
            SceneLowRes low = mLowRes;
            int div = SceneFramePolicy.parseGlassDiv(GLASS_DIV.get(nowMs));
            // A changed divisor rebuilds the target here, where it is sized, never per frame.
            if (low != null && low.divisor() != div) {
                closeLowRes();
                low = null;
            }
            if (low == null) {
                low = new SceneLowRes(w, h, div, handler, gl.egl);
                mLowRes = low;
            }
            low.render(gl, mDensity);
        }

        void closeLowRes() {
            SceneLowRes low = mLowRes;
            mLowRes = null;
            if (low != null) low.close();
            SceneGl gl = mGl;
            if (gl != null) gl.deleteLowTarget();
        }

        // ---- GL lifecycle ---------------------------------------------------------------------

        /**
         * Makes the context, the window surface and the program; false (and a revert) when it cannot.
         *
         * <p>Order matters for the window's first frame: the first layout's sync waits for this
         * surface's first buffer, so the window surface is made and one cleared buffer swapped
         * ({@link #postFirstBuffer}) right after the EGL context exists, before the pipeline, the
         * shader compile or the video prepare, which take seconds on a CPU-rendered GL. The real
         * first frame still draws as soon as the program exists ({@code mSurfaceBlank}).</p>
         */
        private boolean bringUpGl() {
            boolean fresh = false;
            if (mGl == null) {
                SceneEgl egl;
                try {
                    egl = new SceneEgl();
                } catch (SceneEgl.EglException e) {
                    Log.e(TAG, "no OpenGL ES 3 context: " + e.getMessage());
                    giveUp(REVERT_NO_GLES3);
                    return false;
                }
                mWindow = makeWindow(egl);
                if (mWindow != null) postFirstBuffer(egl, mWindow);
                mGl = new SceneGl(egl);
                fresh = true;
            } else if (mWindow == null) {
                mWindow = makeWindow(mGl.egl);
                if (mWindow != null) postFirstBuffer(mGl.egl, mWindow);
            }
            if (fresh) {
                mSeenLookGen = -1;
                mSeenPanGen = -1;
                if (mSpec.video != null) {
                    loadVideo();
                } else {
                    loadShader();
                    if (mSpec.channel0 != null) mGl.setChannel(0, ImageChannel.photo(mSpec.channel0));
                    if (mSpec.channel1 != null) mGl.setChannel(1, ImageChannel.depth(mSpec.channel1));
                    if (mSpec.channel2 != null) mGl.setChannel(2, ImageChannel.depth(mSpec.channel2));
                }
                mChannelsPaused = false;
            }
            return mWindow != null;
        }

        @Nullable
        private EGLSurface makeWindow(@NonNull SceneEgl egl) {
            android.view.Surface surface = mSurfaceObj;
            if (surface == null || !surface.isValid()) return null;
            EGLSurface window = egl.windowSurface(surface);
            // A window made anew draws into the surface with nothing asked of it yet: the buffers'
            // size is asked again, whatever was held (-1 matches no size, the view's included).
            mFitW = -1;
            mFitH = -1;
            if (window == null) Log.w(TAG, "EGL refused the scene surface");
            return window;
        }

        /**
         * One cleared buffer on the new window surface, so the window's sync never waits on the slow
         * work after it. The colour is the system wallpaper's primary colour: before this the layer
         * showed nothing and the window's hole showed that wallpaper (the still, in home-app mode),
         * and the surface is opaque, so a transparent clear would read as black. Black when the
         * colours are not known.
         */
        private void postFirstBuffer(@NonNull SceneEgl egl, @NonNull EGLSurface window) {
            Trace.beginSection("Scene.firstBuffer");
            try {
                if (!egl.makeCurrent(window)) return;
                int argb = SceneFirstBuffer.colour(wallpaperPrimary());
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
                GLES20.glClearColor(((argb >> 16) & 0xff) / 255f, ((argb >> 8) & 0xff) / 255f,
                    (argb & 0xff) / 255f, 1f);
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
                egl.swap(window);
            } finally {
                Trace.endSection();
            }
        }

        /** The system wallpaper's primary colour (ARGB), or null; a cached system value, read once per surface. */
        @Nullable
        private Integer wallpaperPrimary() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null;
            try {
                android.app.WallpaperManager wm = android.app.WallpaperManager.getInstance(mAppContext);
                android.app.WallpaperColors colors = wm == null ? null
                    : wm.getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM);
                return colors == null ? null : colors.getPrimaryColor().toArgb();
            } catch (RuntimeException e) {
                return null;
            }
        }

        private void startWatching() {
            if (!mSpec.debugFile || mSpec.video != null || mWatching) return;
            mWatching = true;
            handler.postDelayed(mWatch, WATCH_MS);
        }

        private void stopWatching() {
            mWatching = false;
            handler.removeCallbacks(mWatch);
        }

        private void watchSource() {
            if (!mWatching) return;
            if (mGl != null && mSpec.source.lastModified() != mSourceMtime) {
                loadShader();
                mSurfaceBlank = true;
                start();
            }
            handler.postDelayed(mWatch, WATCH_MS);
        }

        /** The passthrough program with the video file as channel 0; a program that will not build goes back to photo. */
        private void loadVideo() {
            SceneGl gl = mGl;
            File file = mSpec.video;
            if (gl == null || file == null) return;
            gl.egl.makeCurrentOffscreen();
            try {
                gl.setShader(GlShader.buildPassthrough());
                VideoChannel channel = new VideoChannel(file);
                channel.setHome(mSpec.videoHome);
                channel.setPan(mWallPan);
                channel.setPanDown(mWallPanDown);
                mVideo = channel;
                gl.setChannel(0, channel);
                Log.i(TAG, "video layer on " + file.getName());
            } catch (IllegalStateException e) {
                Log.e(TAG, "the video program does not build", e);
                gl.setShader(null);
                mVideo = null;
                giveUp(REVERT_VIDEO);
            }
        }

        /** (Re)reads the source file and builds the program; on failure the old one is dropped. */
        private void loadShader() {
            SceneGl gl = mGl;
            if (gl == null) return;
            mSourceMtime = mSpec.source.lastModified();
            String text = ShaderStore.readText(mSpec.source);
            if (text == null) {
                Log.e(TAG, "cannot read the shader file " + mSpec.source);
                // The debug route keeps the last good program; a stored shader cannot go on.
                if (!mSpec.debugFile) {
                    gl.setShader(null);
                    giveUp(REVERT_COMPILE);
                }
                return;
            }
            gl.egl.makeCurrentOffscreen();
            try {
                gl.setShader(GlShader.build(text));
                mParams = ShaderParams.parse(text);
                mHeavy.reset();
                mWantsPan = gl.shader().has(ShaderPrelude.TL_VIEW_OFFSET);
                Log.i(TAG, "shader built (" + gl.shader().built.flavour + ") from " + mSpec.source.getName());
                built(text);
            } catch (GlShader.CompileException e) {
                Log.e(TAG, "shader does not build:\n" + e.getMessage());
                if (mSpec.debugFile) {
                    if (gl.shader() != null) Log.i(TAG, "keeping the last good shader");
                } else {
                    gl.setShader(null);
                    giveUp(REVERT_COMPILE);
                }
            }
        }

        private void contextLost(long nowMs) {
            int action = mLoss.onLoss(nowMs);
            Log.w(TAG, "GL context lost or out of memory; " + (action == ShaderSafety.ContextLoss.REVERT
                ? "second time within " + ShaderSafety.LOSS_WINDOW_MS + " ms, back to photo" : "recreating"));
            dropGl(true);
            if (action == ShaderSafety.ContextLoss.REVERT) {
                giveUp(REVERT_CONTEXT_LOST);
                return;
            }
            if (bringUpGl()) mSurfaceBlank = true;
        }

        private void giveUp(@NonNull String reason) {
            if (mGaveUp) return;
            mGaveUp = true;
            revert(reason);
        }

        /** Lets go of the glass pass, the window surface and (when {@code lost}) the dead context. */
        private void dropGl(boolean lost) {
            closeLowRes();
            SceneGl gl = mGl;
            if (gl == null) return;
            gl.egl.destroySurface(mWindow);
            mWindow = null;
            mGl = null;
            mVideo = null;
            if (lost) gl.abandon();
            else gl.release();
        }

        // ---- Surface lifecycle, run here from the main thread's posts ---------------------------

        void attachSurface(@NonNull android.view.Surface surface) {
            Trace.beginSection("Scene.surface");
            try {
                mSurfaceObj = surface;
                mSurfaceReady = bringUpGl();
                mSurfaceBlank = true;
                startWatching();
            } finally {
                Trace.endSection();
            }
            start();
        }

        /** The view changed size: the glass frame is made again and the scene drawn for it. */
        void viewResized() {
            mSurfaceBlank = true;
            closeLowRes();
            start();
        }

        void resize(int width, int height) {
            Trace.beginSection("Scene.surface");
            try {
                mSurfaceW = width;
                mSurfaceH = height;
                mSurfaceBlank = true;
                closeLowRes();
            } finally {
                Trace.endSection();
            }
            start();
        }

        /** After this runs the surface is not touched again until the next {@link #attachSurface}. */
        void detachSurface() {
            Trace.beginSection("Scene.surface");
            try {
                mSurfaceReady = false;
                stopWatching();
                if (mChoreographer != null) mChoreographer.removeFrameCallback(mFrame);
                mPosted = false;
                goIdle();
                closeLowRes();
                SceneGl gl = mGl;
                if (gl != null) gl.egl.destroySurface(mWindow);
                mWindow = null;
                mSurfaceObj = null;
            } finally {
                Trace.endSection();
            }
        }

        /** Frees the context, its textures and the glass target; the thread is quit by the caller. */
        void teardown() {
            detachSurface();
            dropGl(false);
        }
    }

    /** Runs {@code r} on the scene thread and waits (bounded) for it: the surface must be let go before a callback returns. */
    private void runAndWait(@NonNull Loop loop, @NonNull Runnable r) {
        CountDownLatch done = new CountDownLatch(1);
        boolean posted = loop.handler.post(() -> {
            try {
                r.run();
            } finally {
                done.countDown();
            }
        });
        if (!posted) return;
        try {
            done.await(HANDOFF_WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ---- Surface lifecycle (main thread) -------------------------------------------------------

    @Override
    public void surfaceCreated(@NonNull SurfaceHolder holder) {
        if (!SceneController.isSupported() || mDestroyed) return;
        Loop loop = mLoop;
        if (loop == null) {
            loop = new Loop();
            mLoop = loop;
        }
        mMainSurfaceReady = true;
        final Loop l = loop;
        final android.view.Surface surface = holder.getSurface();
        loop.handler.post(() -> l.attachSurface(surface));
        updateRun();
    }

    @Override
    public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int width, int height) {
        Loop loop = mLoop;
        if (loop == null) return;
        publishRect();
        loop.handler.post(() -> loop.resize(width, height));
        updateRun();
    }

    @Override
    public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
        mMainSurfaceReady = false;
        mRun = false;
        Loop loop = mLoop;
        if (loop != null) runAndWait(loop, loop::detachSurface);
    }

    /** The window's recording rule this view registered with while attached; null while detached. */
    @Nullable private com.termux.app.glass.BackdropRecording mRecording;

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mRecording = com.termux.app.glass.BackdropRecording.of(this);
        if (mRecording != null) mRecording.register(this);
        mDestroyed = false;
        kick();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (mRecording != null) mRecording.unregister(this);
        mRecording = null;
        mRun = false;
        mMain.removeCallbacks(mPoll);
        mPolling = false;
        Loop loop = mLoop;
        if (loop != null) loop.handler.post(loop::closeLowRes);
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        updateRun();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        updateRun();
    }

    @Override
    public void onScreenStateChanged(int screenState) {
        super.onScreenStateChanged(screenState);
        mScreenOn = screenState == SCREEN_STATE_ON;
        if (mScreenOn) mWakeAtMs = SystemClock.uptimeMillis();
        updateRun();
    }

    /** Called when the controller removes the layer: stops frames, frees the context and the offscreen targets. */
    public void destroy() {
        mDestroyed = true;
        mRun = false;
        mMainSurfaceReady = false;
        mMain.removeCallbacks(mPoll);
        mPolling = false;
        Loop loop = mLoop;
        mLoop = null;
        if (loop != null) {
            runAndWait(loop, loop::teardown);
            loop.thread.quitSafely();
        }
    }
}
