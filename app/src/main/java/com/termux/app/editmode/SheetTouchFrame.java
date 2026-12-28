package com.termux.app.editmode;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Edit mode's overlay: a frame that takes no touch of its own, except a vertical drag that starts
 * on the sheet's card or its handle, which moves the sheet under the finger as {@link SheetDrag}
 * says. The frame reads the finger in its own coordinates, which stand still while the card moves.
 * Only a drag whose first touch lands on the card that stands in front there counts: one on a menu,
 * a list or any view standing over the card is that view's, and the card under it never moves.
 */
public final class SheetTouchFrame extends FrameLayout {

    /** The sheet as edit mode stands it. */
    interface Sheet {
        /** Whether {@code child} of this frame is a card standing in the sheet. */
        boolean isSheetCard(@NonNull View child);

        /** Whether {@code child} of this frame is the sheet's handle: a drag on it never scrolls the rows. */
        boolean isHandle(@NonNull View child);

        /**
         * How far the card goes between the sheet's two heights now, px; 0 where it stands the same in
         * both (a wide pane, the Dock's Layout tab, a card typed into over the system keyboard).
         */
        float travel();

        /** The sheet's height, which the drags move. */
        @NonNull SheetRise rise();
    }

    @Nullable private Sheet mSheet;
    private final float mSlop;
    private final float mMinFling;
    private final float mMaxFling;
    private final float mDensity;
    /** The card or the handle the drag went down on, or null when it is not watched. */
    @Nullable private View mGrabbed;
    private boolean mOnHandle;
    /** The rows under the first touch; null when nothing there scrolls up and down. */
    @Nullable private ScrollView mRows;
    private float mDownX;
    private float mDownY;
    /** The finger the drag follows, and where it was at the last event. */
    private int mPointer;
    private float mLastY;
    /** The drag is the rows' own: the sheet takes it over where they reach their top. */
    private boolean mRowsDrag;
    /** Where the rows stood when the finger was down on them. */
    private int mRowsFrom;
    /** The finger went down on a sheet still settling, and holds it. */
    private boolean mCaught;
    /** The drag is the sheet's: the frame has it until the finger lifts. */
    private boolean mClaimed;
    /** What a scroll by whole px has still to give the rows. */
    private float mRowsRest;
    @Nullable private VelocityTracker mVelocity;
    @NonNull private final Rect mHit = new Rect();

    public SheetTouchFrame(@NonNull Context context) {
        super(context);
        ViewConfiguration config = ViewConfiguration.get(context);
        mSlop = config.getScaledTouchSlop();
        mMinFling = config.getScaledMinimumFlingVelocity();
        mMaxFling = config.getScaledMaximumFlingVelocity();
        mDensity = context.getResources().getDisplayMetrics().density;
    }

