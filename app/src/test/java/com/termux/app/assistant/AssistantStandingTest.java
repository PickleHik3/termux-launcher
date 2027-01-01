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
        /** The step at which the user said no where the Dock hears of it; 0 for none. */
        int no;
        /** The step put off on the Dock's card; 0 for none. */
        int later;
        /** The question put aside in the list, and until when. */
        int aside;
        long asideUntil;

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

        boolean rests() {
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
        dock = new AssistantStatus(() -> engine, approvals);
        inbox = new AssistantInbox(() -> engine, () -> now);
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
        return new Conversation(store, engine, new ConversationFakes.Memory(), () -> 4096, work, work, () -> now);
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
        dock.onMessageChanged(of.id, of.message);
        inbox.onMessageChanged(of.id, of.message);
        dock.onChatsChanged();
        inbox.onChatsChanged();
    }

    private void ends(@NonNull Chat it, @NonNull String state) {
        it.runs = it.asks = false;
        stands();
        ended(it, it.message, state);
        tell(it);
    }

    private void ended(@NonNull Chat it, long message, @NonNull String state) {
        dock.onEnded(it.id, message, state, "How " + message + " ended.");
        inbox.onEnded(it.id, message, state, "How " + message + " ended.");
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
        /** The answer and the step the user said a word on last, where the Dock hears of it. Of two at once it forgets one (issue 564, A). */
        long answered;
        int answeredStep;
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

        private boolean dockAsks(@NonNull Chat it) {
            return it.runs && it.asks && !(answered == it.message && answeredStep == it.steps);
        }

        private boolean onCard(@NonNull Chat it) {
            return card == it.message && cardStep == it.steps;
        }

        /** The chat whose step, words and end the Dock shows. With a question put off it is that one's, whoever works (issue 564, L). */
        @Nullable
        Chat shows(@Nullable Chat asks, @Nullable Chat works) {
            return asks != null ? asks : works != null ? works : dockEnds.isEmpty() ? null : chat(dockEnds.get(dockEnds.size() - 1));
        }

        /** The chat whose question the Dock has: the one on its card, else the first that was not put off. */
        @Nullable
        Chat question() {
            List<Chat> ask = new ArrayList<>();
            for (Chat it : byBeginning()) if (dockAsks(it)) ask.add(it);
            for (Chat it : ask) if (onCard(it)) return it;
            for (Chat it : ask) if (it.later != it.steps) return it;
            return ask.isEmpty() ? null : ask.get(0);
        }

        @Nullable
        Chat dockWorks() {
            for (Chat it : byBeginning()) if (it.runs && !dockAsks(it) && !it.rests()) return it;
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
            ended(it, state, it.message, it.rests());
        }

        /** {@code rests}: after a no it did no more. */
        void ended(@NonNull Chat it, @NonNull String state, long message, boolean rests) {
            boolean failed = AssistantMessage.STATE_ERROR.equals(state), done = AssistantMessage.STATE_COMPLETE.equals(state);
            dockEnds.remove(it.id);
            dockEnd.remove(it.id);
            if (failed || done && !rests) {
                dockEnds.add(it.id);
                dockEnd.put(it.id, failed ? State.FAILED : State.DONE);
            }
            goes = onPage && !dockEnds.isEmpty();
            if (answered == message) answered = 0L;
            // One that was stopped leaves in the list, and in the shade, how the chat ended before (issue 564, D).
            if ((failed || done) && !sees(it)) {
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
                }
                if (!it.runs || !it.asks || it.aside != it.steps || it.asideUntil <= now) it.aside = 0;
            }
            if (card != 0L && !(dockAsks(one) && onCard(one)) && !(dockAsks(two) && onCard(two))) card = 0L;

            Chat asks = question(), works = dockWorks();
            boolean putOff = asks != null && asks.later == asks.steps;
            State state = asks != null && !putOff ? State.ASKS : works != null ? State.WORKS
                : dockEnds.isEmpty() ? State.REST : dockEnd.get(dockEnds.get(dockEnds.size() - 1));
            assertEquals(how + " the Dock", state, dockSays());
            assertEquals(how + " the Dock's mark", putOff, heard.get(heard.size() - 1).waits);
            assertEquals(how + " the Dock's question", asks == null ? "" : asks.message + " " + asks.steps,
                dock.asked() == null ? "" : dock.asked().messageId + " " + dock.asked().step);
            assertEquals(how + " the card", card != 0L, dock.isCardOpen());
            long of = shows(asks, works) == null ? 0L : shows(asks, works).id;
            assertEquals(how + " the Dock's chat", of, dock.chat());
            assertEquals(how + " what it does", state == State.REST ? 0L : of, dock.doing().chatId);
            assertEquals(how + " how it ended", state == State.DONE && asks == null ? "How " + chat(of).message + " ended." : "", dock.doing().ended);

            TreeSet<String> rows = new TreeSet<>(), shade = new TreeSet<>();
            List<Long> working = new ArrayList<>(), asking = new ArrayList<>();
            Map<Long, Conversation.Work> onChats = new TreeMap<>();
            int needs = 0;
            for (Chat it : byBeginning()) {
                if (!it.runs) {
                    if (listEnds.containsKey(it.id) && listLater.getOrDefault(it.id, 0L) <= now) rows.add(it.id + " " + listEnds.get(it.id));
                    continue;
                }
                (it.asks ? asking : working).add(it.id);
                onChats.put(it.id, it.asks ? Conversation.Work.ASKS : Conversation.Work.WORKS);
                if (!it.asks || it.aside == it.steps) continue;
                rows.add(it.id + " asks " + it.steps);
                shade.add(it.id + " step " + it.steps);
                if (!sees(it)) needs++;
            }
            assertEquals(how + " the list", rows.toString(), rows());
            assertEquals(how + " the number", needs, inbox.needs());
            assertEquals(how + " who works", working, inbox.working());
            List<Long> strip = new ArrayList<>();
            for (AssistantStatus.Asked each : inbox.asking()) strip.add(each.chatId);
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
            assertEquals(how + " the page asks", open != null && open.runs && open.asks, shown.job != null && shown.job.asks());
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
            for (Chat it : byBeginning()) works |= it.runs && !it.asks;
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
                passes(60_000L);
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
                        boolean strip = random.nextInt(4) == 0, first = it.said == null;
                        AssistantApprovals.Answer word = random.nextInt(3) == 0 ? AssistantApprovals.Answer.REFUSE : AssistantApprovals.Answer.RUN;
                        assertEquals(how.toString(), first, strip ? approvals.answer(it.message, it.steps, word) : dock.answer(it.message, it.steps, word));
                        step = (strip ? "strip " : "") + (first ? "" : "again ") + word;
                        if (!first) break;
                        it.said = word;
                        // The Dock does not hear of that one (issue 564, C).
                        if (strip) break;
                        said.answered = it.message;
                        said.answeredStep = it.steps;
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
                        // The next one is another.
                        it.message = 0L;
                        step = "ends untold";
                        break;
                    case 17:
                        // What was sent to it meanwhile begins before its end is told.
                        if (!it.runs || it.asks) break;
                        long before = it.message;
                        boolean rested = it.rests(), broke = random.nextBoolean();
                        it.begins(next++, ++begun);
                        stands();
                        ended(it, before, broke ? AssistantMessage.STATE_ERROR : AssistantMessage.STATE_COMPLETE);
                        said.ended(it, broke ? AssistantMessage.STATE_ERROR : AssistantMessage.STATE_COMPLETE, before, rested);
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
                            of.later = 0;
                            step = "card of " + of.id;
                        } else {
                            boolean later = random.nextBoolean();
                            dock.setCardOpen(false, later);
                            if (later) of.later = of.steps;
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
                            it.aside = it.steps;
                            it.asideUntil = forGood ? Long.MAX_VALUE : until;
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
        for (String each : Arrays.asList("both ask", "both answered", "strip REFUSE", "card later", "later in the list", "window built again", "tries again", "ends untold", "goes on with the next", "again RUN", "goes on")) {
            assertTrue(each + " was met: " + met, met.getOrDefault(each, 0) > 20);
        }
    }

    // ------------------------------------------------------------------------- as it is today

    /** Issue 564, A: of two words said at once the Dock remembers the last. */
    @Test
    public void ofTwoQuestionsAnsweredAtOnceTheFirstIsAskedAgain() {
        one.begins(30L, 1);
        two.begins(50L, 2);
        asks(one);
        asks(two);
        assertTrue(dock.answer(30L, 1, AssistantApprovals.Answer.RUN));
        assertEquals("the other chat's", 50L, dock.asked().messageId);
        assertTrue(dock.answer(50L, 1, AssistantApprovals.Answer.RUN));
        assertEquals(State.ASKS, dockSays());
        assertEquals(30L, dock.asked().messageId);
        assertFalse("and takes no word", dock.answer(30L, 1, AssistantApprovals.Answer.RUN));
    }

    /** Issue 564, B: between its end in the engine and the word of it the Dock rests. */
    @Test
    public void olderNewsThatComesBeforeTheEndRestsTheDock() {
        one.begins(30L, 1);
        tell(one);
        one.runs = false;
        tell(one);
        ends(one, AssistantMessage.STATE_COMPLETE);
        List<State> said = new ArrayList<>();
        for (DockAssistant each : heard) said.add(each.state);
        assertEquals(Arrays.asList(State.REST, State.WORKS, State.REST, State.DONE), said);
    }

    /** Issue 564, C: a no over another app is none for the Dock. */
    @Test
    public void aNoOnTheStripLeavesTheDockAtWork() {
        for (boolean strip : new boolean[] {false, true}) {
            one.begins(strip ? 31L : 30L, 1);
            asks(one);
            assertTrue(strip ? approvals.answer(one.message, 1, AssistantApprovals.Answer.REFUSE) : dock.answer(one.message, 1, AssistantApprovals.Answer.REFUSE));
            one.said = AssistantApprovals.Answer.REFUSE;
            goesOn(one);
            assertEquals(strip ? State.WORKS : State.REST, dockSays());
            ends(one, AssistantMessage.STATE_COMPLETE);
            assertEquals(strip ? State.DONE : State.REST, dockSays());
        }
    }

    /** Issue 564, L: a question put off in one chat has the Dock say, and stop, that chat where another works or has ended. */
    @Test
    public void withAQuestionPutOffTheDockSpeaksOfItsChatWhereAnotherWorks() {
        one.begins(30L, 1);
        asks(one);
        dock.setCardOpen(true, false);
        dock.setCardOpen(false, true);
        two.begins(50L, 2);
        two.steps = 2;
        tell(two);
        assertEquals(State.WORKS, dockSays());
        assertEquals("step 1", dock.doing().step.command);
        dock.stop();
        assertEquals(Collections.singletonList("stop " + one.id), engine.calls);
        engine.calls.clear();
        ends(two, AssistantMessage.STATE_COMPLETE);
        assertEquals(State.DONE, dockSays());
        assertEquals("", dock.doing().ended);
    }

    /** Issue 564, D: the list has the end before the one that was stopped. */
    @Test
    public void anEndNobodySawIsBackOnceTheNextAnswerWasStopped() {
        one.begins(30L, 1);
        tell(one);
        ends(one, AssistantMessage.STATE_COMPLETE);
        one.begins(31L, 3);
        tell(one);
        assertEquals("[]", rows());
        ends(one, AssistantMessage.STATE_STOPPED);
        assertEquals(Collections.singletonList(one.id + " complete").toString(), rows());
        assertEquals(State.REST, dockSays());
    }
}
