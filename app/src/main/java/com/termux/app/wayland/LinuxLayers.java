package com.termux.app.wayland;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.LongSparseArray;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.TermuxConstants;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Linux windows on their own layers (docs/adr/0058-linux-windows-at-rest-own-a-layer.md): every window
 * {@link LinuxLayerPolicy} allows, within {@link LinuxLayerBudget}, is shown on a layer of its own
 * while it rests, so its frames reach the screen without the launcher drawing, and goes back to its
 * {@link TextureView} the moment anything moves or composes it ({@link LinuxPresenter} does each
 * move). Main thread only; nothing runs at rest: a check follows a window's frames.
 */
final class LinuxLayers implements LinuxPresenter.Host {

    private static final String LOG_TAG = "TLWayland";

    /**
     * In {@code <package>_preferences.xml}, debuggable builds only: true keeps every window on its
     * TextureView, for diagnosis. Not a setting, so not in the settings registry.
     */
    static final String VIEW_ONLY_PREF_KEY = "debug_linux_window_view_only";

    /** What the layers ask of the controller. */
    interface Host {
        /** Fills the policy's facts for window {@code id}; false when it is gone. */
        boolean facts(long id, @NonNull LinuxLayerPolicy.Inputs out);
        /** The window's TextureView; null when it has none. */
        @Nullable TextureView textureOf(long id);
        /** The window's frames go to its own layer under {@code surface} ({@code token} told back), or the layer goes (null). */
        void setLayer(long id, @Nullable Surface surface, int token);
        /** The window's frames go to its TextureView again. */
        void useView(long id);
        /** Gives the layer the window's touch and pointer handling. */
        void dressLayer(long id, @NonNull View layer);
        /** The window's frame or page paints its corner arcs over its layer ({@code on}) or clips again; never from a draw. */
        void cornerMask(long id, boolean on);
        /** Runs {@link #beforeDraw} before every drawn frame while {@code on} (the frame pipeline's armed step). */
        void armBeforeDraw(boolean on);
        /** The Linux window that has the keys; 0 for none. */
        long focusedId();
    }

    /** A window's rest toward its layer: since when, with how many frames, where it stood. */
    private static final class Rest {
        long sinceMs;
        int frames;
        long lastFrameMs;
        final int[] pose = new int[4];
        float cornerPx;
    }

    @NonNull private final Context context;
    @NonNull private final Host host;
    private final boolean on;
    private final long budgetBytes;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LinuxLayerPolicy.Inputs inputs = new LinuxLayerPolicy.Inputs();
    private final LongSparseArray<LinuxPresenter> presenters = new LongSparseArray<>();
    private final LongSparseArray<Rest> rests = new LongSparseArray<>();
    /** What each window's layer holds, or last held, as the host told: bytes, then its view's width and height then. */
    private final LongSparseArray<long[]> layerBytes = new LongSparseArray<>();
    /** Windows whose layer failed: they stay on the TextureView while they live. */
    private final Set<Long> failed = new HashSet<>();
    /** The last answer logged per window ("" for may promote): logged again only when it changes. */
    private final LongSparseArray<String> told = new LongSparseArray<>();
    private static final String TOLD_MAY = "";
    private static final String TOLD_PROMOTED = "promoted";

    private boolean checkPosted;
    private boolean held;
    private boolean armed;
    private final Runnable check = this::check;

    LinuxLayers(@NonNull Context context, @NonNull Host host) {
        this.context = context;
        this.host = host;
        this.on = !viewOnly(context);
        this.budgetBytes = LinuxLayerBudget.bytesFor(totalRam(context));
        Log.i(LOG_TAG, on ? "layer: own layers on, budget " + (budgetBytes >> 20) + " MiB" : "layer: own layers off (debug pref)");
    }

