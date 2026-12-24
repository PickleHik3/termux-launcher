package com.termux.app.place;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.LiveBackdrop;

/**
 * The content container: it keeps its bottom padding ({@link BottomInsets#keptPx}) clear for every
 * child but two, the stack's layout ({@link #setReachingChild}) and the sheets layer
 * ({@link #setReachingLayer}), which it measures and lays out down to its own bottom edge so the
 * dock's surface and the sheets can reach the screen's bottom (ADR 0018 §1).
 */
public class BottomInsetFrameLayout extends FrameLayout implements LiveBackdrop.Container {

    @Nullable private View mReaching;
    @Nullable private View mReachingLayer;
    @Nullable private View mReachingColumn;
    private int mReachingColumnPx;
    /**
     * Edit mode's miniature ({@link #setContentTransform}): the children drawn under this matrix;
     * null while the shell stands at full size.
     */
    @Nullable private Matrix mContent;
    /** Where the children are drawn under {@link #mContent}, in this view's own coordinates. */
    @NonNull private final RectF mContentBounds = new RectF();
    private float mContentRadiusPx;
    @Nullable private ViewOutlineProvider mSavedOutline;
    private boolean mSavedClipToOutline;
    /** The gesture began outside the miniature: none of it is the shell's. */
    private boolean mOutsideContent;
    /** Who hears a tap on the miniature; null for no one. */
    @Nullable private MiniatureTap mTap;
    /** The finger down on the miniature has neither travelled nor been joined by another: its lift is a tap. */
    private boolean mMayTap;
    /** The gesture now on the shell began at full size, and the children have it. */
    private boolean mChildrenHear;
    private float mTapDownX;
    private float mTapDownY;
    private final ViewOutlineProvider mContentOutline = new ViewOutlineProvider() {
        @Override
        public void getOutline(View view, Outline outline) {
            outline.setRoundRect(Math.round(mContentBounds.left), Math.round(mContentBounds.top),
                Math.round(mContentBounds.right), Math.round(mContentBounds.bottom), mContentRadiusPx);
        }
    };

    public BottomInsetFrameLayout(@NonNull Context context) {
        super(context);
    }

