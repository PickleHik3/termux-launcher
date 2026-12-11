package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.ai.LayeredTaps;
import com.termux.ai.LayeredTaps.Tap;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The making screen's tap tool driven as the user does: add, add, remove, undo, reset. */
public class LayeredTapSessionTest {

    private static final List<Tap> NONE = Collections.emptyList();
    private static final int W = 4;
    private static final int H = 4;

    /** A 4 x 4 plane, white where {@code rows} has a 1 (row by row). */
    private static byte[] plane(String rows) {
        byte[] out = new byte[W * H];
        for (int i = 0; i < out.length; i++) out[i] = rows.charAt(i) == '1' ? (byte) 255 : 0;
        return out;
    }

    // The horse in the middle; the treeline, the grass and the horse as the decoder finds them.
    private static final String HORSE = "0000" + "0110" + "0110" + "0000";
    private static final String TREES = "1111" + "0000" + "0000" + "0000";
    private static final String GRASS = "0000" + "0000" + "0000" + "1111";

    private static LayeredTapSession session() {
        return new LayeredTapSession(plane(HORSE), W, H, new HashMap<>(), new LayeredTapDraft(NONE, NONE, 0));
    }

    /** Makes the front as the screen does and shows it. */
    private static byte[] show(LayeredTapSession session) {
        byte[] front = session.plan().make();
        session.shown(front);
        return front;
    }

    @Test
    public void addAddRemoveUndoResetEndsOnTheAutomaticSubjectByteForByte() {
        LayeredTapSession session = session();
        byte[] auto = plane(HORSE);
        assertArrayEquals(auto, show(session));

        LayeredTapSession.Run trees = session.offer(0.5f, 0.1f);
        assertNotNull(trees);
        assertTrue("the treeline is outside the front: the tap adds", trees.tap.add);
        assertNull(session.finish(trees, plane(TREES)));
        show(session);

        LayeredTapSession.Run grass = session.offer(0.5f, 0.9f);
        assertNotNull(grass);
        assertNull(session.finish(grass, plane(GRASS)));
        byte[] beforeRemove = show(session);
        assertArrayEquals(plane("1111" + "0110" + "0110" + "1111"), beforeRemove);

        LayeredTapSession.Run horse = session.offer(0.4f, 0.4f);
        assertNotNull(horse);
        assertFalse("the horse is in the front: the tap removes", horse.tap.add);
        session.finish(horse, plane(HORSE));
        assertArrayEquals(plane("1111" + "0000" + "0000" + "1111"), show(session));

        assertTrue(session.undo());
        assertArrayEquals("undo is the front before the last tap", beforeRemove, show(session));

        assertTrue(session.reset());
        assertFalse(session.draft().canUndo());
        assertArrayEquals("reset is the automatic subject", auto, show(session));
    }

    @Test
    public void aTapThatFinishesAfterAResetDoesNotComeBack() {
        LayeredTapSession session = session();
        LayeredTapSession.Run trees = session.offer(0.5f, 0.1f);
        assertNotNull(trees);
        session.finish(trees, plane(TREES));
        show(session);

        LayeredTapSession.Run grass = session.offer(0.5f, 0.9f);
        assertNotNull(grass);
        assertNull("a tap while one runs waits", session.offer(0.1f, 0.5f));
        assertTrue(session.reset());
        assertNull("the reset dropped the waiting tap too", session.finish(grass, plane(GRASS)));
        assertFalse(session.draft().canUndo());
        assertFalse(session.draft().running());
        assertArrayEquals(plane(HORSE), show(session));

        LayeredTapSession.Run next = session.offer(0.5f, 0.9f);
        assertNotNull("the tool takes taps again", next);
        session.finish(next, plane(GRASS));
        assertArrayEquals(plane(HORSE.substring(0, 12) + "1111"), show(session));
    }

    @Test
    public void theAutomaticSubjectIsNeverWrittenByACombine() {
        byte[] auto = plane(HORSE);
        LayeredTapSession session = new LayeredTapSession(auto, W, H, new HashMap<>(),
            new LayeredTapDraft(NONE, NONE, 0));
        LayeredTapSession.Run trees = session.offer(0.5f, 0.1f);
        assertNotNull(trees);
        session.finish(trees, plane(TREES));
        show(session);
        assertArrayEquals(plane(HORSE), auto);
    }

