package com.termux.app.assistant;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;


import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.Executor;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

/**
 * The Assistant page's conversation: which chat is open, its messages, the questions just sent,
 * the answer the person stopped or that failed, the delete that can still be undone, and the
 * chat lists. The page asks it to send, stop, retry, open, start anew, delete and undo, and draws
 * from {@link #snapshot()}; nothing here touches a view. It reaches storage and the model through
 * two ports ({@link Store}, {@link Runner}), so its rules run in tests against in-memory fakes.
 *
 * <p>Threading: every method and every {@link Observer} call is on the main thread. Reads of the
 * store run on the {@code io} executor, one at a time, and land on {@code main} in the order they
 * were asked. The engine keeps its own executors; it reports to this module on main.
 */
final class Conversation {

    /** The preference that holds the open chat's id, in the page's preferences. */
    static final String KEY_CHAT = "chat";

    /** The saved chats. {@link AssistantChatStore} is the production adapter; any thread may call it. */
    interface Store {
        /** A new empty chat, with the id of {@link #nextChatId}; its id, or -1 when it could not be made. */
        long createChat(long nowMs);

        /** The id the next chat of the user's will have; -1 where nobody can say. */
        default long nextChatId() {
            return -1L;
        }

        @Nullable AssistantChat chat(long id);

        /** Chats newest first, those whose title or text holds {@code query} when it is not null. */
        @NonNull List<AssistantChat> listChats(@Nullable String query);

        /** Every chat, those too that {@link #listChats} leaves out. */
        @NonNull default List<AssistantChat> allChats() {
            return listChats(null);
        }

        @NonNull List<AssistantChat> latestChats(int n);

        /** The chat's messages, oldest first. */
        @NonNull List<AssistantMessage> messages(long chatId);

        @Nullable AssistantMessage message(long messageId);

        void deleteChat(long chatId);

        /** {@code chats}, and the chats of the coding agents they gave work to: these are part of them. */
        @NonNull default Set<Long> withAgents(@NonNull Collection<Long> chats) {
            return new LinkedHashSet<>(chats);
        }

        /** How chats ended that their user has not looked at since, the newest first. */
        @NonNull default List<AssistantChatStore.End> ends() {
            return Collections.emptyList();
        }
    }

    /** What answers the questions. {@link AssistantEngine} is the production adapter. */
    interface Runner {
        /** Starts the answer to {@code text}; false when the chat already has one running or the text is empty. */
        boolean send(long chatId, @NonNull String text);

        /** {@link #send(long, String)} with files. */
        default boolean send(long chatId, @NonNull String text, @NonNull List<File> images) {
            return images.isEmpty() && send(chatId, text);
        }

        /** Keeps the question until the model can answer it and the chat's own answer has ended. */
        boolean hold(long chatId, @NonNull String text);

        /** {@link #hold(long, String)} with files. */
        default boolean hold(long chatId, @NonNull String text, @NonNull List<File> images) {
            return images.isEmpty() && hold(chatId, text);
        }

        /** Sends the question into the answer the chat is writing; false when none is there that takes it. */
        default boolean steer(long chatId, @NonNull String text, @NonNull List<File> images) {
            return false;
        }

        /** What was steered into the chat's answer and has not reached the model, oldest first. */
        @NonNull default List<AssistantEngine.Sent> queued(long chatId) {
            return Collections.emptyList();
        }

        /** Takes back the newest of those that says {@code text}; null when there is none. */
        @Nullable default AssistantEngine.Sent takeBack(long chatId, @NonNull String text) {
            return null;
        }

        /** Takes back all of those, and returns them. */
        @NonNull default List<AssistantEngine.Sent> takeAllBack(long chatId) {
            return Collections.emptyList();
        }

        /** The folder of the user's the chat works in, null for its own. Off the main thread. */
        @Nullable default String folder(long chatId) {
            return null;
        }

        /** Where {@code path} leads in a chat that works in {@code folder}, null for its own, or in the sandbox; null where nobody can say. */
        @Nullable default File leads(long chatId, @Nullable String folder, boolean sandbox, @NonNull String path) {
            return null;
        }

        /** Gives the chat a folder of the user's to work in, null for its own again; false when it cannot. Off the main thread. */
        default boolean setFolder(long chatId, @Nullable String path) {
            return false;
        }

        /** The coding agent that answers in the chat; null where the Assistant does. Off the main thread. */
        @Nullable default StartedAgent agentOf(long chatId) {
            return null;
        }

        /** What the chat's agent answers with, from its next turn on. Off the main thread. */
        default void setAgentPick(long chatId, @NonNull AgentPick pick) {
        }

        /** A new chat with {@code pick}, in {@code folder} of the user's or, for null, in its own. Below 0 when it cannot be. Off the main thread. */
        default long beginWith(@NonNull AgentPick pick, @Nullable String folder) {
            return -1L;
        }

        /** Whether the chat's commands run in the sandbox. Off the main thread. */
        default boolean inSandbox(long chatId) {
            return false;
        }

        /** Puts the chat in the sandbox or takes it out; false when it cannot now. Off the main thread. */
        default boolean setInSandbox(long chatId, boolean in) {
            return false;
        }

        /** What was steered into the chat's answers and reached their model, by answer. Off the main thread. */
        @NonNull default Map<Long, List<AssistantEngine.Steered>> steeredIn(long chatId) {
            return Collections.emptyMap();
        }

        boolean retry(long messageId);

        /** Stops the answer running in this chat, no other. */
        void stop(long chatId);

        /** While chats are set aside, their waiting questions take no turn; let back in, they wait as before. */
        void setAside(@NonNull Collection<Long> chats, boolean aside);

