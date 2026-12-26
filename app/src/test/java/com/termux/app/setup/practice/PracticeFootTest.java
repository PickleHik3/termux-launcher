package com.termux.app.setup.practice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** The practice card's last row keeps every word at its full width, however little room there is. */
@RunWith(RobolectricTestRunner.class)
public final class PracticeFootTest {

    private final PracticeFoot mFoot = new PracticeFoot(RuntimeEnvironment.getApplication());
    private final View mCount = add(60, 20);
    private final View mLeave = add(150, 48);
    private final View mShow = add(110, 48);

    @Test
    public void everythingStandsOnOneLineWhereItFits() {
        lay(320);
        assertEquals(48, mFoot.getHeight());
        assertEquals(0, mCount.getLeft());
        assertEquals(320, mShow.getRight());
        assertEquals(mShow.getLeft(), mLeave.getRight());
    }

    @Test
    public void theCountTakesALineOfItsOwnBeforeItIsSqueezed() {
        lay(319);
        assertEquals(60, mCount.getWidth());
        assertTrue(mCount.getTop() > 0);
        assertTrue(mCount.getBottom() <= mLeave.getTop());
        assertEquals(mLeave.getTop(), mShow.getTop());
        assertEquals(mFoot.getHeight(), mShow.getBottom());
    }

    @Test
    public void buttonsThatDoNotFitSideBySideStandUnderEachOther() {
        lay(200);
        assertTrue(mCount.getBottom() <= mLeave.getTop());
        assertTrue(mLeave.getBottom() <= mShow.getTop());
        assertEquals(150, mLeave.getWidth());
        assertEquals(mFoot.getHeight(), mShow.getBottom());
    }

    @Test
    public void theLastCardHasOnlyItsButton() {
        mCount.setLayoutParams(new ViewGroup.LayoutParams(0, 20));
        mShow.setVisibility(View.GONE);
        lay(200);
        assertEquals(48, mFoot.getHeight());
        assertEquals(200, mLeave.getRight());
    }

    private View add(int width, int height) {
        View view = new View(RuntimeEnvironment.getApplication());
        mFoot.addView(view, new ViewGroup.LayoutParams(width, height));
        return view;
    }

    private void lay(int width) {
        mFoot.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        mFoot.layout(0, 0, width, mFoot.getMeasuredHeight());
    }
}
