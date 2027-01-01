package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.Risk;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** What waits for the user, from the engine and the panes to the rows of the list. */
@RunWith(RobolectricTestRunner.class)
public class AssistantInboxTest {
    private final ConversationFakes.Runner runner = new ConversationFakes.Runner();
    private long now = 1_000L;
    private final AssistantApprovals approvals = new AssistantApprovals();
    private final AssistantAnswers answers = new AssistantAnswers(() -> runner, approvals, () -> now);
    private final AssistantInbox inbox = new AssistantInbox(answers, () -> now);
    private final List<AssistantChatStore.End> ends = new ArrayList<>();
    private final List<AssistantInbox.Pane> waiting = new ArrayList<>();
    private int panesRead, told;
    private final AssistantInbox.Panes panes = new AssistantInbox.Panes() {
        @NonNull @Override public List<AssistantInbox.Pane> waiting() {
            panesRead++;
            return new ArrayList<>(waiting);
        }

        @Override public boolean goTo(int id) {
            for (AssistantInbox.Pane pane : waiting) if (pane.id == id) return true;
            return false;
        }
    };

    @Before
    public void setUp() {
        inbox.setEnds(new AssistantInbox.Ends() {
            @Override public void add(@NonNull AssistantChatStore.End end, @NonNull Runnable written) {
                ends.removeIf(each -> each.chatId == end.chatId);
                ends.add(end);
                written.run();
            }

            @Override public void restore(@NonNull AssistantChatStore.End end, @NonNull Runnable written) {
                if (ends.stream().noneMatch(each -> each.chatId == end.chatId)) ends.add(end);
                written.run();
            }

            @Override public void remove(long chatId, @NonNull Runnable written) {
                ends.removeIf(each -> each.chatId == chatId);
                written.run();
            }
        });
        inbox.setPanes(panes);
        inbox.setInFront(true);
        inbox.addListener(() -> told++);
    }

    /** The engine tells of it, whose question is open then. */
    private void says(long chat, long message) {
        if (runner.job != null && runner.job.asks()) approvals.open(message, runner.job.steps.size());
        answers.onMessageChanged(chat, message);
    }

    private static AssistantJob asks(String command) {
        return AssistantJob.NONE.with(command, AssistantJob.State.ASKING, null, 0, false);
    }

    private void asks(long chat, long message, String command) {
        runner.answering(chat, message);
        runner.job = asks(command);
        says(chat, message);
    }

    private void ends(long chat, String state) {
        runner.ends();
        runner.job = null;
        answers.onEnded(chat, chat * 10, state, "");
    }

    private String rows() {
        StringBuilder out = new StringBuilder();
        for (AssistantInbox.Row row : inbox.rows(ends)) out.append(row.needs ? "! " : "").append(row.key()).append(", ");
        return out.toString();
    }

    private static AssistantInbox.Pane pane(int id, boolean asks) {
        return new AssistantInbox.Pane(id, "claude", "fix the tests", 1, null, asks);
    }

    @Test
    public void whatNeedsTheUserStandsOverWhatIsDoneAndTheNewestFirst() {
        ends(5, AssistantMessage.STATE_COMPLETE);
        now = 2_000L;
        waiting.add(pane(41, false));
        inbox.panesChanged();
        now = 3_000L;
        asks(6, 60, "rm -r build");
        now = 4_000L;
        waiting.add(pane(42, true));
        inbox.panesChanged();
        assertEquals("! pane 42, ! chat 6, pane 41, chat 5, ", rows());
        assertEquals(2, inbox.needs());
    }

    @Test
    public void theChatTheUserLooksAtDoesNotWait() {
        inbox.setOnPage(5);
        asks(5, 50, "make");
        assertEquals(0, inbox.needs());
        ends(5, AssistantMessage.STATE_COMPLETE);
        assertEquals("", rows());
        // With another app in front they do not look at it.
        inbox.setInFront(false);
        asks(5, 51, "make");
        assertEquals(1, inbox.needs());
        ends(5, AssistantMessage.STATE_ERROR);
        assertEquals("chat 5, ", rows());
        inbox.setInFront(true);
        assertEquals("seen on the way back", "", rows());
    }