        void setModelReady(boolean ready);

        void addListener(@NonNull AssistantEngine.Listener listener);

        void removeListener(@NonNull AssistantEngine.Listener listener);

        /** The chats being answered, the one that began first first. */
        @NonNull List<Long> generatingChats();

        boolean isGenerating(long chatId);

        /** The message being written in the chat, or 0. */
        long generatingMessageId(long chatId);

        /** The answer being written in the chat, as it stands now; null for none. */
        @Nullable Live live(long chatId);

        /** What that answer has done so far; null for nothing, and for none. */
        @Nullable default AssistantJob liveJob(long chatId) {
            Live live = live(chatId);
            return live == null ? null : live.job;
        }

        /** What a waiting answer waits for. */
        @NonNull default Waits waits(long messageId) {
            return Waits.FOR_MODEL;
        }

        /** Those of the agents chat {@code parent} started that are at no work and not done with it either, and why. Off the main thread. */
        @NonNull default Map<Long, Work> offWork(long parent) {
            return Collections.emptyMap();
        }

        /** The first question of a new chat is about to go out. */
        default void chatBegun(long chatId) {
        }

        /** A chat was deleted for good: what was kept for it goes, and what was made in it when {@code files}. */
        default void chatDeleted(long chatId, boolean files) {
        }
    }


    /** An answer being written, as it stood at one moment. */
    static final class Live {
        /** The message it is; 0 while it does not stand in the store. */
        final long messageId;
        /** Its text, exactly as received so far; null once it has ended. */
        @Nullable final String text;
        /** What it thought so far; "" for nothing. */
        @NonNull final String thinking;
        @NonNull final AssistantEngine.AnswerPhase phase;
        /** When its model began on it; 0 while it waits or loads. */
        final long startedMs;
        /** What it has done so far; null for an answer that takes no steps. */
        @Nullable final AssistantJob job;
        /** The summary of the notifications it is, with the lines that have come; null for any other. */
        @Nullable final AssistantMissed missed;
        /** The model writing it is known, and is not asked for its mood. */
        final boolean moodless;
        /** The coding agent that writes it; null for the Assistant. */
        @Nullable final StartedAgent by;

        Live(long messageId, @Nullable String text, @NonNull String thinking, @NonNull AssistantEngine.AnswerPhase phase, long startedMs,
             @Nullable AssistantJob job, @Nullable AssistantMissed missed, boolean moodless, @Nullable StartedAgent by) {
            this.messageId = messageId;
            this.text = text;
            this.thinking = thinking;
            this.phase = phase;
            this.startedMs = startedMs;
            this.job = job;
            this.missed = missed;
            this.moodless = moodless;
            this.by = by;
        }
    }

    /** What a question that is not answered yet waits for. */
    static final class Waits {
        enum What {
            /** The model: on its way to the phone, being loaded, or none is chosen. */
            MODEL,
            /** The answer of {@link #chatId}, which has the phone's model. */
            ANSWER,
            /** The user's word in {@link #chatId}: as many chats are at work as may be, and that one waits for them. */
            USER,
            /** One of the chats at work: they are as many as may be. */
            PLACE,
            /** The answer this very chat is writing. */
            THIS_ANSWER
        }

        static final Waits FOR_MODEL = new Waits(What.MODEL, -1L);

        @NonNull final What what;
        final long chatId;

        Waits(@NonNull What what, long chatId) {
            this.what = what;
            this.chatId = chatId;
        }
    }

    /** What a chat that is being answered does; and how an agent's last answer broke off, which its line in the chat that gave it work says. */
    enum Work { WORKS, ASKS, WAITS, STOPPED, FAILED }

    /** Where the open chat is remembered between launches. */
    interface Memory {
        long load();

        /** A chat id to remember, or -1 to forget. */
        void save(long chatId);
    }

    /** What changed, so the page redraws no more than it must. */
    enum Change {
        /** The thread's chat, messages, title or pending questions changed: redraw. */
        THREAD,
        /** The answer being written grew: redraw on the next frame. */
        STREAMED,
        /** The chats may have changed: reload the Chats list if it is open. */
        LISTS
    }

    /** What the page hears. All calls are on the main thread. */
    interface Observer {
        void onChanged(@NonNull Change change);

        /** The newest chats, those being deleted left out. */
        void onRecent(@NonNull List<AssistantChat> latest);

        void onChatList(@NonNull ChatList list);

        /** A question was handed over: {@code accepted} false means it was not taken and goes back to the field. */
        void onSent(@NonNull String text, @NonNull List<File> images, boolean accepted);

        /** The folder that was asked for is none, or cannot be the chat's now. */
        default void onFolderRefused() { }
    }

