package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.RectF;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Now playing on one line: where its parts stand and how its title goes round. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class MediaTitleLayoutTest {

    private static final float ROUND = MediaTitleLayout.roundPx(230f, 1f);
    private static final long PASS = (long) (ROUND / MediaTitleLayout.SPEED_DP * 1000f);

    @Test
    public void theTitleRestsGoesRoundOnceAndRestsAgain() {
        long rest = MediaTitleLayout.REST_MS;
        assertEquals(0f, MediaTitleLayout.gonePx(rest - 1, ROUND, 1f), 0f);
        assertEquals("nothing is drawn before it sets off", rest - 100, MediaTitleLayout.nextMs(100, ROUND, 1f));
        assertEquals(MediaTitleLayout.SPEED_DP, MediaTitleLayout.gonePx(rest + 1_000, ROUND, 1f), 0.5f);
        assertEquals(MediaTitleLayout.FRAME_MS, MediaTitleLayout.nextMs(rest + 1_000, ROUND, 1f));
        assertEquals("round, its start stands where it did", ROUND, MediaTitleLayout.gonePx(rest + PASS, ROUND, 1f), 1f);
        assertEquals(0f, MediaTitleLayout.gonePx(rest + PASS + 200, ROUND, 1f), 0f);
    }

    @Test
    public void theFadeAtItsStartIsOutAtRestAndInOnTheWay() {
        assertEquals(0, MediaTitleLayout.fadeStep(0f, ROUND, 1f));
        assertEquals(MediaTitleLayout.FADE_STEPS, MediaTitleLayout.fadeStep(60f, ROUND, 1f));
        assertEquals(0, MediaTitleLayout.fadeStep(ROUND, ROUND, 1f));
    }

    @Test
    public void aNarrowPillKeepsTheCoverAloneAndTheOpenCardGivesItsPlaceToTheTitle() {
        MediaTitleLayout layout = new MediaTitleLayout();
        layout.place(new RectF(0f, 0f, 40f, 24f), 1f, 0f);
        assertTrue(layout.title.isEmpty());
        assertEquals(20f, layout.art.centerX(), 0.01f);
        RectF pill = new RectF(100f, 0f, 260f, 24f);
        layout.place(pill, 1f, 0f);
        assertFalse(layout.title.isEmpty());
        assertTrue(layout.title.left > layout.art.right);
        float beside = layout.title.left;
        layout.place(pill, 1f, 1f);
        assertTrue(layout.title.left < beside);
        assertTrue(layout.bars.left >= pill.left && layout.bars.right <= pill.right);
        assertEquals(layout.bars.right, layout.bars.left + layout.barCount * layout.barStep
            - (layout.barStep - layout.barWidth), 0.5f);
    }
}
