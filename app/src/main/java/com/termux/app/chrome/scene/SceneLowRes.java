package com.termux.app.chrome.scene;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.hardware.HardwareBuffer;
import android.hardware.SyncFence;
import android.media.Image;
import android.media.ImageReader;
import android.opengl.EGLSurface;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;
import android.os.Trace;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.termux.app.chrome.LivePicture;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.terminal.FrameProbe;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;

/**
 * The scene at 1/{@code divisor} of the screen per axis, blurred, and published as
 * {@link LiveSceneFrame} for the glass surfaces to sample. The target is an {@link ImageReader}
 * whose surface is an EGL window surface of the scene's own GL context: {@link SceneGl} blurs the
 * frame's texture horizontally into a low-res texture, then vertically onto this surface, and the
 * swap queues the image. Scene thread only (its handler is the scene thread's).
 *
 * <p>Blur: separable Gaussian on the GPU at 1/divisor size, keyed to the radius glass currently
 * asks the blur cache for ({@link LiveSceneFrame#blurRadiusDp()}): sigma is half the radius in
 * pixels of this pass, the same number the {@code RenderEffect} blur of the AGSL scenes used. The
 * 8x bilinear upscale in the glass draw softens it further.</p>
 *
 * <p>Image lifetime: each new image is acquired ({@code acquireLatestImage}, older queued ones are
 * dropped), its GPU work waited for ({@link #FENCE_WAIT_MS}; glass draws the buffer with no fence of
 * its own), its {@link HardwareBuffer} wrapped by {@link Bitmap#wrapHardwareBuffer} (no pixel
 * copy; the bitmap holds its own reference to the buffer), and the {@link Image} is <i>kept open</i>
 * so the queue cannot hand that buffer back to the producer while glass may still sample it. A
 * {@link SceneImageLedger} closes the oldest only after {@link #MIN_NEWER} newer frames and
 * {@link #MIN_AGE_MS} since they replaced it (draws recorded for the old frame have long been
 * on the GPU by then), and a pass is skipped, not queued, while {@link #HELD} images are held. The
 * bitmaps are never recycled: dropping the reference is enough, and a glass surface that still
 * names one only ever reads {@link LiveSceneFrame#current()}.</p>
 */
@RequiresApi(Build.VERSION_CODES.Q)
final class SceneLowRes {

    /** The Look's default glass blur ({@code DEFAULT_SURFACE_GLOBAL_BLUR}), used while no glass has asked. */
    static final int FALLBACK_BLUR_DP = TERMUX_APP.DEFAULT_SURFACE_GLOBAL_BLUR;
    /** Images held open at most: the frame on screen and those not yet safe to give back. */
    static final int HELD = 4;
    /** One more than {@link #HELD}, so the producer always has a buffer to draw into. */
    private static final int MAX_IMAGES = HELD + 1;
    static final int MIN_NEWER = 2;
    static final long MIN_AGE_MS = 100L;

    /** Pooled software bitmaps the soft path rotates through. */
    static final int POOL = 3;
    private static final String TAG = "SceneLowRes";

    private static final FrameProbe.Source GLASS = FrameProbe.source("sceneGlass");

    @NonNull private final SceneEgl mEgl;
    @NonNull private final ImageReader mReader;
    @Nullable private final EGLSurface mSurface;
    @NonNull private final SceneImageLedger<Image> mLedger =
        new SceneImageLedger<>(HELD, MIN_NEWER, MIN_AGE_MS, Image::close);
    private final int mWidth, mHeight;
    /** Screen pixels per low-res pixel, per axis: 2, 4 or 8 ({@code debug.tl.scene_glass_div}). */
    private final int mDivisor;
    /** Soft path: the reader's images are CPU readable, so no GPU readback is needed. */
    private boolean mCpuReadable;
    /**
     * The reader's buffers can be sampled by the GPU, so a frame can be wrapped as a hardware
     * bitmap. A CPU-readable reader's cannot: it serves the soft path only, whatever the property
     * says later.
     */
    private final boolean mGpuSampled;
    @NonNull private final SceneSoftPool mPool = new SceneSoftPool(POOL);
    @NonNull private final Bitmap[] mPoolBitmaps = new Bitmap[POOL];
    @NonNull private final BitmapShader[] mPoolShaders = new BitmapShader[POOL];
    @Nullable private ByteBuffer mStaging;
    private long mFrames;
    private boolean mClosed;
    /** Waits in a row that ran out ({@link #FENCE_TIMEOUTS_IN_A_ROW}); scene thread. */
    private int mFenceTimeouts;

