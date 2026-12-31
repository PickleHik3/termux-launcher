package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.mood.MoodTag;
import com.termux.app.assistant.mood.MoodTagFilter;

import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * What one answer says, thinks and does while it is made. Whoever makes it tells this as it comes; it is saved now and
 * then, shown as it stands, timed, and ended once, whichever thread ends it first. A mood tag never gets out: it is held
 * back from the store, the listeners and the live text.
 *
 * <p>Any thread may call. Nothing is taken in once it has ended.
 */
final class LiveAnswer {
    private static final Pattern STRAY_MOOD = Pattern.compile("`?\\[\\[\\s*mood\\s*:[^\\]]*\\]\\]?`?");

    private final AssistantChatStore store;
    private final LongSupplier clock;
    /** Tells who watches that it is not what it was. */
    private final Runnable changed;
    private volatile long messageId;
    private volatile boolean stopped;

    /** The words of the round at hand; {@link #said} has those before it. Guarded by this, as all below that is not volatile. */
    private final StringBuilder text = new StringBuilder();
    /** What it said before each round of its work. */
    private final StringBuilder said = new StringBuilder();
    private MoodTagFilter moodFilter = new MoodTagFilter();
    /** What the filter let through of one piece. */
    private final StringBuilder released = new StringBuilder();
    private final StringBuilder thinking = new StringBuilder();
    /** When the thinking at hand began and when its newest words came; -1 while it does not think. */
    private long thinkStartMs = -1L, thoughtAtMs = -1L;
    /** How long it thought before that, without what it said and did between; -1 for not at all. */
    private long thoughtMs = -1L;
    /** How long {@link #thinking} was as the request at hand was made, and {@link #thoughtMs}. */
    private int thoughtBefore;
    private long thoughtMsBefore = -1L;
    private boolean done;
    private long textSavedMs, thinkingSavedMs, jobSavedMs, toldMs;
    /** Its work as the store has it, by what a user would notice of it. */
    private String savedJob = "";
    /** Output tokens of the requests before this one, for an answer that took several. */
    private int earlierTokens;

    private volatile AssistantEngine.AnswerPhase phase = AssistantEngine.AnswerPhase.NONE;
    private volatile boolean loading;
    /** When its model began, without the wait for its place and its load, its first token, and the tokens it counted; -1 for unknown. */
    private volatile long startMs = -1L, firstTokenMs = -1L;
    private volatile int outputTokens = -1;
    /** Its steps; null for an answer that takes none. */
    @Nullable private volatile AssistantAgentTurn turn;
    /** The notifications it sums up, its lines not in it yet; null for any other answer. */
    @Nullable private volatile AssistantMissed missed;
    @NonNull private volatile Function<AssistantMissed.Read, String> sums = read -> "";
    /** Whether the words of a round are none for the user, but the beginning of a call. */
    @Nullable private volatile Predicate<CharSequence> call;

    LiveAnswer(@NonNull AssistantChatStore store, @NonNull LongSupplier clock, @NonNull Runnable changed) {
        this.store = store;
        this.clock = clock;
        this.changed = changed;
    }

    /** The message it is; 0 until it stands in the store. */
    long messageId() {
        return messageId;
    }

    void storedAs(long messageId) {
        this.messageId = messageId;
    }

    /** The user stopped it, or it may not go on: it ends as stopped, whatever comes. */
    void stop() {
        stopped = true;
    }

    boolean stopped() {
        return stopped;
    }

    // ------------------------------------------------------------------------ what comes

    /** Its model begins on it now. */
    void begins() {
        startMs = clock.getAsLong();
    }

    /** Its request waits for the model, or for the model's load: the time is not the answer's. */
    void waits(@NonNull AssistantEngine.AnswerPhase phase) {
        loading = true;
        become(phase);
    }

    /** The model is up and works on this request. */
    void served() {
        if (!loading) return;
        loading = false;
        begins();
    }

    void started() {
        become(AssistantEngine.AnswerPhase.STARTED);
    }

    private void become(AssistantEngine.AnswerPhase next) {
        if (phase == next) return;
        phase = next;
        changed.run();
    }

    /** The model wrote something, whatever it was. */
    void firstToken() {
        if (firstTokenMs < 0L) firstTokenMs = clock.getAsLong();
    }

    /** The model counted {@code tokens} for the request at hand. */
    void tokens(int tokens) {
        outputTokens = Math.max(0, tokens);
    }

    /** The answer goes on with {@code words}, which end its thinking. */
    void says(@NonNull String words) {
        long now = clock.getAsLong();
        firstToken();
        endThinking(now);
        boolean save, tell;
        String whole = null;
        synchronized (this) {
            if (done) return;
            released.setLength(0);
            moodFilter.feed(words, released);
            if (released.length() == 0) return;
            text.append(released);
            save = now - textSavedMs >= AssistantEngine.PERSIST_INTERVAL_MS;
            tell = now - toldMs >= AssistantEngine.NOTIFY_INTERVAL_MS;
            if (save) {
                textSavedMs = now;
                whole = whole();
            }
            if (tell) toldMs = now;
        }
        if (whole != null) {
            AssistantMissed missed = this.missed;
            store.updateStreaming(messageId, missed == null ? whole : sums.apply(AssistantMissed.read(whole, missed.apps, false)), now);
        }
        if (tell || save) changed.run();
    }

