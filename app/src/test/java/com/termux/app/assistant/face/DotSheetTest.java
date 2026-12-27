package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The sheet covers its page wherever the face stands on it, with every dot near the face and fewer far out. */
public class DotSheetTest {

    private static final float W = 412f, H = 800f;

    private static DotSheet.Place place(float y, float cell) {
        DotSheet.Place p = new DotSheet.Place();
        p.set(W / 2f, y, cell);
        return p;
    }

    private static boolean shows(DotSheet.Dots d, int i, DotSheet.Place at) {
        return DotSheet.alphaOf(d.run[i], DotSheet.thinned(at.cell, 7.6f)) > 0f;
    }

    /** The distance from a point of the page to the nearest dot. */
    private static float gap(DotSheet s, DotSheet.Place at, float x, float y) {
        float best = Float.MAX_VALUE;
        for (DotSheet.Dots d : new DotSheet.Dots[]{s.face, s.rest}) {
            for (int i = 0; i < d.count; i++) {
                if (!shows(d, i, at)) continue;
                best = Math.min(best, (float) Math.hypot(d.x(i, at) - x, d.y(i, at) - y));
            }
        }
        return best;
    }

    @Test
    public void noPartOfThePageIsBareAtEitherPlaceOrBetween() {
        DotSheet.Place down = place(180f, 7.6f), up = place(120f, 3.8f);
        DotSheet s = DotSheet.build(W, H, down, up, true);
        for (float t = 0f; t <= 1f; t += 0.1f) {
            DotSheet.Place at = new DotSheet.Place();
            at.between(down, up, t);
            float worst = 0f;
            for (float y = 0f; y <= H; y += 20f) {
                for (float x = 0f; x <= W; x += 20.6f) worst = Math.max(worst, gap(s, at, x, y));
            }
            assertTrue("the widest bare spot is " + worst + " at " + t, worst < 13f);
        }
    }

    @Test
    public void theDotsAreTheFacesPitchApartRoundItAndTwiceThatFarOutHoweverSmallTheFace() {
        DotSheet.Place down = place(180f, 7.6f), up = place(120f, 3.8f);
        DotSheet s = DotSheet.build(W, H, down, up, true);
        // Two neighbours of the grid's middle row, and the nearest dots at the foot of the page.
        int mid = BotRaster.ROWS / 2 * BotRaster.COLS + BotRaster.COLS / 2;
        assertEquals(7.6f, s.face.x(mid + 1, down) - s.face.x(mid, down), 1e-3f);
        assertEquals(down.cx, (s.face.x(mid, down) + s.face.x(mid - 1, down)) / 2f, 1e-3f);
        for (DotSheet.Place at : new DotSheet.Place[]{down, up}) {
            float least = Float.MAX_VALUE;
            DotSheet.Dots d = s.rest;
            for (int i = 0; i < d.count; i++) {
                if (d.y(i, at) < 600f || !shows(d, i, at)) continue;
                for (int k = 0; k < i; k++) {
                    if (!shows(d, k, at)) continue;
                    least = Math.min(least, (float) Math.hypot(d.x(i, at) - d.x(k, at), d.y(i, at) - d.y(k, at)));
                }
            }
            assertEquals(2f * 7.6f, least, 1e-2f);
        }
    }
}
