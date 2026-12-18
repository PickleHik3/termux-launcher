package com.termux.app.wayland;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.SurfaceTexture;
import android.os.Build;
import android.os.Handler;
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

import com.termux.app.glass.BackdropRecording;

/**
 * One Linux window's move between its {@link TextureView} and its own layer
 * (docs/adr/0058-linux-windows-at-rest-own-a-layer.md). The layer is a {@link SurfaceView} below the
 * TextureView in the window's slot; the host makes a layer of its own under the SurfaceView's
 * surface and shows the window there from buffers it owns, so the launcher draws nothing per frame.
 * The TextureView is the stand-in both ways; no extra picture is kept. Main thread only.
 *
 * <ul>
 * <li><b>Promote.</b> The SurfaceView is added just below the TextureView, with its layout; the
 * TextureView, drawn after it, covers its hole and keeps showing its last frame. Once the
 * SurfaceView has a surface the host is handed it with a token ({@code setLayer}) and tells the
 * token back once its first frame is on the layer; only then is the TextureView made INVISIBLE,
 * which also stops its frame listener. No frame within {@link LinuxLayerPolicy#PROMOTE_BACKSTOP_MS}:
 * back to the TextureView, and {@link #failed} says this window stays there.</li>
 * <li><b>Demote.</b> The host's frames go back to the TextureView ({@code useView}); the layer keeps
 * its last frame, following the view's position and scale, until the TextureView's queue has a
 * fresh frame (an INVISIBLE TextureView listens to nothing, so this listens on its
 * {@link SurfaceTexture} meanwhile). Then, in one turn, the TextureView turns VISIBLE and the
 * SurfaceView goes once the frame showing the TextureView is committed; the host lets its layer go
 * after that. Backstop {@link LinuxLayerPolicy#DEMOTE_BACKSTOP_MS}: swap regardless.</li>
 * <li><b>Hard demote.</b> The view leaves its window, the window goes, a trim, the layer's surface
 * dies or the host lost the layer: no waiting.</li>
 * </ul>
 */
