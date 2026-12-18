package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.ai.LayeredStore;
import com.termux.ai.LayeredTaps;
import com.termux.app.journal.EditJournal;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Depth effects' draft: one Undo step per change, a drag is one step, Revert puts back what is on the phone. */
public class DepthDraftTest {

    private EditJournal mJournal;
    private WallpaperSteps mWallpaperSteps;
    private DepthDraft.Steps mSteps;
    private final List<DepthDraft.Values> mShown = new ArrayList<>();
    private DepthDraft mDraft;

    @Before public void setUp() {
        mJournal = new EditJournal();
        mWallpaperSteps = new WallpaperSteps();
        mWallpaperSteps.attach(mJournal);
        mSteps = back -> mWallpaperSteps.standing(mWallpaperSteps.record(WallpaperSteps.Kind.OTHER, back));
        mDraft = new DepthDraft((now, was) -> mShown.add(now));
    }

    private static DepthDraft.Values saved() {
        return new DepthDraft.Values(true, "l1", null, Float.NaN, new ArrayList<LayeredTaps.Tap>(),
            DepthLook.FIRST.withLock(true));
    }

    @Test public void eachChangeIsOneStepAndUndoGoesBack() {
        DepthDraft.Values saved = saved();
        mDraft.open(saved);
        assertTrue(mDraft.change(saved.withTilt(true), mSteps));
        assertTrue(mDraft.change(mDraft.now().withLock(false), mSteps));
        assertEquals(2, mJournal.size());
        assertTrue(mDraft.changed());

        assertTrue(mJournal.undo());
        assertTrue(mDraft.now().look.tilt);
        assertTrue(mDraft.now().look.lock);
        assertTrue(mJournal.undo());
        assertEquals(saved, mDraft.now());
        assertFalse(mDraft.changed());
        // Every change and every undo was shown on the live screen.
        assertEquals(4, mShown.size());
    }

    @Test public void aCarriedDraftContinuesItsStepsInANewDraft() {
        DepthDraft.Values saved = saved();
        mDraft.open(saved);
        mDraft.change(saved.withTilt(true), mSteps);
        mDraft.change(mDraft.now().withLock(false), mSteps);
        DepthDraft.Carried carried = mDraft.carry();
        DepthDraft.Values edited = mDraft.now();
        assertEquals(saved, carried.saved());

        // A rebuilt window: another journal, another draft; the old window's objects are gone.
        mDraft.close();
        EditJournal journal = new EditJournal();
        WallpaperSteps steps = new WallpaperSteps();
        steps.attach(journal);
        DepthDraft next = new DepthDraft((now, was) -> mShown.add(now));
        next.open(DepthDraft.Values.off(DepthLook.FIRST));
        next.takeBack(carried, back -> steps.standing(steps.record(WallpaperSteps.Kind.OTHER, back)));

        assertEquals(edited, next.now());
        assertEquals(2, journal.size());
        assertTrue(journal.undo());
        assertTrue(next.now().look.tilt);
        assertTrue(next.now().look.lock);
        assertEquals(EditJournal.RevertResult.DONE, journal.revert());
        assertEquals(saved, next.now());
        assertEquals(0, journal.size());
        assertNull("nothing left to carry", next.carry());
    }

    @Test public void aStepUndoneOrDroppedIsNotCarried() {
        DepthDraft.Values saved = saved();
        mDraft.open(saved);
        mDraft.change(saved.withTilt(true), mSteps);
        mDraft.change(mDraft.now().withLock(false), mSteps);
        assertEquals(2, mDraft.carry().backs.size());

        // The journal let the steps go by a bound other than the cap: none is carried.
        mWallpaperSteps.clear();
        assertNull(mDraft.carry());
        mDraft.change(mDraft.now().withTilt(false), mSteps);
        assertEquals(1, mDraft.carry().backs.size());

        // An undo that applied takes its step out of the carry.
        assertTrue(mJournal.undo());
        assertNull(mDraft.carry());
    }

    @Test public void noStepsCarryNothing() {
        mDraft.open(saved());
        assertNull(mDraft.carry());
    }

    @Test public void aChangeToTheSameLookIsNoStep() {
        DepthDraft.Values saved = saved();
        mDraft.open(saved);
        assertFalse(mDraft.change(saved(), mSteps));
        assertEquals(0, mJournal.size());
        assertTrue(mShown.isEmpty());
    }

