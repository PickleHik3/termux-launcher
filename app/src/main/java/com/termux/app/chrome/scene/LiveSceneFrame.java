package com.termux.app.chrome.scene;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.Trace;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The one live frame every glass surface samples in place of the blur cache's still frame while the
 * wallpaper scene is on ({@code debug.tl.scene} = contour, {@code debug.tl.scene_glass} = lowres):
 * the scene's low-resolution, blurred second pass as a hardware bitmap and the one
 * {@link BitmapShader} over it. Glass keeps its own anchoring, refraction, tint, veil and corners;
 * only the image it samples changes, and {@link #current()} returning null puts the still frame
 * back exactly as it was.
 *
 * <p>Threads: the scene thread {@link #publish}es and {@link #retire}s (one volatile write each);
 * the main thread reads {@link #current()} on every glass draw (one volatile read, no
 * allocation), keeps the rect and the list of surfaces that drew the current frame, and is the only
 * thread that invalidates them. A publish posts one coalesced runnable to the main thread, which
 * invalidates the surfaces that drew since the last one: so the launcher window repaints for the
 * scene at the glass rate, only where glass is visible, and never at the scene's own rate.</p>
 *
 * <p>The frame covers the scene layer's screen rect ({@link #rect()}), so the glass's usual aim
 * (frame rect against the surface's own origin) places it as it places the still frame. There is
 * no parallax: the scene does not pan.</p>
 */
public final class LiveSceneFrame {

    /** One published frame: the bitmap, the shader over it, and which publish it was. */
    public static final class Frame {
        @NonNull public final Bitmap bitmap;
        @NonNull public final BitmapShader shader;
        public final int generation;
        /** The blur the frame already carries: its Gaussian sigma in screen pixels, 0 for none. */
        public final float sigmaPx;

        Frame(@NonNull Bitmap bitmap, @NonNull BitmapShader shader, int generation) {
            this(bitmap, shader, generation, 0f);
        }

        Frame(@NonNull Bitmap bitmap, @NonNull BitmapShader shader, int generation, float sigmaPx) {
            this.bitmap = bitmap;
            this.shader = shader;
            this.generation = generation;
            this.sigmaPx = sigmaPx;
        }
    }

    /** A glass surface that draws the frame and can be asked to draw it again. */
    public interface Surface {
        void invalidateLive();
    }

    @Nullable private static volatile Frame sFrame;
    /** Process-wide, so a frame from a recreated pass never reads as one a surface already took. */
    @NonNull private static final java.util.concurrent.atomic.AtomicInteger sGeneration =
        new java.util.concurrent.atomic.AtomicInteger();
    private static volatile int sBlurDp;

    // Main thread only from here.
    private static int sLeft, sTop, sRight, sBottom;
    @Nullable private static Rect sRect;
    @NonNull private static final SceneGlassList sDrawn = new SceneGlassList();
    private static boolean sSettlePosted;
    /** New glass wants more blur than the frame has: the next frame tells whether the rest still shows. */
    private static boolean sAskAll;
    @NonNull private static final Runnable SETTLE_BLUR = LiveSceneFrame::settleBlur;
    @Nullable private static Runnable sBlurListener;
    @Nullable private static Handler sMain;
    @NonNull private static final AtomicBoolean sInvalPending = new AtomicBoolean();
    @NonNull private static final Runnable INVALIDATE = LiveSceneFrame::invalidateDrawn;
    /** The window the glass lives in, swept once when the live frame comes or goes. */
    @Nullable private static java.lang.ref.WeakReference<android.view.View> sRoot;
    /**
     * The next invalidation redraws the whole tree once: glass that has not drawn since the frame
     * changed source is in no list yet, and lists itself only from a draw.
     */
    private static volatile boolean sSweep;

    private LiveSceneFrame() {}

    /** The frame glass samples now, or null: glass draws its still frame. Main thread, per draw. */
    @Nullable
    public static Frame current() {
        return sFrame;
    }

    /** The screen rect the frame covers: the scene layer's. Main thread; one shared instance, read only. */
    @NonNull
    public static Rect rect() {
        Rect r = sRect;
        if (r == null) {
            r = new Rect();
            sRect = r;
        }
        r.set(sLeft, sTop, sRight, sBottom);
        return r;
    }

    /** Main thread: where the scene layer is on screen. */
    public static void setRect(int left, int top, int right, int bottom) {
        sLeft = left;
        sTop = top;
        sRight = right;
        sBottom = bottom;
    }

    /**
     * The blur, in dp, the live frame is drawn at: one for every surface, the smallest worn by the
     * glass that has drawn it ({@link #noteDrawn}). A Live glass adds what its own blur still lacks
     * ({@link Frame#sigmaPx}); none takes off what a larger one put in. Only a draw counts: a
     * picture asked of the blur cache and drawn by nobody has no say. 0 before any glass has drawn.
     */
    public static int blurRadiusDp() {
        return sBlurDp;
    }

    /** Main thread: the blur of the first frame of all, before any glass has drawn one. */
    public static void startBlur(int blurDp) {
        if (sBlurDp == 0) sBlurDp = Math.max(0, blurDp);
    }

    /**
     * Main thread: {@code listener} runs when a scene at rest is to draw its frame once more:
     * {@link #blurRadiusDp} has moved, or new glass wants a larger one, which the glass that drew
     * the frame holds down without still being there. One listener at a time; {@link #clear} takes
     * it down.
     */
    static void setBlurListener(@NonNull Runnable listener) {
        sBlurListener = listener;
    }

    /** Main thread, once every surface of a window frame has drawn: the frame follows their blur. */
    private static void settleBlur() {
        sSettlePosted = false;
        int smallest = sDrawn.smallestBlurDp();
        boolean moves = smallest != 0 && smallest != sBlurDp;
        if (moves) sBlurDp = smallest;
        boolean askAll = sAskAll;
        sAskAll = false;
        Runnable listener = sBlurListener;
        if ((moves || askAll) && listener != null) listener.run();
    }

    /** Any thread: a new frame is ready; the visible glass is invalidated once, on the main thread. */
    public static void publish(@NonNull Bitmap bitmap, @NonNull BitmapShader shader) {
        publish(bitmap, shader, 0f);
    }

    /** {@link #publish} for a frame blurred at {@code sigmaPx} ({@link Frame#sigmaPx}). */
    public static void publish(@NonNull Bitmap bitmap, @NonNull BitmapShader shader, float sigmaPx) {
        if (sFrame == null) sSweep = true;
        sFrame = new Frame(bitmap, shader, sGeneration.incrementAndGet(), sigmaPx);
        postInvalidate();
    }

    /** Any thread: no live frame any more (scene off, surface gone); glass goes back to the still one. */
    public static void retire() {
        if (sFrame == null) return;
        sFrame = null;
        sSweep = true;
        postInvalidate();
    }

    /** Main thread: the copy {@link #readable} handed out last, kept until the next publish. */
    private static final ReadableCopy<Frame, Bitmap> sReadable = new ReadableCopy<>();

    /**
     * Main thread: what a software canvas (the departure card's capture) can draw of {@code frame}:
     * the bitmap itself when it is software, else a software copy made once per frame, only when
     * asked; null when it cannot be made. Glass on the window never needs it.
     */
    @Nullable
    public static Bitmap readable(@Nullable Frame frame) {
        if (frame == null || frame.bitmap.isRecycled()) return null;
        return sReadable.get(frame, frame.bitmap,
            frame.bitmap.getConfig() == Bitmap.Config.HARDWARE, LiveSceneFrame::softCopy);
    }

    @Nullable
    private static Bitmap softCopy(@NonNull Bitmap bitmap) {
        try {
            return bitmap.copy(Bitmap.Config.ARGB_8888, false);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Main thread: the scene is gone; glass is back on the still frame and told so now. */
    public static void clear() {
        sBlurListener = null;
        main().removeCallbacks(SETTLE_BLUR);
        sSettlePosted = false;
        sReadable.drop();
        sFrame = null;
        sSweep = true;
        invalidateDrawn();
    }

    /** Main thread: told when a frame first comes out or the last one goes ({@link #setPresenceListener}). */
    @Nullable private static Runnable sPresence;
    /** Main thread: whether a frame was out at the last presence check. */
    private static boolean sPresent;

    /**
     * Main thread: {@code listener} runs once when a frame first comes out and once when it goes,
     * never per frame, so a sheet standing on it can be dressed again. One listener at a time.
     */
    public static void setPresenceListener(@Nullable Runnable listener) {
        sPresence = listener;
    }

    /** Main thread: takes {@code listener} down if it is the one set. */
    public static void clearPresenceListener(@NonNull Runnable listener) {
        if (sPresence == listener) sPresence = null;
    }

    private static void notePresence() {
        boolean present = sFrame != null;
        if (present == sPresent) return;
        sPresent = present;
        Runnable listener = sPresence;
        if (listener != null) listener.run();
    }

    /**
     * Main thread, from a glass draw that used the live frame: this surface is visible, wears a
     * blur of {@code blurDp} (0: it asks for none here) and is to be invalidated at the next
     * publish. A surface is listed once; the list is emptied by each publish and refilled by the
     * draws it causes.
     */
    public static void noteDrawn(@NonNull Surface surface, int blurDp) {
        boolean joined = sDrawn.drew(surface, blurDp);
        int smallest = sDrawn.smallestBlurDp();
        if (joined && blurDp > smallest) sAskAll = true;
        if (sSettlePosted || !sAskAll && (smallest == 0 || smallest == sBlurDp)) return;
        // Settled after this window frame: a surface with a smaller blur may still be to draw.
        sSettlePosted = true;
        main().post(SETTLE_BLUR);
    }

    /** Main thread: the root of the window whose glass reads the live frame. */
    public static void setRoot(@NonNull android.view.View root) {
        java.lang.ref.WeakReference<android.view.View> ref = sRoot;
        if (ref == null || ref.get() != root) sRoot = new java.lang.ref.WeakReference<>(root);
    }

    private static void sweep(@NonNull android.view.View view) {
        view.invalidate();
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) sweep(group.getChildAt(i));
        }
    }

    private static void postInvalidate() {
        if (!sInvalPending.compareAndSet(false, true)) return;
        main().post(INVALIDATE);
    }

    @NonNull
    private static Handler main() {
        Handler main = sMain;
        if (main == null) {
            main = new Handler(Looper.getMainLooper());
            sMain = main;
        }
        return main;
    }

    /** Main thread: whether the glass surfaces are being invalidated for a new frame right now. */
    private static boolean sPublishing;

    /**
     * Main thread. True while {@link #invalidateDrawn} invalidates the glass for a new scene
     * frame: those invalidations reach the views above the glass without any page content having
     * changed, so a listener of descendant invalidation can tell them from a real change.
     */
    public static boolean publishing() {
        return sPublishing;
    }

    private static void invalidateDrawn() {
        sInvalPending.set(false);
        // A software canvas's copy is of the frame just replaced (or retired): let it go, whichever
        // capture asked for it (a window switch, a page picture, a pane snapshot).
        sReadable.drop();
        Trace.beginSection("Scene.glass.publish");
        try {
            // An invalidation only schedules the draw, so the list is safe to walk and empty after:
            // the surfaces list themselves again from the draws it causes.
            if (sSweep) {
                sSweep = false;
                android.view.View root = sRoot == null ? null : sRoot.get();
                if (root != null) sweep(root);
            }
            sAskAll = false; // this very frame asks them all
            settleBlur();
            sPublishing = true;
            sDrawn.redraw();
        } finally {
            sPublishing = false;
            Trace.endSection();
        }
        notePresence();
    }
}
