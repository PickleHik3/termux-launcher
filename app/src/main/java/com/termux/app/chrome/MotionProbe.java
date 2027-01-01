package com.termux.app.chrome;

import android.os.Build;
import android.os.Trace;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.inspector.WindowInspector;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.UiThread;

import com.termux.app.window.FrameBeat;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Says where every view and the wallpaper stand in each drawn frame, as counters in a system trace, so that a
 * measuring run ({@code scripts/motion/run.py}) finds the frame in which something hopped, and which view it was.
 * {@code launcherctl motion-log probe on} turns it on; it writes only while a trace records, and is never on by itself.
 *
 * <p>A view's counters are named {@code M:<name>@<id>^<parent>@<id>:<what>}, with the place on the screen in tenths
 * of a pixel ({@code x}, {@code y}, and {@code w}, {@code h} as drawn), the opacity in thousandths ({@code a}) and
 * whether it is shown ({@code v}). One is written only when it changed. {@code M:clock} is the time the frame was meant
 * for, in microseconds: what moves evenly has gone as far as that time says, also in a frame drawn late. What a view draws inside itself (a picture
 * that moves on a canvas) is not seen here: a film shows that.
 *
 * <p>The walk costs time in every frame, so frame times are measured in a run without it. Main thread only.
 */
@UiThread
public final class MotionProbe {

    /** Takes a counter that changed. */
    interface Sink {
        void count(@NonNull String counter, long value);
    }

    /** A view smaller than this both ways is left out. */
    static final int MIN_DP = 24;

    private static final String[] WHAT = {":x", ":y", ":w", ":h", ":a"};

    /** What was last written of one view. */
    private static final class Seen {
        final String[] counters = new String[WHAT.length];
        final String shownCounter;
        final long[] last = new long[WHAT.length];
        boolean shown;
        int read;

        Seen(@NonNull String name) {
            for (int i = 0; i < WHAT.length; i++) counters[i] = name + WHAT[i];
            shownCounter = name + ":v";
        }
    }

    private static boolean sOn;
    @Nullable private static MotionProbe sProbe;
    @NonNull private static WeakReference<WallpaperParallax> sParallax = new WeakReference<>(null);

