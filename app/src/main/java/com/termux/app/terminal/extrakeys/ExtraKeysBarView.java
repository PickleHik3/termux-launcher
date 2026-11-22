package com.termux.app.terminal.extrakeys;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.extrakeys.ExtraKeysClient;
import com.termux.shared.termux.extrakeys.ExtraKeysInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The extra-keys bar: the key pages and an optional text input page last, side by side. A sideways
 * drag moves them with {@code translationX}; the page lands in 160 ms and the bar's height follows
 * from the page it lands on, as one geometry step per flip rather than a layout per frame.
 *
 * <p>The bar never reads screen or dock geometry: its own height comes from its layout params and
 * each page is laid out at its rows' height, anchored to one edge.
 */
public final class ExtraKeysBarView extends android.view.ViewGroup {

    /** Page changes the activity answers. */
    public interface Listener {
        /** A page has landed. Called once per landing on a page other than the one before. */
        void onPageSelected(int page);

        /**
         * The committed page changed and with it the rows the bar stands for ({@link
         * #committedRows()}). The activity runs its geometry pass once here.
         */
        void onCommittedHeightChanged();

        /**
         * The text input field held focus while it was not the page in front (a restored state, a
         * race) and the bar took it away; the activity hands focus back to the terminal and
         * dismisses the keyboard the field asked for.
         */
        default void onTextInputFocusReleased() {
        }
    }

    /** Dresses a page the bar has just built. */
    public interface PageStyler {
        void style(@NonNull ExtraKeysPageView page, int index);
    }

    private static final float DOT_RADIUS_DP = 1.6f;
    private static final float DOT_GAP_DP = 5f;
    private static final float DOT_FROM_BOTTOM_DP = 2.6f;
    private static final int DOT_ALPHA_CURRENT = 150;
    private static final int DOT_ALPHA_OTHER = 55;

    private final float mDensity;
    private final int mTouchSlop;
    private final List<ExtraKeysPageView> mKeyPages = new ArrayList<>();
    @Nullable private View mTextInput;
    /** The field in the text input page that takes focus, or the page itself when it has none. */
    @Nullable private View mTextInputFocusTarget;
    private int[] mKeyPageRows = new int[0];
    @Nullable private PageStyler mPageStyler;
    @Nullable private Listener mListener;
    @Nullable private ExtraKeysClient mClient;
    @NonNull private ExtraKeyModifiers mModifiers = new ExtraKeyModifiers();

    private int mBaseRowPx;
    private float mScale = 1f;
    private int mAnchorEdge = Gravity.BOTTOM;

    /** The page the bar shows, and the page whose rows the bar's height stands for. */
    private int mCurrent;
    private int mCommitted;

    /** Where the pages are, in pixels: page i is at {@code i * width - mOffsetPx}. */
    private float mOffsetPx;

    private float mDownX;
    private float mDownY;
    private boolean mDragging;
    private final ValueAnimator mSlide = new ValueAnimator();
    private int mSlideTarget;

    private final ValueAnimator mConceal = new ValueAnimator();
    private ExtraKeysBarHeight.Step mStep = ExtraKeysBarHeight.Step.NONE;
    private int mStepFromPx;
    private int mStepToPx;
    private int mConcealPx;
    private int mPendingCommit = -1;

    /** While a morph to a shorter set plays, the rows and scale the bar's height still stands for. */
    private boolean mHold;
    private int mHeldRows;
    private float mHeldScale = 1f;

    private final Paint mDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /**
     * The arriving page's key row while the wall slides toward a page with another key set
     * ({@link #beginRide}); null while none rides. It stands beside the bar's pages, takes no key
     * actions (no client, modifiers of its own), and becomes the first key page when the set it
     * shows is applied as {@link Transition#CARRIED}.
     */
    @Nullable private ExtraKeysPageView mRide;
    private int mRideRows;
    private float mRideScale = 1f;
    /** The leaving row's pose while a row rides: added to every page's place, and its alpha. */
    private float mRideLeavingTx;
    private float mRideLeavingAlpha = 1f;
    /** What the riding row's modifier keys show and change: never the bar's own. */
    private final ExtraKeyModifiers mRideModifiers = new ExtraKeyModifiers();