    /** The one picture the page draws from; immutable, built by {@link #snapshot()}. */
    static final class Snapshot {
        final long chatId;
        @NonNull final String title;
        @NonNull final List<AssistantMessage> messages;
        final int cutIndex;
        /** Questions just handed to the engine that the store does not hold yet, oldest first. */
        @NonNull final List<String> pending;
        /** Sent into the answer being written, and not with its model yet, oldest first. */
        @NonNull List<AssistantEngine.Sent> queued = Collections.emptyList();
        /** The folder of the user's the chat works in; null for its own. */
        @Nullable String folder;
        /** The id its own folder is named by, that of the chat to come included; -1 until that is read. */
        long ownId = -1L;
        /** The chat's commands run in the sandbox. */
        boolean sandbox;
        /** The coding agent that answers here, or is to in the chat to come; null where the Assistant does. */
        @Nullable StartedAgent agent;
        /** The title of the chat that started it; null for none. */
        @Nullable String startedIn;
        /** The chats at work. */
        @NonNull Map<Long, Work> work = Collections.emptyMap();
        /** What was sent into an answer and is with its model, by answer. */
        @NonNull Map<Long, List<AssistantEngine.Steered>> steered = Collections.emptyMap();
        /** The message being written in this chat, or 0. */
        final long generatingId;
        /** An answer runs, in the open chat. */
        final boolean generatingHere;
        /** Its text so far; null when none runs. */
        @Nullable final String liveText;
        @NonNull final AssistantEngine.AnswerPhase phase;
        /** What the running answer of this chat has done in the terminal so far; null for nothing. */
        @Nullable AssistantJob job;
        /** The summary the running answer of this chat is; null for any other answer. */
        @Nullable AssistantMissed missed;
        /** What it thought so far; "" for nothing, and when none runs. */
        @NonNull String liveThinking = "";
        /** When its model began on it, 0 while it waits or loads. */
        long startedMs;
        /** The model writing the running answer of this chat says no mood: the face shows what it is doing. */
        boolean moodless;
        /** What this chat's waiting questions wait for, and the title of the chat it names; null when none waits. */
        @Nullable Waits waits;
        @NonNull String waitsTitle = "";
        /** The chat is being made for its first question, which goes out then. */
        boolean beginning;
        /** The answer has just ended and the store is being read for how: what is on screen stands till then. */
        boolean ending;

        Snapshot(long chatId, @NonNull String title, @NonNull List<AssistantMessage> messages, int cutIndex,
                 @NonNull List<String> pending, long generatingId, boolean generatingHere,
                 @Nullable String liveText, @NonNull AssistantEngine.AnswerPhase phase) {
            this.chatId = chatId;
            this.title = title;
            this.messages = messages;
            this.cutIndex = cutIndex;
            this.pending = pending;
            this.generatingId = generatingId;
            this.generatingHere = generatingHere;
            this.liveText = liveText;
            this.phase = phase;
        }

        /** No text of the answer has arrived yet (or none runs): the request is still waiting. */
        boolean liveEmpty() {
            return liveText == null || liveText.isEmpty();
        }

        boolean contains(long messageId) {
            return find(messageId) != null;
        }

        @Nullable
        AssistantMessage find(long messageId) {
            AssistantMessage found = null;
            for (AssistantMessage m : messages) if (m.id == messageId) found = m;
            return found;
        }

        /** The store calls the newest answer streaming and nobody writes it: read it again. */
        boolean staleStreaming() {
            return generatingId == 0L && !messages.isEmpty()
                && AssistantMessage.STATE_STREAMING.equals(messages.get(messages.size() - 1).state);
        }
    }

    /** What a chat's line in the list shows under its title. */
    static final class Preview {
        @NonNull final String text;
        /** {@link #text} is the line around the searched words. */
        final boolean match;
        /** Its last question is not answered yet and waits. */
        final boolean waits;

        Preview(@NonNull String text, boolean match, boolean waits) {
            this.text = text;
            this.match = match;
            this.waits = waits;
        }
    }

    /** The Chats list or its History page: grouped chats, a preview each, whether any chat exists at all, and the query. */
    static final class ChatList {
        @NonNull final List<AssistantChatGroups.Item> items;
        @NonNull final Map<Long, Preview> previews;
        final boolean anyChats;
        @NonNull final String query;
        /** The older chats, not the newest. */
        final boolean history;
        /** For what waits for the user: how chats ended, and every chat by its id. Empty in a search and on History. */
        @NonNull final List<AssistantChatStore.End> ends;
        @NonNull final Map<Long, AssistantChat> chats;

        ChatList(@NonNull List<AssistantChatGroups.Item> items, @NonNull Map<Long, Preview> previews,
                 boolean anyChats, @NonNull String query, boolean history,
                 @NonNull List<AssistantChatStore.End> ends, @NonNull Map<Long, AssistantChat> chats) {
            this.ends = ends;
            this.chats = chats;
            this.history = history;
            this.items = items;
            this.previews = previews;
            this.anyChats = anyChats;
            this.query = query;
        }
    }

    /** How a request ended, as the store has it. */
    interface EndReader {
        void onEnd(long messageId, @Nullable String state, boolean noMatchCard);
    }

    static final int RECENT = 5;
    private static final int PREVIEW_LIMIT = 200;

    private final Store store;
    private final Runner runner;
    private final Memory memory;
    private final IntSupplier windowTokens;
    private final Executor io;
    private final Executor main;
    private final LongSupplier clock;
    private final AssistantEngine.Listener runnerListener = new AssistantEngine.Listener() {
        @Override public void onMessageChanged(long chat, long messageId) { Conversation.this.onMessageChanged(chat, messageId); }
        @Override public void onChatsChanged() { Conversation.this.onChatsChanged(); }
        @Override public void onSendRejected(long chat, @NonNull String text) { Conversation.this.onSendRejected(chat, text, Collections.emptyList()); }
        @Override public void onSendRejected(long chat, @NonNull String text, @NonNull List<File> images) { Conversation.this.onSendRejected(chat, text, images); }
        @Override public void onHandled(long chat, @NonNull String text) { Conversation.this.onHandled(chat, text); }
        @Override public void onQueueChanged(long chat) { if (chat == chatId) reload(); }
    };
    @Nullable private Observer observer;

