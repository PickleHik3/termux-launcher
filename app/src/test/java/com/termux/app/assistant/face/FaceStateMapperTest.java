package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.termux.app.assistant.AssistantModelStatus.Kind;
import com.termux.app.assistant.face.FaceStateMapper.CardResult;
import com.termux.app.assistant.face.FaceStateMapper.Reaction;
import com.termux.app.assistant.face.FaceStateMapper.RequestPhase;

import org.junit.Test;

public class FaceStateMapperTest {
    @Test
    public void modelSleepsUnlessLoadingOrReady() {
        assertEquals(FaceState.ASLEEP, FaceStateMapper.forModel(Kind.NONE));
        assertEquals(FaceState.ASLEEP, FaceStateMapper.forModel(Kind.NOT_DOWNLOADED));
        assertEquals(FaceState.ASLEEP, FaceStateMapper.forModel(Kind.DOWNLOADING));
        assertEquals(FaceState.ASLEEP, FaceStateMapper.forModel(Kind.DOWNLOADED));
        assertEquals(FaceState.ASLEEP, FaceStateMapper.forModel(null));
        assertEquals(FaceState.READY, FaceStateMapper.forModel(Kind.LOADING));
        assertEquals(FaceState.READY, FaceStateMapper.forModel(Kind.READY));
    }

    @Test
    public void pageFaceOrder() {
        assertEquals(FaceState.READY, FaceStateMapper.forPage(Kind.READY, false, RequestPhase.NONE));
        assertEquals(FaceState.LISTENING, FaceStateMapper.forPage(Kind.READY, true, RequestPhase.NONE));
        assertEquals(FaceState.READY, FaceStateMapper.forPage(Kind.READY, false, RequestPhase.FINISHED));
        assertEquals(FaceState.THINKING, FaceStateMapper.forPage(Kind.READY, true, RequestPhase.WAITING));
        assertEquals(FaceState.ASLEEP, FaceStateMapper.forPage(Kind.NONE, false, RequestPhase.NONE));
    }

    @Test
    public void statusRowFaceByPhase() {
        assertEquals(FaceState.THINKING, FaceStateMapper.forStatusRow(RequestPhase.WAITING));
        assertEquals(FaceState.UNSURE, FaceStateMapper.forStatusRow(RequestPhase.ERROR));
        assertNull(FaceStateMapper.forStatusRow(RequestPhase.STREAMING));
        assertNull(FaceStateMapper.forStatusRow(RequestPhase.FINISHED));
        assertNull(FaceStateMapper.forStatusRow(RequestPhase.STOPPED));
        assertNull(FaceStateMapper.forStatusRow(RequestPhase.NONE));
    }

    @Test
    public void cardResultsToReactions() {
        assertEquals(Reaction.PLEASED, FaceStateMapper.forCard(CardResult.APPLIED));
        assertEquals(Reaction.UNSURE, FaceStateMapper.forCard(CardResult.APPLY_FAILED));
        assertEquals(Reaction.UNSURE, FaceStateMapper.forCard(CardResult.CHANGED_SINCE));
        assertEquals(Reaction.UNSURE, FaceStateMapper.forCard(CardResult.NO_MATCH));
        assertEquals(Reaction.NONE, FaceStateMapper.forCard(CardResult.UNDONE));
        assertEquals(Reaction.NONE, FaceStateMapper.forCard(CardResult.NOT_NOW));
    }

    @Test
    public void reactionDurationsMatchSpec() {
        assertEquals(1670L, Reaction.PLEASED.durationMs);
        assertEquals(1850L, Reaction.UNSURE.durationMs);
        assertEquals(FaceState.PLEASED, Reaction.PLEASED.state);
        assertNull(Reaction.NONE.state);
    }

    @Test
    public void twoQuickEventsLeaveOneReaction() {
        FaceStateMapper.Reactions r = new FaceStateMapper.Reactions();
        r.startForCard(CardResult.APPLIED, 0L);
        r.startForCard(CardResult.NO_MATCH, 100L);
        assertEquals(Reaction.UNSURE, r.current(200L));
        // The replacement runs its own full length from its own start.
        assertEquals(Reaction.UNSURE, r.current(100L + 1849L));
        assertEquals(Reaction.NONE, r.current(100L + 1850L));
    }

    @Test
    public void noReactionDoesNotCutOneInProgress() {
        FaceStateMapper.Reactions r = new FaceStateMapper.Reactions();
        r.startForCard(CardResult.APPLIED, 0L);
        r.startForCard(CardResult.UNDONE, 50L);
        assertEquals(Reaction.PLEASED, r.current(60L));
        assertEquals(Reaction.NONE, r.current(1670L));
        r.start(Reaction.UNSURE, 2000L);
        r.clear();
        assertEquals(Reaction.NONE, r.current(2001L));
    }

    @Test
    public void fieldAttentionIsOneDotDown() {
        assertEquals(0, FaceStateMapper.FIELD_ATTENTION_X);
        assertEquals(1, FaceStateMapper.FIELD_ATTENTION_Y);
    }
}
