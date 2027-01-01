package com.termux.app.assistant;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.controlbar.DockAssistant;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * What the Assistant is doing, all its chats taken together, for who shows it away from its page: the Dock's
 * widget. A question comes first, then work, then an end nobody has seen. How each answer stands {@link AssistantAnswers}
 * says; kept here is what was put off and which ends were not seen yet. It needs no page and is quiet between two changes. Main thread.
 */
public final class AssistantStatus implements AssistantAnswers.Listener {

    interface Listener {
        void onStatus(@NonNull DockAssistant now);

        /** Which chat that is of, or how far it is with its work, changed ({@link #doing}). */
        default void onDoing() { }
    }

    /** What the chat the state is of does now, or how it ended. A value: a new one says that something changed. */
    static final class Doing {
        /** 0 for none. */
        final long chatId;
        /** Its checklist, and the step it is at; null for none. */
        @Nullable final String plan;
        @Nullable final AssistantJob.Step step;
        /** The model has not begun, or thinks and has said nothing yet. */
        final boolean begins;
        /** How an answer that ended begins, where it says something after its last step; else "". */
        @NonNull final String ended;
        /** What it said last on its way, and when it began; "" and 0 for neither. */
        @NonNull final String said;
        final long sinceMs;

        private Doing(long chatId, @Nullable String plan, @Nullable AssistantJob.Step step, boolean begins, @NonNull String ended, @NonNull String said, long sinceMs) {
            this.said = said;
            this.sinceMs = sinceMs;
            this.chatId = chatId;
            this.plan = plan;
            this.step = step;
            this.begins = begins;
            this.ended = ended;
        }

        private boolean same(@NonNull Doing o) {
            return chatId == o.chatId && begins == o.begins && sinceMs == o.sinceMs && ended.equals(o.ended) && said.equals(o.said) && java.util.Objects.equals(plan, o.plan)
                && (step == null ? o.step == null : o.step != null && step.state == o.step.state && step.command.equals(o.step.command));
        }
    }

    private static final Doing NOTHING = new Doing(0L, null, null, false, "", "", 0L);

    /** An end the user watched on the page stays this long. */
    static final long SEEN_MS = 4_000L;

    private static final AssistantStatus SHARED = new AssistantStatus(AssistantAnswers.shared());

    @NonNull
    public static AssistantStatus shared() {
        return SHARED;
    }

    private final AssistantAnswers answers;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable seen = this::forgetEnd;
    @Nullable private Listener listener;
    @NonNull private DockAssistant now = DockAssistant.REST;
    @NonNull private Doing doing = NOTHING;

    @Nullable private AssistantAnswers.Asked asked;
    /** The questions put off, by message, with their step. */
    private final Map<Long, Integer> putOff = new HashMap<>();
    /** The chats whose last answer ended and the user has not seen how, the latest last. */
    private final Set<Long> ends = new LinkedHashSet<>();
    private boolean onPage, cardOpen;

    @VisibleForTesting
    AssistantStatus(@NonNull AssistantAnswers answers) {
        this.answers = answers;
    }

    /** {@code listener} is told now and at each change, and the one before it no more. */
    void setListener(@NonNull Listener listener) {
        this.listener = listener;
        answers.addListener(this);
        read();
        listener.onStatus(now);
    }

    /** {@code listener} is gone; one that took its place stays. */
    void dropListener(@NonNull Listener listener) {
        if (this.listener != listener) return;
        this.listener = null;
        answers.removeListener(this);
    }

    /** The page came into view, or left it: there the user sees how an answer ended. */
    void setOnPage(boolean shown) {
        onPage = shown;
        if (shown) forgetEnd();
        // They may have chosen another model there.
        else if (listener != null) listener.onDoing();
    }

    /** The user has seen how the answers ended. */
    void forgetEnd() {
        main.removeCallbacks(seen);
        if (ends.isEmpty()) return;
        ends.clear();
        read();
    }

    @NonNull
    Doing doing() {
        return doing;
    }

    /** The folder the user gave the chat to come, on the page; null for its own. */
    @Nullable private String nextFolder;

    void setNextFolder(@Nullable String path) {
        if (java.util.Objects.equals(nextFolder, path)) return;
        nextFolder = path;
        if (listener != null) listener.onDoing();
    }

    @Nullable
    String nextFolder() {
        return nextFolder;
    }

