package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** What the scene's frame is blurred at follows the glass that has drawn it ({@link SceneGlassList}). */
public class SceneGlassListTest {

    private int mRedrawn;
    private final LiveSceneFrame.Surface mDock = () -> mRedrawn++;
    private final LiveSceneFrame.Surface mWindow = () -> mRedrawn++;
    private final SceneGlassList mGlass = new SceneGlassList();

    @Test
    public void theSmallestBlurOfTheGlassThatDrewWins() {
        mGlass.drew(mDock, 25);
        mGlass.drew(mWindow, 8);
        assertEquals(8, mGlass.smallestBlurDp());
    }

    @Test
    public void glassThatAsksForNoBlurHasNoSay() {
        mGlass.drew(mWindow, 0);
        assertEquals(0, mGlass.smallestBlurDp());
        mGlass.drew(mDock, 25);
        assertEquals(25, mGlass.smallestBlurDp());
    }

    @Test
    public void aSurfaceStandsOnceWithTheBlurItWearsNow() {
        mGlass.drew(mWindow, 8);
        mGlass.drew(mWindow, 25);
        assertEquals("a slider moved up", 25, mGlass.smallestBlurDp());
        mGlass.redraw();
        assertEquals(1, mRedrawn);
    }

    @Test
    public void glassThatHasLeftTheScreenDropsOutWithTheNextFrame() {
        mGlass.drew(mDock, 25);
        mGlass.drew(mWindow, 8);
        mGlass.redraw();
        assertEquals(2, mRedrawn);
        mGlass.drew(mDock, 25);
        assertEquals(25, mGlass.smallestBlurDp());
    }

    @Test
    public void aNewcomerIsGlassThatDrewNeitherThisFrameNorTheOneBefore() {
        assertTrue(mGlass.drew(mDock, 25));
        assertFalse(mGlass.drew(mDock, 25));
        mGlass.redraw();
        assertFalse("redrawn for the new frame", mGlass.drew(mDock, 25));
        assertTrue(mGlass.drew(mWindow, 25));
        mGlass.redraw();
        mGlass.redraw();
        assertTrue("gone for a whole frame", mGlass.drew(mDock, 25));
    }

    @Test
    public void moreGlassThanItHoldsIsLeftOut() {
        for (int i = 0; i < 40; i++) mGlass.drew(new LiveSceneFrame.Surface() {
            @Override public void invalidateLive() { mRedrawn++; }
        }, 25);
        mGlass.redraw();
        assertEquals(32, mRedrawn);
    }
}
