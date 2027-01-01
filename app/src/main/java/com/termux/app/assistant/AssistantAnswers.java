package com.termux.app.assistant;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * How each chat's answer stands: it works, it asks the user, or it has ended. This alone says so. Who shows it keeps only what
 * is its own, as what was taken off a list or seen. What an answer does comes from the engine, and whether its question still
 * waits from {@link AssistantApprovals}, which has the user's word before the engine goes on; kept here is what neither knows
 * afterwards: how an answer ended, that the user said no in it, and until when they put its question off. An answer goes from what it does to its end in one
 * step. It makes no engine. Main thread, but for {@link #now}.
 */
final class AssistantAnswers implements AssistantEngine.Listener {

    interface Listener {
        /** An answer began, did more, asks, has the user's word or is gone; {@code ended} is the one that ended now, null for none. */
        void onAnswers(@Nullable Ended ended);
    }

    /** A step that waits for the user's word. */
    static final class Asked {
        final long chatId, messageId;
        final int step;
        @NonNull final AssistantJob.Step what;
        /** The coding agent that asks, as it is called; null for the Assistant. */
        @Nullable final String agent;
        /** The user put it off until then, by the clock; 0 for one that asks now. */
        final long laterMs;

        private Asked(long chatId, long messageId, int step, @NonNull AssistantJob.Step what, @Nullable StartedAgent agent, long laterMs) {
            this.laterMs = laterMs;
            this.agent = agent == null ? null : StartedAgent.title(agent.kind, agent.name);
            this.chatId = chatId;
            this.messageId = messageId;
            this.step = step;
            this.what = what;
        }

        boolean is(long messageId, int step) {
            return this.messageId == messageId && this.step == step;
        }
    }

    /** An answer that is being made. */
    static final class Running {
        final long chatId;
        @NonNull final Conversation.Live live;
        /** What it asks; null while it works. */
        @Nullable final Asked asked;
        /** The user said no to its last step, and it has done nothing since. */
        final boolean refused;

        private Running(long chatId, @NonNull Conversation.Live live, @Nullable Asked asked, boolean refused) {
            this.chatId = chatId;
            this.live = live;
            this.asked = asked;
            this.refused = refused;
        }
    }

    /** How a chat's last answer ended. */
    static final class Ended {
        final long chatId;
        /** As {@link AssistantMessage} has it. */
        @NonNull final String state;
        /** How what it said after its last step begins; "" for nothing. */
        @NonNull final String words;

        private Ended(long chatId, @NonNull String state, @NonNull String words) {
            this.chatId = chatId;
            this.state = state;
            this.words = words;
        }

        boolean failed() {
            return AssistantMessage.STATE_ERROR.equals(state);
        }

        /** The user stopped it, and knows. */
        boolean stopped() {
            return !failed() && !AssistantMessage.STATE_COMPLETE.equals(state);
        }
    }

    /** A question that was put off: its step, and until when. */
    private static final class Later {
        final int step;
        final long untilMs;

        Later(int step, long untilMs) {
            this.step = step;
            this.untilMs = untilMs;
        }
    }

    /** As long as a question is put off whose card is closed with no answer. */
    static final long LATER_MS = 3_600_000L;

    private static final AssistantAnswers SHARED = new AssistantAnswers(AssistantEngine::started, AssistantApprovals.shared(), System::currentTimeMillis);

    @NonNull
    static AssistantAnswers shared() {
        return SHARED;
    }

    private final Supplier<? extends Conversation.Runner> engine;
    private final AssistantApprovals approvals;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    @NonNull private List<Running> running = Collections.emptyList();
    /** By chat, until its next answer begins. */
    private final Map<Long, Ended> ended = new HashMap<>();
    /** The step the user said no to last, by answer. */
    private final Map<Long, Integer> refused = new ConcurrentHashMap<>();
    /** By answer; one whose time has come asks again. */
    private final Map<Long, Later> later = new ConcurrentHashMap<>();
    private final LongSupplier clock;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable due = () -> read(null);

    @VisibleForTesting
    AssistantAnswers(@NonNull Supplier<? extends Conversation.Runner> engine, @NonNull AssistantApprovals approvals, @NonNull LongSupplier clock) {
        this.engine = engine;
        this.approvals = approvals;
        this.clock = clock;
    }

    void addListener(@NonNull Listener listener) {
        if (!listeners.contains(listener)) listeners.add(listener);
    }

    void removeListener(@NonNull Listener listener) {
        listeners.remove(listener);
    }

    /** The answers being made, the one that began first first. */
    @NonNull
    List<Running> running() {
        return running;
    }

    /** The answer the chat is making; null for none. */
    @Nullable
    Running in(long chatId) {
        for (Running each : running) if (each.chatId == chatId) return each;
        return null;
    }

    /** As {@link #in}, as the engine has it at this moment, which may be a moment before its news is told. Any thread. */
    @Nullable
    Running now(long chatId) {
        Conversation.Runner runner = engine.get();
        Conversation.Live live = runner == null ? null : runner.live(chatId);
        return live == null ? null : stands(chatId, live);
    }

    /** How the chat's last answer ended; null while it makes one, and for one this process has not heard end. */
    @Nullable
    Ended ended(long chatId) {
        return ended.get(chatId);
    }

    /** The user's word on a step; false when that one does not wait for it, as {@link AssistantApprovals#answer} says. */
    boolean answer(long messageId, int step, @NonNull AssistantApprovals.Answer answer) {
        if (!approvals.answer(messageId, step, answer)) return false;
        if (answer == AssistantApprovals.Answer.REFUSE) refused.put(messageId, step);
        // The same step may ask something else yet.
        later.remove(messageId);
        read(null);
        return true;
    }

    /** What the user chose where a step has them choose; as {@link #answer}. */
    boolean choose(long messageId, int step, @NonNull String choice) {
        if (!approvals.choose(messageId, step, choice)) return false;
        later.remove(messageId);
        read(null);
        return true;
    }

    /** The user puts the question off: until then it asks nowhere but in its chat, where it can still be answered. */
    void putOff(@NonNull Asked question, long untilMs) {
        later.put(question.messageId, new Later(question.step, untilMs));
        read(null);
    }

    /** Its card was closed with no answer. A time the user picked before stays. */
    void putOff(@NonNull Asked question) {
        if (question.laterMs == 0L) putOff(question, clock.getAsLong() + LATER_MS);
    }

    /** The user is back: the phone may have slept past the time a question was put off until. */
    void wake() {
        long at = clock.getAsLong();
        for (Running each : running) {
            if (each.asked == null || each.asked.laterMs == 0L || each.asked.laterMs > at) continue;
            read(null);
            return;
        }
    }

    /** Ends the chat's answer. */
    void stop(long chatId) {
        Conversation.Runner runner = engine.get();
        if (runner != null) runner.stop(chatId);
    }

    @Override
    public void onMessageChanged(long chatId, long messageId) {
        read(null);
    }

    @Override
    public void onChatsChanged() {
        read(null);
    }

    @Override
    public void onEnded(long chatId, long messageId, @NonNull String state, @NonNull String said) {
        Ended end = new Ended(chatId, state, FirstWords.of(said));
        ended.put(chatId, end);
        read(end);
    }

    private void read(@Nullable Ended end) {
        Conversation.Runner runner = engine.get();
        List<Long> chats = new ArrayList<>();
        if (runner != null) chats.addAll(runner.generatingChats());
        for (int i = 0; runner != null && i < running.size(); i++) {
            long chat = running.get(i).chatId;
            // How it ended is on its way here: until then it stands as it did, in its place.
            if (!chats.contains(chat) && runner.isEnding(chat)) chats.add(Math.min(i, chats.size()), chat);
        }
        List<Running> now = new ArrayList<>();
        Set<Long> messages = new HashSet<>();
        for (long chat : chats) {
            Conversation.Live live = runner.live(chat);
            Running is = live != null ? stands(chat, live) : runner.isEnding(chat) ? in(chat) : null;
            if (is == null) continue;
            now.add(is);
            messages.add(is.live.messageId);
            ended.remove(chat);
        }
        running = now;
        // Nobody is told how some end; and one that is tried again is the same message, whose steps count from one.
        refused.keySet().retainAll(messages);
        later.keySet().retainAll(messages);
        long next = Long.MAX_VALUE;
        for (Running each : now) if (each.asked != null && each.asked.laterMs > 0L) next = Math.min(next, each.asked.laterMs);
        main.removeCallbacks(due);
        if (next != Long.MAX_VALUE) main.postDelayed(due, Math.max(0L, next - clock.getAsLong()));
        for (Listener listener : listeners) listener.onAnswers(end);
    }

    @NonNull
    private Running stands(long chat, @NonNull Conversation.Live live) {
        int steps = live.job == null ? 0 : live.job.steps.size();
        Integer no = refused.get(live.messageId);
        boolean asks = live.job != null && live.job.asks() && approvals.isOpen(live.messageId, steps);
        Later put = asks ? later.get(live.messageId) : null;
        long until = put != null && put.step == steps && put.untilMs > clock.getAsLong() ? put.untilMs : 0L;
        return new Running(chat, live, asks ? new Asked(chat, live.messageId, steps, live.job.last(), live.by, until) : null, no != null && steps <= no);
    }
}
