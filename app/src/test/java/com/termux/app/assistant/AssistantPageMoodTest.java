package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.View;
import android.view.ViewGroup;

import com.termux.app.assistant.face.BotDirector;
import com.termux.app.assistant.face.FaceClock;
import com.termux.app.assistant.mood.MoodChemicals;
import com.termux.app.assistant.mood.MoodEngine;
import com.termux.app.assistant.mood.MoodTag;
import com.termux.app.page.PageHost;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.List;

/** The controller feeds the bot: tags and app events become impulses, visible text flaps the mouth. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantPageMoodTest {

    private static final float EPS = 1e-4f;
    private static final long ID = 7L;
    /** The open chat of a page nothing was opened on. */
    private static final long OPEN = -1L;

    private static final class FakeClock implements FaceClock {
        long now = 1000;
        final List<Runnable> frames = new ArrayList<>();
        final List<Runnable> delayed = new ArrayList<>();
        @Override public long nowMs() { return now; }
        @Override public void postFrame(Runnable r) { frames.add(r); }
        @Override public void postDelayed(Runnable r, long delayMs) { delayed.add(r); }
        @Override public void cancel(Runnable r) { frames.remove(r); delayed.remove(r); }
    }

    private final FakeClock clock = new FakeClock();

    private AssistantPageController controller() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        PageHost host = focused -> { };
        AssistantPageView view = new AssistantPageView(activity, host, clock);
        activity.setContentView(view, new ViewGroup.LayoutParams(1080, 1800));
        view.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 1080, 1800);
        return view.controllerForTest();
    }

    private static float rise(MoodEngine e, int chemical) {
        return e.level(chemical) - e.baseline(chemical);
    }

    private static void drain(FakeClock c) {
        for (int i = 0; i < 400 && !c.frames.isEmpty(); i++) {
            c.now += 16;
            c.frames.remove(0).run();
        }
    }

    @Test public void aTagBecomesItsImpulsesAndTheAnswerDoneEventOnceNotTwice() {
        AssistantPageController c = controller();
        MoodEngine e = c.moodEngineForTest();
        c.onMoodTag(OPEN, ID, MoodTag.parse("[[mood: happiness 0.6]]"));
        // Recipe 0.5 * 0.6 plus the Answer done event's 0.08 (dopamine) and 0.12 + 0.05 (endorphins).
        assertEquals(0.30f + 0.08f, rise(e, MoodChemicals.DOPAMINE), EPS);
        assertEquals(0.12f + 0.05f, rise(e, MoodChemicals.ENDORPHINS), EPS);
        assertEquals(-0.18f, rise(e, MoodChemicals.CORTISOL), EPS);
        c.botRequestEnded(ID, AssistantMessage.STATE_COMPLETE, false);
        assertEquals("the end of the request adds no second Answer done", 0.38f,
            rise(e, MoodChemicals.DOPAMINE), EPS);
    }

    @Test public void noTagGivesTheAppEventAlone() {
        AssistantPageController c = controller();
        MoodEngine e = c.moodEngineForTest();
        c.botRequestEnded(ID, AssistantMessage.STATE_COMPLETE, false);
        assertEquals(0.08f, rise(e, MoodChemicals.DOPAMINE), EPS);
        assertEquals(0.05f, rise(e, MoodChemicals.ENDORPHINS), EPS);
        assertEquals(0f, rise(e, MoodChemicals.SEROTONIN), EPS);
    }

    @Test public void anEmptyTagIsNotApplied() {
        AssistantPageController c = controller();
        c.onMoodTag(OPEN, ID, MoodTag.NONE);
        assertEquals(0f, rise(c.moodEngineForTest(), MoodChemicals.DOPAMINE), EPS);
    }

    @Test public void theFaceIsMovedByTheOpenChatOnly() {
        AssistantPageController c = controller();
        c.onMoodTag(4, ID, MoodTag.parse("[[mood: happiness 1]]"));
        assertEquals(0f, rise(c.moodEngineForTest(), MoodChemicals.DOPAMINE), EPS);
    }

    @Test public void aTagAfterAnErrorNeverApplies() {
        AssistantPageController c = controller();
        MoodEngine e = c.moodEngineForTest();
        c.botRequestEnded(ID, AssistantMessage.STATE_ERROR, false);
        assertEquals("Error: cortisol +0.30, dopamine -0.15", 0.30f, rise(e, MoodChemicals.CORTISOL), EPS);
        assertEquals(-0.15f, rise(e, MoodChemicals.DOPAMINE), EPS);
        c.onMoodTag(OPEN, ID, MoodTag.parse("[[mood: happiness 1]]"));
        assertEquals(0.30f, rise(e, MoodChemicals.CORTISOL), EPS);
        assertEquals(-0.15f, rise(e, MoodChemicals.DOPAMINE), EPS);
    }

    @Test public void aTagAfterStopNeverAppliesAndStopGivesNoImpulse() {
        AssistantPageController c = controller();
        MoodEngine e = c.moodEngineForTest();
        c.noteStopped(ID);
        c.botRequestEnded(ID, AssistantMessage.STATE_STOPPED, false);
        c.onMoodTag(OPEN, ID, MoodTag.parse("[[mood: happiness 1]]"));
        assertEquals(0f, rise(e, MoodChemicals.DOPAMINE), EPS);
        assertEquals(0f, rise(e, MoodChemicals.CORTISOL), EPS);
        // A stop read from the store (stopped elsewhere) is the same.
        c.botRequestEnded(ID + 1, AssistantMessage.STATE_STOPPED, false);
        c.onMoodTag(OPEN, ID + 1, MoodTag.parse("[[mood: happiness 1]]"));
        assertEquals(0f, rise(e, MoodChemicals.DOPAMINE), EPS);
    }

    @Test public void aSettingThatIsNotThereIsMetWithConcernForAMoment() {
        AssistantPageController c = controller();
        c.botForTest().setActive(true);
        c.botRequestEnded(ID, AssistantMessage.STATE_COMPLETE, true);
        assertEquals(BotDirector.Bearing.CONCERN, c.botForTest().look());
    }

    /** Seen on the emulator: after one failed answer the face looked worried for minutes, through good answers too. */
    @Test public void howAnAnswerWithNoMoodOfItsOwnWentLeavesNoTraceInTheMood() {
        AssistantPageController c = controller();
        c.botForTest().setActive(true);
        MoodEngine e = c.moodEngineForTest();
        for (String state : new String[] {AssistantMessage.STATE_ERROR, AssistantMessage.STATE_COMPLETE}) {
            during(c, true, null, "Ye");
            ends(c, state);
            assertEquals(state, 0f, rise(e, MoodChemicals.CORTISOL), EPS);
            assertEquals(state, 0f, rise(e, MoodChemicals.DOPAMINE), EPS);
        }
    }

    @Test public void theEngineIsAdvancedByTheElapsedTimeBeforeImpulses() {
        AssistantPageController c = controller();
        MoodEngine e = c.moodEngineForTest();
        clock.now += 60_000;
        c.onMoodTag(OPEN, ID, MoodTag.parse("[[mood: calm 0.5]]"));
        assertEquals("the minute passed is in the engine", 60.0, e.timeSeconds(), 0.01);
    }

    /** What the face is given for an answer that is being written, its model asked for no mood ({@code moodless}). */
    private static BotDirector.Bearing during(AssistantPageController c, boolean moodless, AssistantJob job, String text) {
        AssistantMessage answer = new AssistantMessage(ID, OPEN, AssistantMessage.ROLE_ASSISTANT, "",
            AssistantMessage.STATE_STREAMING, null, 1);
        Conversation.Snapshot snap = new Conversation.Snapshot(OPEN, "", java.util.Collections.singletonList(answer), -1,
            java.util.Collections.emptyList(), ID, true, text, AssistantEngine.AnswerPhase.STARTED);
        snap.job = job;
        snap.moodless = moodless;
        c.trackBot(AssistantModelStatus.Kind.READY, snap);
        return c.botForTest().look();
    }

    private static AssistantJob ran(AssistantJob.State state, Integer exit) {
        return AssistantJob.NONE.with("ls", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.PROGRAM, 5, false)
            .lastBecame(state, exit, "");
    }

    private static void ends(AssistantPageController c, String state) {
        c.trackBot(AssistantModelStatus.Kind.READY, new Conversation.Snapshot(OPEN, "", java.util.Collections.emptyList(), -1,
            java.util.Collections.emptyList(), 0L, false, null, AssistantEngine.AnswerPhase.NONE));
        c.botRequestEnded(ID, state, false);
    }

    @Test public void anAnswerWithNoMoodOfItsOwnShowsWhatItIsDoingAndThenHowItWent() {
        AssistantPageController c = controller();
        c.botForTest().setActive(true);
        assertEquals(BotDirector.Bearing.PONDER, during(c, true, null, ""));
        assertEquals(BotDirector.Bearing.ANSWER, during(c, true, null, "Look:"));
        assertEquals(BotDirector.Bearing.ASK, during(c, true, ran(AssistantJob.State.ASKING, null), "Look:"));
        assertEquals(BotDirector.Bearing.WORK, during(c, true, ran(AssistantJob.State.RUNNING, null), "Look:"));
        assertEquals("what it said before the command is no answer to it", BotDirector.Bearing.PONDER,
            during(c, true, ran(AssistantJob.State.DONE, 0), "Look:"));
        assertEquals(BotDirector.Bearing.CONCERN, during(c, true, ran(AssistantJob.State.DONE, 2), "Look:"));
        assertEquals(BotDirector.Bearing.ANSWER, during(c, true, ran(AssistantJob.State.DONE, 0), "Look: two files"));
        ends(c, AssistantMessage.STATE_COMPLETE);
        assertEquals("work that went well", BotDirector.Bearing.GLAD, c.botForTest().look());

        during(c, true, null, "Yes.");
        ends(c, AssistantMessage.STATE_COMPLETE);
        assertEquals("only words", BotDirector.Bearing.CONTENT, c.botForTest().look());
        during(c, true, ran(AssistantJob.State.DONE, 2), "Look: it failed");
        ends(c, AssistantMessage.STATE_COMPLETE);
        assertEquals("work that did not", BotDirector.Bearing.CONTENT, c.botForTest().look());
        during(c, true, null, "Ye");
        ends(c, AssistantMessage.STATE_ERROR);
        assertEquals(BotDirector.Bearing.CONCERN, c.botForTest().look());
        during(c, true, null, "Ye");
        ends(c, AssistantMessage.STATE_STOPPED);
        assertEquals("stopped: itself again", null, c.botForTest().look());
    }

    @Test public void anAnswerWithAMoodOfItsOwnShowsWhatItIsDoingAndLeavesHowItWentToTheMood() {
        AssistantPageController c = controller();
        c.botForTest().setActive(true);
        assertEquals(BotDirector.Bearing.WORK, during(c, false, ran(AssistantJob.State.RUNNING, null), "Look:"));
        for (String state : new String[] {AssistantMessage.STATE_COMPLETE, AssistantMessage.STATE_ERROR}) {
            during(c, false, null, "Yes.");
            ends(c, state);
            assertEquals(state, null, c.botForTest().look());
        }
    }

    @Test public void howItWentStaysWithItsChat() {
        AssistantPageController c = controller();
        c.botForTest().setActive(true);
        during(c, true, null, "Ye");
        ends(c, AssistantMessage.STATE_ERROR);
        assertEquals(BotDirector.Bearing.CONCERN, c.botForTest().look());
        c.onNewChat();
        assertEquals(null, c.botForTest().look());
    }

    @Test public void anEndReadLateLeavesTheFaceWithTheNextAnswer() {
        AssistantPageController c = controller();
        c.botForTest().setActive(true);
        during(c, true, null, "Yes.");
        c.botRequestEnded(ID - 1, AssistantMessage.STATE_COMPLETE, false);
        assertEquals(BotDirector.Bearing.ANSWER, c.botForTest().look());
    }

    @Test public void theMouthFlapsFromTheFirstVisibleTextAndEndsWithTheRequest() {
        AssistantPageController c = controller();
        BotDirector bot = c.botForTest();
        bot.setActive(true);
        drain(clock);
        assertTrue("at rest nothing is pending", clock.frames.isEmpty());
        c.botText(0);
        drain(clock);
        assertTrue("waiting for the first word draws no frames of its own", clock.frames.isEmpty());
        c.botText(12);
        assertTrue("the first visible text starts the flap", !clock.frames.isEmpty());
        clock.now += 400;
        c.botText(30);
        assertTrue("growing text keeps it going", !clock.frames.isEmpty());
        c.botRequestEnded(ID, AssistantMessage.STATE_COMPLETE, false);
        drain(clock);
        assertTrue("the jaw eased shut and nothing is pending", clock.frames.isEmpty());
    }

    @Test public void textThatDoesNotGrowDoesNotKeepTheFlapAlive() {
        AssistantPageController c = controller();
        BotDirector bot = c.botForTest();
        bot.setActive(true);
        drain(clock);
        c.botText(12);
        clock.now += 2_000;
        drain(clock);
        c.botText(12);
        drain(clock);
        assertTrue("a stall ends the flap on its own", clock.frames.isEmpty());
    }
}