    private long chatId = -1L;
    /** The id the chat to come will have; -1 until it is read. */
    private long nextId = -1L;
    private List<AssistantMessage> messages = Collections.emptyList();
    private Map<Long, List<AssistantEngine.Steered>> steered = Collections.emptyMap();
    /** What waited to be steered in when {@link #steered} was read: none is on its way to its place and in neither. */
    private List<AssistantEngine.Sent> queued = Collections.emptyList();
    /** The open chat's folder of the user's; for the chat to come, the one it is to have. */
    @Nullable private String folder;
    /** The same for the sandbox. */
    private boolean sandbox;
    @Nullable private StartedAgent agent;
    /** Who answers in the chats to come; null for the Assistant. */
    @Nullable private AgentPick next;
    @Nullable private String startedIn;
    /** Chats that are being made for a question. */
    private int beginning;
    private int cutIndex = -1;
    private String title = "";
    private List<String> pending = Collections.emptyList();
    private int pendingBase;
    private int loadSeq;
    private boolean restored;
    private boolean modelReady;
    /** The {@link #work()} the page was last told of. */
    private Map<Long, Work> toldWork = Collections.emptyMap();
    /** The agents the open chat started whose last answer broke off. */
    private Map<Long, Work> offWork = Collections.emptyMap();
    /** The answer last seen being written here, until the store was read after its end. */
    private long wroteId;
    /** The stale answer the store was last read again for ({@link #rereadStale}); 0 for none. */
    private long rereadFor;
    /** The chat a waiting question names, and its title. */
    private long waitsChatId = -1L;
    private String waitsTitle = "";
    private boolean awaitingModel;
    private long stoppedId;
    private long failedId;
    /** The chats deleted together that can still come back. */
    private Set<Long> deleted = Collections.emptySet();
    /** The one of them that was open, or -1. */
    private long deletedOpen = -1L;
    /** What was made in them goes too, once they do. */
    private boolean deletedFiles;

    Conversation(@NonNull Store store, @NonNull Runner runner, @NonNull Memory memory,
                 @NonNull IntSupplier windowTokens, @NonNull Executor io, @NonNull Executor main,
                 @NonNull LongSupplier clock) {
        this.store = store;
        this.runner = runner;
        this.memory = memory;
        this.windowTokens = windowTokens;
        this.io = io;
        this.main = main;
        this.clock = clock;
    }

    /** The chat the page last had open, as saved; -1 for none. Readable without a Conversation. */
    static long savedOpenChat(@NonNull SharedPreferences prefs) {
        return prefs.getLong(KEY_CHAT, -1L);
    }

    /** A {@link Memory} kept in {@code prefs}. */
    @NonNull
    static Memory memoryIn(@NonNull SharedPreferences prefs) {
        return new Memory() {
            @Override public long load() { return savedOpenChat(prefs); }
            @Override public void save(long chatId) {
                if (chatId > 0) prefs.edit().putLong(KEY_CHAT, chatId).apply();
                else prefs.edit().remove(KEY_CHAT).apply();
            }
        };
    }

    void setObserver(@Nullable Observer observer) {
        this.observer = observer;
    }

    // ------------------------------------------------------------------------ lifecycle

    /** The page is on screen: the saved chat opens (once), the engine is listened to, the thread and recent chats are read. */
    void attach() {
        if (!restored) {
            restored = true;
            chatId = memory.load();
        }
        runner.addListener(runnerListener);
        reload();
        loadRecent();
    }

    /** The page left the screen: the engine is no longer listened to, and a delete still waiting is made final. */
    void detach() {
        runner.removeListener(runnerListener);
        commitDelete();
    }

    // ------------------------------------------------------------------------ the picture

    @NonNull
    Snapshot snapshot() {
        Live live = chatId > 0 ? runner.live(chatId) : null;
        boolean here = live != null;
        long writing = here ? live.messageId : 0L;
        Snapshot now = new Snapshot(chatId, title, messages, cutIndex, pending, writing, here,
            writing == 0L ? null : live.text, here ? live.phase : AssistantEngine.AnswerPhase.NONE);
        if (writing != 0L) {
            wroteId = writing;
            now.job = live.job;
            now.missed = live.missed;
            now.moodless = live.moodless;
            now.startedMs = live.startedMs;
            now.liveThinking = live.thinking;
        } else {
            now.ending = wroteId != 0L && now.staleStreaming() && messages.get(messages.size() - 1).id == wroteId;
        }
        now.beginning = beginning > 0;
        now.folder = folder;
        now.ownId = chatId > 0L ? chatId : nextId;
        now.sandbox = sandbox;
        now.agent = chatId > 0 ? agent : next == null ? null : StartedAgent.toCome(next);
        now.startedIn = startedIn;
        now.work = new LinkedHashMap<>(offWork);
        now.work.putAll(work());
        now.steered = steered;
        if (here) now.queued = queued;
        AssistantMessage waiting = firstWaiting(messages);
        if (waiting != null) {
            now.waits = here && waiting.id != writing ? new Waits(Waits.What.THIS_ANSWER, -1L) : runner.waits(waiting.id);
            if (now.waits.chatId == waitsChatId) now.waitsTitle = waitsTitle;
        }
        return now;
    }

    /** The chats being answered now, and which of them wait for the user's word. */
    @NonNull
    Map<Long, Work> work() {
        Map<Long, Work> work = new LinkedHashMap<>();
        for (long chat : runner.generatingChats()) {
            AssistantJob job = runner.liveJob(chat);
            work.put(chat, job != null && job.asks() ? Work.ASKS : Work.WORKS);
        }
        return work;
    }

    @Nullable
    private static AssistantMessage firstWaiting(@NonNull List<AssistantMessage> messages) {
        for (AssistantMessage m : messages) if (AssistantMessage.STATE_WAITING.equals(m.state)) return m;
        return null;
    }

    /** The open chat's id, or -1 for none. */
    long openChatId() {
        return chatId;
    }