    public BottomInsetFrameLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public BottomInsetFrameLayout(@NonNull Context context, @Nullable AttributeSet attrs,
                                  int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    /** The one child that ignores the bottom padding. */
    public void setReachingChild(@Nullable View child) {
        if (mReaching == child) return;
        mReaching = child;
        requestLayout();
    }

    /** The sheets layer's host: reaches the bottom edge like the stack's layout, whatever it holds. */
    public void setReachingLayer(@Nullable View layer) {
        if (mReachingLayer == layer) return;
        mReachingLayer = layer;
        requestLayout();
    }

    /**
     * Home's content column, kept whole under the system keyboard: {@code column}, a match-parent
     * high child of one of this container's children, is measured and laid out {@code reachPx}
     * taller than that parent gives it (shorter when negative), its top unchanged. It holds with
     * or without bottom padding.
     */
    public void setReachingColumn(@Nullable View column, int reachPx) {
        if (mReachingColumn == column && mReachingColumnPx == reachPx) return;
        mReachingColumn = column;
        mReachingColumnPx = reachPx;
        requestLayout();
    }

    /** The reach {@link #setReachingColumn} last set. */
    public int reachingColumnPx() {
        return mReachingColumnPx;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        reachMeasure(reaching());
        reachMeasure(reachingOf(mReachingLayer));
        reachColumnMeasure();
    }

    @Nullable
    private ViewGroup columnParent() {
        View column = mReachingColumn;
        if (column == null || column.getVisibility() == GONE
            || !(column.getParent() instanceof ViewGroup)) return null;
        ViewGroup parent = (ViewGroup) column.getParent();
        if (parent.getParent() != this
            || !(column.getLayoutParams() instanceof MarginLayoutParams)
            || column.getLayoutParams().height != ViewGroup.LayoutParams.MATCH_PARENT) return null;
        return parent;
    }

    private void reachColumnMeasure() {
        ViewGroup parent = columnParent();
        if (parent == null) return;
        View column = mReachingColumn;
        MarginLayoutParams params = (MarginLayoutParams) column.getLayoutParams();
        int height = Math.max(0, parent.getMeasuredHeight() - parent.getPaddingTop()
            - parent.getPaddingBottom() - params.topMargin - params.bottomMargin
            + mReachingColumnPx);
        if (column.getMeasuredHeight() == height) return;
        column.measure(MeasureSpec.makeMeasureSpec(column.getMeasuredWidth(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }

    private void reachMeasure(@Nullable View child) {
        if (child == null) return;
        MarginLayoutParams params = (MarginLayoutParams) child.getLayoutParams();
        int height = Math.max(0, getMeasuredHeight() - getPaddingTop() - params.topMargin
            - params.bottomMargin);
        if (child.getMeasuredHeight() == height) return;
        child.measure(MeasureSpec.makeMeasureSpec(child.getMeasuredWidth(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        reachLayout(reaching());
        reachLayout(reachingOf(mReachingLayer));
        if (columnParent() != null) reachLayout(mReachingColumn);
    }

    private void reachLayout(@Nullable View child) {
        if (child == null) return;
        int childBottom = child.getTop() + child.getMeasuredHeight();
        if (child.getBottom() != childBottom)
            child.layout(child.getLeft(), child.getTop(), child.getRight(), childBottom);
    }

    /**
     * {@code child}'s height less the part laid out under its container's kept band: the room a
     * reader of the layout's height may use, the same number it read before the layout reached.
     */
    public static int roomHeightPx(@NonNull View child) {
        int height = child.getHeight();
        if (!(child.getParent() instanceof BottomInsetFrameLayout)) return height;
        View container = (View) child.getParent();
        int reached = child.getBottom() - (container.getHeight() - container.getPaddingBottom());
        return height - Math.max(0, reached);
    }

    @Nullable
    private View reaching() {
        return reachingOf(mReaching);
    }

    @Nullable
    private View reachingOf(@Nullable View child) {
        if (child == null || child.getParent() != this || child.getVisibility() == GONE
            || getPaddingBottom() <= 0
            || child.getLayoutParams().height != ViewGroup.LayoutParams.MATCH_PARENT)
            return null;
        return child;
    }

    /**
     * Draws the children scaled by {@code scale} about ({@code pivotX}, {@code pivotY}) of this
     * view, then moved by {@code translationX} and {@code translationY}, clipped to a rounded rect
     * of {@code radiusPx} round what they cover. Every view inside still reads its own unscaled
     * coordinates ({@code getLocationOnScreen} too: edit mode's miniature maps between the two in
     * one place). A touch that begins outside the miniature is not the shell's, and one on it
     * reaches no view inside ({@link MiniatureTap}). Only the container's own display list is
     * recorded again.
     */
    public void setContentTransform(float scale, float pivotX, float pivotY, float translationX,
                                    float translationY, float radiusPx) {
        if (mContent == null) {
            mContent = new Matrix();
            mSavedOutline = getOutlineProvider();
            mSavedClipToOutline = getClipToOutline();
            setOutlineProvider(mContentOutline);
            setClipToOutline(true);
        }
        mContent.setScale(scale, scale, pivotX, pivotY);
        mContent.postTranslate(translationX, translationY);
        mContentBounds.set(0f, 0f, getWidth(), getHeight());
        mContent.mapRect(mContentBounds);
        mContentRadiusPx = radiusPx;
        invalidateOutline();
        invalidate();
    }

    /**
     * Edit mode's ear on the miniature. The miniature is a picture to point at, not a desktop to
     * use: no touch, hover or wheel on it reaches a view inside, so no app opens, no button presses
     * and nothing scrolls. One finger let go where it went down is a tap; anything else is nothing.
     */
    public interface MiniatureTap {
        /** A tap at ({@code rawX}, {@code rawY}) on screen. */
        void tapped(float rawX, float rawY);
    }

    /** Sets who hears a tap on the miniature; null for no one. */
    public void setMiniatureTap(@Nullable MiniatureTap tap) {
        mTap = tap;
    }

    /** Puts the shell back at full size: no transform, the outline it had. Safe to call at any time. */
    public void clearContentTransform() {
        mMayTap = false;
        if (mContent == null) return;
        mContent = null;
        mOutsideContent = false;
        setOutlineProvider(mSavedOutline);
        setClipToOutline(mSavedClipToOutline);
        mSavedOutline = null;
        invalidate();
    }

    /** Whether the children are drawn as a miniature now. */
    public boolean hasContentTransform() {
        return mContent != null;
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        Matrix content = mContent;
        if (content == null) {
            super.dispatchDraw(canvas);
            return;
        }
        int saved = canvas.save();
        canvas.concat(content);
        super.dispatchDraw(canvas);
        canvas.restoreToCount(saved);
    }

    @Override
    public boolean dispatchTouchEvent(@NonNull MotionEvent event) {
        int action = event.getActionMasked();
        if (mContent == null) {
            mChildrenHear = action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL;
            return super.dispatchTouchEvent(event);
        }
        if (mChildrenHear) {
            // Down since before the miniature stood: the view it is on hears it end.
            mChildrenHear = false;
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
        }
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                mOutsideContent = !mContentBounds.contains(event.getX(), event.getY());
                mMayTap = !mOutsideContent;
                mTapDownX = event.getX();
                mTapDownY = event.getY();
                break;
            case MotionEvent.ACTION_MOVE: {
                float dx = event.getX() - mTapDownX;
                float dy = event.getY() - mTapDownY;
                int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if (dx * dx + dy * dy > (float) slop * slop) mMayTap = false;
                break;
            }
            case MotionEvent.ACTION_UP: {
                MiniatureTap tap = mMayTap ? mTap : null;
                mMayTap = false;
                if (tap != null) tap.tapped(event.getRawX(), event.getRawY());
                break;
            }
            default:
                mMayTap = false;
        }
        return !mOutsideContent;
    }

    /** A mouse over the miniature hovers and scrolls nothing inside it. */
    @Override
    public boolean dispatchGenericMotionEvent(@NonNull MotionEvent event) {
        if (mContent != null && event.isFromSource(InputDevice.SOURCE_CLASS_POINTER)) return true;
        return super.dispatchGenericMotionEvent(event);
    }

    /** Live blur records the children beneath a glass from here (the wallpaper first). */
    @Override
    public void drawChildForBackdrop(@NonNull Canvas canvas, @NonNull View child) {
        drawChild(canvas, child, getDrawingTime());
    }
}