    SceneLowRes(int screenWidth, int screenHeight, int divisor, @NonNull Handler sceneHandler,
                @NonNull SceneEgl egl) {
        mEgl = egl;
        mDivisor = divisor;
        mWidth = Math.max(1, screenWidth / divisor);
        mHeight = Math.max(1, screenHeight / divisor);
        ImageReader reader = null;
        if (cpuReader(COPY.get(SystemClock.uptimeMillis()))) {
            try {
                // The listener fires once the producer's fence has signalled, so a delivered
                // image is rendered and can be read on the CPU without waiting for the GPU.
                reader = ImageReader.newInstance(mWidth, mHeight, PixelFormat.RGBA_8888,
                    MAX_IMAGES, HardwareBuffer.USAGE_GPU_COLOR_OUTPUT
                        | HardwareBuffer.USAGE_CPU_READ_OFTEN);
                mCpuReadable = true;
            } catch (RuntimeException e) {
                Log.w(TAG, "CPU-readable scene reader refused, glass falls back to Bitmap.copy", e);
            }
        }
        mGpuSampled = reader == null;
        if (reader == null) {
            reader = ImageReader.newInstance(mWidth, mHeight, PixelFormat.RGBA_8888, MAX_IMAGES,
                HardwareBuffer.USAGE_GPU_COLOR_OUTPUT | HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE);
        }
        mReader = reader;
        mReader.setOnImageAvailableListener(this::onImage, sceneHandler);
        mSurface = egl.windowSurface(mReader.getSurface());
        if (mSurface == null) Log.w(TAG, "EGL refused the glass reader's surface; glass keeps the still");
    }

    /**
     * Renders one glass frame from the scene texture {@code gl} has just drawn. The context may end
     * current on this pass's surface; the caller makes its own current again.
     */
    void render(@NonNull SceneGl gl, float density) {
        if (mClosed || mSurface == null) return;
        mLedger.reap(SystemClock.uptimeMillis());
        if (!mLedger.canProduce()) return;
        Trace.beginSection("Scene.glass.render");
        try {
            float sigma = sigmaPx(LiveSceneFrame.blurRadiusDp(), density, mDivisor);
            mSigmaScreenPx = sigma * mDivisor;
            gl.blurSceneHorizontally(mWidth, mHeight, sigma);
            if (!mEgl.makeCurrent(mSurface)) return;
            gl.blurLowVertically(mWidth, mHeight, sigma);
            mEgl.swap(mSurface);
            mFrames++;
        } finally {
            Trace.endSection();
        }
    }

    /**
     * The blur's sigma in pixels of this pass for a glass radius of {@code dp} (0: the Look's
     * default): as much as the stored frame blurs at that radius ({@link LivePicture#storedSigmaPx}),
     * so a Look reads the same over a moving wallpaper as over a photo.
     */
    static float sigmaPx(int dp, float density, int divisor) {
        // Glass has not asked for a radius yet: blur at the Look's default, never hand it raw texels.
        if (dp <= 0) dp = FALLBACK_BLUR_DP;
        return LivePicture.storedSigmaPx(dp * density) / divisor;
    }

    /** The sigma, in screen pixels, of the frames rendered last ({@link LiveSceneFrame.Frame#sigmaPx}). */
    private volatile float mSigmaScreenPx;

    /**
     * {@code debug.tl.scene_glass_copy}: {@code hw} (default) hands glass the hardware buffer
     * itself, once its GPU work is done; {@code soft} reads each rendered frame on the CPU into one
     * of {@link #POOL} reused software bitmaps (about 5 ms of the scene thread per frame on pong);
     * {@code copy} wraps the hardware buffer and {@code Bitmap.copy}s it (a blocking GPU readback, a
     * new bitmap per frame). The reader's usage is chosen from the value when the pass is created.
     * When the scene drew on HWUI's RenderThread, a hardware bitmap on the window's glass kept the
     * UI thread waiting for the whole render on every frame, so {@code soft} was the default; with
     * the scene in its own GL context that wait is gone (latency study, "Glass sampling the buffer
     * again").
     */
    static final String DEFAULT_COPY = "hw";
    private static final com.termux.terminal.DebugChoice COPY = new com.termux.terminal.DebugChoice(
        "debug.tl.scene_glass_copy", DEFAULT_COPY, com.termux.terminal.DebugSwitch.SYSTEM_PROPERTIES);

