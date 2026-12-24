package com.termux.app.window;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Work nobody waits for runs between gestures, and is never held for good. */
public class UserMotionTest {

    @Test
    public void nothingWaitsBeforeTheFirstTouch() {
        assertEquals(0L, new UserMotion().waitMs(0, 0));
    }

    @Test
    public void workWaitsForTheSettleAfterTheLastInput() {
        UserMotion motion = new UserMotion();
        motion.onInput(1000);
        assertEquals(UserMotion.SETTLE_MS - 100, motion.waitMs(1000, 1100));
        motion.onInput(1100);
        assertEquals(UserMotion.SETTLE_MS, motion.waitMs(1000, 1100));
        assertFalse(motion.underWay(1100 + UserMotion.SETTLE_MS));
        assertEquals(0L, motion.waitMs(1000, 1100 + UserMotion.SETTLE_MS));
    }

    @Test
    public void aFingerThatNeverStopsHoldsWorkNoLongerThanTheLimit() {
        UserMotion motion = new UserMotion();
        long at = 1000;
        for (; at < 1000 + UserMotion.HOLD_LIMIT_MS; at += 11) {
            motion.onInput(at);
            assertTrue(motion.waitMs(1000, at) > 0);
        }
        motion.onInput(at);
        assertEquals(0L, motion.waitMs(1000, at));
    }
}
