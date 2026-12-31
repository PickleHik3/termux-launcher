package com.termux.app.assistant.screen;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.terminal.StarfieldSky;

import org.junit.Test;

/** The page's stars: the panes' sky as points, the same each time, and dimmer where the chat's words stand. */
public class PageSkyTest {

    private static final float W = 1080, H = 1900, SCREEN = 2400;

    private static PageSky of(StarfieldSky.Layer layer, float height) {
        return PageSky.build(layer, W, height, SCREEN, true);
    }

    @Test
    public void everyDepthHasStarsAndTheSameOnesEachTime() {
        for (StarfieldSky.Layer layer : StarfieldSky.LAYERS) {
            PageSky sky = of(layer, H);
            assertTrue(layer.cells + " cells: " + sky.count, sky.count > 8);
            assertArrayEquals(sky.stars, of(layer, H).stars, 0f);
        }
    }

    /** The page's foot goes up with the keyboard: the stars that stay keep their place and their light. */
    @Test
    public void aLowerPageShowsTheSameSky() {
        for (StarfieldSky.Layer layer : StarfieldSky.LAYERS) {
            PageSky whole = of(layer, H), cut = of(layer, H / 2f);
            assertTrue(cut.count > 0 && cut.count < whole.count);
            for (int i = 0; i < cut.count * PageSky.STRIDE; i++) assertEquals(whole.stars[i], cut.stars[i], 0f);
        }
    }

    @Test
    public void theSkyIsWholeRoundTheFaceAndQuietBehindTheWords() {
        assertEquals(1f, PageSky.behindWords(.1f), 0f);
        assertEquals(PageSky.WORDS, PageSky.behindWords(.6f), 1e-4f);
        StarfieldSky.Layer near = StarfieldSky.LAYERS[0];
        PageSky side = PageSky.build(near, W, H, SCREEN, false), up = PageSky.build(near, W, H, SCREEN, true);
        assertEquals("on its side there is no face", up.stars[2] * PageSky.WORDS, side.stars[2], 1e-4f);
        for (float at = 0f; at < 1f; at += .05f) assertTrue(PageSky.behindWords(at + .05f) <= PageSky.behindWords(at));
    }
}