    public ExtraKeysBarView(@NonNull Context context) {
        this(context, null);
    }

    public ExtraKeysBarView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mDensity = context.getResources().getDisplayMetrics().density;
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mDotPaint.setStyle(Paint.Style.FILL);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setClipChildren(true);

        mSlide.setFloatValues(0f, 1f);
        mSlide.setDuration(ExtraKeyGesturePolicy.SLIDE_MS);
        mSlide.setInterpolator(new DecelerateInterpolator());
        mSlide.addUpdateListener(a -> {
            float t = (Float) a.getAnimatedValue();
            mOffsetPx = mSlideFromPx + (mSlideToPx - mSlideFromPx) * t;
            applyOffsets();
        });
        mSlide.addListener(new AnimatorListenerAdapter() {
            private boolean mCancelled;

            @Override
            public void onAnimationStart(Animator animation) {
                mCancelled = false;
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                mCancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (mCancelled) return;
                mOffsetPx = mSlideToPx;
                applyOffsets();
                land(mSlideTarget);
            }
        });

        mConceal.setFloatValues(0f, 1f);
        mConceal.setDuration(ExtraKeysBarHeight.HEIGHT_MS);
        mConceal.setInterpolator(new DecelerateInterpolator());
        mConceal.addUpdateListener(a -> {
            mConcealPx = ExtraKeysBarHeight.concealedPx(mStep, mStepFromPx, mStepToPx,
                (Float) a.getAnimatedValue());
            invalidate();
        });
        mConceal.addListener(new AnimatorListenerAdapter() {
            private boolean mCancelled;

            @Override
            public void onAnimationStart(Animator animation) {
                mCancelled = false;
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                mCancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (mCancelled) return;
                finishHeightStep();
            }
        });
    }

    private float mSlideFromPx;
    private float mSlideToPx;
    /** The width the offset was last derived for. */
    private int mLaidWidth;

    // ---- Content.

    public void setPageStyler(@Nullable PageStyler styler) {
        mPageStyler = styler;
        if (styler == null) return;
        for (int i = 0; i < mKeyPages.size(); i++) styler.style(mKeyPages.get(i), i);
    }

    public void setListener(@Nullable Listener listener) {
        mListener = listener;
    }

    public void setClient(@Nullable ExtraKeysClient client) {
        mClient = client;
        for (int i = 0; i < mKeyPages.size(); i++) mKeyPages.get(i).setClient(client);
    }

    public void setModifiers(@NonNull ExtraKeyModifiers modifiers) {
        mModifiers = modifiers;
        for (int i = 0; i < mKeyPages.size(); i++) mKeyPages.get(i).setModifiers(modifiers);
    }

    @NonNull
    public ExtraKeyModifiers getModifiers() {
        return mModifiers;
    }

    /** How a new key set replaces the one on show. */
    public enum Transition {
        /** The page in front stays (clamped); the text input page stays the text input page. */
        RELOAD,
        /** The first key page comes to the front, unless the text input page was in front. */
        SWAP,
        /** Like {@link #SWAP}, with the front page's keys gliding to the new set where it can show. */
        MORPH,
        /**
         * The set already came in with a page slide ({@link #beginRide}): the row that rode in
         * becomes the first key page as it stands, and nothing plays. Without a riding row, a
         * {@link #SWAP}.
         */
        CARRIED
    }

    /** Builds or rebuilds one page per entry; an empty or null array leaves no key pages. */
    public void setKeySet(@Nullable ExtraKeysInfo[] pages) {
        setKeySet(pages, mScale, Transition.RELOAD);
    }

    /**
     * Replaces the key set. {@code scale} is the row scale from here on. A {@link Transition#MORPH}
     * that cannot be shown (bar not laid out, attached or shown, or no key page in front) is a
     * {@link Transition#SWAP}.
     */
    public void setKeySet(@Nullable ExtraKeysInfo[] pages, float scale, @NonNull Transition transition) {
        endPageMorphs();
        finishAnimations();
        int count = pages == null ? 0 : pages.length;
        boolean textInputInFront = mTextInput != null && mCurrent == mKeyPages.size();
        ExtraKeysPageView carried = transition == Transition.CARRIED && count > 0
            && !textInputInFront ? mRide : null;
        if (carried == null) dropRide();
        else letRideGo();
        if (transition == Transition.CARRIED) transition = Transition.SWAP;
        boolean morph = transition == Transition.MORPH && count > 0 && mCurrent < mKeyPages.size()
            && getWidth() > 0 && isAttachedToWindow() && isShown();
        int oldRows = committedRows();
        float oldScale = committedScale();
        int oldPx = committedHeightPx();
        ExtraKeysPageView front = morph ? mKeyPages.get(mCurrent) : null;
        for (int i = 0; i < mKeyPages.size(); i++) {
            ExtraKeysPageView old = mKeyPages.get(i);
            old.dismissPopup();
            if (old != front) removeView(old);
        }
        mKeyPages.clear();
        mScale = scale;
        mKeyPageRows = new int[count];
        int firstNew = 0;
        if (carried != null) {
            // The riding row is already the first child, laid out and in place.
            carried.setModifiers(mModifiers);
            carried.setClient(mClient);
            mKeyPages.add(carried);
            mKeyPageRows[0] = carried.rowCount();
            firstNew = 1;
        }
        if (morph) {
            // Every other key page is gone, so the front one is already the first child; it stays
            // attached, which keeps it laid out for the morph.
            mKeyPages.add(front);
            mKeyPageRows[0] = rowsOfInfo(pages[0]);
            firstNew = 1;
        }
        for (int i = firstNew; i < count; i++) {
            ExtraKeysPageView page = new ExtraKeysPageView(getContext());
            page.setModifiers(mModifiers);
            page.setClient(mClient);
            page.setKeys(pages[i]);
            if (mPageStyler != null) mPageStyler.style(page, i);
            mKeyPageRows[i] = page.rowCount();
            mKeyPages.add(page);
            addView(page, i);
        }
        if (morph) {
            mCurrent = 0;
            mCommitted = 0;
            mOffsetPx = 0f;
            syncTextInputFocus(true);
            int newPx = heightOfRows(mKeyPageRows[0], getHeight(), mScale);
            // Shorter: the old height stands until the keys have settled. Taller or equal: at once.
            if (newPx < oldPx) {
                mHold = true;
                mHeldRows = oldRows;
                mHeldScale = oldScale;
            }
            requestLayout();
            applyOffsets();
            invalidate();
            if (mPageStyler != null) mPageStyler.style(front, 0);
            front.morphTo(pages[0], this::releaseHold);
            if (newPx > oldPx && mListener != null) mListener.onCommittedHeightChanged();
            return;
        }
        int target;
        if (textInputInFront) target = count;
        else if (transition == Transition.RELOAD) target = count == 0 ? 0 : Math.min(mCurrent, count - 1);
        else target = 0;
        mCurrent = clampPage(target);
        mCommitted = mCurrent;
        mOffsetPx = mCurrent * (float) getWidth();
        syncTextInputFocus(true);
        requestLayout();
        applyOffsets();
        invalidate();
        // A set swapped without motion (bar hidden or not laid out) still owes the one geometry
        // pass when its height differs; a reload's caller runs that pass itself.
        if (transition != Transition.RELOAD && committedHeightPx() != oldPx && mListener != null)
            mListener.onCommittedHeightChanged();
    }

    private static int rowsOfInfo(@Nullable ExtraKeysInfo info) {
        return info == null || info.getMatrix() == null ? 0 : info.getMatrix().length;
    }

    /** The morph that held the old height is over: the new height stands, said once. */
    private void releaseHold() {
        if (!mHold) return;
        mHold = false;
        requestLayout();
        invalidate();
        if (mListener != null) mListener.onCommittedHeightChanged();
    }

    private void endPageMorphs() {
        for (int i = 0; i < mKeyPages.size(); i++) mKeyPages.get(i).endMorphNow();
    }

    /** The view after the last key page, or null for none. */
    public void setTextInputPage(@Nullable View page) {
        if (page == mTextInput) return;
        if (mTextInput != null) removeView(mTextInput);
        mTextInput = page;
        mTextInputFocusTarget = null;
        if (page != null) addView(page);
        mCurrent = clampPage(mCurrent);
        mCommitted = clampPage(mCommitted);
        syncTextInputFocus(true);
        requestLayout();
        applyOffsets();
    }

    /**
     * The one place that decides whether the text input field can hold focus: only while the text
     * input page is the page in front ({@link #isTextInputPage} of {@link #getCurrentItem}), so a
     * focus search that runs while a key page shows (the terminal view going away on a window
     * switch) can never land on it. A page still sliding in is not yet in front. A field that
     * holds focus when it must not loses it; {@code notify} tells the listener so the activity
     * returns focus to the terminal (a landing does that itself).
     */
    private void syncTextInputFocus(boolean notify) {
        if (mTextInput == null) return;
        boolean inFront = isTextInputPage(mCurrent);
        View target = textInputFocusTarget();
        boolean hadFocus = mTextInput.hasFocus();
        if (mTextInput instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) mTextInput).setDescendantFocusability(inFront
                ? android.view.ViewGroup.FOCUS_BEFORE_DESCENDANTS
                : android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        }
        // The group's block stops searches; the field itself also refuses a direct request.
        target.setFocusable(inFront);
        target.setFocusableInTouchMode(inFront);
        if (!inFront && hadFocus) {
            mTextInput.clearFocus();
            if (notify && mListener != null) mListener.onTextInputFocusReleased();
        }
    }

    @NonNull
    private View textInputFocusTarget() {
        if (mTextInputFocusTarget == null) {
            View field = mTextInput.findViewById(com.termux.R.id.terminal_toolbar_text_input);
            mTextInputFocusTarget = field != null ? field : mTextInput;
        }
        return mTextInputFocusTarget;
    }

    public int keyPageCount() {
        return mKeyPages.size();
    }

    /** Whether {@code position} is one of the shown set's key pages. */
    public boolean isKeyPage(int position) {
        return position < mKeyPages.size();
    }

    /** Whether {@code position} is the text input page, the one after the shown set's key pages. */
    public boolean isTextInputPage(int position) {
        return position == mKeyPages.size();
    }

    public int pageCount() {
        return mKeyPages.size() + (mTextInput == null ? 0 : 1);
    }

    @Nullable
    public ExtraKeysPageView keyPage(int index) {
        return index >= 0 && index < mKeyPages.size() ? mKeyPages.get(index) : null;
    }

    @NonNull
    public List<ExtraKeysPageView> keyPages() {
        return Collections.unmodifiableList(mKeyPages);
    }

    public int getCurrentItem() {
        return mCurrent;
    }

    /** The rows the bar's height stands for: those of the committed page, not of one still sliding. */
    public int committedRows() {
        if (pageCount() == 0) return 0;
        return mHold ? mHeldRows : ExtraKeysBarHeight.rowsOf(mKeyPageRows, mCommitted);
    }

    /** The row scale the committed height stands for; the old one while a shorter set morphs in. */
    public float committedScale() {
        return mHold ? mHeldScale : mScale;
    }

    private int committedHeightPx() {
        return heightOfRows(committedRows(), getHeight(), committedScale());
    }

    public void setAnchorEdge(int gravity) {
        int edge = gravity == Gravity.TOP ? Gravity.TOP : Gravity.BOTTOM;
        if (edge == mAnchorEdge) return;
        mAnchorEdge = edge;
        requestLayout();
    }

    /** One row's height and the scale factor; each page is as tall as its rows. */
    public void setRowMetrics(int baseRowPx, float scale) {
        if (baseRowPx == mBaseRowPx && scale == mScale) return;
        mBaseRowPx = baseRowPx;
        mScale = scale;
        requestLayout();
    }

    private int clampPage(int page) {
        return Math.max(0, Math.min(page, Math.max(0, pageCount() - 1)));
    }

    private int rowsOfPage(int page) {
        return ExtraKeysBarHeight.rowsOf(mKeyPageRows, page);
    }

    private int heightOfRows(int rows, int barHeight) {
        return heightOfRows(rows, barHeight, mScale);
    }

    private int heightOfRows(int rows, int barHeight, float scale) {
        return mBaseRowPx > 0
            ? ExtraKeysBarHeight.pageHeightPx(mBaseRowPx, rows, scale)
            : barHeight;
    }

    // ---- Layout.

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
            ? 0 : MeasureSpec.getSize(widthMeasureSpec);
        int h = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY
            ? MeasureSpec.getSize(heightMeasureSpec)
            : heightOfRows(committedRows(), 0, committedScale());
        if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.AT_MOST) {
            h = Math.min(h, MeasureSpec.getSize(heightMeasureSpec));
        }
        setMeasuredDimension(w, h);
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            child.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(pageHeightOf(child, h), MeasureSpec.EXACTLY));
        }
    }

    private int pageHeightOf(@NonNull View child, int barHeight) {
        if (child == mRide) return heightOfRows(mRideRows, barHeight, mRideScale);
        int rows = child == mTextInput ? 1 : rowsOfPage(mKeyPages.indexOf(child));
        return heightOfRows(rows, barHeight);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        int h = b - t;
        if (w != mLaidWidth) {
            // The offset was worked out from the old width: re-derive it for the page in front,
            // and move a running slide's ends the same way, without another layout request.
            float ratio = mLaidWidth > 0 ? (float) w / mLaidWidth : 0f;
            if (mSlide.isRunning() && !mDragging && mLaidWidth > 0) {
                mSlideFromPx *= ratio;
                mSlideToPx = mSlideTarget * (float) w;
                mOffsetPx *= ratio;
            } else if (!mDragging) {
                mOffsetPx = mCurrent * (float) w;
            }
            mLaidWidth = w;
        }
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            int ph = child.getMeasuredHeight();
            int top = mAnchorEdge == Gravity.TOP ? 0 : h - ph;
            child.layout(0, top, w, top + ph);
        }
        applyOffsets();
    }

    /**
     * Moves the pages to the current offset, and with a leaving row's pose while a row rides.
     * Draw only: no layout.
     */
    private void applyOffsets() {
        float w = getWidth();
        int count = mKeyPages.size();
        for (int i = 0; i < count; i++) {
            mKeyPages.get(i).setTranslationX(i * w - mOffsetPx + mRideLeavingTx);
        }
        if (mTextInput != null) mTextInput.setTranslationX(count * w - mOffsetPx + mRideLeavingTx);
    }

    // ---- A key row riding with a page slide.

    /**
     * The wall begins to slide toward a page whose keys are {@code page} at {@code scale}: a row
     * of them is built and laid out once beside the bar's pages, out of sight, for {@link #ride}
     * to move frame by frame. Nothing rides while the text input page is in front (it stays in
     * front through a set change) or the bar is not laid out and shown. Whether a row rides.
     */
    public boolean beginRide(@Nullable ExtraKeysInfo page, float scale) {
        dropRide();
        int w = getWidth();
        int h = getHeight();
        if (page == null || w <= 0 || h <= 0 || !isAttachedToWindow() || !isShown()
            || mCurrent >= mKeyPages.size()) return false;
        ExtraKeysPageView row = new ExtraKeysPageView(getContext());
        row.setModifiers(mRideModifiers);
        row.setClient(null);
        row.setKeys(page);
        if (mPageStyler != null) mPageStyler.style(row, 0);
        mRide = row;
        mRideRows = row.rowCount();
        mRideScale = scale;
        // Added and laid out by hand, without asking the bar for a layout: a slide's frame may
        // run inside another view's layout pass.
        addViewInLayout(row, 0, generateDefaultLayoutParams(), true);
        int ph = heightOfRows(mRideRows, h, scale);
        row.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(ph, MeasureSpec.EXACTLY));
        int top = mAnchorEdge == Gravity.TOP ? 0 : h - ph;
        row.layout(0, top, w, top + ph);
        row.setTranslationX(w);
        invalidate();
        return true;
    }

    /** Whether a row rides ({@link #beginRide}). */
    public boolean riding() {
        return mRide != null;
    }

    /**
     * One frame of the slide: the bar's own pages stand {@code leavingTx} from their place at
     * {@code leavingAlpha}, the riding row {@code arrivingTx} from its rest at
     * {@code arrivingAlpha}. View properties only.
     */
    public void ride(float leavingTx, float leavingAlpha, float arrivingTx, float arrivingAlpha) {
        ExtraKeysPageView row = mRide;
        if (row == null) return;
        mRideLeavingTx = leavingTx;
        mRideLeavingAlpha = leavingAlpha;
        applyOffsets();
        setRidingPagesAlpha(leavingAlpha);
        row.setTranslationX(arrivingTx);
        row.setAlpha(arrivingAlpha);
        invalidate();
    }

    /** The slide came back: the riding row goes and the bar's pages stand where they were. */
    public void dropRide() {
        ExtraKeysPageView row = mRide;
        if (row == null) return;
        letRideGo();
        removeViewInLayout(row);
        invalidate();
    }

    /** The ride's state goes, its row (if kept) at rest; the pages back at their place. */
    private void letRideGo() {
        ExtraKeysPageView row = mRide;
        mRide = null;
        mRideLeavingTx = 0f;
        mRideLeavingAlpha = 1f;
        if (row != null) {
            row.setTranslationX(0f);
            row.setAlpha(1f);
        }
        setPagesAlpha(1f);
        applyOffsets();
    }

    /**
     * While a row rides only the page in front leaves with its page: the bar's other key pages and
     * the text input page stand beside it at fixed offsets and would slide into view with it.
     */
    private void setRidingPagesAlpha(float leavingAlpha) {
        for (int i = 0; i < mKeyPages.size(); i++)
            mKeyPages.get(i).setAlpha(i == mCurrent ? leavingAlpha : 0f);
        if (mTextInput != null) mTextInput.setAlpha(0f);
    }

    private void setPagesAlpha(float alpha) {
        for (int i = 0; i < mKeyPages.size(); i++) mKeyPages.get(i).setAlpha(alpha);
        if (mTextInput != null) mTextInput.setAlpha(alpha);
    }

    // ---- Sideways drag.

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = ev.getX();
                mDownY = ev.getY();
                mDragging = false;
                if (mSlide.isRunning()) mSlide.end();
                return false;
            case MotionEvent.ACTION_MOVE:
                if (!mDragging && startsDrag(ev.getX(), ev.getY())) {
                    beginDrag();
                    return true;
                }
                return mDragging;
            default:
                return false;
        }
    }

    private boolean startsDrag(float x, float y) {
        float dx = x - mDownX;
        float dy = y - mDownY;
        return Math.abs(dx) > mTouchSlop && Math.abs(dx) > Math.abs(dy) && pageCount() > 0;
    }

    private void beginDrag() {
        mDragging = true;
        ViewParent parent = getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = ev.getX();
                mDownY = ev.getY();
                mDragging = false;
                if (mSlide.isRunning()) mSlide.end();
                return pageCount() > 0;
            case MotionEvent.ACTION_MOVE:
                if (!mDragging && startsDrag(ev.getX(), ev.getY())) beginDrag();
                if (mDragging) {
                    float dx = ev.getX() - mDownX;
                    mOffsetPx = mCurrent * (float) getWidth()
                        - ExtraKeyGesturePolicy.dragOffsetPx(mCurrent, pageCount(), dx);
                    applyOffsets();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (mDragging) {
                    int target = ExtraKeyGesturePolicy.landingPage(mCurrent, pageCount(),
                        ev.getX() - mDownX, getWidth());
                    mDragging = false;
                    slideTo(target);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (mDragging) {
                    mDragging = false;
                    slideTo(mCurrent);
                }
                return true;
            default:
                return true;
        }
    }

    private void slideTo(int page) {
        mSlideTarget = clampPage(page);
        mSlideFromPx = mOffsetPx;
        mSlideToPx = mSlideTarget * (float) getWidth();
        mSlide.start();
    }

    // ---- Page and height.

    /** The page the slide landed on: height first or after, as the step says, then the callback. */
    private void land(int page) {
        endPageMorphs();
        if (mConceal.isRunning()) mConceal.end();
        int previous = mCurrent;
        mCurrent = page;
        syncTextInputFocus(false);
        if (page == previous) return;
        int fromPx = committedHeightPx();
        int toPx = heightOfRows(rowsOfPage(page), getHeight());
        ExtraKeysBarHeight.Step step = ExtraKeysBarHeight.step(fromPx, toPx);
        mStep = step;
        mStepFromPx = fromPx;
        mStepToPx = toPx;
        invalidate();
        if (step == ExtraKeysBarHeight.Step.SHRINK) {
            mPendingCommit = page;
            mConcealPx = 0;
            mConceal.start();
        } else {
            mCommitted = page;
            if (step == ExtraKeysBarHeight.Step.GROW) {
                // Commit first: the geometry pass lays the bar out at its new height with the extra
                // part hidden, then the clip reveals it.
                mConcealPx = toPx - fromPx;
                if (mListener != null) mListener.onCommittedHeightChanged();
                mConceal.start();
            }
        }
        if (mListener != null) mListener.onPageSelected(page);
    }

    private void finishHeightStep() {
        mConcealPx = 0;
        if (mPendingCommit >= 0) {
            mCommitted = mPendingCommit;
            mPendingCommit = -1;
            mStep = ExtraKeysBarHeight.Step.NONE;
            if (mListener != null) mListener.onCommittedHeightChanged();
        }
        mStep = ExtraKeysBarHeight.Step.NONE;
        invalidate();
    }

    private void finishAnimations() {
        mDragging = false;
        if (mSlide.isRunning()) mSlide.cancel();
        if (mConceal.isRunning()) mConceal.end();
        mConcealPx = 0;
    }

    /**
     * Shows a page. Without {@code smooth} it commits at once and tells both listeners without any
     * animation.
     */
    public void setCurrentItem(int page, boolean smooth) {
        int target = clampPage(page);
        if (smooth) {
            if (target == mCurrent && !mSlide.isRunning()) return;
            slideTo(target);
            return;
        }
        endPageMorphs();
        finishAnimations();
        boolean changed = target != mCurrent || target != mCommitted;
        mCurrent = target;
        mCommitted = target;
        syncTextInputFocus(false);
        mPendingCommit = -1;
        mStep = ExtraKeysBarHeight.Step.NONE;
        mOffsetPx = target * (float) getWidth();
        applyOffsets();
        invalidate();
        if (changed && mListener != null) {
            mListener.onCommittedHeightChanged();
            mListener.onPageSelected(target);
        }
    }

    // ---- Drawing.

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        int save = canvas.save();
        if (mConcealPx > 0) {
            // The side away from the anchor is the side that grows or goes.
            if (mAnchorEdge == Gravity.TOP) {
                canvas.clipRect(0, 0, getWidth(), Math.max(0, getHeight() - mConcealPx));
            } else {
                canvas.clipRect(0, Math.min(getHeight(), mConcealPx), getWidth(), getHeight());
            }
        }
        super.dispatchDraw(canvas);
        canvas.restoreToCount(save);
        drawPageDots(canvas);
    }

    private void drawPageDots(@NonNull Canvas canvas) {
        int count = mKeyPages.size();
        if (count < 2 || mCurrent >= count) return;
        float radius = DOT_RADIUS_DP * mDensity;
        float gap = DOT_GAP_DP * mDensity;
        float total = count * radius * 2 + (count - 1) * (gap - radius * 2);
        float cx = (getWidth() - total) / 2f + radius;
        float cy = getHeight() - DOT_FROM_BOTTOM_DP * mDensity;
        int color = mKeyPages.get(0).getButtonTextColor();
        // The dots are the leaving set's: they fade as its row leaves.
        float fade = mRideLeavingAlpha * Math.max(0f,
            1f - Math.abs(mRideLeavingTx) / Math.max(1, getWidth()));
        if (fade <= 0f) return;
        for (int i = 0; i < count; i++) {
            mDotPaint.setColor(color);
            mDotPaint.setAlpha(Math.round(fade * (i == mCurrent ? DOT_ALPHA_CURRENT : DOT_ALPHA_OTHER)));
            canvas.drawCircle(cx, cy, radius, mDotPaint);
            cx += gap;
        }
    }
}
