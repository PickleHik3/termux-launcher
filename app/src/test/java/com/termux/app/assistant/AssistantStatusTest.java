package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.DockAssistant;
import com.termux.app.controlbar.DockAssistant.State;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** What the Dock's widget is told the Assistant is doing. */
@RunWith(RobolectricTestRunner.class)
public class AssistantStatusTest {
    private final ConversationFakes.Runner runner = new ConversationFakes.Runner();
    private final AssistantApprovals approvals = new AssistantApprovals();
    private final AssistantStatus status = new AssistantStatus(() -> runner, approvals);
    private final List<DockAssistant> told = new ArrayList<>();
    private final AssistantStatus.Listener listener = told::add;

    @Before
    public void setUp() {
        status.setListener(listener);
    }

    private DockAssistant now() {
        return told.get(told.size() - 1);
    }

    private static AssistantJob job(AssistantJob.State... states) {
        AssistantJob job = AssistantJob.NONE;
        for (AssistantJob.State state : states) job = job.with("ls", state, null, 0, false);
        return job;
    }

    private void asks() {
        runner.answering(3L, 30L);
        runner.job = job(AssistantJob.State.ASKING);
        approvals.open(30L, 1);
        status.onMessageChanged(3L, 30L);
    }

    @Test
    public void itRestsWorksAndIsDoneAndSaysEachOnce() {
        assertEquals(State.REST, now().state);
        runner.answering(3L, 30L);
        status.onChatsChanged();
        status.onMessageChanged(3L, 30L);
        status.onMessageChanged(3L, 30L);
        runner.ends();
        status.onEnded(3L, 30L, AssistantMessage.STATE_COMPLETE);
        status.onChatsChanged();
        assertEquals(3, told.size());
        assertEquals(State.WORKS, told.get(1).state);
        assertEquals(State.DONE, now().state);
        assertEquals(3L, status.chat());
        ShadowLooper.idleMainLooper(60, TimeUnit.SECONDS);
        assertEquals("until it was seen", State.DONE, now().state);
        status.setOnPage(true);
        assertEquals(State.REST, now().state);
    }

    @Test
    public void anEndWatchedOnThePageGoesByItself() {
        status.setOnPage(true);
        runner.answering(3L, 30L);
        status.onChatsChanged();
        runner.ends();
        status.onEnded(3L, 30L, AssistantMessage.STATE_COMPLETE);
        assertEquals(State.DONE, now().state);
        ShadowLooper.idleMainLooper(AssistantStatus.SEEN_MS + 1, TimeUnit.MILLISECONDS);
        assertEquals(State.REST, now().state);
    }

    @Test
    public void oneThatBrokeOffSaysSoAndOneTheUserStoppedDoesNot() {
        runner.answering(3L, 30L);
        status.onChatsChanged();
        runner.ends();
        status.onEnded(3L, 30L, AssistantMessage.STATE_ERROR);
        assertEquals(State.FAILED, now().state);
        runner.answering(3L, 31L);
        status.onChatsChanged();
        assertEquals(State.WORKS, now().state);
        runner.ends();
        status.onEnded(3L, 31L, AssistantMessage.STATE_STOPPED);
        assertEquals(State.REST, now().state);
    }

    @Test
    public void aYesIsCheeredAndTheWorkGoesOn() {
        asks();
        assertEquals(State.ASKS, now().state);
        assertNotNull(status.asked());
        status.setCardOpen(true, false);
        assertTrue(now().looks);
        assertTrue(status.answer(30L, 1, AssistantApprovals.Answer.RUN));
        status.setCardOpen(false, false);
        assertEquals("before the engine says so", State.WORKS, now().state);
        assertEquals(1, now().cheers);
        assertFalse(now().looks);
        assertFalse("answered once", status.answer(30L, 1, AssistantApprovals.Answer.RUN));
        assertEquals(1, now().cheers);
    }

    @Test
    public void aNoRestsForTheRestOfThatAnswerUnlessItDoesMore() {
        asks();
        assertTrue(status.answer(30L, 1, AssistantApprovals.Answer.REFUSE));
        assertEquals(State.REST, now().state);
        assertEquals(0, now().cheers);
        runner.job = job(AssistantJob.State.REFUSED);
        status.onMessageChanged(3L, 30L);
        assertEquals("it only says that it did not", State.REST, now().state);
        runner.job = job(AssistantJob.State.REFUSED, AssistantJob.State.RUNNING);
        status.onMessageChanged(3L, 30L);
        assertEquals(State.WORKS, now().state);
        runner.ends();
        status.onEnded(3L, 30L, AssistantMessage.STATE_COMPLETE);
        assertEquals(State.DONE, now().state);

        runner.answering(3L, 31L);
        runner.job = job(AssistantJob.State.ASKING);
        approvals.open(31L, 1);
        status.onChatsChanged();
        assertTrue(status.answer(31L, 1, AssistantApprovals.Answer.REFUSE));
        runner.ends();
        status.onEnded(3L, 31L, AssistantMessage.STATE_COMPLETE);
        assertEquals("a no is no work done", State.REST, now().state);
    }

    @Test
    public void aQuestionPutOffRestsWithItsMarkAndCanStillBeAnswered() {
        asks();
        status.setCardOpen(true, false);
        status.setCardOpen(false, true);
        assertEquals(State.REST, now().state);
        assertTrue(now().waits);
        assertNotNull(status.asked());
        status.setCardOpen(true, false);
        assertEquals(State.ASKS, now().state);
        assertFalse(now().waits);
        assertTrue(status.answer(30L, 1, AssistantApprovals.Answer.RUN));
        assertEquals(State.WORKS, now().state);
    }

    @Test
    public void aQuestionComesBeforeAnotherChatsWork() {
        asks();
        runner.alsoAnswering(5L, 50L, job(AssistantJob.State.RUNNING));
        status.onChatsChanged();
        assertEquals(State.ASKS, now().state);
        assertEquals(3L, status.chat());
        status.setCardOpen(false, true);
        assertEquals(State.WORKS, now().state);
        assertTrue(now().waits);
    }

    @Test
    public void aListenerThatWentTakesNobodyElsesPlace() {
        AssistantStatus.Listener next = now -> { };
        status.setListener(next);
        status.dropListener(listener);
        int before = told.size();
        asks();
        assertEquals("the first hears no more", before, told.size());
        assertNotNull(status.asked());
        status.dropListener(next);
        assertNull(AssistantEngine.started());
    }
}
