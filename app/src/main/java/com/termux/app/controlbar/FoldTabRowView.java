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
 * The folded windows' tabs as floating glass pills above the control bar ({@link FoldTabRow}).
 * Transparent between the pills, so a touch there reaches the windows below. Each pill is a view of
 * its own wearing the bar's glass (dressed by {@link ControlBar#restyle}, cut for its size); the
 * row draws their content (kind glyph, label, state badge, the attention light) over the glass and
 * a pill's tap focuses its window, "+n" opens the Workspace list. Pills are made when the tabs or
 * the row's width change, never per frame.
 */
final class FoldTabRowView extends FrameLayout {

    /** What a pill asks. */
    interface Listener {
        void onTab(long windowId);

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

    FoldTabRowView(@NonNull Context context, @NonNull BarDrawKit kit,
                   @NonNull java.util.Map<com.termux.app.tiling.WindowKind, Drawable> kindIcons,
                   @NonNull ToolDrawer tools, @NonNull Listener listener, @NonNull Runnable pillsMoved) {
        super(context);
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
        boolean moved = translationY != getTranslationY();
        super.setTranslationY(translationY);
        if (!moved) return;
        for (int i = 0; i < mPills.size(); i++) mPills.get(i).invalidate();
        invalidate();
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
        if (mColumn) mDrawer.placeColumn(mTabs, width, height, mHeightPx, mGapPx);
        else mDrawer.placeFloating(mTabs, width, mHeightPx, mGapPx);
        int slots = mDrawer.cells.size() + (mDrawer.more.isEmpty() ? 0 : 1);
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
            final int index = i;
            boolean more = index >= mDrawer.cells.size();
            if (more) {
                pill.setContentDescription(getContext().getResources().getQuantityString(
                    com.termux.R.plurals.control_bar_tabs_hidden, mDrawer.hidden, mDrawer.hidden));
                pill.target = Pill.MORE;
            } else {
                pill.setContentDescription(mDrawer.spoken(getContext(), index));
                pill.target = mDrawer.tab(index).windowId;
            }
        }
        requestLayout();
        invalidate();
    }

    /** Glass cut for the pill's size is ready after its first layout; until then a plain tint. */
    @NonNull
    private Drawable plain() {
        GradientDrawable d = new GradientDrawable();
        d.setColor(0x66000000);
        d.setCornerRadius(mHeightPx / 2f);
        return d;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (int i = 0; i < mPills.size(); i++) {
            RectF cell = i < mDrawer.cells.size() ? mDrawer.cells.get(i) : mDrawer.more;
            mPills.get(i).layout(Math.round(cell.left), Math.round(cell.top), Math.round(cell.right),
                Math.round(cell.bottom));
        }
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
        if (!mTabs.isEmpty()) mDrawer.draw(canvas);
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
            Drawable cut = glass.cut(h / 2f, pill);
            if (cut == null) continue;
            pill.setBackground(cut);
            pill.setTag(com.termux.R.id.fold_pill_size, size);
            dressed++;
        }
        return dressed;
    }
}
