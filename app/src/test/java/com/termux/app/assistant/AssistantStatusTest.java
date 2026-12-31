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
import java.util.Random;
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
        status.onEnded(3L, 30L, AssistantMessage.STATE_COMPLETE, "");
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
        status.onChatsChanged();
        runner.job = job(AssistantJob.State.RUNNING);
        status.onMessageChanged(3L, 30L);
        status.onMessageChanged(3L, 30L);
        runner.ends();
        status.onEnded(3L, 30L, AssistantMessage.STATE_COMPLETE, "**Two files**, both yours.\n\nMore of it.");
        assertEquals("each once", java.util.Arrays.asList("begins", "ls", "Two files, both yours."), steps);
        assertEquals(3L, status.doing().chatId);
        status.forgetEnd();
        assertEquals("looked at, it says nothing", 0L, status.doing().chatId);
    }

    @Test
    public void anEndWatchedOnThePageGoesByItself() {
        status.setOnPage(true);
        runner.answering(3L, 30L);
        status.onChatsChanged();
        runner.ends();
        status.onEnded(3L, 30L, AssistantMessage.STATE_COMPLETE, "");
        assertEquals(State.DONE, now().state);
        ShadowLooper.idleMainLooper(AssistantStatus.SEEN_MS + 1, TimeUnit.MILLISECONDS);
        assertEquals(State.REST, now().state);
    }

    @Test
    public void oneThatBrokeOffSaysSoAndOneTheUserStoppedDoesNot() {
        runner.answering(3L, 30L);
        status.onChatsChanged();
        runner.ends();
        status.onEnded(3L, 30L, AssistantMessage.STATE_ERROR, "");
        assertEquals(State.FAILED, now().state);
        runner.answering(3L, 31L);
        status.onChatsChanged();
        assertEquals(State.WORKS, now().state);
        runner.ends();
        status.onEnded(3L, 31L, AssistantMessage.STATE_STOPPED, "");
        assertEquals(State.REST, now().state);
    }

    @Test
    public void aYesIsTakenOnceAndTheWorkGoesOn() {
        asks();
        assertEquals(State.ASKS, now().state);
        assertNotNull(status.asked());
        status.setCardOpen(true, false);
        assertTrue(status.isCardOpen());
        assertTrue(status.answer(30L, 1, AssistantApprovals.Answer.RUN));
        status.setCardOpen(false, false);
        assertEquals("before the engine says so", State.WORKS, now().state);
        assertFalse(status.isCardOpen());
        assertFalse("answered once", status.answer(30L, 1, AssistantApprovals.Answer.RUN));
    }

    @Test
    public void aNoRestsForTheRestOfThatAnswerUnlessItDoesMore() {
        asks();
        assertTrue(status.answer(30L, 1, AssistantApprovals.Answer.REFUSE));
        assertEquals(State.REST, now().state);
        runner.job = job(AssistantJob.State.REFUSED);
        status.onMessageChanged(3L, 30L);
        assertEquals("it only says that it did not", State.REST, now().state);
        runner.job = job(AssistantJob.State.REFUSED, AssistantJob.State.RUNNING);
        status.onMessageChanged(3L, 30L);
        assertEquals(State.WORKS, now().state);
        runner.ends();
        status.onEnded(3L, 30L, AssistantMessage.STATE_COMPLETE, "");
        assertEquals(State.DONE, now().state);

        runner.answering(3L, 31L);
        runner.job = job(AssistantJob.State.ASKING);
        approvals.open(31L, 1);
        status.onChatsChanged();
        assertTrue(status.answer(31L, 1, AssistantApprovals.Answer.REFUSE));
        runner.ends();
        status.onEnded(3L, 31L, AssistantMessage.STATE_COMPLETE, "");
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
    public void oneQuestionPutOffStaysSoWhenAnotherIsAnswered() {
        asks();
        status.setCardOpen(true, false);
        status.setCardOpen(false, true);
        runner.alsoAnswering(5L, 50L, job(AssistantJob.State.ASKING));
        approvals.open(50L, 1);
        status.onChatsChanged();
        assertEquals("the new one goes first", State.ASKS, now().state);
        assertEquals(5L, status.chat());
        status.setCardOpen(true, false);
        assertTrue(status.answer(50L, 1, AssistantApprovals.Answer.REFUSE));
        status.setCardOpen(false, false);
        assertEquals(State.REST, now().state);
        assertTrue(now().waits);
    }

    @Test
    public void aRetriedAnswerAsksAgain() {
        asks();
        assertTrue(status.answer(30L, 1, AssistantApprovals.Answer.RUN));
        runner.ends();
        status.onEnded(3L, 30L, AssistantMessage.STATE_ERROR, "");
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
        status.onChatsChanged();
        status.setCardOpen(true, false);
        runner.job = job(AssistantJob.State.ASKING);
        approvals.open(30L, 1);
        status.onChatsChanged();
        assertEquals(5L, status.chat());
        assertTrue(status.isCardOpen());
        assertTrue(status.answer(50L, 1, AssistantApprovals.Answer.RUN));
        status.setCardOpen(false, false);
        assertEquals("then the other", 3L, status.chat());
        assertEquals(State.ASKS, now().state);
    }

    @Test
    public void aCardWhoseQuestionIsGoneIsToldSoWhileAnotherChatAsks() {
        asks();
        runner.alsoAnswering(5L, 50L, job(AssistantJob.State.ASKING));
        approvals.open(50L, 1);
        status.onChatsChanged();
        status.setCardOpen(true, false);
        assertTrue(status.isCardOpen());
        runner.ends();
        status.onEnded(3L, 30L, AssistantMessage.STATE_STOPPED, "");
        assertFalse("its card is gone", status.isCardOpen());
        assertEquals("the other one asks", State.ASKS, now().state);
        assertEquals(5L, status.chat());
    }

    @Test
    public void anEndIsToldOnceTheOtherChatsAreDone() {
        runner.answering(3L, 30L);
        runner.alsoAnswering(5L, 50L, job(AssistantJob.State.RUNNING));
        status.onChatsChanged();
        runner.ends();
        status.onEnded(3L, 30L, AssistantMessage.STATE_ERROR, "");
        assertEquals("work goes first", State.WORKS, now().state);
        runner.alsoAnswering(-1L, 0L, null);
        status.onEnded(5L, 50L, AssistantMessage.STATE_STOPPED, "");
        assertEquals(State.FAILED, now().state);
        assertEquals(3L, status.chat());
        status.setOnPage(true);
        assertEquals(State.REST, now().state);
    }

    /** One chat of {@link #anyOrderOfStepsLeavesItTrue}, as the user would tell it. */
    private static final class Told {
        final long chat, message;
        boolean runs, asks, later, rests;
        int steps;

        Told(long chat, long message) {
            this.chat = chat;
            this.message = message;
        }
    }

    @Test
    public void anyOrderOfStepsLeavesItTrue() {
        for (int seed = 0; seed < 300; seed++) {
            ConversationFakes.Runner engine = new ConversationFakes.Runner();
            AssistantApprovals word = new AssistantApprovals();
            AssistantStatus told = new AssistantStatus(() -> engine, word);
            List<DockAssistant> heard = new ArrayList<>();
            told.setListener(heard::add);
            Random random = new Random(seed);
            long next = 100L;
            Told one = new Told(3L, 0L), two = new Told(5L, 0L);
            // The chats whose answer broke off, the latest last.
            List<Long> broke = new ArrayList<>();
            StringBuilder how = new StringBuilder("seed " + seed + ":");
            for (int i = 0; i < 40; i++) {
                boolean first = random.nextBoolean();
                Told it = first ? one : two;
                boolean ran = it.runs, fails = false;
                switch (random.nextInt(6)) {
                    case 0:
                        if (it.runs) break;
                        it = new Told(it.chat, next++);
                        it.runs = true;
                        broke.remove(it.chat);
                        how.append(" start ").append(it.chat);
                        break;
                    case 1:
                        if (!it.runs || it.asks) break;
                        it.steps++;
                        it.asks = random.nextBoolean();
                        it.rests = it.later = false;
                        if (it.asks) word.open(it.message, it.steps);
                        how.append(it.asks ? " asks " : " works ").append(it.chat);
                        break;
                    case 2:
                    case 3:
                        AssistantStatus.Asked open = told.asked();
                        if (open == null) break;
                        Told of = open.chatId == 3L ? one : two;
                        boolean run = random.nextBoolean();
                        told.setCardOpen(true, false);
                        assertTrue(how.toString(), told.answer(open.messageId, open.step,
                            run ? AssistantApprovals.Answer.RUN : AssistantApprovals.Answer.REFUSE));
                        told.setCardOpen(false, false);
                        of.asks = of.later = false;
                        of.rests = !run;
                        how.append(run ? " yes " : " no ").append(of.chat);
                        break;
                    case 4:
                        open = told.asked();
                        if (open == null) break;
                        told.setCardOpen(true, false);
                        told.setCardOpen(false, true);
                        (open.chatId == 3L ? one : two).later = true;
                        how.append(" later ").append(open.chatId);
                        break;
                    default:
                        if (!it.runs || it.asks) break;
                        it.runs = false;
                        fails = random.nextBoolean();
                        if (fails) broke.add(it.chat);
                        how.append(fails ? " breaks " : " stops ").append(it.chat);
                        break;
                }
                if (first) one = it;
                else two = it;
                if (one.runs) engine.answering(one.chat, one.message);
                else engine.ends();
                engine.job = jobOf(one);
                engine.alsoAnswering(two.runs ? two.chat : -1L, two.message, jobOf(two));
                if (ran && !it.runs) told.onEnded(it.chat, it.message, fails ? AssistantMessage.STATE_ERROR : AssistantMessage.STATE_STOPPED, "");
                told.onChatsChanged();

                DockAssistant now = heard.get(heard.size() - 1);
                boolean asked = one.asks && !one.later || two.asks && !two.later;
                boolean works = one.runs && !one.asks && !one.rests || two.runs && !two.asks && !two.rests;
                assertEquals(how.toString(), asked ? State.ASKS : works ? State.WORKS
                    : broke.isEmpty() ? State.REST : State.FAILED, now.state);
                if (!asked && !works && !now.waits && !broke.isEmpty()) {
                    assertEquals(how.toString(), (long) broke.get(broke.size() - 1), told.chat());
                }
                assertEquals(how.toString(), !asked && (one.asks || two.asks), now.waits);
                assertEquals(how.toString(), one.asks || two.asks, told.asked() != null);
            }
            for (int i = 1; i < heard.size(); i++) assertFalse("said twice", heard.get(i).equals(heard.get(i - 1)));
            told.dropListener(heard::add);
        }
    }

    private static AssistantJob jobOf(Told it) {
        AssistantJob job = AssistantJob.NONE;
        for (int i = 1; i <= it.steps; i++) {
            job = job.with("ls", i < it.steps || !it.asks ? AssistantJob.State.RUNNING : AssistantJob.State.ASKING, null, 0, false);
        }
        return job;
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