    /** Whether any answer runs, in any chat. */
    boolean isGenerating() {
        return !runner.generatingChats().isEmpty();
    }

    /** Whether the open chat is being answered. */
    boolean isGeneratingHere() {
        return chatId > 0 && runner.isGenerating(chatId);
    }

    private boolean contains(long messageId) {
        for (AssistantMessage m : messages) if (m.id == messageId) return true;
        return false;
    }

    private void changed(@NonNull Change change) {
        Observer o = observer;
        if (o != null) o.onChanged(change);
    }

    // ---------------------------------------------------------------------- engine events

    /** A chat that is not open is not being answered: when that is an agent's, its line here says that it waits, or how it went. */
    private void readOffWork() {
        final long id = chatId;
        io.execute(() -> {
            Map<Long, Work> now = runner.offWork(id);
            main.execute(() -> {
                if (id != chatId || now.equals(offWork)) return;
                offWork = now;
                changed(Change.STREAMED);
            });
        });
    }

    private void onMessageChanged(long changedChat, long messageId) {
        Map<Long, Work> work = work();
        if (!work.equals(toldWork)) {
            toldWork = work;
            changed(Change.LISTS);
            if (changedChat != chatId) changed(Change.STREAMED);
        }
        if (changedChat != chatId) {
            if (chatId > 0L && !work.containsKey(changedChat)) readOffWork();
            return;
        }
        if (messageId == runner.generatingMessageId(chatId) && contains(messageId)) changed(Change.STREAMED);
        else reload();
    }

    /**
     * An accepted question never reached the store (its chat is gone): its bubble goes, if it had
     * one (a held question has none until stored), and the text goes back to the composer.
     */
    private void onSendRejected(long rejectedChat, @NonNull String text, @NonNull List<File> images) {
        if (rejectedChat != chatId) return;
        dropPending(text);
        sent(text, images, false);
    }

    /** An extension dealt with the question itself: its bubble goes, and nothing is handed back. */
    private void onHandled(long handledChat, @NonNull String text) {
        if (handledChat != chatId) return;
        dropPending(text);
        reload();
    }

    private void dropPending(@NonNull String text) {
        int at = pending.indexOf(text);
        if (at < 0) return;
        List<String> next = new ArrayList<>(pending);
        next.remove(at);
        pending = next;
        changed(Change.THREAD);
    }

    private void onChatsChanged() {
        loadRecent();
        changed(Change.LISTS);
        reload();
    }

    // -------------------------------------------------------------------------- switching

    /**
     * The one reset: this chat is open and nothing of the last one stays (messages, cut, title,
     * questions just sent). A load in flight for the old chat is dropped, and the choice is saved.
     */
    private void switchTo(long id) {
        chatId = id;
        messages = Collections.emptyList();
        steered = Collections.emptyMap();
        queued = Collections.emptyList();
        folder = null;
        sandbox = false;
        agent = null;
        offWork = Collections.emptyMap();
        startedIn = null;
        cutIndex = -1;
        title = "";
        pending = Collections.emptyList();
        pendingBase = 0;
        wroteId = 0L;
        loadSeq++;
        memory.save(id);
    }

    /** Reads the id the chat to come will have, where it is not known yet. */
    private void readNext() {
        if (nextId > 0L) return;
        io.execute(() -> {
            long next = store.nextChatId();
            main.execute(() -> {
                if (next == nextId) return;
                nextId = next;
                if (chatId <= 0) changed(Change.THREAD);
            });
        });
    }

    /** An empty chat: the next question makes it. */
    void newChat() {
        startedNew();
        switchTo(-1L);
        readNext();
        loadRecent();
        changed(Change.THREAD);
    }

    /** New chats are held with {@code pick}, or the Assistant for null. One that is open stays whose it is. */
    void setNext(@Nullable AgentPick pick) {
        if (Objects.equals(pick, next)) return;
        next = pick;
        // An agent brings its own programs, and none of them runs in there.
        if (pick != null && chatId <= 0) sandbox = false;
        if (chatId <= 0) changed(Change.THREAD);
    }

    /** The agent of the open chat answers as {@code pick} says from its next turn on; nothing where another agent answers, or none. */
    void setAgentPick(@NonNull AgentPick pick) {
        long id = chatId;
        if (id <= 0 || agent == null || agent.kind != pick.kind || agent.pick().equals(pick)) return;
        agent = agent.with(pick);
        io.execute(() -> runner.setAgentPick(id, pick));
        // One that was read before that does not land on it.
        reload();
        changed(Change.THREAD);
    }

    void open(long id) {
        startedNew();
        switchTo(id);
        reload();
        changed(Change.THREAD);
    }

