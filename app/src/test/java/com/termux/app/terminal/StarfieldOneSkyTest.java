package com.termux.app.terminal;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Over the Starfield wallpaper the pane's glass already holds the wallpaper's stars, blurred: the
 * pane takes that light off before drawing its one sky (spec decision 8: the wallpaper's near
 * layer is not drawn in the glass, the far and mid are drawn once, sharp). The rule is
 * {@link StarfieldSky#starlessGlass}, which {@link StarfieldEffect}'s AGSL is built from; the
 * drawn result is checked on a device by {@code StarfieldEffectInstrumentationTest}.
 */
public class StarfieldOneSkyTest {

    private static final float H = 2400f;
    private static final float SKY = 0.04f;
    private static final float GRAIN = 0.01f;
    /** A near star of the wallpaper, as the blurred low-res glass shows it. */
    private static final float STAR_X = 540f;
    private static final float STAR_Y = 1200f;
    private static final float STAR = 0.12f;
    private static final float STAR_SIGMA = 18f;
    private static final float GLINT = 0.05f;
    private static final float GLINT_REACH = 50f;

    /** Film grain: a fixed pattern in -GRAIN..GRAIN per px. */
    private static float grain(float x, float y) {
        int ix = Math.round(x);
        int iy = Math.round(y);
        int h = ix * 374761393 + iy * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h >>> 8) & 0xFFFF) / 65535f * 2f * GRAIN - GRAIN;
    }

    /** The wallpaper's blurred near star with its cross glint. */
    private static float star(float x, float y) {
        float dx = x - STAR_X;
        float dy = y - STAR_Y;
        float core = STAR * (float) Math.exp(-(dx * dx + dy * dy) / (2f * STAR_SIGMA * STAR_SIGMA));
        float across = (float) Math.exp(-dy * dy / 50f) * Math.max(0f, 1f - Math.abs(dx) / GLINT_REACH);
        float down = (float) Math.exp(-dx * dx / 50f) * Math.max(0f, 1f - Math.abs(dy) / GLINT_REACH);
        return core + GLINT * (across + down);
    }

    private static final StarfieldSky.Glass PLAIN = (x, y) -> SKY + grain(x, y);
    private static final StarfieldSky.Glass WITH_STAR = (x, y) -> SKY + grain(x, y) + star(x, y);

    private static float ring() {
        return StarfieldSky.GLASS_RING * H;
    }

    @Test
    public void theWallpapersNearStarIsTakenOffTheGlass() {
        float worst = 0f;
        for (float y = STAR_Y - 60f; y <= STAR_Y + 60f; y += 3f) {
            for (float x = STAR_X - 60f; x <= STAR_X + 60f; x += 3f) {
                float drawn = StarfieldSky.starlessGlass(WITH_STAR, x, y, ring());
                float left = drawn - (SKY + grain(x, y));
                worst = Math.max(worst, Math.abs(left));
            }
        }
        // The star peaks at 0.22 over the sky with its glint; what is left is within the grain.
        assertTrue("star light left: " + worst, worst <= 2f * GRAIN);
        assertTrue(STAR + 2f * GLINT > 10f * worst);
    }

    @Test
    public void aSkyWithoutStarsKeepsItsGrain() {
        float worst = 0f;
        float drawnSpread = 0f;
        for (float x = 100f; x < 300f; x += 1f) {
            float drawn = StarfieldSky.starlessGlass(PLAIN, x, 400f, ring());
            float glass = PLAIN.at(x, 400f);
            assertTrue("never brighter than the glass", drawn <= glass + 1e-6f);
            worst = Math.max(worst, glass - drawn);
            drawnSpread = Math.max(drawnSpread, Math.abs(drawn - SKY));
        }
        assertTrue("at most a grain's darkening: " + worst, worst <= 2f * GRAIN);
        assertTrue("the grain's texture stays", drawnSpread > GRAIN * 0.5f);
    }

    @Test
    public void thePaneLookIsBuiltFromTheRule() {
        String agsl = StarfieldEffect.AGSL;
        assertTrue(agsl.contains("float3 starless("));
        assertTrue(agsl.contains(Float.toString(StarfieldSky.GLASS_RING) + " * hgt"));
        assertTrue(agsl.contains("i < " + StarfieldSky.GLASS_RING_TAPS + ";"));
        assertTrue(agsl.contains("float d = " + Float.toString(StarfieldSky.GLASS_SMOOTH_PX)));
        assertTrue("only over the Starfield", agsl.contains("if (uOneSky > 0.5 && a > 0.0) g = starless("));
    }
}
