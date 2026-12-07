package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Over the Starfield wallpaper the pane's glass already holds the wallpaper's stars, blurred: the
 * pane takes that light off the wallpaper frame it samples before drawing its one sky (spec
 * decision 8: the wallpaper's near layer is not drawn in the glass, the far and mid are drawn
 * once, sharp). The rule is {@link StarfieldSky#starlight}; the slab's refraction program and
 * {@link StarlessFrame} run it on the frame, under the slab's rim and dressing, so the rim stays.
 * The drawn result is checked on a device by {@code StarfieldEffectInstrumentationTest}.
 */
public class StarfieldOneSkyTest {

    /** The window's height, and the frame's: a quarter of it, as the glass's low-res frame. */
    private static final float H = 2400f;
    private static final float FRAME_H = 600f;
    private static final float SKY = 0.04f;
    /** A near star of the wallpaper, as the blurred low-res frame holds it (frame px). */
    private static final float STAR_X = 135f;
    private static final float STAR_Y = 300f;
    private static final float STAR = 0.12f;
    private static final float STAR_SIGMA = 4.5f;
    private static final float GLINT = 0.05f;
    private static final float GLINT_REACH = 12.5f;
    /** The slab's rim: a bright line 2 px wide along the pane's left edge, in frame px. */
    private static final float PANE_LEFT = 120f;
    private static final float RIM = 0.25f;

    /** The wallpaper's blurred near star with its cross glint. */
    private static float star(float x, float y) {
        float dx = x - STAR_X;
        float dy = y - STAR_Y;
        float core = STAR * (float) Math.exp(-(dx * dx + dy * dy) / (2f * STAR_SIGMA * STAR_SIGMA));
        float across = (float) Math.exp(-dy * dy / 3f) * Math.max(0f, 1f - Math.abs(dx) / GLINT_REACH);
        float down = (float) Math.exp(-dx * dx / 3f) * Math.max(0f, 1f - Math.abs(dy) / GLINT_REACH);
        return core + GLINT * (across + down);
    }

    private static float rim(float x) {
        return x >= PANE_LEFT && x < PANE_LEFT + 2f ? RIM : 0f;
    }

    /** A smooth night sky, darker at the bottom. */
    private static final StarfieldSky.Glass SKY_ONLY = (x, y) -> SKY + 0.00002f * (FRAME_H - y);
    private static final StarfieldSky.Glass WITH_STAR = (x, y) -> SKY_ONLY.at(x, y) + star(x, y);

    private static float ring() {
        return StarfieldSky.ringInFrame(H, FRAME_H, H);
    }

    private static float smooth() {
        return StarfieldSky.smoothInFrame(FRAME_H, H);
    }

    @Test
    public void theRingIsReadInTheFramesPixels() {
        assertEquals(StarfieldSky.GLASS_RING * FRAME_H, ring(), 1e-3f);
        assertEquals(StarfieldSky.GLASS_SMOOTH_PX / 4f, smooth(), 1e-6f);
    }

    @Test
    public void theWallpapersNearStarIsTakenOffTheFrame() {
        float worst = 0f;
        for (float y = STAR_Y - 15f; y <= STAR_Y + 15f; y += 0.5f) {
            for (float x = STAR_X - 15f; x <= STAR_X + 15f; x += 0.5f) {
                float left = StarfieldSky.starlessFrame(WITH_STAR, x, y, ring(), smooth())
                    - SKY_ONLY.at(x, y);
                worst = Math.max(worst, Math.abs(left));
            }
        }
        // The star peaks at 0.22 over the sky with its glint; what is left is under a twentieth.
        assertTrue("star light left: " + worst, worst <= 0.01f);
    }

    @Test
    public void aSmoothSkyIsLeftAsItIs() {
        for (float x = 20f; x < 300f; x += 1f) {
            assertEquals(SKY_ONLY.at(x, 100f),
                StarfieldSky.starlessFrame(SKY_ONLY, x, 100f, ring(), smooth()), 1e-3f);
        }
    }

    /**
     * The rim is the slab's own light, drawn after the frame is sampled: it survives the one sky
     * whole. Taken off the composed glass instead (the rule run over the slab's own drawing, as
     * the look once did), the rule reads the hairline as starlight and removes it.
     */
    @Test
    public void aRimHighlightSurvivesOneSky() {
        float y = 450f;
        for (float x = PANE_LEFT; x < PANE_LEFT + 2f; x += 0.5f) {
            float drawn = StarfieldSky.starlessFrame(WITH_STAR, x, y, ring(), smooth()) + rim(x);
            assertEquals("the rim keeps its light at x=" + x, SKY_ONLY.at(x, y) + RIM, drawn, 1e-3f);
        }
        StarfieldSky.Glass composed = (x, yy) -> WITH_STAR.at(x, yy) + rim(x);
        float overComposed = StarfieldSky.starlessFrame(composed, PANE_LEFT + 1f, y, ring(), smooth());
        assertTrue("taken off the composed glass the rim goes: " + overComposed,
            overComposed - SKY_ONLY.at(PANE_LEFT + 1f, y) < RIM * 0.5f);
    }

    /**
     * A frame pixel nearer its edge than the ring keeps its sky: the ring's taps are held inside
     * the frame box, so what lies past the edge (nothing, read as black) is never taken for the
     * sky's floor. Unheld, the rule reads that black and takes the whole sky off.
     */
    @Test
    public void starlightNearTheFrameEdgeKeepsTheSky() {
        float right = 400f;
        StarfieldSky.Glass framed = (x, y) -> x >= 0f && x <= right && y >= 0f && y <= FRAME_H
            ? SKY_ONLY.at(x, y) : 0f;
        assertTrue("the ring reaches past the edge", ring() > 5f);
        for (float x = 0f; x <= 5f; x += 0.5f) {
            float y = 300f;
            assertEquals("kept at x=" + x, SKY_ONLY.at(x, y),
                StarfieldSky.starlessFrame(framed, x, y, ring(), smooth(), 0f, 0f, right, FRAME_H),
                1e-3f);
            assertEquals("kept at the far edge", SKY_ONLY.at(right - x, 5f),
                StarfieldSky.starlessFrame(framed, right - x, 5f, ring(), smooth(), 0f, 0f, right,
                    FRAME_H), 1e-3f);
        }
        assertTrue("unheld, the edge eats the sky",
            StarfieldSky.starlessFrame(framed, 2f, 300f, ring(), smooth()) < SKY_ONLY.at(2f, 300f) * 0.5f);
    }

    @Test
    public void thePlainSlabIsBuiltFromTheRule() {
        String agsl = StarlessFrame.AGSL;
        assertTrue(agsl.contains(StarfieldSky.starlightAgsl("frame", "keepIn")));
        // main's own sample, passed in; four neighbours; the ring's taps: 13 samples a pixel.
        assertEquals(1 + 4 + StarfieldSky.GLASS_RING_TAPS, count(agsl, "frame.eval("));
    }

    @Test
    public void thePaneLookNoLongerTakesLightOffItsOwnGlass() {
        assertEquals("one sample of the glass per pixel", 1,
            count(StarfieldEffect.AGSL, "content.eval("));
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + 1)) n++;
        return n;
    }
}