    /** Reads the open chat again; what lands replaces the thread unless the chat changed meanwhile. */
    void reload() {
        final int seq = ++loadSeq;
        final long id = chatId;
        final boolean writing = id > 0 && runner.isGenerating(id);
        io.execute(() -> {
            // The queue first: one that reaches the model between the two reads is then in its place, never in neither.
            List<AssistantEngine.Sent> waits = id > 0 ? runner.queued(id) : Collections.<AssistantEngine.Sent>emptyList();
            String works = id > 0 ? runner.folder(id) : null;
            boolean boxed = id > 0 && runner.inSandbox(id);
            long next = id > 0 ? -1L : store.nextChatId();
            StartedAgent answers = id > 0 ? runner.agentOf(id) : null;
            AssistantChat parent = answers == null || answers.parent <= 0L ? null : store.chat(answers.parent);
            Map<Long, Work> broken = id > 0 ? runner.offWork(id) : Collections.<Long, Work>emptyMap();
            Map<Long, List<AssistantEngine.Steered>> asked = id > 0 ? runner.steeredIn(id)
                : Collections.<Long, List<AssistantEngine.Steered>>emptyMap();
            List<AssistantMessage> loaded = id > 0 ? store.messages(id) : Collections.<AssistantMessage>emptyList();
            AssistantChat chat = id > 0 ? store.chat(id) : null;
            int cut = -1;
            if (!loaded.isEmpty()) {
                try {
                    cut = AssistantRows.cutIndex(loaded, windowTokens.getAsInt());
                } catch (RuntimeException e) {
                    cut = -1;
                }
            }
            final int cutResult = cut;
            AssistantMessage waiting = firstWaiting(loaded);
            final long named = waiting == null ? -1L : runner.waits(waiting.id).chatId;
            AssistantChat namedChat = named > 0 ? store.chat(named) : null;
            main.execute(() -> {
                if (id <= 0) nextId = next;
                if (seq != loadSeq) return;
                if (id > 0 && chat == null) {
                    // The chat is gone (deleted elsewhere): back to an empty one.
                    switchTo(-1L);
                    readNext();
                } else {
                    messages = loaded;
                    steered = asked;
                    queued = waits;
                    if (id > 0) {
                        folder = works;
                        sandbox = boxed;
                        agent = answers;
                        offWork = broken;
                        startedIn = parent == null ? null : parent.title;
                    }
                    cutIndex = cutResult;
                    if (!writing) wroteId = 0L;
                    waitsChatId = named;
                    waitsTitle = namedChat == null ? "" : namedChat.title;
                    title = chat == null ? "" : chat.title;
                    if (messages.size() > pendingBase) pending = Collections.emptyList();
                }
                changed(Change.THREAD);
            });
        });
    }

    /**
     * The page has drawn the snapshot: an answer the store calls streaming that nobody writes is read again,
     * once. One whose end could not be stored stays so, and every reading is drawn; asked at each drawing
     * without this, it was read without end.
     */
    void rereadStale(@NonNull Snapshot drawn) {
        if (drawn.generatingId != 0L) {
            rereadFor = 0L;
            return;
        }
        if (!drawn.staleStreaming()) return;
        long stale = drawn.messages.get(drawn.messages.size() - 1).id;
        if (stale == rereadFor) return;
        rereadFor = stale;
        reload();
    }

    // ------------------------------------------------------------------------- sending

    /** Feeds whether the default model can answer now: a held question goes out when it can. */
    void setModelReady(boolean ready) {
        modelReady = ready;
        if (ready) awaitingModel = false;
        runner.setModelReady(ready);
    }

    /** Sends the question into the open chat, making one first when none is open. */
    void send(@NonNull String text) {
        send(text, Collections.emptyList());
    }

    /** {@link #send(String)} with files. */
    void send(@NonNull String text, @NonNull List<File> images) {
        if (chatId > 0) {
            dispatch(chatId, text, images);
            return;
        }
        startedNew();
        beginning++;
        final String works = folder;
        final AgentPick with = next;
        final boolean boxed = sandbox && with == null;
        io.execute(() -> {
            long made = with != null ? runner.beginWith(with, works) : store.createChat(clock.getAsLong());
            // Before its first question: that one is answered there already. Never outside the sandbox when it was to be in it.
            final long id = made >= 0 && boxed && !runner.setInSandbox(made, true) ? -1L : made;
            boolean there = id >= 0 && works != null && (with != null || runner.setFolder(id, works));
            // For the chat after this one: its folder is then known as soon as it is there.
            long after = store.nextChatId();
            main.execute(() -> {
                beginning--;
                nextId = after;
                if (id < 0) {
                    Observer asked = observer;
                    // The conversation of an agent stays in the folder it begins in: not in another than the user meant.
                    if (with != null && works != null && asked != null) asked.onFolderRefused();
                    sent(text, images, false);
                    return;
                }
                runner.chatBegun(id);
                switchTo(id);
                if (there) folder = works;
                sandbox = boxed;
                if (with != null) agent = StartedAgent.own(id, with);
                Observer o = observer;
                if (!there && works != null && o != null) o.onFolderRefused();
                dispatch(id, text, images);
            });
        });
    }

    /** Where {@code path}, as an answer of the open chat says it, leads. */
    @Nullable
    File leads(@NonNull String path) {
        return runner.leads(chatId, folder, sandbox, path);
    }

    /** The open chat works in {@code path} from its next question on, one to come from its first; null for its own folder. */
    void setFolder(@Nullable String path) {
        final long id = chatId;
        if (id <= 0) {
            folder = path;
            changed(Change.THREAD);
            return;
        }
        io.execute(() -> {
            boolean set = runner.setFolder(id, path);
            main.execute(() -> {
                if (id != chatId) return;
                Observer o = observer;
                if (!set && o != null) o.onFolderRefused();
                reload();
            });
        });
    }

    /** As {@link #setFolder}, for the sandbox. */
    void setSandbox(boolean in) {
        final long id = chatId;
        if (id <= 0) {
            sandbox = in;
            changed(Change.THREAD);
            return;
        }
        io.execute(() -> {
            boolean set = runner.setInSandbox(id, in);
            main.execute(() -> {
                if (id != chatId) return;
                Observer o = observer;
                if (!set && o != null) o.onFolderRefused();
                reload();
            });
        });
    }

