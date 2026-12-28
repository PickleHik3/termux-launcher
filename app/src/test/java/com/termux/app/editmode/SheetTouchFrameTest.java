package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowLooper;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Edit mode's overlay carries the sheet under a vertical drag that starts on the card in front, by
 * the finger's own travel, and the same drag scrolls the rows where the sheet can go no further.
 * It never moves for a drag on a view standing over the card, a sideways drag or a pinch.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class SheetTouchFrameTest {

    private static final int WIDTH = 1000;
    private static final int HEIGHT = 2000;
    /** The card fills the frame's lower half. */
    private static final int CARD_TOP = 1000;
    /** The way between the sheet's two heights, px. */
    private static final int TRAVEL = 300;

    private SheetTouchFrame mFrame;
    private ScrollView mCard;
    private FrameLayout mHandle;
    /** The last touch the handle itself was given: a tap is one that ends in a lift. */
    private int mHandleHeard;
    private SheetRise mRise;
    private boolean mLifted;
    private long mTime;
    private long mDownTime;
    private int mSlop;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        mFrame = new SheetTouchFrame(context);
        mCard = new ScrollView(context);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.addView(new View(context), new LinearLayout.LayoutParams(WIDTH, 3 * CARD_TOP));
        mCard.addView(content);
        mFrame.addView(mCard, new FrameLayout.LayoutParams(WIDTH, HEIGHT - CARD_TOP, Gravity.BOTTOM));
        mHandle = new FrameLayout(context) {
            @Override public boolean onTouchEvent(MotionEvent event) {
                mHandleHeard = event.getActionMasked();
                return super.onTouchEvent(event);
            }
        };
        mHandle.setClickable(true);
        FrameLayout.LayoutParams handle = new FrameLayout.LayoutParams(WIDTH, 60);
        handle.topMargin = CARD_TOP - 60;
        mFrame.addView(mHandle, handle);
        mRise = new SheetRise(context, new SheetRise.Listener() {
            @Override public void lifted() {
                mLifted = true;
            }

            @Override public void moved() {}

            @Override public void landed() {}
        });
        mFrame.setSheet(new SheetTouchFrame.Sheet() {
            @Override public boolean isSheetCard(@NonNull View child) {
                return child == mCard;
            }

            @Override public boolean isHandle(@NonNull View child) {
                return child == mHandle;
            }

            @Override public float travel() {
                return TRAVEL;
            }

            @Override @NonNull public SheetRise rise() {
                return mRise;
            }
        });
        lay();
        mTime = SystemClock.uptimeMillis();
        mSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    private void lay() {
        mFrame.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        mFrame.layout(0, 0, WIDTH, HEIGHT);
    }

    private boolean send(int action, float x, float y) {
        if (action == MotionEvent.ACTION_DOWN) mDownTime = mTime;
        MotionEvent event = MotionEvent.obtain(mDownTime, mTime, action, x, y, 0);
        try {
            return mFrame.dispatchTouchEvent(event);
        } finally {
            event.recycle();
        }
    }

    /** Moves the finger from one height to another in steps of {@code ms}. */
    private void move(float x, float fromY, float toY, int steps, long ms) {
        for (int step = 1; step <= steps; step++) {
            mTime += ms;
            send(MotionEvent.ACTION_MOVE, x, fromY + (toY - fromY) * step / steps);
        }
    }

    /** The finger rests, so it leaves with no speed, and lifts. */
    private void lift(float x, float y) {
        for (int i = 0; i < 6; i++) {
            mTime += 40;
            send(MotionEvent.ACTION_MOVE, x, y);
        }
        send(MotionEvent.ACTION_UP, x, y);
    }

    /** Both fingers of a two-finger event, one above the other. */
    private void fingers(int action, float first, float second) {
        MotionEvent.PointerProperties[] props = {new MotionEvent.PointerProperties(),
            new MotionEvent.PointerProperties()};
        MotionEvent.PointerCoords[] coords = {new MotionEvent.PointerCoords(), new MotionEvent.PointerCoords()};
        props[1].id = 1;
        coords[0].x = 500;
        coords[0].y = first;
        coords[1].x = 700;
        coords[1].y = second;
        MotionEvent event = MotionEvent.obtain(mDownTime, mTime, action, 2, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0);
        mFrame.dispatchTouchEvent(event);
        event.recycle();
    }

    /** The second finger alone, moved to {@code y}. */
    private void second(float y) {
        mTime += 16;
        MotionEvent.PointerProperties[] props = {new MotionEvent.PointerProperties()};
        MotionEvent.PointerCoords[] coords = {new MotionEvent.PointerCoords()};
        props[0].id = 1;
        coords[0].x = 700;
        coords[0].y = y;
        MotionEvent event = MotionEvent.obtain(mDownTime, mTime, MotionEvent.ACTION_MOVE, 1, props, coords,
            0, 0, 1f, 1f, 0, 0, 0, 0);
        mFrame.dispatchTouchEvent(event);
        event.recycle();
    }

    private void drag(float x, float y, float dx, float dy) {
        send(MotionEvent.ACTION_DOWN, x, y);
        for (int step = 1; step <= 5; step++) {
            mTime += 16;
            send(MotionEvent.ACTION_MOVE, x + dx * step / 5f, y + dy * step / 5f);
        }
        lift(x + dx, y + dy);
    }

    private static void settle() {
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS);
    }

    @Test
    public void oneDragUpRaisesTheCardByItsOwnTravelAndThenScrollsTheRows() {
        send(MotionEvent.ACTION_DOWN, 500, 1700);
        move(500, 1700, 1700 - mSlop - 90, 6, 16);
        assertEquals("the card stands where the finger took it", 90f / TRAVEL, mRise.at(), 0.005f);
        assertEquals("nothing scrolls while the card rises", 0, mCard.getScrollY());
        move(500, 1700 - mSlop - 90, 1700 - mSlop - TRAVEL - 200, 9, 16);
        assertEquals(1f, mRise.at(), 0f);
        assertEquals("the rest of the drag is the rows'", 200, mCard.getScrollY(), 1);
        // And all the way back without lifting.
        move(500, 1700 - mSlop - TRAVEL - 200, 1700 - mSlop - 60, 9, 16);
        assertEquals("the rows are back at their top first", 0, mCard.getScrollY());
        assertEquals(60f / TRAVEL, mRise.at(), 0.01f);
        lift(500, 1700 - mSlop - 60);
        settle();
        assertEquals("let go near its low height, it lands there", 0f, mRise.at(), 0f);
        assertFalse(mRise.raised());
    }

    @Test
    public void aDragDownThatBringsTheRowsToTheirTopGoesOnToLowerTheCard() {
        mRise.set(true);
        mCard.scrollTo(0, 100);
        send(MotionEvent.ACTION_DOWN, 500, 1200);
        move(500, 1200, 1200 + mSlop + 100, 8, 16);
        assertEquals(0, mCard.getScrollY());
        float atTop = mRise.at();
        assertTrue("the rows come first", atTop > 0.9f);
        move(500, 1200 + mSlop + 100, 1200 + mSlop + 300, 8, 16);
        assertEquals("then the card goes with the finger", atTop - 200f / TRAVEL, mRise.at(), 0.01f);
        lift(500, 1200 + mSlop + 300);
        settle();
        assertFalse(mRise.raised());
    }

    @Test
    public void aFingerThatCatchesCoastingRowsStillLowersTheCardPastTheirTop() {
        mRise.set(true);
        mCard.scrollTo(0, 100);
        mCard.fling(3000);
        send(MotionEvent.ACTION_DOWN, 500, 1200);
        move(500, 1200, 1500, 10, 16);
        assertEquals(0, mCard.getScrollY());
        assertTrue("the card goes on with the finger: " + mRise.at(), mRise.at() < 0.8f);
    }

    @Test
    public void aSecondFingerOnScrollingRowsGoesOnScrollingThem() {
        mRise.set(true);
        mCard.scrollTo(0, 100);
        send(MotionEvent.ACTION_DOWN, 500, 1200);
        move(500, 1200, 1240, 2, 16);
        fingers(MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 1240, 1300);
        fingers(MotionEvent.ACTION_POINTER_UP, 1240, 1300);
        // The finger that is left goes past the rows' top and back up.
        for (int y = 1310; y <= 1500; y += 10) second(y);
        assertFalse(mLifted);
        for (int y = 1490; y >= 1300; y -= 10) second(y);
        assertTrue("the rows still go with it", mCard.getScrollY() > 0);
    }

    @Test
    public void aPushOnTheHandleWhereTheCardCannotGoIsNoTap() {
        mRise.set(true);
        send(MotionEvent.ACTION_DOWN, 500, 970);
        move(500, 970, 970 - mSlop - 5, 3, 16);
        lift(500, 970 - mSlop - 5);
        settle();
        assertEquals("a tap would lower the card against the finger", MotionEvent.ACTION_CANCEL, mHandleHeard);
        assertEquals(1f, mRise.at(), 0f);
    }

    @Test
    public void theHandleMovesTheCardUnderTheFingerAndNeverTheRows() {
        mCard.scrollTo(0, 50);
        send(MotionEvent.ACTION_DOWN, 500, 970);
        move(500, 970, 970 - mSlop - 150, 6, 16);
        assertEquals(150f / TRAVEL, mRise.at(), 0.005f);
        move(500, 970 - mSlop - 150, 970 - mSlop - TRAVEL - 200, 6, 16);
        assertEquals(1f, mRise.at(), 0f);
        assertEquals(50, mCard.getScrollY());
    }

    @Test
    public void aFingerCatchesACardThatIsStillSettling() {
        // Frames come with the clock, not all in one go.
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        mRise.settle(true, 0f, TRAVEL);
        for (int frame = 0; frame < 5; frame++) ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS);
        float caught = mRise.at();
        assertTrue("on its way: " + caught, caught > 0f && caught < 1f);
        send(MotionEvent.ACTION_DOWN, 500, 1700);
        settle();
        assertEquals("it waits under the finger", caught, mRise.at(), 0f);
        send(MotionEvent.ACTION_UP, 500, 1700);
        for (int frame = 0; frame < 60; frame++) ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS);
        assertEquals("a tap lets it go on", 1f, mRise.at(), 0f);
        mRise.settle(false, 0f, TRAVEL);
        for (int frame = 0; frame < 5; frame++) ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS);
        send(MotionEvent.ACTION_DOWN, 500, 1700);
        caught = mRise.at();
        move(500, 1700, 1690, 2, 16);
        assertEquals("and moves with it at once", caught + 10f / TRAVEL, mRise.at(), 0.005f);
    }

    @Test
    public void aDragOnAViewStandingOverTheCardNeverMovesTheSheet() {
        FrameLayout menu = new FrameLayout(mFrame.getContext());
        mFrame.addView(menu, new FrameLayout.LayoutParams(WIDTH, 600, Gravity.BOTTOM));
        lay();
        drag(500, 1700, 0, -400);
        assertFalse(mLifted);
    }

    @Test
    public void aSecondFingerBeforeTheSlopLeavesTheSheet() {
        send(MotionEvent.ACTION_DOWN, 500, 1500);
        MotionEvent.PointerProperties[] props = {new MotionEvent.PointerProperties(),
            new MotionEvent.PointerProperties()};
        props[0].id = 0;
        props[1].id = 1;
        MotionEvent.PointerCoords[] coords = {new MotionEvent.PointerCoords(), new MotionEvent.PointerCoords()};
        coords[0].x = 500;
        coords[0].y = 1500;
        coords[1].x = 700;
        coords[1].y = 1600;
        MotionEvent second = MotionEvent.obtain(mDownTime, SystemClock.uptimeMillis(),
            MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, props, coords,
            0, 0, 1f, 1f, 0, 0, 0, 0);
        mFrame.dispatchTouchEvent(second);
        second.recycle();
        for (int step = 1; step <= 5; step++) {
            coords[0].y = 1500 - 80 * step;
            coords[1].y = 1600 - 80 * step;
            MotionEvent move = MotionEvent.obtain(mDownTime, SystemClock.uptimeMillis(),
                MotionEvent.ACTION_MOVE, 2, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0);
            mFrame.dispatchTouchEvent(move);
            move.recycle();
        }
        assertFalse(mLifted);
    }

    @Test
    public void aSidewaysDragLeavesTheSheet() {
        drag(300, 1500, 400, -60);
        assertFalse(mLifted);
    }
}
