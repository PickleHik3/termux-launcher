package com.termux.app.wayland;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.graphics.PixelFormat;
import android.graphics.SurfaceTexture;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Trace;
import android.util.Log;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.TermuxConstants;

import java.util.HashSet;
import java.util.Set;

/**
 * "Promote at rest", behind a debug switch (docs/research/linux-window-surface-layer-2026-12-01.md,
 * option B): the one Linux window that {@link LinuxLayerPolicy} allows is shown on its own
 * {@link SurfaceView} layer while it rests, and goes back to its {@link TextureView} the moment
 * anything moves or composes it. At most one window is promoted. Main thread only.
 *
 * <p>The TextureView is the stand-in both ways; no extra picture is kept:
 * <ul>
 * <li><b>Promote.</b> A SurfaceView is added just below the TextureView, with its layout; the
 * TextureView, drawn after it, covers its hole and keeps showing its last frame. The host is
 * re-pointed at the layer with a token and tells it back once its first frame reached the layer
 * ({@code onSurfacePresented}); only then is the TextureView made INVISIBLE, which also stops its
 * frame listener. No frame within {@link LinuxLayerPolicy#PROMOTE_BACKSTOP_MS}: the host goes back
 * to the TextureView, the layer is removed and this window is never promoted again.</li>
 * <li><b>Demote.</b> Decided synchronously, before a frame draws (the frame pipeline's armed step while promoted,
 * or a direct call): the host is re-pointed at the TextureView's own Surface. The layer stays up,
 * holding the last frame and following the view's position and scale, until the TextureView's
 * queue has a fresh frame: an INVISIBLE TextureView listens to nothing, so this listens on its
 * {@link SurfaceTexture} meanwhile. Then, in one turn, the TextureView turns VISIBLE (it latches
 * that frame on the next draw) and the layer goes. Backstop {@link LinuxLayerPolicy#DEMOTE_BACKSTOP_MS}:
 * swap regardless.</li>
 * <li><b>Hard demote.</b> The view leaves its window, the window goes, a trim, or the layer's
 * surface dies: no waiting; the TextureView is shown at once and the layer removed (the content
 * is either hidden or recreated in those cases).</li>
 * </ul>
 * Memory: while promoted, the layer's queue (up to three buffers of the window's size; about
 * 10 MB each full-screen on a 1080 x 2400 phone) beside the TextureView's last image, which it
 * holds today anyway. All of it goes with the layer on demotion, trim or the window's end.
 */