    private void dispatch(long id, @NonNull String text, @NonNull List<File> images) {
        // The engine hears whether the model is ready before it is asked: a hold drains only then.
        runner.setModelReady(modelReady);
        boolean accepted;
        // Into the answer being written, where its model takes it; not past a question that waits already.
        AssistantMessage waiting = firstWaiting(messages);
        boolean behind = waiting != null && waiting.id != runner.generatingMessageId(id);
        if (!behind && runner.isGenerating(id) && runner.steer(id, text, images)) {
            if (id == chatId) {
                // It is in the chat as soon as it left the field. What is being read now does not have it yet: read again.
                // Behind those that are shown: one its model has just taken stands there until then.
                List<AssistantEngine.Sent> next = new ArrayList<>(queued);
                next.add(new AssistantEngine.Sent(text, images));
                queued = next;
                reload();
            }
            sent(text, images, true);
            return;
        }
        // A chat has one answer at a time: a question that meets it waits as a held one and goes out when it ends.
        if ((modelReady || agent != null) && !hasWaiting() && !runner.isGenerating(id)) {
            accepted = runner.send(id, text, images);
            if (accepted) notePending(id, text);
        } else {
            accepted = runner.hold(id, text, images);
            if (accepted && !modelReady && agent == null) awaitingModel = true;
        }
        sent(text, images, accepted);
    }

    private void sent(@NonNull String text, @NonNull List<File> images, boolean accepted) {
        Observer o = observer;
        if (o != null) o.onSent(text, images, accepted);
    }

    private void notePending(long id, @NonNull String text) {
        if (id != chatId) return;
        List<String> next = new ArrayList<>(pending);
        if (pending.isEmpty()) pendingBase = messages.size();
        next.add(text);
        pending = next;
    }

    /** A question was held for a model that is not ready: its readiness is still wanted, page shown or not. */
    boolean awaitingModel() {
        return awaitingModel;
    }

    /** A question of the open chat is stored as waiting for the model. */
    boolean hasWaiting() {
        return firstWaiting(messages) != null;
    }

    // ---------------------------------------------------------------- stop, retry, endings

    /** Takes back what was sent into the open chat's answer, while its model does not have it; null when it does. */
    @Nullable
    AssistantEngine.Sent takeBack(@NonNull String text) {
        return chatId > 0 ? runner.takeBack(chatId, text) : null;
    }

    /** Takes back all of it, oldest first: after a Stop it would be asked at once. */
    @NonNull
    List<AssistantEngine.Sent> takeAllBack() {
        return chatId > 0 ? runner.takeAllBack(chatId) : Collections.<AssistantEngine.Sent>emptyList();
    }

    /** Stops the open chat's answer. */
    void stop() {
        if (chatId > 0) stop(chatId);
    }

    /** Stops this chat's answer, no other. Its id is noted first, so a mood tag racing the stop is dropped. */
    void stop(long id) {
        noteStopped(runner.generatingMessageId(id));
        runner.stop(id);
    }

    /** The person stopped this answer: no impulse, and a tag that still arrives for it is dropped. */
    void noteStopped(long messageId) {
        if (messageId != 0L) stoppedId = messageId;
    }

    void noteFailed(long messageId) {
        failedId = messageId;
    }

    boolean wasStopped(long messageId) {
        return messageId == stoppedId;
    }

    boolean hasFailed(long messageId) {
        return messageId == failedId;
    }

    /** The answer is tried again: it is no longer stopped or failed. */
    void forgetEnd(long messageId) {
        if (stoppedId == messageId) stoppedId = 0L;
        if (failedId == messageId) failedId = 0L;
    }

    boolean retry(long messageId) {
        return runner.retry(messageId);
    }

    /** Reads how a request ended from the store, off the main thread; false when the read could not be queued. */
    boolean readEnd(long messageId, @NonNull EndReader reader) {
        try {
            io.execute(() -> {
                AssistantMessage m = store.message(messageId);
                SettingsCard card = m == null || m.card == null ? null : SettingsCard.fromJson(m.card);
                final String state = m == null ? null : m.state;
                final boolean noMatch = card != null && card.kind == SettingsCard.Kind.NO_MATCH;
                main.execute(() -> reader.onEnd(messageId, state, noMatch));
            });
            return true;
        } catch (RuntimeException rejected) {
            return false;
        }
    }

    // ------------------------------------------------------------------------ delete, undo

    /**
     * The chats leave the open page and the lists at once; the store keeps them until {@link #commitDelete()}, and so
     * does what was made in them, which goes with them when {@code files}.
     */
    void delete(@NonNull Collection<Long> ids, boolean files) {
        commitDelete();
        deletedFiles = files;
        deletedOpen = -1L;
        takeOut(new LinkedHashSet<>(ids));
        final Set<Long> these = deleted;
        io.execute(() -> {
            Set<Long> all = store.withAgents(these);
            if (all.size() > these.size()) main.execute(() -> {
                // Unless they are back, or gone for good.
                if (deleted == these) takeOut(all);
            });
        });
    }

    private void takeOut(Set<Long> chats) {
        deleted = chats;
        boolean open = deleted.contains(chatId);
        if (open) deletedOpen = chatId;
        // Their answers go with them: nothing keeps writing into a chat that is gone, nor starts to in one
        // whose question waits for the place this frees.
        runner.setAside(deleted, true);
        for (long id : deleted) if (runner.isGenerating(id)) stop(id);
        if (open) {
            switchTo(-1L);
            readNext();
        }
        loadRecent();
        changed(Change.LISTS);
        if (open) changed(Change.THREAD);
    }

    /** Brings back {@code id} and the chats deleted with it; false when it is not waiting to be removed. */
    boolean undoDelete(long id) {
        if (!isDeleted(id)) return false;
        runner.setAside(deleted, false);
        deleted = Collections.emptySet();
        if (deletedOpen > 0) {
            switchTo(deletedOpen);
            reload();
        }
        loadRecent();
        changed(Change.LISTS);
        return true;
    }

