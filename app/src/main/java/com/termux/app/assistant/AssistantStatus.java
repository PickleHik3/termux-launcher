package com.termux.app.assistant;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.controlbar.DockAssistant;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * What the Assistant is doing, all its chats taken together, for who shows it away from its page: the Dock's
 * widget. A question comes first, then work, then an end nobody has seen. It needs no page and makes no
 * engine; it hears the engine and is quiet between two changes. Main thread.
 */
public final class AssistantStatus implements AssistantEngine.Listener {

    interface Listener {
        void onStatus(@NonNull DockAssistant now);
    }

    /** A step that waits for the user's word. */
    static final class Asked {
        final long chatId, messageId;
        final int step;
        @NonNull final AssistantJob.Step what;
        /** The coding agent that asks, as it is called; null for the Assistant. */
        @Nullable final String agent;

        Asked(long chatId, long messageId, int step, @NonNull AssistantJob.Step what) {
            this(chatId, messageId, step, what, null);
        }

        Asked(long chatId, long messageId, int step, @NonNull AssistantJob.Step what, @Nullable StartedAgent agent) {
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

    /** An end the user watched on the page stays this long. */
    static final long SEEN_MS = 4_000L;

    private static final AssistantStatus SHARED = new AssistantStatus(AssistantEngine::started, AssistantApprovals.shared());

    @NonNull
    public static AssistantStatus shared() {
        return SHARED;
    }

    private final Supplier<? extends Conversation.Runner> engine;
    private final AssistantApprovals approvals;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable seen = this::forgetEnd;
    @Nullable private Listener listener;
    @NonNull private DockAssistant now = DockAssistant.REST;

    @Nullable private Asked asked;
    /** The question answered last, by message and step. */
    private long answered = -1L;
    private int answeredStep;
    /** The questions put off, by message, with their step. */
    private final Map<Long, Integer> putOff = new HashMap<>();
    /** Answers the user refused a step of, by message, with how many steps they had: they rest until they do more. */
    private final Map<Long, Integer> refused = new HashMap<>();
    /** How the chats' last answers ended, by chat and the latest last, until the user has seen them. */
    private final Map<Long, DockAssistant.State> ends = new LinkedHashMap<>();
    /** The chat that works, or the one that ended last; 0 for none. */
    private long chat;
    private int cheers;
    private boolean onPage, looks;

    @VisibleForTesting
    AssistantStatus(@NonNull Supplier<? extends Conversation.Runner> engine, @NonNull AssistantApprovals approvals) {
        this.engine = engine;
        this.approvals = approvals;
    }

    /** {@code listener} is told now and at each change, and the one before it no more. */
    void setListener(@NonNull Listener listener) {
        this.listener = listener;
        AssistantEngine.watch(this);
        read();
        listener.onStatus(now);
    }

    /** {@code listener} is gone; one that took its place stays. */
    void dropListener(@NonNull Listener listener) {
        if (this.listener != listener) return;
        this.listener = null;
        AssistantEngine.unwatch(this);
    }

    /** The page came into view, or left it: there the user sees how an answer ended. */
    void setOnPage(boolean shown) {
        onPage = shown;
        if (shown) forgetEnd();
    }

    private void forgetEnd() {
        main.removeCallbacks(seen);
        if (ends.isEmpty()) return;
        ends.clear();
        read();
    }

    /** The step that waits, also one put off; null for none. */
    @Nullable
    Asked asked() {
        return asked;
    }

    /** The chat the state is of; 0 for none. */
    long chat() {
        return asked != null ? asked.chatId : chat;
    }

    /** The question's card opened over the widget, or closed; {@code later}: with no answer. */
    void setCardOpen(boolean open, boolean later) {
        looks = open;
        if (later && asked != null) putOff.put(asked.messageId, asked.step);
        else if (open && asked != null) putOff.remove(asked.messageId);
        read();
    }

    /** The user's word on a step, from the page or the Dock; false when that one does not wait for it. */
    boolean answer(long messageId, int step, @NonNull AssistantApprovals.Answer answer) {
        return approvals.answer(messageId, step, answer) && answered(messageId, step, answer == AssistantApprovals.Answer.REFUSE);
    }

    /** What the user chose where a step has them choose; as {@link #answer}. */
    boolean choose(long messageId, int step, @NonNull String choice) {
        return approvals.choose(messageId, step, choice) && answered(messageId, step, false);
    }

    private boolean answered(long messageId, int step, boolean no) {
        // The engine says so a moment later.
        answered = messageId;
        answeredStep = step;
        if (no) refused.put(messageId, step);
        else cheers++;
        read();
        return true;
    }

    @Override
    public void onMessageChanged(long chatId, long messageId) {
        read();
    }

    @Override
    public void onChatsChanged() {
        read();
    }

    @Override
    public void onEnded(long chatId, long messageId, @NonNull String state) {
        boolean rests = refused.remove(messageId) != null;
        putOff.remove(messageId);
        // Tried again it is the same message, and its steps count from one.
        if (answered == messageId) answered = -1L;
        DockAssistant.State end = AssistantMessage.STATE_ERROR.equals(state) ? DockAssistant.State.FAILED
            : AssistantMessage.STATE_COMPLETE.equals(state) && !rests ? DockAssistant.State.DONE : null;
        ends.remove(chatId);
        if (end != null) ends.put(chatId, end);
        main.removeCallbacks(seen);
        if (onPage && !ends.isEmpty()) main.postDelayed(seen, SEEN_MS);
        read();
    }

    private void read() {
        Conversation.Runner runner = engine.get();
        // The question on the open card stays the one that is asked, whoever else asks meanwhile.
        Asked shown = looks ? asked : null;
        asked = null;
        boolean works = false;
        chat = 0L;
        List<Long> chats = runner == null ? java.util.Collections.emptyList() : runner.generatingChats();
        for (long id : chats) {
            ends.remove(id);
            Conversation.Live live = runner.live(id);
            long message = live == null ? 0L : live.messageId;
            AssistantJob job = live == null ? null : live.job;
            int steps = job == null ? 0 : job.steps.size();
            Integer until = refused.get(message);
            if (until != null && steps > until) refused.remove(message);
            if (job != null && job.asks() && !(answered == message && answeredStep == steps)) {
                Asked next = new Asked(id, message, steps, job.last(), live.by);
                // One put off lets another chat's go first.
                if (asked == null || shown != null && next.is(shown.messageId, shown.step)
                    || isPutOff(asked) && !isPutOff(next)) asked = next;
            } else if (until == null || steps > until) {
                if (!works) chat = id;
                works = true;
            }
        }
        // Its question is gone, stopped or answered elsewhere: the card closes, whoever else asks.
        if (shown != null && (asked == null || !asked.is(shown.messageId, shown.step))) looks = false;
        DockAssistant.State end = null;
        for (Map.Entry<Long, DockAssistant.State> one : ends.entrySet()) {
            end = one.getValue();
            if (!works) chat = one.getKey();
        }
        boolean waits = asked != null && isPutOff(asked);
        DockAssistant.State state = asked != null && !waits ? DockAssistant.State.ASKS : works ? DockAssistant.State.WORKS
            : end != null ? end : DockAssistant.State.REST;
        DockAssistant next = new DockAssistant(state, waits, looks && asked != null, cheers);
        if (next.equals(now)) return;
        now = next;
        if (listener != null) listener.onStatus(next);
    }

    private boolean isPutOff(@NonNull Asked question) {
        Integer step = putOff.get(question.messageId);
        return step != null && step == question.step;
    }
}
