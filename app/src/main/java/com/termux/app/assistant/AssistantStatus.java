package com.termux.app.assistant;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.controlbar.DockAssistant;

import java.util.HashMap;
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

        Asked(long chatId, long messageId, int step, @NonNull AssistantJob.Step what) {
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
    /** How the last answer ended, until the user has seen it; null for none. */
    @Nullable private DockAssistant.State end;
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
        if (end == null) return;
        end = null;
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
        if (!approvals.answer(messageId, step, answer)) return false;
        // The engine says so a moment later.
        answered = messageId;
        answeredStep = step;
        if (answer == AssistantApprovals.Answer.REFUSE) refused.put(messageId, step);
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
        end = AssistantMessage.STATE_ERROR.equals(state) ? DockAssistant.State.FAILED
            : AssistantMessage.STATE_COMPLETE.equals(state) && !rests ? DockAssistant.State.DONE : null;
        if (end != null) chat = chatId;
        main.removeCallbacks(seen);
        if (end != null && onPage) main.postDelayed(seen, SEEN_MS);
        read();
    }

    private void read() {
        Conversation.Runner runner = engine.get();
        asked = null;
        boolean works = false;
        List<Long> chats = runner == null ? java.util.Collections.emptyList() : runner.generatingChats();
        for (long id : chats) {
            long message = runner.generatingMessageId(id);
            AssistantJob job = runner.liveJob(message);
            int steps = job == null ? 0 : job.steps.size();
            Integer until = refused.get(message);
            if (until != null && steps > until) refused.remove(message);
            if (job != null && job.asks() && !(answered == message && answeredStep == steps)) {
                Asked next = new Asked(id, message, steps, job.last());
                // One put off lets another chat's go first.
                if (asked == null || isPutOff(asked) && !isPutOff(next)) asked = next;
            } else if (until == null || steps > until) {
                if (!works) chat = id;
                works = true;
            }
        }
        if (works) {
            main.removeCallbacks(seen);
            end = null;
        }
        if (chats.isEmpty() && end == null) chat = 0L;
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