    /** The step that waits, also one put off; null for none. */
    @Nullable
    AssistantAnswers.Asked asked() {
        return asked;
    }

    /** The chat to go to: the one that asks, also where that was put off, else the one the state is of. 0 for none. */
    long chat() {
        return asked != null ? asked.chatId : doing.chatId;
    }

    /** Ends the answer that is shown: of the chat that asks, with {@code asks}, else the one the state is of. */
    void stop(boolean asks) {
        long chat = asks ? chat() : doing.chatId;
        if (chat > 0L) answers.stop(chat);
    }

    /** The question's card opened over the widget, or closed; {@code later}: with no answer. */
    void setCardOpen(boolean open, boolean later) {
        cardOpen = open;
        if (later && asked != null) putOff.put(asked.messageId, asked.step);
        else if (open && asked != null) putOff.remove(asked.messageId);
        read();
    }

    @Override
    public void onAnswers(@Nullable AssistantAnswers.Ended ended) {
        if (ended != null) {
            ends.remove(ended.chatId);
            // One the user stopped or said no in says nothing at its end, but for how it broke off.
            if (ended.failed() || !ended.stopped() && !ended.refused) ends.add(ended.chatId);
            main.removeCallbacks(seen);
            if (onPage && !ends.isEmpty()) main.postDelayed(seen, SEEN_MS);
        }
        read();
    }

    private void read() {
        // The question on the open card stays the one that is asked, whoever else asks meanwhile.
        AssistantAnswers.Asked shown = cardOpen ? asked : null;
        asked = null;
        AssistantAnswers.Running works = null;
        Set<Long> messages = new HashSet<>();
        for (AssistantAnswers.Running each : answers.running()) {
            ends.remove(each.chatId);
            messages.add(each.live.messageId);
            AssistantAnswers.Asked next = each.asked;
            if (next == null) {
                // After a no it rests until it does more.
                if (works == null && !each.refused) works = each;
            } else if (asked == null || shown != null && next.is(shown.messageId, shown.step) || isPutOff(asked) && !isPutOff(next)) {
                // One put off lets another chat's go first.
                asked = next;
            }
        }
        putOff.keySet().retainAll(messages);
        // Its question is gone, stopped or answered elsewhere: the card closes, whoever else asks.
        if (shown != null && (asked == null || !asked.is(shown.messageId, shown.step))) cardOpen = false;
        AssistantAnswers.Ended end = null;
        for (long chat : ends) end = answers.ended(chat);
        boolean waits = asked != null && isPutOff(asked);
        DockAssistant next;
        Doing does;
        if (asked != null && !waits) {
            next = new DockAssistant(DockAssistant.State.ASKS, false);
            does = does(asked.chatId, java.util.Objects.requireNonNull(answers.in(asked.chatId)).live);
        } else if (works != null) {
            next = new DockAssistant(DockAssistant.State.WORKS, waits);
            does = does(works.chatId, works.live);
        } else if (end != null) {
            next = new DockAssistant(end.failed() ? DockAssistant.State.FAILED : DockAssistant.State.DONE, waits);
            does = new Doing(end.chatId, null, null, false, end.failed() ? "" : end.words, "", 0L);
        } else {
            next = new DockAssistant(DockAssistant.State.REST, waits);
            does = NOTHING;
        }
        boolean same = next.equals(now), goesOn = !does.same(doing);
        now = next;
        doing = does;
        if (listener == null) return;
        if (!same) listener.onStatus(next);
        if (goesOn) listener.onDoing();
    }

    @VisibleForTesting
    boolean isCardOpen() {
        return cardOpen;
    }

    /** What a chat that is being answered does. */
    @NonNull
    static Doing does(long of, @NonNull Conversation.Live live) {
        AssistantJob.Step plan = live.job == null ? null : live.job.plan();
        String list = plan == null || plan.command.trim().isEmpty() ? null : plan.command.trim();
        AssistantJob.Step last = live.job == null ? null : live.job.last();
        return new Doing(of, list, last != null && last.kind == AssistantJob.Kind.PLAN ? null : last,
            last == null && (live.text == null || live.text.trim().isEmpty()), "", live.text == null ? "" : FirstWords.last(live.text), live.startedMs);
    }

    private boolean isPutOff(@NonNull AssistantAnswers.Asked question) {
        Integer step = putOff.get(question.messageId);
        return step != null && step == question.step;
    }
}