    /**
     * Something new began (a new chat, another chat, a first question): Undo still brings the deleted
     * chats back to the lists, but not the one that was open over what the page shows now.
     */
    private void startedNew() {
        deletedOpen = -1L;
    }

    /** Removes the chats waiting to be deleted from storage, for good. */
    void commitDelete() {
        final Set<Long> gone = deleted;
        final boolean files = deletedFiles;
        if (gone.isEmpty()) return;
        deleted = Collections.emptySet();
        io.execute(() -> {
            // With those that were started, or not yet known of, as the chats were taken out.
            Set<Long> all = store.withAgents(gone), removed = new LinkedHashSet<>();
            try {
                for (long id : all) {
                    AssistantCards.shared().forget(store.messages(id));
                    store.deleteChat(id);
                    removed.add(id);
                }
            } catch (RuntimeException e) {
                // A phone with no room left keeps the chat, and the list shows it again.
                android.util.Log.w("Conversation", "Could not delete: " + e.getMessage());
            }
            runner.setAside(gone, false);
            main.execute(() -> {
                for (long id : removed) {
                    if (runner.isGenerating(id)) runner.stop(id);
                    runner.chatDeleted(id, files);
                }
            });
        });
        loadRecent();
        changed(Change.LISTS);
    }

    /** True while {@code id} waits to be removed. */
    boolean isDeleted(long id) {
        return deleted.contains(id);
    }

    // ----------------------------------------------------------------------------- lists

    /** The newest chats, to the observer's {@code onRecent}. */
    void loadRecent() {
        final Set<Long> gone = deleted;
        io.execute(() -> {
            List<AssistantChat> latest = newest(RECENT, gone);
            main.execute(() -> {
                Observer o = observer;
                if (o != null) o.onRecent(latest);
            });
        });
    }

    /** The newest {@code n} chats but for those {@code gone}. */
    @NonNull
    private List<AssistantChat> newest(int n, @NonNull Set<Long> gone) {
        List<AssistantChat> newest = without(gone, store.latestChats(n + gone.size()));
        return newest.size() <= n ? newest : new ArrayList<>(newest.subList(0, n));
    }

    @NonNull
    private static List<AssistantChat> without(@NonNull Set<Long> gone, @NonNull List<AssistantChat> chats) {
        List<AssistantChat> left = new ArrayList<>(chats.size());
        for (AssistantChat chat : chats) if (!gone.contains(chat.id)) left.add(chat);
        return left;
    }

    /**
     * The newest {@link AssistantChatGroups#NEWEST} chats with the way to the older ones, or with {@code history} those
     * older ones, grouped, with a preview each, to the observer's {@code onChatList}. A {@code query} looks
     * in every chat from the list, and in the older ones from their page.
     */
    void loadChats(@NonNull String query, boolean history) {
        final Set<Long> gone = deleted;
        io.execute(() -> {
            List<AssistantChat> chats = without(gone, store.listChats(query.isEmpty() ? null : query));
            List<AssistantChat> newest = newest(AssistantChatGroups.NEWEST, gone);
            boolean any = !newest.isEmpty(), whole = !history && query.isEmpty();
            Map<Long, AssistantChat> byId = new HashMap<>();
            // What waits may be an agent's, whose chat is not in the list.
            if (whole) for (AssistantChat chat : without(gone, store.allChats())) byId.put(chat.id, chat);
            List<AssistantChatStore.End> ends = whole ? store.ends() : Collections.emptyList();
            int older = 0;
            if (history) {
                Set<Long> listed = new HashSet<>();
                for (AssistantChat chat : newest) listed.add(chat.id);
                chats = without(listed, chats);
            } else if (query.isEmpty() && chats.size() > newest.size()) {
                older = chats.size() - newest.size();
                chats = newest;
            }
            Map<Long, Preview> previews = new HashMap<>();
            int limit = Math.min(chats.size(), PREVIEW_LIMIT);
            for (int i = 0; i < limit; i++) previews.put(chats.get(i).id, previewOf(chats.get(i).id, query));
            List<AssistantChatGroups.Item> items;
            if (query.isEmpty()) {
                items = AssistantChatGroups.build(chats, clock.getAsLong(), TimeZone.getDefault());
            } else {
                items = new ArrayList<>();
                for (AssistantChat chat : chats) items.add(new AssistantChatGroups.Item(null, chat));
            }
            if (older > 0) items.add(new AssistantChatGroups.Item(older));
            // A line on what an older one said, whose row stands with the newest now.
            for (AssistantChatStore.End end : ends) if (byId.containsKey(end.chatId)) previews.computeIfAbsent(end.chatId, id -> previewOf(id, query));
            ChatList list = new ChatList(items, previews, any, query, history, ends, byId);
            main.execute(() -> {
                Observer o = observer;
                if (o != null) o.onChatList(list);
            });
        });
    }

    @NonNull
    private Preview previewOf(long id, @NonNull String query) {
        List<AssistantMessage> all = store.messages(id);
        boolean waits = firstWaiting(all) != null;
        if (!query.isEmpty()) {
            for (AssistantMessage m : all) {
                if (m.text.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))) {
                    return new Preview(AssistantChatsView.matchLine(m.text, query), true, waits);
                }
            }
        }
        for (int i = all.size() - 1; i >= 0; i--) {
            AssistantMessage m = all.get(i);
            if (!m.isUser() && !m.text.isEmpty()) return new Preview(AssistantMarkdown.plain(m.text), false, waits);
        }
        for (int i = all.size() - 1; i >= 0; i--) if (all.get(i).isUser()) return new Preview(all.get(i).text, false, waits);
        return new Preview("", false, waits);
    }
}
