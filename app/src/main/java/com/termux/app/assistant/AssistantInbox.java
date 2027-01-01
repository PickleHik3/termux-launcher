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
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * What waits for the user (ADR 0085): questions, and work that ended while they looked elsewhere, of the
 * Assistant's chats and of the agents in their panes. It asks nobody on a timer: the engine, from its first
 * answer on, and Shell watch tell it. How a chat ended is kept with the chats; the rest ends with the launcher's process, as the
 * questions themselves do. Main thread.
 */
public final class AssistantInbox implements AssistantEngine.Listener {

    /** An agent in one of the user's panes that asks or is done, and that they have not looked at since. */
    public static final class Pane {
        final int id;
        @NonNull final String agent;
        /** What its title bar says. */
        @NonNull final String name;
        /** As {@link OpenTerminal} has them. */
        final int workspace;
        @Nullable final String workspaceName;
        final boolean asks;

        public Pane(int id, @NonNull String agent, @NonNull String name, int workspace, @Nullable String workspaceName, boolean asks) {
            this.id = id;
            this.agent = agent;
            this.name = name;
            this.workspace = workspace;
            this.workspaceName = workspaceName;
            this.asks = asks;
        }
    }

    public interface Panes {
        @NonNull List<Pane> waiting();

        /** Shows the pane to the user; false when it is gone. */
        boolean goTo(int id);
    }

    /** Where it is kept how a chat ended. The calls return at once. */
    interface Ends {
        /** {@code written} runs on the main thread once it is kept. */
        void add(@NonNull AssistantChatStore.End end, @NonNull Runnable written);

        /** As {@link #add}, unless the chat ended again since. */
        void restore(@NonNull AssistantChatStore.End end, @NonNull Runnable written);

        void remove(long chatId, @NonNull Runnable written);
    }

    public interface Listener {
        void onInbox();
    }

    private static final String PANE = "pane ";

    /** One that waits: of a chat, or of a pane. */
    static final class Row {
        final boolean needs;
        /** The chat's id, or 0 for a pane's. */
        final long chatId;
        @Nullable final Pane pane;
        /** What a chat asks; null for one that ended. */
        @Nullable final AssistantStatus.Asked asked;
        /** How a chat ended; null for one that asks. */
        @Nullable final AssistantChatStore.End end;
        final long sinceMs;

        private Row(@NonNull AssistantStatus.Asked asked, long sinceMs) {
            this(true, asked.chatId, null, asked, null, sinceMs);
        }

        private Row(@NonNull AssistantChatStore.End end) {
            this(false, end.chatId, null, null, end, end.endedMs);
        }

        private Row(@NonNull Pane pane, long sinceMs) {
            this(pane.asks, 0L, pane, null, null, sinceMs);
        }

        private Row(boolean needs, long chatId, @Nullable Pane pane, @Nullable AssistantStatus.Asked asked,
                    @Nullable AssistantChatStore.End end, long sinceMs) {
            this.needs = needs;
            this.chatId = chatId;
            this.pane = pane;
            this.asked = asked;
            this.end = end;
            this.sinceMs = sinceMs;
        }

        /** Whose it is: the next question of the same chat has the same one. */
        @NonNull
        String key() {
            return pane != null ? PANE + pane.id : "chat " + chatId;
        }

        /** What waits there: another question is another. */
        @NonNull
        String what() {
            return pane != null ? pane.asks ? "asks" : "done"
                : asked != null ? asked.messageId + " " + asked.step : "end " + (end == null ? 0L : end.endedMs);
        }
    }

    /** What the user put aside, and until when. */
    private static final class Aside {
        final String what;
        final long untilMs;

        Aside(@NonNull String what, long untilMs) {
            this.what = what;
            this.untilMs = untilMs;
        }
    }

    private static final AssistantInbox SHARED = new AssistantInbox(AssistantEngine::started, System::currentTimeMillis);

    @NonNull
    public static AssistantInbox shared() {
        return SHARED;
    }

