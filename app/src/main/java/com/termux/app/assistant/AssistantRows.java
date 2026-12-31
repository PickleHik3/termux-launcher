package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * What the thread shows, worked out from the stored messages and the engine's state (sheet 01):
 * your messages, answers with their actions, the "Working on it" line, the question waiting for the
 * model, error rows, and the divider where the model stops seeing the chat. Pure: no views, so the
 * states are tested here and the adapter only draws a row.
 */
public final class AssistantRows {

    public enum Type { USER, ANSWER, WAITING, ERROR, CUTOFF, CARD, JOB, MISSED, QUEUED, TERMINAL, DAY }

    /** Why an answer failed, as the row words it. */
    public enum ErrorKind {
        MODEL_STOPPED, TIMEOUT, EMPTY, OTHER, NOT_LOADED, NOT_DOWNLOADED, MEMORY,
        SERVER_BUSY, FREE_LIMIT, MODEL_GONE, KEY_REFUSED, SAID, AGENT, OFFLINE
    }

    /** The one action an error row offers beside the standard ones. */
    public enum ErrorAction { TRY_AGAIN, CHOOSE_MODEL }

    public static final class Row {
        @NonNull public final Type type;
        /** The message the row is for; 0 for a held question or the divider. */
        public final long messageId;
        @NonNull public final String text;
        /** The answer is still arriving: no actions, and it is the engine's live text. */
        public final boolean streaming;
        /** The "Stopped" mark sits at the start of the actions. */
        public final boolean stopped;
        /** Copy and Share are offered (the answer has text). */
        public final boolean copyShare;
        /** Try again is offered: only under the newest answer. */
        public final boolean retry;
        @Nullable public final ErrorKind error;
        /** An error row offers "Use Gemma E2B" (memory, E2B on the phone). */
        public final boolean offerE2b;
        @NonNull public final String key;
        /** The answer's speed numbers; {@code durationMs} 0 for none, {@code tokens} -1 for no count. */
        public final long durationMs;
        public final long ttftMs;
        public final int tokens;
        /** What the model thought, "" for none; how long it thought (-1 while it does); still thinking, no answer yet. */
        @NonNull public final String thinking;
        public final long thinkingMs;
        public final boolean thinkingLive;
        /** All the answer's words, in order, where {@link #text} is only those between two steps. */
        @NonNull public String copies;
        /** It goes on with the answer the row above is of. */
        public boolean goesOn;
        /** The terminal stands under it, in the same card. */
        public boolean opensUnder;
        /** It is the first, or the last, of the bubbles and cards that stand close together as one answer. */
        public boolean starts, ends;
        /** By this it is found again when the list is made anew: for what the user said its place among that. */
        @NonNull public String piece = "";
        /** The answer it is a part of; null for one that is all of it. */
        @Nullable private Row whole;
        /** A JOB row's commands, and whether they still go on. */
        @Nullable public AssistantJob job;
        public boolean jobLive;
        /** Which step of the answer its first is, from 0. */
        int jobFrom;
        /** A JOB row's lines, how much of them stands, and which. */
        @Nullable AssistantWork did;
        @NonNull AssistantWork.Shows shows = AssistantWork.Shows.ALL;
        @NonNull boolean[] stands = new boolean[0];
        /** The terminal takes what the newest step prints; a tap on a step opens the page's window; the shell can go to a Workspace. */
        public boolean jobTaken, jobShows, jobOpens;
        /** What the agents that got work in its steps do now, by step; none for one that has ended. */
        @NonNull public java.util.Map<Integer, Conversation.Work> work = Collections.emptyMap();
        /** What {@link AssistantJob#files} the answer has, once it is written; its last row shows those it made. */
        @NonNull java.util.Map<String, Integer> files = Collections.emptyMap();
        /** A USER row the user tapped as the answer to a choice: they said it, but asked nothing. */
        boolean picked;
        /** An ANSWER row that is what the user was to choose; what they said to it comes next, if they did. It stands apart, with that. */
        boolean asks;
        /** The pictures a USER or QUEUED row was sent with, by their paths. */
        @NonNull public List<String> pictures = Collections.emptyList();
        /** The Workspace it worked in, by name, while that is open. */
        @Nullable public String jobGoesTo;
        /** The pane there, 0 for the newest. */
        public int jobGoesToPane;
        /** A MISSED row's apps, or what the launcher asks or offers there; {@link #retry}: it can still be answered. */
        @Nullable public AssistantMissed missed;
        /** A CARD row's card: the settings changes or links the answer is. */
        @Nullable public SettingsCard card;
        /** What a WAITING row waits for; {@link #text} is the title of the chat it names. */
        @Nullable public Conversation.Waits waits;
        /** What the card looked like when the row was built, so a later state change reads as a change. */
        @NonNull private String cardSignature = "";

        Row(@NonNull Type type, long messageId, @NonNull String text, boolean streaming, boolean stopped,
            boolean copyShare, boolean retry, @Nullable ErrorKind error, boolean offerE2b, @NonNull String key) {
            this(type, messageId, text, streaming, stopped, copyShare, retry, error, offerE2b, key, 0L, 0L, -1);
        }

