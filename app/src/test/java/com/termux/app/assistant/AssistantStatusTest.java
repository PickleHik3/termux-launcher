package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.DockAssistant;
import com.termux.app.controlbar.DockAssistant.State;

import androidx.annotation.NonNull;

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
    private final AssistantAnswers answers = new AssistantAnswers(() -> runner, approvals, System::currentTimeMillis);
    private final AssistantStatus status = new AssistantStatus(answers);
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
        answers.onMessageChanged(3L, 30L);
    }

    @Test
    public void itRestsWorksAndIsDoneAndSaysEachOnce() {
        assertEquals(State.REST, now().state);
        runner.answering(3L, 30L);
        answers.onChatsChanged();
        answers.onMessageChanged(3L, 30L);
        answers.onMessageChanged(3L, 30L);
        runner.ends();
        answers.onEnded(3L, 30L, AssistantMessage.STATE_COMPLETE, "");
        answers.onChatsChanged();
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
    public void itSaysTheStepItIsAtAndHowItEnded() {
        List<String> steps = new ArrayList<>();
        status.setListener(new AssistantStatus.Listener() {
            @Override public void onStatus(@NonNull DockAssistant now) { }

            @Override public void onDoing() {
                AssistantStatus.Doing doing = status.doing();
                steps.add(doing.begins ? "begins" : doing.step != null ? doing.step.command : doing.ended);
            }
        });
        runner.answering(3L, 30L);
        answers.onChatsChanged();
        runner.job = job(AssistantJob.State.RUNNING);
        answers.onMessageChanged(3L, 30L);
        answers.onMessageChanged(3L, 30L);
        runner.ends();
        answers.onEnded(3L, 30L, AssistantMessage.STATE_COMPLETE, "**Two files**, both yours.\n\nMore of it.");
        assertEquals("each once", java.util.Arrays.asList("begins", "ls", "Two files, both yours."), steps);
        assertEquals(3L, status.doing().chatId);
        status.forgetEnd();
        assertEquals("looked at, it says nothing", 0L, status.doing().chatId);
    }

    @Test
    public void anEndWatchedOnThePageGoesByItself() {
        status.setOnPage(true);
        runner.answering(3L, 30L);
        answers.onChatsChanged();
        runner.ends();
        answers.onEnded(3L, 30L, AssistantMessage.STATE_COMPLETE, "");
        assertEquals(State.DONE, now().state);
        ShadowLooper.idleMainLooper(AssistantStatus.SEEN_MS + 1, TimeUnit.MILLISECONDS);
        assertEquals(State.REST, now().state);
    }

    @Test
    public void oneThatBrokeOffSaysSoAndOneTheUserStoppedDoesNot() {
        runner.answering(3L, 30L);
        answers.onChatsChanged();
        runner.ends();
        answers.onEnded(3L, 30L, AssistantMessage.STATE_ERROR, "");
        assertEquals(State.FAILED, now().state);
        runner.answering(3L, 31L);
        answers.onChatsChanged();
        assertEquals(State.WORKS, now().state);
        runner.ends();
        answers.onEnded(3L, 31L, AssistantMessage.STATE_STOPPED, "");
        assertEquals(State.REST, now().state);
    }

    @Test
    public void aYesIsTakenOnceAndTheWorkGoesOn() {
        asks();
        assertEquals(State.ASKS, now().state);
        assertNotNull(status.asked());
        status.setCardOpen(true, false);
        assertTrue(status.isCardOpen());
        assertTrue(answers.answer(30L, 1, AssistantApprovals.Answer.RUN));
        status.setCardOpen(false, false);
        assertEquals("before the engine says so", State.WORKS, now().state);
        assertFalse(status.isCardOpen());
        assertFalse("answered once", answers.answer(30L, 1, AssistantApprovals.Answer.RUN));
    }

    @Test
    public void afterANoItWorksOnAndNamesNotWhatWasRefused() {
        asks();
        assertTrue(answers.answer(30L, 1, AssistantApprovals.Answer.REFUSE));
        assertEquals("before the engine says so", State.WORKS, now().state);
        assertNull(status.doing().step);
        runner.job = job(AssistantJob.State.REFUSED);
        answers.onMessageChanged(3L, 30L);
        assertEquals(State.WORKS, now().state);
        assertNull(status.doing().step);
        runner.job = job(AssistantJob.State.REFUSED, AssistantJob.State.RUNNING);
        answers.onMessageChanged(3L, 30L);
        assertEquals(State.WORKS, now().state);
        assertNotNull(status.doing().step);
        runner.ends();
        answers.onEnded(3L, 30L, AssistantMessage.STATE_COMPLETE, "");
        assertEquals(State.DONE, now().state);

        runner.answering(3L, 31L);
        runner.job = job(AssistantJob.State.ASKING);
        approvals.open(31L, 1);
        answers.onChatsChanged();
        assertTrue(answers.answer(31L, 1, AssistantApprovals.Answer.REFUSE));
        runner.ends();
        answers.onEnded(3L, 31L, AssistantMessage.STATE_COMPLETE, "I left it.");
        assertEquals("what it says to the no", State.DONE, now().state);
        assertEquals("I left it.", status.doing().ended);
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
        assertTrue(answers.answer(30L, 1, AssistantApprovals.Answer.RUN));
        assertEquals(State.WORKS, now().state);
    }

    @Test
    public void aQuestionComesBeforeAnotherChatsWork() {
        asks();
        runner.alsoAnswering(5L, 50L, job(AssistantJob.State.RUNNING));
        answers.onChatsChanged();
        assertEquals(State.ASKS, now().state);
        assertEquals(3L, status.chat());
        status.setCardOpen(false, true);
        assertEquals(State.WORKS, now().state);
        assertTrue(now().waits);
    }

    @Test
    public void oneQuestionPutOffStaysSoWhenAnotherIsAnswered() {
        asks();
        status.setCardOpen(true, false);
        status.setCardOpen(false, true);
        runner.alsoAnswering(5L, 50L, job(AssistantJob.State.ASKING));
        approvals.open(50L, 1);
        answers.onChatsChanged();
        assertEquals("the new one goes first", State.ASKS, now().state);
        assertEquals(5L, status.chat());
        status.setCardOpen(true, false);
        assertTrue(answers.answer(50L, 1, AssistantApprovals.Answer.REFUSE));
        status.setCardOpen(false, false);
        assertEquals(State.WORKS, now().state);
        assertTrue(now().waits);
    }

    @Test
    public void aRetriedAnswerAsksAgain() {
        asks();
        assertTrue(answers.answer(30L, 1, AssistantApprovals.Answer.RUN));
        runner.ends();
        answers.onEnded(3L, 30L, AssistantMessage.STATE_ERROR, "");
        assertEquals(State.FAILED, now().state);
        asks();
        assertEquals("the same message, from its first step", State.ASKS, now().state);
        assertNotNull(status.asked());
    }

    @Test
    public void theQuestionOnTheOpenCardStaysWhenAnEarlierChatAsksToo() {
        runner.answering(3L, 30L);
        runner.job = job(AssistantJob.State.RUNNING);
        runner.alsoAnswering(5L, 50L, job(AssistantJob.State.ASKING));
        approvals.open(50L, 1);
        answers.onChatsChanged();
        status.setCardOpen(true, false);
        runner.job = job(AssistantJob.State.ASKING);
        approvals.open(30L, 1);
        answers.onChatsChanged();
        assertEquals(5L, status.chat());
        assertTrue(status.isCardOpen());
        assertTrue(answers.answer(50L, 1, AssistantApprovals.Answer.RUN));
        status.setCardOpen(false, false);
        assertEquals("then the other", 3L, status.chat());
        assertEquals(State.ASKS, now().state);
    }

    @Test
    public void aCardWhoseQuestionIsGoneIsToldSoWhileAnotherChatAsks() {
        asks();
        runner.alsoAnswering(5L, 50L, job(AssistantJob.State.ASKING));
        approvals.open(50L, 1);
        answers.onChatsChanged();
        status.setCardOpen(true, false);
        assertTrue(status.isCardOpen());
        runner.ends();
        answers.onEnded(3L, 30L, AssistantMessage.STATE_STOPPED, "");
        assertFalse("its card is gone", status.isCardOpen());
        assertEquals("the other one asks", State.ASKS, now().state);
        assertEquals(5L, status.chat());
    }

    @Test
    public void anEndIsToldOnceTheOtherChatsAreDone() {
        runner.answering(3L, 30L);
        runner.alsoAnswering(5L, 50L, job(AssistantJob.State.RUNNING));
        answers.onChatsChanged();
        runner.ends();
        answers.onEnded(3L, 30L, AssistantMessage.STATE_ERROR, "");
        assertEquals("work goes first", State.WORKS, now().state);
        runner.alsoAnswering(-1L, 0L, null);
        answers.onEnded(5L, 50L, AssistantMessage.STATE_STOPPED, "");
        assertEquals(State.FAILED, now().state);
        assertEquals(3L, status.chat());
        status.setOnPage(true);
        assertEquals(State.REST, now().state);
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