    @Test
    public void whatTheUserStoppedIsNoNews() {
        ends(5, AssistantMessage.STATE_STOPPED);
        assertEquals("", rows());
    }

    @Test
    public void aRowTakenOffStaysOffUntilThereIsSomethingElse() {
        asks(5, 50, "make");
        inbox.remove(inbox.rows(ends).get(0));
        says(5, 50);
        assertEquals("", rows());
        assertEquals(0, inbox.needs());
        runner.job = asks("make").lastBecame(AssistantJob.State.DONE, 0, "").with("make install", AssistantJob.State.ASKING, null, 0, false);
        says(5, 50);
        assertEquals("! chat 5, ", rows());
        ends(5, AssistantMessage.STATE_COMPLETE);
        assertEquals("chat 5, ", rows());
    }

    @Test
    public void undoBringsBackEitherKind() {
        asks(5, 50, "make");
        Runnable undo = inbox.remove(inbox.rows(ends).get(0));
        undo.run();
        assertEquals("! chat 5, ", rows());
        ends(5, AssistantMessage.STATE_COMPLETE);
        undo = inbox.remove(inbox.rows(ends).get(0));
        assertEquals("", rows());
        undo.run();
        assertEquals("chat 5, ", rows());
    }

    @Test
    public void whatIsPutOffComesBackByItself() {
        asks(5, 50, "make");
        ends.add(new AssistantChatStore.End(7, AssistantMessage.STATE_COMPLETE, 500, 0));
        for (AssistantInbox.Row row : inbox.rows(ends)) inbox.later(row, now + 60_000L);
        assertEquals("", rows());
        told = 0;
        now += 60_000L;
        ShadowLooper.idleMainLooper(60, TimeUnit.SECONDS);
        assertEquals("! chat 5, chat 7, ", rows());
        assertTrue(told > 0);
    }

    @Test
    public void aStreamedWordReadsNoPaneAndTellsNobody() {
        runner.answering(5, 50);
        answers.onChatsChanged();
        int reads = panesRead;
        told = 0;
        for (int i = 0; i < 100; i++) says(5, 50);
        assertEquals(reads, panesRead);
        assertEquals(0, told);
    }

    @Test
    public void aPaneThatIsGoneLeavesTheList() {
        waiting.add(pane(41, true));
        inbox.panesChanged();
        AssistantInbox.Row row = inbox.rows(ends).get(0);
        assertTrue(inbox.goTo(row.pane));
        waiting.clear();
        assertFalse(inbox.goTo(row.pane));
        assertEquals("", rows());
    }

    @Test
    public void whatIsPutOffOfAPaneOutlastsTheActivity() {
        waiting.add(pane(41, true));
        inbox.panesChanged();
        inbox.later(inbox.rows(ends).get(0), now + 3_600_000L);
        // Built again: at first the new one has read nothing.
        inbox.dropPanes(panes);
        waiting.clear();
        inbox.setPanes(panes);
        waiting.add(pane(41, true));
        inbox.panesChanged();
        assertEquals("", rows());
        // Answered, and it asks again: that is another question.
        ShadowLooper.idleMainLooper(AssistantInbox.PANES_READ_MS, TimeUnit.MILLISECONDS);
        waiting.clear();
        inbox.panesChanged();
        waiting.add(pane(41, true));
        inbox.panesChanged();
        assertEquals("! pane 41, ", rows());
    }

    @Test
    public void undoDoesNotWriteOverWhatCameSince() {
        ends(5, AssistantMessage.STATE_COMPLETE);
        Runnable undo = inbox.remove(inbox.rows(ends).get(0));
        ends(5, AssistantMessage.STATE_ERROR);
        undo.run();
        assertEquals(AssistantMessage.STATE_ERROR, inbox.rows(ends).get(0).end.state);
    }