    /** The sheet the drags move; null takes none. */
    void setSheet(@Nullable Sheet sheet) {
        mSheet = sheet;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (mVelocity == null) mVelocity = VelocityTracker.obtain();
            mVelocity.clear();
        }
        if (mVelocity != null) mVelocity.addMovement(event);
        // The rows hold their own drag against the frame; it ends where they stand at their top.
        if (action == MotionEvent.ACTION_MOVE && rowsHandOver(event)) {
            super.requestDisallowInterceptTouchEvent(false);
        }
        // A second finger is a pinch or the card's own gesture: never the sheet's. Told here, for a
        // scroll that has the drag keeps the frame from intercepting.
        if (action == MotionEvent.ACTION_POINTER_DOWN && !mClaimed) mGrabbed = null;
        boolean handled = super.dispatchTouchEvent(event);
        if (action == MotionEvent.ACTION_DOWN) mRowsFrom = rowsScrolled();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            forget();
            if (mVelocity != null) mVelocity.recycle();
            mVelocity = null;
        } else if (action == MotionEvent.ACTION_MOVE && !mClaimed) {
            mLastY = event.getY();
        }
        return handled;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        Sheet sheet = mSheet;
        if (sheet == null) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                grab(sheet, event);
                // A finger on a sheet still settling catches it there.
                if (mGrabbed == null || !sheet.rise().settling()) return false;
                sheet.rise().hold();
                mCaught = true;
                mClaimed = true;
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (mGrabbed == null) return false;
                if (rowsHandOver(event)) {
                    mClaimed = true;
                    follow(sheet, event);
                    return true;
                }
                if (mRowsDrag) return false;
                float dx = event.getX() - mDownX;
                float dy = event.getY() - mDownY;
                SheetDrag.Verdict verdict = SheetDrag.judge(dx, dy, mSlop, sheet.travel() > 0f,
                    sheet.rise().at(), rowsScrolled() <= 0);
                // The handle has no rows: any drag on it is the sheet's, also one it cannot follow, which
                // would else end as a tap and move the sheet the other way.
                if (mOnHandle && verdict == SheetDrag.Verdict.ROWS) verdict = SheetDrag.Verdict.SHEET;
                switch (verdict) {
                    case SHEET:
                        mClaimed = true;
                        // From where the slop ended, so the sheet starts under the finger with no jump.
                        mLastY = mDownY + Math.signum(dy) * mSlop;
                        follow(sheet, event);
                        return true;
                    case ROWS:
                        mRowsDrag = true;
                        return false;
                    case CARD:
                        mGrabbed = null;
                        return false;
                    default:
                        return false;
                }
            }
            default:
                return false;
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // Only a drag the frame claimed reaches here.
        Sheet sheet = mSheet;
        if (!mClaimed || sheet == null) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                follow(sheet, event);
                break;
            case MotionEvent.ACTION_POINTER_UP: {
                int up = event.getActionIndex();
                if (event.getPointerId(up) != mPointer) break;
                // The finger it followed left: the other one goes on from where it is.
                int other = up == 0 ? 1 : 0;
                mPointer = event.getPointerId(other);
                mLastY = event.getY(other);
                break;
            }
            case MotionEvent.ACTION_UP:
                follow(sheet, event);
                release(sheet, velocityUp());
                break;
            case MotionEvent.ACTION_CANCEL:
                release(sheet, 0f);
                break;
            default:
                break;
        }
        return true;
    }

    private void grab(@NonNull Sheet sheet, @NonNull MotionEvent event) {
        forget();
        mPointer = event.getPointerId(0);
        mDownX = event.getX();
        mDownY = event.getY();
        mLastY = mDownY;
        View grabbed = grabbedAt(sheet, mDownX, mDownY);
        mGrabbed = grabbed;
        if (grabbed == null) return;
        mOnHandle = sheet.isHandle(grabbed);
        if (!mOnHandle) {
            mRows = rowsAt(grabbed, mDownX - grabbed.getLeft() - grabbed.getTranslationX(),
                mDownY - grabbed.getTop() - grabbed.getTranslationY());
        }
    }

    private void forget() {
        mGrabbed = null;
        mRows = null;
        mOnHandle = false;
        mRowsDrag = false;
        mRowsFrom = 0;
        mCaught = false;
        mClaimed = false;
        mRowsRest = 0f;
    }

    /**
     * Whether the rows' own drag goes on down past their top, where the sheet can still lower. A
     * finger that lands on rows still coasting is theirs from the first touch, and the frame is
     * never asked: that the rows moved under it tells the same.
     */
    private boolean rowsHandOver(@NonNull MotionEvent event) {
        Sheet sheet = mSheet;
        return sheet != null && mGrabbed != null && mRows != null && !mClaimed
            && (mRowsDrag || rowsScrolled() != mRowsFrom)
            && event.getPointerCount() == 1 && event.getY() > mLastY && rowsScrolled() <= 0
            && sheet.rise().at() > 0f && sheet.travel() > 0f;
    }

    private int rowsScrolled() {
        return mRows == null ? 0 : mRows.getScrollY();
    }

    /** Gives the finger's travel since the last event to the sheet and the rows. */
    private void follow(@NonNull Sheet sheet, @NonNull MotionEvent event) {
        int index = event.findPointerIndex(mPointer);
        if (index < 0) return;
        float y = event.getY(index);
        float up = mLastY - y;
        mLastY = y;
        float travel = sheet.travel();
        if (up == 0f || travel <= 0f) return;
        SheetRise rise = sheet.rise();
        float part = SheetDrag.sheetPart(up, (1f - rise.at()) * travel, rowsScrolled() + mRowsRest);
        rise.drag(part, travel);
        scrollRows(up - part);
    }

    /** Scrolls the rows by {@code px}, keeping the part of a px a scroll cannot show. */
    private void scrollRows(float px) {
        ScrollView rows = mRows;
        if (rows == null || px == 0f) return;
        float whole = px + mRowsRest;
        int by = (int) whole;
        int was = rows.getScrollY();
        if (by != 0) rows.scrollBy(0, by);
        // Nothing is owed at an end: the way back starts at once.
        mRowsRest = rows.getScrollY() - was == by ? whole - by : 0f;
    }

    private float velocityUp() {
        if (mVelocity == null) return 0f;
        mVelocity.computeCurrentVelocity(1000, mMaxFling);
        return -mVelocity.getYVelocity(mPointer);
    }

    /** The finger let go, moving up at {@code velocity} px per second. */
    private void release(@NonNull Sheet sheet, float velocity) {
        SheetRise rise = sheet.rise();
        float travel = sheet.travel();
        ScrollView rows = mRows;
        if (travel <= 0f) {
            // Its two heights became one under the finger (the phone was turned): the height it had.
            rise.settle(rise.raised(), 0f, 0f);
            return;
        }
        if (mCaught && Math.abs(mLastY - mDownY) <= mSlop) {
            // A tap on a sheet on its way: it goes on. On the handle a tap turns it round.
            rise.settle(mOnHandle != rise.raised(), 0f, travel);
            return;
        }
        float left = (1f - rise.at()) * travel;
        if (left <= 0f && !mOnHandle) {
            // It stands raised: the speed is the rows'. A flick down stops at their top.
            rise.settle(true, 0f, travel);
            if (rows != null && Math.abs(velocity) > mMinFling) rows.fling(Math.round(velocity));
            return;
        }
        float after = rows == null || !rows.canScrollVertically(1) ? 0f
            : SheetDrag.carriedVelocity(velocity, left);
        if (after > mMinFling) {
            rise.carry(velocity, after, travel, () -> rows.fling(Math.round(after)));
            return;
        }
        rise.settle(SheetDrag.landsRaised(rise.at(), velocity / mDensity), velocity, travel);
    }

    /**
     * The sheet's card or handle under ({@code x}, {@code y}), or null when something else stands in
     * front of it there (a menu, a list, the meter) or neither is there.
     */
    @Nullable
    private View grabbedAt(@NonNull Sheet sheet, float x, float y) {
        for (int i = getChildCount() - 1; i >= 0; i--) {
            View child = getChildAt(i);
            if (child.getVisibility() != VISIBLE || child.getAlpha() <= 0f) continue;
            if (!hits(child, x, y)) continue;
            // A full-pane view that takes no touch (the stage, the ring, the touch owner) is under
            // the cards; any other view in front of the point has it.
            if (sheet.isSheetCard(child) || sheet.isHandle(child)) return child;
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
     * The scroll of rows at {@code view} or in it under ({@code x}, {@code y}), in {@code view}'s own
     * coordinates; null when nothing there scrolls up and down.
     */
    @Nullable
    private static ScrollView rowsAt(@NonNull View view, float x, float y) {
        if (view instanceof ScrollView) return (ScrollView) view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        float localX = x + group.getScrollX();
        float localY = y + group.getScrollY();
        Rect hit = new Rect();
        for (int i = group.getChildCount() - 1; i >= 0; i--) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != VISIBLE) continue;
            child.getHitRect(hit);
            if (!hit.contains(Math.round(localX), Math.round(localY))) continue;
            return rowsAt(child, localX - child.getLeft() - child.getTranslationX(),
                localY - child.getTop() - child.getTranslationY());
        }
        return null;
    }
}
