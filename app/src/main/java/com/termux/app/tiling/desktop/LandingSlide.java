package com.termux.app.tiling.desktop;

import android.animation.ValueAnimator;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Bays;
import com.termux.app.tiling.ScrollingLayoutPolicy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A carried window let go on a landing place (spec landing-frame "Letting go"): its frame opens
 * out of the pill at the finger into the landing frame and the other windows slide to their new
 * frames. Each frame keeps its laid-out bounds for the slide and is shown moved and cut (or grown)
 * by its drag box ({@link TilingDesktopView.WindowFrame#setDragBox}), so no content is laid out or
 * scaled and a growing window shows its own ground; the new layout is applied once, at the end,
 * and what waits on the layout (the terminals' sizes) runs after it.
 *
 * <p>Armed before the drop renders ({@link #take} records each frame the render places on the
 * page) and {@link #start}ed after it. It always ends through {@link #finish}: at the slide's end,
 * on a cancel, on a new pick-up or another render of the page, or at the backstop.
 */
final class LandingSlide {

    /** How long after its start a slide that has not ended is ended anyway, in ms. */
    static final long BACKSTOP_MS = 2 * StackMotion.MOVE_MS;

    /** What the slide needs of the view. */
    interface Host {
        /** The slide ended: the bays it held back go on and {@code after}, if any, runs. */
        void slideEnded(@NonNull LandingSlide slide, @Nullable Runnable after);
    }

    /** The page whose frames slide. */
    @NonNull final TilingDesktopView.Page page;
    private final long mCarried;
    /** The carried window's start: the pill at the finger, strip coordinates (left, top, right, bottom). */
    @NonNull private final float[] mPill;
    @NonNull private final Host mHost;

    @NonNull private final List<TilingDesktopView.WindowFrame> mFrames = new ArrayList<>();
    /** The placement each frame takes at the end; null for a frame laid out at its place already. */
    @NonNull private final List<ScrollingLayoutPolicy.Placement> mTargets = new ArrayList<>();
    /** Per frame: from and to (left, top, width, height) and where it is laid out (left, top). */
    @NonNull private final List<float[]> mRects = new ArrayList<>();

    /** The bays the page was given while the slide ran; applied when it ends. */
    @Nullable private List<Bays.Box> mBoxes;
    @Nullable private Map<Long, Integer> mBayOf;
    @Nullable private List<Bays.Edge> mEdges;
    @Nullable private Runnable mAfter;
    @Nullable private ValueAnimator mAnimator;
    private boolean mStarted;
    private boolean mEnded;

    LandingSlide(@NonNull TilingDesktopView.Page page, long carried, @NonNull float[] pill, @NonNull Host host) {
        this.page = page;
        mCarried = carried;
        mPill = pill.clone();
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
    boolean holds(@NonNull TilingDesktopView.WindowFrame frame) {
        return mFrames.contains(frame);
    }

    /**
     * The render places {@code frame} (window {@code id}) at {@code target}; {@code created} when the
     * frame is new, which stands at its place at once. A frame that keeps its place, or a new one
     * that is not the carried window, is placed as usual.
     */
    void take(@NonNull TilingDesktopView.WindowFrame frame, long id, @NonNull ScrollingLayoutPolicy.Placement target,
              boolean created) {
        int at = mFrames.indexOf(frame);
        if (at >= 0) {
            // Placed again by a second render before the start: the newest target is the end.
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
        if (carried) {
            r[0] = mPill[0];
            r[1] = mPill[1];
            r[2] = mPill[2] - mPill[0];
            r[3] = mPill[3] - mPill[1];
        } else {
            r[0] = params.leftMargin;
            r[1] = params.topMargin;
            r[2] = params.width;
            r[3] = params.height;
        }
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
        mTargets.add(created ? null : target);
        mRects.add(r);
        // The most the box grows past the laid-out bounds: how far its glass records.
        float reach = Math.max(Math.max(r[2], r[6]) - params.width, Math.max(r[3], r[7]) - params.height);
        frame.prepareDragBox(Math.round(Math.max(0f, reach)));
        frame.setBayBox(null);
        step(frame, r, 0f);
    }

    /** The page's bays as the render set them; held back so a frame on its way is not cut by its new bay. */
    void holdBays(@NonNull List<Bays.Box> boxes, @NonNull Map<Long, Integer> bayOf, @NonNull List<Bays.Edge> edges) {
        mBoxes = boxes;
        mBayOf = bayOf;
        mEdges = edges;
    }

    /** Runs {@code after} when the slide has ended and the new layout is applied; the last one given wins. */
    void runAfter(@NonNull Runnable after) {
        mAfter = after;
    }

    /** The render is done: the frames slide, and the layout is applied at the end. */
    void start() {
        if (mEnded) return;
        mStarted = true;
        if (mFrames.isEmpty()) {
            finish();
            return;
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
        page.postDelayed(this::finish, BACKSTOP_MS);
    }

    /** Ends the slide where it is going: every frame laid out at its new place, the bays and handles back. */
    void finish() {
        if (mEnded) return;
        mEnded = true;
        ValueAnimator slide = mAnimator;
        mAnimator = null;
        if (slide != null) {
            slide.removeAllListeners();
            slide.removeAllUpdateListeners();
            slide.cancel();
        }
        for (int i = 0; i < mFrames.size(); i++) {
            TilingDesktopView.WindowFrame frame = mFrames.get(i);
            ScrollingLayoutPolicy.Placement target = mTargets.get(i);
            if (target != null) frame.place(target);
            else frame.clearDragBox();
        }
        page.setHandlesShown(true);
        List<Bays.Box> boxes = mBoxes;
        Map<Long, Integer> bayOf = mBayOf;
        List<Bays.Edge> edges = mEdges;
        if (boxes != null && bayOf != null && edges != null) page.setBays(boxes, bayOf, edges);
        mHost.slideEnded(this, mAfter);
    }

    private static void step(@NonNull TilingDesktopView.WindowFrame frame, @NonNull float[] r, float t) {
        float left = r[0] + (r[4] - r[0]) * t;
        float top = r[1] + (r[5] - r[1]) * t;
        float width = r[2] + (r[6] - r[2]) * t;
        float height = r[3] + (r[7] - r[3]) * t;
        frame.setDragBox(left - r[8], top - r[9], width, height);
    }
}