final class LinuxPresenter implements SurfaceHolder.Callback, View.OnAttachStateChangeListener,
        SurfaceTexture.OnFrameAvailableListener {

    private static final String LOG_TAG = "TLWayland";

    /** What a presenter asks of the controller. */
    interface Host {
        /** The window's frames go to its own layer under {@code surface} ({@code token} told back), or the layer goes (null). */
        void setLayer(long id, @Nullable Surface surface, int token);
        /** The window's frames go to its TextureView again; its layer keeps its last frame. */
        void useView(long id);
        /** Gives the layer the window's touch and pointer handling: an INVISIBLE TextureView takes none. */
        void dressLayer(long id, @NonNull View layer);
        /** The window's frame or page paints its corner arcs over the layer ({@code on}) or clips again; never from a draw. */
        void cornerMask(long id, boolean on);
        /** This presenter became idle: no view of its own stands any more. */
        void idle(long id);
    }

    static final int IDLE = 0;
    static final int PROMOTING = 1;
    static final int PROMOTED = 2;
    static final int DEMOTING = 3;

    private static int tokens;

    final long id;
    @NonNull private final Context context;
    @NonNull private final Host host;
    @NonNull private final Handler main;

    private int state = IDLE;
    @Nullable private SurfaceView layer;
    @Nullable private TextureView texture;
    /** The token the host was handed with the layer's surface; 0 before. */
    private int token;
    /** The TextureView's queue is listened to (demoting). */
    @Nullable private SurfaceTexture listened;
    /** A layer whose TextureView shows again: removed once the frame drawing the TextureView over its hole is committed. */
    @Nullable private SurfaceView retiring;
    /** The window's glass recording rule its layers register with; found with the first layer. */
    @Nullable private BackdropRecording recording;
    /** The promotion gave no frame in time, or the host lost the layer: the window stays on its view. */
    private boolean failed;

    private final Runnable promoteBackstop = this::promoteFailed;
    private final Runnable demoteBackstop = this::finishDemote;
    private final Runnable removeLater = () -> finish(false);
    private final Runnable retire = this::retireNow;

    LinuxPresenter(long id, @NonNull Context context, @NonNull Host host, @NonNull Handler main) {
        this.id = id;
        this.context = context;
        this.host = host;
        this.main = main;
    }

    int state() {
        return state;
    }

    /** On its layer or moving to it (the policy holds it at rest). */
    boolean promotingOrPromoted() {
        return state == PROMOTING || state == PROMOTED;
    }

    /** The TextureView is not what shows the window (its last image is stale). */
    boolean onLayer() {
        return state == PROMOTED || state == DEMOTING;
    }

    boolean failed() {
        return failed;
    }

    /** Neither moving nor leaving a layer behind: the presenter can be dropped. */
    boolean done() {
        return state == IDLE && retiring == null;
    }

    @Nullable
    SurfaceView layerView() {
        return layer;
    }

    @Nullable
    TextureView textureView() {
        return texture;
    }

    // ---- promote --------------------------------------------------------------------------------

    /** Puts the window on its own layer; false (logged) when its view cannot take one. */
    boolean promote(@NonNull TextureView t) {
        if (state != IDLE) return false;
        if (!(t.getParent() instanceof FrameLayout) || !(t.getLayoutParams() instanceof FrameLayout.LayoutParams)) {
            Log.i(LOG_TAG, "layer: window " + id + " not promoted: its parent is not a FrameLayout");
            return false;
        }
        FrameLayout parent = (FrameLayout) t.getParent();
        dropRetiring();
        SurfaceView s;
        try {
            s = new SurfaceView(context);
            s.getHolder().setFormat(PixelFormat.OPAQUE);
            s.getHolder().addCallback(this);
            s.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            host.dressLayer(id, s);
        } catch (RuntimeException e) {
            Log.w(LOG_TAG, "layer: window " + id + " not promoted: no SurfaceView", e);
            failed = true;
            return false;
        }
        texture = t;
        layer = s;
        token = 0;
        state = PROMOTING;
        // Below the TextureView: its hole is covered until the layer has a frame.
        parent.addView(s, parent.indexOfChild(t), new FrameLayout.LayoutParams((FrameLayout.LayoutParams) t.getLayoutParams()));
        // A glass recording must never draw the layer by reference (it would move the real surface).
        // The window's rule is kept: the layer is unregistered after it leaves its parent.
        if (recording == null) recording = BackdropRecording.of(parent);
        if (recording != null) recording.register(s);
        host.cornerMask(id, true);
        t.addOnAttachStateChangeListener(this);
        main.postDelayed(promoteBackstop, LinuxLayerPolicy.PROMOTE_BACKSTOP_MS);
        return true;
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
        host.setLayer(id, surface, token);
    }

    /** The host's first frame on the layer handed over with {@code presentedToken}. */
    void onPresented(int presentedToken) {
        if (state != PROMOTING || presentedToken != token || token == 0) return;
        TextureView t = texture;
        if (t == null) return;
        main.removeCallbacks(promoteBackstop);
        state = PROMOTED;
        // The layer has its frame: the hole shows it, and the TextureView stops listening.
        t.setVisibility(View.INVISIBLE);
        counter(1);
        Log.i(LOG_TAG, "layer: window " + id + " promoted");
    }

    /** The layer showed nothing in time: the TextureView, for good for this window. */
    private void promoteFailed() {
        if (state != PROMOTING) return;
        Log.w(LOG_TAG, "layer: window " + id + " gave no frame on its layer in "
            + LinuxLayerPolicy.PROMOTE_BACKSTOP_MS + " ms; it stays a TextureView");
        failed = true;
        hardDemote(false);
    }

    /** The host could not make the layer, or it failed: the host is on the view already. */
    void onLost() {
        if (state == IDLE) return;
        Log.w(LOG_TAG, "layer: window " + id + " lost its layer; it stays a TextureView");
        failed = true;
        token = 0;
        state = DEMOTING;
        finish(false);
    }

    // ---- demote ---------------------------------------------------------------------------------

    /** Back to the TextureView, keeping the layer up until the TextureView has a fresh frame. */
    void demote() {
        if (state == PROMOTING) {
            // The TextureView still shows: abort, with the host back on it.
            hardDemote(true);
            return;
        }
        if (state != PROMOTED) return;
        TextureView t = texture;
        SurfaceTexture st = t == null ? null : t.getSurfaceTexture();
        if (st == null) {
            hardDemote(true);
            return;
        }
        state = DEMOTING;
        listened = st;
        st.setOnFrameAvailableListener(this, main);
        host.useView(id);
        main.postDelayed(demoteBackstop, LinuxLayerPolicy.DEMOTE_BACKSTOP_MS);
    }

    @Override
    public void onFrameAvailable(SurfaceTexture surfaceTexture) {
        if (surfaceTexture == listened) finishDemote();
    }

    private void finishDemote() {
        if (state != DEMOTING) return;
        finish(true);
    }

    /**
     * Demotes without waiting; the host goes back to the TextureView first. {@code postViews}:
     * the view changes wait for the next turn (from a draw or a surface callback, where no view
     * may be added or removed).
     */
    void hardDemote(boolean postViews) {
        if (state == IDLE) return;
        main.removeCallbacks(promoteBackstop);
        main.removeCallbacks(demoteBackstop);
        if (state == PROMOTED || state == PROMOTING && token != 0) host.useView(id);
        // DEMOTING: the host is on the TextureView already.
        state = DEMOTING;
        if (postViews) {
            main.removeCallbacks(removeLater);
            main.post(removeLater);
        } else {
            finish(false);
        }
    }

    /**
     * The TextureView shows again; idle after. {@code retireLater}: the layer stays under the
     * TextureView until the frame that shows the TextureView is committed.
     */
    private void finish(boolean retireLater) {
        if (state == IDLE) return;
        main.removeCallbacks(promoteBackstop);
        main.removeCallbacks(demoteBackstop);
        main.removeCallbacks(removeLater);
        SurfaceTexture st = listened;
        listened = null;
        // Ours off first: a VISIBLE TextureView puts its own listener back.
        if (st != null) st.setOnFrameAvailableListener(null);
        TextureView t = texture;
        SurfaceView s = layer;
        state = IDLE;
        texture = null;
        layer = null;
        if (t != null) {
            t.removeOnAttachStateChangeListener(this);
            if (t.getVisibility() != View.VISIBLE) {
                t.setVisibility(View.VISIBLE);
                // Glass recorded while the window was on its layer holds a hole there: record again.
                if (recording != null) recording.changed();
            }
        }
        if (s != null) {
            s.getHolder().removeCallback(this);
            dropRetiring();
            retiring = s;
            if (retireLater && t != null && t.isAttachedToWindow() && Build.VERSION.SDK_INT >= 29) {
                // API 29+ (MIN_SDK is 31): after the frame that draws the TextureView over the hole.
                t.getViewTreeObserver().registerFrameCommitCallback(retire);
                main.postDelayed(retire, LinuxLayerPolicy.DEMOTE_BACKSTOP_MS);
            } else {
                retireNow();
            }
        } else if (token != 0) {
            host.setLayer(id, null, 0);
        }
        token = 0;
        counter(0);
        host.idle(id);
    }

    /** Removes a layer left under its shown TextureView, then says so: the presenter may be done. */
    private void retireNow() {
        if (!dropRetiring()) return;
        if (state != IDLE) return;
        // The arcs stay painted while any layer is under the window: without it the outline clips again.
        host.cornerMask(id, false);
        host.idle(id);
    }

    /** Removes a layer left under its shown TextureView; the host's layer and buffers go with it. False when there was none. */
    private boolean dropRetiring() {
        main.removeCallbacks(retire);
        SurfaceView s = retiring;
        retiring = null;
        if (s == null) return false;
        if (s.getParent() instanceof ViewGroup) ((ViewGroup) s.getParent()).removeView(s);
        if (recording != null) recording.unregister(s);
        // The SurfaceView is gone, so the host's layer under it shows nothing more: let it go.
        host.setLayer(id, null, 0);
        return true;
    }

    // ---- the view's life ------------------------------------------------------------------------

    @Override
    public void onViewAttachedToWindow(@NonNull View v) {}

    @Override
    public void onViewDetachedFromWindow(@NonNull View v) {
        // Reparented or removed: the layer must not stay behind in the old place. The removal waits
        // for the next turn (the parent is walking its children to detach them, and removing a
        // sibling now would empty a slot it has yet to reach); visibility is safe to change now, so
        // the next frame shows the TextureView in the new place and no layer in the old one.
        if (v != texture) return;
        TextureView t = texture;
        SurfaceView s = layer;
        hardDemote(true);
        if (t != null && t.getVisibility() != View.VISIBLE) t.setVisibility(View.VISIBLE);
        if (s != null) s.setVisibility(View.INVISIBLE);
    }

    @Override
    public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
        SurfaceView s = layer;
        if (s == null || s.getHolder() != holder) return;
        // Hidden or detached under us: the host leaves the dead layer now, the views follow.
        if (state == PROMOTING || state == PROMOTED) hardDemote(true);
    }

    private void counter(int on) {
        if (Build.VERSION.SDK_INT >= 29 && Trace.isEnabled()) Trace.setCounter("Wl.promoted:" + id, on);
    }
}