    @Test
    public void aTapOnWhatATapAddedTakesItOutWholeAndATapOnWhatOneRemovedPutsItBack() {
        LayeredTapSession session = session();
        show(session);
        LayeredTapSession.Run trees = session.offer(0.5f, 0.1f);
        assertNull(session.finish(trees, plane(TREES)));
        show(session);
        assertFalse("grass no tap touched: a tap there is its own", session.takeBack(0.5f, 0.9f));
        assertFalse("the horse is the subject found, not a tap's", session.takeBack(0.4f, 0.4f));

        // Anywhere on the treeline, not only where it was tapped: the whole tap goes.
        assertTrue(session.takeBack(0.9f, 0.1f));
        assertTrue(session.draft().taps().isEmpty());
        assertArrayEquals(plane(HORSE), show(session));

        // A remove is taken back the same way.
        LayeredTapSession.Run horse = session.offer(0.4f, 0.4f);
        assertFalse("inside the front: the tap removes", horse.tap.add);
        assertNull(session.finish(horse, plane(HORSE)));
        assertArrayEquals(plane("0000000000000000"), show(session));
        assertTrue(session.takeBack(0.6f, 0.6f));
        assertArrayEquals(plane(HORSE), show(session));
    }

    @Test
    public void tapsStandOnADepthCutWhereNoSubjectWasFound() {
        LayeredTapSession session = new LayeredTapSession(null, W, H, new HashMap<>(),
            new LayeredTapDraft(NONE, NONE, 0));
        assertNull(session.found());
        byte[] cut = plane(GRASS);
        byte[] front = session.plan().makeOver(cut);
        session.shown(front, cut);
        assertArrayEquals(cut, front);
        LayeredTapSession.Run trees = session.offer(0.5f, 0.1f);
        assertTrue("outside the cut: the tap adds", trees.tap.add);
        assertNull(session.finish(trees, plane(TREES)));
        front = session.plan().makeOver(cut);
        session.shown(front, cut);
        assertArrayEquals(plane("1111" + "0000" + "0000" + "1111"), front);
        assertFalse("the cut's own front is not a tap's", session.takeBack(0.5f, 0.9f));
        assertTrue(session.takeBack(0.1f, 0.1f));
        assertArrayEquals("the cut is never written", plane(GRASS), cut);
    }

    @Test
    public void aTapThatWaitedOnTheObjectBeingAddedTakesItBackInsteadOfAddingItAgain() {
        LayeredTapSession session = session();
        show(session);
        LayeredTapSession.Run trees = session.offer(0.5f, 0.1f);
        assertNotNull(trees);
        assertNull("the second tap waits behind the first", session.offer(0.9f, 0.1f));
        LayeredTapDraft.Point waiting = session.finish(trees, plane(TREES));
        assertNotNull(waiting);
        // The screen has not shown the treeline yet: the waiting tap is still judged with it in.
        assertNull("it takes the treeline back; nothing runs", session.next(waiting));
        assertTrue(session.draft().taps().isEmpty());
        assertFalse(session.draft().running());
        assertArrayEquals(plane(HORSE), show(session));

        // A waiting tap somewhere else runs.
        LayeredTapSession.Run again = session.offer(0.5f, 0.1f);
        assertNull(session.offer(0.4f, 0.4f));
        LayeredTapDraft.Point horse = session.finish(again, plane(TREES));
        LayeredTapSession.Run removes = session.next(horse);
        assertNotNull(removes);
        assertFalse("on the horse, in front from the start: it removes", removes.tap.add);
        assertNull(session.finish(removes, plane(HORSE)));

        // Whether a tap adds is read from the taps as they stand, not from a screen that is behind:
        // the treeline was just taken back, and the front showing it has not been made over yet.
        show(session);
        assertTrue(session.takeBack(0.9f, 0.1f));
        LayeredTapSession.Run back = session.offer(0.5f, 0.1f);
        assertNotNull(back);
        assertTrue("the treeline is out again: a tap on it adds", back.tap.add);
    }

    @Test
    public void aTapThatWaitedRunsNothingWhenTheListHasNoRoomLeft() {
        List<LayeredTaps.Tap> taps = new ArrayList<>();
        Map<Integer, byte[]> objects = new HashMap<>();
        // One short of full, each on the horse (already in front): none changes a place to take back.
        for (int id = 1; id < LayeredTaps.MAX_TAPS; id++) {
            taps.add(new LayeredTaps.Tap(id, 0.4f, 0.4f, true));
            objects.put(id, plane(HORSE));
        }
        LayeredTapSession session = new LayeredTapSession(plane(HORSE), W, H, objects,
            new LayeredTapDraft(NONE, taps, LayeredTaps.MAX_TAPS));
        show(session);
        LayeredTapSession.Run last = session.offer(0.5f, 0.1f);
        assertNotNull(last);
        assertNull(session.offer(0.5f, 0.9f));
        LayeredTapDraft.Point waiting = session.finish(last, plane(TREES));
        assertTrue(session.draft().full());
        assertNull("its object would be dropped: the model is not run for it", session.next(waiting));
        assertFalse(session.draft().running());
        assertEquals(LayeredTaps.MAX_TAPS, session.draft().taps().size());
    }
}