    @Test public void aDragIsOneStepWhenLetGo() {
        DepthDraft.Values saved = saved();
        mDraft.open(saved);
        WallpaperClock c = saved.look.clock;
        for (float height : new float[] {0.3f, 0.4f, 0.5f}) {
            mDraft.preview(mDraft.now().withClock(c.withPlace(c.across, height)));
        }
        assertEquals(0, mJournal.size());
        mDraft.settle(mSteps);
        assertEquals(1, mJournal.size());
        assertEquals(0.5f, mDraft.now().look.clock.height, 0f);
        assertTrue(mJournal.undo());
        assertEquals(saved, mDraft.now());
    }

    @Test public void aCancelledDragLeavesNoStep() {
        DepthDraft.Values saved = saved();
        mDraft.open(saved);
        mDraft.preview(saved.withLevel(0.2f));
        mDraft.cancelDrag();
        mDraft.settle(mSteps);
        assertEquals(0, mJournal.size());
        assertEquals(saved, mDraft.now());
    }

    @Test public void revertPutsBackWhatIsOnThePhone() {
        DepthDraft.Values saved = saved();
        mDraft.open(saved);
        mDraft.change(saved.withOn(false), mSteps);
        mDraft.change(mDraft.now().withOn(true).withTaps(Arrays.asList(new LayeredTaps.Tap(1, 0.5f, 0.5f, true))),
            mSteps);
        mDraft.change(mDraft.now().withTaps(new ArrayList<LayeredTaps.Tap>()).withLevel(0.3f), mSteps);
        mJournal.revert();
        assertEquals(saved, mDraft.now());
        assertFalse(mDraft.changed());
    }

    @Test public void aClosedDraftTakesNoChange() {
        DepthDraft.Values saved = saved();
        mDraft.open(saved);
        mDraft.close();
        assertNull(mDraft.now());
        assertFalse(mDraft.change(saved.withTilt(true), mSteps));
        assertEquals(0, mJournal.size());
    }

    @Test public void valuesCompareNotANumberLevelsAsEqual() {
        assertEquals(saved(), saved());
        assertEquals(saved().hashCode(), saved().hashCode());
        assertFalse(saved().equals(saved().withLevel(0.5f)));
    }

    @Test public void restoresSavedDepthLevel() {
        LayeredStore.Choices choices = new LayeredStore.Choices(LayeredStore.Front.DEPTH, "", 0.35f, false, true,
            1L, true, new ArrayList<LayeredTaps.Tap>(), 0);
        DepthDraft.Values values = DepthDraft.Values.of(true, "l1", null, choices, DepthLook.FIRST);
        assertEquals(0.35f, values.level, 0f);
        assertFalse(values.defaultLevel());
    }

    @Test public void theDefaultLevelIsItsOwnValue() {
        DepthDraft.Values saved = saved().withLevel(0.35f);
        DepthDraft.Values reset = saved.withLevel(DepthDraft.Values.DEFAULT_LEVEL);
        assertTrue(reset.defaultLevel());
        assertFalse(saved.equals(reset));
        assertFalse(Float.isNaN(reset.level));
    }

    @Test public void valuesAreForOnePhoto() {
        java.io.File a = new java.io.File("/tmp/a.jpg");
        DepthDraft.Values forA = new DepthDraft.Values(true, "l1", a, Float.NaN, new ArrayList<LayeredTaps.Tap>(),
            DepthLook.FIRST.withLock(true));
        assertFalse(forA.equals(saved()));
        assertEquals(a, forA.withTilt(true).photo);
    }

    /** Tilt's strength is part of the draft: a change is a step, every other change keeps it. */
    @Test public void theStrengthIsPartOfTheDraft() {
        DepthDraft.Values saved = saved();
        assertEquals(DepthLook.DEFAULT_STRENGTH, saved.look.strength, 0f);
        DepthDraft.Values stronger = saved.withStrength(0.8f);
        assertEquals(0.8f, stronger.look.strength, 0f);
        assertNotEquals(saved, stronger);
        assertNotEquals(saved.hashCode(), stronger.hashCode());
        assertEquals(stronger, saved.withStrength(0.8f));
        assertEquals("kept by a tilt change", 0.8f, stronger.withTilt(false).look.strength, 0f);
        assertEquals("by the clock", 0.8f, stronger.withClock(stronger.look.clock.withSize(0.9f)).look.strength, 0f);
        assertEquals("by the level", 0.8f, stronger.withLevel(0.3f).look.strength, 0f);
        assertEquals("by the lock", 0.8f, stronger.withLock(false).look.strength, 0f);
        assertEquals("by the switch", 0.8f, stronger.withOn(false).look.strength, 0f);
        assertEquals("by the taps", 0.8f, stronger.withTaps(new ArrayList<LayeredTaps.Tap>()).look.strength, 0f);
    }
}