    void thinks(@NonNull String words) {
        long now = clock.getAsLong();
        String whole = null;
        Long ms;
        boolean tell;
        synchronized (this) {
            if (done) return;
            if (thinkStartMs < 0L) {
                thinkStartMs = now;
                // What it thinks after a step is another paragraph.
                if (thinking.length() > 0) thinking.append("\n\n");
            }
            thoughtAtMs = now;
            thinking.append(words);
            ms = thoughtMs < 0L ? null : thoughtMs;
            if (now - thinkingSavedMs >= AssistantEngine.PERSIST_INTERVAL_MS) {
                thinkingSavedMs = now;
                whole = thinking.toString();
            }
            tell = now - toldMs >= AssistantEngine.NOTIFY_INTERVAL_MS;
            if (tell) toldMs = now;
        }
        if (whole != null) store.setThinking(messageId, whole, ms);
        if (tell || whole != null) changed.run();
    }

    /** The first word or step after thinking ends it, at {@code now}: the thinking is saved with its time at once. */
    private void endThinking(long now) {
        String whole;
        long ms;
        synchronized (this) {
            if (done || thinkStartMs < 0L) return;
            ms = thought(now);
            whole = thinking.toString();
        }
        store.setThinking(messageId, whole, ms);
    }

    /** Counts the thinking at hand up to {@code now}, and gives how long it was with all before it. Called with this held. */
    private long thought(long now) {
        if (thinkStartMs >= 0L) thoughtMs = Math.max(0L, thoughtMs) + now - thinkStartMs;
        thinkStartMs = -1L;
        return thoughtMs;
    }

    /** It takes steps, which {@code turn} has. */
    void works(@NonNull AssistantAgentTurn turn) {
        this.turn = turn;
    }

    /**
     * Its work moved on: that is kept with it and shown. A step that began or ended is kept at once; what a running one
     * prints only now and then, for it is kept whole at its end.
     */
    void worked(@NonNull AssistantJob job) {
        String moved = job.signature(false);
        long now = clock.getAsLong();
        boolean save;
        synchronized (this) {
            save = !moved.equals(savedJob) || now - jobSavedMs >= AssistantEngine.PERSIST_INTERVAL_MS;
            if (save) {
                savedJob = moved;
                jobSavedMs = now;
            }
        }
        if (save) store.setJob(messageId, job.toJson());
        changed.run();
    }

    // ------------------------------------------------------------------------ rounds

    /** Another request of its is made: what a reply before it had not finished is forgotten. What a step said is kept by then. */
    void asksAgain() {
        endRound();
        synchronized (this) {
            thoughtBefore = thinking.length();
            thoughtMsBefore = thoughtMs;
        }
    }

    private void endRound() {
        synchronized (this) {
            text.setLength(0);
            released.setLength(0);
            moodFilter = new MoodTagFilter();
            if (outputTokens > 0) earlierTokens += outputTokens;
            outputTokens = -1;
        }
    }

    /**
     * A step has said its words and begins its calls: they join what was said before, and are kept, so that a process that
     * ends during the calls leaves the words they stand after. Gives their length.
     */
    int stepSaid() {
        // From its last thought on it wrote the call, and what the call takes is no thinking either.
        endThinking(thoughtAt());
        // What the filter held back belongs to these words.
        mood();
        String all;
        synchronized (this) {
            // A tag written before the answer's end is no mood of the answer: it goes unseen.
            String words = STRAY_MOOD.matcher(text.toString()).replaceAll("").trim();
            if (!words.isEmpty()) {
                if (said.length() > 0) said.append("\n\n");
                said.append(words);
            }
            all = said.toString();
        }
        endRound();
        store.updateStreaming(messageId, all, clock.getAsLong());
        return all.length();
    }

    private synchronized long thoughtAt() {
        return thoughtAtMs;
    }

    /** What the request at hand thought goes: it is sent again, and thinks it again. */
    void forgetThought() {
        String left;
        Long ms;
        synchronized (this) {
            if (thinking.length() <= thoughtBefore) return;
            thinking.setLength(thoughtBefore);
            thinkStartMs = -1L;
            thoughtMs = thoughtMsBefore;
            left = thinking.toString();
            ms = thoughtMs < 0L ? null : thoughtMs;
        }
        store.setThinking(messageId, left, ms);
    }

    /** It is made another way: nothing it thought or did stays, and the words it goes on with stand below those it said. */
    void startOver() {
        endRound();
        turn = null;
        synchronized (this) {
            thoughtBefore = 0;
            thoughtMsBefore = -1L;
        }
        forgetThought();
    }

    // ------------------------------------------------------------------------ what it holds

    /** The words of the round at hand. */
    @NonNull
    synchronized String text() {
        return text.toString();
    }

