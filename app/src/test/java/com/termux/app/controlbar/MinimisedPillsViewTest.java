package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class MinimisedPillsViewTest {

    private static final int WIDTH = 400;
    private static final int HEIGHT = 28;

    private final List<Long> mBroughtBack = new ArrayList<>();
    private MinimisedPillsView mView;

    @Before
    public void setUp() {
        mView = new MinimisedPillsView(ApplicationProvider.getApplicationContext(), mBroughtBack::add);
        mView.setPills(new long[] {7, 9}, new int[] {0xFF0000FF, 0xFFFF0000}, new String[] {"a", "b"});
        mView.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        mView.layout(0, 0, WIDTH, HEIGHT);
    }

    private float slotX(int slot) {
        return MinimisedPills.slotLeft(slot, 2, WIDTH, 1f) + MinimisedPills.SLOT_DP / 2f;
    }

    private boolean touch(int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, x, y, 0);
        try {
            return mView.onTouchEvent(event);
        } finally {
            event.recycle();
        }
    }

    @Test
    public void aTouchBesideThePillsIsNotTaken() {
        assertFalse(touch(MotionEvent.ACTION_DOWN, 4f, HEIGHT / 2f));
        assertTrue(mBroughtBack.isEmpty());
    }

    @Test
    public void aTapOnAPillBringsItsPaneBack() {
        assertTrue(touch(MotionEvent.ACTION_DOWN, slotX(1), HEIGHT / 2f));
        touch(MotionEvent.ACTION_UP, slotX(1), HEIGHT / 2f);
        assertEquals(java.util.Collections.singletonList(9L), mBroughtBack);
    }

    @Test
    public void aPullUpBringsItBackOnce() {
        touch(MotionEvent.ACTION_DOWN, slotX(0), HEIGHT - 2f);
        touch(MotionEvent.ACTION_MOVE, slotX(0), -60f);
        touch(MotionEvent.ACTION_MOVE, slotX(0), -90f);
        touch(MotionEvent.ACTION_UP, slotX(0), -90f);
        assertEquals(java.util.Collections.singletonList(7L), mBroughtBack);
    }

    @Test
    public void hiddenPillsKeepTheirPlaceAndNoPillsLeaveNone() {
        mView.setHidden(true);
        assertEquals(View.INVISIBLE, mView.getVisibility());
        mView.setHidden(false);
        assertEquals(View.VISIBLE, mView.getVisibility());
        mView.setPills(new long[0], new int[0], new String[0]);
        assertEquals(View.GONE, mView.getVisibility());
    }
}