        Row(@NonNull Type type, long messageId, @NonNull String text, boolean streaming, boolean stopped,
            boolean copyShare, boolean retry, @Nullable ErrorKind error, boolean offerE2b, @NonNull String key,
            long durationMs, long ttftMs, int tokens) {
            this(type, messageId, text, streaming, stopped, copyShare, retry, error, offerE2b, key,
                durationMs, ttftMs, tokens, "", -1L, false);
        }

        Row(@NonNull Type type, long messageId, @NonNull String text, boolean streaming, boolean stopped,
            boolean copyShare, boolean retry, @Nullable ErrorKind error, boolean offerE2b, @NonNull String key,
            long durationMs, long ttftMs, int tokens, @NonNull String thinking, long thinkingMs,
            boolean thinkingLive) {
            this.thinking = thinking;
            this.thinkingMs = thinkingMs;
            this.thinkingLive = thinkingLive;
            this.durationMs = durationMs;
            this.ttftMs = ttftMs;
            this.tokens = tokens;
            this.type = type;
            this.messageId = messageId;
            this.text = text;
            this.copies = text;
            this.streaming = streaming;
            this.stopped = stopped;
            this.copyShare = copyShare;
            this.retry = retry;
            this.error = error;
            this.offerE2b = offerE2b;
            this.key = key;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Row)) return false;
            Row r = (Row) o;
            return type == r.type && messageId == r.messageId && text.equals(r.text)
                && streaming == r.streaming && stopped == r.stopped && copyShare == r.copyShare
                && retry == r.retry && error == r.error && offerE2b == r.offerE2b && key.equals(r.key)
                && durationMs == r.durationMs && ttftMs == r.ttftMs && tokens == r.tokens
                && thinking.equals(r.thinking) && thinkingMs == r.thinkingMs && thinkingLive == r.thinkingLive
                && cardSignature.equals(r.cardSignature) && pictures.equals(r.pictures)
                && starts == r.starts && ends == r.ends && opensUnder == r.opensUnder && files.equals(r.files);
        }

        /** Its last step waits for the user's word, which the field asks for. */
        boolean asks() {
            return jobLive && job != null && job.asks();
        }

        /** What an answer changed, or offers to change. */
        @NonNull
        static Row ofCard(long messageId, @NonNull String text, @NonNull SettingsCard card, @NonNull String key) {
            Row row = new Row(Type.CARD, messageId, text, false, false, false, false, null, false, key);
            row.card = card;
            row.cardSignature = card.signature();
            return row;
        }

        /**
         * Steps {@code from} to {@code to} of {@code whole} as the card {@code did}. {@code said}: the answer's row, which has what
         * it thought; {@code live}: it is what the answer is at; {@code number}: which card of the answer it is, from 0.
         */
        @NonNull
        private static Row ofWork(long messageId, @NonNull AssistantJob whole, int from, int to, @NonNull AssistantWork did, @Nullable Row said,
                                  boolean live, int number, @NonNull AssistantWork.Shows usually, @NonNull Context context) {
            boolean newest = to == whole.steps.size();
            Row row = new Row(Type.JOB, messageId, "", live, false, false, false, null, false, "j" + messageId + (number == 0 ? "" : "." + number),
                0L, 0L, -1, said == null ? "" : said.thinking, said == null ? -1L : said.thinkingMs, false);
            row.job = did.job;
            row.did = did;
            row.jobFrom = from;
            row.jobLive = live;
            row.jobTaken = live && context.terminalTakes;
            row.jobShows = live && context.terminalShows;
            AssistantJob.Step last = did.job.last();
            boolean elsewhere = live && last != null && last.workspace != null;
            // The one terminal and each Workspace are gone to from the last steps that were taken there.
            row.jobOpens = context.terminalOpens && !elsewhere && newest;
            AssistantJob.Step away = live && !elsewhere ? null : did.job.away();
            for (int i = to; away != null && i < whole.steps.size(); i++) {
                AssistantJob.Step later = whole.steps.get(i);
                if (away.workspace.equals(later.workspace) && away.pane == later.pane) away = null;
            }
            row.jobGoesToPane = away == null ? 0 : away.pane;
            row.jobGoesTo = away != null && context.stillThere.test(away.pane, away.workspace) ? away.workspace : null;
            row.work = work(whole, from, to, context.work);
            Boolean opened = context.opened.get(row.key);
            row.shows = !did.hasTitle() ? AssistantWork.Shows.ALL : opened != null ? opened ? AssistantWork.Shows.ALL : AssistantWork.Shows.TITLE
                : context.unfolded.contains(messageId) ? AssistantWork.Shows.NEWEST : usually;
            row.stands = did.standing(row.shows, row.work);
            // What a terminal takes is no part of the row: that stays as it is while a finger is on it.
            row.cardSignature = did.job.signature(!row.jobTaken) + " " + did.lines.size() + " " + live + " " + row.jobTaken + " " + row.jobOpens
                + " " + row.jobShows + " " + row.jobGoesTo + " " + row.shows + " " + row.work;
            return row;
        }

        /** Whether some of its lines do not stand. */
        boolean hides() {
            for (boolean stands : stands) if (!stands) return true;
            return false;
        }

        /** Whether what the answer thought is a line of a card that does not show it now. */
        boolean foldsThoughts() {
            for (int i = 0; did != null && i < stands.length; i++) if (did.lines.get(i).isThought()) return !stands[i];
            return false;
        }

        /** How many of its lines stand. */
        int standing() {
            int n = 0;
            for (boolean stands : stands) if (stands) n++;
            return n;
        }

        /** What the agents that steps {@code from} to {@code to} are about do now, each at the last step of them all that gave it work. */
        @NonNull
        private static java.util.Map<Integer, Conversation.Work> work(@NonNull AssistantJob job, int from, int to, @NonNull java.util.Map<Long, Conversation.Work> all) {
            java.util.Map<Integer, Conversation.Work> out = new java.util.TreeMap<>();
            java.util.Set<Long> had = new java.util.HashSet<>();
            for (int i = job.steps.size() - 1; i >= 0; i--) {
                AssistantJob.Step step = job.steps.get(i);
                Conversation.Work work = step.chat > 0L && step.changes() && had.add(step.chat) ? all.get(step.chat) : null;
                if (work != null && i >= from && i < to) out.put(i - from, work);
            }
            return out;
        }

        @NonNull
        static Row ofWaiting(long messageId, @NonNull Context context) {
            Conversation.Waits waits = context.waits == null ? Conversation.Waits.FOR_MODEL : context.waits;
            Row row = new Row(Type.WAITING, messageId, context.waitsTitle, false, false, false, false, null, false, "q" + messageId);
            row.waits = waits;
            row.cardSignature = waits.what + " " + waits.chatId;
            return row;
        }

        @NonNull
        static Row ofMissed(long messageId, @NonNull AssistantMissed missed, @NonNull String text, boolean live, boolean newest) {
            Row row = new Row(Type.MISSED, messageId, missed.kind == AssistantMissed.Kind.ASKS ? text : "", live, false, false,
                newest, null, false, "m" + messageId);
            row.missed = missed;
            row.cardSignature = missed.toJson();
            return row;
        }

        /** Whether something can be done with the answer at its end, or is said there. */
        boolean hasActions() {
            return !streaming && (stopped || copyShare || retry || durationMs > 0L);
        }

        /** The part of an answer's row that has {@code words}: the first has the thinking, the last what can be done with the answer. */
        @NonNull
        private Row part(@NonNull String words, @NonNull String key, boolean first, boolean last) {
            Row row = new Row(type, messageId, words, streaming, last && stopped, last && copyShare, last && retry, error, offerE2b, key,
                last ? durationMs : 0L, ttftMs, tokens, first ? thinking : "", thinkingMs, first && thinkingLive);
            row.copies = text;
            row.whole = this;
            row.files = files;
            return row;
        }

        /** The same row with the model's thinking on it. */
        @NonNull
        Row withThinking(@NonNull String thinking, long thinkingMs, boolean thinkingLive) {
            return new Row(type, messageId, text, streaming, stopped, copyShare, retry, error, offerE2b, key,
                durationMs, ttftMs, tokens, thinking, thinkingMs, thinkingLive);
        }

        public boolean hasThinking() {
            return !thinking.isEmpty();
        }

        /** It thought and said nothing: that it did is all there is of it. */
        boolean hasOnlyThoughts() {
            return hasThinking() && text.isEmpty() && !streaming;
        }

        /** The answer it is of, with all of its words and how it went. */
        @NonNull
        Row whole() {
            return whole == null ? this : whole;
        }

        @Override
        public int hashCode() {
            return Objects.hash(key, text);
        }

        @Override
        public String toString() {
            return type + "(" + key + ")";
        }
    }

    /** The engine and model facts a build reads. */
    public static final class Context {
        /** The answer being written, or 0. */
        public long generatingId;
        /** The engine's text for that answer right now, or null. */
        @Nullable public String liveText;
        /** Questions just handed to the engine that the store does not hold yet, oldest first. */
        @NonNull public List<String> sending = Collections.emptyList();
        /** Sent into the answer being written, and not with its model yet, oldest first. */
        @NonNull public List<AssistantEngine.Sent> queued = Collections.emptyList();
        /** What was sent into an answer and is with its model, by answer. */
        @NonNull java.util.Map<Long, List<AssistantEngine.Steered>> steered = Collections.emptyMap();
        /** The answer whose failure or question stands in the field, which has no row then; 0 for none. */
        public long saidInField;
        /** Gemma E2B is on the phone and the chat model is not it: memory errors offer it. */
        public boolean offerE2b;
        /** What the answer being written thought so far; "" for what the store has of it. */
        @NonNull public String liveThinking = "";
        /** The answers whose thinking is seen. */
        @NonNull public java.util.Set<Long> thoughts = Collections.emptySet();
        /** What the running answer has done in the terminal; null for nothing. */
        @Nullable public AssistantJob job;
        /** As {@link Row#jobTaken}, {@link Row#jobShows} and {@link Row#jobOpens}. */
        public boolean terminalTakes, terminalShows, terminalOpens;
        /** The answer the open terminal stands in, 0 for none. */
        public long terminalAt;
        /** Whether a pane the chat worked in is still there, by its number (0: the Workspace set up last) and name. */
        @NonNull public java.util.function.BiPredicate<Integer, String> stillThere = (pane, name) -> false;
        /** What the chat's waiting questions wait for, null for the model; and the title of the chat it names. */
        @Nullable Conversation.Waits waits;
        @NonNull String waitsTitle = "";
        /** The model that reads what a command prints. */
        @NonNull public String modelName = "";
        /** The chats at work. */
        @NonNull java.util.Map<Long, Conversation.Work> work = Collections.emptyMap();
        /** The answers whose work stays open as it was while they were written. */
        @NonNull public java.util.Set<Long> unfolded = Collections.emptySet();
        /** The cards of work the user opened, or folded, by the keys of their rows. */
        @NonNull java.util.Map<String, Boolean> opened = Collections.emptyMap();
        /** The summary the running answer is, with the lines that have come; null for any other answer. */
        @Nullable public AssistantMissed missed;
        /** What the day of a time is called, and what today is; a chat that is all of today says nothing of days. */
        @NonNull public java.util.function.LongFunction<String> day = ms -> "";
        @NonNull public String today = "";
        /** The settings cards of this process's answers, by message; null for none. */
        @Nullable public java.util.Map<Long, SettingsCard> cards;
    }

    private AssistantRows() {
    }

    /**
     * @param cutIndex the index of the first message the model sees when older ones are left out;
     *     -1 for none ({@link #cutIndex})
     */
    @NonNull
    public static List<Row> build(@NonNull List<AssistantMessage> messages, int cutIndex, @NonNull Context context) {
        List<Row> rows = new ArrayList<>(messages.size() + 2);
        int last = messages.size() - 1;
        String day = context.today;
        for (int i = 0; i <= last; i++) {
            AssistantMessage m = messages.get(i);
            // An answer is of its question's day, though it may end in the next one.
            if (i == 0 || m.isUser()) day = placeDay(rows, day, context.day.apply(m.createdMs));
            if (i == cutIndex && cutIndex >= 0) {
                rows.add(new Row(Type.CUTOFF, 0, "", false, false, false, false, null, false, "cutoff"));
            }
            if (m.isUser()) {
                rows.add(said(Type.USER, m.id, m.text, AssistantEngine.paths(com.termux.app.assistant.agent.AgentImage.read(m.images)), "u" + m.id));
                continue;
            }
            boolean live = m.id == context.generatingId && context.generatingId != 0L;
            String text = live && context.liveText != null ? context.liveText : m.text;
            String state = m.state;
            // Still "streaming" in the store with nobody writing it: the process went away mid-answer.
            if (AssistantMessage.STATE_STREAMING.equals(state) && !live) state = AssistantMessage.STATE_STOPPED;
            boolean newest = i == last;
            String key = "a" + m.id;
            String thinking = live && !context.liveThinking.isEmpty() ? context.liveThinking : m.thinking == null ? "" : m.thinking;
            long thinkingMs = m.thinkingMs == null ? -1L : m.thinkingMs;
            boolean thinkingLive = AssistantMessage.STATE_STREAMING.equals(state) && text.isEmpty()
                && thinkingMs < 0L && !thinking.isEmpty();
            int before = rows.size();
            AssistantMissed missed = live ? context.missed : m.missed();
            AssistantJob job = live && context.job != null ? context.job : live ? m.job() : m.job().ended();
            SettingsCard card = context.cards == null ? null : context.cards.get(m.id);
            // What was changed before a Stop or an error stays changed, and is undone here.
            boolean changed = card != null && card.isApplied();
            switch (state) {
                case AssistantMessage.STATE_STREAMING:
                    // Before its first word an answer is the field's line and the face, no row.
                    if (!text.isEmpty() || !thinking.isEmpty()) {
                        rows.add(new Row(Type.ANSWER, m.id, text, true, false, false, false, null, false, key));
                    }
                    break;
                case AssistantMessage.STATE_STOPPED:
                    rows.add(new Row(Type.ANSWER, m.id, text, false, true, !text.isEmpty(), newest, null, false, key,
                        speedDuration(m, text), speedTtft(m, text), speedTokens(m)));
                    if (changed) rows.add(Row.ofCard(m.id, text, card, "c" + m.id));
                    break;
                case AssistantMessage.STATE_ERROR:
                    if (!text.isEmpty() || !thinking.isEmpty()) {
                        rows.add(new Row(Type.ANSWER, m.id, text, false, false, false, false, null, false, key));
                    }
                    if (changed) rows.add(Row.ofCard(m.id, text, card, "c" + m.id));
                    if (m.id == context.saidInField) break;
                    ErrorKind kind = errorKind(m.errorCode);
                    // An error row's text is its code, for what a kind's words need (a limit's time).
                    rows.add(new Row(Type.ERROR, m.id, m.errorCode == null ? "" : m.errorCode, false, false,
                        false, newest, kind,
                        kind == ErrorKind.MEMORY && context.offerE2b, "e" + m.id));
                    break;
                case AssistantMessage.STATE_WAITING:
                    rows.add(Row.ofWaiting(m.id, context));
                    break;
                default:
                    if (card != null) {
                        // An agent's answer has words of its own beside what it changed; a guided one is its card.
                        if (!text.isEmpty() && (!job.isEmpty() || !text.equals(card.summary()))) {
                            rows.add(new Row(Type.ANSWER, m.id, text, false, false, true, newest, null, false, key,
                                speedDuration(m, text), speedTtft(m, text), speedTokens(m)));
                            rows.add(Row.ofCard(m.id, text, card, "c" + m.id));
                        } else {
                            rows.add(Row.ofCard(m.id, text, card, key));
                        }
                        break;
                    }
                    if (missed != null) {
                        // The card stands for the answer: a question in it, or what the sentence is about.
                        if (missed.kind != AssistantMissed.Kind.ASKS) {
                            rows.add(new Row(Type.ANSWER, m.id, text, false, false, false, false, null, false, key));
                        }
                        break;
                    }
                    // Commands alone are an answer too: their row says so.
                    if (text.isEmpty() && thinking.isEmpty() && !job.isEmpty()) break;
                    rows.add(new Row(Type.ANSWER, m.id, text, false, false, !text.isEmpty(), newest, null, false, key,
                        speedDuration(m, text), speedTtft(m, text), speedTokens(m)));
                    break;
            }
            if (!thinking.isEmpty()) {
                for (int j = before; j < rows.size(); j++) {
                    Row r = rows.get(j);
                    if (r.type == Type.ANSWER) rows.set(j, r.withThinking(thinking, thinkingMs, thinkingLive));
                }
            }
            java.util.Map<String, Integer> files = live ? Collections.emptyMap() : job.files();
            for (int j = before; j < rows.size() && !files.isEmpty(); j++) if (rows.get(j).type == Type.ANSWER) rows.get(j).files = files;
            List<AssistantEngine.Steered> sent = context.steered.get(m.id);
            if (sent == null || AssistantMessage.STATE_WAITING.equals(state)) sent = Collections.emptyList();
            if (job.isAmongWords() || !sent.isEmpty() && job.isEmpty()) placeSteps(rows, before, m.id, text, job, sent, live, context);
            else if (!job.isEmpty()) placeUnder(rows, m.id, job, live, context);
            if (missed != null && missed.shows(newest) && m.id != context.saidInField) rows.add(Row.ofMissed(m.id, missed, text, live, newest));
            if (m.id == context.terminalAt) placeTerminal(rows, before, m.id);
            if (live && !context.thoughts.contains(m.id)) leaveThoughts(rows, before);
        }
        if (!context.sending.isEmpty()) placeDay(rows, day, context.today);
        for (int i = 0; i < context.queued.size(); i++) {
            List<String> paths = new ArrayList<>();
            for (java.io.File image : context.queued.get(i).images) paths.add(image.getPath());
            rows.add(said(Type.QUEUED, 0, context.queued.get(i).text, paths, "k" + i));
        }
        for (int i = 0; i < context.sending.size(); i++) {
            rows.add(new Row(Type.USER, 0, context.sending.get(i), false, false, false, false, null, false, "s" + i));
        }
        int said = 0;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            // While it is sent it has another key than once it is kept.
            row.piece = row.type == Type.USER ? "u" + said++ : row.key;
            row.starts = !row.goesOn;
            row.ends = i + 1 == rows.size() || !rows.get(i + 1).goesOn;
        }
        return rows;
    }

    /** What is said next is of the day {@code now}: a line says so where that is another than {@code day}. */
    @NonNull
    private static String placeDay(@NonNull List<Row> rows, @NonNull String day, @NonNull String now) {
        if (!now.equals(day)) rows.add(new Row(Type.DAY, 0, now, false, false, false, false, null, false, "d" + now));
        return now;
    }

    /** Leaves out the rows from {@code from} on that have only what the answer thinks: the field says that it does. */
    private static void leaveThoughts(@NonNull List<Row> rows, int from) {
        for (int i = rows.size() - 1; i >= from; i--) {
            Row row = rows.get(i);
            if (row.type != Type.ANSWER || !row.text.isEmpty() || row.hasActions()) continue;
            rows.remove(i);
            if (i < rows.size() && !row.goesOn) rows.get(i).goesOn = false;
        }
    }

    /** Under what the answer ran last; {@code from}: where its rows begin. */
    private static void placeTerminal(@NonNull List<Row> rows, int from, long messageId) {
        int at = rows.size();
        while (at > from && rows.get(at - 1).type != Type.JOB) at--;
        boolean under = at > from;
        Row row = new Row(Type.TERMINAL, messageId, "", false, false, false, false, null, false, AssistantThreadRide.OPENS);
        row.goesOn = under;
        if (under) rows.get(at - 1).opensUnder = true;
        rows.add(under ? at : rows.size(), row);
    }

    /** What the user said, with its pictures. */
    @NonNull
    private static Row said(@NonNull Type type, long messageId, @NonNull String text, @NonNull List<String> pictures, @NonNull String key) {
        Row row = new Row(type, messageId, text, false, false, false, false, null, false, key);
        row.pictures = pictures;
        return row;
    }

    /**
     * Puts the steps, and what the user sent into the answer, where the answer took them: the words before
     * them, the steps, its next words. {@code at} is where the answer's rows begin, with the one of all its
     * words if it has that. What the user sent parts the answer: each part has a card of its own, and what they
     * said stands between; so does what they were to choose.
     */
    private static void placeSteps(@NonNull List<Row> rows, int at, long messageId, @NonNull String text, @NonNull AssistantJob job,
                                   @NonNull List<AssistantEngine.Steered> sent, boolean live, @NonNull Context context) {
        Row whole = at < rows.size() && rows.get(at).type == Type.ANSWER ? rows.remove(at) : null;
        List<Row> placed = new ArrayList<>();
        int step = 0, read = 0, taken = 0;
        for (int part = 0; ; part++) {
            AssistantEngine.Steered next = taken < sent.size() ? sent.get(taken) : null;
            int steps = job.steps.size(), upTo = text.length();
            if (next != null) {
                steps = Math.max(step, Math.min(stepsBefore(job, next), steps));
                upTo = Math.max(read, Math.min(next.at, upTo));
            }
            int choice = step;
            while (choice < steps && !isChoice(job, choice, live)) choice++;
            boolean chooses = choice < steps;
            if (chooses) {
                steps = choice;
                upTo = Math.max(read, Math.min(job.steps.get(choice).at, upTo));
            }
            read = placePart(placed, whole, messageId, text, job, step, steps, read, upTo, part, next == null && !chooses, live, context);
            step = steps;
            if (chooses) {
                placeChoice(placed, whole, messageId, job.steps.get(step++), part);
                continue;
            }
            if (next == null) {
                endAtChoice(placed, whole);
                break;
            }
            taken++;
            placed.add(said(Type.USER, 0, next.text, next.pictures, "v" + messageId + "." + part));
        }
        rows.addAll(at, placed);
    }

    /** Whether step {@code index} had the user choose. While they are to, the question is the field's. */
    private static boolean isChoice(@NonNull AssistantJob job, int index, boolean live) {
        AssistantJob.Step step = job.steps.get(index);
        return step.kind == AssistantJob.Kind.CHOICE && (!live || step.state != AssistantJob.State.ASKING);
    }

    /** An answer that ends with what nobody chose has its end there, and not alone under it. */
    private static void endAtChoice(@NonNull List<Row> placed, @Nullable Row whole) {
        int last = placed.size() - 1;
        if (whole == null || last < 1 || !placed.get(last - 1).asks || placed.get(last).type != Type.ANSWER || !placed.get(last).text.isEmpty()) return;
        placed.remove(last);
        Row asked = placed.get(last - 1), ends = whole.part(asked.text, asked.key, false, true);
        ends.asks = true;
        placed.set(last - 1, ends);
    }

    /** What the user was asked, in the answer's words, and what they tapped as their own. */
    private static void placeChoice(@NonNull List<Row> placed, @Nullable Row whole, long messageId, @NonNull AssistantJob.Step step, int part) {
        String key = "a" + messageId + "c" + part;
        Row asks = whole != null ? whole.part(step.question(), key, false, false)
            : new Row(Type.ANSWER, messageId, step.question(), false, false, false, false, null, false, key);
        asks.asks = true;
        placed.add(asks);
        // Told in a message of their own, that comes next.
        if (step.output.isEmpty()) return;
        Row chose = said(Type.USER, 0, step.output, Collections.emptyList(), "v" + messageId + "." + part);
        chose.picked = true;
        placed.add(chose);
    }

    /** The answer from step {@code from} to {@code end} and from its letter {@code read} to {@code upTo}; where its words were read to. */
    private static int placePart(@NonNull List<Row> placed, @Nullable Row whole, long messageId, @NonNull String text, @NonNull AssistantJob job,
                                 int from, int end, int read, int upTo, int part, boolean last, boolean live, @NonNull Context context) {
        List<Row> rows = new ArrayList<>();
        Cards cards = new Cards(rows, messageId, job, whole, live, cards(placed), context);
        boolean thinks = part == 0 && whole != null && whole.hasThinking();
        // Said, with no step after it yet: it is the answer's own until one comes.
        List<Row> said = new ArrayList<>();
        for (int to; from < end; from = to) {
            to = Math.min(job.groupEnd(from), end);
            // A process that ended before the words were kept leaves fewer than the step was taken after.
            int wordsEnd = Math.max(read, Math.min(job.steps.get(from).at, upTo));
            String words = text.substring(read, wordsEnd).trim();
            read = wordsEnd;
            if (whole != null && (!words.isEmpty() || thinks)) {
                said.add(whole.part(words, wordsKey(messageId, from, part), thinks, false));
                thinks = false;
            }
            for (int i = from; i < to; i++) {
                if (!stands(job, i, live)) continue;
                for (Row row : said) cards.says(row);
                said.clear();
                cards.does(i);
            }
        }
        String words = text.substring(read, upTo).trim();
        cards.end(!last || !words.isEmpty() || !said.isEmpty());
        for (Row row : said) add(rows, row);
        // Right under what the user said it stands as an answer does under a question.
        if (whole != null && (!words.isEmpty() || thinks || last && (whole.stopped || whole.copyShare || whole.retry))) {
            add(rows, whole.part(words, wordsKey(messageId, end, part), thinks, last));
        }
        placed.addAll(rows);
        return upTo;
    }

    /** The steps of an answer that does not say where they were taken, under all its words. */
    private static void placeUnder(@NonNull List<Row> rows, long messageId, @NonNull AssistantJob job, boolean live, @NonNull Context context) {
        List<Row> placed = new ArrayList<>();
        Cards cards = new Cards(placed, messageId, job, null, live, 0, context);
        for (int i = 0; i < job.steps.size(); i++) if (stands(job, i, live)) cards.does(i);
        cards.end(false);
        rows.addAll(placed);
    }

    private static void add(@NonNull List<Row> rows, @NonNull Row row) {
        row.goesOn = !rows.isEmpty();
        rows.add(row);
    }

    private static int cards(@NonNull List<Row> rows) {
        int n = 0;
        for (Row row : rows) if (row.type == Type.JOB) n++;
        return n;
    }

    /**
     * Whether step {@code index} has a line. One the user is asked about is the field's until it runs, and so is the checklist
     * while the answer is written: afterwards it is one line, as it was written down last.
     */
    private static boolean stands(@NonNull AssistantJob job, int index, boolean live) {
        AssistantJob.Step step = job.steps.get(index);
        if (step.kind == AssistantJob.Kind.PLAN) return !live && step == job.plan();
        return !live || step.state != AssistantJob.State.ASKING;
    }

    /** Puts the steps of one part of an answer into cards, with the remarks between them. What is longer to read parts them. */
    private static final class Cards {
        private final List<Row> rows;
        private final long messageId;
        private final AssistantJob job;
        @Nullable private final Row whole;
        private final boolean live;
        private final Context context;
        private int number;
        @NonNull private AssistantWork.Builder card = new AssistantWork.Builder();
        private int from, to;
        private boolean thought;

        Cards(@NonNull List<Row> rows, long messageId, @NonNull AssistantJob job, @Nullable Row whole, boolean live, int number, @NonNull Context context) {
            this.rows = rows;
            this.messageId = messageId;
            this.job = job;
            this.whole = whole;
            this.live = live;
            this.number = number;
            this.context = context;
        }

        /** {@code said} led to a step. */
        void says(@NonNull Row said) {
            if (!AssistantWork.isRemark(said.text)) {
                end(true);
                add(rows, said);
                return;
            }
            if (said.hasThinking()) {
                card.thought();
                thought = true;
            }
            if (!said.text.isEmpty()) card.says(said.text);
        }

        void does(int step) {
            if (!card.hasSteps()) from = step;
            card.does(step - from);
            to = step + 1;
        }

        /** {@code followed}: the answer goes on after it, which is what the user reads once it is there. */
        void end(boolean followed) {
            if (card.hasSteps()) {
                boolean newest = live;
                // The user is asked what comes next: what stands here is done.
                for (int i = to; newest && i < job.steps.size(); i++) newest = !stands(job, i, true) && job.steps.get(i).kind != AssistantJob.Kind.CHOICE;
                add(rows, Row.ofWork(messageId, job, from, to, card.build(job.part(from, to)), thought ? whole : null, newest, number++,
                    followed && !live ? AssistantWork.Shows.TITLE : AssistantWork.Shows.NEWEST, context));
            }
            card = new AssistantWork.Builder();
            thought = false;
        }
    }

    /** How many steps the answer had taken when it got {@code sent}. */
    private static int stepsBefore(@NonNull AssistantJob job, @NonNull AssistantEngine.Steered sent) {
        if (sent.steps >= 0) return sent.steps;
        int n = 0;
        while (n < job.steps.size() && job.steps.get(n).at <= sent.at) n++;
        return n;
    }

    private static String wordsKey(long messageId, int nextStep, int part) {
        return "a" + messageId + (nextStep == 0 ? "" : "." + nextStep) + (part == 0 ? "" : "v" + part);
    }

    private static long speedDuration(@NonNull AssistantMessage m, @NonNull String text) {
        return m.durationMs != null && m.ttftMs != null && !text.isEmpty() ? Math.max(1L, m.durationMs) : 0L;
    }

    private static long speedTtft(@NonNull AssistantMessage m, @NonNull String text) {
        return speedDuration(m, text) > 0L ? m.ttftMs : 0L;
    }

    private static int speedTokens(@NonNull AssistantMessage m) {
        return m.outputTokens != null ? m.outputTokens : -1;
    }

    @NonNull
    public static ErrorKind errorKind(@Nullable String code) {
        if (code == null) return ErrorKind.OTHER;
        if (code.startsWith(AssistantMessage.ERROR_FREE_LIMIT)) return ErrorKind.FREE_LIMIT;
        if (code.startsWith(AssistantMessage.ERROR_SAID + "@")) return ErrorKind.SAID;
        if (code.startsWith(AssistantMessage.ERROR_AGENT + "@")) return ErrorKind.AGENT;
        switch (code) {
            case AssistantMessage.ERROR_RUNTIME_DIED: return ErrorKind.MODEL_STOPPED;
            case AssistantMessage.ERROR_TIMEOUT: return ErrorKind.TIMEOUT;
            case AssistantMessage.ERROR_EMPTY_ANSWER: return ErrorKind.EMPTY;
            case AssistantMessage.ERROR_MODEL_NOT_LOADED: return ErrorKind.NOT_LOADED;
            case AssistantMessage.ERROR_MODEL_NOT_DOWNLOADED: return ErrorKind.NOT_DOWNLOADED;
            case AssistantMessage.ERROR_NOT_ENOUGH_MEMORY: return ErrorKind.MEMORY;
            case AssistantMessage.ERROR_SERVER_BUSY: return ErrorKind.SERVER_BUSY;
            case AssistantMessage.ERROR_MODEL_GONE: return ErrorKind.MODEL_GONE;
            case AssistantMessage.ERROR_KEY_REFUSED: return ErrorKind.KEY_REFUSED;
            case AssistantMessage.ERROR_OFFLINE: return ErrorKind.OFFLINE;
            default: return ErrorKind.OTHER;
        }
    }

    /** The row's one sentence. */
    @StringRes
    public static int errorTitle(@NonNull ErrorKind kind) {
        switch (kind) {
            case MODEL_STOPPED: return R.string.assistant_error_stopped;
            case TIMEOUT: return R.string.assistant_error_timeout;
            case EMPTY: return R.string.assistant_error_empty;
            case NOT_LOADED: return R.string.assistant_error_not_loaded;
            case NOT_DOWNLOADED: return R.string.assistant_error_not_downloaded;
            case MEMORY: return R.string.assistant_error_memory;
            case SERVER_BUSY: return R.string.assistant_error_busy;
            case FREE_LIMIT: return R.string.assistant_error_free_limit;
            case MODEL_GONE: return R.string.assistant_error_model_gone;
            case KEY_REFUSED: return R.string.assistant_error_key_refused;
            case SAID: return R.string.assistant_error_said;
            case AGENT: return R.string.assistant_error_agent;
            case OFFLINE: return R.string.assistant_error_offline;
            default: return R.string.assistant_error_other;
        }
    }

    /**
     * A second line for the errors that have one, or 0. A free limit's line takes the time it lifts
     * when {@link AssistantMessage#freeLimitLiftsAt} knows it ({@code assistant_error_free_limit_body_at}); a
     * {@link ErrorKind#SAID} or {@link ErrorKind#AGENT} one's line is {@link AssistantMessage#serverWords}.
     */
    @StringRes
    public static int errorBody(@NonNull ErrorKind kind, boolean offerE2b) {
        switch (kind) {
            case MEMORY:
                return offerE2b ? R.string.assistant_error_memory_body : R.string.assistant_error_memory_body_plain;
            case SERVER_BUSY: return R.string.assistant_error_busy_body;
            case FREE_LIMIT: return R.string.assistant_error_free_limit_body;
            case MODEL_GONE:
            case KEY_REFUSED: return R.string.assistant_error_free_settings_body;
            case OFFLINE: return R.string.assistant_error_offline_body;
            default: return 0;
        }
    }

    /** What the row's main button does: choosing a model when there is none, else another try. */
    @NonNull
    public static ErrorAction errorAction(@NonNull ErrorKind kind) {
        return kind == ErrorKind.NOT_DOWNLOADED ? ErrorAction.CHOOSE_MODEL : ErrorAction.TRY_AGAIN;
    }

    /**
     * Where the model stops seeing the chat: the index of the first message it is sent, or -1 when
     * it sees everything. {@code messages} is the whole chat; the fit works over the part up to the
     * newest question, as the engine's does.
     */
    public static int cutIndex(@NonNull List<AssistantMessage> messages, int windowTokens) {
        int newest = -1;
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (messages.get(i).isUser()) {
                newest = i;
                break;
            }
        }
        if (newest < 0 || windowTokens <= 0) return -1;
        return ContextFitter.fit(messages.subList(0, newest + 1), windowTokens).cutIndex;
    }
}
