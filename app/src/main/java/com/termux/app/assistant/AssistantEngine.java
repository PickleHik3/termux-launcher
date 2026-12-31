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
import com.termux.app.assistant.agent.AgentImage;
import com.termux.app.assistant.agent.AgentLoop;
import com.termux.app.assistant.agent.AgentTranscript;
import com.termux.app.assistant.agent.knowledge.AgentKnowledge;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.extensions.AssistantExtensions;
import com.termux.app.assistant.mood.MoodTag;
import com.termux.app.settings.LauncherSettings;
import com.termux.app.settings.LauncherSettingsAdapters;
import com.termux.app.terminal.TerminalActionDispatcher;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import com.termux.app.assistant.usage.ContextUsage;
import com.termux.app.assistant.usage.PriceFiles;
import com.termux.app.assistant.usage.UsageLedger;
import com.termux.app.assistant.usage.UsageMeter;

import com.termux.app.assistant.agent.tools.EarlierFiles;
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
    private final Executor streamExecutor;
    private final Executor controlExecutor;
    private final Executor notifier;
    private final LongSupplier clock;
    /** What the answers are made with. */
    private final AnswerKit kit;
    /** Which chat is answered, and which waits. */
    private final AnswerTurns turns;
    /** Writes down what online requests take; null for nobody. */
    @Nullable private volatile UsageMeter meter;
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    @Nullable private volatile OtherAgents others;
    @Nullable private volatile AssistantStorage storage;
    /** Told how many days old output is kept, when that may be news: the daily clean-up is planned by it. */
    @NonNull private volatile IntConsumer daily = keepDays -> { };

    /** Where the running answer is, from the request's events. */
    public enum AnswerPhase { NONE, WAITING, LOADING, STARTED }

    /** How long a model whose server refused tools is asked without them. */
    static final long REFUSAL_HOLDS_MS = 10 * 60_000L;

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
        this.store = store;
        cards.attach(store);
        this.kit = new AnswerKit(store, clock, cards, registrySupplier, windowSource, modelIdSupplier);
        this.turns = new AnswerTurns(streamExecutor, MOST_ONLINE, this::make);
        this.transport = transport;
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
            sInstance.kit.settings = new AssistantSettingsLookup(new TaiEmbedder(app),
                () -> SettingsCorpusAsset.read(app),
                new java.io.File(app.getFilesDir(), "assistant/settings-vectors.bin"));
            sInstance.kit.help = () -> loadHelp(app);
            com.termux.ai.TaiRemoteSettings online = new com.termux.ai.TaiRemoteSettings(app);
            sInstance.kit.address = online::baseUrl;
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
            File earlier = new File(app.getFilesDir(), "assistant/earlier");
            sInstance.setEarlier(new EarlierFiles(earlier));
            sInstance.setStorage(new AssistantStorage(sInstance.store, new File(com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH),
                images, earlier, sInstance.turns::works), keepDays -> AssistantCleanUp.plan(app, keepDays));
            sInstance.storage().setWeb(() -> AssistantWeb.getInstance(app).delete());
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
        AssistantAgent agent = java.util.Objects.requireNonNull(kit.agent);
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
        AssistantAgent agent = kit.agent;
        if (days == 0 || storage == null) return;
        long now = clock.getAsLong(), before = now - TimeUnit.DAYS.toMillis(days);
        if (agent != null) agent.trimOutputs(turns::works, now);
        clearGone(storage);
        for (long chat : store.longSteps(before, AgentTranscript.LONG_RESULT_CHARS)) {
            if (stopped.getAsBoolean()) return;
            if (!turns.works(chat)) store.rewriteSteps(chat, before, AgentTranscript::shortened);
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
        kit.extensions = extensions;
    }

    /** The extensions, to list, enable and answer them; null for none. */
    @Keep
    @Nullable
    public AssistantExtensions extensions() {
        return kit.extensions;
    }

    /** What extensions may have the engine do. */
    @NonNull
    AssistantExtensions.App extensionsApp() {
        return new AssistantExtensions.App() {
            @NonNull @Override public java.io.File folder(long chatId) {
                AssistantAgent agent = kit.agent;
                return agent != null ? agent.workingFolder(chatId) : new java.io.File(
                    com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH, ".assistant/chats/" + chatId);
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
        AssistantAgent agent = kit.agent;
        // An agent's own business.
        if (kit.links != null && store.agentOf(chatId) != null) return null;
        String modelId = kit.modelId();
        if (modelId == null) return null;
        boolean remote = TaiCallerRequests.isRemoteModel(modelId);
        if (agent == null || !remote || kit.toolless(modelId)) {
            // No agent's: the model gets what of the chat fits.
            int used = 0;
            for (AssistantMessage m : SentHistory.withoutCards(store.messages(chatId), kit.tells(remote))) {
                if (ContextFitter.isSendable(m)) used += ContextFitter.estimateTokens(ContextFitter.sentText(m));
            }
            return ContextUsage.ofWhatFits(used, kit.window());
        }
        String name = AnswerKit.nameOf(modelId);
        return AgentLoop.contextOf(SentHistory.transcript(store.messages(chatId), store.agentSteps(chatId), kit.tells(true)),
            agent.system(chatId, name, kit.moodLine(modelId), store.folder(chatId)),
            agent.tools(agent.inSandbox(chatId)), agent.activated(chatId), agent.window(name), agent.compaction());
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
        long messageId = g.live.messageId();
        return meter.start(transport, body, sink, g.chatId, messageId, purpose, kit.address(), AnswerKit.nameOf(model), () -> notifier.execute(() -> {
            for (Listener l : listeners) l.onUsageChanged(g.chatId, messageId);
        }));
    }

    void setMissed(@Nullable AssistantMissedSource source) {
        kit.missed = source;
    }

    /** Answers help questions from {@code help}'s guide; null turns help off. */
    void setHelp(@Nullable Supplier<AssistantHelpTurn> help) {
        kit.help = help;
    }

    /** The Assistant page was left: the settings vectors leave memory (the file stays). */
    public void releaseSettingsLookup() {
        AssistantSettingsLookup lookup = kit.settings;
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

    @NonNull
    @Override
    public List<Long> generatingChats() {
        return turns.chats();
    }

    @Override
    public boolean isGenerating(long chatId) {
        return turns.in(chatId) != null;
    }

    /** Lets online models work in {@code terminal}, asking {@code approvals} first; null for none. */
    void setTerminal(@Nullable AssistantTerminal terminal, @NonNull AssistantApprovals approvals) {
        kit.approvals = approvals;
        kit.terminal = terminal;
    }

    /** Answers models that take tools as an agent, with {@code agent}; null for none. */
    void setAgent(@Nullable AssistantAgent agent) {
        kit.agent = agent;
    }

    @Override
    public void chatBegun(long chatId) {
        AssistantTerminal shell = kit.terminal;
        if (shell != null) shell.beginChat(chatId);
    }

    /** The user no longer shares pane {@code pane} with the chat. */
    void takenBack(long chatId, int pane) {
        kit.approvals.forget(chatId, pane);
    }

    /** Deletes a chat for good, with its answer being written; {@code files}: and what was made in it. Main thread. */
    public void deleteChat(long chatId, boolean files) {
        // First in line, as in deleteAllChats.
        controlExecutor.execute(() -> {
            List<StartedAgent> its = store.agentsStartedBy(chatId);
            onDisk(() -> {
                kit.cards.forget(store.messages(chatId));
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
        kit.approvals.forgetChat(chatId);
        AssistantStorage storage = this.storage;
        AssistantAgent agent = kit.agent;
        // In line behind what stops the chat's commands: one that still ran would write into what is being removed.
        controlExecutor.execute(() -> {
            if (agent != null) agent.chatDeleted(chatId);
            closeAgent(chatId);
            if (files && storage != null) removeFiles(() -> storage.deleteFiles(chatId));
            if (storage != null) storage.clearGone(AssistantStorage.Kind.CHATS);
        });
        deleteImages(chatId);
        AssistantExtensions extensions = kit.extensions;
        if (extensions != null) extensions.chatDeleted(chatId);
        AssistantTerminal shell = kit.terminal;
        if (shell != null) shell.endChat(chatId);
    }

    /** Ends the program of the chat's agent and closes its web page, which may take a moment: on a thread of its own. */
    private void closeAgent(long chatId) {
        AgentLinks links = kit.links;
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

    /** On a thread of its own: a project can be a hundred thousand files, and Stop waits for nobody. */
    private void removeFiles(Runnable work) {
        Thread thread = daemon(() -> {
            // What a command left in the background still writes stays, and can be deleted.
            turns.awaitStopped(5_000L);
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
            AssistantAgent agent = kit.agent;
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
        kit.approvals.forgetAllChats();
        AssistantTerminal shell = kit.terminal;
        if (shell != null) shell.endAllChats();
        AssistantExtensions extensions = kit.extensions;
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
        Generation g = turns.in(chatId);
        return g == null ? 0L : g.live.messageId();
    }

    @Nullable
    @Override
    public Conversation.Live live(long chatId) {
        Generation g = turns.in(chatId);
        return g == null ? null : g.live.live(turns.isPlaced(g) && kit.moodLine(g.modelId) == null, g.other);
    }

    @NonNull
    private Generation generation(long chatId, @Nullable String text, long retryMessageId) {
        LiveAnswer[] made = new LiveAnswer[1];
        LiveAnswer live = made[0] = new LiveAnswer(chatId, store, clock, () -> notifyMessage(chatId, made[0].messageId()));
        return new Generation(chatId, text, retryMessageId, store, live,
            g -> new SentQuestions(store, chatId, kit.agent != null, new ChatOf(g), controlExecutor, clock),
            g -> new AnswerRequests(live, (body, sink, purpose) -> start(g, body, sink, purpose)));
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
     * {@link #send(long, String)} with picture files: the chat keeps copies of its own. An agent's model that
     * takes images sees them; any other is sent the words alone. A file that cannot be read hands the question
     * back ({@link Listener#onSendRejected}).
     */
    @Override
    public boolean send(long chatId, @NonNull String text, @NonNull List<File> images) {
        if (text.trim().isEmpty() || !images.isEmpty() && kit.images == null) return false;
        Generation g = generation(chatId, text, 0L);
        g.files = new java.util.ArrayList<>(images);
        return turns.begin(g);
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
        if (text.trim().isEmpty() || !images.isEmpty() && kit.images == null) return false;
        SentQuestions into = sentInto(chatId);
        return into != null && into.add(text, images);
    }

    /** What is sent into the chat's answer; null without one. */
    @Nullable
    private SentQuestions sentInto(long chatId) {
        Generation g = turns.in(chatId);
        return g == null ? null : g.sent;
    }

    /** The chat of an answer, to the questions sent into it. */
    private final class ChatOf implements SentQuestions.Chat {
        private final Generation g;

        ChatOf(Generation g) {
            this.g = g;
        }

        @Nullable @Override public List<AgentImage> copies(@NonNull List<File> files) {
            return AssistantEngine.this.copies(g.chatId, files);
        }

        @Nullable @Override public SentQuestions.Heard hear(@NonNull String text) {
            AssistantExtensions extensions = kit.extensions;
            AssistantAgent agent = kit.agent;
            if (g.other != null || extensions == null || agent == null || !extensions.active()) return null;
            AssistantExtensions.Input heard = extensions.input(g.chatId, text, agent.knowledge(),
                agent.workingFolder(g.chatId), 0L, true, g.live::stopped);
            return new SentQuestions.Heard(heard.handled, heard.text);
        }

        @Nullable @Override public String expand(@NonNull String text) {
            AssistantAgent agent = g.other == null ? kit.agent : null;
            return agent == null ? null : agent.expand(g.chatId, text);
        }

        @Override public boolean stopped() {
            return g.live.stopped();
        }

        @Override public void rejected(@NonNull String text, @NonNull List<File> files) {
            notifyRejected(g.chatId, text, files);
        }

        @Override public void handled(@NonNull String text) {
            notifyHandled(g.chatId, text);
        }

        @Override public void given(long messageId, @NonNull String text) {
            notifier.execute(() -> {
                for (Listener l : listeners) l.onSteered(g.chatId, messageId, text);
            });
        }

        @Override public void held(long waiting) {
            notifyMessage(g.chatId, waiting);
        }

        @Override public void changed() {
            notifyQueue(g.chatId);
        }
    }

    /** The chat's own copies of {@code files}; null when one cannot be read. */
    @Nullable
    private List<AgentImage> copies(long chatId, @NonNull List<File> files) {
        List<AgentImage> out = new java.util.ArrayList<>();
        File root = kit.images;
        for (File file : files) {
            try {
                if (root == null) return null;
                out.add(AgentImage.copy(file, new File(root, String.valueOf(chatId))));
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                Log.w(LOG_TAG, "Image not attached: " + e);
                return null;
            }
        }
        return out;
    }

    /** Where chats keep their pictures, one folder each; null for no pictures. */
    void setImages(@Nullable File folder) {
        kit.images = folder;
    }

    void setEarlier(@Nullable EarlierFiles files) {
        kit.earlier = files;
    }

    /**
     * What step {@code step} of the ended answer {@code messageId} changed is as it was before, or as the step had left it
     * when that is already so. {@code done} is told on the main thread how it went, with the file.
     */
    void swapEarlier(long chatId, long messageId, int step, @NonNull java.util.function.BiConsumer<EarlierFiles.Outcome, File> done) {
        EarlierFiles files = kit.earlier;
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
        File root = kit.images;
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

    /** What the user sent into an answer, with its picture files. */
    public static final class Sent {
        @NonNull public final String text;
        @NonNull public final List<File> images;

        Sent(@NonNull String text, @NonNull List<File> images) {
            this.text = text;
            this.images = images;
        }
    }

    /** What was steered into the chat's answer and has not reached its model, oldest first. */
    @NonNull
    @Override
    public List<Sent> queued(long chatId) {
        SentQuestions into = sentInto(chatId);
        return into == null ? java.util.Collections.emptyList() : into.waiting();
    }

    /** Takes back the newest that says {@code text} and has not reached the model; null when there is none. */
    @Nullable
    @Override
    public Sent takeBack(long chatId, @NonNull String text) {
        SentQuestions into = sentInto(chatId);
        return into == null ? null : into.takeBack(text);
    }

    /** Takes back all that has not reached the model, oldest first. */
    @NonNull
    @Override
    public List<Sent> takeAllBack(long chatId) {
        SentQuestions into = sentInto(chatId);
        return into == null ? java.util.Collections.emptyList() : into.takeAllBack();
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

        @NonNull
        private static Steered of(@NonNull JSONObject step) {
            return new Steered(step.optString("content"), step.optInt("_tai_at"), step.optInt("_tai_step", -1),
                paths(AgentImage.read(step.optJSONArray("_tai_images"))));
        }
    }

    /** The questions steered into an answer that reached its model, in order. Off the main thread. */
    @NonNull
    public List<Steered> steered(long messageId) {
        List<Steered> out = new java.util.ArrayList<>();
        AssistantMessage message = store.message(messageId);
        if (message == null) return out;
        for (JSONObject step : SentQuestions.among(store.agentSteps(message.chatId).get(messageId))) out.add(Steered.of(step));
        return out;
    }

    /** {@link #steered(long)} of every answer of the chat that has any, by its message. Off the main thread. */
    @NonNull
    @Override
    public java.util.Map<Long, List<Steered>> steeredIn(long chatId) {
        java.util.Map<Long, List<Steered>> out = new java.util.HashMap<>();
        for (java.util.Map.Entry<Long, List<String>> answer : store.agentSteps(chatId).entrySet()) {
            List<Steered> asked = new java.util.ArrayList<>();
            for (JSONObject step : SentQuestions.among(answer.getValue())) asked.add(Steered.of(step));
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
        if (text.trim().isEmpty() || !images.isEmpty() && kit.images == null) return false;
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
        turns.setModelReady(ready);
        if (ready) drainWaiting();
    }

    @Override
    public void setAside(@NonNull java.util.Collection<Long> chats, boolean aside) {
        turns.setAside(chats, aside);
        if (!aside) drainWaiting();
    }

    /** Starts what waits and finds a place, oldest first, one of each chat; and notes what is left waiting for one. */
    private void drainWaiting() {
        if (!turns.modelReady() && kit.links == null) return;
        controlExecutor.execute(() -> {
            boolean ready = turns.modelReady();
            List<AssistantMessage> waiting = store.waiting();
            java.util.Map<Long, StartedAgent> others = new java.util.HashMap<>();
            if (kit.links != null) for (AssistantMessage w : waiting) others.computeIfAbsent(w.chatId, store::agentOf);
            // An agent brings its own model.
            if (!ready) waiting.removeIf(w -> others.get(w.chatId) == null);
            String modelId = waiting.isEmpty() ? null : kit.modelId();
            for (AssistantMessage w : turns.next(waiting, modelId, each -> {
                Generation g = generation(each.chatId, null, each.id);
                g.other = others.get(each.chatId);
                return g;
            })) notifyMessage(w.chatId, w.id);
        });
    }

    /** What the waiting answer {@code messageId} waits for, as things stand now. */
    @NonNull
    @Override
    public Conversation.Waits waits(long messageId) {
        return turns.waits(messageId);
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
        return turns.begin(generation(message.chatId, null, messageId));
    }

    private void make(Generation g) {
        try {
            run(g);
        } catch (RuntimeException | OutOfMemoryError | StackOverflowError e) {
            abandon(g, e);
        }
    }

    /** A fault nothing below saw to: it fails the answer. This process is the home screen's, which goes on. */
    private void abandon(Generation g, Throwable fault) {
        Log.e(LOG_TAG, "The answer failed: " + fault);
        AssistantAgentTurn turn = g.live.turn();
        if (turn != null) turn.end();
        try {
            end(g, AnswerEnd.failed(AssistantMessage.ERROR_OTHER));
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
        long id = g.live.messageId() > 0L ? g.live.messageId() : g.retryMessageId;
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
        boolean agents = kit.links != null;
        Generation g = turns.stop(chatId, agents);
        if (g == null) {
            // An agent that waits for a place is stopped as one at work is, and who started it hears of it.
            if (agents) controlExecutor.execute(() -> stopWaiting(chatId, true));
            return;
        }
        AssistantExtensions extensions = kit.extensions;
        if (extensions != null) extensions.stopped(chatId);
        List<Long> started;
        synchronized (g.started) {
            started = new java.util.ArrayList<>(g.started);
        }
        // First those that wait: one that ends would leave them its place.
        List<Long> waiting = new java.util.ArrayList<>();
        for (long agent : started) if (turns.halt(agent)) waiting.add(agent);
        started.removeAll(waiting);
        for (long agent : started) stop(agent);
        controlExecutor.execute(() -> {
            for (long agent : waiting) stopWaiting(agent, false);
            g.requests.cancel();
            try {
                end(g, AnswerEnd.STOPPED);
            } catch (RuntimeException | OutOfMemoryError e) {
                // As on an answer's own thread (abandon): this process is the home screen's, which goes on. The
                // chat is free again; the answer shows stopped and can be tried again. What waits starts, unless
                // the stopped one still waits in the store and would be begun again.
                Log.e(LOG_TAG, "The stopped answer could not be stored: " + e);
                clear(g);
                notifyMessage(g.chatId, g.live.messageId());
                notifyChats();
                if (!waitsStill(g)) drainWaiting();
            }
            AssistantAgentTurn turn = g.live.turn();
            if (turn == null) return;
            turn.end();
            // What it left running stops too. A program an earlier answer started runs on.
            AssistantTerminal shell = kit.terminal;
            if (shell != null && turn.leftRunning()) shell.interrupt(g.chatId);
        });
    }

    /** Stops the agent of chat {@code chatId} for who started it, who need not be told then. */
    @androidx.annotation.WorkerThread
    void stopAgent(long chatId) {
        if (turns.halt(chatId)) stopWaiting(chatId, false);
        else stop(chatId);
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
                turns.resume(chatId);
                // A chat that is no agent's may have a question waiting, passed over meanwhile.
                drainWaiting();
            });
        }
        notifyChats();
    }

    /** The answer chat {@code parent} is writing gave work to the agent of {@code chatId}, which stops with it. */
    void startedBy(long parent, long chatId) {
        Generation g = turns.in(parent);
        if (g != null) synchronized (g.started) {
            g.started.add(chatId);
        }
    }

    /** The coding agents that work in chats of their own; {@code most} of them at once. */
    void setLinks(@Nullable AgentLinks links, int most) {
        kit.links = links;
        turns.setMostAgents(most);
    }

    /**
     * The model has nothing more to do: while agents this answer started are at work, waits until it can be told how
     * one of them ended, which may have been while it wrote, or for the user to say something. An answer is done when
     * the work it gave away is.
     */
    private void awaitAgents(@NonNull Generation g) {
        while (!g.live.stopped() && working(g) > 0 && store.agentsWithNews(g.chatId).stream().allMatch(each -> atWork(each.chatId))) {
            if (!g.sent.isEmpty()) return;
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
        if (turns.works(chat)) return true;
        AssistantMessage last = OtherAgents.last(store, chat);
        return last != null && AssistantMessage.STATE_WAITING.equals(last.state);
    }

    /** How the agents that chat {@code chatId} started ended since it was told last, for its model; each told once. */
    @NonNull
    private List<JSONObject> agentNews(long chatId) {
        List<JSONObject> out = new java.util.ArrayList<>();
        if (kit.links == null) return out;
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

    private void run(Generation g) {
        long now = clock.getAsLong();
        if (g.other == null && kit.links != null) g.other = store.agentOf(g.chatId);
        String modelId = g.placed ? null : kit.modelId();
        boolean placed = turns.place(g, modelId);
        String state = placed ? AssistantMessage.STATE_STREAMING : AssistantMessage.STATE_WAITING;
        String serving = g.placed || g.other != null ? g.modelId : modelId;
        List<AgentImage> pictures = copies(g.chatId, g.files);
        if (pictures == null) {
            g.sent.end();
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
            AssistantExtensions extensions = kit.extensions;
            if (userId >= 0 && extensions != null && extensions.active()) store.setInputDue(userId);
            long answerId = userId < 0 ? -1L : store.appendMessage(g.chatId, AssistantMessage.ROLE_ASSISTANT, "", state, now);
            if (answerId < 0) {
                clear(g);
                // First: the chats' reload would otherwise drop the gone chat's page before the text came back.
                notifyRejected(g.chatId, g.userText, g.files);
                notifyChats();
                return;
            }
            g.live.storedAs(answerId);
            notifyMessage(g.chatId, userId);
        } else {
            long id = g.retryMessageId;
            AssistantMessage before = store.message(id);
            store.updateMessage(id, "", state, null, now);
            if (before != null && AssistantMissed.isCard(before.card)) store.setCard(id, null);
            store.setThinking(id, null, null);
            store.setJob(id, null);
            g.sent.askAgain(id);
            store.deleteAgentSteps(id);
            // What an agent has changed stays changed, and its Undo with it.
            SettingsCard card = kit.cards.get(id);
            if (g.onPhone || card == null || !card.isApplied()) kit.cards.remove(id);
            // Last: from here on a Stop ends it as it stands, and nothing is written over that.
            g.live.storedAs(id);
        }
        // A question is shown to the extensions when it is sent; a held one that still waits is not yet.
        if (!g.live.stopped() && (placed || g.userText != null) && !heard(g, serving)) return;
        if (!placed) placed = !turns.putOff(g);
        notifyChats();
        notifyMessage(g.chatId, g.live.messageId());
        if (!placed) {
            g.sent.end();
            // One may have become free meanwhile.
            drainWaiting();
            return;
        }
        end(g, g.live.stopped() ? AnswerEnd.STOPPED : answer(g, null));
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
        AssistantExtensions extensions = kit.extensions;
        AssistantAgent agent = kit.agent;
        // Only an agent's answer has extensions.
        if (extensions != null && agent != null && TaiCallerRequests.isRemoteModel(serving) && !kit.toolless(serving)) {
            AssistantExtensions.Input input = extensions.input(g.chatId, question.text, agent.knowledge(),
                agent.workingFolder(g.chatId), question.id, false, g.live::stopped);
            g.extensionsLoaded = input.loaded;
            if (input.handled) {
                g.live.drop();
                store.removeQuestion(question.id, g.live.messageId());
                for (AgentImage image : AgentImage.read(question.images)) {
                    //noinspection ResultOfMethodCallIgnored
                    new File(image.path).delete();
                }
                g.sent.end();
                clear(g);
                notifyHandled(g.chatId, question.text);
                notifyChats();
                extensions.handled(g.chatId, g.live.stopped());
                drainWaiting();
                return false;
            }
            // A Stop may have cut the hook short: it is shown again when it is sent again.
            if (g.live.stopped()) return true;
            if (!input.text.equals(question.text)) {
                store.rewriteQuestion(question.id, input.text);
                notifyMessage(g.chatId, question.id);
                notifyChats();
            }
        }
        store.clearInputDue(question.id);
        return true;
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
        AssistantAgent agent = kit.agent;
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
        AgentLinks links = kit.links;
        if (links != null) links.renew(agent);
    }

    /** A chat the user has with a coding agent themselves (ADR 0094): it is answered as those are that the Assistant gives work to. */
    @Override
    public long beginWith(@NonNull com.termux.app.assistant.link.CodingAgent kind, @Nullable String folder) {
        String works = folder == null ? null : folderAt(folder);
        if (kit.links == null || folder != null && works == null) return -1L;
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
        AssistantAgent agent = kit.agent;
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
        /** The question's picture files, to send with it again. */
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
        Generation g = turns.in(chatId);
        // An answer not yet stored holds its question too.
        if (g != null && (g.live.messageId() <= 0L || beforeId > g.live.messageId())) return -1L;
        File root = kit.images;
        long copy = store.copyChat(chatId, beforeId, clock.getAsLong(), made -> json -> copiedImages(json, root, String.valueOf(made)));
        if (copy < 0) return -1L;
        EarlierFiles files = kit.earlier;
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

    /** Copies of the pictures {@code json} names in the folder {@code name}: a chat keeps its own, so either can go. */
    @NonNull
    private static String copiedImages(@NonNull String json, @Nullable File root, @NonNull String name) {
        List<AgentImage> out = new java.util.ArrayList<>();
        for (AgentImage image : AgentImage.read(json)) {
            try {
                out.add(root == null ? image : AgentImage.copy(new File(image.path), new File(root, name)));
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

    /** What stands in the chat before the answer. */
    @NonNull
    private List<AssistantMessage> before(Generation g) {
        List<AssistantMessage> all = store.messages(g.chatId);
        for (int i = all.size() - 1; i >= 0; i--) if (all.get(i).id == g.live.messageId()) return all.subList(0, i);
        return all;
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
        AssistantAgent agent = kit.agent;
        return agent == null ? null : agent.knowledge();
    }

    /** Whether the chat's model is online and, as far as it is known, takes tools: a terminal can be shared with it. */
    boolean worksInTerminals() {
        String modelId = kit.modelId();
        return kit.terminal != null && TaiCallerRequests.isRemoteModel(modelId) && !kit.toolless(modelId);
    }

    /** Tells the listeners the tag's mood, if it was asked for. Logs only whether there was one, never the text. */
    private void deliverMood(Generation g, @NonNull MoodTag tag) {
        if (kit.moodLine(g.modelId) == null) return;
        if (tag.isEmpty()) {
            Log.d(LOG_TAG, "mood: no tag");
            return;
        }
        Log.d(LOG_TAG, "mood: tag ok");
        final long chatId = g.chatId;
        final long messageId = g.live.messageId();
        notifier.execute(() -> {
            for (Listener l : listeners) l.onMoodTag(chatId, messageId, tag);
        });
    }

    /**
     * Makes the answer to what stands before it, the way its model or agent takes. Each way only says how it came out; that
     * ends the answer in {@link #end}. {@code shown} is what the user's shared terminals show; null for not looked at.
     */
    @NonNull
    private AnswerEnd answer(Generation g, @Nullable String shown) {
        AgentLinks links = kit.links;
        List<AssistantMessage> stored = before(g);
        if (g.other != null && links != null) return new CodingAgentAnswer(kit, g, links, stored).make();
        boolean remote = TaiCallerRequests.isRemoteModel(g.modelId);
        boolean tells = kit.tells(remote);
        AssistantMissedSource notifications = kit.missed;
        AssistantAgent agent = kit.agent;
        boolean sumsUp = notifications != null && AssistantMissed.asks(SentHistory.asked(SentHistory.withoutCards(stored, tells)));
        boolean agentic = !sumsUp && remote && agent != null && !kit.toolless(g.modelId) && !stored.isEmpty();
        if (!agentic) g.sent.close();
        if (sumsUp) return new SummaryAnswer(kit, g, notifications).make();
        if (!agentic) return new GuidedAnswer(kit, g, stored, tells, shown).make();
        AssistantTerminal shell = kit.terminal;
        // Only while the page shows what is shared. A model that turns out to take no tools still gets it with this question.
        String shares = shell == null ? null : AssistantTerminalTools.shown(shell.shared(g.chatId), kit.window());
        AnswerEnd end = new AgentAnswer(kit, g, agent, stored, tells, () -> agentNews(g.chatId), () -> awaitAgents(g)).make();
        return end != null ? end : answer(g, shares);
    }

    /**
     * Ends the answer once: saves it in its final state and lets the next one start. One the user stopped is
     * stored as stopped whichever thread ends it, and whatever that thread was told.
     */
    private void end(Generation g, @NonNull AnswerEnd end) {
        StartedAgent other = g.other;
        boolean started = other != null && other.parent > 0L;
        String ended = g.live.end(end.state, end.code, () -> {
            // Before it counts as ended: whoever waits for that takes the news back.
            if (started && !g.quiet) store.setAgentNews(g.chatId, true);
        });
        if (ended == null) return;
        if (end.mood != null && AssistantMessage.STATE_COMPLETE.equals(ended)) deliverMood(g, end.mood);
        g.sent.end();
        clear(g);
        // One that ends while the chat that started it is at work is that chat's to hear of, and not the user's yet.
        if (!started || !isGenerating(other.parent)) notifier.execute(() -> {
            for (Listener l : listeners) l.onEnded(g.chatId, g.live.messageId(), ended);
        });
        notifyMessage(g.chatId, g.live.messageId());
        notifyChats();
        drainWaiting();
    }

    /** Its place is free, and its chat too. */
    private void clear(Generation g) {
        turns.end(g);
        AssistantAgent agent = kit.agent;
        if (agent != null && g.live.turn() != null) controlExecutor.execute(() -> {
            agent.trimOutputs(turns::works, clock.getAsLong());
            daily.accept(store.keepDays());
        });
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
