package com.termux.app.chrome;

import android.app.Application;
import android.graphics.Bitmap;
import android.os.Build;
import android.view.View;

import com.termux.app.wall.LayeredGlassFrame;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Glass's shared frame over a Layered photo (#473): cut again from the composed picture where the
 * row rests with the layers parted, off the main thread, eased in, kept through a slide, and
 * counted against the frame budget.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WallpaperBlurCacheComposedTest {

    private static final long PAGE_TWO = 0x0000_0000_0016_0000L;
    private static final long PAGE_THREE = 0x0000_0000_002B_0000L;

    private FakeWallpaperBlurSource source;
    private final ArrayDeque<Runnable> worker = new ArrayDeque<>();
    private int passes;
    private WallpaperBlurCache cache;
    private View wallpaperFrame;
    private final List<Long> composedKeys = new ArrayList<>();
    private boolean composerFails;
    private final WallpaperBlurCache.Composer composer = (photo, frameRect, key) -> {
        composedKeys.add(key);
        return composerFails ? null : photo;
    };

    @Before
    public void setUp() {
        source = new FakeWallpaperBlurSource();
        cache = cache(WallpaperBlurCache.DEFAULT_MAX_CACHED_WALLPAPER_BLUR_BYTES);
        wallpaperFrame = new View(RuntimeEnvironment.getApplication());
    }

    private WallpaperBlurCache cache(long maxBytes) {
        return new WallpaperBlurCache(source, null, maxBytes, worker::add, Runnable::run,
            () -> passes++);
    }

    private void runWorker() {
        while (!worker.isEmpty()) worker.poll().run();
    }

    /** The photo's own frame for {@code radius}, resident. */
    private Bitmap flat(int radius) {
        cache.obtain(radius, wallpaperFrame);
        runWorker();
        Bitmap frame = cache.obtain(radius, wallpaperFrame);
        assertNotNull(frame);
        return frame;
    }

    @Test
    public void withNoLayeredPhotoNothingIsComposed() {
        Bitmap frame = flat(12);
        assertSame(frame, cache.obtain(12, wallpaperFrame));
        assertEquals(0, cache.composedCapturesBegun());
        assertEquals(0, cache.composedCount());
        assertTrue(worker.isEmpty());
    }

    @Test
    public void aRestWhereTheLayersPartCutsTheFrameAgainOffTheMainThreadAndEasesItIn() {
        Bitmap photo = flat(12);
        int before = passes;
        cache.wantComposition(PAGE_TWO, composer);
        assertEquals("the rest asks every surface for its frame once", before + 1, passes);

        // The pass: the photo's frame is still served while the re-cut runs on the worker.
        assertSame(photo, cache.obtain(12, wallpaperFrame));
        assertTrue(cache.isComposedPending(12));
        assertTrue("nothing composed on the main thread", composedKeys.isEmpty());

        runWorker();

        assertEquals(1, composedKeys.size());
        assertEquals(PAGE_TWO, (long) composedKeys.get(0));
        Bitmap composed = cache.obtain(12, wallpaperFrame);
        assertNotSame(photo, composed);
        assertEquals(PAGE_TWO, cache.composedKeyOf(12));
        assertTrue("the landing is eased in", cache.isCrossfadedRadius(12));
        assertSame("peek serves what obtain does", composed, cache.peek(12));
    }

    @Test
    public void radiusZeroStaysThePhotoTheWallpapersViewDrawsItsLayersFrom() {
        Bitmap photo = flat(0);
        cache.wantComposition(PAGE_TWO, composer);
        assertSame(photo, cache.obtain(0, wallpaperFrame));
        assertTrue(worker.isEmpty());
        assertEquals(0, cache.composedCapturesBegun());
    }

    @Test
    public void duringASlideGlassKeepsItsFrameAndARecutInFlightIsDroppedBeforeItDecodes() {
        flat(12);
        cache.wantComposition(PAGE_TWO, composer);
        cache.obtain(12, wallpaperFrame);
        runWorker();
        Bitmap two = cache.obtain(12, wallpaperFrame);
        assertEquals(PAGE_TWO, cache.composedKeyOf(12));

        // Toward page three: held.
        cache.holdComposition();
        assertSame(two, cache.obtain(12, wallpaperFrame));
        assertTrue(worker.isEmpty());

        // Rest on three: a re-cut goes out, then the row moves again before it ran.
        cache.wantComposition(PAGE_THREE, composer);
        assertSame("the old frame stays up while the new one is cut", two,
            cache.obtain(12, wallpaperFrame));
        assertEquals(1, worker.size());
        cache.holdComposition();
        assertFalse(cache.isComposedPending(12));
        int composedBefore = composedKeys.size();
        runWorker();

        assertEquals("the superseded re-cut never composed", composedBefore, composedKeys.size());
        assertSame("and never landed", two, cache.obtain(12, wallpaperFrame));
        assertEquals(PAGE_TWO, cache.composedKeyOf(12));
    }

    @Test
    public void rapidPagingDoesNotQueueAPileOfRecuts() {
        flat(12);
        cache.wantComposition(PAGE_TWO, composer);
        cache.obtain(12, wallpaperFrame);
        cache.holdComposition();
        cache.wantComposition(PAGE_THREE, composer);
        cache.obtain(12, wallpaperFrame);
        cache.obtain(12, wallpaperFrame);

        assertEquals("one live job, one skipped", 2, worker.size());
        runWorker();

        assertEquals(1, composedKeys.size());
        assertEquals(PAGE_THREE, (long) composedKeys.get(0));
        assertEquals(PAGE_THREE, cache.composedKeyOf(12));
    }

    @Test
    public void oneCaptureServesEveryRadiusAskedForInAPass() {
        flat(12);
        flat(24);
        cache.wantComposition(PAGE_TWO, composer);
        cache.obtain(12, wallpaperFrame);
        cache.obtain(24, wallpaperFrame);
        runWorker();

        assertEquals(1, cache.composedCapturesBegun());
        assertEquals(1, composedKeys.size());
        assertEquals(2, cache.composedCount());
    }

    @Test
    public void backOnHomePageOneTheComposedFrameEasesBackToThePhoto() {
        Bitmap photo = flat(12);
        cache.wantComposition(PAGE_TWO, composer);
        cache.obtain(12, wallpaperFrame);
        runWorker();
        int before = passes;

        cache.wantComposition(LayeredGlassFrame.FLAT, null);

        assertEquals(before + 1, passes);
        assertSame(photo, cache.obtain(12, wallpaperFrame));
        assertEquals("kept for a return to page two", 1, cache.composedCount());
        assertEquals(LayeredGlassFrame.FLAT, cache.composedKeyOf(12));
        assertTrue(cache.isCrossfadedRadius(12));
    }

    /** Rests at {@code key}, lets any re-cut land, and returns what radius 12 serves. */
    private Bitmap restOn(long key) {
        cache.holdComposition();
        cache.wantComposition(key, key == LayeredGlassFrame.FLAT ? null : composer);
        cache.obtain(12, wallpaperFrame);
        runWorker();
        return cache.obtain(12, wallpaperFrame);
    }

    @Test
    public void aReturnToAPageCutBeforeServesItsFrameWithNoRecut() {
        cache.setPagesKept(2);
        Bitmap photo = flat(12);
        Bitmap two = restOn(PAGE_TWO);
        Bitmap three = restOn(PAGE_THREE);
        assertNotSame(two, three);
        assertSame(photo, restOn(LayeredGlassFrame.FLAT));
        int captures = cache.composedCapturesBegun();

        assertSame("page two's frame, at once", two, restOn(PAGE_TWO));
        assertSame(three, restOn(PAGE_THREE));
        assertEquals("no capture, no compose", captures, cache.composedCapturesBegun());
        assertTrue("eased in as a re-cut is", cache.isCrossfadedRadius(12));
    }

    @Test
    public void aSlideBetweenKeptPagesGlidesGlassToTheNextPagesFrameAndLandsWithIt() {
        cache.setPagesKept(2);
        flat(12);
        Bitmap two = restOn(PAGE_TWO);
        Bitmap three = restOn(PAGE_THREE);
        cache.holdComposition();
        glide(cache, PAGE_THREE);
        assertNull("not moved yet", cache.glideFrame(12));

        // Half way back toward page two; the photo's rest lies on the same line, further on.
        glide(cache, subjectDown(32));
        assertSame(three, cache.peek(12));
        assertSame("the page reached first", two, cache.glideFrame(12));
        assertEquals(11f / 21f, cache.glideWeight(12), 0.01f);

        glide(cache, PAGE_TWO);
        assertSame(two, cache.glideFrame(12));
        assertEquals(1f, cache.glideWeight(12), 0f);
        cache.wantComposition(PAGE_TWO, composer);
        assertEquals("shown in full until it is served", 1f,
            cache.glideWeight(12), 0f);
        assertSame(two, cache.glideFrame(12));

        assertSame(two, cache.obtain(12, wallpaperFrame));
        assertNull("served: the glide is done", cache.glideFrame(12));
    }

    @Test
    public void storedGlassGlidesWithTheSlideAndHasNothingLeftToFadeOnceItRests() {
        cache.setPagesKept(2);
        flat(12);
        Bitmap two = restOn(PAGE_TWO);
        Bitmap three = restOn(PAGE_THREE);
        FrameGlide.setSource(cache);
        try {
            SharedFrameDrawable glass = new SharedFrameDrawable(three, cache.frameRectRef(), null,
                out -> { out[0] = 0; out[1] = 0; });
            glass.setBounds(0, 0, 100, 40);
            cache.holdComposition();
            glide(cache, PAGE_THREE);
            // Half way back toward page two.
            glide(cache, subjectDown(32));
            assertEquals("page two's frame over page three's, as far as the slide has come",
                java.util.Arrays.asList(255, Math.round(255f * 11f / 21f)), drawnAlphas(glass));
            assertSame(two, glass.frame());

            glide(cache, PAGE_TWO);
            assertEquals("all the way at the page", java.util.Arrays.asList(255), drawnAlphas(glass));
            // The row rests; the pass hands the glass what the radius serves now.
            cache.wantComposition(PAGE_TWO, composer);
            assertSame(two, cache.obtain(12, wallpaperFrame));
            glass.setFrame(two, cache.frameRectRef(), cache.isCrossfadedRadius(12));
            assertEquals("page two's frame alone: nothing fades in after the page lands",
                java.util.Arrays.asList(255), drawnAlphas(glass));
            assertFalse("page three's frame is let go", glass.shows(three));
        } finally {
            FrameGlide.clearForTest();
        }
    }

    @Test
    public void storedGlassOnTheLaterOfTwoRadiiFindsItsRadiusAsTheSlideSetsOut() {
        // Two radii held, the one asked about the later: looking each up reorders the cache.
        flat(12);
        Bitmap wide = flat(24);
        cache.holdComposition();
        glide(cache, PAGE_TWO);
        assertEquals(24, cache.radiusServing(wide));
        assertEquals(-1, cache.radiusServing(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)));
    }

    @Test
    public void storedGlassThatLeftTheScreenMidSlideGlidesFromWhatItsRestServedOnTheNextSlide() {
        cache.setPagesKept(2);
        flat(12);
        Bitmap two = restOn(PAGE_TWO);
        Bitmap three = restOn(PAGE_THREE);
        FrameGlide.setSource(cache);
        try {
            // A widget's glass on page three, drawn as the row sets out for page two, then off
            // screen and not drawn again until the row comes back.
            SharedFrameDrawable glass = storedGlass(three);
            cache.holdComposition();
            glide(cache, PAGE_THREE);
            glide(cache, subjectDown(32));
            drawnAlphas(glass);
            glide(cache, PAGE_TWO);
            cache.wantComposition(PAGE_TWO, composer);
            assertSame(two, cache.obtain(12, wallpaperFrame));
            // The pass hands it what page two serves, the frame it was gliding to.
            glass.setFrame(two, cache.frameRectRef(), cache.isCrossfadedRadius(12));

            // Back toward page three: it comes into view gliding as the rest of the glass does,
            // from page two's frame, not from where it stood before it left.
            cache.holdComposition();
            glide(cache, PAGE_TWO);
            glide(cache, subjectDown(32));
            drawnAlphas(glass);
            drawnAlphas(glass);
            assertSame(three, glass.frame());
            assertTrue("page two's frame under the incoming one", glass.shows(two));
        } finally {
            FrameGlide.clearForTest();
        }
    }

    @Test
    public void storedGlassThatLeftTheScreenAsTheSlideWentBackGlidesFromItsRestOnTheNextSlide() {
        cache.setPagesKept(2);
        flat(12);
        Bitmap three = restOn(PAGE_THREE);
        Bitmap two = restOn(PAGE_TWO);
        FrameGlide.setSource(cache);
        try {
            // Glass at the far edge of page three, drawn as the row peeks toward it, then off
            // screen as the finger lets go and the row goes back to page two.
            SharedFrameDrawable glass = storedGlass(two);
            cache.holdComposition();
            glide(cache, PAGE_TWO);
            glide(cache, subjectDown(32));
            drawnAlphas(glass);
            glide(cache, PAGE_TWO);
            cache.wantComposition(PAGE_TWO, composer);
            assertSame(two, cache.obtain(12, wallpaperFrame));
            glass.setFrame(two, cache.frameRectRef(), cache.isCrossfadedRadius(12));

            // Now the row does go to page three: the glass glides there from page two.
            cache.holdComposition();
            glide(cache, PAGE_TWO);
            glide(cache, subjectDown(32));
            drawnAlphas(glass);
            drawnAlphas(glass);
            assertSame(three, glass.frame());
            assertTrue("page two's frame under the incoming one", glass.shows(two));
        } finally {
            FrameGlide.clearForTest();
        }
    }

    @Test
    public void storedGlassOnASlideLetGoBackSettlesOnItsOwnPageWithNoFade() {
        cache.setPagesKept(2);
        flat(12);
        Bitmap two = restOn(PAGE_TWO);
        Bitmap three = restOn(PAGE_THREE);
        FrameGlide.setSource(cache);
        try {
            SharedFrameDrawable glass = storedGlass(three);
            cache.holdComposition();
            glide(cache, PAGE_THREE);
            glide(cache, subjectDown(32));
            assertEquals(java.util.Arrays.asList(255, Math.round(255f * 11f / 21f)),
                drawnAlphas(glass));

            // The finger lets go and the row goes back to page three.
            glide(cache, PAGE_THREE);
            assertEquals("page two's frame faded out with the slide",
                java.util.Arrays.asList(255, 0), drawnAlphas(glass));
            cache.wantComposition(PAGE_THREE, composer);
            assertEquals(java.util.Arrays.asList(255), drawnAlphas(glass));
            assertSame(three, glass.frame());
            assertFalse(glass.shows(two));
        } finally {
            FrameGlide.clearForTest();
        }
    }

    @Test
    public void storedGlassLandingOnAPageReCutAsItRestsKeepsItsFrameUntilTheReCutFadesIn() {
        cache.setPagesKept(2);
        flat(12);
        long oldMinute = PAGE_TWO | LayeredGlassFrame.behindStamp(true, 1);
        long newMinute = PAGE_TWO | LayeredGlassFrame.behindStamp(true, 2);
        Bitmap two = restOn(oldMinute);
        Bitmap three = restOn(PAGE_THREE);
        FrameGlide.setSource(cache);
        try {
            SharedFrameDrawable glass = storedGlass(three);
            cache.holdComposition();
            glide(cache, newMinute);
            assertEquals(java.util.Arrays.asList(255), drawnAlphas(glass));
            assertSame(two, glass.frame());

            // At rest the widget behind moved on a minute: the page is cut again and served.
            cache.wantComposition(newMinute, composer);
            cache.obtain(12, wallpaperFrame);
            runWorker();
            Bitmap recut = cache.obtain(12, wallpaperFrame);
            assertEquals("no fade back toward page three", java.util.Arrays.asList(255),
                drawnAlphas(glass));
            assertSame(two, glass.frame());
            assertFalse(glass.shows(three));

            glass.setFrame(recut, cache.frameRectRef(), cache.isCrossfadedRadius(12));
            assertTrue("the re-cut fades in over the frame the slide landed on", glass.shows(two));
        } finally {
            FrameGlide.clearForTest();
        }
    }

    @Test
    public void underReduceMotionStoredGlassInAGlassStackLandsWithNoFade() {
        cache.setPagesKept(2);
        flat(12);
        restOn(PAGE_TWO);
        Bitmap three = restOn(PAGE_THREE);
        FrameGlide.setSource(cache);
        android.content.ContentResolver resolver =
            RuntimeEnvironment.getApplication().getContentResolver();
        android.provider.Settings.Global.putFloat(resolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        try {
            SharedFrameDrawable glass = storedGlass(three);
            // As the Dock wears it: inside the glass stack's layers, the view's background.
            android.graphics.drawable.LayerDrawable stack = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[] {glass});
            // Held here: a drawable holds its callback weakly.
            View dock = new View(RuntimeEnvironment.getApplication());
            dock.setBackground(stack);
            cache.holdComposition();
            glide(cache, PAGE_THREE);
            glide(cache, subjectDown(32));
            assertEquals(2, drawnAlphas(glass).size());

            // The row snaps back to page three before the glass draws again.
            glide(cache, PAGE_THREE);
            cache.wantComposition(PAGE_THREE, composer);
            assertEquals("page three's frame at once, no fade", java.util.Arrays.asList(255),
                drawnAlphas(glass));
            assertSame(stack, dock.getBackground());
        } finally {
            android.provider.Settings.Global.putFloat(resolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            FrameGlide.clearForTest();
        }
    }

    private SharedFrameDrawable storedGlass(Bitmap frame) {
        SharedFrameDrawable glass = new SharedFrameDrawable(frame, cache.frameRectRef(), null,
            out -> { out[0] = 0; out[1] = 0; });
        glass.setBounds(0, 0, 100, 40);
        return glass;
    }

    /** The alpha of each rect {@code glass} draws on a GPU canvas, bottom first. */
    private static List<Integer> drawnAlphas(SharedFrameDrawable glass) {
        List<Integer> alphas = new ArrayList<>();
        android.graphics.Canvas canvas = new android.graphics.Canvas(
                Bitmap.createBitmap(100, 40, Bitmap.Config.ARGB_8888)) {
            @Override public boolean isHardwareAccelerated() {
                return true;
            }

            @Override public void drawRect(float left, float top, float right, float bottom,
                                           android.graphics.Paint paint) {
                alphas.add(paint.getAlpha());
            }
        };
        glass.draw(canvas);
        return alphas;
    }

    @Test
    public void aGlideToAPageWhoseWidgetBehindMovedOnIsLetGoOnceItsReCutLands() {
        cache.setPagesKept(2);
        flat(12);
        long oldMinute = PAGE_TWO | LayeredGlassFrame.behindStamp(true, 1);
        long newMinute = PAGE_TWO | LayeredGlassFrame.behindStamp(true, 2);
        Bitmap two = restOn(oldMinute);
        restOn(PAGE_THREE);
        cache.holdComposition();
        glide(cache, newMinute);
        assertSame("the page's kept frame, though cut a minute ago", two, cache.glideFrame(12));

        cache.wantComposition(newMinute, composer);
        cache.obtain(12, wallpaperFrame);
        runWorker();
        Bitmap recut = cache.obtain(12, wallpaperFrame);
        assertEquals(newMinute, cache.composedKeyOf(12));
        assertNotSame(two, recut);
        assertNull("the re-cut is served: the glide is done", cache.glideFrame(12));
    }

    /** Home has the widget behind the subject and the Workspace beside it has none: glass fades it with the slide. */
    @Test
    public void theWidgetBehindFadesInGlassOnTheWayToAWorkspaceAndBack() {
        cache.setPagesKept(2);
        Bitmap photo = flat(12);
        long home = PAGE_TWO | LayeredGlassFrame.behindStamp(true, 1);
        Bitmap clock = restOn(home);
        // The Workspace's frame was never cut: the photo's own takes the widget out, and stands until it is.
        cache.holdComposition();
        cache.glide(PAGE_TWO, 0.75f);
        assertSame(photo, cache.glideFrame(12));
        cache.glide(PAGE_TWO, 0f);
        assertSame(photo, cache.glideFrame(12));
        cache.wantComposition(PAGE_TWO, composer);
        assertSame("the widget does not come back", photo, cache.peek(12));
        assertSame(photo, cache.obtain(12, wallpaperFrame));
        assertNull(cache.glideFrame(12));
        runWorker();
        Bitmap workspace = cache.obtain(12, wallpaperFrame);
        assertEquals(PAGE_TWO, cache.composedKeyOf(12));
        assertEquals("neither throws the other out", 2, cache.composedCount());

        cache.holdComposition();
        cache.glide(PAGE_TWO, 0.25f);
        assertSame(clock, cache.glideFrame(12));
        assertEquals(0.25f, cache.glideWeight(12), 0.01f);
        assertSame(clock, restOn(home));
        cache.holdComposition();
        cache.glide(PAGE_TWO, 0.5f);
        assertSame(workspace, cache.glideFrame(12));
        assertEquals(0.5f, cache.glideWeight(12), 0.01f);

        // On Home's first page the layers register: the Workspace under it wears the photo's own frame.
        long first = LayeredGlassFrame.behindStamp(true, 1);
        restOn(first);
        cache.holdComposition();
        cache.glide(LayeredGlassFrame.FLAT, 0.6f);
        assertSame(photo, cache.glideFrame(12));
        assertEquals(0.4f, cache.glideWeight(12), 0.01f);
    }

    /** The rest key with the subject {@code px} down and nothing else parted. */
    private static long subjectDown(int px) {
        return ((long) px) << 16;
    }

    @Test
    public void aDrawnPhotoIsComposedOnceForEveryRadiusAndGivenBackOnceTheLastCutIsDone() {
        source.borrowing = true;
        source.drawable = true;
        flat(12);
        flat(24);
        int returned = source.loansReturned;
        int out = source.loansOut;

        cache.wantComposition(PAGE_TWO, composer);
        cache.obtain(12, wallpaperFrame);
        cache.obtain(24, wallpaperFrame);
        assertEquals("one capture for both radii", out + 1, source.loansOut);
        assertEquals(2, worker.size());
        worker.poll().run();
        assertEquals("still drawn by the second cut", out + 1, source.loansOut);
        worker.poll().run();

        assertEquals("one composition for both radii", 1, composedKeys.size());
        assertEquals(out, source.loansOut);
        assertEquals("given back once", returned + 1, source.loansReturned);
        cache.clear();
        assertEquals(returned + 1, source.loansReturned);
    }

    @Test
    public void aPhotoAbandonedWhileACutDrawsItIsGivenBackOnlyOnceThatCutIsDone() {
        source.borrowing = true;
        source.drawable = true;
        flat(12);
        int out = source.loansOut;
        int[] outWhileDrawing = {-1};
        WallpaperBlurCache.Composer abandoning = (photo, frameRect, key) -> {
            // The activity goes while the cut draws: its worker is shut down.
            cache.abandonQueuedJobs();
            outWhileDrawing[0] = source.loansOut;
            return photo;
        };
        cache.wantComposition(PAGE_TWO, abandoning);
        cache.obtain(12, wallpaperFrame);
        runWorker();

        assertEquals("the picture stays lent while the cut draws it", out + 1, outWhileDrawing[0]);
        assertEquals(out, source.loansOut);
    }

    @Test
    public void aNewSubjectLetsEveryFrameCutWithTheOldOneGo() {
        cache.setPagesKept(2);
        flat(12);
        Bitmap two = restOn(PAGE_TWO);
        Bitmap three = restOn(PAGE_THREE);
        int captures = cache.composedCapturesBegun();

        cache.layersChanged();
        assertSame("the frame on screen stays up until its re-cut lands", three,
            cache.obtain(12, wallpaperFrame));
        runWorker();
        Bitmap recut = cache.obtain(12, wallpaperFrame);
        assertNotSame(three, recut);
        assertEquals(captures + 1, cache.composedCapturesBegun());

        Bitmap back = restOn(PAGE_TWO);
        assertNotSame("page two is cut again, with the new subject", two, back);
        assertEquals(captures + 2, cache.composedCapturesBegun());
    }

    @Test
    public void aPageLeftBeforeItsNewSubjectLandedIsCutAgainOnTheReturn() {
        cache.setPagesKept(2);
        Bitmap photo = flat(12);
        Bitmap two = restOn(PAGE_TWO);
        int captures = cache.composedCapturesBegun();

        // The subject changes on page two; the row goes back to page one before the re-cut lands.
        cache.layersChanged();
        assertSame(photo, restOn(LayeredGlassFrame.FLAT));
        Bitmap back = restOn(PAGE_TWO);

        assertNotSame("not the old subject's frame", two, back);
        assertEquals(captures + 1, cache.composedCapturesBegun());
    }

    @Test
    public void aPhoneThatKeepsOnePageCutsAPageAgainOnEveryReturn() {
        flat(12);
        restOn(PAGE_TWO);
        restOn(PAGE_THREE);
        int captures = cache.composedCapturesBegun();

        restOn(PAGE_TWO);

        assertEquals(captures + 1, cache.composedCapturesBegun());
        assertEquals(1, cache.composedCount());
    }

    @Test
    public void aNewPictureOfTheWidgetBehindReplacesTheOldOneAtThatRest() {
        cache.setPagesKept(4);
        flat(12);
        long minuteOne = PAGE_TWO | LayeredGlassFrame.behindStamp(true, 1);
        long minuteTwo = PAGE_TWO | LayeredGlassFrame.behindStamp(true, 2);
        restOn(minuteOne);
        Bitmap fresh = restOn(minuteTwo);

        assertEquals("the older picture is never wanted again", 1, cache.composedCount());
        assertSame(fresh, cache.obtain(12, wallpaperFrame));
    }

    @Test
    public void aMemoryStepLetsTheKeptPagesGoButNotTheOneOnScreen() {
        cache.setPagesKept(4);
        flat(12);
        restOn(PAGE_TWO);
        Bitmap three = restOn(PAGE_THREE);
        assertEquals(2, cache.composedCount());

        assertEquals(1, cache.dropRestsNotServed());

        assertEquals(1, cache.composedCount());
        assertSame(three, cache.obtain(12, wallpaperFrame));
    }

    @Test
    public void aFailedCompositionLeavesTheFrameGlassHas() {
        Bitmap photo = flat(12);
        composerFails = true;
        cache.wantComposition(PAGE_TWO, composer);
        cache.obtain(12, wallpaperFrame);
        runWorker();

        assertSame(photo, cache.obtain(12, wallpaperFrame));
        assertEquals(0, cache.composedCount());
        assertTrue("a failed rest is not tried again on every pass", worker.isEmpty());
    }

    @Test
    public void composedFramesCountAgainstTheBudgetAndGoFirst() {
        long frameBytes = 100L * 200L * 4L;
        cache = cache(2 * frameBytes);
        long[] now = {0L};
        cache.mClockMs = () -> now[0];
        Bitmap photo = flat(12);
        cache.wantComposition(PAGE_TWO, composer);
        cache.obtain(12, wallpaperFrame);
        runWorker();
        assertEquals(1, cache.composedCount());
        assertEquals(2 * frameBytes, cache.residentBytes());

        // Radius 12 falls out of use; a new radius pushes the bytes over.
        now[0] += WallpaperBlurCache.IN_USE_WINDOW_MS + 1;
        flat(8);

        assertEquals("the composed frame nobody asks for went first", 0, cache.composedCount());
        assertTrue(cache.hasRadius(12));
        assertTrue(cache.hasRadius(8));
        assertSame(photo, cache.peek(12));
    }

    @Test
    public void aClearDropsTheComposedFramesAndTheNextRestCutsThemAgain() {
        flat(12);
        cache.wantComposition(PAGE_TWO, composer);
        cache.obtain(12, wallpaperFrame);
        runWorker();
        assertEquals(1, cache.composedCount());

        cache.clear();

        assertEquals(0, cache.composedCount());
        assertEquals("the rest still wants it", PAGE_TWO, cache.wantedComposition());
        flat(12);
        cache.obtain(12, wallpaperFrame);
        runWorker();
        assertEquals(PAGE_TWO, cache.composedKeyOf(12));
    }

    /** The row's layers stand as {@code now} says, the widget behind whole where that key has one. */
    private static void glide(WallpaperBlurCache cache, long now) {
        cache.glide(now, com.termux.app.wall.LayeredGlassFrame.hasBehind(now) ? 1f : 0f);
    }
}