    /** True on a debuggable build whose preferences keep every window on its view. Never throws. */
    static boolean viewOnly(@NonNull Context context) {
        try {
            ApplicationInfo info = context.getApplicationInfo();
            if (info == null || (info.flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) return false;
            return context.getSharedPreferences(
                TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
                Context.MODE_PRIVATE).getBoolean(VIEW_ONLY_PREF_KEY, false);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static long totalRam(@NonNull Context context) {
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return 0;
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            return mi.totalMem;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** True when window {@code id}'s view is held by its layer (on it, or moving to or from it). */
    boolean holds(long windowId) {
        LinuxPresenter p = presenters.get(windowId);
        return p != null && p.state() != LinuxPresenter.IDLE;
    }

    /** True when the window's TextureView is not what shows it (its last image is stale). */
    boolean onLayer(long windowId) {
        LinuxPresenter p = presenters.get(windowId);
        return p != null && p.onLayer();
    }

    // ---- from the controller --------------------------------------------------------------------

    /** The window's TextureView latched a frame: its dwell counts it and a check is due. */
    void onTextureFrame(long windowId) {
        if (!on || held || holds(windowId)) return;
        Rest r = rests.get(windowId);
        if (r == null) {
            r = new Rest();
            rests.put(windowId, r);
        }
        r.frames++;
        r.lastFrameMs = SystemClock.uptimeMillis();
        if (!checkPosted) {
            checkPosted = true;
            main.postDelayed(check, LinuxLayerPolicy.DWELL_MS);
        }
    }

    /** A fact changed without a frame (opacity, a window over it): windows whose answer is no demote now. */
    void recheck() {
        for (int i = presenters.size() - 1; i >= 0; i--) {
            LinuxPresenter p = presenters.valueAt(i);
            if (p.promotingOrPromoted()) demoteIfNo(p);
        }
    }

    /** The host's first frame on the layer handed over with {@code token}. */
    void onPresented(long windowId, int token) {
        LinuxPresenter p = presenters.get(windowId);
        if (p == null) return;
        p.onPresented(token);
        if (p.state() == LinuxPresenter.PROMOTED) told.put(windowId, TOLD_PROMOTED);
    }

    /** The host's layer for {@code windowId} holds {@code bytes} now. */
    void onLayerBytes(long windowId, long bytes) {
        // The last size a layer held is kept after it goes: a window whose layer outgrew the budget
        // is weighed by it next time, not by its view's estimate, so it does not promote again.
        TextureView t = host.textureOf(windowId);
        if (bytes > 0 && t != null) layerBytes.put(windowId, new long[] {bytes, t.getWidth(), t.getHeight()});
    }

    /** The host could not make window {@code windowId}'s layer, or it failed. */
    void onLayerLost(long windowId) {
        failed.add(windowId);
        layerBytes.remove(windowId);
        LinuxPresenter p = presenters.get(windowId);
        if (p != null) p.onLost();
    }

    /** Window {@code windowId} is about to move, be reparented or hidden: back to its TextureView now. */
    void demoteNow(long windowId) {
        LinuxPresenter p = presenters.get(windowId);
        if (p != null) p.hardDemote(false);
    }

    /** A soft demotion for a snapshot: the TextureView's picture is stale while promoted. */
    void demoteFor(long windowId) {
        LinuxPresenter p = presenters.get(windowId);
        if (p != null && p.promotingOrPromoted()) p.demote();
    }

    /** Window {@code windowId} went: nothing of it is kept. */
    void windowGone(long windowId) {
        demoteNow(windowId);
        failed.remove(windowId);
        rests.remove(windowId);
        told.remove(windowId);
        layerBytes.remove(windowId);
    }

    /** Memory is short: every layer and its buffers go. */
    void onTrimMemory() {
        demoteAll();
    }

    /**
     * Holds every window on its TextureView while {@code held}: promoted windows go back at once
     * and none is promoted until released. Edit mode holds it while the desktop is drawn as its
     * miniature, which a separate surface cannot follow.
     */
    void hold(boolean held) {
        if (this.held == held) return;
        this.held = held;
        if (!held) return;
        demoteAll();
        rests.clear();
    }

    /** The host is gone or replaced: every window is forgotten. */
    void reset() {
        demoteAll();
        failed.clear();
        rests.clear();
        told.clear();
        layerBytes.clear();
    }

    private void demoteAll() {
        for (int i = presenters.size() - 1; i >= 0; i--) presenters.valueAt(i).hardDemote(false);
    }

    // ---- the dwell and promotion ----------------------------------------------------------------

    /** The first "no" for window {@code windowId}, its facts left in {@code in}; null when it may promote. */
    @Nullable
    private String answer(long windowId, @NonNull LinuxLayerPolicy.Inputs in) {
        if (windowId == 0 || !host.facts(windowId, in)) return "gone";
        in.switchOn = on;
        in.sdkOk = Build.VERSION.SDK_INT >= LinuxLayerPolicy.MIN_SDK;
        in.failed = failed.contains(windowId);
        return LinuxLayerPolicy.firstNo(in);
    }

    /**
     * The dwell: every window that posted lately and may promote rests toward its layer; those
     * {@link LinuxLayerPolicy#chooseSet} picks within the budget are promoted once they have stood
     * still and posted for the dwell. Runs only after frames; nothing runs at rest.
     */
    private void check() {
        checkPosted = false;
        if (held || !on) return;
        long now = SystemClock.uptimeMillis();
        long focused = host.focusedId();
        List<LinuxLayerPolicy.Candidate> candidates = new ArrayList<>();
        for (int i = 0; i < presenters.size(); i++) {
            LinuxPresenter p = presenters.valueAt(i);
            // Promoted windows hold their place first: the choice never flaps.
            if (p.promotingOrPromoted()) candidates.add(new LinuxLayerPolicy.Candidate(p.id, true, p.id == focused, now, bytesOf(p.id)));
        }
        boolean again = false;
        for (int i = rests.size() - 1; i >= 0; i--) {
            long windowId = rests.keyAt(i);
            Rest r = rests.valueAt(i);
            // A promoted window keeps the rest it promoted from: its pose is what a move is measured by.
            if (holds(windowId)) continue;
            // A window that stopped posting costs nothing on its view: forgotten until it posts.
            if (now - r.lastFrameMs > 2 * LinuxLayerPolicy.DWELL_MS) {
                rests.removeAt(i);
                continue;
            }
            String no = answer(windowId, inputs);
            tell(windowId, no);
            if (no != null) {
                r.sinceMs = 0;
                continue;
            }
            again = true;
            if (r.sinceMs == 0 || !LinuxLayerPolicy.samePose(inputs.pose, r.pose)
                || r.cornerPx != inputs.cornerPx) {
                // A new rest, from where it stands now.
                System.arraycopy(inputs.pose, 0, r.pose, 0, 4);
                r.cornerPx = inputs.cornerPx;
                r.sinceMs = now;
                r.frames = 0;
            } else if (LinuxLayerPolicy.dwellDone(now, r.sinceMs, r.frames)) {
                candidates.add(new LinuxLayerPolicy.Candidate(windowId, false, windowId == focused, r.lastFrameMs, bytesOf(windowId)));
            }
        }
        List<Long> chosen = LinuxLayerPolicy.chooseSet(candidates, budgetBytes);
        for (LinuxLayerPolicy.Candidate c : candidates) {
            // A promoted window the budget no longer holds (its layer grew) goes back to its view.
            if (c.promoted && !chosen.contains(c.id)) {
                tell(c.id, "budget");
                LinuxPresenter p = presenters.get(c.id);
                if (p != null) p.demote();
            }
        }
        for (Long windowId : chosen) {
            if (!holds(windowId)) promote(windowId);
        }
        // A window still resting is checked again with its next frames.
        if (again && !checkPosted) {
            checkPosted = true;
            main.postDelayed(check, LinuxLayerPolicy.DWELL_MS);
        }
    }

    /** What window {@code windowId}'s layer holds, or would. */
    private long bytesOf(long windowId) {
        TextureView t = host.textureOf(windowId);
        if (t == null) return 0;
        long[] told = layerBytes.get(windowId);
        // What the host told while the view had this size; a resized view, its estimate.
        if (told != null && told[1] == t.getWidth() && told[2] == t.getHeight()) return told[0];
        return LinuxLayerBudget.estimate(t.getWidth(), t.getHeight());
    }

    private void promote(long windowId) {
        TextureView t = host.textureOf(windowId);
        if (t == null) return;
        LinuxPresenter p = presenters.get(windowId);
        if (p == null) {
            p = new LinuxPresenter(windowId, context, this, main);
            presenters.put(windowId, p);
        }
        if (!p.promote(t)) {
            if (p.failed()) failed.add(windowId);
            if (p.done()) presenters.remove(windowId);
            return;
        }
        arm();
    }

    // ---- before each frame ----------------------------------------------------------------------

    /** Before every drawn launcher frame while armed: the first frame of any motion demotes before it draws. */
    void beforeDraw() {
        for (int i = presenters.size() - 1; i >= 0; i--) {
            LinuxPresenter p = presenters.valueAt(i);
            if (p.promotingOrPromoted()) demoteIfNo(p);
        }
    }

    /** Demotes {@code p} when its window may no longer stand on its layer, or moved since it rested. */
    private void demoteIfNo(@NonNull LinuxPresenter p) {
        TextureView t = p.textureView();
        View s = p.layerView();
        String no = t == null || s == null ? "gone" : answer(p.id, inputs);
        if (no == null && (s.getLeft() != t.getLeft() || s.getTop() != t.getTop()
            || s.getRight() != t.getRight() || s.getBottom() != t.getBottom())) {
            no = "bounds";
        }
        Rest r = rests.get(p.id);
        // Any move of the window or its ancestors (a slide, a drag, a resize) since it came to rest.
        if (no == null && r != null && !LinuxLayerPolicy.samePose(inputs.pose, r.pose)) no = "moved";
        // New corners (a Look or corner setting changed): the mask was cut to the old ones.
        if (no == null && r != null && r.cornerPx != inputs.cornerPx) no = "corners changed";
        if (no != null) {
            tell(p.id, no);
            p.demote();
        }
    }

    private void arm() {
        boolean any = false;
        for (int i = 0; i < presenters.size(); i++) any |= presenters.valueAt(i).promotingOrPromoted();
        if (any != armed) {
            armed = any;
            host.armBeforeDraw(any);
        }
    }

    /**
     * Logs why window {@code windowId} is not on its own layer, or that it may be ({@code no} null:
     * it rests until the dwell is done), only when the answer changed.
     */
    private void tell(long windowId, @Nullable String no) {
        String now = no == null ? TOLD_MAY : no;
        if (windowId == 0 || now.equals(told.get(windowId))) return;
        told.put(windowId, now);
        if (no != null) Log.i(LOG_TAG, "layer: window " + windowId + " not promoted: " + no);
        else Log.i(LOG_TAG, "layer: window " + windowId + " may promote; waiting out the dwell");
    }

    // ---- LinuxPresenter.Host --------------------------------------------------------------------

    @Override
    public void setLayer(long id, @Nullable Surface surface, int token) {
        host.setLayer(id, surface, token);
    }

    @Override
    public void useView(long id) {
        host.useView(id);
    }

    @Override
    public void dressLayer(long id, @NonNull View layer) {
        host.dressLayer(id, layer);
    }

    @Override
    public void cornerMask(long id, boolean on) {
        host.cornerMask(id, on);
    }

    @Override
    public void idle(long id) {
        LinuxPresenter p = presenters.get(id);
        if (p != null && p.done()) {
            if (p.failed()) failed.add(id);
            presenters.remove(id);
        }
        Rest r = rests.get(id);
        // A demoted window rests again from scratch.
        if (r != null) r.sinceMs = 0;
        arm();
    }
}