    /** How long a landed frame's GPU work may take before the frame is dropped instead. */
    static final long FENCE_WAIT_MS = 50L;
    /**
     * Frames in a row whose wait may run out before frames stop waiting: a GPU that misses it on
     * every frame would otherwise drop them all, and glass would stand still over a moving scene.
     */
    static final int FENCE_TIMEOUTS_IN_A_ROW = 3;

    /** What waiting on a landed frame's GPU work found ({@link #awaitRendered}). */
    enum FenceWait { SIGNALLED, NO_FENCE, UNREADABLE, TIMED_OUT }

    /**
     * Whether a wrapped frame goes to glass after its wait, {@code timeoutsInRow} counting this
     * one: not while the GPU may still be writing it, unless the wait has run out that many times
     * in a row; with nothing to wait on, or a fence that cannot be read, it goes as it did before
     * the wait existed, so glass never freezes on a device without fences.
     */
    static boolean publishesAfter(@NonNull FenceWait wait, int timeoutsInRow) {
        return wait != FenceWait.TIMED_OUT || timeoutsInRow >= FENCE_TIMEOUTS_IN_A_ROW;
    }

    /** Whether frames still wait for their GPU work, after {@code timeoutsInRow} waits ran out. */
    static boolean waits(int timeoutsInRow) {
        return timeoutsInRow < FENCE_TIMEOUTS_IN_A_ROW;
    }

    /** Whether the pass's reader is made CPU readable for {@code copy}: only the soft path reads it. */
    static boolean cpuReader(@Nullable String copy) {
        return "soft".equals(copy);
    }

    /** How a landed frame reaches glass. */
    enum Path { POOLED, WRAPPED, NONE }

    /**
     * The path for a frame: the pooled software bitmaps while the reader's buffers are CPU readable
     * and the property asks for {@code soft}, or whatever it asks while they cannot be wrapped;
     * else the buffer wrapped as a hardware bitmap ({@code copy} or {@code hw}), which needs a
     * GPU-sampleable reader; {@link Path#NONE} when the buffer can be neither read nor wrapped.
     * The reader's usage is fixed when the pass is made, so a property changed later must not pick
     * a path its buffers cannot take: a wrap of a CPU-only buffer throws on the scene thread.
     */
    static Path path(boolean cpuReadable, boolean gpuSampled, String copy) {
        if (cpuReadable && (!gpuSampled || "soft".equals(copy))) return Path.POOLED;
        return gpuSampled ? Path.WRAPPED : Path.NONE;
    }

    /** Scene thread: a frame landed. Wrap its buffer, keep the image open, publish. */
    private void onImage(@NonNull ImageReader reader) {
        Image image = reader.acquireLatestImage();
        if (image == null) return;
        if (mClosed || !mLedger.canProduce()) {
            image.close();
            return;
        }
        Trace.beginSection("Scene.glass.publish");
        try {
            switch (path(mCpuReadable, mGpuSampled, COPY.get(SystemClock.uptimeMillis()))) {
                case POOLED:
                    if (publishPooled(image)) return;
                    // Unreadable plane: this device cannot do it; a sampleable reader wraps from now
                    // on, a CPU-only one has no path left (Path.NONE).
                    mCpuReadable = false;
                    return;
                case NONE:
                    // Neither readable on the CPU nor sampleable by the GPU: no frame for glass,
                    // which goes back to the still.
                    image.close();
                    LiveSceneFrame.retire();
                    return;
                default:
                    break;
            }
            if (waits(mFenceTimeouts)) {
                FenceWait wait = awaitRendered(image);
                mFenceTimeouts = wait == FenceWait.TIMED_OUT ? mFenceTimeouts + 1 : 0;
                if (!waits(mFenceTimeouts)) {
                    Log.w(TAG, "The GPU missed the glass frame's wait " + mFenceTimeouts
                        + " times in a row; frames go unwaited from now");
                }
                if (!publishesAfter(wait, mFenceTimeouts)) {
                    image.close();
                    return;
                }
            }
            HardwareBuffer buffer = image.getHardwareBuffer();
            Bitmap bitmap = buffer == null ? null : Bitmap.wrapHardwareBuffer(buffer, null);
            // The bitmap holds its own reference to the buffer; this handle is done with.
            if (buffer != null) buffer.close();
            if (bitmap == null) {
                image.close();
                return;
            }
            if (!"hw".equals(COPY.get(SystemClock.uptimeMillis()))) {
                // A software copy: the image goes back to the reader at once, nothing to track.
                Bitmap soft = bitmap.copy(Bitmap.Config.ARGB_8888, false);
                image.close();
                if (soft == null) return;
                BitmapShader softShader = new BitmapShader(soft, Shader.TileMode.CLAMP,
                    Shader.TileMode.CLAMP);
                softShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                LiveSceneFrame.publish(soft, softShader, mSigmaScreenPx);
                GLASS.tick();
                return;
            }
            BitmapShader shader = new BitmapShader(bitmap, Shader.TileMode.CLAMP,
                Shader.TileMode.CLAMP);
            shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            mLedger.publish(image, SystemClock.uptimeMillis());
            LiveSceneFrame.publish(bitmap, shader, mSigmaScreenPx);
            GLASS.tick();
        } finally {
            Trace.endSection();
        }
    }

