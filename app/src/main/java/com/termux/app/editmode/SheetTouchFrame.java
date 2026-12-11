package com.termux.app.editmode;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Edit mode's overlay: a frame that takes no touch of its own, except a vertical drag that starts
 * on the sheet's card, which raises or lowers the sheet as {@link SheetDrag} says. Only a drag
 * whose first touch lands on the card that stands in front there counts: one on a menu, a list or
 * any view standing over the card is that view's, and the card under it never moves.
 */
public final class SheetTouchFrame extends FrameLayout {

    /** The sheet as edit mode stands it. */
    public interface Sheet {
        /** Whether {@code child} of this frame is a card standing in the sheet. */
        boolean isSheetCard(@NonNull View child);

        /** Whether the sheet has two heights now (none in a wide window or on the Dock's Layout tab). */
        boolean twoHeights();

        /** Whether the sheet stands raised. */
        boolean raised();

        /** Raises or lowers the sheet. */
        void setRaised(boolean raised);
    }

    @Nullable private Sheet mSheet;
    private final float mSlop;
    /** The card the drag went down on, or null when it is not watched. */
    @Nullable private View mCard;
    private float mDownX;
    private float mDownY;
    /** Whether nothing under the first touch can scroll further up. */
    private boolean mContentAtTop;
    /** This drag moved the sheet: the rest of it is the frame's, until the finger lifts. */
    private boolean mClaimed;
    @NonNull private final Rect mHit = new Rect();

    public SheetTouchFrame(@NonNull Context context) {
        super(context);
        mSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    /** The sheet the drags move; null takes none. */
    public void setSheet(@Nullable Sheet sheet) {
        mSheet = sheet;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        Sheet sheet = mSheet;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mClaimed = false;
                mDownX = event.getX();
                mDownY = event.getY();
                mCard = sheet == null ? null : cardAt(sheet, mDownX, mDownY);
                mContentAtTop = mCard == null || !scrollsUpAt(mCard, mDownX - mCard.getLeft()
                    - mCard.getTranslationX(), mDownY - mCard.getTop() - mCard.getTranslationY());
                return false;
            case MotionEvent.ACTION_MOVE: {
                if (mCard == null || sheet == null) return false;
                SheetDrag.Verdict verdict = SheetDrag.judge(event.getX() - mDownX, event.getY() - mDownY,
                    mSlop, sheet.twoHeights(), sheet.raised(), mContentAtTop);
                switch (verdict) {
                    case RAISE:
                    case LOWER:
                        mCard = null;
                        mClaimed = true;
                        sheet.setRaised(verdict == SheetDrag.Verdict.RAISE);
                        return true;
                    case IGNORE:
                        mCard = null;
                        return false;
                    default:
                        return false;
                }
            }
            case MotionEvent.ACTION_POINTER_DOWN:
                // A second finger is a pinch or the card's own gesture: never the sheet's.
                mCard = null;
                return false;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mCard = null;
                return false;
            default:
                return false;
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // Only a drag the frame claimed reaches here: it is spent once the sheet moved.
        if (!mClaimed) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) mClaimed = false;
        return true;
    }

    /**
     * The sheet's card under ({@code x}, {@code y}), or null when something else stands in front of
     * it there (a menu, a list, the meter) or no card is there.
     */
    @Nullable
    private View cardAt(@NonNull Sheet sheet, float x, float y) {
        for (int i = getChildCount() - 1; i >= 0; i--) {
            View child = getChildAt(i);
            if (child.getVisibility() != VISIBLE || child.getAlpha() <= 0f) continue;
            if (!hits(child, x, y)) continue;
            // A full-window view that takes no touch (the stage, the ring, the touch owner) is under
            // the cards; any other view in front of the point has it.
            if (sheet.isSheetCard(child)) return child;
            if (!passesThrough(child)) return null;
        }
        return null;
    }

    /** A view the touch falls through to what is under it: one that neither clicks nor holds children that do. */
    private static boolean passesThrough(@NonNull View view) {
        return !view.isClickable() && !view.isLongClickable() && !(view instanceof ViewGroup);
    }

    private boolean hits(@NonNull View child, float x, float y) {
        child.getHitRect(mHit);
        return mHit.contains(Math.round(x), Math.round(y));
    }

    /**
     * Whether {@code view} or a view in it under ({@code x}, {@code y}), in {@code view}'s own
     * coordinates, can scroll further up: its content is not at its top.
     */
    static boolean scrollsUpAt(@NonNull View view, float x, float y) {
        if (view.canScrollVertically(-1)) return true;
        if (!(view instanceof ViewGroup)) return false;
        ViewGroup group = (ViewGroup) view;
        float localX = x + group.getScrollX();
        float localY = y + group.getScrollY();
        Rect hit = new Rect();
        for (int i = group.getChildCount() - 1; i >= 0; i--) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != VISIBLE) continue;
            child.getHitRect(hit);
            if (!hit.contains(Math.round(localX), Math.round(localY))) continue;
            return scrollsUpAt(child, localX - child.getLeft() - child.getTranslationX(),
                localY - child.getTop() - child.getTranslationY());
        }
        return false;
    }
}
