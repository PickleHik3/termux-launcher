package com.termux.app.tiling.desktop;

import android.animation.ValueAnimator;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Windows;
import com.termux.app.tiling.ScrollingLayoutPolicy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A carried pane let go on a landing place (spec landing-frame "Letting go"): on the page it
 * lands on, its frame opens out of the pill at the finger into the landing frame and the other
 * panes slide to their new frames; on the page it left, the panes that close its old slot
 * slide there. Each frame keeps its laid-out bounds for the slide and is shown moved and cut (or
 * grown) by its drag box ({@link TilingDesktopView.PaneFrame#setDragBox}), so no content is laid
 * out or scaled and a growing pane shows its own ground; the new layout is applied once, at the
 * end, and what waits on the layout (the terminals' sizes) runs after every slide has ended.
 *
 * <p>Armed before the drop renders ({@link #take} records each frame the renders place on the
 * page, the drop's and the mode's exit alike) and {@link #start}ed after them. It always ends
 * through {@link #finish}: at the slide's end, on a cancel, on a new pick-up or another render of
 * the page, or at the backstop.
 */
final class LandingSlide {

    /** How long after its start a slide that has not ended is ended anyway, in ms. */
    static final long BACKSTOP_MS = 2 * StackMotion.MOVE_MS;

    /** What the slide needs of the view. */
    interface Host {
        /** The slide ended: the windows it held back are on. */
        void slideEnded(@NonNull LandingSlide slide);
    }

    /** The page whose frames slide. */
    @NonNull final TilingDesktopView.Page page;
    private final long mCarried;
    @NonNull private final Host mHost;

    @NonNull private final List<TilingDesktopView.PaneFrame> mFrames = new ArrayList<>();
    /** The placement each frame takes at the end; null for a frame laid out at its place already. */
    @NonNull private final List<ScrollingLayoutPolicy.Placement> mTargets = new ArrayList<>();
    /** Per frame: from and to (left, top, width, height) and where it is laid out (left, top). */
    @NonNull private final List<float[]> mRects = new ArrayList<>();

    /** The windows the page was given while the slide ran; applied when it ends. */
    @Nullable private List<Windows.Box> mBoxes;
    @Nullable private Map<Long, Integer> mWindowOf;
    @Nullable private List<Windows.Edge> mEdges;
    private float mEdgeScaleY = 1f;
    @Nullable private ValueAnimator mAnimator;
    /** The carried pane's frame among {@link #mFrames}, once a render placed it. */
    @Nullable private TilingDesktopView.PaneFrame mCarriedFrame;
    /** The backstop's callback, kept so a normal end can take it off the page. */
    @NonNull private final Runnable mBackstop = this::finish;
    private boolean mStarted;
    private boolean mEnded;

    LandingSlide(@NonNull TilingDesktopView.Page page, long carried, @NonNull Host host) {
        this.page = page;
        mCarried = carried;
        mHost = host;
    }

    /** Whether the slide still records what the render places: armed and not yet started. */
    boolean recording() {
        return !mStarted && !mEnded;
    }

    boolean ended() {
        return mEnded;
    }

    /** Whether {@code frame} slides. */
    boolean holds(@NonNull TilingDesktopView.PaneFrame frame) {
        return mFrames.contains(frame);
    }

    /**
     * The render places {@code frame} (pane {@code id}) at {@code target}; {@code created} when the
     * frame is new, which stands at its place at once. A frame that keeps its place, or a new one
     * that is not the carried pane, is placed as usual.
     */
    void take(@NonNull TilingDesktopView.PaneFrame frame, long id, @NonNull ScrollingLayoutPolicy.Placement target,
              boolean created) {
        int at = mFrames.indexOf(frame);
        if (at >= 0) {
            // Placed again by a later render before the start (the mode's exit): the newest target is the end.
            float[] r = mRects.get(at);
            r[4] = target.left;
            r[5] = target.top;
            r[6] = target.right - target.left;
            r[7] = target.bottom - target.top;
            if (mTargets.get(at) != null) mTargets.set(at, target);
            else frame.place(target);
            return;
        }
        boolean carried = id == mCarried;
        if (created) frame.place(target);
        ViewGroup.LayoutParams lp = frame.getLayoutParams();
        if (!(lp instanceof android.widget.FrameLayout.LayoutParams) || (created && !carried)) {
            if (!created) frame.place(target);
            return;
        }
        android.widget.FrameLayout.LayoutParams params = (android.widget.FrameLayout.LayoutParams) lp;
        float[] r = new float[10];
        // The carried pane starts where it is laid out until start() gives it the pill.
        r[0] = params.leftMargin;
        r[1] = params.topMargin;
        r[2] = params.width;
        r[3] = params.height;
        r[4] = target.left;
        r[5] = target.top;
        r[6] = target.right - target.left;
        r[7] = target.bottom - target.top;
        r[8] = params.leftMargin;
        r[9] = params.topMargin;
        if (!carried && Math.abs(r[0] - r[4]) < 0.5f && Math.abs(r[1] - r[5]) < 0.5f && Math.abs(r[2] - r[6]) < 0.5f
            && Math.abs(r[3] - r[7]) < 0.5f) {
            frame.place(target);
            return;
        }
        mFrames.add(frame);
        if (carried) mCarriedFrame = frame;
        mTargets.add(created ? null : target);
        mRects.add(r);
        prepare(frame, r);
        frame.setWindowBox(null);
        step(frame, r, 0f);
    }

    /** The most {@code frame}'s box grows past its laid-out bounds on the way: how far its glass records. */
    private static void prepare(@NonNull TilingDesktopView.PaneFrame frame, @NonNull float[] r) {
        ViewGroup.LayoutParams lp = frame.getLayoutParams();
        float reach = Math.max(Math.max(r[2], r[6]) - lp.width, Math.max(r[3], r[7]) - lp.height);
        frame.prepareDragBox(Math.round(Math.max(0f, reach)));
    }

    /** {@code frame} is taken over by something that moves it itself (a keyboard cover): it stands at its end at once. */
    void release(@NonNull TilingDesktopView.PaneFrame frame) {
        int at = mFrames.indexOf(frame);
        if (at < 0) return;
        ScrollingLayoutPolicy.Placement target = mTargets.get(at);
        mFrames.remove(at);
        mTargets.remove(at);
        mRects.remove(at);
        if (frame == mCarriedFrame) mCarriedFrame = null;
        if (target != null) frame.place(target);
        else frame.clearDragBox();
    }

    /** The page's windows as the render set them; held back so a frame on its way is not cut by its new window. */
    void holdWindows(@NonNull List<Windows.Box> boxes, @NonNull Map<Long, Integer> windowOf,
                     @NonNull List<Windows.Edge> edges, float edgeScaleY) {
        mBoxes = boxes;
        mWindowOf = windowOf;
        mEdges = edges;
        mEdgeScaleY = edgeScaleY;
    }

    /**
     * The renders are done: the frames slide, the carried pane's from {@code pill} (strip
     * coordinates, left, top, right, bottom; null keeps where it was laid out), and the layout is
     * applied at the end.
     */
    void start(@Nullable float[] pill) {
        if (mEnded) return;
        mStarted = true;
        if (mFrames.isEmpty()) {
            finish();
            return;
        }
        TilingDesktopView.PaneFrame carried = mCarriedFrame;
        int at = carried == null ? -1 : mFrames.indexOf(carried);
        if (pill != null && at >= 0) {
            float[] r = mRects.get(at);
            r[0] = pill[0];
            r[1] = pill[1];
            r[2] = pill[2] - pill[0];
            r[3] = pill[3] - pill[1];
            prepare(carried, r);
            step(carried, r, 0f);
        }
        page.setHandlesShown(false);
        ValueAnimator slide = ValueAnimator.ofFloat(0f, 1f);
        slide.setDuration(StackMotion.MOVE_MS);
        slide.setInterpolator(new PathInterpolator(StackMotion.EASE[0], StackMotion.EASE[1], StackMotion.EASE[2],
            StackMotion.EASE[3]));
        slide.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            for (int i = 0; i < mFrames.size(); i++) step(mFrames.get(i), mRects.get(i), t);
        });
        slide.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                finish();
            }
        });
        mAnimator = slide;
        slide.start();
        page.postDelayed(mBackstop, BACKSTOP_MS);
    }

    /** Ends the slide where it is going: every frame laid out at its new place, the windows and handles back. */
    void finish() {
        if (mEnded) return;
        mEnded = true;
        page.removeCallbacks(mBackstop);
        ValueAnimator slide = mAnimator;
        mAnimator = null;
        if (slide != null) {
            slide.removeAllListeners();
            slide.removeAllUpdateListeners();
            slide.cancel();
        }
        for (int i = 0; i < mFrames.size(); i++) {
            TilingDesktopView.PaneFrame frame = mFrames.get(i);
            ScrollingLayoutPolicy.Placement target = mTargets.get(i);
            if (target != null) frame.place(target);
            else frame.clearDragBox();
        }
        page.setHandlesShown(true);
        List<Windows.Box> boxes = mBoxes;
        Map<Long, Integer> windowOf = mWindowOf;
        List<Windows.Edge> edges = mEdges;
        if (boxes != null && windowOf != null && edges != null) page.setWindows(boxes, windowOf, edges, mEdgeScaleY);
        mHost.slideEnded(this);
    }

    /** The carried pane's frame on its way, strip coordinates (left, top, right, bottom), into {@code out}; for tests. */
    boolean carriedBox(@NonNull float[] out, float t) {
        for (int i = 0; i < mFrames.size(); i++) {
            if (mFrames.get(i) != mCarriedFrame) continue;
            float[] r = mRects.get(i);
            out[0] = r[0] + (r[4] - r[0]) * t;
            out[1] = r[1] + (r[5] - r[1]) * t;
            out[2] = out[0] + r[2] + (r[6] - r[2]) * t;
            out[3] = out[1] + r[3] + (r[7] - r[3]) * t;
            return true;
        }
        return false;
    }

    /** How many frames slide; for tests. */
    int sliding() {
        return mFrames.size();
    }

    private static void step(@NonNull TilingDesktopView.PaneFrame frame, @NonNull float[] r, float t) {
        float left = r[0] + (r[4] - r[0]) * t;
        float top = r[1] + (r[5] - r[1]) * t;
        float width = r[2] + (r[6] - r[2]) * t;
        float height = r[3] + (r[7] - r[3]) * t;
        frame.setDragBox(left - r[8], top - r[9], width, height);
    }
}
