package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class LivePictureRadiusTest {

    /** Full-scale sigma the live blur lands on for a RenderEffect radius R on the quarter node. */
    private static float liveSigma(float radius) {
        return LivePicture.SKIA_SIGMA_SLOPE * radius + LivePicture.SKIA_SIGMA_BASE * LivePicture.SCALE;
    }

    @Test
    public void matchesTheStoredSigmaUnderTheScriptCap() {
        float stored = 18.375f; // 7 dp at 2.625, stored at half size (f = 2)
        assertEquals(0.4f * stored + 0.6f * 2f, liveSigma(LivePicture.renderEffectRadius(stored)), 1e-3f);
    }

    @Test
    public void countsTheStoredDownsampleAboveTheCap() {
        float stored = 60f; // f = 3
        assertEquals(0.4f * stored + 0.6f * 3f, liveSigma(LivePicture.renderEffectRadius(stored)), 1e-3f);
    }

    @Test
    public void neverNegativeAndZeroStaysZero() {
        assertEquals(0f, LivePicture.renderEffectRadius(0f), 0f);
        assertEquals(0f, LivePicture.renderEffectRadius(1f), 0f);
    }

    /** Full-scale sigma of the top-up blur at radius r on the quarter-scale scene ground (0: none). */
    private static float topUpSigma(float quarterRadius) {
        return quarterRadius <= 0f ? 0f
            : LivePicture.SCALE * (LivePicture.SKIA_SIGMA_SLOPE * quarterRadius + LivePicture.SKIA_SIGMA_BASE);
    }

    @Test
    public void overAMovingWallpaperTheGlassEndsAtTheBlurItHasOverAPhoto() {
        // Clear on Home on pong: 7 dp at 2.625. The scene frame already carries some of the blur;
        // the glass adds only the rest, so the two together land where the stored frame does.
        float stored = 18.375f;
        float own = LivePicture.storedSigmaPx(stored);
        for (float frame : new float[] {2f, 4f, 6f}) {
            float added = topUpSigma(LivePicture.sceneTopUpRadius(stored, frame));
            assertEquals(own, (float) Math.sqrt(frame * frame + added * added), 1e-2f);
        }
    }

    @Test
    public void aFrameBlurredAtTheGlassOwnRadiusOrMoreGetsNothingMore() {
        // Before: a frame blurred at 41 dp (the Terminal's own Blur) was blurred again at the whole
        // 7 dp of a Clear widget, a wash far softer than Clear over a photo.
        float stored = 18.375f;
        assertEquals(0f, LivePicture.sceneTopUpRadius(stored, LivePicture.storedSigmaPx(stored)), 0f);
        assertEquals(0f, LivePicture.sceneTopUpRadius(stored, LivePicture.storedSigmaPx(107.6f)), 0f);
    }

    @Test
    public void anUnblurredFrameGetsTheWholeLiveRadius() {
        assertEquals(LivePicture.renderEffectRadius(18.375f) / LivePicture.SCALE,
            LivePicture.sceneTopUpRadius(18.375f, 0f), 1e-4f);
        assertEquals(0f, LivePicture.sceneTopUpRadius(0f, 3f), 0f);
    }
}