final class LinuxLayerSwap implements SurfaceHolder.Callback,
        View.OnAttachStateChangeListener, SurfaceTexture.OnFrameAvailableListener {

    private static final String LOG_TAG = "TLWayland";

    /** In {@code <package>_preferences.xml}; not a setting, so not in the settings registry. */
    static final String PREF_KEY = "debug_linux_window_surface_view";

    /** What the swap asks of the controller. */
    interface Host {
        /** Fills the policy's facts for window {@code id}; false when it is gone. */
        boolean facts(long id, @NonNull LinuxLayerPolicy.Inputs out);
        /** The window's TextureView; null when it has none. */
        @Nullable TextureView textureOf(long id);
        /** The TextureView's Surface the controller holds; null while its texture is gone. */
        @Nullable Surface textureSurface(long id);
        /** Points the host's frames for {@code id} at {@code surface} (null: none); {@code token} 0 for none. */
        void retarget(long id, @Nullable Surface surface, int token);
        /** Gives the layer the window's touch and pointer handling: an INVISIBLE TextureView takes none. */
        void dressLayer(long id, @NonNull View layer);
        /** The page paints its corner arcs over the layer ({@code on}) or clips to its shape again; never from a draw. */
        void cornerMask(long id, boolean on);
        /** Runs {@link #beforeDraw} before every drawn frame while {@code on} (the frame pipeline's armed step). */
        void armBeforeDraw(boolean on);
        /** The Linux window that has the keys; 0 for none. */
        long focusedId();
    }

    private static final int IDLE = 0;
    private static final int PROMOTING = 1;
    private static final int PROMOTED = 2;
    private static final int DEMOTING = 3;

    @NonNull private final Context context;
    @NonNull private final Host host;
    private final boolean switchOn;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LinuxLayerPolicy.Inputs inputs = new LinuxLayerPolicy.Inputs();
    /** The facts of the window that posted last, beside the focused one's ({@link #check}). */
    private final LinuxLayerPolicy.Inputs recentInputs = new LinuxLayerPolicy.Inputs();
    /** Windows whose promotion failed: they stay on the TextureView while they live. */
    private final Set<Long> failed = new HashSet<>();

    private int state = IDLE;
    /** The window being promoted, promoted or demoted; 0 while idle. */
    private long id;
    @Nullable private SurfaceView layer;
    @Nullable private TextureView texture;
    /** The token the host was handed with the layer's Surface; 0 before. */
    private int token;
    private int tokens;
    /** The TextureView's queue is listened to (demoting). */
    @Nullable private SurfaceTexture listened;
    /**
     * A layer whose TextureView shows again: removed once the frame that draws the TextureView
     * over its hole is committed, so the hole never shows without the layer under it.
     */
    @Nullable private SurfaceView retiring;
    /** The window whose page keeps its corner mask until its retiring layer is gone. */
    private long retiringId;

    /** The dwell: which window has rested since when, with how many frames. */
    private long restId;
    private long restSinceMs;
    private int restFrames;
    /** Where the resting window stood when its rest began: any move restarts it, or demotes it once promoted. */
    private final int[] restPose = new int[4];
    /** The window whose TextureView latched a frame last. */
    private long recentId;
    private boolean checkPosted;

    /** The last answer logged, per the one window it was for: logged again only when it changes. */
    private long toldId;
    @Nullable private String toldNo;
    private static final String TOLD_PROMOTED = "promoted";

    private final Runnable check = this::check;
    private final Runnable promoteBackstop = this::promoteFailed;
    private final Runnable demoteBackstop = this::finishDemote;
    private final Runnable removeLater = this::finishHardDemote;
    private final Runnable retire = this::retireNow;

    LinuxLayerSwap(@NonNull Context context, @NonNull Host host) {
        this.context = context;
        this.host = host;
        this.switchOn = enabled(context);
        if (switchOn) Log.i(LOG_TAG, "layer: promote at rest is on");
    }

    /** True on a debuggable build whose preferences hold the key set to true. Never throws. */
    static boolean enabled(@NonNull Context context) {
        try {
            ApplicationInfo info = context.getApplicationInfo();
            if (info == null || (info.flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) return false;
            return context.getSharedPreferences(
                TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
                Context.MODE_PRIVATE).getBoolean(PREF_KEY, false);
        } catch (RuntimeException e) {
            return false;
        }
    }

    boolean switchOn() {
        return switchOn;
    }

    /** True when the swap holds window {@code id}'s view (on, or moving to or from, its layer). */
    boolean holds(long windowId) {
        return state != IDLE && id == windowId;
    }

    /** True when the window's TextureView is not what shows it (its last image is stale). */
    boolean onLayer(long windowId) {
        return holds(windowId) && (state == PROMOTED || state == DEMOTING);
    }

    boolean failed(long windowId) {
        return failed.contains(windowId);
    }

    // ---- from the controller --------------------------------------------------------------------

    /** The window's TextureView latched a frame: the dwell counts it and a check is due. */
    void onTextureFrame(long windowId) {
        if (!switchOn || state != IDLE) return;
        recentId = windowId;
        if (windowId == restId) restFrames++;
        if (!checkPosted) {
            checkPosted = true;
            main.postDelayed(check, LinuxLayerPolicy.DWELL_MS);
        }
    }

    /** A fact changed without a frame (opacity, a window over it): demote now if the answer is no. */
    void recheck() {
        if (state == PROMOTING || state == PROMOTED) {
            String no = answer(id, inputs);
            if (no == null && !LinuxLayerPolicy.samePose(inputs.pose, restPose)) no = "moved";
            if (no != null) {
                tell(id, no);
                demote();
            }
        }
    }

    /** The host's first frame on the Surface handed over with {@code presentedToken}. */
    void onPresented(long windowId, int presentedToken) {
        if (state != PROMOTING || windowId != id || presentedToken != token || token == 0) return;
        TextureView t = texture;
        if (t == null) return;
        main.removeCallbacks(promoteBackstop);
        state = PROMOTED;
        // The layer has its frame: the hole now shows it, and the TextureView stops listening.
        t.setVisibility(View.INVISIBLE);
        counter(1);
        Log.i(LOG_TAG, "layer: window " + id + " promoted");
        // The next answer for it, whatever it is, is news again.
        toldId = id;
        toldNo = TOLD_PROMOTED;
    }

    /** Window {@code windowId} is about to move, be reparented or hidden: back to its TextureView now. */
    void demoteNow(long windowId) {
        if (holds(windowId)) hardDemote(false);
    }

    /** Window {@code windowId} went: nothing of it is kept. */
    void windowGone(long windowId) {
        demoteNow(windowId);
        failed.remove(windowId);
        if (restId == windowId) restId = 0;
        if (recentId == windowId) recentId = 0;
    }

    /** Memory is short: the layer and its buffers go. */
    void onTrimMemory() {
        if (state != IDLE) hardDemote(false);
        retireNow();
    }

    /** The host is gone or replaced: every window is forgotten. */
    /**
     * Holds every window on its TextureView while {@code held}: a promoted window goes back at once
     * and none is promoted until released. Edit mode holds it while the desktop is drawn as its
     * miniature, which a separate surface cannot follow.
     */
    void hold(boolean held) {
        if (this.held == held) return;
        this.held = held;
        if (!held) return;
        if (state != IDLE) hardDemote(false);
        restId = 0;
        restFrames = 0;
    }

    private boolean held;

    void reset() {
        if (state != IDLE) hardDemote(false);
        retireNow();
        failed.clear();
        restId = 0;
        recentId = 0;
    }

    /** A soft demotion for a snapshot: the TextureView's picture is stale while promoted. */
    void demoteFor(long windowId) {
        if (holds(windowId) && (state == PROMOTING || state == PROMOTED)) demote();
    }

    // ---- the dwell and promotion ----------------------------------------------------------------

    @NonNull
    private LinuxLayerPolicy.Inputs fill(@NonNull LinuxLayerPolicy.Inputs in) {
        return fill(id, in);
    }

    @NonNull
    private LinuxLayerPolicy.Inputs fill(long windowId, @NonNull LinuxLayerPolicy.Inputs in) {
        in.switchOn = switchOn;
        in.sdkOk = Build.VERSION.SDK_INT >= LinuxLayerPolicy.MIN_SDK;
        in.failed = failed.contains(windowId);
        return in;
    }

    /** The first "no" for window {@code windowId}, its facts left in {@code in}; null when it may promote. */
    @Nullable
    private String answer(long windowId, @NonNull LinuxLayerPolicy.Inputs in) {
        if (windowId == 0 || !host.facts(windowId, in)) return "gone";
        return LinuxLayerPolicy.firstNo(fill(windowId, in));
    }

    /**
     * The dwell: picks the one window that rests toward its layer ({@link LinuxLayerPolicy#choose}:
     * the focused window if it may, else the one that posted last) and promotes it once it has
     * stood still and posted for the dwell. Runs only after frames; nothing runs at rest.
     */
    private void check() {
        checkPosted = false;
        if (state != IDLE || held) return;
        long now = SystemClock.uptimeMillis();
        long focused = host.focusedId();
        String focusedNo = focused == 0 ? "gone" : answer(focused, inputs);
        long recent = recentId == focused ? 0 : recentId;
        String recentNo = recent == 0 ? "gone" : answer(recent, recentInputs);
        long chosen = LinuxLayerPolicy.choose(0, false, focused, focusedNo == null, recent, recentNo == null);
        // Logged for the chosen window, else for the one the user watches post.
        long toldFor = chosen != 0 ? chosen : recent != 0 ? recent : focused;
        if (toldFor != 0) tell(toldFor, toldFor == focused ? focusedNo : recentNo);
        if (chosen == 0) {
            // Not at rest: the dwell starts over with the next frames.
            restId = 0;
            restFrames = 0;
            return;
        }
        int[] pose = (chosen == focused ? inputs : recentInputs).pose;
        if (chosen != restId || !LinuxLayerPolicy.samePose(pose, restPose)) {
            restId = chosen;
            restSinceMs = now;
            restFrames = 0;
            System.arraycopy(pose, 0, restPose, 0, 4);
            return;
        }
        if (LinuxLayerPolicy.dwellDone(now, restSinceMs, restFrames)) promote(restId);
        // Otherwise the next frame posts the next check.
    }

    private void promote(long windowId) {
        TextureView t = host.textureOf(windowId);
        if (t == null || !(t.getParent() instanceof FrameLayout)
            || !(t.getLayoutParams() instanceof FrameLayout.LayoutParams)) {
            if (switchOn) Log.i(LOG_TAG, "layer: window " + windowId + " not promoted: "
                + (t == null ? "no TextureView" : "its parent is not a FrameLayout"));
            return;
        }
        FrameLayout parent = (FrameLayout) t.getParent();
        retireNow();
        SurfaceView s;
        try {
            s = new SurfaceView(context);
            s.getHolder().setFormat(PixelFormat.OPAQUE);
            s.getHolder().addCallback(this);
            s.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            host.dressLayer(windowId, s);
        } catch (RuntimeException e) {
            Log.w(LOG_TAG, "layer: window " + windowId + " not promoted: no SurfaceView", e);
            failed.add(windowId);
            return;
        }
        id = windowId;
        texture = t;
        layer = s;
        token = 0;
        state = PROMOTING;
        // Below the TextureView: its hole is covered until the layer has a frame.
        parent.addView(s, parent.indexOfChild(t),
            new FrameLayout.LayoutParams((FrameLayout.LayoutParams) t.getLayoutParams()));
        host.armBeforeDraw(true);
        host.cornerMask(windowId, true);
        t.addOnAttachStateChangeListener(this);
        main.postDelayed(promoteBackstop, LinuxLayerPolicy.PROMOTE_BACKSTOP_MS);
    }

    /** The layer showed nothing in time: today's TextureView, for good for this window. */
    private void promoteFailed() {
        if (state != PROMOTING) return;
        Log.w(LOG_TAG, "layer: window " + id + " gave no frame on its layer in "
            + LinuxLayerPolicy.PROMOTE_BACKSTOP_MS + " ms; it stays a TextureView");
        failed.add(id);
        hardDemote(false);
    }

    // ---- demotion -------------------------------------------------------------------------------

    /** Back to the TextureView, keeping the layer up until the TextureView has a fresh frame. */
    private void demote() {
        if (state == PROMOTING) {
            // The TextureView still shows: abort, with the host back on it.
            hardDemote(true);
            return;
        }
        if (state != PROMOTED) return;
        Surface surface = host.textureSurface(id);
        TextureView t = texture;
        SurfaceTexture st = t == null ? null : t.getSurfaceTexture();
        if (surface == null || !surface.isValid() || st == null) {
            hardDemote(true);
            return;
        }
        state = DEMOTING;
        listened = st;
        st.setOnFrameAvailableListener(this, main);
        host.retarget(id, surface, 0);
        main.postDelayed(demoteBackstop, LinuxLayerPolicy.DEMOTE_BACKSTOP_MS);
    }

    @Override
    public void onFrameAvailable(SurfaceTexture surfaceTexture) {
        if (surfaceTexture == listened) finishDemote();
    }

    /** The TextureView has its fresh frame (or the backstop ran): it shows, the layer goes. */
    private void finishDemote() {
        if (state != DEMOTING) return;
        finish(true);
    }

    /**
     * Demotes without waiting. When the host was on the layer it goes back to the TextureView's
     * Surface first. {@code postViews}: the view changes wait for the next turn (called from a
     * draw or a surface callback, where no view may be added or removed).
     */
    private void hardDemote(boolean postViews) {
        if (state == IDLE) return;
        main.removeCallbacks(promoteBackstop);
        main.removeCallbacks(demoteBackstop);
        if (state == PROMOTED || state == PROMOTING && token != 0) {
            host.retarget(id, host.textureSurface(id), 0);
        }
        // DEMOTING: the host is already on the TextureView.
        state = DEMOTING;
        if (postViews) {
            main.removeCallbacks(removeLater);
            main.post(removeLater);
        } else {
            finishHardDemote();
        }
    }

    private void finishHardDemote() {
        finish(false);
    }

    /**
     * The TextureView shows again and the layer goes; idle after. {@code retireLater}: the layer
     * stays under the TextureView until the frame that shows the TextureView is committed.
     */
    private void finish(boolean retireLater) {
        if (state == IDLE) return;
        main.removeCallbacks(demoteBackstop);
        main.removeCallbacks(removeLater);
        SurfaceTexture st = listened;
        listened = null;
        // Ours off first: a VISIBLE TextureView puts its own listener back.
        if (st != null) st.setOnFrameAvailableListener(null);
        TextureView t = texture;
        SurfaceView s = layer;
        long was = id;
        state = IDLE;
        id = 0;
        texture = null;
        layer = null;
        token = 0;
        host.armBeforeDraw(false);
        if (t != null) {
            t.removeOnAttachStateChangeListener(this);
            if (t.getVisibility() != View.VISIBLE) t.setVisibility(View.VISIBLE);
        }
        if (s != null) {
            s.getHolder().removeCallback(this);
            retireNow();
            retiring = s;
            retiringId = was;
            if (retireLater && t != null && t.isAttachedToWindow() && Build.VERSION.SDK_INT >= 29) {
                // API 29+ (MIN_SDK is 31): after the frame that draws the TextureView over the hole.
                t.getViewTreeObserver().registerFrameCommitCallback(retire);
                main.postDelayed(retire, LinuxLayerPolicy.DEMOTE_BACKSTOP_MS);
            } else {
                retireNow();
            }
        }
        counter(was, 0);
        restSinceMs = SystemClock.uptimeMillis();
        restFrames = 0;
    }

    /** Removes a layer left under its shown TextureView; its buffers go with it. */
    private void retireNow() {
        main.removeCallbacks(retire);
        SurfaceView s = retiring;
        long was = retiringId;
        retiring = null;
        retiringId = 0;
        if (s != null && s.getParent() instanceof ViewGroup) ((ViewGroup) s.getParent()).removeView(s);
        // The arcs stay painted while any layer is under the page: without it the outline clips again.
        if (s != null && state == IDLE) host.cornerMask(was, false);
    }

    // ---- the view's frames and life -------------------------------------------------------------

    /** Before every drawn launcher frame while held: the first frame of any motion demotes before it draws. */
    void beforeDraw() {
        if (state != PROMOTING && state != PROMOTED) return;
        TextureView t = texture;
        SurfaceView s = layer;
        String no = t == null || s == null ? "gone" : answer(id, inputs);
        if (no == null && (s.getLeft() != t.getLeft() || s.getTop() != t.getTop()
            || s.getRight() != t.getRight() || s.getBottom() != t.getBottom())) {
            no = "bounds";
        }
        // Any move of the window or its ancestors (a slide, a drag, a resize) since it came to rest.
        if (no == null && !LinuxLayerPolicy.samePose(inputs.pose, restPose)) no = "moved";
        if (no != null) {
            tell(id, no);
            demote();
        }
    }

    /**
     * Logs why window {@code windowId} is not on its own layer, or that it may be ({@code no}
     * null: it rests until the dwell is done), only with the switch on and only when the answer
     * changed.
     */
    private void tell(long windowId, @Nullable String no) {
        if (!switchOn || windowId == toldId && no == toldNo) return;
        toldId = windowId;
        toldNo = no;
        if (no != null) Log.i(LOG_TAG, "layer: window " + windowId + " not promoted: " + no);
        else Log.i(LOG_TAG, "layer: window " + windowId + " may promote; waiting out the dwell");
    }

    @Override
    public void onViewAttachedToWindow(@NonNull View v) {}

    @Override
    public void onViewDetachedFromWindow(@NonNull View v) {
        // Reparented or removed: the layer must not stay behind in the old place.
        if (v == texture) hardDemote(false);
    }

    @Override
    public void surfaceCreated(@NonNull SurfaceHolder holder) {}

    @Override
    public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int width, int height) {
        SurfaceView s = layer;
        if (state != PROMOTING || s == null || s.getHolder() != holder || token != 0) return;
        Surface surface = holder.getSurface();
        if (surface == null || !surface.isValid()) return;
        token = ++tokens == 0 ? ++tokens : tokens;
        host.retarget(id, surface, token);
    }

    @Override
    public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
        SurfaceView s = layer;
        if (s == null || s.getHolder() != holder) return;
        // Hidden or detached under us: the host leaves the dead layer now, the views follow.
        if (state == PROMOTING || state == PROMOTED) hardDemote(true);
    }

    // ---- trace ------------------------------------------------------------------------------------

    private void counter(int on) {
        counter(id, on);
    }

    private static void counter(long windowId, int on) {
        if (windowId != 0 && Build.VERSION.SDK_INT >= 29 && Trace.isEnabled()) {
            Trace.setCounter("Wl.promoted:" + windowId, on);
        }
    }
}