    private final Sink mSink;
    /** What was written of each window's views, by window. */
    private final Map<View, Map<View, Seen>> mWindows = new WeakHashMap<>();
    private final int[] mAt = new int[2];
    private Seen mWallpaper = new Seen("M:wallpaper@0^-@0");
    private boolean mTracing;
    private int mRead;
    /** The time this frame was meant for, and the one last written. */
    private long mFrameMs;
    private long mClockMs;
    private final FrameBeat mFrames = new FrameBeat(frameMs -> {
        mFrameMs = frameMs;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) findWindows();
    });

    MotionProbe(@NonNull Sink sink) {
        mSink = sink;
    }

    /** The wallpaper's place on the screen, of the launcher that came up last. */
    public static void watch(@NonNull WallpaperParallax parallax) {
        sParallax = new WeakReference<>(parallax);
    }

    /**
     * Turns the probe on or off; false where Android has no counters to write (before Android 10). Turned on again, it
     * starts afresh: a trace that began since has every number.
     */
    public static boolean turn(boolean on) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false;
        boolean was = sOn;
        sOn = on;
        if (on) {
            if (sProbe == null) sProbe = new MotionProbe(Trace::setCounter);
            sProbe.forget();
            if (!was) sProbe.findWindows();
        }
        return true;
    }

    /** Asks at every frame for windows that opened since: a menu or a card has one of its own. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private void findWindows() {
        if (!sOn) return;
        for (View root : WindowInspector.getGlobalWindowViews()) {
            if (mWindows.containsKey(root)) continue;
            mWindows.put(root, new WeakHashMap<>());
            ViewTreeObserver observer = root.getViewTreeObserver();
            // After the last pre-draw listener, so it reads what this frame draws.
            if (observer.isAlive()) observer.addOnDrawListener(new WeakListener(this, root));
        }
        mFrames.book(0L, 0L);
    }

    /** Lets the window go: its observer outlives no window, and the probe holds none. */
    private static final class WeakListener implements ViewTreeObserver.OnDrawListener {
        private final MotionProbe mProbe;
        private final WeakReference<View> mRoot;

        WeakListener(@NonNull MotionProbe probe, @NonNull View root) {
            mProbe = probe;
            mRoot = new WeakReference<>(root);
        }

        @Override public void onDraw() {
            View root = mRoot.get();
            if (sOn && root != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) mProbe.drew(root);
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private void drew(@NonNull View root) {
        boolean tracing = Trace.isEnabled();
        // A trace that starts now has none of the numbers written before it.
        if (tracing && !mTracing) forget();
        mTracing = tracing;
        if (!tracing) return;
        Trace.beginSection("MotionProbe");
        try {
            if (mClockMs != mFrameMs) mSink.count("M:clock", (mClockMs = mFrameMs) * 1000L);
            read(root);
        } finally {
            Trace.endSection();
        }
    }

    void forget() {
        for (Map<View, Seen> views : mWindows.values()) views.clear();
        mWallpaper = new Seen("M:wallpaper@0^-@0");
        mClockMs = 0L;
    }

    /** Writes what moved in {@code root}'s window since it was last read. */
    @RequiresApi(Build.VERSION_CODES.Q)
    void read(@NonNull View root) {
        Map<View, Seen> views = mWindows.get(root);
        if (views == null) mWindows.put(root, views = new WeakHashMap<>());
        mRead++;
        root.getLocationOnScreen(mAt);
        int min = Math.round(MIN_DP * root.getResources().getDisplayMetrics().density);
        walk(views, root, "-@0", mAt[0], mAt[1], 1f, 1f, 1f, min, true);
        for (Seen seen : views.values()) {
            if (seen.shown && seen.read != mRead) {
                seen.shown = false;
                mSink.count(seen.shownCounter, 0);
            }
        }
        WallpaperParallax parallax = sParallax.get();
        // The picture goes left as its offset grows.
        if (parallax != null) write(mWallpaper, -parallax.offsetPx(), -parallax.offsetYPx(), 0f, 0f, 1f);
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private void walk(@NonNull Map<View, Seen> views, @NonNull View view, @NonNull String parent, float x, float y,
                      float scaleX, float scaleY, float alpha, int min, boolean isRoot) {
        if (view.getVisibility() != View.VISIBLE) return;
        float seenAlpha = alpha * view.getAlpha() * view.getTransitionAlpha();
        if (seenAlpha <= 0f) return;
        // The window's own place is known already; a view in it stands where its parent's drawing puts it.
        float atX = isRoot ? x : x + scaleX * (view.getLeft() + view.getTranslationX()
            + view.getPivotX() * (1f - view.getScaleX()));
        float atY = isRoot ? y : y + scaleY * (view.getTop() + view.getTranslationY()
            + view.getPivotY() * (1f - view.getScaleY()));
        float drawnX = scaleX * view.getScaleX();
        float drawnY = scaleY * view.getScaleY();
        String name = name(view);
        if (Math.max(view.getWidth(), view.getHeight()) >= min) {
            Seen seen = views.get(view);
            if (seen == null) views.put(view, seen = new Seen("M:" + name + "^" + parent));
            write(seen, atX, atY, drawnX * view.getWidth(), drawnY * view.getHeight(), seenAlpha);
        }
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        float insideX = atX - drawnX * group.getScrollX();
        float insideY = atY - drawnY * group.getScrollY();
        for (int i = 0; i < group.getChildCount(); i++) {
            walk(views, group.getChildAt(i), name, insideX, insideY, drawnX, drawnY, seenAlpha, min, false);
        }
    }

    private void write(@NonNull Seen seen, float x, float y, float w, float h, float alpha) {
        seen.read = mRead;
        boolean appeared = !seen.shown;
        if (appeared) {
            seen.shown = true;
            mSink.count(seen.shownCounter, 1);
        }
        put(seen, 0, Math.round(x * 10f), appeared);
        put(seen, 1, Math.round(y * 10f), appeared);
        put(seen, 2, Math.round(w * 10f), appeared);
        put(seen, 3, Math.round(h * 10f), appeared);
        put(seen, 4, Math.round(alpha * 1000f), appeared);
    }

    private void put(@NonNull Seen seen, int what, long value, boolean appeared) {
        if (!appeared && seen.last[what] == value) return;
        seen.last[what] = value;
        mSink.count(seen.counters[what], value);
    }

    /** The view's id name, else its class, with a few digits that tell two of one name apart. */
    @NonNull
    private static String name(@NonNull View view) {
        return MotionLog.surfaceName(view);
    }
}