    @Test
    public void aCommandForAWorkspaceIsAnsweredInItsChat() {
        runner.answering(5, 50);
        runner.job = AssistantJob.NONE.with("make clean", AssistantJob.State.ASKING, "Tests", 1, false);
        says(5, 50);
        assertFalse(AssistantInboxRow.answeredHere(inbox.rows(ends).get(0)));
    }

    @Test
    public void onlyAShortCommandIsAnsweredInTheList() {
        asks(5, 50, "git push");
        assertTrue(AssistantInboxRow.answeredHere(inbox.rows(ends).get(0)));
        asks(5, 51, String.join("", Collections.nCopies(80, "x")));
        assertFalse(AssistantInboxRow.answeredHere(inbox.rows(ends).get(0)));
        asks(5, 52, "cd a\nrm -r b");
        assertFalse(AssistantInboxRow.answeredHere(inbox.rows(ends).get(0)));
    }

    /** The same red as in its chat, and the same words for the ear. */
    @Test
    public void whatLosesSomethingIsRedInTheListToo() {
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).get();
        activity.setTheme(com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        AssistantUi.Palette p = AssistantUi.Palette.read(new android.view.View(activity));
        String hard = activity.getString(com.termux.R.string.assistant_step_lose);
        for (Risk risk : new Risk[] {Risk.DESTRUCTIVE, Risk.OVERWRITE}) {
            runner.answering(5, 50);
            runner.job = AssistantJob.NONE.with("rm -r site", AssistantJob.State.ASKING, null, 0, false, AssistantJob.Kind.PROGRAM, risk, -1, false);
            says(5, 50);
            AssistantInboxRow row = new AssistantInboxRow(activity, null);
            row.bind(new AssistantInboxRow.Shown(inbox.rows(ends).get(0), "Tidy", null), p);
            ArrayList<android.view.View> found = new ArrayList<>();
            row.findViewsWithText(found, activity.getString(com.termux.R.string.assistant_job_run), android.view.View.FIND_VIEWS_WITH_TEXT);
            int fill = 0;
            for (android.view.View view : found) {
                if (view instanceof com.google.android.material.button.MaterialButton) fill = view.getBackgroundTintList().getDefaultColor();
            }
            assertEquals(risk == Risk.DESTRUCTIVE, fill == p.stepLoseInk);
            assertEquals(risk == Risk.DESTRUCTIVE, row.getContentDescription().toString().contains(hard));
        }
    }

    // ---------------------------------------------------------------------------------- notifications

    private final List<String> shade = new ArrayList<>();

    private void notices() {
        new AssistantNoticesHolder().begin();
        shade.clear();
    }

    private final class AssistantNoticesHolder implements AssistantNotices.Shade {
        void begin() {
            inbox.addListener(new AssistantNotices(inbox, this, Runnable::run, chat -> chat == 9 ? null : "Chat " + chat));
        }

        @Override public void ask(long chatId, @NonNull String title, @NonNull AssistantJob.Step what, boolean again) {
            shade.add(title + " asks " + what.command + (again ? " again" : ""));
        }
        @Override public void takeBackAsk(long chatId) { shade.add("take back " + chatId); }
        @Override public void work(int chats, long chatId, @NonNull String title) { shade.add(title + " works, of " + chats); }
        @Override public void ended(int chats, long chatId, @NonNull String title, boolean failed) { shade.add(title + (failed ? " failed" : " ended") + ", of " + chats); }
        @Override public void takeBackWork() { shade.add("take back work"); }
        @Override public void clear() { shade.add("clear"); }
    }

    @Test
    public void withTheLauncherInFrontTheShadeStaysEmpty() {
        notices();
        asks(5, 50, "make");
        runner.job = null;
        says(5, 50);
        ShadowLooper.idleMainLooper(60, TimeUnit.SECONDS);
        ends(5, AssistantMessage.STATE_COMPLETE);
        assertEquals(Collections.emptyList(), shade);
    }

