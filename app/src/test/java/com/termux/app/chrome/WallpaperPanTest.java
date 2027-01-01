package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowLooper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** The wallpaper goes with the place in front: under the finger with a slide, by itself without one. */
@RunWith(RobolectricTestRunner.class)
public class WallpaperPanTest {

    private static final int W = 1000;
    private static final int H = 2000;

    private final class Place implements WallpaperPan.Host {
        float column;
        float row;
        int homePages = 3;
        boolean still;
        int drawn;
        final List<Float> placed = new ArrayList<>();
        /** Where the picture was said to stand still, across and down. */
        final List<String> rests = new ArrayList<>();
        // A picture of three screens by two, Home's view in the middle of the top: 500 px to each side, 250 below.
        WallpaperFrame frame = WallpaperFrame.of(0, 0, W, H, true,
            new WallCanvasRecord(3 * W, 2 * H, new int[] {W, 0, 2 * W, H}, 0, 0, null), null, 0, 0);

        @Override public float column() { return column; }
        @Override public float row() { return row; }
        @Override public int homePages() { return homePages; }
        @NonNull @Override public WallpaperFrame frame() { return frame; }
        @Override public int widthPx() { return W; }
        @Override public int heightPx() { return H; }
        @Override public boolean reducedMotion() { return still; }
        @Override public float springTime() { return 1f; }
        @Override public void placed(float column, float row) { placed.add(column); }
        @Override public void restsAt(float acrossPx, float downPx) { rests.add(acrossPx + " " + downPx); }
        @Override public void redraw(boolean pagesReaimed) { drawn++; }
    }

    private final Place mPlace = new Place();
    private final WallpaperParallax mOffset = new WallpaperParallax();
    private final WallpaperPan mPan = new WallpaperPan(mOffset, mPlace);

