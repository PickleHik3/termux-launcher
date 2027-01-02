package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The folded panes' tabs as floating glass capsules above the control bar ({@link FoldTabRow}).
 * Transparent between the pills, so a touch there reaches the windows below. Each pill is a view of
 * its own wearing the bar's glass (dressed by {@link ControlBar#restyle}, cut for its size); the
 * row draws their content (kind glyph, label, state badge, the attention light) over the glass and
 * a pill's tap focuses its window, "+n" opens Overview. Pills are made when the tabs or
 * the row's width change, never per frame.
 */
final class FoldTabRowView extends FrameLayout {

    /** What a pill asks. */
    interface Listener {
        void onTab(long paneId);

        void onMore();
    }

    /** A pill: what it targets now, and what it targeted when the finger went down. */
    private static final class Pill extends View {
        static final long MORE = Long.MIN_VALUE;
        long target = MORE;
        long pressed;
        boolean hasPressed;

        Pill(Context context) {
            super(context);
        }

        @Override
        public boolean onTouchEvent(android.view.MotionEvent event) {
            int action = event.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                pressed = target;
                hasPressed = true;
            } else if (action == android.view.MotionEvent.ACTION_CANCEL) {
                // A cancelled touch leaves nothing to compare a later (assistive) click with.
                hasPressed = false;
            }
            return super.onTouchEvent(event);
        }

