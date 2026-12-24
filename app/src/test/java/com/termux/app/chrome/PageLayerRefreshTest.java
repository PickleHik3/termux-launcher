package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.window.UserMotion;

import org.junit.Test;

/** When a frozen pages layer is taken again at rest: rate limited, trailing, never idle. */
public class PageLayerRefreshTest {

    private static final long T = PageLayerRefresh.REFRESH_INTERVAL_MS;

    @Test
    public void nothingIsTakenWithoutARequest() {
        PageLayerRefresh refresh = new PageLayerRefresh();
        assertNotEquals(0L, refresh.waitMs(0));
        assertNotEquals(0L, refresh.waitMs(10 * T));
        assertEquals(-1L, refresh.waitMs(10 * T));
        refresh.taken(1000);
        assertNotEquals(0L, refresh.waitMs(1000 + 10 * T));
        assertEquals(-1L, refresh.waitMs(1000 + 10 * T));
    }

    @Test
    public void theFirstRequestIsTakenAtOnce() {
        PageLayerRefresh refresh = new PageLayerRefresh();
        refresh.request(0);
        assertEquals(0L, refresh.waitMs(5));
        assertEquals(0L, refresh.waitMs(5));
    }

    @Test
    public void atMostOneCapturePerInterval() {
        PageLayerRefresh refresh = new PageLayerRefresh();
        refresh.request(0);
        refresh.taken(1000);
        refresh.request(0);
        assertNotEquals(0L, refresh.waitMs(1000));
        assertNotEquals(0L, refresh.waitMs(1000 + T - 1));
        assertEquals(T - 1, refresh.waitMs(1001));
        assertEquals(0L, refresh.waitMs(1000 + T));
    }

    @Test
    public void aRequestInsideTheIntervalIsTakenWhenItEnds() {
        PageLayerRefresh refresh = new PageLayerRefresh();
        refresh.request(0);
        refresh.taken(1000);
        // Many changes inside the interval are one trailing capture.
        for (long at = 1010; at < 1000 + T; at += 40) refresh.request(0);
        assertEquals(T - 100, refresh.waitMs(1100));
        assertEquals(0L, refresh.waitMs(1000 + T));
        refresh.taken(1000 + T);
        assertFalse(refresh.requested());
        assertEquals(-1L, refresh.waitMs(1000 + 2 * T));
    }

    @Test
    public void aRequestLongAfterTheLastCaptureIsDueAtOnce() {
        PageLayerRefresh refresh = new PageLayerRefresh();
        refresh.request(0);
        refresh.taken(1000);
        refresh.request(0);
        assertEquals(0L, refresh.waitMs(1000 + 20 * T));
        assertEquals(0L, refresh.waitMs(1000 + 20 * T));
    }

    @Test
    public void aHeldLayerWaitsForTheGestureAndItsSettle() {
        PageLayerRefresh refresh = new PageLayerRefresh();
        UserMotion motion = new UserMotion();
        long lift = 1200;
        for (long at = 1000; at <= lift; at += 10) {
            motion.onInput(at);
            refresh.request(at);
            assertNotEquals(0L, refresh.waitMs(at, motion));
        }
        assertEquals(1L, refresh.waitMs(lift + UserMotion.SETTLE_MS - 1, motion));
        assertEquals(0L, refresh.waitMs(lift + UserMotion.SETTLE_MS, motion));
    }

    @Test
    public void resetStartsOver() {
        PageLayerRefresh refresh = new PageLayerRefresh();
        refresh.request(0);
        refresh.taken(1000);
        refresh.reset();
        refresh.request(0);
        assertEquals(0L, refresh.waitMs(1001));
    }

    @Test
    public void onlyAnInvalidationTheGlassDidNotCauseIsAContentChange() {
        assertTrue(PageLayerRefresh.isContentChange(false));
        assertFalse(PageLayerRefresh.isContentChange(true));
    }
}