    private final Supplier<? extends Conversation.Runner> engine;
    private final LongSupplier clock;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable due = this::look;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Map<String, Aside> aside = new HashMap<>();
    /** When each question and each pane's news came, by {@link Row#key} and {@link Row#what}. */
    private final Map<String, Long> since = new HashMap<>();
    @Nullable private Ends ends;
    @Nullable private Panes panes;
    /**
     * Whether a pane that is not among them waits no more: an activity that was built again, as for another
     * theme, first has to read what its shells show.
     */
    private boolean panesKnown;
    static final long PANES_READ_MS = 15_000L;
    private final Runnable panesRead = () -> {
        panesKnown = true;
        look();
    };
    /** What they had when a mark last changed: an answer being written is told of many times a second. */
    private List<Pane> waiting = Collections.emptyList();
    /** What waits, but for how chats ended, and what is put aside of it. */
    private List<Row> now = Collections.emptyList();
    private String told = "";
    /** The chat the page shows, 0 for none, and whether the launcher is in front at all. */
    private long onPage;
    private boolean inFront;
    private final List<AssistantChatStore.End> endedAway = new ArrayList<>();

    @VisibleForTesting
    AssistantInbox(@NonNull Supplier<? extends Conversation.Runner> engine, @NonNull LongSupplier clock) {
        this.engine = engine;
        this.clock = clock;
    }

    public void addListener(@NonNull Listener listener) {
        listeners.add(listener);
        look();
    }

    public void removeListener(@NonNull Listener listener) {
        listeners.remove(listener);
    }

    void setEnds(@Nullable Ends ends) {
        this.ends = ends;
    }

    public void setPanes(@Nullable Panes panes) {
        this.panes = panes;
        panesKnown = false;
        main.removeCallbacks(panesRead);
        if (panes != null) main.postDelayed(panesRead, PANES_READ_MS);
        panesChanged();
    }

    /** {@code panes} are gone; what took their place stays. */
    public void dropPanes(@NonNull Panes panes) {
        if (this.panes == panes) setPanes(null);
    }

    /** A pane's mark changed. */
    public void panesChanged() {
        waiting = panes == null ? Collections.emptyList() : panes.waiting();
        look();
    }

    /** The page shows {@code chatId}, 0 for none: its user sees how it ends. */
    void setOnPage(long chatId) {
        if (onPage == chatId) return;
        onPage = chatId;
        seen();
        look();
    }

    /** The launcher is what the user looks at, or no longer. */
    public void setInFront(boolean inFront) {
        if (this.inFront == inFront) return;
        this.inFront = inFront;
        endedAway.clear();
        seen();
        look();
    }

    boolean isInFront() {
        return inFront;
    }

    private void seen() {
        if (ends != null && inFront && onPage > 0L) ends.remove(onPage, this::tell);
    }

    /** Whether the user looks at the chat now. */
    boolean isSeen(long chatId) {
        return inFront && chatId > 0L && onPage == chatId;
    }

    /** How many wait for the user's answer, the chat they look at left out. */
    int needs() {
        int n = 0;
        for (Row row : now) if (row.needs && !isSeen(row.chatId)) n++;
        return n;
    }

    /** The chats that ask, those put aside too. */
    @NonNull
    List<AssistantStatus.Asked> asking() {
        List<AssistantStatus.Asked> asking = new ArrayList<>();
        Conversation.Runner runner = engine.get();
        if (runner == null) return asking;
        for (long chat : runner.generatingChats()) {
            Conversation.Live live = runner.live(chat);
            AssistantJob job = live == null ? null : live.job;
            if (job != null && job.asks()) asking.add(new AssistantStatus.Asked(chat, live.messageId, job.steps.size(), job.last()));
        }
        return asking;
    }

    /** The chats being answered that ask nothing, the one that began first first. */
    @NonNull
    List<Long> working() {
        Conversation.Runner runner = engine.get();
        List<Long> works = new ArrayList<>(runner == null ? Collections.emptyList() : runner.generatingChats());
        for (AssistantStatus.Asked each : asking()) works.remove(each.chatId);
        return works;
    }

    /** How chats ended since the user left the launcher, the last one last. */
    @NonNull
    List<AssistantChatStore.End> endedAway() {
        return endedAway;
    }

