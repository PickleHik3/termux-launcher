package com.termux.app.tiling.desktop;

import android.animation.ValueAnimator;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Windows;
import com.termux.app.tiling.ScrollingLayoutPolicy;

import java.util.ArrayList;
import java.util.HashMap;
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

    /**
     * The backstop for a slide played at {@code scale} of its speed (Animator duration scale): a
     * slowed slide runs its whole length rather than being cut at the unscaled backstop, and no
     * motion (scale 0) still ends at once through the animator.
     */
    static long backstopMs(float scale) {
        return Math.round(BACKSTOP_MS * Math.max(1f, scale));
    }

    private static float animatorScale() {
        return android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
            ? ValueAnimator.getDurationScale() : 1f;
    }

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

    /**
     * A window turning bare or split (spec bare-single-window "Motion"): the frames slide as a
     * drop's do, an opened pane out of the edge it shares, each frame's bare look and its text
     * held where they stood until the single layout at the end ({@link #holdBare}).
     */
    private final boolean mSplit;
    /** Per frame held: what {@link TilingDesktopView.PaneFrame#setBare} takes at the end. */
    @NonNull private final Map<TilingDesktopView.PaneFrame, Runnable> mBareAtEnd = new HashMap<>();

    LandingSlide(@NonNull TilingDesktopView.Page page, long carried, @NonNull Host host) {
        this(page, carried, host, false);
    }

    LandingSlide(@NonNull TilingDesktopView.Page page, long carried, @NonNull Host host, boolean split) {
        this(page, carried, host, split, null);
    }

    /**
     * {@code from}: where a split slide turned back mid-way left each frame ({@link #boxesNow}), so
     * this one goes on from there; null starts every frame where it is laid out.
     */
    LandingSlide(@NonNull TilingDesktopView.Page page, long carried, @NonNull Host host, boolean split,
                 @Nullable Map<TilingDesktopView.PaneFrame, float[]> from) {
        this.page = page;
        mCarried = carried;
        mHost = host;
        mSplit = split;
        mFrom = from;
    }

    /** {@link #LandingSlide(TilingDesktopView.Page, long, Host, boolean, Map)}'s {@code from}. */
    @Nullable private final Map<TilingDesktopView.PaneFrame, float[]> mFrom;
    /** How far the slide has gone, 0..1, as last stepped. */
    private float mT;

    /**
     * Each sliding frame's box as it stands now (left, top, width, height, on the page) and its
     * text's shift (x, y), into {@code into}: what a slide that turns this one back starts from.
     */
    void boxesNow(@NonNull Map<TilingDesktopView.PaneFrame, float[]> into) {
        for (int i = 0; i < mFrames.size(); i++) {
            TilingDesktopView.PaneFrame frame = mFrames.get(i);
            float[] r = mRects.get(i);
            float left = r[0] + (r[4] - r[0]) * mT;
            float top = r[1] + (r[5] - r[1]) * mT;
            float[] shift = new float[2];
            frame.contentShift(shift);
            into.put(frame, new float[] {left, top, r[2] + (r[6] - r[2]) * mT, r[3] + (r[7] - r[3]) * mT,
                shift[0], shift[1]});
        }
    }

    /**
     * Turned back by the next split slide on the page: stops where it stands, every frame left in
     * its box, laid out as it was and wearing its look; the next slide takes them from there, and
     * the next render asks for each frame's look again.
     */
    void interrupt() {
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
        mBareAtEnd.clear();
    }

    /** Whether this slide moves a window turning bare or split, not a drop. */
    boolean split() {
        return mSplit;
    }

    /**
     * Whether {@code frame}'s change of look waits for the end: it slides as a split. {@code
     * apply} is run then, after the frame is laid out at its new place.
     */
    boolean holdBare(@NonNull TilingDesktopView.PaneFrame frame, @NonNull Runnable apply) {
        if (!mSplit || mEnded || !mFrames.contains(frame)) return false;
        mBareAtEnd.put(frame, apply);
        return true;
    }

    /**
     * The opened pane's box at the start: none wide or tall, on the edge its place shares with
     * {@code other}'s (below it, a line along its top; beside it, one down its left; else its middle).
     */
    @NonNull
    static float[] openingFrom(@NonNull float[] place, @NonNull float[] other) {
        float left = place[0];
        float top = place[1];
        float right = place[2];
        float bottom = place[3];
        if (top >= other[3] - 1f) return new float[] {left, top, right, top};
        if (bottom <= other[1] + 1f) return new float[] {left, bottom, right, bottom};
        if (left >= other[2] - 1f) return new float[] {left, top, left, bottom};
        if (right <= other[0] + 1f) return new float[] {right, top, right, bottom};
        float x = (left + right) / 2f;
        float y = (top + bottom) / 2f;
        return new float[] {x, y, x, y};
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
        float[] r = new float[12];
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
        // Turned back mid-way: from where the last slide left it, its text where it stood.
        float[] from = mFrom == null ? null : mFrom.get(frame);
        if (from != null) {
            r[0] = from[0];
            r[1] = from[1];
            r[2] = from[2];
            r[3] = from[3];
            r[10] = from[4];
            r[11] = from[5];
        }
        if (!carried && Math.abs(r[0] - r[4]) < 0.5f && Math.abs(r[1] - r[5]) < 0.5f && Math.abs(r[2] - r[6]) < 0.5f
            && Math.abs(r[3] - r[7]) < 0.5f) {
            frame.place(target);
            if (from != null) frame.setContentShift(0f, 0f);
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
        if (mSplit) frame.setContentShift(0f, 0f);
        Runnable bare = mBareAtEnd.remove(frame);
        if (bare != null) bare.run();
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
        // A frame the last slide left in a box that this one does not move stands at its place now.
        if (mFrom != null) {
            for (TilingDesktopView.PaneFrame frame : mFrom.keySet()) {
                if (mFrames.contains(frame)) continue;
                frame.clearDragBox();
                frame.setContentShift(0f, 0f);
            }
        }
        if (mFrames.isEmpty()) {
            finish();
            return;
        }
        TilingDesktopView.PaneFrame carried = mCarriedFrame;
        int at = carried == null ? -1 : mFrames.indexOf(carried);
        if (mSplit && at >= 0) pill = openingFrom(target(at), otherTarget(at));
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
        page.postDelayed(mBackstop, backstopMs(animatorScale()));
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
            if (mSplit) frame.setContentShift(0f, 0f);
            Runnable bare = mBareAtEnd.remove(frame);
            if (bare != null) bare.run();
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

    /** Frame {@code at}'s end place, strip coordinates (left, top, right, bottom). */
    @NonNull
    private float[] target(int at) {
        float[] r = mRects.get(at);
        return new float[] {r[4], r[5], r[4] + r[6], r[5] + r[7]};
    }

    /** The end place of the first frame other than {@code at}; {@code at}'s own when it slides alone. */
    @NonNull
    private float[] otherTarget(int at) {
        for (int i = 0; i < mFrames.size(); i++) if (i != at) return target(i);
        return target(at);
    }

    private void step(@NonNull TilingDesktopView.PaneFrame frame, @NonNull float[] r, float t) {
        mT = t;
        float left = r[0] + (r[4] - r[0]) * t;
        float top = r[1] + (r[5] - r[1]) * t;
        float width = r[2] + (r[6] - r[2]) * t;
        float height = r[3] + (r[7] - r[3]) * t;
        frame.setDragBox(left - r[8], top - r[9], width, height);
        // A split holds the text where it stood while the window forms round it. A frame still
        // bare does not: its pane draws its glass, and held back it would leave the box's edge bare.
        if (mSplit && frame != mCarriedFrame && !frame.bare()) {
            frame.setContentShift(r[0] - left + r[10], r[1] - top + r[11]);
        }
    }
}
