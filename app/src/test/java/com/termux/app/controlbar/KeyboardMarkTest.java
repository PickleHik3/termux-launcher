package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** The keyboard's mark on its peek card: its room over every navigation, and what a touch on it does. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class KeyboardMarkTest {

    private static final float D = 2.625f;
    private static final int BAND = Math.round(KeyboardHandle.BAND_DP * D);

    private static int px(float dp) {
        return Math.round(dp * D);
    }

    /** The card's top over a navigation, as ControlBarLayout asks it: kept band, gesture and what Android draws. */
    private static int top(int kept, int gesture, int drawn) {
        return KeyboardHandle.peekTopPx(kept, Math.max(gesture, KeyboardHandle.markFootPx(drawn, D)), BAND);
    }

    @Test
    public void theMarkStandsClearOfWhatAndroidDrawsAndInsideTheCard() {
        // gesture pill, a low pill's inset, buttons, buttons hidden, no navigation at all
        int[][] navigation = {{px(24), px(32), px(14)}, {px(16), px(24), px(14)}, {px(48), px(48), px(48)},
            {0, px(24), 0}, {0, 0, 0}};
        for (int[] n : navigation) {
            int top = top(n[0], n[1], n[2]);
            float center = KeyboardHandle.markCenterPx(n[2], top, D);
            float half = KeyboardHandle.MARK_HEIGHT_DP * D / 2f;
            assertTrue("clear of Android at " + n[2], center - half >= n[2] + D - 1f);
            assertTrue("inside the card at " + n[2], center + half <= top - 3f * D + 1f);
        }
    }

    @Test
    public void onlyAButtonBarMakesTheCardTaller() {
        assertEquals("a gesture pill leaves room", px(32) + BAND, top(px(24), px(32), px(14)));
        assertEquals("over buttons", px(48) + px(19), top(px(48), px(48), px(48)), 1);
    }

    @Test
    public void whatAndroidDrawsIsItsButtonsOrItsPillOrNothing() {
        assertEquals(px(48), KeyboardHandle.navigationDrawnPx(px(48), px(48), true, D));
        assertEquals(px(14), KeyboardHandle.navigationDrawnPx(px(24), 0, true, D));
        assertEquals("a phone that hides its pill", 0, KeyboardHandle.navigationDrawnPx(0, 0, true, D));
        assertEquals("Full screen", 0, KeyboardHandle.navigationDrawnPx(px(48), px(48), false, D));
    }

    @Test
    public void theHairlineTakesOverAsTheKeyboardPassesTheBand() {
        int foot = 84;
        assertEquals("no keyboard", 0f, KeyboardHandle.lineShare(-1f, foot, BAND), 0f);
        assertEquals("under the band", 0f, KeyboardHandle.lineShare(foot, foot, BAND), 0f);
        assertEquals("half way", .5f, KeyboardHandle.lineShare(foot + BAND / 2f, foot, BAND), .01f);
        assertEquals("at the hand-off", 1f, KeyboardHandle.lineShare(foot + BAND, foot, BAND), 0f);
    }

    private final List<String> mHeard = new ArrayList<>();
    private int mWidth;
    private int mFoot;
    private float mMark;

    /** A card over a gesture pill, its density the test's own. */
    private KeyboardPeekView card() {
        Context context = ApplicationProvider.getApplicationContext();
        float d = context.getResources().getDisplayMetrics().density;
        KeyboardPeekView card = new KeyboardPeekView(context, new KeyboardHandle.Listener() {
            @Override public void onSwiped(@NonNull KeyboardHandle.Swipe swipe) { mHeard.add(swipe.name()); }
            @Override public int onDragBegin(boolean opening) { mHeard.add("DRAG"); return 0; }
        });
        int band = Math.round(8 * d), drawn = Math.round(14 * d);
        mFoot = Math.round(32 * d);
        mWidth = Math.round(400 * d);
        int height = mFoot + band;
        card.setFoot(mFoot, band, mFoot, drawn);
        card.setDrawnRows(mFoot, mFoot, true);
        card.layout(0, 0, mWidth, height);
        mMark = height - KeyboardHandle.markCenterPx(drawn, height, d);
        return card;
    }

    private static boolean touch(KeyboardPeekView card, float x, float fromY, float toY) {
        boolean taken = card.onTouchEvent(MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, x, fromY, 0));
        if (taken) {
            card.onTouchEvent(MotionEvent.obtain(0L, 20L, MotionEvent.ACTION_MOVE, x, (fromY + toY) / 2f, 0));
            card.onTouchEvent(MotionEvent.obtain(0L, 40L, MotionEvent.ACTION_UP, x, toY, 0));
        }
        return taken;
    }

    @Test
    public void aTapAnywhereOnTheMarkBringsTheKeyboard() {
        KeyboardPeekView card = card();
        float d = card.getResources().getDisplayMetrics().density;
        for (float dy : new float[] {-6f, 0f, 6f}) {
            mHeard.clear();
            assertTrue(touch(card, mWidth / 2f + 30f * d, mMark + dy * d, mMark + dy * d));
            assertEquals("tap " + dy + " dp from its middle", "[UP]", mHeard.toString());
        }
    }

    @Test
    public void aSwipeFromTheMarksLowerPartAndATouchBesideItAreAndroids() {
        KeyboardPeekView card = card();
        float d = card.getResources().getDisplayMetrics().density;
        touch(card, mWidth / 2f, mMark + 3f * d, mMark - 90f * d);
        assertEquals("a swipe there raises nothing", "[]", mHeard.toString());
        assertFalse("beside it", touch(card, mWidth / 4f, mMark + 3f * d, mMark + 3f * d));
        assertFalse("on Android's pill", touch(card, mWidth / 2f, card.getHeight() - 10f * d, card.getHeight() - 10f * d));
        touch(card, mWidth / 4f, 3f * d, -90f * d);
        assertEquals("the band's own pull carries the keyboard", "[DRAG, UP]", mHeard.toString());
    }

    /** Over buttons the card grows for the mark, and that room is its own: a pull starts on the mark there. */
    @Test
    public void overButtonsAPullStartsOnTheMarkToo() {
        KeyboardPeekView card = card();
        float d = card.getResources().getDisplayMetrics().density;
        int buttons = Math.round(48 * d), foot = KeyboardHandle.markFootPx(buttons, d), band = Math.round(8 * d);
        card.setFoot(foot, band, buttons, buttons);
        card.setDrawnRows(foot, foot, true);
        card.layout(0, 0, mWidth, foot + band);
        float mark = card.getHeight() - KeyboardHandle.markCenterPx(buttons, card.getHeight(), d);
        touch(card, mWidth / 2f, mark + 5f * d, mark - 90f * d);
        assertEquals("[DRAG, UP]", mHeard.toString());
        assertFalse("the buttons are Android's", touch(card, mWidth / 2f, foot + band - 40f * d, foot + band - 40f * d));
    }
}
