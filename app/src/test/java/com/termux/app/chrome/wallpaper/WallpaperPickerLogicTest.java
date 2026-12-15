package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.data.IconPackChoices;
import com.termux.app.launcher.model.IconPackInfo;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class WallpaperPickerLogicTest {

    @Test
    public void storedMarking() {
        assertTrue(WallpaperPickerLogic.isStored("rain", "rain"));
        assertFalse(WallpaperPickerLogic.isStored("rain", null));
    }

    @Test
    public void thumbWidthFollowsPortraitAspect() {
        assertEquals(90, WallpaperPickerLogic.thumbWidth(200, 1080, 2400));
        assertEquals(90, WallpaperPickerLogic.thumbWidth(200, 2400, 1080));
    }

    @Test
    public void choicesCompareByWhatTheyName() {
        assertTrue(WallpaperPickerLogic.sameChoice(WallpaperSlots.Choice.photo(FILE_A),
            WallpaperSlots.Choice.photo(new java.io.File("/p/a.png"))));
        assertFalse(WallpaperPickerLogic.sameChoice(A, B));
        assertTrue(WallpaperPickerLogic.sameChoice(WallpaperSlots.Choice.sameAsHome(),
            WallpaperSlots.Choice.sameAsHome()));
        assertFalse(WallpaperPickerLogic.sameChoice(WallpaperSlots.Choice.photo(),
            WallpaperSlots.Choice.sameAsHome()));
    }

    @Test
    public void sameAsHomeIsLockOnly() {
        assertTrue(WallpaperPickerLogic.showsSameAsHome(WallpaperSlots.Slot.LOCK));
        assertFalse(WallpaperPickerLogic.showsSameAsHome(WallpaperSlots.Slot.HOME));
    }

    private static final java.io.File FILE_A = new java.io.File("/p/a.png");
    private static final java.io.File FILE_B = new java.io.File("/p/b.png");
    private static final WallpaperSlots.Choice A = WallpaperSlots.Choice.photo(FILE_A);
    private static final WallpaperSlots.Choice B = WallpaperSlots.Choice.photo(FILE_B);
    private static final WallpaperSlots.Choice SAME = WallpaperSlots.Choice.sameAsHome();
    private static final WallpaperSlots.Choice PHOTO = WallpaperSlots.Choice.photo();

    @Test
    public void doneAppliesAPendingChoiceThatDiffersFromItsSlot() {
        WallpaperSlots.Slot home = WallpaperSlots.Slot.HOME;
        WallpaperSlots.Slot lock = WallpaperSlots.Slot.LOCK;
        assertTrue(WallpaperPickerLogic.pendingApplies(home, B, A));
        assertFalse("nothing changed", WallpaperPickerLogic.pendingApplies(home, A, A));
        assertFalse("Home cannot follow itself", WallpaperPickerLogic.pendingApplies(home, SAME, A));
        assertTrue(WallpaperPickerLogic.pendingApplies(lock, SAME, B));
        assertFalse("a photo with no picture is not applied", WallpaperPickerLogic.pendingApplies(lock, PHOTO, B));
        assertFalse("null", WallpaperPickerLogic.pendingApplies(lock, null, B));
    }

    @Test
    public void iconPackListingPutsSystemIconsFirstAndChecksTheCurrentPack() {
        List<IconPackInfo> packs = Arrays.asList(
            new IconPackInfo("com.example.arcticons", "Arcticons", 1, true),
            new IconPackInfo("com.example.lines", "Lines", 1, false));
        List<IconPackChoices.Entry> entries = IconPackChoices.entries("System icons", packs, false);
        assertEquals(3, entries.size());
        assertEquals("System icons", entries.get(0).label.toString());
        assertEquals("", entries.get(0).value);
        assertEquals("com.example.arcticons", entries.get(1).value);
        assertEquals("com.example.lines", entries.get(2).value);

        assertEquals(2, IconPackChoices.indexOf(entries, "com.example.lines"));
        assertEquals(0, IconPackChoices.indexOf(entries, ""));
        assertEquals(0, IconPackChoices.indexOf(entries, null));
        assertEquals("an uninstalled pack reads as the default row", 0,
            IconPackChoices.indexOf(entries, "com.example.gone"));
        assertEquals(2, new IconPackChoices.Listing(entries, IconPackChoices.indexOf(entries,
            "com.example.lines")).checked);

        List<IconPackChoices.Entry> themed = IconPackChoices.entries("System icons", packs, true);
        assertEquals(2, themed.size());
        assertEquals("com.example.arcticons", themed.get(1).value);
    }

    @Test
    public void aPhotoWithItsPictureCanBeApplied() {
        WallpaperSlots.Choice picked = WallpaperSlots.Choice.photo(new java.io.File("/p/1.png"));
        WallpaperSlots.Choice kept = WallpaperSlots.Choice.photo(new java.io.File("/p/exact.png"));
        assertTrue(WallpaperPickerLogic.photoWithPicture(picked));
        assertFalse(WallpaperPickerLogic.photoWithPicture(PHOTO));
        assertTrue("a picked photo reaches Home", WallpaperPickerLogic.pendingApplies(WallpaperSlots.Slot.HOME, picked, A));
        assertTrue("a different picture", WallpaperPickerLogic.pendingApplies(WallpaperSlots.Slot.HOME, picked, kept));
        assertFalse("the same picture", WallpaperPickerLogic.pendingApplies(WallpaperSlots.Slot.HOME, kept, kept));
        assertTrue(WallpaperPickerLogic.pendingApplies(WallpaperSlots.Slot.LOCK, picked, B));
        assertFalse(WallpaperPickerLogic.sameChoice(picked, kept));
        assertTrue(WallpaperPickerLogic.sameChoice(picked,
            WallpaperSlots.Choice.photo(new java.io.File("/p/1.png"))));
        assertFalse(WallpaperPickerLogic.sameChoice(picked, PHOTO));
    }

    @Test
    public void aCardLosesTheLabelsHeightAndKeepsTheAspect() {
        // A 360 dp wide pager 356 dp tall at 3x: 8 dp of padding each side and a 26 dp label.
        int[] withLabel = WallpaperPickerLogic.cardSize(1080, 1068, 24, 78, 360f, 800f, 0.62f);
        int[] without = WallpaperPickerLogic.cardSize(1080, 1068, 24, 0, 360f, 800f, 0.62f);
        assertEquals(1068 - 48 - 78, withLabel[1]);
        assertTrue("the label shrinks the card", withLabel[1] < without[1]);
        assertEquals("at the overlay's aspect", Math.round(withLabel[1] * 360f / 800f), withLabel[0]);
    }

    @Test
    public void aWideShortPagerNarrowsTheCardToItsShareOfTheWidth() {
        int[] size = WallpaperPickerLogic.cardSize(400, 2000, 0, 0, 360f, 800f, 0.5f);
        assertEquals(200, size[0]);
        assertEquals(Math.round(200 * 800f / 360f), size[1]);
        int[] none = WallpaperPickerLogic.cardSize(0, 0, 10, 10, 360f, 800f, 0.5f);
        assertTrue("never smaller than a pixel", none[0] >= 1 && none[1] >= 1);
    }

    @Test
    public void theStripIsSameAsHomeAndTheRecentsOnly() {
        assertEquals(1, WallpaperPickerLogic.stripTileCount(0, 3));
        assertEquals(3, WallpaperPickerLogic.stripTileCount(2, 3));
        assertEquals("the recents are capped", 4, WallpaperPickerLogic.stripTileCount(9, 3));
        assertEquals("five recents plus Same as Home", 6,
            WallpaperPickerLogic.stripTileCount(9, RecentWallpapers.MAX));
    }

    @Test
    public void stripThumbsShrinkToFitSixTiles() {
        int[] dps = {320, 360, 411};
        for (int dp : dps) {
            // Density 1: a strip of (width - 32 card margins - 24 padding) px.
            int avail = dp - 32 - 24;
            int[] size = WallpaperPickerLogic.stripThumbSize(avail, 6, 1080, 2400, 112, 4);
            assertTrue("fits at " + dp, size[0] + 4 <= avail / 6);
            assertTrue(size[1] <= 112);
            assertEquals("aspect kept at " + dp, 2400 / 1080f, size[1] / (float) size[0], 0.1f);
        }
        int[] roomy = WallpaperPickerLogic.stripThumbSize(2000, 6, 1080, 2400, 112, 4);
        assertEquals("no growth past the natural width", WallpaperPickerLogic.thumbWidth(112, 1080, 2400), roomy[0]);
        assertEquals(112, roomy[1]);
    }

    @Test
    @SuppressWarnings("ConstantConditions")
    public void aPhotoIsFramedWithHalfAScreenRightAndAQuarterLeftOnlyWithAPageThere() {
        java.io.File out = new java.io.File("pending.png");
        WallpaperFramingActivity.Request alone =
            WallpaperFramingActivity.Request.photo(null, 1080, 2400, false, out);
        assertEquals(0f, alone.reachLeft, 0f);
        assertEquals(com.termux.app.wall.WallCanvas.STANDARD_REACH_RIGHT, alone.reachRight, 0f);
        assertEquals(1080, alone.screenWidth);
        assertEquals(2400, alone.screenHeight);
        WallpaperFramingActivity.Request withAiPage =
            WallpaperFramingActivity.Request.photo(null, 1080, 2400, true, out);
        assertEquals(com.termux.app.wall.WallCanvas.STANDARD_REACH_LEFT, withAiPage.reachLeft, 0f);
        assertEquals(com.termux.app.wall.WallCanvas.STANDARD_REACH_RIGHT, withAiPage.reachRight, 0f);
    }

    @Test
    public void thePreviewIsDecodedUnderTwoScreensOfPixels() {
        WallpaperFramingPictures.Facts big = new WallpaperFramingPictures.Facts(8000, 6000, 90);
        int sample = WallpaperFramingPictures.previewSample(big, 1080, 2400);
        long pixels = (long) (8000 / sample) * (6000 / sample);
        assertTrue(pixels <= 2L * 1080 * 2400);
        assertTrue("not sampled more than it needs", pixels * 4 > 2L * 1080 * 2400);
        assertEquals("turned photos frame upright", 6000, big.uprightWidth());
        assertEquals(8000, big.uprightHeight());
    }

    // ---- The Layered photo making screen (LayeredMaking) ----

    private static LayeredMaking.Make make(com.termux.ai.LayeredMaker.Phase phase, String step, int stepPercent,
                                           String code, String front) {
        return new LayeredMaking.Make(phase, step, stepPercent, 0, code, front, false);
    }

    @Test
    public void modelsAbsentStateTheSizeAndFetchNothingUntilAgreed() {
        LayeredMaking.Shown s = LayeredMaking.of(null, null, true, 240_000_000L, false);
        assertEquals(LayeredMaking.Kind.ASK_DOWNLOAD, s.kind);
        assertEquals(240_000_000L, s.downloadBytes);
        assertFalse(s.canApply);
        assertFalse(s.canStop);
        LayeredMaking.Shown agreed = LayeredMaking.of(null, null, true, 240_000_000L, true);
        assertEquals(LayeredMaking.Kind.MAKING, agreed.kind);
        assertEquals(LayeredMaking.Step.STARTING, agreed.step);
        // Everything on the phone: no question.
        assertEquals(LayeredMaking.Kind.MAKING, LayeredMaking.of(null, null, true, 0L, false).kind);
        assertEquals(LayeredMaking.Kind.PICKING, LayeredMaking.of(null, null, false, 0L, false).kind);
    }

    @Test
    public void downloadingShowsTheDownloadStepAndItsPercent() {
        LayeredMaking.Shown s = LayeredMaking.of(make(com.termux.ai.LayeredMaker.Phase.RUNNING, "download", 42,
            "", ""), null, true, 240_000_000L, true);
        assertEquals(LayeredMaking.Kind.DOWNLOADING, s.kind);
        assertEquals(LayeredMaking.Step.DOWNLOAD, s.step);
        assertEquals(42, s.percent);
        assertTrue(s.canStop);
        assertFalse(s.showDepth);
    }

    @Test
    public void makingNamesEachStepAndShowsDepthThenTheFront() {
        LayeredMaking.Shown depth = LayeredMaking.of(make(com.termux.ai.LayeredMaker.Phase.RUNNING, "depth", 10,
            "", ""), null, true, 0L, false);
        assertEquals(LayeredMaking.Kind.MAKING, depth.kind);
        assertEquals(LayeredMaking.Step.DEPTH, depth.step);
        assertFalse(depth.showDepth);
        LayeredMaking.Shown subject = LayeredMaking.of(make(com.termux.ai.LayeredMaker.Phase.RUNNING, "subject",
            0, "", ""), null, true, 0L, false);
        assertTrue("the depth map shows once found", subject.showDepth);
        assertFalse(subject.showFront);
        LayeredMaking.Shown fill = LayeredMaking.of(make(com.termux.ai.LayeredMaker.Phase.RUNNING, "fill", 50,
            "", ""), null, true, 0L, false);
        assertEquals(LayeredMaking.Step.FILL, fill.step);
        assertTrue("the front is highlighted once found", fill.showFront);
        assertFalse(fill.canApply);
        assertTrue(fill.canStop);
    }

    @Test
    public void readyHighlightsTheFrontAndApplies() {
        LayeredMaking.Shown s = LayeredMaking.of(make(com.termux.ai.LayeredMaker.Phase.DONE, "save", 100, "",
            "subject"), null, true, 0L, false);
        assertEquals(LayeredMaking.Kind.READY, s.kind);
        assertTrue(s.canApply);
        assertTrue(s.showFront);
        assertFalse("a subject model's front has no slider", s.slider);
        LayeredMaking.Shown empty = LayeredMaking.of(null, new LayeredMaking.Made(false, true), false, 0L, false);
        assertTrue(empty.frontEmpty);
        assertFalse(empty.showFront);
        assertTrue(empty.canApply);
    }

    @Test
    public void theClockControlsShowOnlyOnceThePhotoIsMade() {
        assertTrue(LayeredMaking.of(null, new LayeredMaking.Made(false, false), false, 0L, false).clockControls());
        assertTrue("an empty front keeps the clock, on top",
            LayeredMaking.of(null, new LayeredMaking.Made(false, true), false, 0L, false).clockControls());
        assertFalse(LayeredMaking.of(make(com.termux.ai.LayeredMaker.Phase.RUNNING, "fill", 50, "", ""), null,
            true, 0L, false).clockControls());
        assertFalse(LayeredMaking.of(null, null, false, 0L, false).clockControls());
        // A photo whose choices could not be read opens with the clock off; a saved one as saved.
        assertFalse(LayeredMaking.openingClock(null).on);
        assertTrue(LayeredMaking.openingClock(com.termux.ai.LayeredStore.Clock.NEW_MAKE).on);
    }

    @Test
    public void failedStatesAPlainReasonAndRetries() {
        LayeredMaking.Shown s = LayeredMaking.of(make(com.termux.ai.LayeredMaker.Phase.FAILED, "download", 30,
            "no_space", ""), null, true, 0L, true);
        assertEquals(LayeredMaking.Kind.FAILED, s.kind);
        assertEquals(com.termux.ai.MakeFailure.Cause.NO_SPACE, s.failure.cause);
        assertTrue(s.canRetry);
        assertFalse(s.canApply);
        LayeredMaking.Shown unreadable = LayeredMaking.of(make(com.termux.ai.LayeredMaker.Phase.FAILED, "fill", 30,
            "photo_unreadable", ""), null, true, 0L, true);
        assertFalse("an unreadable photo fails the same way again: no Try again", unreadable.canRetry);
        LayeredMaking.Shown stopped = LayeredMaking.of(make(com.termux.ai.LayeredMaker.Phase.CANCELLED, "", 0,
            "cancelled", ""), null, true, 0L, true);
        assertEquals(LayeredMaking.Kind.CANCELLED, stopped.kind);
        assertTrue("the kept photo can be made again", stopped.canRetry);
    }

    @Test
    public void leftAndReturnedLandsWhereTheMakeIs() {
        // A screen opened again is handed the maker's current state: it shows that, not a restart.
        LayeredMaking.Shown back = LayeredMaking.of(make(com.termux.ai.LayeredMaker.Phase.RUNNING, "subject", 70,
            "", ""), null, false, -1L, false);
        assertEquals(LayeredMaking.Kind.MAKING, back.kind);
        assertEquals(LayeredMaking.Step.SUBJECT, back.step);
        assertEquals(70, back.percent);
        // Finished while away: ready, from the folder, with nothing made again.
        LayeredMaking.Shown done = LayeredMaking.of(null, new LayeredMaking.Made(false, false), false, -1L, false);
        assertEquals(LayeredMaking.Kind.READY, done.kind);
        assertFalse(done.canStop);
    }

    @Test
    public void aPhoneWithoutTheSubjectModelGetsTheSlider() {
        LayeredMaking.Shown s = LayeredMaking.of(make(com.termux.ai.LayeredMaker.Phase.DONE, "save", 100, "",
            "depth"), null, true, 0L, false);
        assertTrue(s.slider);
        assertTrue(LayeredMaking.of(null, new LayeredMaking.Made(true, false), false, 0L, false).slider);
        assertEquals(0.3f, LayeredMaking.levelOf(LayeredMaking.sliderOf(0.3f)), 1e-6f);
        assertTrue("more in front is a lower level", LayeredMaking.levelOf(0.8f) < LayeredMaking.levelOf(0.2f));
    }

    /** A finished make is told again on every start; by then the waiting photo may be the next pick's. */
    @Test
    public void aFinishedMakeDeletesOnlyTheWaitingPhotoItWasHandedOnce() {
        org.junit.Assert.assertTrue(LayeredMaking.pendingPhotoMayGo("a", "a"));
        // Told again after the file went, or after the next photo was chosen: nothing is waiting for it.
        org.junit.Assert.assertFalse(LayeredMaking.pendingPhotoMayGo("a", null));
        // The waiting photo already feeds a newer make.
        org.junit.Assert.assertFalse(LayeredMaking.pendingPhotoMayGo("a", "b"));
    }
}