    /** All that waits, with how the chats of {@code ended} did: what needs the user first, and the newest first. */
    @NonNull
    List<Row> rows(@NonNull List<AssistantChatStore.End> ended) {
        List<Row> rows = new ArrayList<>(now);
        long at = clock.getAsLong();
        Set<Long> works = new HashSet<>();
        Conversation.Runner runner = engine.get();
        if (runner != null) works.addAll(runner.generatingChats());
        for (AssistantChatStore.End end : ended) if (end.laterMs <= at && !works.contains(end.chatId)) rows.add(new Row(end));
        rows.sort((a, b) -> a.needs != b.needs ? a.needs ? -1 : 1 : Long.compare(b.sinceMs, a.sinceMs));
        return rows;
    }

    /** Takes it off the list; another question of the same chat or pane comes back by itself. Returns what undoes it. */
    @NonNull
    Runnable remove(@NonNull Row row) {
        if (row.end != null) {
            if (ends != null) ends.remove(row.chatId, this::tell);
            return () -> {
                if (ends != null && !isSeen(row.chatId)) ends.restore(row.end, this::tell);
            };
        }
        putAside(row, Long.MAX_VALUE);
        return () -> {
            aside.remove(row.key());
            look();
        };
    }

    /** Hides it until {@code untilMs}, by the clock. */
    void later(@NonNull Row row, long untilMs) {
        if (row.end == null) {
            putAside(row, untilMs);
            return;
        }
        if (ends != null) ends.add(row.end.later(untilMs), this::tell);
        main.postDelayed(this::tell, Math.max(0L, untilMs - clock.getAsLong()));
    }

    private void putAside(@NonNull Row row, long untilMs) {
        aside.put(row.key(), new Aside(row.what(), untilMs));
        look();
    }

    /** Shows the pane to the user; false when it is gone, and off the list then. */
    boolean goTo(@NonNull Pane pane) {
        if (panes != null && panes.goTo(pane.id)) return true;
        panesChanged();
        return false;
    }

    @Override
    public void onMessageChanged(long chatId, long messageId) {
        look();
    }

    @Override
    public void onChatsChanged() {
        look();
    }

    @Override
    public void onEnded(long chatId, long messageId, @NonNull String state, @NonNull String said) {
        // Stopped is what the user said themselves.
        boolean news = AssistantMessage.STATE_COMPLETE.equals(state) || AssistantMessage.STATE_ERROR.equals(state);
        if (news && !isSeen(chatId)) {
            AssistantChatStore.End end = new AssistantChatStore.End(chatId, state, clock.getAsLong(), 0L);
            endedAway.removeIf(each -> each.chatId == chatId);
            if (!inFront) endedAway.add(end);
            if (ends != null) ends.add(end, this::tell);
        }
        look();
    }

    private void look() {
        long at = clock.getAsLong(), next = Long.MAX_VALUE;
        List<Row> all = new ArrayList<>();
        for (AssistantStatus.Asked asked : asking()) all.add(new Row(asked, 0L));
        for (Pane pane : waiting) all.add(new Row(pane, 0L));
        List<Row> shown = new ArrayList<>();
        Set<String> keys = new HashSet<>(), news = new HashSet<>();
        for (Row row : all) {
            String id = row.key() + " " + row.what();
            keys.add(row.key());
            news.add(id);
            since.putIfAbsent(id, at);
            Aside put = aside.get(row.key());
            if (put != null && put.what.equals(row.what()) && put.untilMs > at) {
                next = Math.min(next, put.untilMs);
                continue;
            }
            aside.remove(row.key());
            long from = Objects.requireNonNull(since.get(id));
            shown.add(row.pane != null ? new Row(row.pane, from) : new Row(Objects.requireNonNull(row.asked), from));
        }
        since.keySet().removeIf(id -> !news.contains(id) && (panesKnown || !id.startsWith(PANE)));
        aside.keySet().removeIf(key -> !keys.contains(key) && (panesKnown || !key.startsWith(PANE)));
        now = shown;
        main.removeCallbacks(due);
        if (next != Long.MAX_VALUE) main.postDelayed(due, next - at);
        StringBuilder is = new StringBuilder().append(needs()).append(inFront).append(inFront ? onPage : 0L).append(working());
        for (Row row : shown) is.append('\n').append(row.key()).append(' ').append(row.what());
        if (is.toString().equals(told)) return;
        told = is.toString();
        tell();
    }

    private void tell() {
        for (Listener listener : listeners) listener.onInbox();
    }
}
