package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.DockAssistant;
import com.termux.app.controlbar.DockAssistant.State;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

/**
 * Whether an answer runs, asks or has ended, as the Dock, the list with its number and the notifications say it, and whether it
 * runs or asks as the page does, told of the same steps. {@link #anyOrderOfStepsIsToldRight} works out apart from them what
 * each is to say.
 */
@RunWith(RobolectricTestRunner.class)
public class AssistantStandingTest {
    private ConversationFakes.Runner engine;
    private AssistantApprovals approvals;
    private AssistantAnswers answers;
    private AssistantStatus dock;
    private AssistantInbox inbox;
    private Conversation page;
    private ConversationFakes.Store store;
    private final List<DockAssistant> heard = new ArrayList<>();
    private AssistantStatus.Listener window;
    private long now = 100_000L;
    /** How chats ended, as the store keeps it. */
    private final Map<Long, AssistantChatStore.End> ends = new TreeMap<>();
    /** What stands in the phone's shade: the questions by chat, and the line. */
    private final Map<Long, String> shadeAsks = new TreeMap<>();
    private String shadeLine = "";

    private Chat one, two;
    /** How many answers have begun. */
    private long begun;

    /** A chat, as the engine has it and as the user would tell it. */
    private static final class Chat {
        final long id;
        long message;
        /** When its answer began: the engine has the one that began first first. */
        long began;
        boolean runs, asks;
        /** The user said this to its question, and the engine has not gone on yet. */
        @Nullable AssistantApprovals.Answer said;
        int steps;
        /** The last step was refused. */
        boolean refused;
        /** The step at which the user said no; 0 for none. */
        int no;
        /** The step put off, by closing its card or in the list, and until when; 0 for none. */
        int later;
        long laterUntil;
        /** The question taken off the list; 0 for none. */
        int aside;

        Chat(long id) {
            this.id = id;
        }

        void begins(long message, long began) {
            this.message = message;
            this.began = began;
            runs = true;
            asks = refused = false;
            said = null;
            steps = no = later = aside = 0;
        }

        /** It waits for the user, who has not said anything yet. */
        boolean waits() {
            return runs && asks && said == null;
        }

        /** It has done nothing since the user's no. */
        boolean refused() {
            return no > 0 && steps <= no;
        }

        @Nullable
        AssistantJob job() {
            AssistantJob job = AssistantJob.NONE;
            for (int i = 1; i <= steps; i++) {
                job = job.with("step " + i, i < steps ? AssistantJob.State.DONE : asks ? AssistantJob.State.ASKING
                    : refused ? AssistantJob.State.REFUSED : AssistantJob.State.RUNNING, null, 0, false);
            }
            return runs ? job : null;
        }
    }

    @Before
    public void setUp() {
        ConversationFakes.Runner engine = this.engine = new ConversationFakes.Runner();
        approvals = new AssistantApprovals();
        answers = new AssistantAnswers(() -> engine, approvals, () -> now);
        dock = new AssistantStatus(answers);
        inbox = new AssistantInbox(answers, () -> now);
        ends.clear();
        shadeAsks.clear();
        shadeLine = "";
        heard.clear();
        store = new ConversationFakes.Store();
        one = new Chat(store.add("One"));
        two = new Chat(store.add("Two"));
        inbox.setEnds(new AssistantInbox.Ends() {
            @Override public void add(@NonNull AssistantChatStore.End end, @NonNull Runnable written) {
                ends.put(end.chatId, end);
                written.run();
            }

            @Override public void restore(@NonNull AssistantChatStore.End end, @NonNull Runnable written) {
                ends.putIfAbsent(end.chatId, end);
                written.run();
            }

            @Override public void remove(long chatId, @NonNull Runnable written) {
                ends.remove(chatId);
                written.run();
            }
        });
        inbox.setInFront(true);
        inbox.addListener(new AssistantNotices(inbox, new AssistantNotices.Shade() {
            @Override public void ask(long chatId, @NonNull String title, @NonNull AssistantJob.Step what, boolean quiet) { shadeAsks.put(chatId, what.command); }

            @Override public void takeBackAsk(long chatId) { shadeAsks.remove(chatId); }

            @Override public void work(int chats, long chatId, @NonNull String title) { shadeLine = "works " + chats + " " + chatId; }

            @Override public void ended(int chats, long chatId, @NonNull String title, boolean failed) { shadeLine = (failed ? "failed " : "ended ") + chats + " " + chatId; }

            @Override public void takeBackWork() { shadeLine = ""; }

            @Override public void clear() { }
        }, Runnable::run, chat -> "Chat " + chat));
        window = heard::add;
        dock.setListener(window);
        page = newPage();
    }

