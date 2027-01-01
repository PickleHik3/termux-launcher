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
    @NonNull private Doing doing = NOTHING;
    /** The first words of the answers of {@link #ends}, by chat. */
    private final Map<Long, String> endWords = new HashMap<>();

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
    private boolean onPage, cardOpen;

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
        // They may have chosen another model there.
        else if (listener != null) listener.onDoing();
    }

    /** The user has seen how the answers ended. */
    void forgetEnd() {
        main.removeCallbacks(seen);
        if (ends.isEmpty()) return;
        ends.clear();
        endWords.clear();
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

    /** Ends the answer the state is of. */
    void stop() {
        Conversation.Runner runner = engine.get();
        long of = chat();
        if (runner != null && of > 0L) runner.stop(of);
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
        cardOpen = open;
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
    public void onEnded(long chatId, long messageId, @NonNull String state, @NonNull String said) {
        boolean rests = refused.remove(messageId) != null;
        putOff.remove(messageId);
        // Tried again it is the same message, and its steps count from one.
        if (answered == messageId) answered = -1L;
        DockAssistant.State end = AssistantMessage.STATE_ERROR.equals(state) ? DockAssistant.State.FAILED
            : AssistantMessage.STATE_COMPLETE.equals(state) && !rests ? DockAssistant.State.DONE : null;
        ends.remove(chatId);
        endWords.remove(chatId);
        if (end != null) {
            ends.put(chatId, end);
            if (end == DockAssistant.State.DONE) endWords.put(chatId, FirstWords.of(said));
        }
        main.removeCallbacks(seen);
        if (onPage && !ends.isEmpty()) main.postDelayed(seen, SEEN_MS);
        read();
    }

    private void read() {
        Conversation.Runner runner = engine.get();
        // The question on the open card stays the one that is asked, whoever else asks meanwhile.
        Asked shown = cardOpen ? asked : null;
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
        if (shown != null && (asked == null || !asked.is(shown.messageId, shown.step))) cardOpen = false;
        DockAssistant.State end = null;
        for (Map.Entry<Long, DockAssistant.State> one : ends.entrySet()) {
            end = one.getValue();
            if (!works) chat = one.getKey();
        }
        boolean waits = asked != null && isPutOff(asked);
        DockAssistant.State state = asked != null && !waits ? DockAssistant.State.ASKS : works ? DockAssistant.State.WORKS
            : end != null ? end : DockAssistant.State.REST;
        DockAssistant next = new DockAssistant(state, waits);
        Doing does = does(runner, state);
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

    @NonNull
    private Doing does(@Nullable Conversation.Runner runner, @NonNull DockAssistant.State state) {
        return state == DockAssistant.State.REST ? NOTHING : does(runner, chat());
    }

    /** What the chat {@code of} does, or how it ended. */
    @NonNull
    private Doing does(@Nullable Conversation.Runner runner, long of) {
        Conversation.Live live = runner == null ? null : runner.live(of);
        if (live == null) {
            String words = endWords.get(of);
            return new Doing(of, null, null, false, words == null ? "" : words, "", 0L);
        }
        return does(of, live);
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

    private boolean isPutOff(@NonNull Asked question) {
        Integer step = putOff.get(question.messageId);
        return step != null && step == question.step;
    }
}
