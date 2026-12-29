package com.termux.app.assistant.face;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.terminal.StarfieldSky;

import org.junit.Test;

/** The page's stars: the panes' sky as points, the same each time, and dimmer where the chat's words stand. */
public class SheetSkyTest {

    private static final float W = 1080, H = 1900, SCREEN = 2400;

    private static SheetSky of(StarfieldSky.Layer layer, float height) {
        return SheetSky.build(layer, W, height, (1f - layer.ride) * W, SCREEN, true);
    }

    @Test
    public void everyDepthHasStarsAndTheSameOnesEachTime() {
        for (StarfieldSky.Layer layer : StarfieldSky.LAYERS) {
            SheetSky sky = of(layer, H);
            assertTrue(layer.cells + " cells: " + sky.count, sky.count > 8);
            assertArrayEquals(sky.stars, of(layer, H).stars, 0f);
        }
    }

    /** The page's foot goes up with the keyboard: the stars that stay keep their place and their light. */
    @Test
    public void aLowerPageShowsTheSameSky() {
        for (StarfieldSky.Layer layer : StarfieldSky.LAYERS) {
            SheetSky whole = of(layer, H), cut = of(layer, H / 2f);
            assertTrue(cut.count > 0 && cut.count < whole.count);
            for (int i = 0; i < cut.count * SheetSky.STRIDE; i++) assertEquals(whole.stars[i], cut.stars[i], 0f);
        }
    }

    /** A layer that stays behind the page as it slides needs stars past both edges. */
    @Test
    public void aLayerThatStaysBehindReachesPastThePage() {
        for (StarfieldSky.Layer layer : StarfieldSky.LAYERS) {
            float least = Float.MAX_VALUE, most = -Float.MAX_VALUE, spare = (1f - layer.ride) * W;
            SheetSky sky = of(layer, H);
            for (int i = 0; i < sky.count; i++) {
                least = Math.min(least, sky.stars[i * SheetSky.STRIDE]);
                most = Math.max(most, sky.stars[i * SheetSky.STRIDE]);
            }
            float cell = SCREEN / layer.cells;
            assertTrue(layer.cells + ": " + least, least < -spare + 8f * cell);
            assertTrue(layer.cells + ": " + most, most > W + spare - 8f * cell);
        }
    }

    @Test
    public void theSkyIsWholeRoundTheFaceAndQuietBehindTheWords() {
        assertEquals(1f, SheetSky.behindWords(.1f), 0f);
        assertEquals(SheetSky.WORDS, SheetSky.behindWords(.6f), 1e-4f);
        StarfieldSky.Layer near = StarfieldSky.LAYERS[0];
        SheetSky side = SheetSky.build(near, W, H, 0f, SCREEN, false), up = SheetSky.build(near, W, H, 0f, SCREEN, true);
        assertEquals("on its side there is no face", up.stars[2] * SheetSky.WORDS, side.stars[2], 1e-4f);
        for (float at = 0f; at < 1f; at += .05f) assertTrue(SheetSky.behindWords(at + .05f) <= SheetSky.behindWords(at));
    }
}