    /**
     * Scene thread: waits, at most {@link #FENCE_WAIT_MS}, for the GPU to finish writing
     * {@code image}. The reader hands an image over as soon as it is queued, with its acquire fence
     * still pending, and glass samples a wrapped buffer without one.
     */
    @NonNull
    private static FenceWait awaitRendered(@NonNull Image image) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return FenceWait.NO_FENCE;
        Trace.beginSection("Scene.glass.fence");
        try (SyncFence fence = image.getFence()) {
            if (!fence.isValid()) return FenceWait.NO_FENCE;
            return fence.await(Duration.ofMillis(FENCE_WAIT_MS))
                ? FenceWait.SIGNALLED : FenceWait.TIMED_OUT;
        } catch (IOException e) {
            return FenceWait.UNREADABLE;
        } finally {
            Trace.endSection();
        }
    }

    /**
     * Soft path: the rendered image's pixels into the next pooled bitmap, the image closed at once.
     * False only when the plane cannot be read (the frame is dropped, the caller switches to the
     * copy path for the next ones); a frame with no safe slot is dropped and returns true. The
     * image is closed on every path.
     */
    private boolean publishPooled(@NonNull Image image) {
        int slot = mPool.acquire();
        if (slot < 0) {
            image.close();
            return true;
        }
        try {
            Trace.beginSection("Scene.glass.copy");
            try {
                Image.Plane plane = image.getPlanes()[0];
                ByteBuffer src = plane.getBuffer();
                int rowStride = plane.getRowStride();
                int pixelStride = plane.getPixelStride();
                Bitmap bitmap = mPoolBitmaps[slot];
                if (bitmap == null) {
                    // Once per slot: the bitmap and the shader over it live as long as the pass.
                    bitmap = Bitmap.createBitmap(mWidth, mHeight, Bitmap.Config.ARGB_8888);
                    BitmapShader shader = new BitmapShader(bitmap, Shader.TileMode.CLAMP,
                        Shader.TileMode.CLAMP);
                    shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                    mPoolBitmaps[slot] = bitmap;
                    mPoolShaders[slot] = shader;
                }
                if (pixelStride == 4 && rowStride == mWidth * 4) {
                    src.rewind();
                    bitmap.copyPixelsFromBuffer(src);
                } else {
                    if (mStaging == null) {
                        mStaging = ByteBuffer.allocateDirect(mWidth * mHeight * 4)
                            .order(ByteOrder.nativeOrder());
                    }
                    SceneSoftPool.copyPacked(src, rowStride, pixelStride, mWidth, mHeight, mStaging);
                    bitmap.copyPixelsFromBuffer(mStaging);
                }
            } finally {
                Trace.endSection();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "reading the scene image on the CPU failed; the pooled copy is off", e);
            image.close();
            return false;
        }
        image.close();
        mPool.published(slot);
        LiveSceneFrame.publish(mPoolBitmaps[slot], mPoolShaders[slot], mSigmaScreenPx);
        GLASS.tick();
        return true;
    }

    int divisor() {
        return mDivisor;
    }

    long framesRendered() {
        return mFrames;
    }

    /** Lets go of the EGL surface, the held images and the reader; the context stays. */
    void close() {
        if (mClosed) return;
        mClosed = true;
        LiveSceneFrame.retire();
        // The producer goes first, so the reader is never closed under a connected EGL surface.
        mEgl.destroySurface(mSurface);
        mLedger.closeAll();
        mReader.close();
    }
}