    @After
    public void tearDown() {
        dock.dropListener(window);
    }

    private Conversation newPage() {
        ConversationFakes.Queue work = new ConversationFakes.Queue();
        return new Conversation(store, engine, answers, new ConversationFakes.Memory(), () -> 4096, work, work, () -> now);
    }

    private DockAssistant.State dockSays() {
        return heard.get(heard.size() - 1).state;
    }

    /** The engine stands as the chats do, and nobody is told yet. */
    private void stands() {
        Chat first = byBeginning().get(0), second = byBeginning().get(1);
        if (first.runs) engine.answering(first.id, first.message);
        else engine.ends();
        engine.job = first.job();
        engine.alsoAnswering(second.runs ? second.id : -1L, second.message, second.job());
    }

    private List<Chat> byBeginning() {
        return one.began <= two.began ? Arrays.asList(one, two) : Arrays.asList(two, one);
    }

    private void tell(@NonNull Chat of) {
        stands();
        answers.onMessageChanged(of.id, of.message);
        answers.onChatsChanged();
    }

    private void ends(@NonNull Chat it, @NonNull String state) {
        it.runs = it.asks = false;
        stands();
        ended(it, it.message, state);
        tell(it);
    }

    private void ended(@NonNull Chat it, long message, @NonNull String state) {
        answers.onEnded(it.id, message, state, "How " + message + " ended.");
    }

    private void asks(@NonNull Chat it) {
        it.steps++;
        it.asks = true;
        it.refused = false;
        it.said = null;
        approvals.open(it.message, it.steps);
        tell(it);
    }

    /** The answer's thread hears the word, and goes on. */
    private void goesOn(@NonNull Chat it) {
        boolean yes = approvals.await(it.id, 0, it.message, () -> false);
        assertEquals(it.said != AssistantApprovals.Answer.REFUSE, yes);
        it.asks = false;
        it.refused = !yes;
        it.said = null;
        tell(it);
    }

    private String rows() {
        TreeSet<String> rows = new TreeSet<>();
        for (AssistantInbox.Row row : inbox.rows(new ArrayList<>(ends.values()))) {
            rows.add(row.chatId + (row.asked != null ? " asks " + row.asked.step : " " + row.end.state));
        }
        return rows.toString();
    }

