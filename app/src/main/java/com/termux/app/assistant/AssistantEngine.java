package com.termux.app.assistant;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.ai.FeatureRequest;
import com.termux.ai.TaiCallerRequests;
import com.termux.ai.TaiFeaturePlans;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiRemoteClient;
import com.termux.ai.TaiRemoteProvider;
import com.termux.app.assistant.agent.AgentImage;
import com.termux.app.assistant.agent.AgentHooks;
import com.termux.app.assistant.agent.AgentLoop;
import com.termux.app.assistant.agent.AgentSteer;
import com.termux.app.assistant.agent.AgentTranscript;
import com.termux.app.assistant.agent.knowledge.AgentKnowledge;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.extensions.AssistantExtensions;
import com.termux.app.assistant.extensions.ExtensionAnswer;
import com.termux.app.assistant.link.AgentEnd;
import com.termux.app.assistant.mood.MoodTag;
import com.termux.app.assistant.mood.MoodTagFilter;
import com.termux.app.settings.LauncherSettings;
import com.termux.app.settings.LauncherSettingsAdapters;
import com.termux.app.terminal.TerminalActionDispatcher;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import com.termux.app.assistant.usage.ContextUsage;
import com.termux.app.assistant.usage.PriceFiles;
import com.termux.app.assistant.usage.UsageLedger;
import com.termux.app.assistant.usage.UsageMeter;