    @Test
    public void awayAQuestionAlertsOnceAndIsTakenBackWithItsAnswer() {
        notices();
        inbox.setInFront(false);
        asks(5, 50, "make");
        says(5, 50);
        assertEquals(Collections.singletonList("Chat 5 asks make"), shade);
        runner.job = asks("make").lastBecame(AssistantJob.State.RUNNING, null, "");
        says(5, 50);
        assertEquals(Arrays.asList("Chat 5 asks make", "take back 5"), shade);
    }

    @Test
    public void theSameQuestionMakesNoSecondSound() {
        notices();
        asks(5, 50, "make");
        for (int i = 0; i < 2; i++) {
            inbox.setInFront(false);
            inbox.setInFront(true);
        }
        assertEquals(Arrays.asList("Chat 5 asks make", "take back 5", "Chat 5 asks make again", "take back 5"), shade);
        // Put off, it is told of anew when its time has come.
        inbox.later(inbox.rows(ends).get(0), now + 60_000L);
        inbox.setInFront(false);
        shade.clear();
        now += 60_000L;
        ShadowLooper.idleMainLooper(60, TimeUnit.SECONDS);
        assertEquals("Chat 5 asks make", shade.get(0));
    }

    @Test
    public void awayOneQuietLineWorksAndThenSaysHowItEnded() {
        notices();
        runner.answering(5, 50);
        answers.onChatsChanged();
        inbox.setInFront(false);
        assertEquals("not for a moment's work", Collections.emptyList(), shade);
        ShadowLooper.idleMainLooper(AssistantNotices.WORK_MS, TimeUnit.MILLISECONDS);
        assertEquals(Collections.singletonList("Chat 5 works, of 1"), shade);
        runner.ends();
        // Its last word comes late: it is no longer written, and how it ended is not told yet.
        says(5, 50);
        ends(5, AssistantMessage.STATE_COMPLETE);
        assertEquals("Chat 5 ended, of 1", shade.get(shade.size() - 1));
        ShadowLooper.idleMainLooper(60, TimeUnit.SECONDS);
        inbox.setInFront(true);
        assertEquals("take back work", shade.get(shade.size() - 1));
        assertEquals(3, shade.size());
    }

    @Test
    public void whatEndsBesideAQuestionIsToldToo() {
        notices();
        inbox.setInFront(false);
        runner.alsoAnswering(6, 60, null);
        asks(5, 50, "make");
        ShadowLooper.idleMainLooper(AssistantNotices.WORK_MS, TimeUnit.MILLISECONDS);
        runner.alsoAnswering(-1, 0, null);
        answers.onEnded(6, 60, AssistantMessage.STATE_COMPLETE, "");
        assertEquals(Arrays.asList("Chat 5 asks make", "Chat 6 works, of 1", "Chat 6 ended, of 1"), shade);
    }

    @Test
    public void aDeletedChatHasNoNotification() {
        notices();
        inbox.setInFront(false);
        asks(9, 90, "make");
        assertEquals(Collections.emptyList(), shade);
    }

    // ------------------------------------------------------------------------------------------ later

    @Test
    public void theEveningIsOfferedOnlyWhileItIsAhead() {
        java.util.TimeZone zone = java.util.TimeZone.getTimeZone("UTC");
        long day = TimeUnit.DAYS.toMillis(20_000), hour = TimeUnit.HOURS.toMillis(1);
        List<AssistantInboxLater> noon = AssistantInboxLater.from(day + 12 * hour, zone);
        assertEquals(3, noon.size());
        assertEquals(day + 13 * hour, noon.get(0).atMs);
        assertEquals(day + 20 * hour, noon.get(1).atMs);
        assertEquals(day + 32 * hour, noon.get(2).atMs);
        List<AssistantInboxLater> late = AssistantInboxLater.from(day + 19 * hour, zone);
        assertEquals(2, late.size());
        assertEquals(day + 32 * hour, late.get(1).atMs);
    }
}