    private void passes(long ms) {
        now += ms;
        ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS);
    }

    // ------------------------------------------------------------------------------- in any order

    /** What the Dock, the list, the shade and the page are to say, worked out from the chats and what the user did. */
    private final class Said {
        /** The chats that ended since the launcher was left, the last one last, each with how. */
        final Map<Long, String> away = new LinkedHashMap<>();
        /** The shade has its line: it comes once an answer has worked for a while. */
        boolean line;
        /** The question on the Dock's open card, by answer and step. */
        long card;
        int cardStep;
        boolean onPage, inFront = true;
        /** The chat the list takes for the one that is looked at. */
        long looksAt;
        /** The Dock's ends, the latest last, and whether they go by themselves. */
        final List<Long> dockEnds = new ArrayList<>();
        final Map<Long, State> dockEnd = new HashMap<>();
        boolean goes;
        final Map<Long, String> listEnds = new TreeMap<>();
        final Map<Long, Long> listLater = new HashMap<>();

        private boolean onCard(@NonNull Chat it) {
            return card == it.message && cardStep == it.steps;
        }

        private boolean isLater(@NonNull Chat it) {
            return it.later == it.steps && it.laterUntil > now;
        }

        /** The chat whose step, words and end the Dock shows. One whose question was put off is not. */
        @Nullable
        Chat shows(@Nullable Chat asks, @Nullable Chat works) {
            return asks != null && (!isLater(asks) || onCard(asks)) ? asks : works != null ? works : dockEnds.isEmpty() ? null : chat(dockEnds.get(dockEnds.size() - 1));
        }

        /** The chat whose question the Dock has: the one on its card, else the first that was not put off. */
        @Nullable
        Chat question() {
            List<Chat> ask = new ArrayList<>();
            for (Chat it : byBeginning()) if (it.waits()) ask.add(it);
            for (Chat it : ask) if (onCard(it)) return it;
            for (Chat it : ask) if (!isLater(it)) return it;
            return ask.isEmpty() ? null : ask.get(0);
        }

        @Nullable
        Chat dockWorks() {
            for (Chat it : byBeginning()) if (it.runs && !it.waits()) return it;
            return null;
        }

        boolean sees(@NonNull Chat it) {
            return inFront && looksAt == it.id;
        }

        void looks() {
            if (!inFront || looksAt <= 0L) return;
            listEnds.remove(looksAt);
            listLater.remove(looksAt);
        }

        void forgetDockEnds() {
            dockEnds.clear();
            dockEnd.clear();
            goes = false;
        }

        void ended(@NonNull Chat it, @NonNull String state) {
            ended(it, state, it.message);
        }

        void ended(@NonNull Chat it, @NonNull String state, long message) {
            boolean failed = AssistantMessage.STATE_ERROR.equals(state), done = AssistantMessage.STATE_COMPLETE.equals(state);
            dockEnds.remove(it.id);
            dockEnd.remove(it.id);
            if (failed || done) {
                dockEnds.add(it.id);
                dockEnd.put(it.id, failed ? State.FAILED : State.DONE);
            }
            goes = onPage && !dockEnds.isEmpty();
            // With the next one begun it is no news any more.
            if ((failed || done) && !sees(it) && !it.runs) {
                listEnds.put(it.id, state);
                listLater.remove(it.id);
                away.remove(it.id);
                if (!inFront) away.put(it.id, state);
            }
        }

        void check(@NonNull String how) {
            for (Chat it : byBeginning()) {
                if (it.runs) {
                    dockEnds.remove(it.id);
                    dockEnd.remove(it.id);
                    listEnds.remove(it.id);
                    listLater.remove(it.id);
                    away.remove(it.id);
                }
                if (!it.waits() || it.aside != it.steps) it.aside = 0;
            }
            if (card != 0L && !(one.waits() && onCard(one)) && !(two.waits() && onCard(two))) card = 0L;

            Chat asks = question(), works = dockWorks();
            boolean putOff = asks != null && isLater(asks) && !onCard(asks);
            State state = asks != null && !putOff ? State.ASKS : works != null ? State.WORKS
                : dockEnds.isEmpty() ? State.REST : dockEnd.get(dockEnds.get(dockEnds.size() - 1));
            assertEquals(how + " the Dock", state, dockSays());
            assertEquals(how + " the Dock's mark", putOff, heard.get(heard.size() - 1).waits);
            assertEquals(how + " the Dock's question", asks == null ? "" : asks.message + " " + asks.steps,
                dock.asked() == null ? "" : dock.asked().messageId + " " + dock.asked().step);
            assertEquals(how + " the card", card != 0L, dock.isCardOpen());
            long of = shows(asks, works) == null ? 0L : shows(asks, works).id;
            assertEquals(how + " where a tap leads", asks != null && state == State.REST ? asks.id : of, dock.chat());
            assertEquals(how + " what it does", of, dock.doing().chatId);
            Chat does = of == 0L ? null : chat(of);
            assertEquals(how + " its step", does == null || !does.runs || does.steps == 0 || does.refused() ? "" : "step " + does.steps,
                dock.doing().step == null ? "" : dock.doing().step.command);
            assertEquals(how + " how it ended", state == State.DONE ? "How " + chat(of).message + " ended." : "", dock.doing().ended);

            TreeSet<String> rows = new TreeSet<>(), shade = new TreeSet<>();
            List<Long> working = new ArrayList<>(), asking = new ArrayList<>();
            Map<Long, Conversation.Work> onChats = new TreeMap<>();
            int needs = 0;
            for (Chat it : byBeginning()) {
                if (!it.runs) {
                    if (listEnds.containsKey(it.id) && listLater.getOrDefault(it.id, 0L) <= now) rows.add(it.id + " " + listEnds.get(it.id));
                    continue;
                }
                (it.waits() ? asking : working).add(it.id);
                onChats.put(it.id, it.waits() ? Conversation.Work.ASKS : Conversation.Work.WORKS);
                if (it.waits()) assertEquals(how + " until when", isLater(it) ? it.laterUntil : 0L, answers.in(it.id).asked.laterMs);
                if (!it.waits() || isLater(it) || it.aside == it.steps) continue;
                rows.add(it.id + " asks " + it.steps);
                shade.add(it.id + " step " + it.steps);
                if (!sees(it)) needs++;
            }
            assertEquals(how + " the list", rows.toString(), rows());
            assertEquals(how + " the number", needs, inbox.needs());
            assertEquals(how + " who works", working, inbox.working());
            List<Long> strip = new ArrayList<>();
            for (AssistantAnswers.Asked each : inbox.asking()) strip.add(each.chatId);
            assertEquals(how + " who asks", asking, strip);
            TreeSet<String> stands = new TreeSet<>();
            for (Map.Entry<Long, String> each : shadeAsks.entrySet()) stands.add(each.getKey() + " " + each.getValue());
            assertEquals(how + " the shade", inFront ? "[]" : shade.toString(), stands.toString());
            if (inFront) line = false;
            // Just after the last work went the line stands a moment longer.
            if (!line || !working.isEmpty() || !away.isEmpty()) assertEquals(how + " the shade's line", !line ? "" : lineSays(working), shadeLine);

            assertEquals(how + " the chats", onChats, new TreeMap<>(page.work()));
            Conversation.Snapshot shown = page.snapshot();
            Chat open = page.openChatId() > 0L ? chat(page.openChatId()) : null;
            assertEquals(how + " the page writes", open != null && open.runs, shown.generatingHere);
            assertEquals(how + " the page's answer", open != null && open.runs ? open.message : 0L, shown.generatingId);
            assertEquals(how + " the page has heard the no", open != null && open.runs && open.refused(), shown.refused);
            assertEquals(how + " the page asks", open != null && open.runs && open.waits() ? open.message + " " + open.steps : "",
                shown.asked == null ? "" : shown.asked.messageId + " " + shown.asked.step);
        }

        @NonNull
        private String lineSays(@NonNull List<Long> working) {
            if (!working.isEmpty()) return "works " + working.size() + " " + working.get(0);
            if (away.isEmpty()) return "";
            long last = new ArrayList<>(away.keySet()).get(away.size() - 1);
            return (AssistantMessage.STATE_ERROR.equals(away.get(last)) ? "failed " : "ended ") + away.size() + " " + last;
        }

        /** A while goes by with no step. */
        void passes() {
            if (goes) forgetDockEnds();
            boolean works = false;
            for (Chat it : byBeginning()) works |= it.runs && !it.waits();
            line = !inFront && (works || line && !away.isEmpty());
        }
    }

    private Chat chat(long id) {
        return one.id == id ? one : two;
    }

    @Test
    public void anyOrderOfStepsIsToldRight() {
        Map<String, Integer> met = new TreeMap<>();
        for (int seed = 0; seed < 400; seed++) {
            if (seed > 0) {
                tearDown();
                // What was posted for the last ones goes with them.
                passes(AssistantAnswers.LATER_MS);
                setUp();
            }
            Said said = new Said();
            Random random = new Random(seed);
            StringBuilder how = new StringBuilder("seed " + seed + ":");
            long next = 100L;
            java.util.Set<Integer> built = new java.util.HashSet<>();
            for (int i = 0; i < 60; i++) {
                Chat it = random.nextBoolean() ? one : two;
                String step = "";
                switch (random.nextInt(18)) {
                    case 0:
                    case 1:
                        if (it.runs) break;
                        // Tried again it is the same message, and its steps count from one.
                        boolean again = it.message > 0L && random.nextInt(3) == 0;
                        it.begins(again ? it.message : next++, ++begun);
                        tell(it);
                        step = again ? "tries again" : "begins";
                        break;
                    case 2:
                        if (!it.runs || it.asks) break;
                        it.steps++;
                        it.refused = false;
                        tell(it);
                        step = "works";
                        break;
                    case 3:
                    case 4:
                        if (!it.runs || it.asks) break;
                        asks(it);
                        step = "asks";
                        break;
                    case 5:
                    case 6:
                    case 7:
                        if (!it.asks) break;
                        boolean first = it.said == null;
                        AssistantApprovals.Answer word = random.nextInt(3) == 0 ? AssistantApprovals.Answer.REFUSE : AssistantApprovals.Answer.RUN;
                        assertEquals(how.toString(), first, answers.answer(it.message, it.steps, word));
                        step = (first ? "" : "again ") + word;
                        if (!first) break;
                        it.said = word;
                        it.later = 0;
                        if (word == AssistantApprovals.Answer.REFUSE) it.no = it.steps;
                        break;
                    case 8:
                        if (it.said == null) break;
                        goesOn(it);
                        step = "goes on";
                        break;
                    case 9:
                        if (!it.runs) break;
                        String state = it.asks || random.nextInt(4) == 0 ? AssistantMessage.STATE_STOPPED
                            : random.nextInt(3) == 0 ? AssistantMessage.STATE_ERROR : AssistantMessage.STATE_COMPLETE;
                        ends(it, state);
                        said.ended(it, state);
                        step = state;
                        break;
                    case 16:
                        // The chat that started it is at work: it alone hears of the end.
                        if (!it.runs || it.asks) break;
                        it.runs = false;
                        tell(it);
                        step = "ends untold";
                        break;
                    case 17:
                        // What was sent to it meanwhile begins before its end is told.
                        if (!it.runs || it.asks) break;
                        long before = it.message;
                        boolean broke = random.nextBoolean();
                        it.begins(next++, ++begun);
                        stands();
                        ended(it, before, broke ? AssistantMessage.STATE_ERROR : AssistantMessage.STATE_COMPLETE);
                        said.ended(it, broke ? AssistantMessage.STATE_ERROR : AssistantMessage.STATE_COMPLETE, before);
                        tell(it);
                        step = "goes on with the next";
                        break;
                    case 10:
                        Chat of = said.question();
                        if (said.card == 0L && of == null) break;
                        if (said.card == 0L) {
                            dock.setCardOpen(true, false);
                            said.card = of.message;
                            said.cardStep = of.steps;
                            step = "card of " + of.id;
                        } else {
                            boolean later = random.nextBoolean();
                            dock.setCardOpen(false, later);
                            if (later && !said.isLater(of)) {
                                of.later = of.steps;
                                of.laterUntil = now + AssistantAnswers.LATER_MS;
                            }
                            said.card = 0L;
                            step = later ? "card later" : "card closed";
                        }
                        break;
                    case 11:
                        List<AssistantInbox.Row> rows = inbox.rows(new ArrayList<>(ends.values()));
                        if (rows.isEmpty()) break;
                        AssistantInbox.Row row = rows.get(random.nextInt(rows.size()));
                        boolean forGood = random.nextBoolean();
                        long until = now + 10_000L;
                        if (forGood) inbox.remove(row);
                        else inbox.later(row, until);
                        it = chat(row.chatId);
                        if (row.asked != null) {
                            if (forGood) it.aside = it.steps;
                            else {
                                it.later = it.steps;
                                it.laterUntil = until;
                            }
                        } else if (forGood) {
                            said.listEnds.remove(it.id);
                        } else {
                            said.listLater.put(it.id, until);
                        }
                        step = forGood ? "off the list" : "later in the list";
                        break;
                    case 12:
                        // As the page tells them: under the Chats card no chat is looked at.
                        said.onPage = true;
                        boolean chats = random.nextInt(4) == 0;
                        page.open(it.id);
                        dock.setOnPage(true);
                        inbox.setOnPage(chats ? 0L : it.id);
                        said.forgetDockEnds();
                        said.looksAt = chats ? 0L : it.id;
                        said.looks();
                        step = chats ? "page with the chats" : "page";
                        break;
                    case 13:
                        dock.setOnPage(false);
                        inbox.setOnPage(0L);
                        said.onPage = false;
                        said.looksAt = 0L;
                        step = "page left";
                        if (random.nextInt(3) > 0) break;
                        // The window is built again: what it showed is read anew, and the one before lets go of its own after that.
                        AssistantStatus.Listener gone = window;
                        window = now -> heard.add(now);
                        // It is told at once.
                        built.add(heard.size());
                        dock.setListener(window);
                        dock.dropListener(gone);
                        page = newPage();
                        step = "window built again";
                        break;
                    case 14:
                        said.inFront = !said.inFront;
                        inbox.setInFront(said.inFront);
                        said.away.clear();
                        said.looks();
                        step = said.inFront ? "in front" : "away";
                        break;
                    default:
                        passes(6_000L);
                        said.passes();
                        how.append(" 6 s,");
                        said.check(how.toString());
                        break;
                }
                if (step.isEmpty()) continue;
                how.append(' ').append(step).append(' ').append(it.id).append(',');
                met.merge(step.replaceAll(" \\d+", ""), 1, Integer::sum);
                if (one.asks && two.asks) met.merge("both ask", 1, Integer::sum);
                if (one.said != null && two.said != null) met.merge("both answered", 1, Integer::sum);
                said.check(how.toString());
            }
            for (int i = 1; i < heard.size(); i++) assertFalse(how + " says it twice", heard.get(i).equals(heard.get(i - 1)) && !built.contains(i));
        }
        for (String each : Arrays.asList("both ask", "both answered", "REFUSE", "card later", "later in the list", "window built again", "tries again", "ends untold", "goes on with the next", "again RUN", "goes on")) {
            assertTrue(each + " was met: " + met, met.getOrDefault(each, 0) > 20);
        }
    }

    // ------------------------------------------------------------------------- what the places once said each their own way

    @Test
    public void twoQuestionsAnsweredAtOnceAreBothAnswered() {
        one.begins(30L, 1);
        two.begins(50L, 2);
        asks(one);
        asks(two);
        assertTrue(answers.answer(30L, 1, AssistantApprovals.Answer.RUN));
        assertEquals("the other chat's", 50L, dock.asked().messageId);
        assertTrue(answers.answer(50L, 1, AssistantApprovals.Answer.RUN));
        assertEquals(State.WORKS, dockSays());
        assertEquals(0, inbox.needs());
        assertEquals(Arrays.asList(one.id, two.id), inbox.working());
    }

    /** A command that was let run may have the browser ask, on the command's own step. */
    @Test
    public void aSecondQuestionOfTheSameStepIsAsked() {
        one.begins(30L, 1);
        asks(one);
        answers.answer(30L, 1, AssistantApprovals.Answer.RUN);
        one.said = AssistantApprovals.Answer.RUN;
        goesOn(one);
        assertEquals(State.WORKS, dockSays());
        one.steps--;
        asks(one);
        assertEquals(State.ASKS, dockSays());
        assertEquals(1, inbox.needs());
        assertTrue(answers.answer(30L, 1, AssistantApprovals.Answer.RUN));
    }

    @Test
    public void olderNewsThatComesBeforeTheEndChangesNothing() {
        one.begins(30L, 1);
        two.begins(50L, 2);
        one.steps = two.steps = 1;
        tell(one);
        one.runs = false;
        engine.ending.add(one.id);
        tell(one);
        assertEquals(State.WORKS, dockSays());
        assertEquals("in its place", one.id, dock.doing().chatId);
        assertEquals(Arrays.asList(one.id, two.id), inbox.working());
        two.runs = false;
        tell(two);
        engine.ending.clear();
        ends(one, AssistantMessage.STATE_COMPLETE);
        List<State> said = new ArrayList<>();
        for (DockAssistant each : heard) said.add(each.state);
        assertEquals(Arrays.asList(State.REST, State.WORKS, State.DONE), said);
    }

    @Test
    public void withAQuestionPutOffTheDockSpeaksOfTheChatThatWorks() {
        one.begins(30L, 1);
        asks(one);
        dock.setCardOpen(true, false);
        dock.setCardOpen(false, true);
        two.begins(50L, 2);
        two.steps = 2;
        tell(two);
        assertEquals(State.WORKS, dockSays());
        assertEquals("step 2", dock.doing().step.command);
        assertEquals(two.id, dock.doing().chatId);
        assertEquals("a tap leads to what is shown", two.id, dock.chat());
        dock.stop();
        assertEquals("what is shown is stopped", Arrays.asList("stop " + two.id), engine.calls);
        ends(two, AssistantMessage.STATE_COMPLETE);
        assertEquals(State.DONE, dockSays());
        assertEquals("How 50 ended.", dock.doing().ended);
        assertEquals(two.id, dock.chat());
        dock.forgetEnd();
        assertEquals("at rest a tap leads to the question", one.id, dock.chat());
    }

    @Test
    public void whatIsPutOffInTheListTheDockDoesNotAskUntilThen() {
        one.begins(30L, 1);
        asks(one);
        inbox.later(inbox.rows(Collections.emptyList()).get(0), now + 10_000L);
        assertEquals(State.REST, dockSays());
        assertTrue("it is marked", heard.get(heard.size() - 1).waits);
        assertEquals("a tap leads to it", one.id, dock.chat());
        passes(10_000L);
        assertEquals(State.ASKS, dockSays());
        assertEquals("[" + one.id + " asks 1]", rows());
    }

    @Test
    public void aCardClosedWithNoAnswerPutsItOffInTheListForAnHourOrUntilTheTimePickedThere() {
        one.begins(30L, 1);
        asks(one);
        dock.setCardOpen(true, false);
        dock.setCardOpen(false, true);
        assertEquals("[]", rows());
        assertEquals(0, inbox.needs());
        passes(AssistantAnswers.LATER_MS - 1L);
        assertEquals("[]", rows());
        passes(1L);
        assertEquals(1, inbox.needs());
        long tomorrow = now + 20L * AssistantAnswers.LATER_MS;
        inbox.later(inbox.rows(Collections.emptyList()).get(0), tomorrow);
        dock.setCardOpen(true, false);
        assertEquals("it stands in its card", State.ASKS, dockSays());
        dock.setCardOpen(false, true);
        assertEquals("looked at, it still waits until then", tomorrow, answers.in(one.id).asked.laterMs);
        assertEquals(State.REST, dockSays());
    }

    /** Android's own clock for what is posted stands still while the phone sleeps. */
    @Test
    public void afterASleepPastItsTimeItAsksAsTheUserComesBack() {
        one.begins(30L, 1);
        asks(one);
        inbox.later(inbox.rows(Collections.emptyList()).get(0), now + 10_000L);
        inbox.setInFront(false);
        now += 60_000L;
        assertEquals(State.REST, dockSays());
        inbox.setInFront(true);
        assertEquals(State.ASKS, dockSays());
        assertEquals(1, inbox.needs());
    }

    @Test
    public void anEndNobodySawIsNoNewsOnceTheChatHasGoneOn() {
        one.begins(30L, 1);
        tell(one);
        inbox.setInFront(false);
        ends(one, AssistantMessage.STATE_COMPLETE);
        assertEquals(1, inbox.endedAway().size());
        one.begins(31L, 3);
        tell(one);
        ends(one, AssistantMessage.STATE_STOPPED);
        assertEquals("[]", rows());
        assertEquals(Collections.emptyList(), inbox.endedAway());
        assertEquals(State.REST, dockSays());
    }
}
