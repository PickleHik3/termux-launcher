package com.termux.app.chrome.wallpaper;

import com.termux.R;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.ai.LayeredMaker;
import com.termux.ai.LayeredTaps;
import com.termux.ai.LayeredTaps.Tap;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The making screen's tap-to-choose: the taps before Apply, the one-at-a-time queue, and when the tool shows. */
public class LayeredTapDraftTest {

    private static final List<Tap> NONE = Collections.emptyList();

    @Test
    public void aSecondTapWhileOneRunsWaitsAndANewerOneReplacesItSoTapsNeverPileUp() {
        LayeredTapDraft draft = new LayeredTapDraft(NONE, NONE, 0);
        assertTrue(draft.offer(0.1f, 0.1f));
        int first = draft.takeId();
        assertFalse(draft.offer(0.2f, 0.2f));
        assertFalse(draft.offer(0.3f, 0.3f));
        LayeredTapDraft.Point next = draft.finished(new Tap(first, 0.1f, 0.1f, true));
        assertNotNull(next);
        assertEquals("the newest waiting tap runs", 0.3f, next.x, 0f);
        assertTrue(draft.running());
        assertNull("nothing else waited", draft.finished(null));
        assertFalse(draft.running());
        assertEquals(1, draft.taps().size());
    }

    @Test
    public void aFailedTapLeavesTheTapsAsTheyWere() {
        LayeredTapDraft draft = new LayeredTapDraft(NONE, NONE, 0);
        draft.offer(0.5f, 0.5f);
        draft.takeId();
        draft.finished(null);
        assertTrue(draft.taps().isEmpty());
        assertFalse(draft.changed());
    }

    @Test
    public void undoStepsBackOneTapAndResetReturnsToTheAutomaticSubject() {
        List<Tap> saved = Arrays.asList(new Tap(1, 0.1f, 0.1f, true), new Tap(2, 0.2f, 0.2f, false));
        LayeredTapDraft draft = new LayeredTapDraft(saved, saved, 0);
        assertFalse("reopens as saved", draft.changed());
        assertEquals(saved, draft.taps());
        assertTrue(draft.undo());
        assertEquals(saved.subList(0, 1), draft.taps());
        assertTrue(draft.changed());
        assertTrue(draft.reset());
        assertTrue(draft.taps().isEmpty());
        assertFalse(draft.undo());
        assertFalse(draft.reset());
    }

    @Test
    public void idsOnlyGrowPastEverySavedOneSoAnUndoneTapNeverOverwritesASavedObject() {
        List<Tap> saved = Arrays.asList(new Tap(1, 0.1f, 0.1f, true), new Tap(4, 0.2f, 0.2f, true));
        LayeredTapDraft draft = new LayeredTapDraft(saved, saved, 0);
        draft.undo();
        draft.undo();
        assertEquals(5, draft.takeId());
        assertEquals(6, draft.takeId());
        LayeredTapDraft restored = new LayeredTapDraft(saved, NONE, 9);
        assertEquals("a restored screen keeps its counter", 9, restored.nextId());
    }

    @Test
    public void aFullListTakesNoMoreTaps() {
        LayeredTapDraft draft = new LayeredTapDraft(NONE, NONE, 0);
        for (int i = 0; i < LayeredTaps.MAX_TAPS; i++) {
            draft.offer(0.5f, 0.5f);
            draft.finished(new Tap(draft.takeId(), 0.5f, 0.5f, i % 2 == 0));
        }
        assertTrue(draft.full());
        draft.offer(0.5f, 0.5f);
        draft.finished(new Tap(draft.takeId(), 0.5f, 0.5f, true));
        assertEquals(LayeredTaps.MAX_TAPS, draft.taps().size());
    }

    // ---- When the tool shows (LayeredMaking) ----

    @Test
    public void aMadeSubjectFrontShowsTheTapToolAndADepthCutShowsTheSliderInstead() {
        LayeredMaking.Shown tapping = LayeredMaking.of(null, new LayeredMaking.Made(false, false, true), true, 0L, false);
        assertEquals(LayeredMaking.Kind.READY, tapping.kind);
        assertTrue(tapping.tapTool);
        assertFalse(tapping.slider);
        assertTrue(tapping.showFront);

        LayeredMaking.Shown emptyFront = LayeredMaking.of(null, new LayeredMaking.Made(false, true, true), true, 0L,
            false);
        assertTrue("an empty front can still gain an object", emptyFront.tapTool);
        assertTrue(emptyFront.showFront);

        LayeredMaking.Shown cut = LayeredMaking.of(null, new LayeredMaking.Made(true, false, false), true, 0L, false);
        assertFalse(cut.tapTool);
        assertTrue(cut.slider);

        LayeredMaking.Shown running = LayeredMaking.of(new LayeredMaking.Make(LayeredMaker.Phase.RUNNING, "objects",
            40, 70, "", "", false), null, true, 0L, false);
        assertEquals(LayeredMaking.Step.OBJECTS, running.step);
        assertFalse(running.tapTool);
        assertTrue("the front is found before the objects step", running.showFront);
    }

    @Test
    public void aFailedTapStatesAPlainReason() {
        assertEquals(R.string.layered_photo_tap_failed_nothing, com.termux.ai.MakeFailure.of("nothing_found").tapText());
        assertEquals(R.string.layered_photo_failed_busy, com.termux.ai.MakeFailure.of("depth_busy").tapText());
        assertEquals(R.string.layered_photo_failed_memory, com.termux.ai.MakeFailure.of("insufficient_memory").tapText());
        assertEquals(R.string.layered_photo_tap_failed_missing, com.termux.ai.MakeFailure.of("subject_model_missing").tapText());
        assertEquals(R.string.layered_photo_tap_failed_missing, com.termux.ai.MakeFailure.of("download_failed").tapText());
        assertEquals(R.string.layered_photo_tap_failed_other, com.termux.ai.MakeFailure.of("tai_runtime_crashed").tapText());
    }

    /** Edit mode's Undo puts a list back; a tap running then is not added when it ends. */
    @Test public void restoredListDropsTheRunningTap() {
        Tap a = new Tap(1, 0.1f, 0.1f, true);
        Tap b = new Tap(2, 0.2f, 0.2f, false);
        LayeredTapDraft draft = new LayeredTapDraft(java.util.Collections.<Tap>emptyList(), Arrays.asList(a, b), 3);
        assertTrue(draft.offer(0.5f, 0.5f));
        draft.restore(Arrays.asList(a));
        assertEquals(Arrays.asList(a), draft.taps());
        assertNull(draft.finished(new Tap(draft.takeId(), 0.5f, 0.5f, true)));
        assertEquals(Arrays.asList(a), draft.taps());
        assertFalse(draft.running());
    }
}
