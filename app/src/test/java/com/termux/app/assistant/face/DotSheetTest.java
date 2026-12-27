package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The sheet covers its page wherever the face stands on it, close at the face and wider far out. */
public class DotSheetTest {

    private static final float W = 412f, H = 800f;

    private static DotSheet.Place place(float y, float cell) {
        DotSheet.Place p = new DotSheet.Place();
        p.set(W / 2f, y, cell, DotSheet.bendPx(7.6f, 1f));
        return p;
    }

    /** The distance from a point of the page to the nearest dot. */
    private static float gap(DotSheet s, DotSheet.Place at, float x, float y) {
        float best = Float.MAX_VALUE;
        for (DotSheet.Dots d : new DotSheet.Dots[]{s.face, s.rest}) {
            for (int i = 0; i < d.count; i++) {
                best = Math.min(best, (float) Math.hypot(d.x(i, at) - x, d.y(i, at) - y));
            }
        }
        return best;
    }

    @Test
    public void noPartOfThePageIsBareAtEitherPlaceOrBetween() {
        DotSheet.Place down = place(180f, 7.6f), up = place(120f, 3.8f), mid = new DotSheet.Place();
        mid.between(down, up, 0.5f);
        DotSheet s = DotSheet.build(W, H, down, up);
        for (DotSheet.Place at : new DotSheet.Place[]{down, mid, up}) {
            float worst = 0f;
            for (float y = 0f; y <= H; y += 20f) {
                for (float x = 0f; x <= W; x += 20.6f) worst = Math.max(worst, gap(s, at, x, y));
            }
            assertTrue("the widest bare spot is " + worst, worst < 24f);
        }
    }

    @Test
    public void theDotsAreTheFacesPitchApartRoundItAndNeverCloserFartherOut() {
        DotSheet.Place at = place(180f, 7.6f);
        DotSheet s = DotSheet.build(W, H, at, at);
        // Two neighbours of the grid's middle row, and the nearest dots at the foot of the page.
        int mid = BotRaster.ROWS / 2 * BotRaster.COLS + BotRaster.COLS / 2;
        assertEquals(7.6f, s.face.x(mid + 1, at) - s.face.x(mid, at), 1e-3f);
        assertEquals(at.cx, (s.face.x(mid, at) + s.face.x(mid - 1, at)) / 2f, 1e-3f);
        DotSheet.Dots d = s.rest;
        float least = Float.MAX_VALUE;
        for (int i = 0; i < d.count; i++) {
            if (d.y(i, at) < 700f) continue;
            for (int k = 0; k < i; k++) {
                least = Math.min(least, (float) Math.hypot(d.x(i, at) - d.x(k, at), d.y(i, at) - d.y(k, at)));
            }
        }
        assertTrue("far dots stand " + least + " apart", least > 1.5f * 7.6f);
    }
}
