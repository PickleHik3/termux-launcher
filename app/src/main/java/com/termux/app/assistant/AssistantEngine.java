package com.termux.app.assistant;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.FeatureRequest;
import com.termux.ai.TaiCallerRequests;
import com.termux.ai.TaiFeaturePlans;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiRemoteClient;
import com.termux.ai.TaiRemoteProvider;
import com.termux.app.assistant.agent.AgentLoop;
import com.termux.app.assistant.agent.AgentTranscript;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.mood.MoodTag;
import com.termux.app.assistant.mood.MoodTagFilter;
import com.termux.app.assistant.mood.MoodTagGate;
import com.termux.app.assistant.mood.MoodTagPrompt;
import com.termux.app.settings.LauncherSettings;
import com.termux.app.settings.LauncherSettingsAdapters;
import com.termux.app.terminal.TerminalActionDispatcher;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Runs the Assistant's answers. It is process-scoped (it holds only the application context), so an
 * answer keeps streaming and is saved when the page is left.
 *
 * <p>A chat has one answer at a time: {@link #send} and {@link #retry} are refused while it has one
 * (the page shows Stop). Chats answer side by side, up to {@link #MOST_ONLINE} with an online model and
 * one on the phone, whose memory holds one model at work; a question past that waits and is answered in
 * its turn ({@link #waits}). The answer is saved at most every {@link #PERSIST_INTERVAL_MS} and once more at
 * the end; {@link #liveText} has the text as it is right now. Listeners are called on the main
 * thread.
 */
public final class AssistantEngine implements Conversation.Runner {
    private static final String LOG_TAG = "AssistantEngine";
    public static final long PERSIST_INTERVAL_MS = 250L;
    /** Listeners hear of streamed text at most this often. */
    static final long NOTIFY_INTERVAL_MS = 50L;
    /** Used when the serving window cannot be read. */
    static final int FALLBACK_WINDOW_TOKENS = 4096;
    /**
     * How many chats an online model answers at once. Each may hold a shell, a program and a screen, and
     * free services allow few requests a minute: more would mostly wait for each other out of sight.
     */
    static final int MOST_ONLINE = 4;

    public interface Listener {
        void onMessageChanged(long chatId, long messageId);

        void onChatsChanged();

        /**
         * An answer ended with a mood tag that held at least one valid pair, stripped from its
         * text. Called once, at the end of an answer that completed, before its last
         * {@link #onMessageChanged}.
         */
        default void onMoodTag(long chatId, long messageId, @NonNull MoodTag tag) {
        }

        /**
         * A question the engine accepted could not be stored (its chat is gone): no answer will
         * come, and the text is handed back.
         */
        default void onSendRejected(long chatId, @NonNull String text) {
        }
    }

    /** The window the model serves, in tokens. */
    public interface WindowSource {
        int servingWindowTokens();
    }

    private static AssistantEngine sInstance;

    private final AssistantChatStore store;
    private final ChatTransport transport;
    private final WindowSource windowSource;
    private final Executor streamExecutor;
    private final Executor controlExecutor;
    private final Executor notifier;
    private final LongSupplier clock;
    /** The settings registry, asked for on the first answer; null when settings turns are off. */
    @Nullable private final Supplier<SettingsRegistry> registrySupplier;
    private final AssistantCards cards;
    /** The model id the Assistant's request is served with (asked off the main thread); null asks for a tag. */
    @Nullable private final Supplier<String> modelIdSupplier;
    /** Settings shortlist by embeddings, keywords as the fallback; null means keywords only. */
    @Nullable private volatile AssistantSettingsLookup settingsLookup;
    /** The guide for help answers, loaded per answer; null (or a null answer) means no help. */
    @Nullable private volatile Supplier<AssistantHelpTurn> helpSupplier;
    /** The Assistant's terminal; null means an online model is offered none. */
    @Nullable private volatile AssistantTerminal terminal;
    /** The phone's notifications; null means "What did I miss?" is a question like any other. */
    @Nullable private volatile AssistantMissedSource missedSource;
    private AssistantApprovals approvals = AssistantApprovals.shared();
    /** How a model that takes tools is answered as an agent (ADR 0077); null means every model is guided. */
    @Nullable private volatile AssistantAgent agent;
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Object lock = new Object();
    /** The answer each chat has now, the one that began first first. Guarded by {@link #lock}. */
    private final java.util.Map<Long, Generation> running = new java.util.LinkedHashMap<>();
    /** The answers of a chat that has a thread, which run one after another there: a stopped one ends before the next begins. */
    private final java.util.Map<Long, java.util.ArrayDeque<Generation>> lines = new java.util.HashMap<>();
    /** The waiting answers that found no place, and whether it was one on the phone. Guarded by {@link #lock}. */
    private java.util.Map<Long, Boolean> placeless = java.util.Collections.emptyMap();
    private volatile boolean modelReady = true;

    /** Where the running answer is, from the request's events. */
    public enum AnswerPhase { NONE, WAITING, LOADING, STARTED }

    /**
     * Online models whose server refused tools, by address and model, and when. Tried again after
     * {@link #REFUSAL_HOLDS_MS}: the server may have been started another way, and a refusal costs one short request.
     */
    private final java.util.Map<String, Long> withoutTools = new java.util.concurrent.ConcurrentHashMap<>();
    static final long REFUSAL_HOLDS_MS = 10 * 60_000L;
    /** The online models' address; null when nobody says. */
    @Nullable private volatile Supplier<String> serverAddress;

    private static final class Generation {
        final long chatId;
        /** The user text of a send; null for a retry. */
        @Nullable final String userText;
        /** The answer to redo, for a retry; 0 for a send. */
        final long retryMessageId;
        volatile long messageId;
        /** The model it is answered with, and whether that runs on the phone; set with {@link #placed}. */
        @Nullable String modelId;
        boolean onPhone;
        /** It has one of the places there are. Guarded by the engine's lock. */
        boolean placed;
        final StringBuilder text = new StringBuilder();
        /** What the answer said before each round of its work in the terminal; {@link #text} is the current round's. */
        final StringBuilder said = new StringBuilder();
        /** Strips a trailing mood tag from the streamed text; guarded by the generation. */
        MoodTagFilter moodFilter = new MoodTagFilter();
        /** What the filter released for one chunk; guarded by the generation. */
        final StringBuilder released = new StringBuilder();
        /** The model's thinking, as streamed; guarded by the generation like {@link #text}. */
        final StringBuilder thinking = new StringBuilder();
        /** First thinking delta and the first answer text after it (or the end); -1 until then. */
        long thinkStartMs = -1L;
        long thinkEndMs = -1L;
        long lastThinkPersistMs;
        @Nullable String errorCode;
        /** What the user's shared terminals showed as the answer began; null for none. */
        @Nullable String shown;
        /** The notifications this answer sums up, its lines not in it yet; null for any other answer. */
        @Nullable volatile AssistantMissed missed;
        /** What is sent holds words of the user's notifications, from a summary earlier in the chat. */
        boolean tellsNotifications;
        /** The server refused the request for the tools in it. */
        boolean toolsRefused;
        boolean finishSeen;
        boolean done;
        volatile boolean stopped;
        /** This answer's request; null until the transport has started it. */
        @Nullable volatile ChatTransport.Call call;
        volatile AnswerPhase phase = AnswerPhase.NONE;
        final AtomicBoolean cancelSent = new AtomicBoolean();
        long lastPersistMs;
        long lastNotifyMs;
        /** Request start (queue wait and model load excluded), first token and the runtime's token count; -1 when unknown. */
        volatile long startMs = -1L;
        volatile long firstTokenMs = -1L;
        volatile int outputTokens = -1;
        /** Output tokens of the requests before this one, for a help answer that took several. */
        int earlierTokens;
        volatile boolean loading;
        /** Settings turn: what the model was offered, and the tool calls it streamed, by index. */
        @Nullable AssistantSettingsTurn.Shortlist shortlist;
        @Nullable SettingsRegistry registry;
        final java.util.TreeMap<Integer, JSONObject> toolCalls = new java.util.TreeMap<>();
        /** Settings turn: what the model wrote for a call the server refused to parse; null when none. */
        @Nullable String refusedCall;
        /** A cloud model's help turn: the guide its tool calls are answered from; null otherwise. */
        @Nullable AssistantHelpTurn help;
        /** An online answer that may work in the Assistant's terminal; null otherwise. */
        @Nullable volatile AssistantTerminalTurn terminal;
        /** This answer is an agent's: its calls, as the page shows them; null otherwise. */
        @Nullable volatile AssistantAgentTurn agent;
        /** Requests of this answer that called the terminal, and calls the server could not parse. */
        int jobRounds;
        int lostCalls;
        /** A help turn's answering request: the chat, and the system prompt and tools without the guide's. */
        @Nullable ContextFitter.Result fit;
        @Nullable String answerSystem;
        @Nullable JSONArray answerTools;

        Generation(long chatId, @Nullable String userText, long retryMessageId) {
            this.chatId = chatId;
            this.userText = userText;
            this.retryMessageId = retryMessageId;
        }
    }

    AssistantEngine(@NonNull AssistantChatStore store, @NonNull ChatTransport transport,
                    @NonNull WindowSource windowSource, @NonNull Executor streamExecutor,
                    @NonNull Executor controlExecutor, @NonNull Executor notifier,
                    @NonNull LongSupplier clock) {
        this(store, transport, windowSource, streamExecutor, controlExecutor, notifier, clock, null,
            new AssistantCards());
    }

    AssistantEngine(@NonNull AssistantChatStore store, @NonNull ChatTransport transport,
                    @NonNull WindowSource windowSource, @NonNull Executor streamExecutor,
                    @NonNull Executor controlExecutor, @NonNull Executor notifier,
                    @NonNull LongSupplier clock, @Nullable Supplier<SettingsRegistry> registrySupplier,
                    @NonNull AssistantCards cards) {
        this(store, transport, windowSource, streamExecutor, controlExecutor, notifier, clock,
            registrySupplier, cards, null);
    }

    AssistantEngine(@NonNull AssistantChatStore store, @NonNull ChatTransport transport,
                    @NonNull WindowSource windowSource, @NonNull Executor streamExecutor,
                    @NonNull Executor controlExecutor, @NonNull Executor notifier,
                    @NonNull LongSupplier clock, @Nullable Supplier<SettingsRegistry> registrySupplier,
                    @NonNull AssistantCards cards, @Nullable Supplier<String> modelIdSupplier) {
        this.modelIdSupplier = modelIdSupplier;
        this.registrySupplier = registrySupplier;
        this.cards = cards;
        this.store = store;
        cards.attach(store);
        this.transport = transport;
        this.windowSource = windowSource;
        this.streamExecutor = streamExecutor;
        this.controlExecutor = controlExecutor;
        this.notifier = notifier;
        this.clock = clock;
    }

    public static synchronized AssistantEngine getInstance(@NonNull Context context) {
        if (sInstance == null) {
            Context app = context.getApplicationContext();
            ExecutorService stream = Executors.newCachedThreadPool(r -> daemon(r, "assistant-stream"));
            ExecutorService control = Executors.newSingleThreadExecutor(r -> daemon(r, "assistant-control"));
            Handler main = new Handler(Looper.getMainLooper());
            sInstance = new AssistantEngine(AssistantChatStore.getInstance(app), new TaiChatTransport(app),
                new AssistantContextWindow(app), stream, control, main::post, System::currentTimeMillis,
                () -> deviceRegistry(app), AssistantCards.shared(),
                () -> TaiFeaturePlans.modelOf(app, TaiFunction.ASSISTANT));
            sInstance.settingsLookup = new AssistantSettingsLookup(new TaiEmbedder(app),
                () -> SettingsCorpusAsset.read(app),
                new java.io.File(app.getFilesDir(), "assistant/settings-vectors.bin"));
            sInstance.helpSupplier = () -> loadHelp(app);
            com.termux.ai.TaiRemoteSettings online = new com.termux.ai.TaiRemoteSettings(app);
            sInstance.serverAddress = online::baseUrl;
            sInstance.setTerminal(AssistantShells.shared(), AssistantApprovals.shared());
            AssistantShells.shared().setAtWork(sInstance::isGenerating);
            sInstance.setAgent(AssistantAgent.forApp(app, () -> deviceRegistry(app), AssistantCards.shared(),
                AssistantShells.shared()));
            sInstance.setMissed(new AssistantMissedSource(app));
        }
        return sInstance;
    }

    void setMissed(@Nullable AssistantMissedSource source) {
        missedSource = source;
    }

    /** Answers help questions from {@code help}'s guide; null turns help off. */
    void setHelp(@Nullable Supplier<AssistantHelpTurn> help) {
        helpSupplier = help;
    }

    /** The Assistant page was left: the settings vectors leave memory (the file stays). */
    public void releaseSettingsLookup() {
        AssistantSettingsLookup lookup = settingsLookup;
        if (lookup != null) lookup.release();
    }

    /** The guide the APK carries, or null when it cannot be read (help is then left out). */
    @Nullable
    private static AssistantHelpTurn loadHelp(@NonNull Context app) {
        try {
            return new AssistantHelpTurn(GuideIndex.load(app));
        } catch (IOException | JSONException | RuntimeException e) {
            Log.w(LOG_TAG, "Guide index unreadable: " + e);
            return null;
        }
    }

    /** The launcher's settings registry, the one every door uses. */
    @NonNull
    static SettingsRegistry deviceRegistry(@NonNull Context app) {
        return LauncherSettings.registry(app, c -> LauncherSettingsAdapters.forDevice(c,
            () -> TerminalActionDispatcher.getInstance().redressChrome()));
    }

    private static Thread daemon(Runnable r, String name) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        return t;
    }

    @Override
    public void addListener(@NonNull Listener listener) {
        listeners.addIfAbsent(listener);
    }

    @Override
    public void removeListener(@NonNull Listener listener) {
        listeners.remove(listener);
    }

    /** The answer of the chat that runs and was not stopped; null for none. Called with the lock held. */
    @Nullable
    private Generation runningIn(long chatId) {
        Generation g = running.get(chatId);
        return g == null || g.stopped ? null : g;
    }

    /** The answer being written as message {@code messageId}; null when it is none. Called with the lock held. */
    @Nullable
    private Generation writing(long messageId) {
        if (messageId != 0L) for (Generation g : running.values()) if (g.messageId == messageId) return g;
        return null;
    }

    @NonNull
    @Override
    public List<Long> generatingChats() {
        List<Long> chats = new java.util.ArrayList<>();
        synchronized (lock) {
            for (Generation g : running.values()) if (!g.stopped) chats.add(g.chatId);
        }
        return chats;
    }

    @Override
    public boolean isGenerating(long chatId) {
        synchronized (lock) {
            return runningIn(chatId) != null;
        }
    }

    /** Lets online models work in {@code terminal}, asking {@code approvals} first; null for none. */
    void setTerminal(@Nullable AssistantTerminal terminal, @NonNull AssistantApprovals approvals) {
        this.approvals = approvals;
        this.terminal = terminal;
    }

    /** Answers models that take tools as an agent, with {@code agent}; null for none. */
    void setAgent(@Nullable AssistantAgent agent) {
        this.agent = agent;
    }

    /** What the answer being written has done in the terminal so far; null when it is not that one. */
    @Nullable
    @Override
    public AssistantJob liveJob(long messageId) {
        synchronized (lock) {
            return jobOf(writing(messageId));
        }
    }

    @Nullable
    private static AssistantJob jobOf(@Nullable Generation g) {
        if (g == null) return null;
        AssistantAgentTurn agent = g.agent;
        if (agent != null) return agent.job();
        AssistantTerminalTurn turn = g.terminal;
        return turn == null ? null : turn.job();
    }

    @Override
    public void chatBegun(long chatId) {
        AssistantTerminal shell = terminal;
        if (shell != null) shell.beginChat(chatId);
    }

    /** The user no longer shares pane {@code pane} with the chat. */
    void takenBack(long chatId, int pane) {
        approvals.forget(chatId, pane);
    }

    @Override
    public void chatDeleted(long chatId) {
        approvals.forgetChat(chatId);
        AssistantAgent agent = this.agent;
        if (agent != null) agent.chatDeleted(chatId);
        AssistantTerminal shell = terminal;
        if (shell != null) shell.endChat(chatId);
    }

    /** Deletes every chat, with the answer being written, what it runs and what was allowed. Main thread. */
    public void deleteAllChats() {
        // The chats first: a question that waits behind the answer finds none to be asked in.
        store.deleteAllChats();
        for (long chat : generatingChats()) stop(chat);
        approvals.forgetAllChats();
        AssistantTerminal shell = terminal;
        if (shell != null) shell.endAllChats();
        notifyChats();
    }

    /** The id of the answer being written in the chat, or 0. */
    @Override
    public long generatingMessageId(long chatId) {
        synchronized (lock) {
            Generation g = runningIn(chatId);
            return g == null ? 0L : g.messageId;
        }
    }

    /** The phase of the answer being written in the chat; NONE when there is none. */
    @NonNull
    @Override
    public AnswerPhase answerPhase(long chatId) {
        synchronized (lock) {
            Generation g = runningIn(chatId);
            return g == null ? AnswerPhase.NONE : g.phase;
        }
    }

    /** The text of an answer being written, exactly as received so far; null when it is not. */
    @Nullable
    @Override
    public String liveText(long messageId) {
        synchronized (lock) {
            Generation g = writing(messageId);
            if (g == null) return null;
            synchronized (g) {
                if (g.done) return null;
                if (g.missed != null) return waits(AssistantMissed.read(textOf(g), g.missed.apps, false));
                // A settings change written as a line becomes a card; the line itself is not for the user.
                return g.shortlist != null && AssistantSettingsTurn.beginsCallLine(g.shortlist, g.text) ? g.said.toString() : whole(g);
            }
        }
    }

    /**
     * Stores the user's message and starts the answer. Returns false, and does nothing, when an
     * answer is already running in the chat or the text is empty. Where no place is free the answer waits.
     */
    @Override
    public boolean send(long chatId, @NonNull String text) {
        if (text.trim().isEmpty()) return false;
        Generation g = new Generation(chatId, text, 0L);
        if (!begin(g)) return false;
        start(g);
        return true;
    }

    /**
     * Keeps a question the model cannot answer yet: stores it and a "waiting" answer under it, so
     * it is titled, searchable and survives a restart. It is answered, oldest first, once
     * {@link #setModelReady} says the model can. Returns false when the text is empty or the chat
     * is gone.
     */
    @Override
    public boolean hold(long chatId, @NonNull String text) {
        if (text.trim().isEmpty()) return false;
        controlExecutor.execute(() -> {
            long now = clock.getAsLong();
            long userId = store.appendMessage(chatId, AssistantMessage.ROLE_USER, text,
                AssistantMessage.STATE_COMPLETE, now);
            long waitId = userId < 0 ? -1L : store.appendMessage(chatId, AssistantMessage.ROLE_ASSISTANT, "",
                AssistantMessage.STATE_WAITING, now);
            if (waitId >= 0) notifyMessage(chatId, waitId);
            else if (userId < 0) notifyRejected(chatId, text);
            notifyChats();
            drainWaiting();
        });
        return true;
    }

    /**
     * Says whether the default model can answer now. When it can, the oldest waiting answer starts,
     * and each finished answer starts the next. It begins true.
     */
    @Override
    public void setModelReady(boolean ready) {
        modelReady = ready;
        if (ready) drainWaiting();
    }

    /** Starts what waits and finds a place, oldest first, one of each chat; and notes what is left waiting for one. */
    private void drainWaiting() {
        if (!modelReady) return;
        controlExecutor.execute(() -> {
            if (!modelReady) return;
            List<AssistantMessage> waiting = store.waiting();
            String modelId = waiting.isEmpty() ? null : modelId();
            java.util.Set<Long> chats = new java.util.HashSet<>();
            java.util.Map<Long, Boolean> left = new java.util.HashMap<>();
            List<Generation> begun = new java.util.ArrayList<>();
            List<AssistantMessage> told = new java.util.ArrayList<>();
            synchronized (lock) {
                for (AssistantMessage w : waiting) {
                    // One that was stopped before it ran still ends this very question.
                    if (!chats.add(w.chatId) || running.containsKey(w.chatId)) continue;
                    Generation g = new Generation(w.chatId, null, w.id);
                    if (place(g, modelId)) {
                        put(g);
                        begun.add(g);
                    } else {
                        left.put(w.id, g.onPhone);
                        if (!placeless.containsKey(w.id)) told.add(w);
                    }
                }
                placeless = left;
            }
            for (Generation g : begun) start(g);
            for (AssistantMessage w : told) notifyMessage(w.chatId, w.id);
        });
    }

    /** What the waiting answer {@code messageId} waits for, as things stand now. */
    @NonNull
    @Override
    public Conversation.Waits waits(long messageId) {
        synchronized (lock) {
            Boolean onPhone = modelReady ? placeless.get(messageId) : null;
            if (onPhone == null) return Conversation.Waits.FOR_MODEL;
            long asking = -1L;
            for (Generation g : running.values()) {
                if (g.stopped || !g.placed || g.onPhone != onPhone) continue;
                if (onPhone) return new Conversation.Waits(Conversation.Waits.What.ANSWER, g.chatId);
                AssistantJob job = jobOf(g);
                if (asking < 0L && job != null && job.asks()) asking = g.chatId;
            }
            return onPhone ? Conversation.Waits.FOR_MODEL : asking > 0L
                ? new Conversation.Waits(Conversation.Waits.What.USER, asking) : new Conversation.Waits(Conversation.Waits.What.PLACE, -1L);
        }
    }

    /**
     * Runs the answer again for the user message before it. Only the newest message of a chat can
     * be retried, and only an answer. Returns false when that does not hold or the chat has one running.
     */
    @Override
    public boolean retry(long messageId) {
        AssistantMessage message = store.message(messageId);
        if (message == null || message.isUser()) return false;
        List<AssistantMessage> all = store.messages(message.chatId);
        if (all.isEmpty() || all.get(all.size() - 1).id != messageId || all.size() < 2
            || !all.get(all.size() - 2).isUser()
            || AssistantMessage.STATE_STREAMING.equals(message.state)) return false;
        Generation g = new Generation(message.chatId, null, messageId);
        if (!begin(g)) return false;
        start(g);
        return true;
    }

    /** Makes it the chat's answer; false when the chat has one. Its place is found on its own thread. */
    private boolean begin(Generation g) {
        synchronized (lock) {
            if (runningIn(g.chatId) != null) return false;
            put(g);
            return true;
        }
    }

    private void put(Generation g) {
        running.remove(g.chatId);
        running.put(g.chatId, g);
    }

    /** Gives it one of the places there are for its model; false when all are taken. Called with the lock held. */
    private boolean place(Generation g, @Nullable String modelId) {
        g.modelId = modelId;
        g.onPhone = !TaiCallerRequests.isRemoteModel(modelId);
        int taken = 0;
        for (Generation each : running.values()) if (each != g && each.placed && !each.stopped && each.onPhone == g.onPhone) taken++;
        g.placed = taken < (g.onPhone ? 1 : MOST_ONLINE);
        return g.placed;
    }

    /** Runs the answer on a thread of its chat's, after the one before it there has ended. */
    private void start(Generation g) {
        synchronized (lock) {
            java.util.ArrayDeque<Generation> line = lines.get(g.chatId);
            if (line != null) {
                line.add(g);
                return;
            }
            lines.put(g.chatId, new java.util.ArrayDeque<>());
        }
        streamExecutor.execute(() -> {
            for (Generation next = g; next != null; ) {
                run(next);
                synchronized (lock) {
                    next = lines.get(g.chatId).poll();
                    if (next == null) lines.remove(g.chatId);
                }
            }
        });
    }

    /**
     * Stops the answer running in the chat, no other. It is marked stopped at once, keeping the text it
     * has; its own request is cancelled (a waiting one leaves the queue).
     */
    @Override
    public void stop(long chatId) {
        final Generation g;
        synchronized (lock) {
            g = runningIn(chatId);
            if (g == null) return;
            g.stopped = true;
        }
        controlExecutor.execute(() -> {
            cancelCall(g);
            finish(g, AssistantMessage.STATE_STOPPED, null);
            AssistantTerminalTurn turn = g.terminal;
            if (turn != null) turn.onStopped();
            AssistantAgentTurn agent = g.agent;
            if (agent != null) agent.end();
        });
    }

    private void cancelCall(Generation g) {
        ChatTransport.Call call = g.call;
        if (call == null || !g.cancelSent.compareAndSet(false, true)) return;
        try {
            call.cancel();
        } catch (Exception e) {
            Log.w(LOG_TAG, "Cancel failed: " + e.getMessage());
        }
    }

    private void run(Generation g) {
        long now = clock.getAsLong();
        String modelId = g.placed ? null : modelId();
        boolean placed;
        synchronized (lock) {
            placed = g.placed || g.stopped || place(g, modelId);
        }
        String state = placed ? AssistantMessage.STATE_STREAMING : AssistantMessage.STATE_WAITING;
        if (g.userText != null) {
            long userId = store.appendMessage(g.chatId, AssistantMessage.ROLE_USER, g.userText,
                AssistantMessage.STATE_COMPLETE, now);
            long answerId = userId < 0 ? -1L : store.appendMessage(g.chatId, AssistantMessage.ROLE_ASSISTANT, "", state, now);
            if (answerId < 0) {
                clear(g);
                // First: the chats' reload would otherwise drop the gone chat's page before the text came back.
                notifyRejected(g.chatId, g.userText);
                notifyChats();
                return;
            }
            g.messageId = answerId;
            notifyMessage(g.chatId, userId);
        } else {
            long id = g.retryMessageId;
            AssistantMessage before = store.message(id);
            store.updateMessage(id, "", state, null, now);
            if (before != null && AssistantMissed.isCard(before.card)) store.setCard(id, null);
            store.setThinking(id, null, null);
            store.setMoodTag(id, null);
            store.setJob(id, null);
            store.deleteAgentSteps(id);
            cards.remove(id);
            // Last: from here on a Stop ends it as it stands, and nothing is written over that.
            g.messageId = id;
        }
        if (!placed) {
            synchronized (lock) {
                placeless = new java.util.HashMap<>(placeless);
                placeless.put(g.messageId, g.onPhone);
                // A Stop that came while the question was stored found nothing to end yet; until it is, no other
                // answer begins it again.
                placed = g.stopped;
                if (!placed) running.remove(g.chatId, g);
            }
        }
        notifyChats();
        notifyMessage(g.chatId, g.messageId);
        if (!placed) {
            // One may have become free meanwhile.
            drainWaiting();
            return;
        }
        if (g.stopped) {
            finish(g, AssistantMessage.STATE_STOPPED, null);
            return;
        }
        answer(g);
    }

    /** What stands in the chat before the answer. */
    @NonNull
    private List<AssistantMessage> before(Generation g) {
        List<AssistantMessage> all = store.messages(g.chatId);
        for (int i = all.size() - 1; i >= 0; i--) if (all.get(i).id == g.messageId) return all.subList(0, i);
        return all;
    }

    /** Asks the model for the answer to what stands before it, and ends it. */
    private void answer(Generation g) {
        List<AssistantMessage> stored = before(g);
        String ranEarlier = AssistantTerminalTurn.earlier(stored);
        int window = windowSource.servingWindowTokens();
        if (window <= 0) window = FALLBACK_WINDOW_TOKENS;
        String system = null;
        JSONArray tools = null;
        String modelId = g.modelId;
        boolean remote = TaiCallerRequests.isRemoteModel(modelId);
        AssistantMissedSource notifications = missedSource;
        boolean tells = !remote || notifications != null && Boolean.TRUE.equals(notifications.sends());
        List<AssistantMessage> history = withoutCards(stored, tells);
        if (tells) for (AssistantMessage m : stored) g.tellsNotifications |= AssistantMissed.isCard(m.card);
        String request = lastUserText(history);
        if (notifications != null && AssistantMissed.asks(request)) {
            sumUp(g, notifications, modelId, window);
            return;
        }
        // An online model that takes no tools gets what an on-device one does, with nothing to call.
        boolean toolless = remote && toolless(modelId);
        boolean cloud = remote && !toolless;
        AssistantAgent agent = this.agent;
        if (cloud && agent != null && agent.enabled() && !stored.isEmpty()) {
            agentAnswer(g, agent, modelId, stored, tells);
            return;
        }
        AssistantHelpTurn help = request.isEmpty() ? null : help();
        // Offered settings, a small model answers every question with "I can only change settings".
        boolean onlyAsks = !cloud && help != null && AssistantAsk.isQuestion(request);
        if (registrySupplier != null && !request.isEmpty() && !onlyAsks) {
            try {
                g.registry = registrySupplier.get();
                AssistantSettingsLookup lookup = settingsLookup;
                g.shortlist = lookup != null ? lookup.lookup(g.registry, request)
                    : AssistantSettingsTurn.lookup(g.registry, request);
            } catch (RuntimeException e) {
                Log.w(LOG_TAG, "Settings lookup failed: " + e);
                g.registry = null;
                g.shortlist = null;
            }
            if (g.shortlist != null && !g.shortlist.offered.isEmpty()) {
                boolean explains = !cloud && help != null;
                system = toolless ? AssistantSettingsTurn.writtenInstructions(g.shortlist)
                    : explains ? AssistantSettingsTurn.localInstructions(g.shortlist)
                    : AssistantSettingsTurn.instructions(g.shortlist);
                tools = AssistantSettingsTurn.tools(g.shortlist, !explains);
                window = Math.max(window / 2, window - AssistantSettingsTurn.reserveTokens(system, tools));
                if (toolless) tools = null;
            }
        }
        boolean settingsTurn = system != null;
        if (!settingsTurn && MoodTagGate.asks(modelId)) {
            // A plain turn's system prompt is the tag line (after the guide's, on a help turn).
            system = MoodTagPrompt.TEXT;
            window = Math.max(window / 2, window - MoodTagPrompt.TOKENS);
        }
        if (!settingsTurn && !cloud && help != null) {
            system = system == null ? AssistantHelpTurn.LOCAL_INSTRUCTIONS
                : AssistantHelpTurn.LOCAL_INSTRUCTIONS + "\n\n" + system;
            window = Math.max(window / 2, window - AssistantHelpTurn.LOCAL_INSTRUCTIONS.length() / 3);
        }
        AssistantTerminal shell = terminal;
        if (cloud && shell != null) {
            g.terminal = new AssistantTerminalTurn(shell, approvals, g.chatId, g.messageId, () -> g.stopped,
                job -> onJob(g, job));
            String works = AssistantTerminalTurn.instructions(shell.shellName());
            if (ranEarlier != null) works += "\n\n" + ranEarlier;
            system = system == null ? works : works + "\n\n" + system;
            tools = joined(AssistantTerminalTurn.tools(), tools);
            window = Math.max(window / 2, window - AssistantTerminalTurn.reserveTokens());
        }
        // Only while the page shows what is shared. A model that just turned out to take no tools still gets it with this question.
        if (cloud && shell != null) g.shown = AssistantTerminalTurn.shown(shell.shared(g.chatId), window);
        String shown = remote ? g.shown : null;
        if (shown != null) {
            String says = AssistantTerminalTurn.SHARED_INSTRUCTIONS + (cloud ? AssistantTerminalTurn.SHARED_WORK : "");
            system = system == null ? says : system + "\n\n" + says;
        }
        g.answerSystem = system;
        g.answerTools = tools;
        if (cloud && !history.isEmpty() && history.get(history.size() - 1).guide != null) {
            // Retried on a cloud model after an on-device one: the tools find the sections now.
            AssistantMessage question = history.get(history.size() - 1);
            store.setGuide(question.id, null);
            history = new java.util.ArrayList<>(history);
            history.set(history.size() - 1, question.withGuide(null));
        }
        if (help != null && cloud) {
            // A cloud model finds its sections with the guide tools, beside any settings ones.
            g.help = help;
            system = system == null ? AssistantHelpTurn.INSTRUCTIONS
                : AssistantHelpTurn.INSTRUCTIONS + "\n\n"
                    + (settingsTurn ? AssistantHelpTurn.SETTINGS_FIRST + "\n\n" : "") + system;
            tools = joined(AssistantHelpTurn.tools(), tools);
            window = Math.max(window / 2, window - AssistantHelpTurn.reserveTokens());
        } else if (!cloud && !history.isEmpty() && history.get(history.size() - 1).isUser()) {
            // An on-device model gets one request: the best sections ride along with the question,
            // and stay with it, so the chat is sent the same way every later turn.
            String excerpts = help == null ? null : help.excerpts(request,
                AssistantHelpTurn.excerptBudget(window));
            AssistantMessage question = history.get(history.size() - 1);
            if (!java.util.Objects.equals(question.guide, excerpts)) {
                store.setGuide(question.id, excerpts);
                history = new java.util.ArrayList<>(history);
                history.set(history.size() - 1, question.withGuide(excerpts));
            }
        }
        if (shown != null && !history.isEmpty() && history.get(history.size() - 1).isUser()) {
            // With this request only: the chat keeps no copy of the user's screen.
            AssistantMessage question = history.get(history.size() - 1);
            history = new java.util.ArrayList<>(history);
            history.set(history.size() - 1, question.withGuide(question.guide == null ? shown : question.guide + "\n\n" + shown));
        }
        ContextFitter.Result fit = ContextFitter.fit(history, window);
        g.fit = fit;
        JSONObject body;
        try {
            body = bodyObject(fit, system, tools, null, modelId);
        } catch (JSONException e) {
            finish(g, AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_OTHER);
            return;
        }
        g.startMs = clock.getAsLong();
        for (int round = 1; ; round++) {
            if (!request(g, body.toString())) return;
            // Refused later, the work is done and stands on the card; and the user may have chosen another model.
            if (round == 1 && g.toolsRefused && !toolless && modelId != null && modelId.equals(modelId()) && !g.stopped) {
                Log.i(LOG_TAG, "The model takes no tools; asking again without");
                withoutTools.put(served(modelId), clock.getAsLong());
                forgetTurn(g);
                answer(g);
                return;
            }
            if (g.stopped || g.errorCode != null) break;
            JSONObject next;
            try {
                next = nextJobRound(g, body);
                if (next == null && g.help != null && !worked(g)) next = nextHelpRound(g, body, request, round);
                if (next != null) {
                    // A command can wait long for the user's word, and another service may have been chosen meanwhile.
                    String asked = modelId();
                    next.put("model", asked);
                    if (g.tellsNotifications && TaiCallerRequests.isRemoteModel(asked)
                        && (notifications == null || !Boolean.TRUE.equals(notifications.sends()))) g.stopped = true;
                }
            } catch (JSONException e) {
                next = null;
            }
            if (next == null || g.stopped) break;
            body = next;
        }
        if (g.stopped) {
            finish(g, AssistantMessage.STATE_STOPPED, null);
        } else if (g.errorCode != null) {
            finish(g, AssistantMessage.STATE_ERROR, g.errorCode);
        } else {
            // The held tag is read and dropped before anything below sees the text.
            MoodTag mood = flushMoodTag(g);
            if (g.jobRounds >= AssistantTerminalTurn.MAX_ROUNDS) dropCalls(g);
            if ((!worked(g) || hasCalls(g)) && settleSettingsTurn(g)) {
                deliverMood(g, mood);
                finish(g, AssistantMessage.STATE_COMPLETE, null);
            } else if (g.refusedCall != null) {
                finish(g, AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_OTHER);
            } else if (textOf(g).isEmpty() && !worked(g)) {
                finish(g, AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_EMPTY_ANSWER);
            } else {
                deliverMood(g, mood);
                store.setMoodTag(g.messageId, g.moodFilter.rawTag());
                finish(g, AssistantMessage.STATE_COMPLETE, null);
            }
        }
    }

    /**
     * Answers as an agent (ADR 0077): the model is given the chat with all its tools were asked and
     * returned, and works with them until it answers in words. Each step is kept as it is made.
     */
    private void agentAnswer(Generation g, @NonNull AssistantAgent agent, @NonNull String modelId,
                             @NonNull List<AssistantMessage> stored, boolean tells) {
        agent.prepare();
        String name = modelId.startsWith(TaiRemoteProvider.MODEL_PREFIX)
            ? modelId.substring(TaiRemoteProvider.MODEL_PREFIX.length()) : modelId;
        java.util.Map<Long, List<String>> steps = store.agentSteps(g.chatId);
        // An agent's answer is sent as what it did, whatever became of its card; any other card as before.
        List<AssistantMessage> plain = new java.util.ArrayList<>(stored.size());
        for (AssistantMessage m : stored) {
            plain.add(m.card != null && steps.containsKey(m.id)
                ? new AssistantMessage(m.id, m.chatId, m.role, m.text, m.state, m.errorCode, m.createdMs) : m);
        }
        AgentTranscript transcript = AssistantAgentTurn.transcript(withoutCards(plain, tells), steps);
        AssistantTerminal shell = terminal;
        String shown = shell == null ? null : AssistantTerminalTurn.shown(shell.shared(g.chatId), agent.window(name));
        if (shown != null) {
            // With this request only: the chat keeps no copy of the user's screen. Their terminal is in reach from the start.
            transcript.addUser(AssistantTerminalTools.SHARED + "\n\n" + shown);
            agent.activated(g.chatId).addAll(AssistantTerminalTools.NAMES);
        }
        transcript.keepWith(message -> store.appendAgentStep(g.chatId, g.messageId, message.toString()));
        ToolContext[] made = new ToolContext[1];
        AssistantAgentTurn turn = new AssistantAgentTurn(approvals, g.chatId, g.messageId, () -> g.stopped,
            job -> onJob(g, job), () -> stepSaid(g), () -> made[0]);
        g.agent = turn;
        ToolContext context = new ToolContext(g.chatId, g.messageId, agent.folder(g.chatId), agent.home, () -> g.stopped,
            turn::onProgress, agent.activated(g.chatId));
        made[0] = context;
        String system = agent.system(g.chatId, name, MoodTagGate.asks(modelId) ? MoodTagPrompt.TEXT : null);
        // Every request of the loop is this answer's: its events are read here as any answer's are.
        ChatTransport watched = (body, sink) -> {
            g.call = null;
            g.cancelSent.set(false);
            // A request sent again after one that failed starts clean.
            g.errorCode = null;
            ChatTransport.Call call = transport.start(body, event -> {
                onEvent(g, event);
                sink.onEvent(event);
            });
            g.call = call;
            if (g.stopped) cancelCall(g);
            return call;
        };
        g.startMs = clock.getAsLong();
        // A summary's words are none of the answer's: only Stop reaches that request.
        ChatTransport aside = (body, sink) -> {
            g.call = null;
            g.cancelSent.set(false);
            ChatTransport.Call call = transport.start(body, sink);
            g.call = call;
            if (g.stopped) cancelCall(g);
            return call;
        };
        AgentLoop.Outcome outcome = new AgentLoop(watched, aside, agent.tools).run(
            new AgentLoop.Request(modelId, system, agent.window(name), AssistantAgent.MAX_STEPS, agent.mode(), agent.compaction(),
                agent.options()),
            transcript, context, turn, turn);
        turn.end();
        if (g.toolsRefused && !outcome.worked && !g.stopped && modelId.equals(modelId())) {
            // The server takes no tools after all: this model is answered the guided way.
            Log.i(LOG_TAG, "The model takes no tools; asking again without");
            withoutTools.put(served(modelId), clock.getAsLong());
            store.deleteAgentSteps(g.messageId);
            forgetTurn(g);
            answer(g);
            return;
        }
        boolean said;
        synchronized (g) {
            said = g.said.length() > 0;
        }
        switch (outcome.end) {
            case STOPPED:
                finish(g, AssistantMessage.STATE_STOPPED, null);
                return;
            case FAILED:
                finish(g, AssistantMessage.STATE_ERROR, g.errorCode != null ? g.errorCode : AssistantMessage.ERROR_OTHER);
                return;
            case EMPTY:
                if (!said) {
                    finish(g, AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_EMPTY_ANSWER);
                    return;
                }
                // What it said while it worked is the answer.
                // fall through
            default:
                MoodTag mood = flushMoodTag(g);
                synchronized (g) {
                    String clean = STRAY_MOOD.matcher(g.text.toString()).replaceAll("").trim();
                    g.text.setLength(0);
                    g.text.append(clean);
                }
                deliverMood(g, mood);
                store.setMoodTag(g.messageId, g.moodFilter.rawTag());
                finish(g, AssistantMessage.STATE_COMPLETE, null);
        }
    }

    /**
     * An agent's step has said its words and begins its calls: they join what the answer said before, and are
     * kept, so that a process that ends during the calls leaves the words they stand after. Gives their length.
     */
    private int stepSaid(Generation g) {
        String said;
        synchronized (g) {
            // A tag written before the answer's end is no mood of the answer: it goes unseen.
            String words = STRAY_MOOD.matcher(g.text.toString()).replaceAll("").trim();
            if (!words.isEmpty()) {
                if (g.said.length() > 0) g.said.append("\n\n");
                g.said.append(words);
            }
            said = g.said.toString();
        }
        resetRound(g);
        store.updateStreaming(g.messageId, said, clock.getAsLong());
        return said.length();
    }

    private static final java.util.regex.Pattern STRAY_MOOD = java.util.regex.Pattern.compile("\\[\\[\\s*mood\\s*:[^\\]]*\\]\\]?");

    /**
     * "What did I miss?": the app picks the notifications and the model writes a line on what waits for the user
     * and one for each app, with nothing else of the chat. What needs no model the app says itself.
     */
    private void sumUp(Generation g, @NonNull AssistantMissedSource source, @Nullable String modelId, int window) {
        Boolean sends = TaiCallerRequests.isRemoteModel(modelId) ? source.sends() : Boolean.TRUE;
        AssistantMissed.Kind own = !source.access() ? AssistantMissed.Kind.NO_ACCESS
            : sends == null ? AssistantMissed.Kind.ASKS : sends ? null : AssistantMissed.Kind.KEPT;
        if (own != null) {
            store.setCard(g.messageId, AssistantMissed.own(own).toJson());
            say(g, source.says(own));
            return;
        }
        AssistantMissed.Picked picked = source.read(false);
        // Nothing since the last summary: what still stands in the shade, then.
        if (picked.apps.isEmpty()) picked = source.read(true);
        if (picked.apps.isEmpty()) {
            say(g, source.saysNone());
            return;
        }
        // Unnamed, the request could still find a model of its own, and that one could be online.
        if (modelId == null) {
            finish(g, AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_MODEL_NOT_DOWNLOADED);
            return;
        }
        AssistantMissed missed = new AssistantMissed(AssistantMissed.Kind.SUMMARY, picked.apps, picked.others);
        // Stored before a word is written: should the process end meanwhile, the chat still knows whose words these are.
        store.setCard(g.messageId, missed.toJson());
        g.missed = missed;
        AssistantMissedPrompt prompt = source.prompt();
        String system = prompt.system();
        String body = prompt.user(AssistantMissed.body(picked, window / 2 - ContextFitter.estimateTokens(system)));
        long now = clock.getAsLong();
        ContextFitter.Result fit = ContextFitter.fit(java.util.Collections.singletonList(new AssistantMessage(0L, g.chatId,
            AssistantMessage.ROLE_USER, body, AssistantMessage.STATE_COMPLETE, null, now)), window);
        String request;
        try {
            request = bodyObject(fit, system, null, null, modelId).toString();
        } catch (JSONException e) {
            finish(g, AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_OTHER);
            return;
        }
        g.startMs = now;
        if (!request(g, request)) return;
        flushMoodTag(g);
        String wrote = textOf(g);
        if (g.stopped) finish(g, AssistantMessage.STATE_STOPPED, null);
        else if (g.errorCode != null) finish(g, AssistantMessage.STATE_ERROR, g.errorCode);
        else if (wrote.trim().isEmpty()) finish(g, AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_EMPTY_ANSWER);
        else {
            AssistantMissed.Read read = AssistantMissed.read(wrote, missed.apps, true);
            store.setCard(g.messageId, missed.with(read, true).toJson());
            source.told(picked.seen);
            g.missed = null;
            say(g, read.now == null ? source.saysCount(picked.count) : waits(read));
        }
    }

    /** The summary's one sentence on what waits for the user; empty while it has not come. */
    @NonNull
    private String waits(@NonNull AssistantMissed.Read read) {
        AssistantMissedSource source = missedSource;
        return read.now == null || source == null ? ""
            : read.now.isEmpty() ? source.says(AssistantMissed.Kind.SUMMARY) : read.now;
    }

    /** Ends the answer with the app's own words. */
    private void say(Generation g, @NonNull String text) {
        synchronized (g) {
            g.text.setLength(0);
            g.text.append(text);
        }
        finish(g, AssistantMessage.STATE_COMPLETE, null);
    }

    /** The summary being written, with the lines that have come; null when it is not that answer. */
    @Nullable
    @Override
    public AssistantMissed liveMissed(long messageId) {
        synchronized (lock) {
            Generation g = writing(messageId);
            AssistantMissed missed = g == null ? null : g.missed;
            return missed == null ? null : missed.with(AssistantMissed.read(textOf(g), missed.apps, false), false);
        }
    }

    /** Whether the chat's model is online and, as far as it is known, takes tools: a terminal can be shared with it. */
    boolean worksInTerminals() {
        String modelId = modelId();
        return terminal != null && TaiCallerRequests.isRemoteModel(modelId) && !toolless(modelId);
    }

    private boolean toolless(@Nullable String modelId) {
        Long refused = modelId == null ? null : withoutTools.get(served(modelId));
        long ago = refused == null ? -1L : clock.getAsLong() - refused;
        return ago >= 0L && ago < REFUSAL_HOLDS_MS;
    }

    /** The same model id may be another one at another address. */
    @NonNull
    private String served(@NonNull String modelId) {
        Supplier<String> address = serverAddress;
        return (address == null ? "" : address.get()) + " " + modelId;
    }

    /** Forgets what an answer was set up with, to set it up again. */
    private static void forgetTurn(Generation g) {
        resetRound(g);
        g.toolsRefused = false;
        g.errorCode = null;
        g.shortlist = null;
        g.registry = null;
        g.help = null;
        g.terminal = null;
        g.agent = null;
    }

    /** The model this answer is served with, or null when that cannot be told. Never throws. */
    @Nullable
    private String modelId() {
        if (modelIdSupplier == null) return null;
        try {
            return modelIdSupplier.get();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The guide, or null when help is off or the guide cannot be read. Never throws. */
    @Nullable
    private AssistantHelpTurn help() {
        Supplier<AssistantHelpTurn> supplier = helpSupplier;
        if (supplier == null) return null;
        try {
            return supplier.get();
        } catch (RuntimeException e) {
            Log.w(LOG_TAG, "Guide unavailable: " + e);
            return null;
        }
    }

    @NonNull
    private static JSONArray joined(@NonNull JSONArray first, @Nullable JSONArray then) {
        if (then != null) for (int i = 0; i < then.length(); i++) first.put(then.opt(i));
        return first;
    }

    /** The answer's work in the terminal moved on: it is kept with the answer and shown. */
    private void onJob(Generation g, @NonNull AssistantJob job) {
        store.setJob(g.messageId, job.toJson());
        notifyMessage(g.chatId, g.messageId);
    }

    /**
     * Sends one request of this answer and waits for its end. Returns false when it failed to run
     * (the answer is then finished, unless it was stopped).
     */
    private boolean request(Generation g, @NonNull String body) {
        // Stopped between two requests of a help answer: the next is never sent.
        if (g.stopped) return true;
        // A Stop from here on cancels this request, not the one before it.
        g.call = null;
        g.cancelSent.set(false);
        try {
            ChatTransport.Call call = transport.start(body, event -> onEvent(g, event));
            g.call = call;
            // A Stop that came before the request existed.
            if (g.stopped) cancelCall(g);
            call.await();
            return true;
        } catch (Exception e) {
            if (!g.stopped) {
                Log.w(LOG_TAG, "Answer failed: " + e);
                finish(g, AssistantMessage.STATE_ERROR,
                    g.errorCode != null ? g.errorCode
                        : e instanceof IOException ? AssistantMessage.ERROR_RUNTIME_DIED
                        : AssistantMessage.ERROR_OTHER);
            }
            return false;
        }
    }

    /** Whether this answer has done anything in the terminal. */
    private static boolean worked(Generation g) {
        AssistantTerminalTurn turn = g.terminal;
        return turn != null && !turn.job().isEmpty();
    }

    private static boolean hasCalls(Generation g) {
        synchronized (g) {
            return !g.toolCalls.isEmpty();
        }
    }

    /** At the round limit: what is still called for is not done, and the answer is what was said. */
    private static void dropCalls(Generation g) {
        synchronized (g) {
            g.toolCalls.clear();
            g.refusedCall = null;
        }
    }

    /**
     * After a request of an answer that may use the terminal: when the reply called it (or, once it
     * is working, the guide), the calls are done one after another and their results join
     * {@code body}, which is returned to be sent again. After {@link AssistantTerminalTurn#MAX_ROUNDS}
     * the next request carries no tools, so the answer comes. A call the server lost is asked for
     * again, twice at most. Null: this reply is no terminal work.
     */
    @Nullable
    private JSONObject nextJobRound(Generation g, @NonNull JSONObject body) throws JSONException {
        AssistantTerminalTurn turn = g.terminal;
        if (turn == null) return null;
        List<JSONObject> calls;
        String text;
        String refused;
        synchronized (g) {
            calls = new java.util.ArrayList<>(g.toolCalls.values());
            text = g.text.toString();
            refused = g.refusedCall;
        }
        if (calls.isEmpty()) {
            boolean lost = AssistantTerminalTurn.namesTerminalTool(refused)
                || (AssistantHelpTurn.isLeakedCall(text) && AssistantTerminalTurn.namesTerminalTool(text));
            if (!lost || g.jobRounds >= AssistantTerminalTurn.MAX_ROUNDS || ++g.lostCalls > 2) return null;
            resetRound(g);
            return body;
        }
        boolean ours = false;
        for (JSONObject call : calls) {
            String name = nameOf(call);
            ours |= AssistantTerminalTurn.isTerminalTool(name)
                || (worked(g) && AssistantHelpTurn.isGuideTool(name));
        }
        // Some models go on calling with no tools offered: that is the end of it.
        if (!ours || g.jobRounds >= AssistantTerminalTurn.MAX_ROUNDS) return null;
        g.jobRounds++;
        JSONArray sent = new JSONArray();
        JSONArray results = new JSONArray();
        for (int i = 0; i < calls.size(); i++) {
            JSONObject call = calls.get(i);
            JSONObject function = call.getJSONObject("function");
            String id = call.optString("id", "");
            if (id.isEmpty()) id = "job_" + g.jobRounds + "_" + i;
            String name = nameOf(call);
            Object arguments = function.opt("arguments");
            String args = arguments == null ? "{}" : arguments.toString();
            String result;
            if (g.stopped) result = "Stopped by the user.";
            else if (AssistantTerminalTurn.isTerminalTool(name)) result = turn.run(name, args);
            else if (AssistantHelpTurn.isGuideTool(name) && g.help != null) result = g.help.run(name, args);
            else result = "Not done. Call this by itself once the terminal work is finished.";
            sent.put(new JSONObject().put("id", id).put("type", "function")
                .put("function", new JSONObject().put("name", name).put("arguments", args)));
            results.put(new JSONObject().put("role", "tool").put("tool_call_id", id).put("content", result));
        }
        JSONArray messages = body.getJSONArray("messages");
        messages.put(new JSONObject().put("role", "assistant").put("content", text).put("tool_calls", sent));
        for (int i = 0; i < results.length(); i++) messages.put(results.get(i));
        AssistantTerminalTurn.trimOldOutput(messages);
        if (g.jobRounds >= AssistantTerminalTurn.MAX_ROUNDS) body.remove("tools");
        synchronized (g) {
            String words = g.text.toString().trim();
            if (!words.isEmpty() && !AssistantHelpTurn.isLeakedCall(words)) {
                if (g.said.length() > 0) g.said.append("\n\n");
                g.said.append(words);
            }
        }
        resetRound(g);
        return body;
    }

    @NonNull
    private static String nameOf(@NonNull JSONObject call) {
        JSONObject function = call.optJSONObject("function");
        return function == null ? "" : function.optString("name", "");
    }

    /**
     * After a request of a help turn: when the model called only guide tools, their answers join
     * {@code body}, which is returned to be sent again. After {@link AssistantHelpTurn#TOOL_ROUNDS}
     * such requests, or a guide call the server refused to parse, the next request is the answering
     * one ({@link #answerBody}). Null: this request's reply is the answer.
     */
    @Nullable
    private JSONObject nextHelpRound(Generation g, @NonNull JSONObject body, @NonNull String question,
                                     int round) throws JSONException {
        AssistantHelpTurn help = g.help;
        if (help == null) return null;
        JSONArray calls = new JSONArray();
        String text;
        String refused;
        synchronized (g) {
            for (JSONObject each : g.toolCalls.values()) calls.put(each);
            text = g.text.toString();
            refused = g.refusedCall;
        }
        if (calls.length() == 0
            && (AssistantHelpTurn.namesGuideTool(refused) || AssistantHelpTurn.isLeakedCall(text))) {
            // The call is lost: the answering request carries the question's best sections instead.
            return answerBody(g, help, question);
        }
        if (calls.length() == 0) return null;
        for (int i = 0; i < calls.length(); i++) {
            JSONObject function = calls.getJSONObject(i).optJSONObject("function");
            if (function == null || !AssistantHelpTurn.isGuideTool(function.optString("name"))) return null;
        }
        JSONArray sent = new JSONArray();
        JSONArray results = new JSONArray();
        for (int i = 0; i < calls.length(); i++) {
            JSONObject call = calls.getJSONObject(i);
            JSONObject function = call.getJSONObject("function");
            String id = call.optString("id", "");
            if (id.isEmpty()) id = "call_" + round + "_" + i;
            String name = function.optString("name");
            Object arguments = function.opt("arguments");
            String args = arguments == null ? "{}" : arguments.toString();
            sent.put(new JSONObject().put("id", id).put("type", "function")
                .put("function", new JSONObject().put("name", name).put("arguments", args)));
            results.put(new JSONObject().put("role", "tool").put("tool_call_id", id)
                .put("content", help.run(name, args)));
        }
        if (round >= AssistantHelpTurn.TOOL_ROUNDS) return answerBody(g, help, question);
        JSONArray messages = body.getJSONArray("messages");
        messages.put(new JSONObject().put("role", "assistant").put("content", text)
            .put("tool_calls", sent));
        for (int i = 0; i < results.length(); i++) messages.put(results.get(i));
        resetRound(g);
        return body;
    }

    /**
     * The request that answers a help turn: the chat as first sent, without the guide's
     * instructions, tools or tool calls, the question carrying the sections the model read and the
     * best ones for it. A model that is shown its own tool calls tends to keep calling tools even
     * with none offered, and some servers then return the call as the answer's text.
     */
    @NonNull
    private JSONObject answerBody(Generation g, @NonNull AssistantHelpTurn help,
                                  @NonNull String question) throws JSONException {
        ContextFitter.Result fit = g.fit;
        if (fit == null) throw new JSONException("no chat");
        JSONObject body = bodyObject(fit, g.answerSystem, g.answerTools,
            help.answerExcerpts(question, AssistantHelpTurn.ANSWER_BUDGET_TOKENS), null);
        resetRound(g);
        g.help = null;
        return body;
    }

    /** Forgets a request whose reply was tool calls, so the next one's reply is read afresh. */
    private static void resetRound(Generation g) {
        synchronized (g) {
            g.text.setLength(0);
            g.released.setLength(0);
            g.moodFilter = new MoodTagFilter();
            g.toolCalls.clear();
            g.refusedCall = null;
            g.finishSeen = false;
            if (g.outputTokens > 0) g.earlierTokens += g.outputTokens;
            g.outputTokens = -1;
        }
    }

    private static void appendToLastUser(@NonNull JSONArray messages, @NonNull String note)
        throws JSONException {
        for (int i = messages.length() - 1; i >= 0; i--) {
            JSONObject m = messages.getJSONObject(i);
            if (!"user".equals(m.optString("role"))) continue;
            m.put("content", m.optString("content", "") + "\n\n" + note);
            return;
        }
    }

    /** Ends the stream filter: the text it still held joins the answer. Returns the tag it found. */
    @NonNull
    private static MoodTag flushMoodTag(Generation g) {
        synchronized (g) {
            g.released.setLength(0);
            g.moodFilter.flush(g.released);
            g.text.append(g.released);
            g.released.setLength(0);
            return g.moodFilter.tag();
        }
    }

    /** Tells the listeners the tag's mood. Logs only whether there was one, never the text. */
    private void deliverMood(Generation g, @NonNull MoodTag tag) {
        if (tag.isEmpty()) {
            Log.d(LOG_TAG, "mood: no tag");
            return;
        }
        Log.d(LOG_TAG, "mood: tag ok");
        final long chatId = g.chatId;
        final long messageId = g.messageId;
        notifier.execute(() -> {
            for (Listener l : listeners) l.onMoodTag(chatId, messageId, tag);
        });
    }

    /**
     * A settings card is not sent back to the model: an applied one becomes the one line saying what
     * was applied, any other card leaves its answer and the request before it out. A summary of the
     * notifications is told with its lines, or left out as well where they may not go ({@code notifications}).
     */
    @NonNull
    private static List<AssistantMessage> withoutCards(@NonNull List<AssistantMessage> history, boolean notifications) {
        List<AssistantMessage> out = null;
        for (int i = 0; i < history.size(); i++) {
            AssistantMessage m = history.get(i);
            boolean summed = !m.isUser() && AssistantMissed.isCard(m.card);
            AssistantMissed missed = summed ? m.missed() : null;
            SettingsCard card = m.isUser() || summed ? null : SettingsCard.fromJson(m.card);
            if (card == null && !summed) {
                if (out != null) out.add(m);
                continue;
            }
            if (out == null) out = new java.util.ArrayList<>(history.subList(0, i));
            String note = card != null ? card.note() : missed != null && notifications ? missed.told(m.text) : null;
            if (note != null) {
                out.add(new AssistantMessage(m.id, m.chatId, m.role, note, m.state, m.errorCode, m.createdMs));
            } else if (!out.isEmpty() && out.get(out.size() - 1).isUser()) {
                // Nothing is sent for the card, so its request goes too: turns keep alternating.
                out.remove(out.size() - 1);
            }
        }
        return out == null ? history : out;
    }

    @NonNull
    private static String lastUserText(@NonNull List<AssistantMessage> history) {
        for (int i = history.size() - 1; i >= 0; i--) {
            if (history.get(i).isUser()) return history.get(i).text;
        }
        return "";
    }

    /**
     * Reads the model's reply as a settings turn: a card for the changes it proposed, its question
     * or words, or "No matching setting". Returns false when the turn was not a settings turn or the
     * answer is just text, which then ends as any answer does. A call the server refused is read
     * from what the model wrote; false when no change or question comes of it.
     */
    private boolean settleSettingsTurn(Generation g) {
        AssistantSettingsTurn.Shortlist shortlist = g.shortlist;
        SettingsRegistry registry = g.registry;
        if (shortlist == null || registry == null) return false;
        JSONArray calls;
        String refused;
        synchronized (g) {
            calls = new JSONArray();
            for (JSONObject each : g.toolCalls.values()) calls.put(each);
            refused = g.refusedCall;
        }
        AssistantSettingsTurn.Answer answer = AssistantSettingsTurn.interpret(registry, shortlist,
            refused != null ? refused : textOf(g), calls);
        if (refused != null && answer.changes.isEmpty() && answer.question == null) return false;
        SettingsCard card = AssistantSettingsTurn.card(shortlist, answer);
        String text;
        if (card != null) {
            cards.put(g.messageId, card);
            text = card.summary();
        } else if (answer.question != null) {
            text = answer.question;
        } else if (!answer.text.isEmpty()) {
            text = answer.text;
        } else {
            // No valid call and no words of its own: the model found nothing to change.
            card = SettingsCard.noMatch(lastUserText(store.messages(g.chatId)));
            cards.put(g.messageId, card);
            text = card.summary();
        }
        synchronized (g) {
            g.text.setLength(0);
            g.text.append(text);
        }
        return true;
    }

    private void collectToolCalls(Generation g, @NonNull JSONObject chunk) {
        JSONArray choices = chunk.optJSONArray("choices");
        JSONObject choice = choices == null ? null : choices.optJSONObject(0);
        JSONObject delta = choice == null ? null : choice.optJSONObject("delta");
        JSONArray calls = delta == null ? null : delta.optJSONArray("tool_calls");
        if (calls == null) return;
        synchronized (g) {
            for (int i = 0; i < calls.length(); i++) {
                JSONObject call = calls.optJSONObject(i);
                JSONObject function = call == null ? null : call.optJSONObject("function");
                if (function == null) continue;
                int index = call.optInt("index", i);
                JSONObject held = g.toolCalls.get(index);
                try {
                    if (held == null) {
                        g.toolCalls.put(index, new JSONObject(call.toString()));
                    } else {
                        JSONObject heldFunction = held.getJSONObject("function");
                        String name = function.optString("name", "");
                        if (!name.isEmpty()) heldFunction.put("name", name);
                        Object arguments = function.opt("arguments");
                        if (arguments instanceof String) {
                            heldFunction.put("arguments", heldFunction.optString("arguments", "") + arguments);
                        } else if (arguments != null) {
                            heldFunction.put("arguments", arguments);
                        }
                    }
                } catch (JSONException ignored) {
                    // A malformed chunk is not a call.
                }
            }
        }
    }

    private void onEvent(Generation g, FeatureRequest.Event event) throws IOException {
        if (g.loading && event.type != FeatureRequest.Event.Type.LOADING) {
            // The model is up and the queue is clear: load and wait time are not the answer's.
            g.loading = false;
            g.startMs = clock.getAsLong();
        }
        if (event.usage != null && event.usage.has("completion_tokens")) {
            g.outputTokens = Math.max(0, event.usage.optInt("completion_tokens", 0));
        }
        switch (event.type) {
            case WAITING:
                g.loading = true;
                setPhase(g, AnswerPhase.WAITING);
                return;
            case LOADING:
                g.loading = true;
                setPhase(g, AnswerPhase.LOADING);
                return;
            case ERROR:
                Log.w(LOG_TAG, "Answer failed: " + event.errorCode);
                JSONObject tai = event.openAi == null ? null : event.openAi.optJSONObject("tai");
                if (tai == null || !tai.optBoolean(TaiRemoteClient.REMOTE)) {
                    g.errorCode = AssistantMessage.errorFor(event.errorCode);
                    return;
                }
                String refused = tai.optString(TaiRemoteClient.FAILED_GENERATION, "");
                if ((g.shortlist != null || g.help != null || g.terminal != null) && !refused.isEmpty()) {
                    // The model's call may still be readable: the settings turn decides at the end,
                    // or the help turn answers without it.
                    synchronized (g) {
                        g.refusedCall = refused;
                    }
                    return;
                }
                g.toolsRefused = TaiRemoteClient.NO_TOOLS.equals(event.errorCode);
                g.errorCode = AssistantMessage.remoteErrorFor(event.errorCode,
                    tai.optInt("_statusCode", 0), tai.optLong(TaiRemoteClient.RETRY_AT_MS, 0L));
                return;
            case DONE:
                return;
            default:
                break;
        }
        // TEXT
        setPhase(g, AnswerPhase.STARTED);
        if (g.stopped) {
            // The request may still be generating for nobody: end it, then stop reading.
            cancelCall(g);
            throw new IOException("stopped");
        }
        if (event.finishReason != null) g.finishSeen = true;
        if ((g.shortlist != null || g.help != null || g.terminal != null) && event.openAi != null) {
            collectToolCalls(g, event.openAi);
        }
        if (!event.reasoning.isEmpty()) {
            if (g.firstTokenMs < 0L) g.firstTokenMs = clock.getAsLong();
            appendThinking(g, event.reasoning);
        }
        if (!event.text.isEmpty()) {
            long now = clock.getAsLong();
            if (g.firstTokenMs < 0L) g.firstTokenMs = now;
            endThinking(g, now);
            appendDelta(g, event.text);
        }
    }

    private void setPhase(Generation g, AnswerPhase phase) {
        if (g.phase == phase) return;
        g.phase = phase;
        notifyMessage(g.chatId, g.messageId);
    }

    private void appendDelta(Generation g, String delta) {
        long now = clock.getAsLong();
        boolean persist;
        boolean notify;
        String snapshot = null;
        synchronized (g) {
            if (g.done) return;
            // The tag is held back, so the store, the listeners and the live text never see it.
            g.released.setLength(0);
            g.moodFilter.feed(delta, g.released);
            if (g.released.length() == 0) return;
            g.text.append(g.released);
            persist = now - g.lastPersistMs >= PERSIST_INTERVAL_MS;
            notify = now - g.lastNotifyMs >= NOTIFY_INTERVAL_MS;
            if (persist) {
                g.lastPersistMs = now;
                snapshot = whole(g);
            }
            if (notify) g.lastNotifyMs = now;
        }
        if (snapshot != null) {
            AssistantMissed missed = g.missed;
            if (missed != null) snapshot = waits(AssistantMissed.read(snapshot, missed.apps, false));
            store.updateStreaming(g.messageId, snapshot, now);
        }
        if (notify || persist) notifyMessage(g.chatId, g.messageId);
    }

    private void appendThinking(Generation g, String delta) {
        long now = clock.getAsLong();
        String snapshot = null;
        boolean notify;
        synchronized (g) {
            if (g.done) return;
            if (g.thinkStartMs < 0L) g.thinkStartMs = now;
            g.thinking.append(delta);
            if (now - g.lastThinkPersistMs >= PERSIST_INTERVAL_MS) {
                g.lastThinkPersistMs = now;
                snapshot = g.thinking.toString();
            }
            notify = now - g.lastNotifyMs >= NOTIFY_INTERVAL_MS;
            if (notify) g.lastNotifyMs = now;
        }
        if (snapshot != null) store.setThinking(g.messageId, snapshot, null);
        if (notify || snapshot != null) notifyMessage(g.chatId, g.messageId);
    }

    /** The first answer text after thinking ends it: saves the thinking with its time at once. */
    private void endThinking(Generation g, long now) {
        String snapshot;
        long ms;
        synchronized (g) {
            if (g.done || g.thinkStartMs < 0L || g.thinkEndMs >= 0L) return;
            g.thinkEndMs = now;
            ms = now - g.thinkStartMs;
            snapshot = g.thinking.toString();
        }
        store.setThinking(g.messageId, snapshot, ms);
    }

    /** All of the answer: what it said before its work, and what it says now. Called with {@code g} held. */
    @NonNull
    private static String whole(Generation g) {
        if (g.said.length() == 0) return g.text.toString();
        return g.text.length() == 0 ? g.said.toString() : g.said + "\n\n" + g.text;
    }

    private static String textOf(Generation g) {
        synchronized (g) {
            return g.text.toString();
        }
    }

    /** Ends the answer once: saves it in its final state and lets the next one start. */
    private void finish(Generation g, String state, @Nullable String errorCode) {
        String text;
        String thinking = null;
        Long thinkingMs = null;
        long now = clock.getAsLong();
        AssistantMissed missed = g.missed;
        synchronized (g) {
            if (g.done || g.messageId <= 0L) return;
            g.done = true;
            text = whole(g);
            if (g.thinkStartMs >= 0L) {
                if (g.thinkEndMs < 0L) g.thinkEndMs = now;
                thinking = g.thinking.toString();
                thinkingMs = g.thinkEndMs - g.thinkStartMs;
            }
        }
        Long duration = null;
        Long ttft = null;
        Integer tokens = null;
        boolean answered = AssistantMessage.STATE_COMPLETE.equals(state)
            || (AssistantMessage.STATE_STOPPED.equals(state) && !text.isEmpty());
        if (answered && g.startMs >= 0L && g.firstTokenMs >= g.startMs) {
            duration = now - g.startMs;
            ttft = g.firstTokenMs - g.startMs;
            // Time spent in tools is none of the model's: an agent's answer that worked tells how long it took, no speed.
            AssistantAgentTurn agent = g.agent;
            if (g.outputTokens >= 0 && (agent == null || agent.job().isEmpty())) tokens = g.outputTokens + g.earlierTokens;
        }
        // Cut short, a summary keeps the lines it has.
        if (missed != null) {
            AssistantMissed.Read read = AssistantMissed.read(text, missed.apps, false);
            text = waits(read);
            store.setCard(g.messageId, missed.with(read, false).toJson());
        }
        store.updateMessage(g.messageId, text, state, errorCode, now, duration, ttft, tokens);
        store.setThinking(g.messageId, thinking, thinkingMs);
        clear(g);
        notifyMessage(g.chatId, g.messageId);
        notifyChats();
        drainWaiting();
    }

    private void clear(Generation g) {
        synchronized (lock) {
            running.remove(g.chatId, g);
        }
    }

    /**
     * The request body, with {@code excerpts} (guide sections) after the last user text. It names the
     * model it was written for: what may be in it was decided by whether that one is online.
     */
    @NonNull
    static JSONObject bodyObject(@NonNull ContextFitter.Result fit, @Nullable String system,
                                 @Nullable JSONArray tools, @Nullable String excerpts, @Nullable String modelId)
        throws JSONException {
        JSONArray messages = new JSONArray();
        if (system != null) messages.put(new JSONObject().put("role", "system").put("content", system));
        for (ContextFitter.Sent sent : fit.sent) {
            messages.put(new JSONObject().put("role", sent.role).put("content", sent.text));
        }
        if (excerpts != null) appendToLastUser(messages, excerpts);
        JSONObject body = new JSONObject().putOpt("model", modelId).put("messages", messages).put("stream", true)
            .put("stream_options", new JSONObject().put("include_usage", true));
        if (tools != null) body.put("tools", tools);
        return body;
    }

    private void notifyMessage(long chatId, long messageId) {
        notifier.execute(() -> {
            for (Listener l : listeners) l.onMessageChanged(chatId, messageId);
        });
    }

    private void notifyRejected(long chatId, @NonNull String text) {
        notifier.execute(() -> {
            for (Listener l : listeners) l.onSendRejected(chatId, text);
        });
    }

    private void notifyChats() {
        notifier.execute(() -> {
            for (Listener l : listeners) l.onChatsChanged();
        });
    }
}