        /** Whether a click now still means the pill it went down on (a click without touch always does). */
        boolean consumeStillTarget() {
            boolean same = !hasPressed || pressed == target;
            hasPressed = false;
            return same;
        }
    }

    @NonNull private final FoldTabDrawer mDrawer;
    @NonNull private final Listener mListener;
    @NonNull private final Runnable mPillsMoved;
    @NonNull private final List<View> mPills = new ArrayList<>();
    @NonNull private List<ControlBarFront.FoldTab> mTabs = new ArrayList<>();
    private float mHeightPx;
    private float mGapPx;
    private int mPlacedWidth = -1;
    private int mPlacedHeight = -1;
    /** Beside a rail the pills stand in a column; false in a row above the bar. */
    private boolean mColumn;
    private boolean mDressAsked;
    private final float mDensity;
    @NonNull private final Runnable mRebuild = this::rebuild;
    /** The panes' corner radius the capsules follow, px; negative until the bar gives it. */
    private float mPaneCornerPx = -1f;
    /** The bar's ride (its translation), and the arrival's rise under it. */
    private float mRideY;
    private float mRiseY;
    @Nullable private android.animation.ValueAnimator mArrival;
    /** Whether the capsules are on their way out: they draw until {@link #leave}'s end runs. */
    private boolean mLeaving;

    @NonNull private final BarDrawKit mKit;

    FoldTabRowView(@NonNull Context context, @NonNull BarDrawKit kit,
                   @NonNull java.util.Map<com.termux.app.tiling.PaneKind, Drawable> kindIcons,
                   @NonNull ToolDrawer tools, @NonNull Listener listener, @NonNull Runnable pillsMoved) {
        super(context);
        mKit = kit;
        mDrawer = new FoldTabDrawer(this, kit, kindIcons, tools);
        mListener = listener;
        mPillsMoved = pillsMoved;
        mDensity = context.getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClipChildren(false);
        setVisibility(GONE);
    }

    /**
     * The row rides with the bar (its translation changed): stored-wallpaper glass crops the
     * wallpaper where it was cut, and a transform alone redraws nothing, so each pill's
     * background is drawn again (not cut again).
     */
    @Override
    public void setTranslationY(float translationY) {
        mRideY = translationY;
        applyY();
    }

    private void applyY() {
        float y = mRideY + mRiseY;
        boolean moved = y != getTranslationY();
        super.setTranslationY(y);
        if (moved) redrawPills();
    }

    @Override
    public void setTranslationX(float translationX) {
        boolean moved = translationX != getTranslationX();
        super.setTranslationX(translationX);
        if (moved) redrawPills();
    }

    /** Their glass shows what is behind where they stand: a move alone redraws nothing. */
    private void redrawPills() {
        for (int i = 0; i < mPills.size(); i++) mPills.get(i).invalidate();
        invalidate();
    }

    /** The panes' corner radius, px: the capsules' corners follow it ({@link FoldTabRow#cornerPx}). */
    void setPaneCornerPx(float radiusPx) {
        if (radiusPx == mPaneCornerPx) return;
        mPaneCornerPx = radiusPx;
        // Every capsule is cut again for its new corner, whatever its size.
        for (View pill : mPills) pill.setTag(com.termux.R.id.fold_pill_size, null);
        mPlacedWidth = -1;
        mPlacedHeight = -1;
        removeCallbacks(mRebuild);
        if (getWidth() > 0 && !mTabs.isEmpty()) {
            rebuild();
            askDress();
        }
    }

    /** The capsules' corner radius for pills {@code heightPx} tall: the panes', at most half the height. */
    private float cornerFor(float heightPx) {
        return FoldTabRow.cornerPx(mPaneCornerPx < 0f ? heightPx / 2f : mPaneCornerPx, heightPx);
    }

    /** Whether the capsules are fading out ({@link #leave}). */
    boolean leaving() {
        return mLeaving;
    }

    /** Whether the capsules are still arriving (fading in, rising). */
    boolean arriving() {
        return mArrival != null && !mLeaving;
    }

    /**
     * The capsules arrive (a first split): they fade in and rise {@link FoldTabRow#RISE_DP} from
     * the Dock over {@link FoldTabRow#ARRIVE_MS}, once; at once with motion off.
     */
    void arrive() {
        settleArrival();
        mLeaving = false;
        long ms = arrivalMs();
        if (ms <= 0L) {
            setAlpha(1f);
            mRiseY = 0f;
            applyY();
            return;
        }
        run(0f, 1f, ms, null);
    }

    /**
     * The capsules leave (back to one pane): they fade out and sink towards the Dock the same way,
     * then {@code done} runs; at once with motion off.
     */
    void leave(@NonNull Runnable done) {
        if (mLeaving) return;
        settleArrival();
        long ms = arrivalMs();
        if (ms <= 0L || getVisibility() != VISIBLE) {
            done.run();
            return;
        }
        mLeaving = true;
        run(1f, 0f, ms, () -> {
            mLeaving = false;
            done.run();
            setAlpha(1f);
            mRiseY = 0f;
            applyY();
        });
    }

    /** Folded again while leaving: the leave is cut short and the capsules stand. A running arrival goes on. */
    void stay() {
        if (!mLeaving) return;
        settle();
    }

    /** Any motion ends where it would: full, at rest. */
    void settle() {
        if (!mLeaving && mArrival == null) return;
        mLeaving = false;
        settleArrival();
        setAlpha(1f);
        mRiseY = 0f;
        applyY();
    }

    private void run(float from, float to, long ms, @Nullable Runnable end) {
        float rise = FoldTabRow.RISE_DP * mDensity;
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(from, to);
        a.setDuration(ms);
        a.setInterpolator(new android.view.animation.DecelerateInterpolator());
        a.addUpdateListener(anim -> {
            float t = (float) anim.getAnimatedValue();
            setAlpha(t);
            mRiseY = (1f - t) * rise;
            applyY();
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean mCancelled;

            @Override public void onAnimationCancel(android.animation.Animator animation) {
                mCancelled = true;
            }

            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (mArrival == animation) mArrival = null;
                if (!mCancelled && end != null) end.run();
            }
        });
        mArrival = a;
        a.start();
    }

    private void settleArrival() {
        android.animation.ValueAnimator a = mArrival;
        mArrival = null;
        if (a != null) a.cancel();
    }

    /** The arrival's length at the system's animation speed; 0 with motion reduced or off. */
    private long arrivalMs() {
        Context context = getContext();
        float speed = com.termux.app.AnimationSpeed.multiplier(context);
        if (!android.animation.ValueAnimator.areAnimatorsEnabled() || com.termux.app.ReducedMotion.isEnabled(context)
            || speed <= 0f || !isShown()) {
            return 0L;
        }
        return com.termux.app.AnimationSpeed.scaleDuration(speed, FoldTabRow.ARRIVE_MS);
    }

    @Override
    protected void onDetachedFromWindow() {
        settleArrival();
        super.onDetachedFromWindow();
    }

    /** The pills' views, for the bar to dress with glass. */
    @NonNull
    List<View> pills() {
        return mPills;
    }

    /** The tabs to show with pills {@code heightPx} tall and {@code gapPx} apart in a row; none hides the row. */
    void setTabs(@NonNull List<ControlBarFront.FoldTab> tabs, float heightPx, float gapPx) {
        setTabs(tabs, heightPx, gapPx, false);
    }

    /** As {@link #setTabs(List, float, float)}, in a column beside a rail when {@code column}. */
    void setTabs(@NonNull List<ControlBarFront.FoldTab> tabs, float heightPx, float gapPx, boolean column) {
        boolean same = tabs.equals(mTabs) && heightPx == mHeightPx && gapPx == mGapPx && column == mColumn;
        mTabs = new ArrayList<>(tabs);
        mHeightPx = heightPx;
        mGapPx = gapPx;
        mColumn = column;
        if (same) return;
        if (mTabs.isEmpty()) {
            mDrawer.clear();
            removeAllViews();
            mPills.clear();
            mPlacedWidth = -1;
            mPlacedHeight = -1;
            return;
        }
        mPlacedWidth = -1;
        mPlacedHeight = -1;
        removeCallbacks(mRebuild);
        if (getWidth() > 0) rebuild();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        // Placed after this pass: a layout never asks for another from inside itself.
        if ((w != mPlacedWidth || (mColumn && h != mPlacedHeight)) && !mTabs.isEmpty()) post(mRebuild);
    }

    /** Makes the pills for the tabs at the width now (after a size change, off the layout pass). */
    void rebuild() {
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || mTabs.isEmpty() || (width == mPlacedWidth && (!mColumn || height == mPlacedHeight))) return;
        if (mColumn && height <= 0) return;
        mPlacedWidth = width;
        mPlacedHeight = height;
        if (mColumn) mDrawer.placeColumn(mTabs, width, height, mHeightPx, mGapPx, mPaneCornerPx);
        else mDrawer.placeFloating(mTabs, width, mHeightPx, mGapPx, cornerFor(mHeightPx));
        int ahead = mDrawer.moreBefore.isEmpty() ? 0 : 1;
        int slots = ahead + mDrawer.cells.size() + (mDrawer.more.isEmpty() ? 0 : 1);
        while (mPills.size() > slots) {
            View gone = mPills.remove(mPills.size() - 1);
            removeView(gone);
        }
        while (mPills.size() < slots) {
            final Pill pill = new Pill(getContext());
            pill.setOnClickListener(v -> {
                if (!pill.consumeStillTarget()) return;
                if (pill.target == Pill.MORE) mListener.onMore();
                else mListener.onTab(pill.target);
            });
            pill.setClickable(true);
            pill.setBackground(plain());
            pill.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (r - l != or - ol || b - t != ob - ot) askDress();
            });
            addView(pill, new LayoutParams(0, 0));
            mPills.add(pill);
        }
        for (int i = 0; i < slots; i++) {
            Pill pill = (Pill) mPills.get(i);
            final int index = i - ahead;
            boolean more = index < 0 || index >= mDrawer.cells.size();
            if (more) {
                int count = index < 0 ? mDrawer.hiddenBefore : mDrawer.hidden;
                pill.setContentDescription(getContext().getResources().getQuantityString(
                    com.termux.R.plurals.control_bar_tabs_hidden, count, count));
                pill.target = Pill.MORE;
            } else {
                pill.setContentDescription(mDrawer.spoken(getContext(), index));
                pill.target = mDrawer.tab(index).paneId;
            }
        }
        requestLayout();
        invalidate();
    }

    /** Glass cut for the pill's size is ready after its first layout; until then a plain tint its words read on. */
    @NonNull
    private Drawable plain() {
        GradientDrawable d = new GradientDrawable() {
            private int mTint;

            @Override
            public void draw(@NonNull Canvas canvas) {
                // The bar is told its ink after the first pills are made.
                int tint = androidx.core.graphics.ColorUtils.calculateLuminance(mKit.ownInk) < 0.5d
                    ? 0x66FFFFFF : 0x66000000;
                if (tint != mTint) setColor(mTint = tint);
                super.draw(canvas);
            }
        };
        d.setCornerRadius(cornerFor(mHeightPx));
        return d;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int ahead = mDrawer.moreBefore.isEmpty() ? 0 : 1;
        for (int i = 0; i < mPills.size(); i++) {
            int index = i - ahead;
            RectF cell = index < 0 ? mDrawer.moreBefore
                : index < mDrawer.cells.size() ? mDrawer.cells.get(index) : mDrawer.more;
            mPills.get(i).layout(Math.round(cell.left), Math.round(cell.top), Math.round(cell.right),
                Math.round(cell.bottom));
        }
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        // As the phone turns, the pills are placed anew only after the pass that turned the row into
        // a column: until then they are the old shape's, and reached across the rail.
        if (mPlacedWidth >= 0 && mPlacedWidth != getWidth()) return;
        super.dispatchDraw(canvas);
        if (mTabs.isEmpty()) return;
        // The bar may draw after its pills in this frame: the ink they share is made for it here too.
        mKit.followCase();
        mDrawer.draw(canvas);
    }

    /** One ask per layout pass, however many pills took a new size. */
    private void askDress() {
        if (mDressAsked) return;
        mDressAsked = true;
        post(() -> {
            mDressAsked = false;
            mPillsMoved.run();
        });
    }

    /** Cuts glass for a pill of a given radius and anchor. */
    interface Glass {
        @Nullable Drawable cut(float radiusPx, @NonNull View pill);
    }

    /**
     * Dresses the pills in {@code glass}: those whose size changed since they were dressed (all of
     * them with {@code all}); returns how many it dressed.
     */
    int dressPills(@NonNull Glass glass, boolean all) {
        int dressed = 0;
        for (View pill : mPills) {
            int w = pill.getWidth();
            int h = pill.getHeight();
            if (w <= 0 || h <= 0) continue;
            Object last = pill.getTag(com.termux.R.id.fold_pill_size);
            int size = w * 31 + h;
            if (!all && last instanceof Integer && (Integer) last == size) continue;
            Drawable cut = glass.cut(mDrawer.corner(), pill);
            if (cut == null) continue;
            pill.setBackground(cut);
            pill.setTag(com.termux.R.id.fold_pill_size, size);
            dressed++;
        }
        return dressed;
    }
}