import com.termux.app.assistant.agent.tools.EarlierFiles;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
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
    public static final long PERSIST_INTERVAL_MS = 1000L;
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

        /** The model of the running answer got a question sent with {@link AssistantEngine#steer}. */
        default void onSteered(long chatId, long messageId, @NonNull String text) {
        }

        /** What waits to be steered into the chat's answer changed. */
        default void onQueueChanged(long chatId) {
        }

        /** An online request of the answer ended, and {@link #usage} knows what it took. */
        default void onUsageChanged(long chatId, long messageId) {
        }

        /**
         * A question the engine accepted could not be stored (its chat is gone): no answer will
         * come, and the text is handed back.
         */
        default void onSendRejected(long chatId, @NonNull String text) {
        }

        /** As {@link #onSendRejected(long, String)}, with the question's picture files to hand back too. */
        default void onSendRejected(long chatId, @NonNull String text, @NonNull List<File> images) {
            onSendRejected(chatId, text);
        }

        /**
         * An extension dealt with a question itself (ADR 0081): it is in the chat no more, or never
         * reaches the answer it was sent into, and no answer to it comes.
         */
        default void onHandled(long chatId, @NonNull String text) {
        }

        /** An answer ended, as {@code state} ({@link AssistantMessage}) says; before its last {@link #onMessageChanged}. */
        default void onEnded(long chatId, long messageId, @NonNull String state) {
        }
    }

    /** Who hears of every answer from the first on ({@link #watch}). */
    private static final List<Listener> WATCHERS = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** {@code watcher} hears this engine once there is one: asking does not make it, which reads the chats. */
    static synchronized void watch(@NonNull Listener watcher) {
        if (WATCHERS.contains(watcher)) return;
        WATCHERS.add(watcher);
        if (sInstance != null) sInstance.addListener(watcher);
    }

    static synchronized void unwatch(@NonNull Listener watcher) {
        WATCHERS.remove(watcher);
        if (sInstance != null) sInstance.removeListener(watcher);
    }

    /** The engine if something has needed it; null before. */
    @Nullable
    static synchronized AssistantEngine started() {
        return sInstance;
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
    /** How an online model that takes tools is answered (ADR 0078); null means every model is guided. */
    @Nullable private volatile AssistantAgent agent;
    /** The user's extensions (ADR 0081); null for none. */
    @Nullable private volatile AssistantExtensions extensions;
    /** Writes down what online requests take; null for nobody. */
    @Nullable private volatile UsageMeter meter;
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Object lock = new Object();
    /** The answer each chat has now, the one that began first first. Guarded by {@link #lock}. */
    private final java.util.Map<Long, Generation> running = new java.util.LinkedHashMap<>();
    /** The answers of a chat that has a thread, which run one after another there: a stopped one ends before the next begins. */
    private final java.util.Map<Long, java.util.ArrayDeque<Generation>> lines = new java.util.HashMap<>();
    /** The waiting answers that found no place, and where they looked for one. Guarded by {@link #lock}. */
    private java.util.Map<Long, Room> placeless = java.util.Collections.emptyMap();
    /** The coding agents that work in chats of their own (ADR 0091); null for none. */
    @Nullable private volatile AgentLinks links;
    @Nullable private volatile OtherAgents others;
    /** How many of those work at once. */
    private volatile int mostAgents = 2;
    /** The chats whose waiting questions take no turn, under {@link #lock}. */
    private final java.util.Set<Long> aside = new java.util.HashSet<>();
    /** The agents' chats whose waiting answers are being stopped: none of them begins now. Under {@link #lock}. */
    private final java.util.Set<Long> halted = new java.util.HashSet<>();
    private volatile boolean modelReady = true;
    @Nullable private volatile File images;
    /** The chats' copies of the other files they were sent; null for nowhere. */
    @Nullable private volatile AttachedCopies attached;
    /** What files were before a chat changed them; null for nowhere. */
    @Nullable private volatile EarlierFiles earlier;
    @Nullable private volatile AssistantStorage storage;
    /** Told how many days old output is kept, when that may be news: the daily clean-up is planned by it. */
    @NonNull private volatile IntConsumer daily = keepDays -> { };

    /** Who makes an answer; each has places of its own. */
    private enum Room { PHONE, ONLINE, AGENT }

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
        /** The coding agent whose chat it is, which makes it; null for the Assistant's own. Set before a place is looked for. */
        @Nullable volatile StartedAgent other;
        /** The agents this answer started, by their chats: they stop with it. Guarded by itself. */
        final java.util.Set<Long> started = new java.util.HashSet<>();
        /** Who started the agent stopped it, and need not be told. */
        volatile boolean quiet;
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
        /** When the thinking at hand began and when its newest words came; -1 while it does not think. */
        long thinkStartMs = -1L, thoughtAtMs = -1L;
        /** How long it thought before that, without what it said and did between; -1 for not at all. */
        long thoughtMs = -1L;
        long lastThinkPersistMs;
        /** How long {@link #thinking} was as the request at hand was made, and {@link #thoughtMs}. */
        int thoughtBefore;
        long thoughtMsBefore = -1L;
        /** The notifications may not go to this answer's model: a summary it makes is made without them. */
        boolean untold;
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
        /** The agent's work as the store has it, by what a user would notice of it, and when that was written. */
        String keptJob = "";
        long lastJobPersistMs;
        long lastNotifyMs;
        /** Request start (queue wait and model load excluded), first token and the runtime's token count; -1 when unknown. */
        volatile long startMs = -1L;
        volatile long firstTokenMs = -1L;
        volatile int outputTokens = -1;
        /** Output tokens of the requests before this one, for an answer that took several. */
        int earlierTokens;
        volatile boolean loading;
        /** Settings turn: what the model was offered, and the tool calls it streamed, by index. */
        @Nullable AssistantSettingsTurn.Shortlist shortlist;
        @Nullable SettingsRegistry registry;
        final java.util.TreeMap<Integer, JSONObject> toolCalls = new java.util.TreeMap<>();
        /** Settings turn: what the model wrote for a call the server refused to parse; null when none. */
        @Nullable String refusedCall;
        /** This answer is an agent's: its calls, as the page shows them; null otherwise. */
        @Nullable volatile AssistantAgentTurn agent;
        /** Whether a question can still be sent into it. Guarded by the engine's lock. */
        boolean takesSteer;
        /** Questions sent into it that its model does not have yet; guarded by itself. */
        final java.util.List<Waiting> queued = new java.util.ArrayList<>();
        /** Those the loop has taken and not yet kept, in order; guarded by {@link #disk}. */
        final java.util.ArrayDeque<Waiting> delivering = new java.util.ArrayDeque<>();
        /** The picture files a question is sent with. */
        @NonNull java.util.List<File> files = java.util.Collections.emptyList();
        /** The extensions were hashed and loaded for its question: the answer does not do it again. */
        boolean extensionsLoaded;
        /** Held while the store's copy of the queue changes, so none is written after it has left. */
        final Object disk = new Object();

        Generation(long chatId, @Nullable String userText, long retryMessageId) {
            this.chatId = chatId;
            this.userText = userText;
            this.retryMessageId = retryMessageId;
        }

        @NonNull
        Room room() {
            return other != null ? Room.AGENT : onPhone ? Room.PHONE : Room.ONLINE;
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
            AssistantWeb.getInstance(app).setAtWork(sInstance::isGenerating);
            sInstance.setAgent(AssistantAgent.forApp(app, () -> deviceRegistry(app), AssistantCards.shared(),
                AssistantShells.shared()));
            sInstance.setMeter(new UsageMeter(sInstance.usage(), new PriceFiles(app, new java.io.File(
                com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH, ".assistant/prices.json")), System::currentTimeMillis));
            sInstance.setMissed(new AssistantMissedSource(app));
            File images = new File(app.getFilesDir(), "assistant/images");
            sInstance.setImages(images);
            AttachedCopies attached = new AttachedCopies(new File(com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH, AssistantAgent.CHATS),
                new File(app.getFilesDir(), "assistant/attached"));
            sInstance.setAttached(attached);
            File earlier = new File(app.getFilesDir(), "assistant/earlier");
            sInstance.setEarlier(new EarlierFiles(earlier));
            sInstance.setStorage(new AssistantStorage(sInstance.store, new File(com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH),
                images, earlier, sInstance::works), keepDays -> AssistantCleanUp.plan(app, keepDays));
            sInstance.storage().setWeb(() -> AssistantWeb.getInstance(app).delete());
            sInstance.storage().setAttached(attached);
            sInstance.giveWork(app);
            sInstance.setExtensions(AssistantExtensions.forApp(app, sInstance.store, sInstance.extensionsApp()));
            AssistantChatStore store = sInstance.store;
            AssistantInbox.shared().setEnds(new AssistantInbox.Ends() {
                @Override public void add(@NonNull AssistantChatStore.End end, @NonNull Runnable written) {
                    control.execute(() -> {
                        onDisk(() -> store.addEnd(end));
                        main.post(written);
                    });
                }

                @Override public void restore(@NonNull AssistantChatStore.End end, @NonNull Runnable written) {
                    control.execute(() -> {
                        onDisk(() -> store.restoreEnd(end));
                        main.post(written);
                    });
                }

                @Override public void remove(long chatId, @NonNull Runnable written) {
                    control.execute(() -> {
                        onDisk(() -> store.removeEnd(chatId));
                        main.post(written);
                    });
                }
            });
            sInstance.addListener(AssistantInbox.shared());
            main.post(() -> AssistantInbox.shared().addListener(new AssistantNotices(AssistantInbox.shared(), new AssistantNotices.Phone(app), control,
                chat -> {
                    AssistantChat its = store.chat(chat);
                    return its == null ? null : its.title;
                })));
            for (Listener watcher : WATCHERS) sInstance.addListener(watcher);
        }
        return sInstance;
    }

    /** Lets the agent of this phone give work to the coding agents that are installed, while the user has that on. */
    private void giveWork(@NonNull Context app) {
        AssistantAgent agent = java.util.Objects.requireNonNull(this.agent);
        AssistantBash bash = new AssistantBash(app);
        java.util.concurrent.ScheduledExecutorService clock = Executors.newSingleThreadScheduledExecutor(r -> daemon(r, "assistant-agents"));
        AgentLinks links = new AgentLinks(new AgentLinks.Programs() {
            @Nullable @Override public File find(@NonNull com.termux.app.assistant.link.CodingAgent each) {
                return AssistantBash.program(each.program);
            }

            @NonNull @Override public com.termux.app.assistant.link.AgentLink.Starter starter(long chatId) {
                return (argv, folder, more) -> bash.converse(argv, folder, more, chatId);
            }

            @Override public void end(@NonNull Process process) {
                bash.end(process);
            }

            @Nullable @Override public String tells() {
                return LauncherctlBrowser.tells(app);
            }
        }, new File(app.getFilesDir(), "assistant/agents"), clock);
        // Each is a program of some hundred megabytes.
        setLinks(links, com.termux.ai.TaiDeviceTier.from(com.termux.ai.TaiDeviceTier.deviceRamClassBytes(app)) == com.termux.ai.TaiDeviceTier.TIER_1 ? 2 : 4);
        OtherAgents.Git git = (folder, words, gone) -> {
            File program = AssistantBash.program("git");
            if (program == null) throw new IOException("git is not installed");
            List<String> argv = new java.util.ArrayList<>(words);
            argv.add(0, program.getPath());
            return bash.failure(argv, folder, gone);
        };
        storage().setGit(git);
        OtherAgents agents = new OtherAgents(this, store, agent, links, new OtherAgentSettings(app)::isOn, git);
        OtherAgentTools.addTo(agent.tools, agents);
        others = agents;
    }

    /** The work given to coding agents; null for none. */
    @Nullable
    OtherAgents others() {
        return others;
    }

    void setStorage(@NonNull AssistantStorage storage, @NonNull IntConsumer daily) {
        this.storage = storage;
        this.daily = daily;
    }

    /** What the Assistant keeps on the phone, to show and remove. */
    @NonNull
    public AssistantStorage storage() {
        return java.util.Objects.requireNonNull(storage);
    }

    /** How many days what the tools printed is kept in a chat after its last use; 0 for as long as the chat. */
    public int keepDays() {
        return store.keepDays();
    }

    public void setKeepDays(int days) {
        store.setKeepDays(days);
        daily.accept(days);
    }

    /**
     * Lets go what the user does not keep any longer: the oldest of the long outputs, in chats not used for that many
     * days all but the ends of what the tools printed, and what a deleted chat left behind. Between two chats it ends
     * when {@code stopped}.
     */
    @WorkerThread
    void cleanUp(@NonNull BooleanSupplier stopped) {
        int days = store.keepDays();
        AssistantStorage storage = this.storage;
        AssistantAgent agent = this.agent;
        if (days == 0 || storage == null) return;
        long now = clock.getAsLong(), before = now - TimeUnit.DAYS.toMillis(days);
        if (agent != null) agent.trimOutputs(this::works, now);
        clearGone(storage);
        for (long chat : store.longSteps(before, AgentTranscript.LONG_RESULT_CHARS)) {
            if (stopped.getAsBoolean()) return;
            if (!works(chat)) store.rewriteSteps(chat, before, AgentTranscript::shortened);
        }
        store.compact();
    }

    /** What goes with a chat, of chats that are no more: the app may have ended before it was all removed. */
    private static void clearGone(AssistantStorage storage) {
        storage.clearGone(AssistantStorage.Kind.PICTURES);
        storage.clearGone(AssistantStorage.Kind.OUTPUT);
        storage.clearGone(AssistantStorage.Kind.CHATS);
    }

    void setExtensions(@Nullable AssistantExtensions extensions) {
        this.extensions = extensions;
    }

    /** The extensions, to list, enable and answer them; null for none. */
    @Keep
    @Nullable
    public AssistantExtensions extensions() {
        return extensions;
    }

    /** What extensions may have the engine do. */
    @NonNull
    AssistantExtensions.App extensionsApp() {
        return new AssistantExtensions.App() {
            @NonNull @Override public java.io.File folder(long chatId) {
                AssistantAgent agent = AssistantEngine.this.agent;
                return agent != null ? agent.workingFolder(chatId) : AssistantAgent.folder(new java.io.File(
                    com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH), chatId);
            }

            @Override public boolean send(long chatId, @NonNull String text) {
                return AssistantEngine.this.send(chatId, text);
            }

            @Override public void stop(long chatId) {
                AssistantEngine.this.stop(chatId);
            }

            @Override public void chatsChanged() {
                notifyChats();
            }
        };
    }

    void setMeter(@Nullable UsageMeter meter) {
        this.meter = meter;
    }

    /** What the online requests took, by answer, chat, day, model or service. Off the main thread. */
    @NonNull
    public UsageLedger usage() {
        return store.usage();
    }

    /**
     * How much of its model's window the chat takes now; of one not begun yet (no id), what goes with its first
     * question. Null without a model. Off the main thread.
     */
    @Nullable
    public ContextUsage contextUsage(long chatId) {
        AssistantAgent agent = this.agent;
        // An agent's own business.
        if (links != null && store.agentOf(chatId) != null) return null;
        String modelId = modelId();
        if (modelId == null) return null;
        boolean remote = TaiCallerRequests.isRemoteModel(modelId);
        if (agent == null || !remote || toolless(modelId)) {
            // No agent's: the model gets what of the chat fits.
            int window = windowSource.servingWindowTokens(), used = 0;
            if (window <= 0) window = FALLBACK_WINDOW_TOKENS;
            for (AssistantMessage m : withoutCards(store.messages(chatId), tells(remote))) {
                if (ContextFitter.isSendable(m)) used += ContextFitter.estimateTokens(ContextFitter.sentText(m));
            }
            return ContextUsage.ofWhatFits(used, window);
        }
        String name = nameOf(modelId);
        return AgentLoop.contextOf(transcript(chatId, store.messages(chatId), tells(true)), agent.system(chatId, name, moodLine(modelId), store.folder(chatId)),
            agent.tools(agent.inSandbox(chatId)), agent.activated(chatId), agent.window(name), agent.compaction());
    }

    /** Whether a summary of the notifications in the chat may be sent on. */
    private boolean tells(boolean remote) {
        AssistantMissedSource notifications = missedSource;
        return !remote || notifications != null && Boolean.TRUE.equals(notifications.sends());
    }

    /** The model as its service names it. */
    @NonNull
    private static String nameOf(@NonNull String modelId) {
        return modelId.startsWith(TaiRemoteProvider.MODEL_PREFIX) ? modelId.substring(TaiRemoteProvider.MODEL_PREFIX.length()) : modelId;
    }

    /** Starts a request of {@code g}'s, metered when its model is online. */
    @NonNull
    private ChatTransport.Call start(Generation g, @NonNull String body, @NonNull FeatureRequest.Sink sink,
                                     @NonNull UsageLedger.Purpose purpose) throws Exception {
        UsageMeter meter = this.meter;
        String model;
        try {
            model = new JSONObject(body).optString("model");
        } catch (JSONException e) {
            model = "";
        }
        if (meter == null || !TaiCallerRequests.isRemoteModel(g.modelId)) return transport.start(body, sink);
        Supplier<String> address = serverAddress;
        String at = address == null ? null : address.get();
        return meter.start(transport, body, sink, g.chatId, g.messageId, purpose, at == null ? "" : at, nameOf(model), () -> notifier.execute(() -> {
            for (Listener l : listeners) l.onUsageChanged(g.chatId, g.messageId);
        }));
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
        return agent == null ? null : agent.job();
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

    /** Deletes a chat for good, with its answer being written; {@code files}: and what was made in it. Main thread. */
    public void deleteChat(long chatId, boolean files) {
        // First in line, as in deleteAllChats.
        controlExecutor.execute(() -> {
            List<StartedAgent> its = store.agentsStartedBy(chatId);
            onDisk(() -> {
                cards.forget(store.messages(chatId));
                store.deleteChat(chatId);
                store.compact();
            });
            // An agent's chat is part of the one that started it.
            for (StartedAgent each : its) notifier.execute(() -> deleteChat(each.chatId, files));
            notifyChats();
        });
        stop(chatId);
        chatDeleted(chatId, files);
    }

    @Override
    public void chatDeleted(long chatId, boolean files) {
        approvals.forgetChat(chatId);
        AssistantStorage storage = this.storage;
        AssistantAgent agent = this.agent;
        AttachedCopies attached = this.attached;
        // In line behind what stops the chat's commands: one that still ran would write into what is being removed.
        controlExecutor.execute(() -> {
            // First: the chat's folder goes only when it is empty.
            if (attached != null) attached.chatDeleted(chatId);
            if (agent != null) agent.chatDeleted(chatId);
            closeAgent(chatId);
            if (files && storage != null) removeFiles(() -> storage.deleteFiles(chatId));
            if (storage != null) storage.clearGone(AssistantStorage.Kind.CHATS);
        });
        deleteImages(chatId);
        AssistantExtensions extensions = this.extensions;
        if (extensions != null) extensions.chatDeleted(chatId);
        AssistantTerminal shell = terminal;
        if (shell != null) shell.endChat(chatId);
    }

    /** Ends the program of the chat's agent and closes its web page, which may take a moment: on a thread of its own. */
    private void closeAgent(long chatId) {
        AgentLinks links = this.links;
        streamExecutor.execute(() -> {
            if (links != null) links.close(chatId);
            AssistantWeb.chatDeleted(chatId);
        });
    }

    /** This process is the home screen's: a phone with no room left keeps what it had, and the list still shows it. */
    private static void onDisk(Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            Log.w(LOG_TAG, "Could not be stored: " + e.getMessage());
        }
    }

    /**
     * Until no stopped answer's thread is left, 5 s at most: it goes on until its command is dead. What a command left
     * in the background still writes stays, and can be deleted.
     */
    private void awaitStopped() {
        long until = android.os.SystemClock.uptimeMillis() + 5_000L;
        synchronized (lock) {
            while (!running.keySet().containsAll(lines.keySet())) {
                long left = until - android.os.SystemClock.uptimeMillis();
                if (left <= 0L) return;
                try {
                    lock.wait(left);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    /** On a thread of its own: a project can be a hundred thousand files, and Stop waits for nobody. */
    private void removeFiles(Runnable work) {
        Thread thread = daemon(() -> {
            awaitStopped();
            work.run();
            notifyChats();
        }, "assistant-files");
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    /**
     * Deletes every chat, with the answer being written, what it runs and what was allowed; {@code files}: and what was
     * made in the chats, those deleted before too. Main thread; the disk is worked on later.
     */
    public void deleteAllChats(boolean files) {
        // The chats first in line: a question that waits behind an answer stopped below finds none to be asked in.
        controlExecutor.execute(() -> {
            List<AssistantChat> gone = store.allChats();
            onDisk(store::deleteAllChats);
            // One that was begun meanwhile has no chat any more.
            for (long chat : generatingChats()) stop(chat);
            AttachedCopies attached = this.attached;
            if (attached != null) for (AssistantChat chat : gone) attached.chatDeleted(chat.id);
            AssistantAgent agent = this.agent;
            if (agent != null) for (AssistantChat chat : gone) agent.chatDeleted(chat.id);
            for (AssistantChat chat : gone) closeAgent(chat.id);
            for (AssistantChat chat : gone) deleteImages(chat.id);
            store.compact();
            AssistantStorage storage = this.storage;
            if (storage != null) {
                clearGone(storage);
                // Behind the stops above, as in chatDeleted.
                if (files) controlExecutor.execute(() -> removeFiles(() -> storage.clearGone(AssistantStorage.Kind.FILES)));
            }
            notifyChats();
        });
        for (long chat : generatingChats()) stop(chat);
        approvals.forgetAllChats();
        AssistantTerminal shell = terminal;
        if (shell != null) shell.endAllChats();
        AssistantExtensions extensions = this.extensions;
        if (extensions != null) extensions.allChatsDeleted();
    }

    /** Removes the sandbox with all that was installed and saved in it, unless a chat works in it. In line behind a deletion of chats. */
    public void deleteSandbox() {
        AssistantStorage storage = this.storage;
        if (storage != null) controlExecutor.execute(() -> removeFiles(storage::deleteSandbox));
    }

    /** Deletes the Assistant's own browser profile, and closes its pages. */
    public void deleteWeb() {
        AssistantStorage storage = this.storage;
        if (storage != null) controlExecutor.execute(() -> removeFiles(storage::deleteWeb));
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

    @Override
    public long startedMs(long chatId) {
        synchronized (lock) {
            Generation g = runningIn(chatId);
            // Load and wait time are not the answer's.
            return g == null || g.loading || g.phase == AnswerPhase.WAITING || g.phase == AnswerPhase.LOADING ? 0L : Math.max(0L, g.startMs);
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

    @NonNull
    @Override
    public String liveThinking(long messageId) {
        synchronized (lock) {
            Generation g = writing(messageId);
            if (g == null) return "";
            synchronized (g) {
                return g.done ? "" : g.thinking.toString();
            }
        }
    }

    /**
     * Stores the user's message and starts the answer. Returns false, and does nothing, when an
     * answer is already running in the chat or the text is empty. Where no place is free the answer waits.
     */
    @Override
    public boolean send(long chatId, @NonNull String text) {
        return send(chatId, text, java.util.Collections.emptyList());
    }

    /**
     * {@link #send(long, String)} with files: the chat keeps copies of its own. A model that takes images sees the
     * pictures among them; the rest lie in the chat's folder, and it is told where. A file that cannot be read hands the
     * question back ({@link Listener#onSendRejected}).
     */
    @Override
    public boolean send(long chatId, @NonNull String text, @NonNull List<File> images) {
        if (text.trim().isEmpty() || !images.isEmpty() && this.images == null) return false;
        Generation g = new Generation(chatId, text, 0L);
        g.files = new java.util.ArrayList<>(images);
        if (!begin(g)) return false;
        start(g);
        return true;
    }

    /** A question sent into an answer, until its model has it. */
    private static final class Waiting {
        /** What the input hook made of it once {@link #passed}; written under the answer's disk lock. */
        @NonNull volatile String text;
        /** The input hook has seen it. */
        volatile boolean passed;
        @NonNull final java.util.List<File> files;
        /** The chat's copies of {@link #files}; null until made. Guarded by the answer's disk lock, as {@link #row}. */
        @Nullable java.util.List<AgentImage> images;
        /** Its row in the store; 0 while it has none. */
        long row;

        Waiting(@NonNull String text, @NonNull java.util.List<File> files) {
            this.text = text;
            this.files = files;
        }

        @Nullable String imagesJson() {
            return images == null || images.isEmpty() ? null : AgentImage.toJson(images).toString();
        }
    }

    /**
     * Sends a question into the answer the chat is writing: the model gets it after the step it is at
     * and before its next request, and goes on with it if it has just answered in words. False when
     * there is no agent's answer to take it: {@link #send} or {@link #hold} it then. A taken one is never
     * lost: an answer that ends first leaves it as a held question. One whose picture cannot be read is
     * handed back ({@link Listener#onSendRejected}).
     */
    public boolean steer(long chatId, @NonNull String text) {
        return steer(chatId, text, java.util.Collections.emptyList());
    }

    /** {@link #steer(long, String)} with picture files. */
    @Override
    public boolean steer(long chatId, @NonNull String text, @NonNull List<File> images) {
        if (text.trim().isEmpty() || !images.isEmpty() && this.images == null) return false;
        Waiting waiting = new Waiting(text, new java.util.ArrayList<>(images));
        Generation g;
        synchronized (lock) {
            g = runningIn(chatId);
            if (g == null || !g.takesSteer) return false;
            synchronized (g.queued) {
                g.queued.add(waiting);
            }
        }
        controlExecutor.execute(() -> {
            synchronized (g.disk) {
                synchronized (g.queued) {
                    if (!g.queued.contains(waiting)) return;
                }
                if (!pictured(g, waiting)) return;
                waiting.row = store.addSteer(chatId, waiting.text, waiting.imagesJson(), clock.getAsLong());
                if (waiting.passed) store.passedSteer(waiting.row, waiting.text);
            }
        });
        notifyQueue(chatId);
        return true;
    }

    /**
     * Makes the chat's copies of its pictures. False, and it is handed back, when one cannot be read. Called
     * with the disk lock held.
     */
    private boolean pictured(Generation g, Waiting waiting) {
        if (waiting.images != null) return true;
        waiting.images = copies(g.chatId, waiting.files);
        if (waiting.images != null) return true;
        synchronized (g.queued) {
            g.queued.remove(waiting);
        }
        notifyRejected(g.chatId, waiting.text, waiting.files);
        notifyQueue(g.chatId);
        return false;
    }

    /** The chat's own copies of {@code files}; null when one cannot be read. */
    @Nullable
    private List<AgentImage> copies(long chatId, @NonNull List<File> files) {
        List<AgentImage> out = new java.util.ArrayList<>();
        if (files.isEmpty()) return out;
        AssistantAgent agent = this.agent;
        // A coding agent opens a picture's file with its own model.
        boolean sees = agent == null || agent.takesImages() || store.agentOf(chatId) != null;
        for (File file : files) {
            try {
                out.add(copy(chatId, file, sees));
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                Log.w(LOG_TAG, "File not attached: " + e);
                return null;
            }
        }
        return out;
    }

    /** A picture for a model that {@code sees}; any other file, and one that cannot be made into a picture, as it is in the chat's folder. */
    @NonNull
    private AgentImage copy(long chatId, @NonNull File file, boolean sees) throws IOException {
        File root = images;
        if (sees && root != null && AgentImage.isPicture(file)) {
            try {
                return AgentImage.copy(file, new File(root, String.valueOf(chatId)));
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                Log.w(LOG_TAG, "Attached as a file: " + e);
            }
        }
        AttachedCopies attached = this.attached;
        if (attached == null) throw new IOException("Nowhere to keep " + file);
        return AgentImage.file(attached.copy(chatId, file));
    }

    /** What keeps the files that are not sent as pictures; null for no such files. */
    void setAttached(@Nullable AttachedCopies copies) {
        attached = copies;
    }

    /** Where chats keep their pictures, one folder each; null for no pictures. */
    void setImages(@Nullable File folder) {
        images = folder;
    }

    void setEarlier(@Nullable EarlierFiles files) {
        earlier = files;
    }

    /**
     * What step {@code step} of the ended answer {@code messageId} changed is as it was before, or as the step had left it
     * when that is already so. {@code done} is told on the main thread how it went, with the file.
     */
    void swapEarlier(long chatId, long messageId, int step, @NonNull java.util.function.BiConsumer<EarlierFiles.Outcome, File> done) {
        EarlierFiles files = earlier;
        if (files == null) return;
        controlExecutor.execute(() -> {
            AssistantMessage message = store.message(messageId);
            AssistantJob job = message == null ? AssistantJob.NONE : message.job();
            AssistantJob.Earlier kept = step < job.steps.size() ? job.steps.get(step).earlier : null;
            if (kept == null) return;
            File file = new File(kept.path);
            EarlierFiles.Outcome outcome = files.swap(chatId, kept.name, file, kept.left);
            if (outcome != EarlierFiles.Outcome.FAILED) {
                String left = EarlierFiles.mark(file);
                onDisk(() -> store.setJob(messageId, job.earlier(step, new AssistantJob.Earlier(kept.path, kept.name, left, !kept.isBack)).toJson()));
                notifyMessage(chatId, messageId);
            }
            notifier.execute(() -> done.accept(outcome, file));
        });
    }

    /** A chat's pictures go with it. */
    private void deleteImages(long chatId) {
        File root = images;
        if (root == null) return;
        controlExecutor.execute(() -> {
            File folder = new File(root, String.valueOf(chatId));
            File[] files = folder.listFiles();
            //noinspection ResultOfMethodCallIgnored
            if (files != null) for (File each : files) each.delete();
            //noinspection ResultOfMethodCallIgnored
            folder.delete();
        });
    }

    /** What was steered into the chat's answer and has not reached the model, oldest first. */
    @NonNull
    public List<String> queuedSteers(long chatId) {
        List<String> out = new java.util.ArrayList<>();
        synchronized (lock) {
            Generation g = runningIn(chatId);
            if (g == null) return out;
            synchronized (g.queued) {
                for (Waiting each : g.queued) out.add(each.text);
            }
        }
        return out;
    }

    /** Takes back what has not reached the model, and returns it. */
    @NonNull
    public List<String> clearSteers(long chatId) {
        List<String> texts = new java.util.ArrayList<>();
        Generation g;
        List<Waiting> gone;
        synchronized (lock) {
            g = runningIn(chatId);
            if (g == null) return texts;
            gone = takeQueued(g);
        }
        if (gone.isEmpty()) return texts;
        for (Waiting each : gone) texts.add(each.text);
        controlExecutor.execute(() -> {
            synchronized (g.disk) {
                for (Waiting each : gone) store.removeSteer(each.row);
            }
        });
        notifyQueue(chatId);
        return texts;
    }

    /** What the user sent into an answer, with its picture files. */
    public static final class Sent {
        @NonNull public final String text;
        /** Of any kind, not only pictures. */
        @NonNull public final List<File> images;

        Sent(@NonNull String text, @NonNull List<File> images) {
            this.text = text;
            this.images = images;
        }

        private static Sent of(@NonNull Waiting waiting) {
            List<AgentImage> copied = waiting.images;
            if (copied == null) return new Sent(waiting.text, waiting.files);
            List<File> files = new java.util.ArrayList<>();
            for (AgentImage image : copied) files.add(new File(image.path));
            return new Sent(waiting.text, files);
        }
    }

    /** {@link #queuedSteers} with their pictures. */
    @NonNull
    @Override
    public List<Sent> queued(long chatId) {
        List<Sent> out = new java.util.ArrayList<>();
        synchronized (lock) {
            Generation g = runningIn(chatId);
            if (g == null) return out;
            synchronized (g.queued) {
                for (Waiting each : g.queued) out.add(Sent.of(each));
            }
        }
        return out;
    }

    /** Takes back the newest that says {@code text} and has not reached the model; null when there is none. */
    @Nullable
    @Override
    public Sent takeBack(long chatId, @NonNull String text) {
        List<Sent> taken = takeBack(chatId, each -> each.text.equals(text), true);
        return taken.isEmpty() ? null : taken.get(0);
    }

    /** Takes back all that has not reached the model, oldest first. */
    @NonNull
    @Override
    public List<Sent> takeAllBack(long chatId) {
        return takeBack(chatId, each -> true, false);
    }

    /** {@code newest}: only the newest of those it finds. */
    @NonNull
    private List<Sent> takeBack(long chatId, @NonNull java.util.function.Predicate<Waiting> which, boolean newest) {
        List<Waiting> gone = new java.util.ArrayList<>();
        Generation g;
        synchronized (lock) {
            g = runningIn(chatId);
            if (g == null) return java.util.Collections.emptyList();
            synchronized (g.queued) {
                for (Waiting each : g.queued) if (which.test(each)) gone.add(each);
                if (newest && gone.size() > 1) gone.subList(0, gone.size() - 1).clear();
                g.queued.removeAll(gone);
            }
        }
        if (gone.isEmpty()) return java.util.Collections.emptyList();
        List<Sent> out = new java.util.ArrayList<>();
        for (Waiting each : gone) out.add(Sent.of(each));
        controlExecutor.execute(() -> {
            synchronized (g.disk) {
                for (Waiting each : gone) store.removeSteer(each.row);
            }
        });
        notifyQueue(chatId);
        return out;
    }

    /** A question a model got in the middle of an answer. */
    public static final class Steered {
        @NonNull public final String text;
        /** How long the answer's words were then: it stands after those. */
        public final int at;
        /** How many steps the answer had taken then: it stands after those too. -1 where nobody said. */
        public final int steps;

        /** Its pictures, by the paths of the chat's own copies. */
        @NonNull public final List<String> pictures;

        Steered(@NonNull String text, int at, int steps, @NonNull List<String> pictures) {
            this.pictures = pictures;
            this.text = text;
            this.at = at;
            this.steps = steps;
        }
    }

    /** The questions steered into an answer that reached its model, in order. Off the main thread. */
    @NonNull
    public List<Steered> steered(long messageId) {
        List<Steered> out = new java.util.ArrayList<>();
        AssistantMessage message = store.message(messageId);
        if (message == null) return out;
        for (JSONObject step : userSteps(message.chatId, messageId)) out.add(steered(step));
        return out;
    }

    /** {@link #steered(long)} of every answer of the chat that has any, by its message. Off the main thread. */
    @NonNull
    @Override
    public java.util.Map<Long, List<Steered>> steeredIn(long chatId) {
        java.util.Map<Long, List<Steered>> out = new java.util.HashMap<>();
        for (java.util.Map.Entry<Long, List<String>> answer : store.agentSteps(chatId).entrySet()) {
            List<Steered> asked = new java.util.ArrayList<>();
            for (JSONObject step : userSteps(answer.getValue())) asked.add(steered(step));
            if (!asked.isEmpty()) out.put(answer.getKey(), asked);
        }
        return out;
    }

    @NonNull
    static List<String> paths(@NonNull List<AgentImage> images) {
        List<String> out = new java.util.ArrayList<>();
        for (AgentImage image : images) out.add(image.path);
        return out;
    }

    @NonNull
    private static Steered steered(@NonNull JSONObject step) {
        return new Steered(step.optString("content"), step.optInt("_tai_at"), step.optInt("_tai_step", -1),
            paths(AgentImage.read(step.optJSONArray("_tai_images"))));
    }

    /** The steered questions among an answer's steps. */
    @NonNull
    private List<JSONObject> userSteps(long chatId, long messageId) {
        return userSteps(store.agentSteps(chatId).get(messageId));
    }

    @NonNull
    private static List<JSONObject> userSteps(@Nullable List<String> steps) {
        List<JSONObject> out = new java.util.ArrayList<>();
        if (steps == null) return out;
        for (String json : steps) {
            try {
                JSONObject step = new JSONObject(json);
                if (AssistantMessage.ROLE_USER.equals(step.optString("role")) && !step.has("_tai_custom")) out.add(step);
            } catch (JSONException ignored) {
                // A step that cannot be read is none.
            }
        }
        return out;
    }

    /** What the answer's steps are about to forget was asked: it is asked again of the one made now. */
    private void queueAgain(Generation g, long messageId) {
        for (JSONObject step : userSteps(g.chatId, messageId)) {
            Waiting waiting = new Waiting(step.optString("content"), java.util.Collections.emptyList());
            synchronized (g.disk) {
                waiting.images = AgentImage.read(step.optJSONArray("_tai_images"));
                waiting.row = store.addSteer(g.chatId, waiting.text, waiting.imagesJson(), clock.getAsLong());
                // The hook saw it when it was steered in.
                waiting.passed = true;
                store.passedSteer(waiting.row, waiting.text);
                synchronized (g.queued) {
                    g.queued.add(waiting);
                }
            }
        }
    }

    @NonNull
    private static List<Waiting> takeQueued(Generation g) {
        synchronized (g.queued) {
            List<Waiting> taken = new java.util.ArrayList<>(g.queued);
            g.queued.clear();
            return taken;
        }
    }

    /** What the loop takes in before its next request. */
    @NonNull
    private List<AgentSteer> steered(Generation g) {
        List<AgentSteer> out = new java.util.ArrayList<>();
        List<Waiting> taken = passed(g);
        if (taken.isEmpty()) return out;
        synchronized (g.disk) {
            for (Waiting each : taken) {
                if (!pictured(g, each)) continue;
                g.delivering.add(each);
                AssistantAgent expander = g.other == null ? agent : null;
                String expanded = expander == null ? null : expander.expand(g.chatId, each.text);
                out.add(new AgentSteer(expanded == null ? each.text : expanded, each.text, each.images));
            }
        }
        return out;
    }

    /**
     * Takes what waits, each shown to the input hook first. They stay in the queue while the hook looks, so
     * that an answer that ends meanwhile holds them for later; the disk lock is not held for it.
     */
    @NonNull
    private List<Waiting> passed(Generation g) {
        List<Waiting> waiting;
        synchronized (g.queued) {
            waiting = new java.util.ArrayList<>(g.queued);
        }
        List<Waiting> taken = new java.util.ArrayList<>();
        AssistantExtensions extensions = this.extensions;
        AssistantAgent agent = this.agent;
        for (Waiting each : waiting) {
            if (!each.passed && g.other == null && extensions != null && agent != null && extensions.active()) {
                String typed = each.text;
                AssistantExtensions.Input heard = extensions.input(g.chatId, typed, agent.knowledge(),
                    agent.workingFolder(g.chatId), 0L, true, () -> g.stopped);
                if (heard.handled) {
                    synchronized (g.queued) {
                        if (!g.queued.remove(each)) continue;
                    }
                    synchronized (g.disk) {
                        store.removeSteer(each.row);
                    }
                    notifyHandled(g.chatId, typed);
                    notifyQueue(g.chatId);
                    continue;
                }
                // A Stop may have cut the hook short: it has not seen this one.
                if (g.stopped) break;
                synchronized (g.disk) {
                    each.text = heard.text;
                    each.passed = true;
                    if (each.row > 0) store.passedSteer(each.row, each.text);
                }
            }
            synchronized (g.queued) {
                if (g.queued.remove(each)) taken.add(each);
            }
        }
        return taken;
    }

    /** The answer will take nothing more: what its model did not get becomes held questions, in order. */
    private void holdUndelivered(Generation g) {
        List<Waiting> left;
        synchronized (lock) {
            g.takesSteer = false;
            left = takeQueued(g);
        }
        if (left.isEmpty()) return;
        synchronized (g.disk) {
            for (Waiting each : left) {
                if (!pictured(g, each)) continue;
                long waiting = store.holdSteer(each.row, g.chatId, each.text, each.imagesJson(), each.passed, clock.getAsLong());
                if (waiting >= 0) notifyMessage(g.chatId, waiting);
            }
        }
        notifyQueue(g.chatId);
    }

    /** Keeps one message of an agent's answer; a steered question leaves the queue with it. */
    private void keepStep(Generation g, @NonNull JSONObject message) {
        // What an extension added is kept with the answer too, and is no question of the user's.
        if (!AssistantMessage.ROLE_USER.equals(message.optString("role")) || message.has("_tai_custom")) {
            if (g.untold && AgentTranscript.isSummaryMark(message)) markUntold(message);
            store.appendAgentStep(g.chatId, g.messageId, message.toString());
            return;
        }
        String text = message.optString("content");
        try {
            synchronized (g) {
                message.put("_tai_at", g.said.length());
            }
            AssistantJob job = jobOf(g);
            message.put("_tai_step", job == null ? 0 : job.steps.size());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        synchronized (g.disk) {
            Waiting waiting = g.delivering.poll();
            store.deliverSteer(waiting == null ? 0L : waiting.row, g.chatId, g.messageId, message.toString());
        }
        notifier.execute(() -> {
            for (Listener l : listeners) l.onSteered(g.chatId, g.messageId, text);
        });
        notifyQueue(g.chatId);
    }

    /**
     * Keeps a question the model cannot answer yet: stores it and a "waiting" answer under it, so
     * it is titled, searchable and survives a restart. It is answered, oldest first, once
     * {@link #setModelReady} says the model can. Returns false when the text is empty or the chat
     * is gone.
     */
    @Override
    public boolean hold(long chatId, @NonNull String text) {
        return hold(chatId, text, java.util.Collections.emptyList());
    }

    /** {@link #hold(long, String)} with picture files, as {@link #send(long, String, List)} takes them. */
    @Override
    public boolean hold(long chatId, @NonNull String text, @NonNull List<File> images) {
        if (text.trim().isEmpty() || !images.isEmpty() && this.images == null) return false;
        List<File> files = new java.util.ArrayList<>(images);
        controlExecutor.execute(() -> {
            List<AgentImage> pictures = copies(chatId, files);
            if (pictures == null) {
                notifyRejected(chatId, text, files);
                return;
            }
            long now = clock.getAsLong();
            long userId = store.appendMessage(chatId, AssistantMessage.ROLE_USER, text,
                AssistantMessage.STATE_COMPLETE, now);
            if (userId >= 0) {
                if (!pictures.isEmpty()) store.setImages(userId, AgentImage.toJson(pictures).toString());
                store.setInputDue(userId);
            }
            long waitId = userId < 0 ? -1L : store.appendMessage(chatId, AssistantMessage.ROLE_ASSISTANT, "",
                AssistantMessage.STATE_WAITING, now);
            if (waitId >= 0) notifyMessage(chatId, waitId);
            else if (userId < 0) notifyRejected(chatId, text, files);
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

    @Override
    public void setAside(@NonNull java.util.Collection<Long> chats, boolean aside) {
        synchronized (lock) {
            if (aside) this.aside.addAll(chats);
            else this.aside.removeAll(chats);
        }
        if (!aside) drainWaiting();
    }

    /** Starts what waits and finds a place, oldest first, one of each chat; and notes what is left waiting for one. */
    private void drainWaiting() {
        if (!modelReady && links == null) return;
        controlExecutor.execute(() -> {
            boolean ready = modelReady;
            List<AssistantMessage> waiting = store.waiting();
            java.util.Map<Long, StartedAgent> others = new java.util.HashMap<>();
            if (links != null) for (AssistantMessage w : waiting) others.computeIfAbsent(w.chatId, store::agentOf);
            // An agent brings its own model.
            if (!ready) waiting.removeIf(w -> others.get(w.chatId) == null);
            String modelId = waiting.isEmpty() ? null : modelId();
            java.util.Set<Long> chats = new java.util.HashSet<>();
            java.util.Map<Long, Room> left = new java.util.HashMap<>();
            List<Generation> begun = new java.util.ArrayList<>();
            List<AssistantMessage> told = new java.util.ArrayList<>();
            synchronized (lock) {
                for (AssistantMessage w : waiting) {
                    if (aside.contains(w.chatId) || halted.contains(w.chatId)) continue;
                    // One that was stopped before it ran still ends this very question.
                    if (!chats.add(w.chatId) || running.containsKey(w.chatId)) continue;
                    Generation g = new Generation(w.chatId, null, w.id);
                    g.other = others.get(w.chatId);
                    if (place(g, modelId)) {
                        put(g);
                        begun.add(g);
                    } else {
                        left.put(w.id, g.room());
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
            Room room = placeless.get(messageId);
            if (room == null || !modelReady && room != Room.AGENT) return Conversation.Waits.FOR_MODEL;
            boolean onPhone = room == Room.PHONE;
            long asking = -1L;
            for (Generation g : running.values()) {
                if (g.stopped || !g.placed || g.room() != room) continue;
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
     * be retried, and only an answer. The chat is read on the engine's thread: false only where that thread
     * has already said, before this returns, that it does not hold or the chat has one running.
     */
    @Override
    public boolean retry(long messageId) {
        AtomicBoolean said = new AtomicBoolean(true);
        controlExecutor.execute(() -> said.set(retryNow(messageId)));
        return said.get();
    }

    private boolean retryNow(long messageId) {
        AssistantMessage message = store.message(messageId);
        if (message == null || message.isUser()) return false;
        List<AssistantMessage> all = store.messages(message.chatId);
        if (all.isEmpty() || all.get(all.size() - 1).id != messageId || all.size() < 2
            || !all.get(all.size() - 2).isUser()) return false;
        // One being written is refused here: its chat has an answer running. One the store still calls
        // streaming with nobody writing it (its end could not be stored) runs again like a stopped one.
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
        g.takesSteer = agent != null;
    }

    /** Gives it one of the places there are for its model; false when all are taken. Called with the lock held. */
    private boolean place(Generation g, @Nullable String modelId) {
        boolean other = g.other != null;
        g.modelId = other ? null : modelId;
        g.onPhone = !other && !TaiCallerRequests.isRemoteModel(modelId);
        int taken = 0;
        for (Generation each : running.values()) if (each != g && each.placed && !each.stopped && each.room() == g.room()) taken++;
        g.placed = taken < (other ? mostAgents : g.onPhone ? 1 : MOST_ONLINE);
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
                try {
                    run(next);
                } catch (RuntimeException | OutOfMemoryError | StackOverflowError e) {
                    abandon(next, e);
                }
                synchronized (lock) {
                    next = lines.get(g.chatId).poll();
                    if (next == null) {
                        lines.remove(g.chatId);
                        lock.notifyAll();
                    }
                }
            }
        });
    }

    /** A fault nothing below saw to: it fails the answer. This process is the home screen's, which goes on. */
    private void abandon(Generation g, Throwable fault) {
        Log.e(LOG_TAG, "The answer failed: " + fault);
        AssistantAgentTurn agent = g.agent;
        if (agent != null) agent.end();
        try {
            finish(g, AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_OTHER);
        } catch (RuntimeException | OutOfMemoryError e) {
            Log.e(LOG_TAG, "Nor could it be stored: " + e);
        } finally {
            clear(g);
            notifyChats();
            if (!waitsStill(g)) drainWaiting();
        }
    }

    /**
     * Whether the store still has the failed answer waiting: neither its start nor its end was taken there (a
     * full disk, say). Starting what waits would begin it again, and so without end; it starts with the next
     * answer that ends, or when the model is ready again.
     */
    private boolean waitsStill(Generation g) {
        long id = g.messageId > 0L ? g.messageId : g.retryMessageId;
        if (id <= 0L) return false;
        try {
            AssistantMessage kept = store.message(id);
            return kept != null && AssistantMessage.STATE_WAITING.equals(kept.state);
        } catch (RuntimeException | OutOfMemoryError e) {
            return true;
        }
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
            if (g != null) g.stopped = true;
            else if (links != null) halted.add(chatId);
        }
        if (g == null) {
            // An agent that waits for a place is stopped as one at work is, and who started it hears of it.
            if (links != null) controlExecutor.execute(() -> stopWaiting(chatId, true));
            return;
        }
        AssistantExtensions extensions = this.extensions;
        if (extensions != null) extensions.stopped(chatId);
        List<Long> started;
        synchronized (g.started) {
            started = new java.util.ArrayList<>(g.started);
        }
        // First those that wait: one that ends would leave them its place.
        List<Long> waiting = new java.util.ArrayList<>();
        for (long agent : started) if (haltIfWaiting(agent)) waiting.add(agent);
        started.removeAll(waiting);
        for (long agent : started) stop(agent);
        controlExecutor.execute(() -> {
            for (long agent : waiting) stopWaiting(agent, false);
            cancelCall(g);
            try {
                finish(g, AssistantMessage.STATE_STOPPED, null);
            } catch (RuntimeException | OutOfMemoryError e) {
                // As on an answer's own thread (abandon): this process is the home screen's, which goes on. The
                // chat is free again; the answer shows stopped and can be tried again. What waits starts, unless
                // the stopped one still waits in the store and would be begun again.
                Log.e(LOG_TAG, "The stopped answer could not be stored: " + e);
                clear(g);
                notifyMessage(g.chatId, g.messageId);
                notifyChats();
                if (!waitsStill(g)) drainWaiting();
            }
            AssistantAgentTurn agent = g.agent;
            if (agent == null) return;
            agent.end();
            // What it left running stops too. A program an earlier answer started runs on.
            AssistantTerminal shell = terminal;
            if (shell != null && agent.leftRunning()) shell.interrupt(g.chatId);
        });
    }

    /** Stops the agent of chat {@code chatId} for who started it, who need not be told then. */
    @androidx.annotation.WorkerThread
    void stopAgent(long chatId) {
        if (haltIfWaiting(chatId)) stopWaiting(chatId, false);
        else stop(chatId);
    }

    /** Whether the agent of chat {@code chatId} is at no work, and then begins none until {@link #stopWaiting}. */
    private boolean haltIfWaiting(long chatId) {
        synchronized (lock) {
            Generation g = runningIn(chatId);
            if (g != null) g.quiet = true;
            else halted.add(chatId);
            return g == null;
        }
    }

    /** What waits for a place in the halted chat {@code chatId}, if that is an agent's, is stopped as it stands. */
    private void stopWaiting(long chatId, boolean news) {
        try {
            StartedAgent its = store.agentOf(chatId);
            if (its == null) return;
            for (AssistantMessage each : store.waiting()) {
                if (each.chatId != chatId) continue;
                if (news && its.parent > 0L) store.setAgentNews(chatId, true);
                store.updateMessage(each.id, each.text, AssistantMessage.STATE_STOPPED, null, clock.getAsLong());
                notifyMessage(chatId, each.id);
            }
        } catch (RuntimeException | OutOfMemoryError e) {
            Log.e(LOG_TAG, "The waiting answer could not be stopped: " + e);
        } finally {
            // After whatever is at it there: that may have read the answer while it still waited.
            controlExecutor.execute(() -> {
                synchronized (lock) {
                    halted.remove(chatId);
                }
                // A chat that is no agent's may have a question waiting, passed over meanwhile.
                drainWaiting();
            });
        }
        notifyChats();
    }

    /** The answer chat {@code parent} is writing gave work to the agent of {@code chatId}, which stops with it. */
    void startedBy(long parent, long chatId) {
        Generation g;
        synchronized (lock) {
            g = runningIn(parent);
        }
        if (g != null) synchronized (g.started) {
            g.started.add(chatId);
        }
    }

    /** The coding agents that work in chats of their own; {@code most} of them at once. */
    void setLinks(@Nullable AgentLinks links, int most) {
        this.links = links;
        mostAgents = most;
    }

    /**
     * The model has nothing more to do: while agents this answer started are at work, waits until it can be told how
     * one of them ended, which may have been while it wrote, or for the user to say something. An answer is done when
     * the work it gave away is.
     */
    private void awaitAgents(@NonNull Generation g) {
        while (!g.stopped && working(g) > 0 && store.agentsWithNews(g.chatId).stream().allMatch(each -> atWork(each.chatId))) {
            synchronized (g.queued) {
                if (!g.queued.isEmpty()) return;
            }
            try {
                Thread.sleep(AGENTS_LOOK_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static final long AGENTS_LOOK_MS = 300L;

    /** How many of the agents this answer started are at work, or wait to be. */
    private int working(@NonNull Generation g) {
        List<Long> started;
        synchronized (g.started) {
            started = new java.util.ArrayList<>(g.started);
        }
        int out = 0;
        for (long chat : started) if (atWork(chat)) out++;
        return out;
    }

    /** Whether the agent of {@code chat} works or waits to; its news is there a moment before it does not. */
    private boolean atWork(long chat) {
        if (works(chat)) return true;
        AssistantMessage last = OtherAgents.last(store, chat);
        return last != null && AssistantMessage.STATE_WAITING.equals(last.state);
    }

    /** How the agents that chat {@code chatId} started ended since it was told last, for its model; each told once. */
    @NonNull
    private List<JSONObject> agentNews(long chatId) {
        List<JSONObject> out = new java.util.ArrayList<>();
        if (links == null) return out;
        for (StartedAgent each : store.agentsWithNews(chatId)) {
            if (atWork(each.chatId)) continue;
            store.setAgentNews(each.chatId, false);
            try {
                out.add(new JSONObject().put("role", AssistantMessage.ROLE_USER).put("content", OtherAgents.news(each, OtherAgents.last(store, each.chatId)))
                    .put("_tai_custom", new JSONObject().put("type", "agent").put("display", false)));
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
        }
        return out;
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
        if (g.other == null && links != null) g.other = store.agentOf(g.chatId);
        String modelId = g.placed ? null : modelId();
        boolean placed;
        synchronized (lock) {
            placed = g.placed || g.stopped || place(g, modelId);
        }
        String state = placed ? AssistantMessage.STATE_STREAMING : AssistantMessage.STATE_WAITING;
        String serving = g.placed || g.other != null ? g.modelId : modelId;
        List<AgentImage> pictures = copies(g.chatId, g.files);
        if (pictures == null) {
            holdUndelivered(g);
            clear(g);
            notifyRejected(g.chatId, g.userText, g.files);
            notifyChats();
            drainWaiting();
            return;
        }
        if (g.userText != null) {
            // Stored at once: nothing is lost should the process end while an extension looks at it.
            long userId = store.appendMessage(g.chatId, AssistantMessage.ROLE_USER, g.userText,
                AssistantMessage.STATE_COMPLETE, now);
            if (userId >= 0 && !pictures.isEmpty()) store.setImages(userId, AgentImage.toJson(pictures).toString());
            AssistantExtensions extensions = this.extensions;
            if (userId >= 0 && extensions != null && extensions.active()) store.setInputDue(userId);
            long answerId = userId < 0 ? -1L : store.appendMessage(g.chatId, AssistantMessage.ROLE_ASSISTANT, "", state, now);
            if (answerId < 0) {
                clear(g);
                // First: the chats' reload would otherwise drop the gone chat's page before the text came back.
                notifyRejected(g.chatId, g.userText, g.files);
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
            store.setJob(id, null);
            queueAgain(g, id);
            store.deleteAgentSteps(id);
            // What an agent has changed stays changed, and its Undo with it.
            SettingsCard card = cards.get(id);
            if (g.onPhone || card == null || !card.isApplied()) cards.remove(id);
            // Last: from here on a Stop ends it as it stands, and nothing is written over that.
            g.messageId = id;
        }
        // A question is shown to the extensions when it is sent; a held one that still waits is not yet.
        if (!g.stopped && (placed || g.userText != null) && !heard(g, serving)) return;
        if (!placed) {
            synchronized (lock) {
                placeless = new java.util.HashMap<>(placeless);
                placeless.put(g.messageId, g.room());
                // A Stop that came while the question was stored found nothing to end yet; until it is, no other
                // answer begins it again.
                placed = g.stopped;
                if (!placed) running.remove(g.chatId, g);
            }
        }
        notifyChats();
        notifyMessage(g.chatId, g.messageId);
        if (!placed) {
            holdUndelivered(g);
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

    /**
     * Shows the question of {@code g}'s answer to the extensions, if they have yet to see it: what they made of
     * it takes its place. False when they dealt with it themselves: it is gone, and so is the answer.
     */
    private boolean heard(Generation g, @Nullable String serving) {
        List<AssistantMessage> stored = before(g);
        if (stored.isEmpty()) return true;
        AssistantMessage question = stored.get(stored.size() - 1);
        if (!question.isUser() || !store.inputDue(question.id)) return true;
        AssistantExtensions extensions = this.extensions;
        AssistantAgent agent = this.agent;
        // Only an agent's answer has extensions.
        if (extensions != null && agent != null && TaiCallerRequests.isRemoteModel(serving) && !toolless(serving)) {
            AssistantExtensions.Input input = extensions.input(g.chatId, question.text, agent.knowledge(),
                agent.workingFolder(g.chatId), question.id, false, () -> g.stopped);
            g.extensionsLoaded = input.loaded;
            if (input.handled) {
                synchronized (g) {
                    g.done = true;
                }
                store.removeQuestion(question.id, g.messageId);
                for (AgentImage image : AgentImage.read(question.images)) {
                    //noinspection ResultOfMethodCallIgnored
                    new File(image.path).delete();
                }
                holdUndelivered(g);
                clear(g);
                notifyHandled(g.chatId, question.text);
                notifyChats();
                extensions.handled(g.chatId, g.stopped);
                drainWaiting();
                return false;
            }
            // A Stop may have cut the hook short: it is shown again when it is sent again.
            if (g.stopped) return true;
            if (!input.text.equals(question.text)) {
                store.rewriteQuestion(question.id, input.text);
                notifyMessage(g.chatId, question.id);
                notifyChats();
            }
        }
        store.clearInputDue(question.id);
        return true;
    }

    /** The transport of a summary: its words are none of an answer's, and only Stop reaches the request. */
    @NonNull
    private ChatTransport aside(Generation g) {
        return (body, sink) -> {
            g.call = null;
            g.cancelSent.set(false);
            stopIfUnfit(g);
            ChatTransport.Call call = start(g, body, sink, UsageLedger.Purpose.SUMMARY);
            g.call = call;
            if (g.stopped) cancelCall(g);
            return call;
        };
    }

    /**
     * Gives an idle chat a folder of the user's to work in, from its next question on: commands and relative
     * paths start there, and what is in it stays the user's ({@code ToolContext#startingIn}). Null or blank
     * gives it its own again. False when it is no folder, or the chat has an answer. Off the main thread.
     */
    @Override
    public boolean setFolder(long chatId, @Nullable String path) {
        // An agent's conversation belongs to the folder it began in.
        if (isGenerating(chatId) || store.agentOf(chatId) != null) return false;
        if (path == null || path.trim().isEmpty()) return store.setFolder(chatId, null);
        String folder = folderAt(path);
        return folder != null && store.setFolder(chatId, folder);
    }

    /** The folder {@code path} names; null when there is none. */
    @Nullable
    private String folderAt(@NonNull String path) {
        AssistantAgent agent = this.agent;
        String said = path.trim();
        if (agent != null && (said.equals("~") || said.startsWith("~/"))) said = agent.home.getPath() + said.substring(1);
        File folder = new File(said);
        if (!folder.isAbsolute() || !folder.isDirectory()) return null;
        try {
            return folder.getCanonicalPath();
        } catch (IOException e) {
            return null;
        }
    }

    /** The user signed in with {@code agent}: from the next message on it answers with that account. Off the main thread. */
    void signedIn(@NonNull com.termux.app.assistant.link.CodingAgent agent) {
        AgentLinks links = this.links;
        if (links != null) links.renew(agent);
    }

    /** A chat the user has with a coding agent themselves (ADR 0094): it is answered as those are that the Assistant gives work to. */
    @Override
    public long beginWith(@NonNull com.termux.app.assistant.link.CodingAgent kind, @Nullable String folder) {
        String works = folder == null ? null : folderAt(folder);
        if (links == null || folder != null && works == null) return -1L;
        StartedAgent made = store.startAgent(kind, "", null, 0L, works, clock.getAsLong());
        return made == null ? -1L : made.chatId;
    }

    /** The folder of the user's the chat works in; null for its own. Off the main thread. */
    @Nullable
    @Override
    public String folder(long chatId) {
        return store.folder(chatId);
    }

    @Nullable
    @Override
    public File leads(long chatId, @Nullable String folder, boolean sandbox, @NonNull String path) {
        AssistantAgent agent = this.agent;
        return agent == null ? null : agent.leads(chatId, folder, sandbox, path);
    }

    /** Whether the chat's commands run in the sandbox. Off the main thread. */
    @Override
    public boolean inSandbox(long chatId) {
        return store.inSandbox(chatId);
    }

    /** Puts an idle chat in the sandbox or takes it out, from its next question on. False when it has an answer. Off the main thread. */
    @Override
    public boolean setInSandbox(long chatId, boolean in) {
        return !isGenerating(chatId) && store.agentOf(chatId) == null && store.setInSandbox(chatId, in);
    }

    @Nullable
    @Override
    public StartedAgent answering(long chatId) {
        synchronized (lock) {
            Generation g = runningIn(chatId);
            return g == null ? null : g.other;
        }
    }

    @Nullable
    @Override
    public StartedAgent agentOf(long chatId) {
        return store.agentOf(chatId);
    }

    @NonNull
    @Override
    public java.util.Map<Long, Conversation.Work> offWork(long parent) {
        return store.offWork(parent);
    }

    /** The folders of the user's that chats work in, the one of the newest chat first. Off the main thread. */
    @NonNull
    public List<String> folders() {
        return store.folders();
    }

    /**
     * A new chat with everything in {@code chatId} up to and including message {@code atMessageId}, what its
     * agent did too; the two go on apart. Files the chat made in its own folder stay there. Returns the new
     * chat's id, or -1: no such message, or it is one the chat is still answering. Off the main thread.
     */
    public long fork(long chatId, long atMessageId) {
        AssistantMessage at = store.message(atMessageId);
        return at == null || at.chatId != chatId ? -1L : copy(chatId, atMessageId + 1);
    }

    /** Where {@link #goBack} leaves the user: a chat that ends before the question, and the question. */
    public static final class GoneBack {
        /** -1 for the first question, which nothing comes before: the chat is yet to be made. */
        public final long chatId;
        @NonNull public final String question;
        /** The question's files, to send with it again. */
        @NonNull public final List<File> images;

        GoneBack(long chatId, @NonNull String question, @NonNull List<File> images) {
            this.chatId = chatId;
            this.question = question;
            this.images = images;
        }
    }

    /**
     * Goes on from an earlier question of the chat's without losing what came after it: a new chat with what
     * stood before the question, and the question itself to send as it is or changed. The chat gone back
     * from stays as it is. Null when the message is no question of this chat, or the chat is still answering
     * it. Off the main thread.
     */
    @Nullable
    public GoneBack goBack(long chatId, long toMessageId) {
        AssistantMessage to = store.message(toMessageId);
        if (to == null || to.chatId != chatId || !to.isUser()) return null;
        List<File> files = new java.util.ArrayList<>();
        for (AgentImage image : AgentImage.read(to.images)) {
            File file = new File(image.path);
            // The user may have deleted the chat's pictures.
            if (file.isFile()) files.add(file);
        }
        // Nothing comes before the first question: a copy would be an empty chat in the list.
        if (store.messages(chatId).get(0).id == toMessageId) return new GoneBack(-1L, to.text, files);
        long copy = copy(chatId, toMessageId);
        return copy < 0 ? null : new GoneBack(copy, to.text, files);
    }

    private long copy(long chatId, long beforeId) {
        synchronized (lock) {
            Generation g = runningIn(chatId);
            // An answer not yet stored holds its question too.
            if (g != null && (g.messageId <= 0L || beforeId > g.messageId)) return -1L;
        }
        File root = images;
        long copy = store.copyChat(chatId, beforeId, clock.getAsLong(), made -> json -> copiedImages(json, root, made));
        if (copy < 0) return -1L;
        EarlierFiles files = earlier;
        if (files != null) files.copy(chatId, copy, keptBy(store.messages(copy)));
        notifyChats();
        return copy;
    }

    /** The names under which what the steps of {@code messages} changed is kept as it was. */
    @NonNull
    private static List<String> keptBy(@NonNull List<AssistantMessage> messages) {
        List<String> names = new java.util.ArrayList<>();
        for (AssistantMessage message : messages) {
            for (AssistantJob.Step step : message.job().steps) if (step.earlier != null) names.add(step.earlier.name);
        }
        return names;
    }

    /** Copies of the pictures and files {@code json} names for the chat {@code made}: a chat keeps its own, so either can go. */
    @NonNull
    private String copiedImages(@NonNull String json, @Nullable File root, long made) {
        List<AgentImage> out = new java.util.ArrayList<>();
        AttachedCopies attached = this.attached;
        for (AgentImage image : AgentImage.read(json)) {
            try {
                if (image.asFile) out.add(attached == null ? image : AgentImage.file(attached.copy(made, new File(image.path))));
                else out.add(root == null ? image : AgentImage.copy(new File(image.path), new File(root, String.valueOf(made))));
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                // Gone already: it is told as gone in both.
                out.add(image);
            }
        }
        return AgentImage.toJson(out).toString();
    }

    /** The chat written out; null when it is gone. Off the main thread. */
    @Nullable
    public String export(long chatId, @NonNull AssistantChatExport.Format format) {
        AssistantChat chat = store.chat(chatId);
        return chat == null ? null
            : AssistantChatExport.write(format, chat, store.folder(chatId), store.messages(chatId), store.agentSteps(chatId));
    }

    /** What asks {@code modelId} for its mood: an online model while the user wants it, one on the phone never. */
    @Nullable
    private String moodLine(@Nullable String modelId) {
        AssistantAgent agent = this.agent;
        return agent != null && TaiCallerRequests.isRemoteModel(modelId) ? agent.moods() : null;
    }

    @Override
    public boolean isMoodless(long messageId) {
        String modelId;
        synchronized (lock) {
            Generation g = writing(messageId);
            if (g == null || !g.placed) return false;
            modelId = g.modelId;
        }
        return moodLine(modelId) == null;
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
        StartedAgent other = g.other;
        AgentLinks links = this.links;
        if (other != null && links != null) {
            otherAgentAnswer(g, other, links);
            return;
        }
        List<AssistantMessage> stored = before(g);
        int window = windowSource.servingWindowTokens();
        if (window <= 0) window = FALLBACK_WINDOW_TOKENS;
        String system = null;
        JSONArray tools = null;
        String modelId = g.modelId;
        boolean remote = TaiCallerRequests.isRemoteModel(modelId);
        AssistantMissedSource notifications = missedSource;
        boolean tells = tells(remote);
        List<AssistantMessage> history = withoutCards(stored, tells);
        if (tells) for (AssistantMessage m : stored) g.tellsNotifications |= AssistantMissed.isCard(m.card);
        String request = lastUserText(history);
        AssistantAgent agent = this.agent;
        boolean agentic = remote && agent != null && !toolless(modelId) && !stored.isEmpty()
            && !(notifications != null && AssistantMissed.asks(request));
        if (!agentic) {
            synchronized (lock) {
                g.takesSteer = false;
            }
        }
        if (notifications != null && AssistantMissed.asks(request)) {
            sumUp(g, notifications, modelId, window);
            return;
        }
        if (agentic) {
            AssistantTerminal shell = terminal;
            // Only while the page shows what is shared. A model that turns out to take no tools still gets it with this question.
            if (shell != null) g.shown = AssistantTerminalTools.shown(shell.shared(g.chatId), window);
            agentAnswer(g, agent, modelId, stored, tells);
            return;
        }
        // An online model that takes no tools gets what an on-device one does, with nothing to call.
        AssistantHelpTurn help = request.isEmpty() ? null : help();
        // Offered settings, a small model answers every question with "I can only change settings".
        boolean onlyAsks = help != null && AssistantAsk.isQuestion(request);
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
                boolean explains = help != null;
                system = remote ? AssistantSettingsTurn.writtenInstructions(g.shortlist)
                    : explains ? AssistantSettingsTurn.localInstructions(g.shortlist)
                    : AssistantSettingsTurn.instructions(g.shortlist);
                tools = AssistantSettingsTurn.tools(g.shortlist, !explains);
                window = Math.max(window / 2, window - AssistantSettingsTurn.reserveTokens(system, tools));
                if (remote) tools = null;
            }
        }
        boolean settingsTurn = system != null;
        String asksMood = moodLine(modelId);
        if (asksMood != null) {
            system = system == null ? asksMood : system + "\n\n" + asksMood;
            window = Math.max(window / 2, window - asksMood.length() / 3);
        }
        if (!settingsTurn && help != null) {
            system = system == null ? AssistantHelpTurn.LOCAL_INSTRUCTIONS
                : AssistantHelpTurn.LOCAL_INSTRUCTIONS + "\n\n" + system;
            window = Math.max(window / 2, window - AssistantHelpTurn.LOCAL_INSTRUCTIONS.length() / 3);
        }
        String shown = remote ? g.shown : null;
        if (shown != null) system = system == null ? AssistantTerminalTools.SHARED_LOOK : system + "\n\n" + AssistantTerminalTools.SHARED_LOOK;
        if (!history.isEmpty() && history.get(history.size() - 1).isUser()) {
            // A small model gets one request: the best sections ride along with the question,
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
        String body;
        try {
            body = bodyObject(ContextFitter.fit(history, window), system, tools, modelId).toString();
        } catch (JSONException e) {
            finish(g, AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_OTHER);
            return;
        }
        g.startMs = clock.getAsLong();
        if (!request(g, body)) return;
        if (g.stopped) {
            finish(g, AssistantMessage.STATE_STOPPED, null);
        } else if (g.errorCode != null) {
            finish(g, AssistantMessage.STATE_ERROR, g.errorCode);
        } else {
            // The held tag is read and dropped before anything below sees the text.
            MoodTag mood = flushMoodTag(g);
            if (settleSettingsTurn(g)) {
                deliverMood(g, mood);
                finish(g, AssistantMessage.STATE_COMPLETE, null);
            } else if (g.refusedCall != null) {
                finish(g, AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_OTHER);
            } else if (textOf(g).isEmpty()) {
                finish(g, AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_EMPTY_ANSWER);
            } else {
                deliverMood(g, mood);
                finish(g, AssistantMessage.STATE_COMPLETE, null);
            }
        }
    }

    /**
     * A question that is a command ({@code /name}) is sent to the model as what it stands for. That text is kept
     * with the question the first time, so the chat is sent the same way from then on; the chat shows what was typed.
     */
    private void keepExpansion(@NonNull AssistantAgent agent, long chatId, @NonNull List<AssistantMessage> stored) {
        AssistantMessage question = null;
        for (AssistantMessage m : stored) if (m.isUser()) question = m;
        if (question == null || !question.text.startsWith("/") || store.agentSteps(chatId).containsKey(question.id)) return;
        String expanded = agent.expand(chatId, question.text);
        if (expanded != null) store.appendAgentStep(chatId, question.id, AssistantAgentTurn.expansion(expanded));
    }

    /**
     * Whether the Assistant keeps and is told a memory of the user (ADR 0078 §27). On until switched off.
     * Off the main thread.
     */
    public boolean memoryOn() {
        return store.memoryOn();
    }

    /** Switches memory on or off, for good. Off the main thread. */
    public void setMemoryOn(boolean on) {
        store.setMemoryOn(on);
    }

    /** The skills, instructions, templates and memory an agent is given; null without an agent. */
    @Nullable
    public AgentKnowledge knowledge() {
        AssistantAgent agent = this.agent;
        return agent == null ? null : agent.knowledge();
    }

    /** The chat as an agent's model is sent it. */
    @NonNull
    private AgentTranscript transcript(long chatId, @NonNull List<AssistantMessage> stored, boolean tells) {
        java.util.Map<Long, List<String>> steps = sendable(stored, store.agentSteps(chatId), tells);
        return AssistantAgentTurn.transcript(history(stored, steps, tells), steps);
    }

    /** On the mark of a summary made while the notifications might not go: they are no part of it. */
    private static final String WITHOUT_NOTIFICATIONS = "_tai_without_notifications";

    /**
     * {@code steps} without the summaries that may tell of notifications, where those may not go
     * ({@code tells} false): the ones made after a card of them was in the chat, unless made without it.
     * What they stood for is sent again, the card left out.
     */
    @NonNull
    private static java.util.Map<Long, List<String>> sendable(@NonNull List<AssistantMessage> stored,
                                                              @NonNull java.util.Map<Long, List<String>> steps, boolean tells) {
        long card = Long.MAX_VALUE;
        for (AssistantMessage m : stored) if (!tells && AssistantMissed.isCard(m.card)) card = Math.min(card, m.id);
        if (card == Long.MAX_VALUE) return steps;
        java.util.Map<Long, List<String>> out = new java.util.HashMap<>(steps);
        for (java.util.Map.Entry<Long, List<String>> answer : out.entrySet()) {
            if (answer.getKey() < card) continue;
            List<String> kept = new java.util.ArrayList<>(answer.getValue());
            kept.removeIf(AssistantEngine::mayTellNotifications);
            answer.setValue(kept);
        }
        return out;
    }

    private static boolean mayTellNotifications(@NonNull String step) {
        try {
            JSONObject kept = new JSONObject(step);
            return AgentTranscript.isSummaryMark(kept) && !kept.has(WITHOUT_NOTIFICATIONS);
        } catch (JSONException e) {
            return false;
        }
    }

    private static void markUntold(@NonNull JSONObject mark) {
        try {
            mark.put(WITHOUT_NOTIFICATIONS, true);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The messages an agent's chat is put together from. */
    @NonNull
    private static List<AssistantMessage> history(@NonNull List<AssistantMessage> stored, @NonNull java.util.Map<Long, List<String>> steps,
                                                  boolean tells) {
        // An agent's answer is sent as what it did, whatever became of its card; any other card as before.
        List<AssistantMessage> plain = new java.util.ArrayList<>(stored.size());
        for (AssistantMessage m : stored) {
            plain.add(m.card != null && AssistantAgentTurn.worked(steps.get(m.id))
                ? new AssistantMessage(m.id, m.chatId, m.role, m.text, m.state, m.errorCode, m.createdMs) : m);
        }
        return withoutCards(plain, tells);
    }

    /**
     * Answers as an agent (ADR 0078): the model is given the chat with all its tools were asked and
     * returned, and works with them until it answers in words. Each step is kept as it is made.
     */
    private void agentAnswer(Generation g, @NonNull AssistantAgent agent, @NonNull String modelId,
                             @NonNull List<AssistantMessage> stored, boolean tells) {
        agent.prepare();
        agent.keepMemory(g.chatId);
        keepExpansion(agent, g.chatId, stored);
        String name = nameOf(modelId);
        AgentTranscript transcript = transcript(g.chatId, stored, tells);
        g.untold = !tells;
        boolean boxed = agent.inSandbox(g.chatId);
        ToolRegistry tools = agent.tools(boxed);
        AssistantTerminal shell = terminal;
        String shown = shell == null || boxed ? null : AssistantTerminalTools.shown(shell.shared(g.chatId), agent.window(name));
        if (shown != null) {
            // With this request only: the chat keeps no copy of the user's screen. Their terminal is in reach from the start.
            transcript.addUser(AssistantTerminalTools.SHARED + "\n\n" + shown);
            agent.activated(g.chatId).addAll(AssistantTerminalTools.NAMES);
        }
        transcript.keepWith(message -> keepStep(g, message));
        ToolContext[] made = new ToolContext[1];
        AssistantAgentTurn turn = new AssistantAgentTurn(approvals, g.chatId, g.messageId, () -> g.stopped,
            job -> onJob(g, job), () -> stepSaid(g), () -> forgetThought(g), () -> made[0]).answersFor(agent::mode).keepsIn(earlier).hears(() -> {
                synchronized (g.queued) {
                    return !g.queued.isEmpty();
                }
            });
        g.agent = turn;
        ToolContext context = new ToolContext(g.chatId, g.messageId, agent.folder(g.chatId), agent.outputs(g.chatId), agent.home, () -> g.stopped,
            turn::onProgress, agent.activated(g.chatId))
            .keepingImagesIn(images == null ? null : new File(images, String.valueOf(g.chatId)));
        String project = store.folder(g.chatId);
        if (project != null) context = context.startingIn(new File(project));
        if (boxed) context = agent.intoSandbox(context, project == null ? null : new File(project));
        context.asks = turn::asksWithin;
        made[0] = context;
        String system = agent.system(g.chatId, name, moodLine(modelId), project);
        // Every request of the loop is this answer's: its events are read here as any answer's are.
        ChatTransport watched = (body, sink) -> {
            g.call = null;
            g.cancelSent.set(false);
            // A request sent again after one that came to nothing starts clean. What a step said is kept by then.
            resetRound(g);
            synchronized (g) {
                g.thoughtBefore = g.thinking.length();
                g.thoughtMsBefore = g.thoughtMs;
            }
            g.errorCode = null;
            stopIfUnfit(g);
            ChatTransport.Call call = start(g, body, event -> {
                onEvent(g, event);
                sink.onEvent(event);
            }, UsageLedger.Purpose.ANSWER);
            g.call = call;
            if (g.stopped) cancelCall(g);
            return call;
        };
        g.startMs = clock.getAsLong();
        java.util.function.Supplier<String> chosenModel = () -> {
            // Another service may have been chosen, which knows nothing of the old one's model.
            String chosen = modelId();
            return chosen == null ? modelId : chosen;
        };
        AssistantExtensions extensions = this.extensions;
        ExtensionAnswer more = null;
        if (extensions != null) {
            String prompt = system;
            int window = agent.window(name);
            java.util.Set<String> activated = context.activated;
            more = extensions.answer(g.chatId, g.messageId, new ExtensionAnswer.About(tools, activated,
                () -> nameOf(chosenModel.get()), window, () -> AgentLoop.contextOf(transcript, prompt, tools, activated,
                    window, agent.compaction()), agent::takesImages), g.extensionsLoaded, () -> g.stopped);
        }
        AgentLoop.Outcome outcome;
        boolean aborted = true;
        try {
            if (more != null) system = more.start(lastUserText(withoutCards(stored, tells)), system);
            outcome = new AgentLoop(watched, aside(g), tools).run(
                new AgentLoop.Request(chosenModel, system, agent.window(name), AssistantAgent.MAX_STEPS, agent.mode(), agent.compaction(),
                    agent.options()).steeredBy(() -> steered(g)).told(() -> agentNews(g.chatId), () -> awaitAgents(g)).seeing(agent::takesImages),
                transcript, context, turn, turn, more != null ? more : AgentHooks.NONE);
            aborted = outcome.end == AgentLoop.End.STOPPED;
        } finally {
            // Also when the loop throws: the extensions would else take the chat to be answering still.
            if (more != null) more.end(aborted);
        }
        turn.end();
        if (g.toolsRefused && !outcome.worked && !g.stopped && modelId.equals(modelId())) {
            // The server takes no tools after all: this model is answered the guided way.
            Log.i(LOG_TAG, "The model takes no tools; asking again without");
            withoutTools.put(served(modelId), clock.getAsLong());
            queueAgain(g, g.messageId);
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
            case ENDED_BY_TOOL:
                // The tool's result was the answer: there may be no words.
                finish(g, AssistantMessage.STATE_COMPLETE, null);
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
                    said |= !clean.isEmpty();
                }
                if (!said) {
                    // A tag alone is no answer.
                    finish(g, AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_EMPTY_ANSWER);
                    return;
                }
                deliverMood(g, mood);
                finish(g, AssistantMessage.STATE_COMPLETE, outcome.end == AgentLoop.End.CUT_OFF ? AssistantMessage.NOTE_CUT_OFF : null);
        }
    }

    /** What an agent is told before its first task. */
    private static final String AT_WORK = "You work in the background, started from Termux Launcher on the user's Android phone. Nobody watches while "
        + "you work. If you cannot go on without an answer, end with the question. When you are done, end with a short summary: what you "
        + "did, what you found, and what is left.\n\nYour task:\n\n";

    /** Has a coding agent answer in its own chat (ADR 0091), by the rules an answer of the Assistant's has. */
    private void otherAgentAnswer(Generation g, @NonNull StartedAgent before, @NonNull AgentLinks links) {
        AssistantAgent agent = this.agent;
        // As it is by now: the turn before this one may have given its conversation a name.
        StartedAgent other = store.agentOf(g.chatId);
        List<AssistantMessage> stored = before(g);
        AssistantMessage asked = stored.isEmpty() ? null : stored.get(stored.size() - 1);
        if (agent == null || other == null || asked == null) {
            finish(g, AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_OTHER);
            return;
        }
        store.setAgentNews(g.chatId, false);
        ToolContext[] made = new ToolContext[1];
        AssistantAgentTurn turn = new AssistantAgentTurn(approvals, g.chatId, g.messageId, () -> g.stopped,
            job -> onJob(g, job), () -> stepSaid(g), () -> { }, () -> made[0]).answersFor(agent::mode);
        g.agent = turn;
        String project = store.folder(g.chatId);
        // In the folder of the chat that started it, it is at home as that chat is.
        File parents = other.parent > 0L ? agent.folder(other.parent) : null;
        File own = parents != null && parents.getPath().equals(project) ? parents : agent.folder(g.chatId);
        ToolContext context = new ToolContext(g.chatId, g.messageId, own, agent.outputs(g.chatId), agent.home, () -> g.stopped,
            piece -> { }, agent.activated(g.chatId))
            .keepingImagesIn(images == null ? null : new File(images, String.valueOf(g.chatId)));
        if (project != null) context = context.startingIn(new File(project));
        context.asks = turn::asksWithin;
        made[0] = context;
        AgentChatHost host = new AgentChatHost(new AgentChatHost.Chat() {
            @Override public void session(@NonNull String id) {
                if (!id.equals(other.session)) store.setAgentSession(g.chatId, id);
            }

            @Override public void says(@NonNull String words) {
                if (g.firstTokenMs < 0L) g.firstTokenMs = clock.getAsLong();
                g.phase = AnswerPhase.STARTED;
                boolean begins;
                synchronized (g) {
                    begins = g.text.length() == 0;
                }
                endThinking(g, clock.getAsLong());
                // After a step the answer stands at a new paragraph already.
                appendDelta(g, begins && words.startsWith("\n\n") ? words.substring(2) : words);
            }

            @Override public void thinks(@NonNull String words) {
                g.phase = AnswerPhase.STARTED;
                appendThinking(g, words);
            }

            @NonNull @Override public List<String> heard() {
                List<String> texts = new java.util.ArrayList<>();
                for (AgentSteer steer : steered(g)) {
                    // It stands after what the agent has said by then.
                    turn.onStep("");
                    keepStep(g, AgentTranscript.steered(steer.typed, steer.images));
                    texts.add(withPictures(steer.typed, steer.images));
                }
                return texts;
            }
        }, agent.tools(false), context, agent::mode, turn);
        String text = withPictures(asked.text, AgentImage.read(asked.images));
        g.startMs = clock.getAsLong();
        AgentEnd end;
        try {
            if (!context.workDir.isDirectory() && !context.workDir.mkdirs()) throw new IOException("There is no folder " + context.workDir);
            end = links.turn(other, context.workDir, other.session == null && !other.usersOwn() ? AT_WORK + text : text, host, stop -> {
                g.call = new ChatTransport.Call() {
                    @Override public void cancel() {
                        stop.run();
                    }

                    @Override public void await() {
                    }
                };
                if (g.stopped) cancelCall(g);
            });
        } catch (IOException e) {
            turn.end();
            Log.w(LOG_TAG, "The agent did not start: " + e.getMessage());
            failed(g, String.valueOf(e.getMessage()));
            return;
        }
        turn.end();
        flushMoodTag(g);
        if (g.stopped || end.how == AgentEnd.How.STOPPED) finish(g, AssistantMessage.STATE_STOPPED, null);
        else if (end.how == AgentEnd.How.FAILED) failed(g, end.why);
        else if (textOf(g).trim().isEmpty() && turn.job().isEmpty()) finish(g, AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_EMPTY_ANSWER);
        else finish(g, AssistantMessage.STATE_COMPLETE, null);
    }

    private void failed(Generation g, @NonNull String why) {
        finish(g, AssistantMessage.STATE_ERROR, why.isEmpty() ? AssistantMessage.ERROR_OTHER : AssistantMessage.ERROR_AGENT + "@" + why);
    }

    /** An agent reads a picture as any file. */
    @NonNull
    private static String withPictures(@NonNull String text, @NonNull List<AgentImage> images) {
        StringBuilder out = new StringBuilder(text);
        for (AgentImage image : images) out.append(image.asFile ? "\n\nFile: " : "\n\nPicture: ").append(image.path);
        return out.toString();
    }

    /**
     * An agent's step has said its words and begins its calls: they join what the answer said before, and are
     * kept, so that a process that ends during the calls leaves the words they stand after. Gives their length.
     */
    private int stepSaid(Generation g) {
        // From its last thought on it wrote the call, and what the call takes is no thinking either.
        endThinking(g, g.thoughtAtMs);
        // What the filter held back belongs to these words.
        flushMoodTag(g);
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

    private static final java.util.regex.Pattern STRAY_MOOD = java.util.regex.Pattern.compile("`?\\[\\[\\s*mood\\s*:[^\\]]*\\]\\]?`?");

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
            request = bodyObject(fit, system, null, modelId).toString();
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
    private void forgetTurn(Generation g) {
        resetRound(g);
        g.toolsRefused = false;
        g.errorCode = null;
        g.shortlist = null;
        g.registry = null;
        g.agent = null;
        synchronized (g) {
            g.thoughtBefore = 0;
            g.thoughtMsBefore = -1L;
        }
        forgetThought(g);
    }

    /** What the request at hand thought goes: it is sent again, and thinks it again. */
    private void forgetThought(Generation g) {
        String left;
        Long ms;
        synchronized (g) {
            if (g.thinking.length() <= g.thoughtBefore) return;
            g.thinking.setLength(g.thoughtBefore);
            g.thinkStartMs = -1L;
            g.thoughtMs = g.thoughtMsBefore;
            left = g.thinking.toString();
            ms = g.thoughtMs < 0L ? null : g.thoughtMs;
        }
        store.setThinking(g.messageId, left, ms);
    }

    /**
     * Before each request of an agent: a command can wait long for the user's word, and another model
     * may have been chosen meanwhile. The answer stops where it may not go on: a model on the phone
     * cannot take what it did so far, and a summary of the notifications goes only where the user lets it.
     */
    private void stopIfUnfit(Generation g) throws IOException {
        String asked = modelId();
        AssistantMissedSource notifications = missedSource;
        boolean may = asked == null || TaiCallerRequests.isRemoteModel(asked);
        if (g.tellsNotifications) may &= notifications != null && Boolean.TRUE.equals(notifications.sends());
        if (may) return;
        g.stopped = true;
        throw new IOException("stopped");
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

    /**
     * The answer's work in the terminal moved on: it is kept with the answer and shown. A step that began or
     * ended is kept at once; what a running one prints only now and then, for it is kept whole at its end.
     */
    private void onJob(Generation g, @NonNull AssistantJob job) {
        String moved = job.signature(false);
        long now = clock.getAsLong();
        boolean keep;
        synchronized (g) {
            keep = !moved.equals(g.keptJob) || now - g.lastJobPersistMs >= PERSIST_INTERVAL_MS;
            if (keep) {
                g.keptJob = moved;
                g.lastJobPersistMs = now;
            }
        }
        if (keep) store.setJob(g.messageId, job.toJson());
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
            ChatTransport.Call call = start(g, body, event -> onEvent(g, event),
                g.missed != null ? UsageLedger.Purpose.MISSED : UsageLedger.Purpose.ANSWER);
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

    /** Tells the listeners the tag's mood, if it was asked for. Logs only whether there was one, never the text. */
    private void deliverMood(Generation g, @NonNull MoodTag tag) {
        if (moodLine(g.modelId) == null) return;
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
                if (g.shortlist != null && !refused.isEmpty()) {
                    // The model's call may still be readable: the settings turn decides at the end.
                    synchronized (g) {
                        g.refusedCall = refused;
                    }
                    return;
                }
                g.toolsRefused = TaiRemoteClient.NO_TOOLS.equals(event.errorCode);
                g.errorCode = AssistantMessage.remoteErrorFor(event.errorCode,
                    tai.optInt("_statusCode", 0), tai.optLong(TaiRemoteClient.RETRY_AT_MS, 0L), tai.optString("message", ""));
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
        if (g.shortlist != null && event.openAi != null) {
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
        Long ms;
        boolean notify;
        synchronized (g) {
            if (g.done) return;
            if (g.thinkStartMs < 0L) {
                g.thinkStartMs = now;
                // What it thinks after a step is another paragraph.
                if (g.thinking.length() > 0) g.thinking.append("\n\n");
            }
            g.thoughtAtMs = now;
            g.thinking.append(delta);
            ms = g.thoughtMs < 0L ? null : g.thoughtMs;
            if (now - g.lastThinkPersistMs >= PERSIST_INTERVAL_MS) {
                g.lastThinkPersistMs = now;
                snapshot = g.thinking.toString();
            }
            notify = now - g.lastNotifyMs >= NOTIFY_INTERVAL_MS;
            if (notify) g.lastNotifyMs = now;
        }
        if (snapshot != null) store.setThinking(g.messageId, snapshot, ms);
        if (notify || snapshot != null) notifyMessage(g.chatId, g.messageId);
    }

    /** The first text or step after thinking ends it, at {@code now}: saves the thinking with its time at once. */
    private void endThinking(Generation g, long now) {
        String snapshot;
        long ms;
        synchronized (g) {
            if (g.done || g.thinkStartMs < 0L) return;
            ms = thought(g, now);
            snapshot = g.thinking.toString();
        }
        store.setThinking(g.messageId, snapshot, ms);
    }

    /** Counts the thinking at hand up to {@code now}, and gives how long it was with all before it. Called with {@code g} held. */
    private static long thought(Generation g, long now) {
        if (g.thinkStartMs >= 0L) g.thoughtMs = Math.max(0L, g.thoughtMs) + now - g.thinkStartMs;
        g.thinkStartMs = -1L;
        return g.thoughtMs;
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

    /**
     * Ends the answer once: saves it in its final state and lets the next one start. One the user stopped is
     * stored as stopped whichever thread ends it, and whatever that thread was told.
     */
    private void finish(Generation g, String state, @Nullable String errorCode) {
        String text;
        String thinking = null;
        Long thinkingMs = null;
        long now = clock.getAsLong();
        AssistantMissed missed = g.missed;
        synchronized (g) {
            if (g.done || g.messageId <= 0L) return;
            g.done = true;
            if (g.stopped) {
                state = AssistantMessage.STATE_STOPPED;
                errorCode = null;
            }
            text = whole(g);
            if (g.thinking.length() > 0) {
                thinking = g.thinking.toString();
                thinkingMs = thought(g, now);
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
        StartedAgent other = g.other;
        // Before it counts as ended: whoever waits for that takes the news back.
        if (other != null && other.parent > 0L && !g.quiet) store.setAgentNews(g.chatId, true);
        store.updateMessage(g.messageId, text, state, errorCode, now, duration, ttft, tokens);
        store.setThinking(g.messageId, thinking, thinkingMs);
        holdUndelivered(g);
        clear(g);
        // As it was stored: one the user stopped ended stopped, whatever this thread was told.
        String ended = state;
        // One that ends while the chat that started it is at work is that chat's to hear of, and not the user's yet.
        if (other == null || other.parent <= 0L || !isGenerating(other.parent)) notifier.execute(() -> {
            for (Listener l : listeners) l.onEnded(g.chatId, g.messageId, ended);
        });
        notifyMessage(g.chatId, g.messageId);
        notifyChats();
        drainWaiting();
    }

    private void clear(Generation g) {
        synchronized (lock) {
            running.remove(g.chatId, g);
        }
        AssistantAgent agent = this.agent;
        if (agent != null && g.agent != null) controlExecutor.execute(() -> {
            agent.trimOutputs(this::works, clock.getAsLong());
            daily.accept(store.keepDays());
        });
    }

    /** Whether the chat has an answer, one that was stopped and has not ended yet too. */
    private boolean works(long chatId) {
        synchronized (lock) {
            return running.containsKey(chatId);
        }
    }

    /**
     * The request body. It names the model it was written for: what may be in it was decided by whether
     * that one is online.
     */
    @NonNull
    static JSONObject bodyObject(@NonNull ContextFitter.Result fit, @Nullable String system,
                                 @Nullable JSONArray tools, @Nullable String modelId) throws JSONException {
        JSONArray messages = new JSONArray();
        if (system != null) messages.put(new JSONObject().put("role", "system").put("content", system));
        for (ContextFitter.Sent sent : fit.sent) {
            messages.put(new JSONObject().put("role", sent.role).put("content", sent.text));
        }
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

    private void notifyRejected(long chatId, @NonNull String text, @NonNull List<File> files) {
        notifier.execute(() -> {
            for (Listener l : listeners) l.onSendRejected(chatId, text, files);
        });
    }

    private void notifyHandled(long chatId, @NonNull String text) {
        notifier.execute(() -> {
            for (Listener l : listeners) l.onHandled(chatId, text);
        });
    }

    private void notifyQueue(long chatId) {
        notifier.execute(() -> {
            for (Listener l : listeners) l.onQueueChanged(chatId);
        });
    }

    private void notifyChats() {
        notifier.execute(() -> {
            for (Listener l : listeners) l.onChatsChanged();
        });
    }
}