    /** The animator's clock moves only as the test moves it. */
    @Before public void setUp() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
    }

    private void go(float column, float row) {
        mPlace.column = column;
        mPlace.row = row;
    }

    private static void pass(long ms) {
        for (long at = 0; at < ms; at += 16) ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS);
    }

    @Test public void aSlideTakesThePictureAlong() {
        go(1f, 1f);
        mPan.follow(false);
        assertEquals(125f, mOffset.offsetPx(), 0.01f);
        assertEquals(200f, mOffset.offsetYPx(), 0.01f);
        assertTrue(mPan.atRest());
        go(1.5f, 1f);
        mPan.follow(false);
        assertEquals(187.5f, mOffset.offsetPx(), 0.01f);
        assertFalse("half way it is not at rest", mPan.atRest());
    }

    /** What stands on the screen is judged on the part it rests on, so it hears of that and of nothing on the way. */
    @Test public void whereThePictureRestsIsSaidAtTheEndOfASlideAndOfAGlide() {
        go(1f, 1f);
        mPan.follow(false);
        assertEquals(java.util.Collections.singletonList("125.0 200.0"), mPlace.rests);
        mPlace.rests.clear();
        for (float at = 1.1f; at < 1.95f; at += 0.1f) {
            go(at, 1f);
            mPan.follow(false);
        }
        assertEquals("a slide", java.util.Collections.emptyList(), mPlace.rests);
        go(2f, 1f);
        mPan.follow(false);
        assertEquals(java.util.Collections.singletonList("250.0 200.0"), mPlace.rests);
        mPlace.rests.clear();
        go(1f, 1f);
        mPan.glide();
        pass(60);
        assertEquals("a glide", java.util.Collections.emptyList(), mPlace.rests);
        pass(3000);
        assertEquals(java.util.Collections.singletonList("125.0 200.0"), mPlace.rests);
    }

    @Test public void nothingIsDrawnAgainWhereNothingMoved() {
        go(1f, 0f);
        mPan.follow(false);
        int drawn = mPlace.drawn;
        mPan.follow(false);
        assertEquals(drawn, mPlace.drawn);
    }

    @Test public void aWindowClosedBeforeThisOneHasThePictureGlide() {
        go(3f, 1f);
        mPan.follow(false);
        go(2f, 1f);
        mPan.glide();
        assertEquals("it starts where it stood", 375f, mOffset.offsetPx(), 1f);
        assertFalse(mPan.atRest());
        pass(60);
        assertTrue("it is on its way: " + mOffset.offsetPx(), mOffset.offsetPx() < 374f && mOffset.offsetPx() > 250f);
        pass(3000);
        assertEquals(250f, mOffset.offsetPx(), 0.01f);
        assertTrue(mPan.atRest());
    }

    /** A Workspace above it closed: the picture goes up a row from where it stood, and not to the side. */
    @Test public void anotherNumberHasThePictureGlideUpToo() {
        go(2f, 2f);
        mPan.follow(false);
        float stood = mOffset.offsetYPx();
        go(2f, 1f);
        mPan.glide();
        assertEquals("it starts where it stood", stood, mOffset.offsetYPx(), 1f);
        pass(60);
        assertTrue("it is on its way: " + mOffset.offsetYPx(), mOffset.offsetYPx() < stood && mOffset.offsetYPx() > stood / 2);
        assertEquals("not to the side", 250f, mOffset.offsetPx(), 0.01f);
        pass(3000);
        assertEquals(stood / 2, mOffset.offsetYPx(), 0.01f);
        assertEquals(250f, mOffset.offsetPx(), 0.01f);
        assertTrue(mPan.atRest());
    }

    /** A shader, a video and the Starfield look draw themselves: with no picture behind them they glide too. */
    @Test public void aWallpaperThatDrawsItselfGlidesToo() {
        mPlace.frame = WallpaperFrame.of(0, 0, W, H, true, null, null, 0, 0);
        go(2f, 1f);
        mPan.follow(false);
        mPlace.placed.clear();
        go(1f, 1f);
        mPan.glide();
        pass(60);
        float half = mPlace.placed.get(mPlace.placed.size() - 1);
        assertTrue("on its way: " + half, half > 1f && half < 2f);
        pass(3000);
        assertEquals(1f, mPlace.placed.get(mPlace.placed.size() - 1), 0f);
    }

    /** Layers are looked at once a slide has ended, so they hear of its last frame also where the picture stands. */
    @Test public void whereThePictureEndsTheSlidesLastFrameIsStillSaid() {
        go(5f, 0f);
        mPan.follow(false);
        int drawn = mPlace.drawn;
        go(5.5f, 0f);
        mPan.follow(false);
        go(6f, 0f);
        mPan.follow(false);
        assertEquals("the picture stands at its edge", drawn, mPlace.drawn);
        assertEquals(6f, mPlace.placed.get(mPlace.placed.size() - 1), 0f);
        assertTrue(mPan.atRest());
    }

    @Test public void aSwipeDuringAGlideTakesThePictureAlong() {
        go(3f, 0f);
        mPan.follow(false);
        go(1f, 0f);
        mPan.glide();
        pass(60);
        float glides = mOffset.offsetPx();
        go(0.5f, 0f);
        mPan.follow(false);
        assertEquals("by what the finger went", glides - 62.5f, mOffset.offsetPx(), 0.01f);
        pass(3000);
        assertEquals(62.5f, mOffset.offsetPx(), 0.01f);
    }

    @Test public void aHomePageLessHasThePictureGlideToo() {
        go(2f, 0f);
        mPan.follow(false);
        go(1f, 0f);
        mPlace.homePages = 2;
        mPan.follow(false);
        assertEquals("no jump", 250f, mOffset.offsetPx(), 1f);
        pass(3000);
        assertEquals(125f, mOffset.offsetPx(), 0.01f);
    }

    /** In the middle of the change the place in front is told by its old number: nothing of that shows. */
    @Test public void whatIsSaidBeforeTheNewPagesShowMovesNothing() {
        go(1f, 0f);
        mPan.follow(false);
        mPlace.placed.clear();
        mPlace.homePages = 2;
        go(2f, 0f);
        mPan.follow(false);
        mPan.glide();
        assertFalse("not at rest before it is read", mPan.atRest());
        go(1f, 0f);
        mPan.follow(false);
        pass(3000);
        assertTrue("stood still: " + mPlace.placed, mPlace.placed.stream().allMatch(column -> column == 1f));
        assertTrue(mPan.atRest());
    }

    /** A new page slides in: the slide takes the picture there, and no glide beside it. */
    @Test public void aNewPageThatSlidesInTakesThePictureAlong() {
        go(2f, 0f);
        mPan.follow(false);
        mPlace.homePages = 4;
        go(3f, 0f);
        mPan.follow(false);
        // The page stands at its start, a screen to the right.
        go(2f, 0f);
        mPan.follow(false);
        pass(16);
        assertEquals(250f, mOffset.offsetPx(), 0.01f);
        go(2.5f, 0f);
        mPan.follow(false);
        assertEquals("with the page, not ahead of it", 312.5f, mOffset.offsetPx(), 0.01f);
    }

    /** Two pages before the front one go, the second while the picture still glides for the first. */
    @Test public void aSecondPageLessDuringAGlideIsNoJump() {
        go(2f, 0f);
        mPan.follow(false);
        mPlace.homePages = 2;
        go(1f, 0f);
        mPan.follow(false);
        pass(100);
        mPlace.homePages = 1;
        go(0f, 0f);
        mPan.follow(false);
        pass(3000);
        float at = 2f;
        for (float column : mPlace.placed) {
            assertTrue("one way, and no step of it far: " + mPlace.placed, column <= at + 0.001f && at - column < 0.2f);
            at = column;
        }
        assertEquals(0f, at, 0f);
    }

    /** The launcher comes up on page 3: Home's pages are known only after the picture was first placed. */
    @Test public void theLauncherComesUpWithThePictureInPlace() {
        mPlace.homePages = 1;
        go(0f, 0f);
        mPan.follow(false);
        mPlace.homePages = 3;
        mPan.follow(false);
        go(2f, 0f);
        mPan.follow(false);
        mPan.land();
        assertEquals(250f, mOffset.offsetPx(), 0f);
        assertTrue(mPan.atRest());
        mPlace.placed.clear();
        pass(3000);
        assertTrue("and no glide after: " + mPlace.placed, mPlace.placed.isEmpty());
    }

    @Test public void withMotionReducedItLandsAtOnce() {
        mPlace.still = true;
        go(3f, 0f);
        mPan.follow(false);
        go(0f, 0f);
        mPan.glide();
        assertEquals(0f, mOffset.offsetPx(), 0f);
        assertTrue(mPan.atRest());
    }

    @Test public void heldItMovesNoMore() {
        go(3f, 0f);
        mPan.follow(false);
        go(1f, 0f);
        mPan.glide();
        mPan.hold();
        float held = mOffset.offsetPx();
        pass(3000);
        mPan.follow(false);
        mPan.glide();
        assertEquals(held, mOffset.offsetPx(), 0f);
    }
}