    /** How long its words were before the round at hand. */
    synchronized int saidLength() {
        return said.length();
    }

    /** Has the round at hand say {@code words}, whatever it said. */
    synchronized void replace(@NonNull String words) {
        text.setLength(0);
        text.append(words);
    }

    /** Takes what is left of a mood tag out of the last words. False when there are no words at all then, before them either. */
    synchronized boolean tidy() {
        String clean = STRAY_MOOD.matcher(text.toString()).replaceAll("").trim();
        text.setLength(0);
        text.append(clean);
        return said.length() > 0 || !clean.isEmpty();
    }

    /** The reply is whole: what the filter still held joins the words. Returns the tag it found. */
    @NonNull
    synchronized MoodTag mood() {
        released.setLength(0);
        moodFilter.flush(released);
        text.append(released);
        released.setLength(0);
        return moodFilter.tag();
    }

    /** Words for which {@code call} holds are the beginning of a call, and are not shown. */
    void hides(@NonNull Predicate<CharSequence> call) {
        this.call = call;
    }

    /** It sums up {@code missed}: of its lines the user sees what {@code sums} makes of them. */
    void sumsUp(@NonNull AssistantMissed missed, @NonNull Function<AssistantMissed.Read, String> sums) {
        this.sums = sums;
        this.missed = missed;
    }

    /** The summary is read and kept: its words are the answer's from here on. */
    void summedUp() {
        missed = null;
    }

    /** All of it: what it said before its work, and what it says now. Called with this held. */
    private String whole() {
        if (said.length() == 0) return text.toString();
        return text.length() == 0 ? said.toString() : said + "\n\n" + text;
    }

    /** What it said after its last step; nothing for a summary, whose lines are the model's to the app. */
    @NonNull
    synchronized String saidLast() {
        return missed != null ? "" : text.toString();
    }

    /** What it has done so far; null for an answer that takes no steps. */
    @Nullable
    AssistantJob job() {
        AssistantAgentTurn turn = this.turn;
        return turn == null ? null : turn.job();
    }

    @Nullable
    AssistantAgentTurn turn() {
        return turn;
    }

    /** It as it stands now, for the chat's page. */
    @NonNull
    Conversation.Live live(boolean moodless, @Nullable StartedAgent by) {
        String shown = null, lines, thought = "";
        AssistantMissed summary = missed;
        synchronized (this) {
            lines = text.toString();
            if (!done) {
                Predicate<CharSequence> call = this.call;
                shown = call != null && call.test(lines) ? said.toString() : whole();
                thought = thinking.toString();
            }
        }
        if (summary != null) {
            AssistantMissed.Read read = AssistantMissed.read(lines, summary.apps, false);
            if (shown != null) shown = sums.apply(read);
            summary = summary.with(read, false);
        }
        boolean waits = loading || phase == AssistantEngine.AnswerPhase.WAITING || phase == AssistantEngine.AnswerPhase.LOADING;
        return new Conversation.Live(messageId, shown, thought, phase, waits ? 0L : Math.max(0L, startMs), job(), summary, moodless, by);
    }

    // ------------------------------------------------------------------------ the end

    /**
     * Ends it and saves it so, as {@code state} says, or as stopped where the user stopped it. {@code first} runs before the
     * store has it. Returns the state it ended in; null when it had ended before, or never came to stand in the store.
     */
    @Nullable
    String end(@NonNull String state, @Nullable String errorCode, @NonNull Runnable first) {
        String text;
        String thinking = null;
        Long thinkingMs = null;
        long now = clock.getAsLong();
        AssistantMissed missed = this.missed;
        synchronized (this) {
            if (done || messageId <= 0L) return null;
            done = true;
            if (stopped) {
                state = AssistantMessage.STATE_STOPPED;
                errorCode = null;
            }
            text = whole();
            if (this.thinking.length() > 0) {
                thinking = this.thinking.toString();
                thinkingMs = thought(now);
            }
        }
        Long duration = null, ttft = null;
        Integer tokens = null;
        boolean answered = AssistantMessage.STATE_COMPLETE.equals(state)
            || (AssistantMessage.STATE_STOPPED.equals(state) && !text.isEmpty());
        if (answered && startMs >= 0L && firstTokenMs >= startMs) {
            duration = now - startMs;
            ttft = firstTokenMs - startMs;
            // Time spent in tools is none of the model's: an answer that worked tells how long it took, no speed.
            AssistantJob job = job();
            if (outputTokens >= 0 && (job == null || job.isEmpty())) tokens = outputTokens + earlierTokens;
        }
        // Cut short, a summary keeps the lines it has.
        if (missed != null) {
            AssistantMissed.Read read = AssistantMissed.read(text, missed.apps, false);
            text = sums.apply(read);
            store.setCard(messageId, missed.with(read, false).toJson());
        }
        first.run();
        store.updateMessage(messageId, text, state, errorCode, now, duration, ttft, tokens);
        store.setThinking(messageId, thinking, thinkingMs);
        return state;
    }

    /** Its question is none after all: it takes nothing more in, and is not saved. */
    synchronized void drop() {
        done = true;
    }
}
