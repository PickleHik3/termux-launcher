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

    public enum Type { USER, ANSWER, WAITING, ERROR, CUTOFF, CARD, UNSURE, JOB, MISSED }

    /** Why an answer failed, as the row words it. */
    public enum ErrorKind {
        MODEL_STOPPED, TIMEOUT, EMPTY, OTHER, NOT_LOADED, NOT_DOWNLOADED, MEMORY,
        SERVER_BUSY, FREE_LIMIT, MODEL_GONE, KEY_REFUSED, OFFLINE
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
        /** A JOB row's commands, and whether they still go on. */
        @Nullable public AssistantJob job;
        public boolean jobLive;
        /** The page's window shows the terminal; the shell is there to be opened. */
        public boolean jobInView, jobOpens;
        /** The page's terminal can be hidden, or shown again. */
        public boolean jobHides, jobShows;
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
                && cardSignature.equals(r.cardSignature);
        }

        /** The same row as a card. */
        @NonNull
        Row withCard(@NonNull SettingsCard card) {
            Row row = new Row(Type.CARD, messageId, text, false, false, false, false, null, false, key);
            row.card = card;
            row.cardSignature = card.signature();
            return row;
        }

        @NonNull
        static Row ofJob(long messageId, @NonNull AssistantJob job, boolean live, @NonNull Context context) {
            Row row = new Row(Type.JOB, messageId, live ? context.modelName : "", live, false, false, false, null, false, "j" + messageId);
            row.job = job;
            row.jobLive = live;
            row.jobInView = live && context.terminalInView;
            row.jobHides = live && context.terminalHides;
            row.jobShows = live && context.terminalShows;
            boolean elsewhere = live && job.last() != null && job.last().workspace != null;
            row.jobOpens = context.terminalOpens && !elsewhere;
            AssistantJob.Step away = live && !elsewhere ? null : job.away();
            row.jobGoesToPane = away == null ? 0 : away.pane;
            row.jobGoesTo = away != null && context.stillThere.test(away.pane, away.workspace) ? away.workspace : null;
            // What the window shows changes nothing here: the row stays as it is while a finger is on its buttons.
            row.cardSignature = (row.jobInView ? "in view " + job.steps.size() : job.signature()) + " " + live + " " + row.jobInView + " " + row.jobOpens + " " + row.jobHides
                + " " + row.jobShows + " " + row.jobGoesTo;
            return row;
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

        /** The same row with the model's thinking on it. */
        @NonNull
        Row withThinking(@NonNull String thinking, long thinkingMs, boolean thinkingLive) {
            return new Row(type, messageId, text, streaming, stopped, copyShare, retry, error, offerE2b, key,
                durationMs, ttftMs, tokens, thinking, thinkingMs, thinkingLive);
        }

        /** Whether the row shows a thinking line above the answer. */
        public boolean hasThinking() {
            return !thinking.isEmpty();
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
        /** Gemma E2B is on the phone and the chat model is not it: memory errors offer it. */
        public boolean offerE2b;
        /** The message whose error still plays its UNSURE face in a status row above the error card, or 0. */
        public long unsureRowId;
        /** What the running answer has done in the terminal; null for nothing. */
        @Nullable public AssistantJob job;
        /** The page's window shows the terminal now; the chat has a shell that can be opened. */
        public boolean terminalInView, terminalOpens;
        /** The user can hide the window now, or have it back. */
        public boolean terminalHides, terminalShows;
        /** Whether a pane the chat worked in is still there, by its number (0: the Workspace set up last) and name. */
        @NonNull public java.util.function.BiPredicate<Integer, String> stillThere = (pane, name) -> false;
        /** What the chat's waiting questions wait for, null for the model; and the title of the chat it names. */
        @Nullable Conversation.Waits waits;
        @NonNull String waitsTitle = "";
        /** The model that reads what a command prints. */
        @NonNull public String modelName = "";
        /** The summary the running answer is, with the lines that have come; null for any other answer. */
        @Nullable public AssistantMissed missed;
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
        for (int i = 0; i <= last; i++) {
            AssistantMessage m = messages.get(i);
            if (i == cutIndex && cutIndex >= 0) {
                rows.add(new Row(Type.CUTOFF, 0, "", false, false, false, false, null, false, "cutoff"));
            }
            if (m.isUser()) {
                rows.add(new Row(Type.USER, m.id, m.text, false, false, false, false, null, false, "u" + m.id));
                continue;
            }
            boolean live = m.id == context.generatingId && context.generatingId != 0L;
            String text = live && context.liveText != null ? context.liveText : m.text;
            String state = m.state;
            // Still "streaming" in the store with nobody writing it: the process went away mid-answer.
            if (AssistantMessage.STATE_STREAMING.equals(state) && !live) state = AssistantMessage.STATE_STOPPED;
            boolean newest = i == last;
            String key = "a" + m.id;
            String thinking = m.thinking == null ? "" : m.thinking;
            long thinkingMs = m.thinkingMs == null ? -1L : m.thinkingMs;
            boolean thinkingLive = AssistantMessage.STATE_STREAMING.equals(state) && text.isEmpty()
                && thinkingMs < 0L && !thinking.isEmpty();
            int before = rows.size();
            AssistantMissed missed = live ? context.missed : m.missed();
            AssistantJob job = live && context.job != null ? context.job : live ? m.job() : m.job().ended();
            switch (state) {
                case AssistantMessage.STATE_STREAMING:
                    // Before its first word an answer is the line above the composer and the face, no row.
                    if (!text.isEmpty() || !thinking.isEmpty()) {
                        rows.add(new Row(Type.ANSWER, m.id, text, true, false, false, false, null, false, key));
                    }
                    break;
                case AssistantMessage.STATE_STOPPED:
                    rows.add(new Row(Type.ANSWER, m.id, text, false, true, !text.isEmpty(), newest, null, false, key,
                        speedDuration(m, text), speedTtft(m, text), speedTokens(m)));
                    break;
                case AssistantMessage.STATE_ERROR:
                    if (!text.isEmpty() || !thinking.isEmpty()) {
                        rows.add(new Row(Type.ANSWER, m.id, text, false, false, false, false, null, false, key));
                    }
                    if (m.id == context.unsureRowId) {
                        rows.add(new Row(Type.UNSURE, m.id, "", false, false, false, false, null, false, "u" + m.id));
                    }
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
                    SettingsCard card = context.cards == null ? null : context.cards.get(m.id);
                    if (card != null) {
                        // An agent's answer has words of its own beside what it changed; a guided one is its card.
                        if (!text.isEmpty() && !job.isEmpty()) {
                            rows.add(new Row(Type.ANSWER, m.id, text, false, false, true, newest, null, false, key,
                                speedDuration(m, text), speedTtft(m, text), speedTokens(m)));
                            rows.add(new Row(Type.CARD, m.id, text, false, false, false, false, null, false, "c" + m.id)
                                .withCard(card));
                        } else {
                            rows.add(new Row(Type.CARD, m.id, text, false, false, false, false, null, false, key)
                                .withCard(card));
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
            if (!job.isEmpty()) rows.add(Row.ofJob(m.id, job, live, context));
            if (missed != null && missed.shows(newest)) rows.add(Row.ofMissed(m.id, missed, text, live, newest));
        }
        for (int i = 0; i < context.sending.size(); i++) {
            rows.add(new Row(Type.USER, 0, context.sending.get(i), false, false, false, false, null, false, "s" + i));
        }
        return rows;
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
            case OFFLINE: return R.string.assistant_error_offline;
            default: return R.string.assistant_error_other;
        }
    }

    /**
     * A second line for the errors that have one, or 0. A free limit's line takes the time it lifts
     * when {@link #freeLimitLiftsAt} knows it ({@code assistant_error_free_limit_body_at}).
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

    /** When an error row's free limit lifts, in epoch ms; 0 for another error or an unnamed time. */
    public static long freeLimitLiftsAt(@NonNull Row row) {
        return row.error == ErrorKind.FREE_LIMIT ? AssistantMessage.freeLimitLiftsAt(row.text) : 0L;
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
