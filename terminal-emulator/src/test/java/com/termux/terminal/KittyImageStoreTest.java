package com.termux.terminal;

import junit.framework.TestCase;

/**
 * The store's bookkeeping is deliberately free of bitmap operations so it can be pinned on the
 * JVM: reservations carry explicit dimensions and byte counts, and bitmaps stay null here.
 *
 * <p>Each test builds its store with a private {@link KittyImageStore.FrameBudget}. Live terminals
 * share one process-wide, which is the point of it — but a shared ledger would carry one test's
 * frame bytes into the next.</p>
 */
public class KittyImageStoreTest extends TestCase {

    public void testResolveByIdAndNumberWithLatestWinning() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        store.reserve(5, 77, 10, 10, 400);
        store.reserve(9, 77, 20, 20, 1600);
        assertEquals(5, store.resolveId(5, 0));
        assertEquals(9, store.resolveId(0, 77));
        store.remove(9);
        assertEquals("an older image with the same number becomes latest again",
            5, store.resolveId(0, 77));
        store.remove(5);
        assertEquals(0, store.resolveId(0, 77));
    }

    public void testAssignFreeIdSkipsStoredIds() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        assertEquals(1, store.assignFreeId());
        store.reserve(1, 0, 1, 1, 4);
        store.reserve(2, 0, 1, 1, 4);
        assertEquals(3, store.assignFreeId());
        store.remove(1);
        assertEquals(1, store.assignFreeId());
    }

    public void testByteBudgetAndImageCountLimits() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        int half = (int) (KittyImageStore.MAX_STORED_BYTES / 2);
        assertFalse(store.wouldExceedLimits(1, half));
        store.reserve(1, 0, 1, 1, half);
        assertFalse(store.wouldExceedLimits(2, half));
        assertTrue(store.wouldExceedLimits(2, half + 1));
        assertFalse("replacing an image reclaims its budget first",
            store.wouldExceedLimits(1, half + 1));
        for (long id = 2; id <= KittyImageStore.MAX_STORED_IMAGES; id++) store.reserve(id, 0, 1, 1, 0);
        assertTrue(store.wouldExceedLimits(9999, 0));
        assertFalse("replacement does not add a new image", store.wouldExceedLimits(5, 0));
    }

    public void testCompleteAttachesOnlyToLiveReservation() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        store.reserve(4, 0, 2, 2, 16);
        assertEquals(16, store.totalBytes());
        assertTrue(store.complete(4, null, 32));
        assertEquals("real byte count replaces the estimate", 32, store.totalBytes());
        store.remove(4);
        assertEquals(0, store.totalBytes());
        assertFalse("a deleted reservation cannot be completed", store.complete(4, null, 32));
    }

    public void testAbandonOnlyRemovesPendingReservations() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        store.reserve(4, 0, 2, 2, 16);
        store.complete(4, null, 16);
        store.abandon(4);
        assertNotNull("a completed image survives abandon", store.get(4));
        store.reserve(5, 0, 2, 2, 16);
        store.abandon(5);
        assertNull(store.get(5));
    }

    public void testClearEmptiesEverything() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        store.reserve(1, 7, 2, 2, 16);
        store.clear();
        assertEquals(0, store.count());
        assertEquals(0, store.totalBytes());
        assertEquals(0, store.resolveId(0, 7));
    }

    /** An animated entry under an arbitrary id, so several can share one store. */
    private static KittyImageStore.Entry animatedEntry(KittyImageStore store, long id, int frames,
                                                       int gapMs, int frameBytes) {
        store.reserve(id, 0, 2, 2, 16);
        store.complete(id, null, 16);
        KittyImageStore.Entry entry = store.get(id);
        KittyImageStore.setFrameGap(entry, 1, gapMs);
        for (int i = 0; i < frames; i++) store.addFrame(entry, null, frameBytes, gapMs);
        return entry;
    }

    private static KittyImageStore.Entry animatedEntry(KittyImageStore store, int frames, int gapMs) {
        store.reserve(1, 0, 2, 2, 16);
        store.complete(1, null, 16);
        KittyImageStore.Entry entry = store.get(1);
        KittyImageStore.setFrameGap(entry, 1, gapMs);
        for (int i = 0; i < frames; i++) store.addFrame(entry, null, 16, gapMs);
        return entry;
    }

    public void testFrameBookkeepingAndGapEdits() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        KittyImageStore.Entry entry = animatedEntry(store, 2, 100);
        assertEquals(3, KittyImageStore.frameCount(entry));
        assertEquals(300, entry.animationDurationMs);
        assertEquals(32, store.totalFrameBytes());
        KittyImageStore.setFrameGap(entry, 2, 40);
        assertEquals(240, entry.animationDurationMs);
        assertEquals(40, KittyImageStore.frameGap(entry, 2));
        KittyImageStore.setFrameGap(entry, 3, -5);
        assertEquals("negative gaps clamp to gapless", 0, KittyImageStore.frameGap(entry, 3));
        store.remove(1);
        assertEquals("removing the image releases its frame quota", 0, store.totalFrameBytes());
    }

    public void testUnderMemoryPressureAnAnimationPausesOnTheFrameItShows() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        store.reserve(1, 0, 2, 2, 16);
        store.complete(1, null, 16);
        KittyImageStore.Entry entry = store.get(1);
        store.addFrame(entry, null, 24, 100);
        store.addFrame(entry, null, 40, 100);
        entry.animationState = KittyImageStore.ANIMATION_RUNNING;
        entry.currentFrame = 2;
        store.dropFramesKeepingShown(entry);
        assertEquals("the frame on screen is now the still image", 40, entry.byteCount);
        assertEquals(40, store.totalBytes());
        assertEquals("the other frames are let go", 0, store.totalFrameBytes());
        assertEquals(0, entry.currentFrame);
        assertEquals(KittyImageStore.ANIMATION_STOPPED, entry.animationState);
    }

    public void testAdvanceRunsLoopsAndStops() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        KittyImageStore.Entry entry = animatedEntry(store, 2, 100);
        entry.animationState = KittyImageStore.ANIMATION_RUNNING;
        entry.maxLoops = 2; // v=3: loop twice
        entry.frameShownAtUptime = 1000;
        assertFalse("not due yet", KittyImageStore.advanceAnimation(entry, 1050));
        assertTrue(KittyImageStore.advanceAnimation(entry, 1100));
        assertEquals(1, entry.currentFrame);
        assertTrue(KittyImageStore.advanceAnimation(entry, 1200));
        assertEquals(2, entry.currentFrame);
        assertTrue("wraps to the root frame on loop", KittyImageStore.advanceAnimation(entry, 1300));
        assertEquals(0, entry.currentFrame);
        assertEquals(1, entry.currentLoop);
        for (int i = 0; i < 2; i++) {
            KittyImageStore.advanceAnimation(entry, 1400 + i * 100);
        }
        assertEquals(2, entry.currentFrame);
        assertFalse("second wrap exhausts the loop budget", KittyImageStore.advanceAnimation(entry, 1600));
        assertFalse("an exhausted animation reports no deadline",
            KittyImageStore.nextAnimationDeadline(entry) >= 0);
    }

    public void testAdvanceSkipsGaplessFramesAndWaitsWhenLoading() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        KittyImageStore.Entry entry = animatedEntry(store, 3, 100);
        KittyImageStore.setFrameGap(entry, 2, 0); // frame 2 is gapless base data
        entry.animationState = KittyImageStore.ANIMATION_RUNNING;
        entry.frameShownAtUptime = 0;
        assertTrue(KittyImageStore.advanceAnimation(entry, 100));
        assertEquals("gapless frame 2 is skipped over", 2, entry.currentFrame);

        entry.animationState = KittyImageStore.ANIMATION_LOADING;
        entry.currentFrame = 3;
        entry.frameShownAtUptime = 200;
        assertFalse("loading mode waits at the last frame instead of looping",
            KittyImageStore.advanceAnimation(entry, 5000));
        assertEquals(3, entry.currentFrame);
        assertEquals("a waiting loading-mode animation must not spin the scheduler",
            -1, KittyImageStore.nextAnimationDeadline(entry));
    }

    /** Three frames of 100 ms each; the entry starts on the root frame at uptime 0. */
    private static KittyImageStore.Entry runningAnimation(KittyImageStore store, int maxLoops) {
        store.reserve(1, 0, 4, 4, 64);
        KittyImageStore.Entry entry = store.get(1);
        KittyImageStore.setFrameGap(entry, 1, 100);
        store.addFrame(entry, null, 64, 100);
        store.addFrame(entry, null, 64, 100);
        entry.animationState = KittyImageStore.ANIMATION_RUNNING;
        entry.maxLoops = maxLoops;
        entry.frameShownAtUptime = 0;
        return entry;
    }

    public void testCatchUpLandsWhereTheAnimationWouldHaveBeen() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        KittyImageStore.Entry entry = runningAnimation(store, 0);
        assertTrue(KittyImageStore.catchUpAnimation(entry, 250));
        assertEquals("two whole gaps and half of a third", 2, entry.currentFrame);
        assertEquals("the half-gap already served still counts", 200, entry.frameShownAtUptime);
        // Playback carries on from there rather than restarting the gap.
        assertFalse(KittyImageStore.advanceAnimation(entry, 250));
        assertTrue(KittyImageStore.advanceAnimation(entry, 300));
        assertEquals(0, entry.currentFrame);
    }

    public void testCatchUpCollapsesWholeCyclesInsteadOfWalkingThem() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        KittyImageStore.Entry entry = runningAnimation(store, 0);
        // A day of suspension at 300 ms a cycle: the walk must not step through 288,000 frames.
        assertTrue(KittyImageStore.catchUpAnimation(entry, 86_400_000L + 150));
        assertEquals(1, entry.currentFrame);
        assertEquals(86_400_000L + 100, entry.frameShownAtUptime);
    }

    public void testCatchUpCountsTheLoopsItSleptThroughAndStops() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        KittyImageStore.Entry entry = runningAnimation(store, 3);
        assertFalse("ten cycles exhaust a three-loop animation",
            KittyImageStore.catchUpAnimation(entry, 3000));
        assertEquals(3, entry.currentLoop);
        assertFalse(KittyImageStore.isAnimatable(entry));
        assertEquals("a finished animation rests where it was left", 0, entry.currentFrame);
    }

    public void testCatchUpOnAStoppedAnimationOnlyResetsTheClock() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        KittyImageStore.Entry entry = runningAnimation(store, 0);
        entry.animationState = KittyImageStore.ANIMATION_STOPPED;
        assertFalse(KittyImageStore.catchUpAnimation(entry, 5000));
        assertEquals(0, entry.currentFrame);
        assertEquals("it resumes its gap from now, not from before the suspension",
            5000, entry.frameShownAtUptime);
    }

    public void testCatchUpIsANoOpWithoutElapsedTime() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        KittyImageStore.Entry entry = runningAnimation(store, 0);
        entry.frameShownAtUptime = 500;
        assertFalse(KittyImageStore.catchUpAnimation(entry, 500));
        assertEquals(0, entry.currentFrame);
        assertEquals(500, entry.frameShownAtUptime);
    }

    public void testRemoveFramePromotesRootAndFollowsCurrent() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        KittyImageStore.Entry entry = animatedEntry(store, 3, 100);
        entry.currentFrame = 2;
        assertTrue(store.removeFrame(entry, 2));
        assertEquals(3, KittyImageStore.frameCount(entry));
        assertEquals("current frame index follows the removed predecessor", 1, entry.currentFrame);
        assertEquals(300, entry.animationDurationMs);

        assertTrue("deleting the root promotes frame 2", store.removeFrame(entry, 1));
        assertEquals(2, KittyImageStore.frameCount(entry));
        assertEquals(0, entry.currentFrame);
        assertEquals("the promoted frame's bytes move to the image quota",
            16, store.totalFrameBytes());

        assertTrue(store.removeFrame(entry, 99));
        assertEquals("an out-of-range number clamps to the last frame", 1, KittyImageStore.frameCount(entry));
        assertFalse("no extra frames left to delete", store.removeFrame(entry, 1));
    }

    public void testDropFramesReleasesTheQuotaAndStopsTheAnimation() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        KittyImageStore.Entry entry = animatedEntry(store, 3, 100);
        entry.animationState = KittyImageStore.ANIMATION_RUNNING;
        entry.currentFrame = 2;
        entry.currentLoop = 1;
        entry.frameShownAtUptime = 5000;

        assertEquals(48, store.dropFrames(entry));
        assertEquals(0, store.totalFrameBytes());
        assertEquals("only the root frame is left", 1, KittyImageStore.frameCount(entry));
        assertEquals("the root frame becomes what is displayed", 0, entry.currentFrame);
        assertEquals(KittyImageStore.ANIMATION_STOPPED, entry.animationState);
        assertEquals("the root gap is all the duration that is left", 100, entry.animationDurationMs);
        assertFalse(KittyImageStore.isAnimatable(entry));
        assertEquals("the image itself survives and stays placeable", entry, store.get(1));
        assertEquals(0, store.dropFrames(entry));
    }

    public void testTheByteQuotaIsSettledOnCommitNotOnAccept() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        store.reserve(1, 0, 8, 8, 256);
        KittyImageStore.Entry entry = store.get(1);
        int half = (int) (KittyImageStore.MAX_FRAME_BYTES / 2);
        store.reserveFrame(entry);
        store.reserveFrame(entry);
        store.reserveFrame(entry);
        assertEquals(3, entry.pendingFrames);
        assertEquals("nothing has committed yet", 0, store.totalFrameBytes());
        assertFalse("a queued frame holds its payload, not its pixels",
            store.wouldExceedFrameBytes(half));

        // The commits settle it, and the third one no longer fits.
        store.releaseFrame(entry);
        store.addFrame(entry, null, half, 40);
        store.releaseFrame(entry);
        store.addFrame(entry, null, half, 40);
        assertEquals(2L * half, store.totalFrameBytes());
        assertTrue(store.wouldExceedFrameBytes(1));

        // A failure releases without committing, so the count comes back.
        store.releaseFrame(entry);
        assertEquals(0, entry.pendingFrames);
    }

    public void testFoldingWalksTheAnimationInsteadOfEatingItsFront() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        store.reserve(1, 0, 4, 4, 64);
        KittyImageStore.Entry entry = store.get(1);
        KittyImageStore.setFrameGap(entry, 1, 10);
        for (int i = 0; i < 6; i++) store.addFrame(entry, null, 64, 10);
        assertEquals(70, entry.animationDurationMs);

        // Three folds take every other frame, not the first three: an animation thinned from the
        // front would only ever be seen ending.
        for (int i = 0; i < 3; i++) assertEquals(64, store.foldOneFrame(entry));
        assertEquals(4, KittyImageStore.frameCount(entry));
        assertEquals("the loop keeps its length", 70, entry.animationDurationMs);
        assertEquals("the root absorbed the frame folded into it", 20, entry.rootGapMs);
        assertEquals(20, KittyImageStore.frameGap(entry, 2));
        assertEquals(20, KittyImageStore.frameGap(entry, 3));
        assertEquals("the last frame was never a candidate", 10, KittyImageStore.frameGap(entry, 4));
        assertEquals(3 * 64, store.totalFrameBytes());
    }

    /** A client never hears of a fold, so the numbers it uses go on meaning the frames it sent. */
    public void testFoldedFramesLeaveTheOthersTheirNumbers() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        store.reserve(1, 0, 4, 4, 64);
        KittyImageStore.Entry entry = store.get(1);
        for (int i = 2; i <= 6; i++) store.addFrame(entry, null, 64, i);
        store.foldOneFrame(entry); // frame 2, into the root
        store.foldOneFrame(entry); // frame 4, into frame 3
        assertEquals("a folded frame is the one before it", 1, KittyImageStore.positionOf(entry, 2));
        assertEquals(2, KittyImageStore.positionOf(entry, 3));
        assertEquals(2, KittyImageStore.positionOf(entry, 4));
        assertEquals(4, KittyImageStore.positionOf(entry, 6));
        assertEquals("never sent", 0, KittyImageStore.positionOf(entry, 7));
        assertEquals(0, KittyImageStore.positionOf(entry, 0));
        KittyImageStore.setFrameGap(entry, 4, 99);
        assertEquals("not another frame's gap", 3 + 4, KittyImageStore.frameGap(entry, 2));

        assertTrue(store.removeFrame(entry, 4));
        assertEquals("it was gone already", 4, KittyImageStore.frameCount(entry));
        assertEquals("frame 5 is 4 now", 3, KittyImageStore.positionOf(entry, 4));
        assertTrue(store.removeFrame(entry, 1));
        assertEquals("the root stands for its folded frame 2", 4, KittyImageStore.frameCount(entry));
        assertEquals(2, KittyImageStore.positionOf(entry, 2));
        store.addFrame(entry, null, 64, 10);
        assertEquals("the next one sent is frame 5", 5, KittyImageStore.positionOf(entry, 5));
    }

    public void testFoldingKeepsTheDisplayedFrameInPlace() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        store.reserve(1, 0, 4, 4, 64);
        KittyImageStore.Entry entry = store.get(1);
        for (int i = 0; i < 4; i++) store.addFrame(entry, null, 64, 10);
        entry.currentFrame = 3;
        store.foldOneFrame(entry);
        assertEquals("a frame before the displayed one shifts it down", 2, entry.currentFrame);
    }

    public void testFoldingStopsWhenOnlyTheRootFrameIsLeft() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        store.reserve(1, 0, 4, 4, 64);
        KittyImageStore.Entry entry = store.get(1);
        store.addFrame(entry, null, 64, 10);
        assertEquals(64, store.foldOneFrame(entry));
        assertEquals("the root frame is not a candidate", 0, store.foldOneFrame(entry));
        assertEquals(0, store.totalFrameBytes());
    }

    public void testMakeRoomThinsTheAnimationInsteadOfRefusingTheRestOfIt() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        store.reserve(1, 0, 8, 8, 256);
        KittyImageStore.Entry entry = store.get(1);
        int frameBytes = (int) (KittyImageStore.MAX_FRAME_BYTES / 8);
        KittyImageStore.setFrameGap(entry, 1, 30);
        // Eight extra frames spend the frame quota exactly; the root frame is on the image quota.
        for (int i = 0; i < 8; i++) {
            assertTrue(store.makeRoomForFrame(entry, frameBytes, null));
            store.addFrame(entry, null, frameBytes, 30);
        }
        // Not MAX_FRAME_BYTES itself: the quota is sized from the device, so eight equal frames
        // only fill it to the nearest multiple of eight.
        assertEquals(8L * frameBytes, store.totalFrameBytes());
        long lengthBefore = entry.animationDurationMs;

        // The ninth does not answer ENOSPC; one existing frame is folded away to seat it, so the
        // animation stays exactly at the quota rather than being halved and refilled.
        assertTrue(store.makeRoomForFrame(entry, frameBytes, null));
        store.addFrame(entry, null, frameBytes, 30);
        assertEquals("one folded out, one added", 9, KittyImageStore.frameCount(entry));
        assertEquals(8L * frameBytes, store.totalFrameBytes());
        assertEquals("and it is still the same animation, one frame longer",
            lengthBefore + 30, entry.animationDurationMs);
    }

    public void testInFlightFramesCountAgainstThePerImageFrameLimit() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        store.reserve(1, 0, 2, 2, 16);
        KittyImageStore.Entry entry = store.get(1);
        for (int i = 0; i < KittyImageStore.MAX_FRAMES_PER_IMAGE; i++) store.reserveFrame(entry);
        assertTrue("frames in flight fill the count too", store.wouldExceedFrameLimits(entry, 16));
        store.releaseFrame(entry);
        assertFalse(store.wouldExceedFrameLimits(entry, 16));
    }

    public void testReleasingAcrossAClearCannotDriveTheLedgerNegative() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        store.reserve(1, 0, 8, 8, 256);
        KittyImageStore.Entry entry = store.get(1);
        store.reserveFrame(entry);
        store.clear();
        // The decode that was in flight during the clear still lands and releases.
        store.releaseFrame(entry);
        assertEquals(0, entry.pendingFrames);
        store.reserve(2, 0, 8, 8, 256);
        assertFalse("a cleared store starts from a clean quota",
            store.wouldExceedFrameLimits(store.get(2), (int) KittyImageStore.MAX_FRAME_BYTES));
    }

    public void testReclaimFrameBudgetDropsOnlyUnreachableAnimations() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        int frameBytes = (int) (KittyImageStore.MAX_FRAME_BYTES / 4);
        KittyImageStore.Entry orphan = animatedEntry(store, 1, 2, 100, frameBytes);
        KittyImageStore.Entry placed = animatedEntry(store, 2, 1, 100, frameBytes);
        KittyImageStore.Entry placeholder = animatedEntry(store, 3, 1, 100, frameBytes);
        store.putVirtualPlacement(placeholder,
            new KittyImageStore.VirtualPlacement(0, 0, 0, 2, 2, 2, 2));
        KittyImageStore.Entry incoming = animatedEntry(store, 4, 0, 100, frameBytes);

        assertTrue("the quota is full", store.wouldExceedFrameLimits(incoming, frameBytes));
        assertTrue(store.reclaimFrameBudget(incoming, frameBytes, id -> id == 2));
        assertEquals("the unreachable animation paid for the new frame", 1,
            KittyImageStore.frameCount(orphan));
        assertEquals("an animation with a placement is untouched", 2,
            KittyImageStore.frameCount(placed));
        assertEquals("an animation with a placeholder prototype is untouched", 2,
            KittyImageStore.frameCount(placeholder));
        assertFalse(store.wouldExceedFrameLimits(incoming, frameBytes));
    }

    public void testReclaimFrameBudgetFallsBackToTheOldestPlacedAnimation() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        int frameBytes = (int) (KittyImageStore.MAX_FRAME_BYTES / 2);
        KittyImageStore.Entry oldest = animatedEntry(store, 1, 1, 100, frameBytes);
        KittyImageStore.Entry incoming = animatedEntry(store, 2, 1, 100, frameBytes);

        assertTrue("the quota is full with nothing unreachable in it",
            store.wouldExceedFrameLimits(incoming, frameBytes));
        assertTrue(store.reclaimFrameBudget(incoming, frameBytes, id -> true));
        assertEquals("the oldest animation gave up its motion", 1,
            KittyImageStore.frameCount(oldest));
        assertEquals("the growing animation never drops its own frames", 2,
            KittyImageStore.frameCount(incoming));
    }

    /**
     * The pixel generation is what lets a renderer replay a row showing an animation instead of
     * recording it again, so it has to move on every change to the pixels a placeholder would draw
     * and hold still otherwise. A stamp that fails to move freezes a cell on screen; one that
     * moves for nothing gives back the whole saving.
     */
    public void testPixelGenerationMovesForEveryChangeToTheDisplayedPixels() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        KittyImageStore.Entry entry = animatedEntry(store, 2, 100);
        entry.animationState = KittyImageStore.ANIMATION_RUNNING;
        entry.frameShownAtUptime = 1000;

        long stamp = entry.pixelGeneration;
        assertTrue("a stored image always has a stamp", stamp > 0);

        assertFalse(KittyImageStore.advanceAnimation(entry, 1050));
        assertEquals("a tick that flips nothing changes nothing", stamp, entry.pixelGeneration);

        assertTrue(KittyImageStore.advanceAnimation(entry, 1100));
        assertTrue("a frame flip moves it", entry.pixelGeneration > stamp);
        stamp = entry.pixelGeneration;

        KittyImageStore.setFrameGap(entry, 2, 50);
        assertEquals("re-timing an animation does not repaint it", stamp, entry.pixelGeneration);
        store.addFrame(entry, null, 16, 100);
        assertEquals("appending a frame does not change the one on display",
            stamp, entry.pixelGeneration);

        store.replaceFrameBitmap(entry, 2, null, 16);
        assertTrue("frame data landing moves it", entry.pixelGeneration > stamp);
        stamp = entry.pixelGeneration;

        assertTrue(store.removeFrame(entry, 2));
        assertTrue("deleting a frame renumbers the rest, so it moves", entry.pixelGeneration > stamp);
        stamp = entry.pixelGeneration;

        store.foldOneFrame(entry);
        assertTrue("thinning renumbers the rest too", entry.pixelGeneration > stamp);
        stamp = entry.pixelGeneration;

        store.dropFrames(entry);
        assertTrue("falling back to the root frame moves it", entry.pixelGeneration > stamp);
        stamp = entry.pixelGeneration;

        store.putVirtualPlacement(entry,
            new KittyImageStore.VirtualPlacement(7, 0, 0, 2, 2, 1, 1));
        assertTrue("a placement's crop is half of what a cell draws", entry.pixelGeneration > stamp);
        stamp = entry.pixelGeneration;

        assertEquals(1, KittyImageStore.removeVirtualPlacements(entry, 7));
        assertTrue("and taking it away is the other half", entry.pixelGeneration > stamp);
        stamp = entry.pixelGeneration;
        assertEquals(0, KittyImageStore.removeVirtualPlacements(entry, 7));
        assertEquals("removing nothing repaints nothing", stamp, entry.pixelGeneration);
    }

    public void testCatchUpStampsOnlyWhenTheDisplayedFrameActuallyMoved() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        KittyImageStore.Entry entry = animatedEntry(store, 2, 100);
        entry.animationState = KittyImageStore.ANIMATION_RUNNING;
        entry.frameShownAtUptime = 1000;

        long stamp = entry.pixelGeneration;
        assertFalse(KittyImageStore.catchUpAnimation(entry, 1000));
        assertEquals("no elapsed time, no repaint", stamp, entry.pixelGeneration);

        assertTrue(KittyImageStore.catchUpAnimation(entry, 1250));
        assertTrue(entry.pixelGeneration > stamp);
        stamp = entry.pixelGeneration;

        assertFalse("a whole cycle lands back on the same frame",
            KittyImageStore.catchUpAnimation(entry, 1550));
        assertEquals(stamp, entry.pixelGeneration);
    }

    /**
     * The renderer remembers a stamp against an image id, and the client owns its ids: a delete
     * followed by a fresh transmission must not hand the new image a stamp the old one was already
     * seen with, or the cell showing it stops updating.
     */
    public void testAGoneImageStampsZeroAndAReplacementNeverReusesAStamp() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        store.reserve(3, 0, 2, 2, 16);
        long first = store.generationOf(3);
        assertTrue(first > 0);

        store.remove(3);
        assertEquals("a deleted image draws nothing, and says so", 0, store.generationOf(3));

        store.reserve(3, 0, 2, 2, 16);
        assertTrue("the same id transmitted again is a different image",
            store.generationOf(3) > first);
        long second = store.generationOf(3);

        store.reserve(3, 0, 4, 4, 64);
        assertTrue("and so is a replacement in place", store.generationOf(3) > second);

        store.clear();
        assertEquals(0, store.generationOf(3));
        assertEquals("an id that was never stored is indistinguishable from a gone one",
            0, store.generationOf(999));
    }

    public void testReclaimFrameBudgetRefusesWhatCannotFitAtAll() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        KittyImageStore.Entry entry = animatedEntry(store, 1, 1, 100, 16);
        int impossible = (int) Math.min(Integer.MAX_VALUE, KittyImageStore.MAX_FRAME_BYTES + 1);

        assertFalse("no amount of reclaiming fits a frame larger than the whole quota",
            store.reclaimFrameBudget(entry, impossible, id -> false));
        assertEquals("and nothing was thrown away chasing it", 2,
            KittyImageStore.frameCount(entry));

        KittyImageStore.Entry full = animatedEntry(store, 2, KittyImageStore.MAX_FRAMES_PER_IMAGE,
            100, 0);
        assertFalse("a per-image frame count is not a byte problem, so reclaiming cannot help",
            store.reclaimFrameBudget(full, 0, id -> false));
    }

    private static final int FOUR_MIB = 4 * 1024 * 1024;

    /** A full store evicts older unplaced images, oldest first, and keeps placed ones (spec finding 2). */
    public void testAFullStoreEvictsTheOldestUnplacedImagesFirst() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        for (long id = 1; id <= 8; id++) store.reserve(id, 0, 1024, 1024, FOUR_MIB);
        assertTrue(store.wouldExceedLimits(9, FOUR_MIB));
        // 1 is placed; 2 is the oldest image nothing displays.
        assertTrue(store.makeRoomForImage(9, FOUR_MIB, id -> id == 1));
        assertNotNull("a placed image is never evicted", store.get(1));
        assertNull("the oldest unplaced image went", store.get(2));
        assertNotNull("only as many as needed", store.get(3));
        store.reserve(9, 0, 1024, 1024, FOUR_MIB);
        assertTrue(store.makeRoomForImage(10, 2 * FOUR_MIB, id -> id == 1));
        assertNull(store.get(3));
        assertNull(store.get(4));
        assertNotNull(store.get(5));
    }

    /** When even every unplaced image would not make room, nothing is evicted and the upload is refused. */
    public void testAStoreFullOfPlacedImagesRefusesAndKeepsEverything() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        for (long id = 1; id <= 8; id++) store.reserve(id, 0, 1024, 1024, FOUR_MIB);
        assertFalse("every image is placed", store.makeRoomForImage(9, FOUR_MIB, id -> true));
        assertFalse("one unplaced image is not room for two", store.makeRoomForImage(9, 2 * FOUR_MIB, id -> id != 8));
        for (long id = 1; id <= 8; id++) assertNotNull(store.get(id));
    }

    /** Count, not only bytes: the 257th image evicts the oldest unplaced one. */
    public void testTheImageCountLimitEvictsToo() {
        KittyImageStore store = new KittyImageStore(new KittyImageStore.FrameBudget());
        for (long id = 1; id <= KittyImageStore.MAX_STORED_IMAGES; id++) store.reserve(id, 0, 1, 1, 4);
        assertTrue(store.makeRoomForImage(1000, 4, id -> false));
        assertNull(store.get(1));
        assertNotNull(store.get(2));
    }
}
