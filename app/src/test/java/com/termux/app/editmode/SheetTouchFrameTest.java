package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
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

import java.util.ArrayList;
import java.util.List;

/**
 * Edit mode's overlay moves the sheet only for a vertical drag that starts on the card in front:
 * never for one on a view standing over the card, a sideways drag, a pinch, or a drag down while
 * the card's content can still scroll up.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class SheetTouchFrameTest {

    private static final int WIDTH = 1000;
    private static final int HEIGHT = 2000;
    /** The card fills the frame's lower half. */
    private static final int CARD_TOP = 1000;

    private SheetTouchFrame mFrame;
    private ScrollView mCard;
    private final List<Boolean> mMoves = new ArrayList<>();
    private boolean mRaised;
    private long mDownTime;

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
        mFrame.setSheet(new SheetTouchFrame.Sheet() {
            @Override public boolean isSheetCard(@NonNull View child) {
                return child == mCard;
            }

            @Override public boolean twoHeights() {
                return true;
            }

            @Override public boolean raised() {
                return mRaised;
            }

            @Override public void setRaised(boolean raised) {
                mRaised = raised;
                mMoves.add(raised);
            }
        });
        lay();
    }

    private void lay() {
        mFrame.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        mFrame.layout(0, 0, WIDTH, HEIGHT);
    }

    private boolean send(int action, float x, float y) {
        if (action == MotionEvent.ACTION_DOWN) mDownTime = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(mDownTime, SystemClock.uptimeMillis(), action, x, y, 0);
        try {
            return mFrame.dispatchTouchEvent(event);
        } finally {
            event.recycle();
        }
    }

    /** A one-finger drag from (x, y) by (dx, dy) in steps; whether the frame took its last move. */
    private boolean drag(float x, float y, float dx, float dy) {
        send(MotionEvent.ACTION_DOWN, x, y);
        boolean taken = false;
        for (int step = 1; step <= 5; step++) {
            taken = send(MotionEvent.ACTION_MOVE, x + dx * step / 5f, y + dy * step / 5f);
        }
        send(MotionEvent.ACTION_UP, x + dx, y + dy);
        return taken;
    }

    @Test
    public void aDragUpOnALoweredCardRaisesItOnceAndKeepsTheRest() {
        assertTrue("the frame keeps the drag that moved the sheet", drag(500, 1500, 0, -400));
        assertEquals(List.of(true), mMoves);
        assertEquals("the card's content did not scroll", 0, mCard.getScrollY());
    }

    @Test
    public void aDragOnAViewStandingOverTheCardNeverMovesTheSheet() {
        FrameLayout menu = new FrameLayout(mFrame.getContext());
        mFrame.addView(menu, new FrameLayout.LayoutParams(WIDTH, 600, Gravity.BOTTOM));
        lay();
        drag(500, 1700, 0, -400);
        assertEquals(List.of(), mMoves);
    }

    @Test
    public void aDragDownOnARaisedCardScrolledDownLeavesTheSheetRaised() {
        mRaised = true;
        mCard.scrollTo(0, 300);
        drag(500, 1200, 0, 400);
        assertEquals(List.of(), mMoves);
        mCard.scrollTo(0, 0);
        drag(500, 1200, 0, 400);
        assertEquals("at its top, the same drag lowers it", List.of(false), mMoves);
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
        assertEquals(List.of(), mMoves);
    }

    @Test
    public void aSidewaysDragLeavesTheSheet() {
        drag(300, 1500, 400, -60);
        assertEquals(List.of(), mMoves);
    }
}
