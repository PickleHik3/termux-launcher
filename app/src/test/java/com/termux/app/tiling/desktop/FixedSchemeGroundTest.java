package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.view.ContrastFloor;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** Text in a fixed scheme reads on what its pane shows, whichever way the ink has to go. */
@RunWith(RobolectricTestRunner.class)
public class FixedSchemeGroundTest {
    private static final int BLACK = 0xFF000000, WHITE = 0xFFFFFFFF;
    private static final int CREAM = 0xFFFDF6E3, SLATE = 0xFF586E75;
    private static final int BRIGHT = 0xFFC8D27A, NIGHT = 0xFF101820;

    private static int drawn(FixedSchemeGround ground, int color) {
        ContrastFloor.Memo floor = new ContrastFloor.Memo();
        floor.setBackdrop(ground.surface);
        floor.setHeldPale(ground.heldPale);
        return floor.text(color);
    }

    private static void assertReads(FixedSchemeGround ground, int color) {
        double contrast = ContrastFloor.contrast(drawn(ground, color), ground.surface);
        assertTrue("contrast " + contrast, contrast >= ContrastFloor.TEXT - 0.05);
    }

    @Test
    public void aDarkSchemeKeepsItsOwnTextWhereItsBackgroundShows() {
        FixedSchemeGround frosted = FixedSchemeGround.of(BLACK, WHITE, BRIGHT, 153, 0);
        assertEquals(WHITE, drawn(frosted, WHITE));
        assertReads(frosted, WHITE);
        // Thin glass the Look may thicken.
        FixedSchemeGround lifted = FixedSchemeGround.of(BLACK, WHITE, WHITE, 60, 100);
        assertEquals(WHITE, drawn(lifted, WHITE));
        assertReads(lifted, WHITE);
    }

    /** Clear and Prism show the wallpaper: white held there read 1.9:1. */
    @Test
    public void aDarkSchemeOnSeeThroughGlassReadsOverABrightWallpaper() {
        for (int alpha : new int[] {0, 20, 117})
            for (int wallpaper : new int[] {BRIGHT, WHITE})
                assertReads(FixedSchemeGround.of(BLACK, WHITE, wallpaper, alpha, 0), WHITE);
    }

    @Test
    public void aLightSchemeReadsOnItsPaperAndOnADarkWallpaper() {
        FixedSchemeGround paper = FixedSchemeGround.of(CREAM, SLATE, NIGHT, 255, 0);
        assertEquals(SLATE, drawn(paper, SLATE));
        assertReads(FixedSchemeGround.of(CREAM, SLATE, NIGHT, 20, 0), SLATE);
    }
}
