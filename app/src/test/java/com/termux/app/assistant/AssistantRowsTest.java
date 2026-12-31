package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class AssistantRowsTest {

    private static AssistantMessage user(long id, String text) {
        return new AssistantMessage(id, 1, AssistantMessage.ROLE_USER, text, AssistantMessage.STATE_COMPLETE, null, id);
    }

    private static AssistantMessage answer(long id, String text, String state, String error) {
        return new AssistantMessage(id, 1, AssistantMessage.ROLE_ASSISTANT, text, state, error, id);
    }

    private static List<AssistantRows.Row> build(List<AssistantMessage> messages, int cut, AssistantRows.Context context) {
        return AssistantRows.build(messages, cut, context);
    }

    @Test
    public void anAnswerWithACardIsACardRowThatTracksItsState() {
        SettingsCard card = SettingsCard.changes(Collections.singletonList(
            new SettingsCard.Item("text.size", "Text size", "100", "105", "100", "105")), Collections.emptyList());
        AssistantRows.Context context = new AssistantRows.Context();
        context.cards = Collections.singletonMap(2L, card);
        List<AssistantMessage> messages = Arrays.asList(user(1, "bigger text"),
            answer(2, card.summary(), AssistantMessage.STATE_COMPLETE, null));
        List<AssistantRows.Row> before = build(messages, -1, context);
        assertEquals(AssistantRows.Type.CARD, before.get(1).type);
        assertEquals(card, before.get(1).card);
        card.setState(SettingsCard.State.APPLIED);
        List<AssistantRows.Row> after = build(messages, -1, context);
        assertFalse("applying redraws the row", before.get(1).equals(after.get(1)));
        assertEquals(before.get(1).key, after.get(1).key);
    }

    @Test
    public void whatWasChangedBeforeAStopOrAnErrorKeepsItsUndo() {
        SettingsCard card = SettingsCard.changes(Collections.singletonList(
            new SettingsCard.Item("text.size", "Text size", "100", "105", "100", "105")), Collections.emptyList());
        AssistantRows.Context context = new AssistantRows.Context();
        context.cards = Collections.singletonMap(2L, card);
        for (String state : new String[] {AssistantMessage.STATE_STOPPED, AssistantMessage.STATE_ERROR}) {
            List<AssistantMessage> messages = Arrays.asList(user(1, "bigger text"), answer(2, "I made it", state, null));
            card.setState(SettingsCard.State.PROPOSED);
            assertTrue("nothing was changed", build(messages, -1, context).stream().noneMatch(row -> row.type == AssistantRows.Type.CARD));
            card.setState(SettingsCard.State.APPLIED);
            assertTrue(state, build(messages, -1, context).stream().anyMatch(row -> row.type == AssistantRows.Type.CARD && row.card == card));
        }
        // Made again, an agent's answer has the card of the first time and words of its own.
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "bigger text"),
            answer(2, "It is as you wanted.", AssistantMessage.STATE_COMPLETE, null)), -1, context);
        assertEquals("It is as you wanted.", rows.get(1).text);
        assertEquals(AssistantRows.Type.ANSWER, rows.get(1).type);
        assertEquals(AssistantRows.Type.CARD, rows.get(2).type);
    }

    private static AssistantMessage worked(String text, String state, AssistantJob job) {
        return new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, text, state, null, 2,
            null, null, null, null, null, null, null, job.toJson());
    }

    @Test
    public void whatAnAnswerDidInTheTerminalIsARowOfItsOwn() {
        AssistantJob job = AssistantJob.NONE.with("ls", AssistantJob.State.RUNNING, null, 0, false).lastBecame(AssistantJob.State.DONE, 0, "a");
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "look"),
            worked("Done.", AssistantMessage.STATE_COMPLETE, job)), -1, new AssistantRows.Context());
        assertEquals(AssistantRows.Type.ANSWER, rows.get(1).type);
        assertEquals(AssistantRows.Type.JOB, rows.get(2).type);
        assertFalse(rows.get(2).jobLive);
        // Commands without a word are an answer too, not an empty bubble.
        rows = build(Arrays.asList(user(1, "look"), worked("", AssistantMessage.STATE_COMPLETE, job)), -1, new AssistantRows.Context());
        assertEquals(AssistantRows.Type.JOB, rows.get(1).type);
        assertEquals(2, rows.size());
    }

    /** The bubbles and cards of one answer stand close together, and before its first word it has none: the field says what it is at. */
    @Test
    public void anAnswerIsOneGroupFromItsFirstWordOn() {
        AssistantRows.Context context = new AssistantRows.Context();
        context.generatingId = 2L;
        List<AssistantMessage> live = Arrays.asList(user(1, "look"), answer(2, "", AssistantMessage.STATE_STREAMING, null));
        assertEquals(1, build(live, -1, context).size());

        AssistantJob job = step(AssistantJob.NONE, "ls", 7);
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "look"), worked("I look. Done.", AssistantMessage.STATE_COMPLETE, job)), -1, new AssistantRows.Context());
        assertEquals("~[I look., ls] | Done.", told(rows));
        assertTrue(rows.get(1).starts && !rows.get(1).ends);
        assertTrue(!rows.get(2).starts && rows.get(2).ends);
    }

    /** It stands under what the answer ran last, and is one with that. */
    @Test
    public void theTerminalStandsUnderTheAnswersLastSteps() {
        AssistantRows.Context context = new AssistantRows.Context();
        context.terminalAt = 2L;
        AssistantJob job = step(AssistantJob.NONE, "ls", 7);
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "look"), worked("I look. Done.", AssistantMessage.STATE_COMPLETE, job)), -1, context);
        assertEquals(AssistantRows.Type.JOB, rows.get(1).type);
        assertEquals(AssistantRows.Type.TERMINAL, rows.get(2).type);
        assertTrue(!rows.get(1).ends && !rows.get(2).starts && !rows.get(2).ends);
        assertEquals("Done.", rows.get(3).text);
        context.terminalAt = 9L;
        List<AssistantRows.Row> closed = build(Arrays.asList(user(1, "look"), worked("I look. Done.", AssistantMessage.STATE_COMPLETE, job)), -1, context);
        assertFalse("its card is drawn again when only the terminal goes", rows.get(1).equals(closed.get(1)));
        for (AssistantRows.Row row : build(Arrays.asList(user(1, "look"), worked("I look. Done.", AssistantMessage.STATE_COMPLETE, job)), -1, context)) {
            assertTrue(row.type != AssistantRows.Type.TERMINAL);
        }
    }

    private static AssistantJob step(AssistantJob job, String command, int at) {
        return job.with(command, AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.PROGRAM, at, false)
            .lastBecame(AssistantJob.State.DONE, 0, "");
    }

    /**
     * Each row as "words", or its card as "[lines]": a * where it goes on, a ~ where only its title stands, and else in
     * brackets what does not.
     */
    private static String told(List<AssistantRows.Row> rows) {
        StringBuilder out = new StringBuilder();
        for (AssistantRows.Row row : rows) {
            if (row.type == AssistantRows.Type.USER) continue;
            out.append(out.length() == 0 ? "" : " | ");
            if (row.type != AssistantRows.Type.JOB) {
                out.append(row.text);
                continue;
            }
            boolean folded = row.standing() == 0;
            out.append(row.jobLive ? "*" : "").append(folded ? "~[" : "[");
            for (int i = 0; i < row.did.lines.size(); i++) {
                AssistantWork.Line line = row.did.lines.get(i);
                String says = line.isThought() ? "..." : line.isStep() ? row.job.steps.get(line.step).command.split("\n")[0] : line.words;
                out.append(i == 0 ? "" : ", ").append(folded || row.stands[i] ? says : "(" + says + ")");
            }
            out.append("]");
        }
        return out.toString();
    }

    private static final String THREE = "I look.\n\nI build.\n\nIt works.";

    private static AssistantJob threeSteps() {
        return step(step(step(AssistantJob.NONE, "ls", 7), "cat a", 7), "make", 17);
    }

    @Test
    public void whatAnAnswerDidIsOneCardOverItsLastWords() {
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "fix it"),
            worked(THREE, AssistantMessage.STATE_COMPLETE, AssistantJob.fromJson(threeSteps().toJson()))), -1, new AssistantRows.Context());
        assertEquals("~[I look., ls, cat a, I build., make] | It works.", told(rows));
        // What can be done with the answer stands once, at its end, and is about all of it.
        for (AssistantRows.Row row : rows) assertEquals(row == rows.get(2), row.copyShare || row.retry);
        assertEquals(THREE, rows.get(2).copies);
        assertEquals(rows.size(), rows.stream().map(r -> r.key).distinct().count());
    }

    /** Words are the answer's until a step follows them; then they are a remark in its card, which is the same one throughout. */
    @Test
    public void whileItWorksItsCardStaysTheSameOneAndTakesTheWordsBeforeAStep() {
        AssistantRows.Context context = new AssistantRows.Context();
        context.generatingId = 2L;
        Object[][] moments = {
            {"I look.", null, "I look."},
            {"I look.", step(AssistantJob.NONE, "ls", 7), "*[I look., ls]"},
            {"I look.\n\nI bui", step(AssistantJob.NONE, "ls", 7), "*[I look., ls] | I bui"},
            {"I look.\n\nI build.", step(step(AssistantJob.NONE, "ls", 7), "make", 17), "*[I look., ls, I build., make]"},
        };
        for (Object[] moment : moments) {
            context.liveText = (String) moment[0];
            context.job = (AssistantJob) moment[1];
            List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "fix it"),
                answer(2, "", AssistantMessage.STATE_STREAMING, null)), -1, context);
            assertEquals(moment[2], told(rows));
            if (moment[1] != null) assertEquals("j2", rows.get(1).key);
        }
    }

    @Test
    public void aCardShowsItsNewestStepsWhileItWorksAndItsTitleOnceThereAreWordsUnderIt() {
        String text = "a\n\nb\n\nc\n\nDone.";
        AssistantJob job = step(step(step(step(AssistantJob.NONE, "one", 1), "two", 4), "three", 7), "four", 7);
        AssistantRows.Context context = new AssistantRows.Context();
        List<AssistantMessage> ended = Arrays.asList(user(1, "fix it"), worked(text, AssistantMessage.STATE_COMPLETE, job));
        assertEquals("~[a, one, b, two, c, three, four] | Done.", told(build(ended, -1, context)));
        // Without last words the work is what there is to see.
        List<AssistantMessage> wordless = Arrays.asList(user(1, "fix it"), worked("a\n\nb\n\nc", AssistantMessage.STATE_COMPLETE, job));
        assertEquals("[(a), (one), (b), two, c, three, four] | ", told(build(wordless, -1, context)));
        // The user was reading above as it ended: nothing folds under their eyes.
        context.unfolded = Collections.singleton(2L);
        assertEquals("[(a), (one), (b), two, c, three, four] | Done.", told(build(ended, -1, context)));
        // What they opened or folded stays so, and is theirs to change back.
        context.opened = Collections.singletonMap("j2", true);
        assertEquals("[a, one, b, two, c, three, four] | Done.", told(build(ended, -1, context)));
        context.opened = Collections.singletonMap("j2", false);
        assertEquals("~[a, one, b, two, c, three, four] | Done.", told(build(ended, -1, context)));
        context = new AssistantRows.Context();
        context.generatingId = 2L;
        context.liveText = text;
        context.job = job;
        List<AssistantMessage> live = Arrays.asList(user(1, "fix it"), answer(2, "", AssistantMessage.STATE_STREAMING, null));
        assertEquals("*[(a), (one), (b), two, c, three, four] | Done.", told(build(live, -1, context)));
        context.opened = Collections.singletonMap("j2", false);
        assertEquals("*~[a, one, b, two, c, three, four] | Done.", told(build(live, -1, context)));
    }

    /** What is long, or a list, is there to be read: it parts the work and stands in the chat. */
    @Test
    public void whatIsMoreThanARemarkPartsTheWork() {
        for (String said : new String[] {repeat('x', 281), "Two ways:\n- one\n- two", "```\ncode\n```"}) {
            AssistantJob job = step(step(AssistantJob.NONE, "ls", 0), "make", said.length());
            List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "fix it"), worked(said + "\n\nDone.", AssistantMessage.STATE_COMPLETE, job)),
                -1, new AssistantRows.Context());
            assertEquals("[ls] | " + said + " | [make] | Done.", told(rows));
            assertEquals("j2.1", rows.get(3).key);
        }
    }

    @Test
    public void whatItThoughtIsTheFirstLineOfItsCard() {
        AssistantMessage answer = new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, THREE, AssistantMessage.STATE_COMPLETE, null, 2,
            null, null, null, "hmm", 4100L, null, null, threeSteps().toJson());
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "fix it"), answer), -1, new AssistantRows.Context());
        assertEquals("~[..., I look., ls, cat a, I build., make] | It works.", told(rows));
        assertEquals("hmm", rows.get(1).thinking);
        assertEquals(4100L, rows.get(1).thinkingMs);
        assertFalse(rows.get(2).hasThinking());
    }

    /** However little of a card shows: a command that lost something, though not one that was refused. */
    @Test
    public void whatLostSomethingStandsInAFoldedCard() {
        AssistantJob job = step(lose(lose(AssistantJob.NONE, "rm a", AssistantJob.State.DONE), "rm b", AssistantJob.State.REFUSED), "ls", 0);
        assertEquals("[rm a, (rm b), (ls)] | Done.", told(build(Arrays.asList(user(1, "clean up"),
            worked("Done.", AssistantMessage.STATE_COMPLETE, job)), -1, new AssistantRows.Context())));
    }

    private static AssistantJob lose(AssistantJob job, String command, AssistantJob.State state) {
        return job.with(command, AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.PROGRAM, com.termux.app.assistant.agent.Risk.DESTRUCTIVE, 0, false)
            .lastBecame(state, state == AssistantJob.State.DONE ? 0 : null, "");
    }

    /** Each row as {@link #told}, with what the user said between: "> words", and "? words" while it waits. */
    private static String asked(List<AssistantRows.Row> rows) {
        StringBuilder out = new StringBuilder();
        for (AssistantRows.Row row : rows.subList(1, rows.size())) {
            out.append(out.length() == 0 ? "" : " | ").append(row.type == AssistantRows.Type.USER ? "> " + row.text
                : row.type == AssistantRows.Type.QUEUED ? "? " + row.text : told(Collections.singletonList(row)));
        }
        assertEquals("no two rows alike", rows.size(), rows.stream().map(r -> r.key).distinct().count());
        return out.toString();
    }

    private static java.util.Map<Long, List<AssistantEngine.Steered>> sent(AssistantEngine.Steered... all) {
        return Collections.singletonMap(2L, Arrays.asList(all));
    }

    @Test
    public void whatWasSentIntoAnAnswerStandsWhereItsModelGotIt() {
        AssistantRows.Context context = new AssistantRows.Context();
        List<AssistantMessage> ended = Arrays.asList(user(1, "fix it"), worked(THREE, AssistantMessage.STATE_COMPLETE, threeSteps()));
        // Between two steps taken after the same words.
        context.steered = sent(new AssistantEngine.Steered("links too", 7, 1, Collections.emptyList()));
        assertEquals("~[I look., ls] | > links too | ~[cat a, I build., make] | It works.", asked(build(ended, -1, context)));
        List<AssistantRows.Row> rows = build(ended, -1, context);
        assertFalse("it stands under the message as under a question", rows.get(3).goesOn);
        assertEquals(0L, rows.get(2).messageId);
        // What can be done with the answer stands once, at its end.
        for (AssistantRows.Row row : rows) assertEquals(row == rows.get(rows.size() - 1), row.copyShare || row.retry);
        // Two at one place, one after the last step, and one that does not say after which.
        context.steered = sent(new AssistantEngine.Steered("a", 7, 2, Collections.emptyList()), new AssistantEngine.Steered("b", 7, 2, Collections.emptyList()),
            new AssistantEngine.Steered("c", 17, -1, Collections.emptyList()));
        assertEquals("~[I look., ls, cat a] | > a | > b | ~[I build., make] | > c | It works.", asked(build(ended, -1, context)));
        // An answer in words alone, that went on with it.
        context.steered = sent(new AssistantEngine.Steered("more", 6, 0, Collections.emptyList()));
        assertEquals("First. | > more | More.", asked(build(Arrays.asList(user(1, "go"),
            answer(2, "First.\n\nMore.", AssistantMessage.STATE_COMPLETE, null)), -1, context)));
    }

    @Test
    public void eachPartOfAnAnswerHasACardOfItsOwn() {
        String text = "a\n\nb\n\nc\n\nDone.\n\nMore.";
        AssistantJob job = step(step(step(step(AssistantJob.NONE, "one", 1), "two", 4), "three", 7), "four", 14);
        List<AssistantMessage> ended = Arrays.asList(user(1, "fix it"), worked(text, AssistantMessage.STATE_COMPLETE, job));
        AssistantRows.Context context = new AssistantRows.Context();
        context.steered = sent(new AssistantEngine.Steered("links too", 14, 3, Collections.emptyList()));
        assertEquals("~[a, one, b, two, c, three] | Done. | > links too | [four] | More.", asked(build(ended, -1, context)));
        // Cut in between two steps, with no words of its own before it.
        context.steered = sent(new AssistantEngine.Steered("links too", 7, 3, Collections.emptyList()));
        assertEquals("~[a, one, b, two, c, three] | > links too | ~[Done., four] | More.", asked(build(ended, -1, context)));
        context.unfolded = Collections.singleton(2L);
        assertEquals("[a, one, b, two, c, three] | > links too | [Done., four] | More.",
            asked(build(ended, -1, context)));
    }

    @Test
    public void whatWaitsStandsLastAndNoRowAboveItChangesItsKey() {
        AssistantRows.Context context = new AssistantRows.Context();
        context.generatingId = 2L;
        context.liveText = "I look.";
        context.job = step(AssistantJob.NONE, "ls", 7);
        context.queued = Arrays.asList(waits("links too"), waits("and docs"));
        List<AssistantMessage> live = Arrays.asList(user(1, "fix it"), answer(2, "", AssistantMessage.STATE_STREAMING, null));
        List<AssistantRows.Row> before = build(live, -1, context);
        assertEquals("*[I look., ls] | ? links too | ? and docs", asked(before));
        context.queued = Collections.singletonList(waits("and docs"));
        context.steered = sent(new AssistantEngine.Steered("links too", 7, 1, Collections.emptyList()));
        context.liveText = "I look.\n\nI do.";
        List<AssistantRows.Row> after = build(live, -1, context);
        assertEquals("*[I look., ls] | > links too | I do. | ? and docs", asked(after));
        for (int i = 0; i < 2; i++) assertEquals(before.get(i).key, after.get(i).key);
    }

    private static AssistantEngine.Sent waits(String text) {
        return new AssistantEngine.Sent(text, Collections.emptyList());
    }

    /** The process ended before the newest words were kept, or before any were said. */
    @Test
    public void stepsAreAllThereWhenTheirWordsAreNot() {
        assertEquals("[I lo, ls, cat a, make] | ", told(build(Arrays.asList(user(1, "fix it"),
            worked("I lo", AssistantMessage.STATE_STOPPED, threeSteps())), -1, new AssistantRows.Context())));
        assertEquals("[ls]", told(build(Arrays.asList(user(1, "fix it"),
            worked("", AssistantMessage.STATE_COMPLETE, step(AssistantJob.NONE, "ls", 0))), -1, new AssistantRows.Context())));
        assertEquals("[ls] | Done.", told(build(Arrays.asList(user(1, "fix it"),
            worked("Done.", AssistantMessage.STATE_COMPLETE, step(AssistantJob.NONE, "ls", 0))), -1, new AssistantRows.Context())));
    }

    /** Stop ends the answer at once; what the command had printed is known a moment later. */
    @Test
    public void whatAStoppedCommandPrintedChangesItsRow() {
        AssistantJob running = AssistantJob.NONE.with("make", AssistantJob.State.RUNNING, null, 0, false);
        AssistantRows.Context context = new AssistantRows.Context();
        AssistantRows.Row before = build(Arrays.asList(user(1, "build"),
            worked("", AssistantMessage.STATE_STOPPED, running)), -1, context).get(2);
        AssistantRows.Row after = build(Arrays.asList(user(1, "build"), worked("", AssistantMessage.STATE_STOPPED,
            running.lastBecame(AssistantJob.State.STOPPED, null, "cc main.c"))), -1, context).get(2);
        assertEquals(before.key, after.key);
        assertFalse(before.equals(after));
    }

    /** What is kept of it has one length from then on. */
    @Test
    public void aCommandThatPrintsMuchStillShowsItsNewestLine() {
        AssistantJob running = AssistantJob.NONE.with("make", AssistantJob.State.RUNNING, null, 0, false);
        AssistantRows.Context context = new AssistantRows.Context();
        context.generatingId = 2;
        List<AssistantRows.Row> newest = new ArrayList<>();
        for (String line : new String[] {"cc one.c", "cc two.c"}) {
            context.job = running.lastBecame(AssistantJob.State.RUNNING, null, "x".repeat(3000) + "\n" + line);
            newest.add(build(Arrays.asList(user(1, "build"), worked("", AssistantMessage.STATE_STREAMING, running)), -1, context).stream()
                .filter(r -> r.type == AssistantRows.Type.JOB).findFirst().get());
        }
        assertFalse(newest.get(0).equals(newest.get(1)));
    }

    @Test
    public void aJobCutOffByARestartNoLongerAsks() {
        AssistantJob job = AssistantJob.NONE.with("rm -r site", AssistantJob.State.ASKING, null, 0, false);
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "clean up"),
            worked("", AssistantMessage.STATE_STOPPED, job)), -1, new AssistantRows.Context());
        AssistantRows.Row row = rows.stream().filter(r -> r.type == AssistantRows.Type.JOB).findFirst().get();
        assertFalse(row.jobLive);
        assertEquals(AssistantJob.State.REFUSED, row.job.last().state);
    }

    /** The way back to a dashboard, for as long as that Workspace is open. */
    @Test
    public void aJobLeadsToTheWorkspaceItSetUpWhileThatIsOpen() {
        AssistantJob job = AssistantJob.NONE.with("htop", AssistantJob.State.DONE, "Show", 0, false);
        AssistantRows.Context context = new AssistantRows.Context();
        List<AssistantMessage> messages = Arrays.asList(user(1, "a dashboard"), worked("Ready.", AssistantMessage.STATE_COMPLETE, job));
        AssistantRows.Row closed = build(messages, -1, context).get(2);
        context.stillThere = (pane, name) -> pane == 0 && name.equals("Show");
        AssistantRows.Row open = build(messages, -1, context).get(2);
        assertEquals("Show", open.jobGoesTo);
        assertEquals(null, closed.jobGoesTo);
        assertFalse(open.equals(closed));
    }

    @Test
    public void aFinishedAnswerOffersCopyShareAndTryAgainOnlyWhenNewest() {
        List<AssistantMessage> messages = Arrays.asList(
            user(1, "q1"), answer(2, "a1", AssistantMessage.STATE_COMPLETE, null),
            user(3, "q2"), answer(4, "a2", AssistantMessage.STATE_COMPLETE, null));
        List<AssistantRows.Row> rows = build(messages, -1, new AssistantRows.Context());
        assertEquals(4, rows.size());
        assertTrue(rows.get(1).copyShare);
        assertFalse("older answers keep Copy and Share but cannot be retried", rows.get(1).retry);
        assertTrue(rows.get(3).copyShare);
        assertTrue(rows.get(3).retry);
    }

    @Test
    public void anAnswerWithNoTextYetHasNoRow() {
        AssistantRows.Context context = new AssistantRows.Context();
        context.generatingId = 2;
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "q"),
            answer(2, "", AssistantMessage.STATE_STREAMING, null)), -1, context);
        assertEquals("", told(rows));
    }

    @Test
    public void aStreamingAnswerShowsTheEnginesLiveTextWithNoActions() {
        AssistantRows.Context context = new AssistantRows.Context();
        context.generatingId = 2;
        context.liveText = "RAM holds what";
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "q"),
            answer(2, "RAM", AssistantMessage.STATE_STREAMING, null)), -1, context);
        AssistantRows.Row row = rows.get(1);
        assertEquals(AssistantRows.Type.ANSWER, row.type);
        assertEquals("RAM holds what", row.text);
        assertTrue(row.streaming);
        assertFalse(row.copyShare);
        assertFalse(row.retry);
    }

    @Test
    public void aStreamingAnswerNobodyIsWritingReadsAsStopped() {
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "q"),
            answer(2, "half an ans", AssistantMessage.STATE_STREAMING, null)), -1, new AssistantRows.Context());
        assertTrue(rows.get(1).stopped);
        assertFalse(rows.get(1).streaming);
        assertEquals("half an ans", rows.get(1).text);
    }

    @Test
    public void stoppedKeepsTheTextAndMarksIt() {
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "q"),
            answer(2, "Hi Sam, the heater", AssistantMessage.STATE_STOPPED, null)), -1, new AssistantRows.Context());
        AssistantRows.Row row = rows.get(1);
        assertTrue(row.stopped);
        assertTrue(row.copyShare);
        assertTrue(row.retry);
        assertEquals("Hi Sam, the heater", row.text);
    }

    @Test
    public void stoppedBeforeTheFirstWordKeepsTheMessageWithTryAgainOnly() {
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "q"),
            answer(2, "", AssistantMessage.STATE_STOPPED, null)), -1, new AssistantRows.Context());
        AssistantRows.Row row = rows.get(1);
        assertTrue(row.stopped);
        assertFalse(row.copyShare);
        assertTrue(row.retry);
    }

    @Test
    public void anErrorKeepsThePartialAnswerAndAddsAnErrorRow() {
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "q"),
            answer(2, "The lease asks", AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_RUNTIME_DIED)),
            -1, new AssistantRows.Context());
        assertEquals(3, rows.size());
        assertEquals(AssistantRows.Type.ANSWER, rows.get(1).type);
        assertFalse(rows.get(1).copyShare);
        AssistantRows.Row error = rows.get(2);
        assertEquals(AssistantRows.Type.ERROR, error.type);
        assertEquals(AssistantRows.ErrorKind.MODEL_STOPPED, error.error);
        assertTrue(error.retry);
    }

    @Test
    public void anErrorWithNoTextIsOnlyTheErrorRow() {
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "q"),
            answer(2, "", AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_TIMEOUT)), -1, new AssistantRows.Context());
        assertEquals(2, rows.size());
        assertEquals(AssistantRows.ErrorKind.TIMEOUT, rows.get(1).error);
    }

    @Test
    public void aFreeLimitsRowKnowsWhenItLifts() {
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "q"),
            answer(2, "", AssistantMessage.STATE_ERROR, "free_limit@1539000")), -1, new AssistantRows.Context());
        assertEquals(AssistantRows.ErrorKind.FREE_LIMIT, rows.get(1).error);
        assertEquals(1_539_000L, AssistantMessage.freeLimitLiftsAt(rows.get(1).text));
        assertTrue(AssistantRows.errorBody(AssistantRows.ErrorKind.FREE_LIMIT, false) != 0);
    }

    @Test
    public void everyErrorCodeMapsToItsCopyAndRecovery() {
        assertEquals(AssistantRows.ErrorKind.MODEL_STOPPED, AssistantRows.errorKind(AssistantMessage.ERROR_RUNTIME_DIED));
        assertEquals(AssistantRows.ErrorKind.NOT_DOWNLOADED, AssistantRows.errorKind(AssistantMessage.ERROR_MODEL_NOT_DOWNLOADED));
        assertEquals(AssistantRows.ErrorKind.NOT_LOADED, AssistantRows.errorKind(AssistantMessage.ERROR_MODEL_NOT_LOADED));
        assertEquals(AssistantRows.ErrorKind.MEMORY, AssistantRows.errorKind(AssistantMessage.ERROR_NOT_ENOUGH_MEMORY));
        assertEquals(AssistantRows.ErrorKind.TIMEOUT, AssistantRows.errorKind(AssistantMessage.ERROR_TIMEOUT));
        assertEquals(AssistantRows.ErrorKind.EMPTY, AssistantRows.errorKind(AssistantMessage.ERROR_EMPTY_ANSWER));
        assertEquals(AssistantRows.ErrorKind.OTHER, AssistantRows.errorKind(AssistantMessage.ERROR_OTHER));
        assertEquals(AssistantRows.ErrorKind.OTHER, AssistantRows.errorKind(null));
        assertEquals(AssistantRows.ErrorKind.SERVER_BUSY, AssistantRows.errorKind(AssistantMessage.ERROR_SERVER_BUSY));
        assertEquals(AssistantRows.ErrorKind.FREE_LIMIT, AssistantRows.errorKind("free_limit@42"));
        assertEquals(AssistantRows.ErrorKind.MODEL_GONE, AssistantRows.errorKind(AssistantMessage.ERROR_MODEL_GONE));
        assertEquals(AssistantRows.ErrorKind.KEY_REFUSED, AssistantRows.errorKind(AssistantMessage.ERROR_KEY_REFUSED));
        assertEquals(AssistantRows.ErrorKind.OFFLINE, AssistantRows.errorKind(AssistantMessage.ERROR_OFFLINE));
        assertEquals(AssistantRows.ErrorAction.CHOOSE_MODEL, AssistantRows.errorAction(AssistantRows.ErrorKind.NOT_DOWNLOADED));
        assertEquals(AssistantRows.ErrorAction.TRY_AGAIN, AssistantRows.errorAction(AssistantRows.ErrorKind.MODEL_STOPPED));
        for (AssistantRows.ErrorKind kind : AssistantRows.ErrorKind.values()) {
            assertTrue(AssistantRows.errorTitle(kind) != 0);
        }
        assertEquals(0, AssistantRows.errorBody(AssistantRows.ErrorKind.TIMEOUT, true));
        assertTrue(AssistantRows.errorBody(AssistantRows.ErrorKind.MEMORY, true)
            != AssistantRows.errorBody(AssistantRows.ErrorKind.MEMORY, false));
    }

    @Test
    public void theMemoryErrorOffersE2bOnlyWhenItIsOnThePhone() {
        AssistantRows.Context context = new AssistantRows.Context();
        context.offerE2b = true;
        List<AssistantMessage> messages = Arrays.asList(user(1, "q"),
            answer(2, "", AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_NOT_ENOUGH_MEMORY));
        assertTrue(build(messages, -1, context).get(1).offerE2b);
        assertFalse(build(messages, -1, new AssistantRows.Context()).get(1).offerE2b);
    }

    @Test
    public void theDividerGoesAboveTheFirstSentMessage() {
        List<AssistantMessage> messages = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            messages.add(i % 2 == 0 ? user(i + 1, repeat('x', 90))
                : answer(i + 1, repeat('y', 90), AssistantMessage.STATE_COMPLETE, null));
        }
        int cut = AssistantRows.cutIndex(messages, 200);
        assertEquals(2, cut);
        List<AssistantRows.Row> rows = build(messages, cut, new AssistantRows.Context());
        assertEquals(AssistantRows.Type.CUTOFF, rows.get(2).type);
        assertEquals("u3", rows.get(3).key);
        long dividers = 0;
        for (AssistantRows.Row row : rows) if (row.type == AssistantRows.Type.CUTOFF) dividers++;
        assertEquals("at most one divider per chat", 1, dividers);
    }

    @Test
    public void noDividerWhenEverythingFits() {
        List<AssistantMessage> messages = Arrays.asList(user(1, "hi"),
            answer(2, "hello", AssistantMessage.STATE_COMPLETE, null));
        assertEquals(-1, AssistantRows.cutIndex(messages, 4096));
        for (AssistantRows.Row row : build(messages, -1, new AssistantRows.Context())) {
            assertFalse(row.type == AssistantRows.Type.CUTOFF);
        }
        assertEquals(-1, AssistantRows.cutIndex(Collections.<AssistantMessage>emptyList(), 4096));
    }

    @Test
    public void aStoredWaitingAnswerShowsAsWaitingUnderItsQuestion() {
        List<AssistantMessage> messages = Arrays.asList(user(1, "How long for an egg?"),
            answer(2, "", AssistantMessage.STATE_WAITING, null));
        List<AssistantRows.Row> rows = build(messages, -1, new AssistantRows.Context());
        assertEquals(2, rows.size());
        assertEquals(AssistantRows.Type.USER, rows.get(0).type);
        assertEquals(AssistantRows.Type.WAITING, rows.get(1).type);
    }

    private static String repeat(char c, int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append(c);
        return b.toString();
    }

    @Test
    public void aFinishedAnswerCarriesItsSpeedNumbersAndOldOnesCarryNone() {
        AssistantMessage timed = new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, "a",
            AssistantMessage.STATE_COMPLETE, null, 2, 4100L, 500L, 51);
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "q"), timed), -1, new AssistantRows.Context());
        assertEquals(4100L, rows.get(1).durationMs);
        assertEquals(500L, rows.get(1).ttftMs);
        assertEquals(51, rows.get(1).tokens);
        rows = build(Arrays.asList(user(1, "q"), answer(2, "a", AssistantMessage.STATE_COMPLETE, null)), -1,
            new AssistantRows.Context());
        assertEquals(0L, rows.get(1).durationMs);
        assertEquals(-1, rows.get(1).tokens);
    }

    private static AssistantMessage thinker(long id, String text, String state, String thinking, Long ms) {
        return new AssistantMessage(id, 1, AssistantMessage.ROLE_ASSISTANT, text, state, null, id,
            null, null, null, thinking, ms);
    }

    @Test
    public void whatItThinksBeforeItsFirstWordStandsInTheChatOnlyOnceAskedFor() {
        AssistantRows.Context ctx = new AssistantRows.Context();
        ctx.generatingId = 2;
        assertEquals("the field says that it does", 1, build(Arrays.asList(user(1, "q"),
            thinker(2, "", AssistantMessage.STATE_STREAMING, "hmm", null)), -1, ctx).size());
        ctx.thoughts = Collections.singleton(2L);
        ctx.liveThinking = "hmm, and more";
        assertEquals("as it stands now, not as it was stored last", "hmm, and more", build(Arrays.asList(user(1, "q"),
            thinker(2, "", AssistantMessage.STATE_STREAMING, "hmm", null)), -1, ctx).get(1).thinking);
        ctx.liveThinking = "";
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "q"),
            thinker(2, "", AssistantMessage.STATE_STREAMING, "hmm", null)), -1, ctx);
        AssistantRows.Row r = rows.get(1);
        assertEquals(AssistantRows.Type.ANSWER, r.type);
        assertTrue(r.thinkingLive);
        assertTrue(r.hasThinking());
        assertEquals("", r.text);
    }

    @Test
    public void thinkingEndsWhenTheAnswerTextArrives() {
        AssistantRows.Context ctx = new AssistantRows.Context();
        ctx.generatingId = 2;
        ctx.liveText = "hi";
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "q"),
            thinker(2, "", AssistantMessage.STATE_STREAMING, "hmm", 4100L)), -1, ctx);
        assertFalse(rows.get(1).thinkingLive);
        assertEquals(4100L, rows.get(1).thinkingMs);
    }

    @Test
    public void aFinishedAnswerCarriesItsThinkingAndRowsDifferWhenItChanges() {
        List<AssistantRows.Row> a = build(Arrays.asList(user(1, "q"),
            thinker(2, "x", AssistantMessage.STATE_COMPLETE, "hmm", 4100L)), -1, new AssistantRows.Context());
        List<AssistantRows.Row> b = build(Arrays.asList(user(1, "q"),
            thinker(2, "x", AssistantMessage.STATE_COMPLETE, "hmm more", 4100L)), -1, new AssistantRows.Context());
        assertEquals("hmm", a.get(1).thinking);
        assertFalse(a.get(1).thinkingLive);
        assertFalse(a.get(1).equals(b.get(1)));
    }

    @Test
    public void aReasoningOnlyErrorAnswerShowsTheRowAndTheError() {
        AssistantMessage m = new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, "",
            AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_EMPTY_ANSWER, 2, null, null, null, "hmm", 900L);
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "q"), m), -1, new AssistantRows.Context());
        assertEquals(AssistantRows.Type.ANSWER, rows.get(1).type);
        assertEquals(AssistantRows.Type.ERROR, rows.get(2).type);
        assertTrue(rows.get(1).hasThinking());
    }

    private static AssistantJob plan(AssistantJob job, String command, int at) {
        return job.with(command, AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.PLAN, at, false)
            .lastBecame(AssistantJob.State.DONE, null, "");
    }

    /** While it works the field has the checklist ({@code AssistantComposer.Work}). */
    @Test
    public void theChecklistStandsInTheCardOnlyOnceTheAnswerIsOver() {
        AssistantRows.Context context = new AssistantRows.Context();
        context.generatingId = 2L;
        context.liveText = "I look.";
        context.job = plan(AssistantJob.NONE, "1/2 Look", 7);
        List<AssistantMessage> live = Arrays.asList(user(1, "fix it"), answer(2, "", AssistantMessage.STATE_STREAMING, null));
        assertEquals("I look.", told(build(live, -1, context)));

        // The work went on after other words.
        context.liveText = "I look.\n\nI build.";
        context.job = plan(step(context.job, "make", 17), "2/2 Build", 17);
        assertEquals("*[I look., I build., make]", told(build(live, -1, context)));

        List<AssistantRows.Row> ended = build(Arrays.asList(user(1, "fix it"),
            worked("I look.\n\nI build.", AssistantMessage.STATE_COMPLETE, context.job)), -1, new AssistantRows.Context());
        assertEquals("[I look., I build., make, 2/2 Build] | ", told(ended));
    }

    /** One line for each step about an agent; what it does now stands at the last that gave it work. */
    @Test
    public void whatAnAgentDoesStandsAtItsLastStep() {
        AssistantJob job = agentStep(agentStep(agentStep(AssistantJob.NONE, 7, com.termux.app.assistant.agent.Risk.CHANGE), 7,
            com.termux.app.assistant.agent.Risk.CHANGE), 7, com.termux.app.assistant.agent.Risk.READ);
        AssistantRows.Context context = new AssistantRows.Context();
        context.work = java.util.Collections.singletonMap(7L, Conversation.Work.ASKS);
        List<AssistantMessage> chat = Arrays.asList(user(1, "go"), worked("Started.", AssistantMessage.STATE_COMPLETE, job));
        AssistantRows.Row asks = build(chat, -1, context).get(1), rests = build(chat, -1, new AssistantRows.Context()).get(1);
        assertEquals(java.util.Collections.singletonMap(1, Conversation.Work.ASKS), asks.work);
        assertTrue(rests.work.isEmpty());
        assertFalse("its line is drawn again once that changes", asks.equals(rests));
        context.opened = Collections.singletonMap("j2", false);
        AssistantRows.Row folded = build(chat, -1, context).get(1);
        assertTrue("one that is not done stands in a folded card too", folded.stands[2]);
        assertEquals(1, folded.standing());
    }

    private static AssistantJob agentStep(AssistantJob job, long chat, com.termux.app.assistant.agent.Risk risk) {
        return job.with("Codex \u00b7 tests\nRun them", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.AGENT, risk, 8, false)
            .about(job.steps.size(), chat).lastBecame(AssistantJob.State.DONE, 0, "");
    }

    /** ADR 0092 §11: the day stands over its first question, also over one that is on its way; a chat of today has none. */
    @Test
    public void aDaySaysItsNameOnce() {
        AssistantRows.Context context = new AssistantRows.Context();
        context.day = ms -> ms < 10 ? "Monday" : ms < 20 ? "Yesterday" : "Today";
        context.today = "Today";
        List<AssistantMessage> chat = new ArrayList<>(Arrays.asList(user(1, "a"), answer(2, "x", AssistantMessage.STATE_COMPLETE, null),
            user(9, "b"), answer(10, "past midnight", AssistantMessage.STATE_COMPLETE, null), user(11, "c")));
        assertEquals("[Monday, a, b, Yesterday, c]", days(build(chat, -1, context)));
        context.sending = Collections.singletonList("d");
        assertEquals("[Monday, a, b, Yesterday, c, Today, d]", days(build(chat, -1, context)));
        assertEquals("[e, d]", days(build(Collections.singletonList(user(21, "e")), -1, context)));
    }

    private static String days(List<AssistantRows.Row> rows) {
        List<String> told = new ArrayList<>();
        for (AssistantRows.Row row : rows) {
            if (row.type == AssistantRows.Type.DAY || row.type == AssistantRows.Type.USER) told.add(row.text);
        }
        return told.toString();
    }

    private static AssistantJob choice(AssistantJob job, int at, AssistantJob.State state, String chosen) {
        job = job.with("Which one?\nVim\nNano\tSmall", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.CHOICE, at, false);
        return state == AssistantJob.State.ASKING ? job.lastAsks(true, null) : job.lastBecame(state, null, chosen);
    }

    /** ADR 0092 §6: what was asked stands in the answer's words, and what was tapped as the user's. */
    @Test
    public void whatTheUserChoseStandsAsWhatTheySaid() {
        AssistantRows.Context context = new AssistantRows.Context();
        String text = "I look.\n\nI build.\n\nDone.";
        AssistantJob job = step(choice(step(AssistantJob.NONE, "ls", 7), 7, AssistantJob.State.DONE, "Nano"), "make", 17);
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "set it up"), worked(text, AssistantMessage.STATE_COMPLETE, job)), -1, context);
        assertEquals("~[I look., ls] | Which one? | > Nano | ~[I build., make] | Done.", asked(rows));
        assertTrue(rows.get(2).asks);
        assertTrue(rows.get(3).picked);
        // What can be done with the answer stands once, at its end.
        for (AssistantRows.Row row : rows) assertEquals(row == rows.get(rows.size() - 1), row.copyShare || row.retry);

        // Their own words come as any that are sent into an answer.
        job = step(choice(step(AssistantJob.NONE, "ls", 7), 7, AssistantJob.State.DONE, ""), "make", 17);
        context.steered = sent(new AssistantEngine.Steered("neither", 7, 2, Collections.emptyList()));
        rows = build(Arrays.asList(user(1, "set it up"), worked(text, AssistantMessage.STATE_COMPLETE, job)), -1, context);
        assertEquals("~[I look., ls] | Which one? | > neither | ~[I build., make] | Done.", asked(rows));
        assertFalse(rows.get(3).picked);
    }

    @Test
    public void aChoiceIsAskedByTheFieldAndStandsWhereNobodyMadeIt() {
        AssistantRows.Context context = new AssistantRows.Context();
        context.generatingId = 2L;
        context.liveText = "I look.";
        context.job = choice(step(AssistantJob.NONE, "ls", 7), 7, AssistantJob.State.ASKING, "");
        List<AssistantMessage> live = Arrays.asList(user(1, "set it up"), answer(2, "", AssistantMessage.STATE_STREAMING, null));
        String waits = asked(build(live, -1, context));
        assertTrue(waits, waits.contains("ls") && !waits.contains("Which one?"));
        context.job = choice(step(AssistantJob.NONE, "ls", 7), 7, AssistantJob.State.RUNNING, "Vim");
        String chosen = asked(build(live, -1, context));
        assertTrue(chosen, chosen.endsWith("Which one? | > Vim"));

        AssistantJob stopped = choice(step(AssistantJob.NONE, "ls", 7), 7, AssistantJob.State.REFUSED, "");
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "set it up"), worked("I look.", AssistantMessage.STATE_STOPPED, stopped)), -1, new AssistantRows.Context());
        assertTrue(asked(rows), asked(rows).endsWith("] | Which one?"));
        assertTrue("the answer ends with it", rows.get(rows.size() - 1).asks && rows.get(rows.size() - 1).copyShare);
    }

    @Test
    public void anAnswerThatIsWrittenHasTheFilesItMade() {
        AssistantJob job = AssistantJob.NONE.with("write a.md", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.FILE, 0, false)
            .lastIn("/h/a.md").lastCounts(3, 0).lastBecame(AssistantJob.State.DONE, 0, "");
        List<AssistantRows.Row> rows = build(Arrays.asList(user(1, "go"), worked("Done.", AssistantMessage.STATE_COMPLETE, job)), -1, new AssistantRows.Context());
        assertEquals("{/h/a.md=3}", rows.get(rows.size() - 1).files.toString());
        AssistantRows.Context context = new AssistantRows.Context();
        context.generatingId = 2L;
        context.liveText = "Done.";
        context.job = job;
        rows = build(Arrays.asList(user(1, "go"), answer(2, "", AssistantMessage.STATE_STREAMING, null)), -1, context);
        for (AssistantRows.Row row : rows) assertTrue(row.files.isEmpty());
    }
}
