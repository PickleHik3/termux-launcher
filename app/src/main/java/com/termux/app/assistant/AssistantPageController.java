package com.termux.app.assistant;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;

import com.termux.launcherctl.LauncherToolRegistry;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingsRegistry;
import com.termux.R;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiFunctionModels;
import com.termux.ai.TaiRemoteProvider;
import com.termux.ai.TaiRemoteSettings;
import com.termux.app.notice.AppNotice;
import com.termux.app.notice.AppNoticeHostView;
import com.termux.ai.FirstUse;
import com.termux.app.settings.LauncherSettings;
import com.termux.app.page.Page;
import com.termux.app.page.PageDock;
import com.termux.app.page.PageHost;
import com.termux.terminal.TerminalSession;
import com.termux.app.ReducedMotion;
import com.termux.app.assistant.link.CodingAgent;
import com.termux.app.assistant.face.BotDirector;
import com.termux.app.assistant.face.FaceClock;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.termux.TaiPreferencesFragment;
import com.termux.app.fragments.settings.termux.TaiRemotePreferencesFragment;
import com.termux.app.launcher.notifications.LauncherNotificationAccess;
import com.termux.launcherctl.LauncherCtlNotificationListener;
import com.termux.app.assistant.mood.AppMoodEvents;
import com.termux.app.assistant.mood.MoodEngine;
import com.termux.app.assistant.mood.MoodRecipes;
import com.termux.app.assistant.mood.MoodTag;
import com.termux.app.fragments.settings.termux.CategorySortNow;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Runs the Assistant page: it draws the {@link Conversation}'s snapshot (the open chat, what is
 * sent and held, the Chats list) and passes the person's actions to it, and it runs the model
 * chip, notice and sheet, dictation, the bot and the screen. It listens only while the page is on
 * screen; an answer that kept going meanwhile is read again (its live text included) when the
 * page returns.
 */
final class AssistantPageController implements Conversation.Observer, AssistantModelStatus.Observer,
    AssistantChatView.Listener, AssistantComposer.Listener, AssistantThreadAdapter.Actions,
    AssistantChatsView.ImeListener, AssistantModelMenu.Host {

    static final String PREFS = com.termux.ai.AgentAnswers.PREFS;
    /** The microphone's permission was asked for before. */
    private static final String KEY_MIC_ASKED = "mic_asked";
    private static final int REQUEST_MIC = 0x4153;
    /** How long a delete can be undone: as long as its notice holds, and it may first wait for another to end. */
    private static final long UNDO_MS = AppNoticeHostView.HOLD_UNDO_MS + AppNoticeHostView.HOLD_LONG_MS;

    /** What the page's views offer the controller: the bot's director to draw, and the screen to dress for. */
    interface FaceViews {
        void bindBot(@NonNull BotDirector director);

        /** The page's screen changed: the composer and the chat dress for it. */
        void setScreen(@NonNull AssistantScreen.State state);
    }

    /** A clock for a host with no frame pipeline: the face never moves. */
    private static final FaceClock INERT_CLOCK = new FaceClock() {
        @Override public long nowMs() { return 0L; }
        @Override public void postFrame(Runnable r) { }
        @Override public void postDelayed(Runnable r, long delayMs) { }
        @Override public void cancel(Runnable r) { }
    };

    private final Context context;
    private final FaceClock faceClock;
    private final MoodEngine moodEngine = new MoodEngine(MoodEngine.PAGE_HALF_LIFE_SCALE);
    private final BotDirector bot;
    private final float[] moodDeltas = new float[MoodRecipes.CHEMICALS];
    private final FaceViews faceViews;
    /** The message whose answer is being watched for the bot (0 when none), and how much of its text was seen. */
    private long botRequestId;
    private int botLiveLength;
    /** The look for when that answer is there; null while its model has a mood of its own. */
    @Nullable private BotDirector.Bearing botEndLook;
    /** The answer whose done impulse the tag already applied. */
    private long moodDoneId;
    /** The facts the screen derives from, and Back's next step. */
    private final AssistantScreen screen = new AssistantScreen();
    /** The state the views were last dressed for, so a repeat reaches nobody. */
    @Nullable private AssistantScreen.State appliedScreen;
    private boolean faceTail;
    /** The launcher's settings registry, fetched once per page: render, Apply and Undo reuse it. */
    @Nullable private SettingsRegistry deviceRegistry;
    private final View page;
    private final PageHost host;
    /** What the page has of the Dock; null where it stands without one. */
    @Nullable private final PageDock dock;
    private final Page self;
    private final AssistantChatView chatView;
    private final AssistantChatsView chatsView;
    private final AssistantEngine engine;
    private final Conversation conversation;
    private final AssistantModelStatus status;
    private final AssistantDictation dictation;
    private final AssistantContextWindow window;
    private final AssistantOffersController offers;
    private final AssistantTerminalStage stage;
    private final AssistantAway away;
    /** One card stands over the page at a time. */
    private final AssistantPopupCard popup;
    private final AssistantSharePicker sharePicker;
    private final AssistantMissedSource notifications;
    private final AssistantMissedOffer missedOffer;
    private final AssistantAppIcons appIcons;
    private final AssistantChatMeter meter;
    private final AssistantAttachments attachments;
    private final AssistantAttachCard attachCard;
    private final AssistantFolderCard folderCard;
    private final AssistantChatsCard chatsCard;
    private final AssistantChatActions chatActions;
    private final AssistantProjectAsk projectAsk;
    /** The user's home. */
    private final java.io.File home;
    /** The files the next question goes with. */
    @NonNull private List<java.io.File> attached = java.util.Collections.emptyList();
    /** The answer whose summary needs something the user went to allow; 0 for none. */
    private long allowsFor;
    /** The page as last drawn had a command waiting for the user's word. */
    private boolean askedBefore;
    /** The newest chats, as last read. */
    @NonNull private List<AssistantChat> recent = java.util.Collections.emptyList();
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "assistant-page");
        t.setDaemon(true);
        return t;
    });
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, AssistantModelPresenter.Failure> failures = new HashMap<>();
    private final Set<String> userCancelled = new HashSet<>();
    private AssistantUi.Palette palette;

    private boolean shown;
    private boolean renderScheduled;
    private boolean forceFollow;
    @Nullable private AssistantModelStatus.Snapshot snapshot;
    @Nullable private AssistantNoticeView.Content composerNotice;
    private boolean micRequestPending;
    private final AssistantModelMenu modelMenu;
    private final OtherAgentSettings agentSettings;
    private final AgentAccounts accounts;
    private final AgentModelLists agentModels;
    private final UsedModels usedModels;
    /** The coding agents that are installed, as they were found last; none while they are switched off. */
    @NonNull private List<CodingAgent> agentsHere = java.util.Collections.emptyList();
    /** What the online service last said it has, and the address of that. */
    @Nullable private List<String> onlineModels;
    @NonNull private String onlineModelsOf = "";
    /** What the notice of the last delete offers; null when that is over. */
    @Nullable private Runnable undoDelete;
    private long deletedId;
    private final Runnable commitDelete = this::commitDelete;

    private final Runnable renderRunnable = () -> {
        renderScheduled = false;
        render();
    };

    AssistantPageController(@NonNull Context context, @NonNull View page, @NonNull PageHost host,
                            @NonNull Page self, @NonNull AssistantChatView chatView,
                            @NonNull AssistantChatsView chatsView, @NonNull AssistantUi.Palette palette,
                            @NonNull FaceViews faceViews, @Nullable FaceClock faceClock) {
        this(context, page, host, self, chatView, chatsView, palette, faceViews, faceClock, null);
    }

    /** {@code conversation} null builds the page's own, over the app's engine and chat store. */
    AssistantPageController(@NonNull Context context, @NonNull View page, @NonNull PageHost host,
                            @NonNull Page self, @NonNull AssistantChatView chatView,
                            @NonNull AssistantChatsView chatsView, @NonNull AssistantUi.Palette palette,
                            @NonNull FaceViews faceViews, @Nullable FaceClock faceClock,
                            @Nullable Conversation conversation) {
        this.context = context;
        this.faceViews = faceViews;
        this.faceClock = faceClock == null ? INERT_CLOCK : faceClock;
        bot = new BotDirector(this.faceClock, new java.util.Random(), moodEngine);
        bot.setReducedMotion(ReducedMotion.isEnabled(context));
        // Read again each time the page is shown, so motion turned off while it sat away holds.
        bot.setReducedMotionSource(() -> ReducedMotion.isEnabled(context));
        faceViews.bindBot(bot);
        this.page = page;
        this.host = host;
        dock = host.dock();
        this.self = self;
        this.chatView = chatView;
        this.chatsView = chatsView;
        this.palette = palette;
        Context app = context.getApplicationContext();
        engine = AssistantEngine.getInstance(app);
        status = AssistantModelStatus.getInstance(app);
        dictation = new AssistantDictation(app);
        window = new AssistantContextWindow(app);
        this.conversation = conversation != null ? conversation
            : new Conversation(AssistantChatStore.getInstance(app), engine, Conversation.memoryIn(prefs()),
                window::servingWindowTokens, io, main::post, System::currentTimeMillis);
        this.conversation.setObserver(this);
        agentSettings = new OtherAgentSettings(app);
        accounts = AgentAccounts.getInstance(app);
        agentModels = AgentModelLists.getInstance(app);
        usedModels = new UsedModels(app);
        offers = new AssistantOffersController(app, chatView.composer()::setOffer, prefs(), io, new AssistantOffersController.Host() {
            @Override public void sortNow() { CategorySortNow.start(context); }
            @Override public void say(@NonNull String message) { AppNotice.show(context, message); }
        });
        AssistantTerminalWindow terminal = new AssistantTerminalWindow(context);
        stage = new AssistantTerminalStage(terminal, bot, AssistantShells.shared(), (x, y, out) -> chatView.face().lookTo(terminal, x, y, out),
            this::scheduleRender);
        chatView.setTerminal(terminal);
        terminal.setActions(this::openTerminal, stage::dismiss);
        away = new AssistantAway(context, engine, AssistantShells.shared(), this.faceClock, new AssistantAway.Host() {
            @Override public android.view.ViewGroup layer() {
                return com.termux.app.window.WindowLayers.host(page.getRootView()::findViewById, com.termux.app.window.WindowLayer.CHROME);
            }

            @Override public void stop(long chatId) { stopChat(chatId); }

            @Override public void open(long chatId) {
                showChat(chatId);
                AssistantShells.shared().openPage();
            }
        });
        popup = new AssistantPopupCard(page);
        sharePicker = new AssistantSharePicker(popup);
        modelMenu = new AssistantModelMenu(popup, this);
        notifications = new AssistantMissedSource(app);
        missedOffer = new AssistantMissedOffer(notifications, io, this::offerSummary);
        appIcons = new AssistantAppIcons(AssistantUi.dp(context, AssistantThreadAdapter.APP_ICON_DP), io);
        home = new java.io.File(com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH);
        attachments = new AssistantAttachments(context, AssistantUi.dp(context, AssistantAttachments.Strip.SIDE_DP), io);
        attachments.listen(activityOf(context), this::take);
        attachCard = new AssistantAttachCard(popup, new Attaches());
        folderCard = new AssistantFolderCard(popup, home, new Folders());
        chatsCard = new AssistantChatsCard(popup, new NewestChats());
        chatActions = new AssistantChatActions(context, popup, engine, new Chats());
        projectAsk = new AssistantProjectAsk(context, engine::knowledge, home, AssistantPageController.this::away, this::updateNotice);
        meter = new AssistantChatMeter(new AssistantChatMeter.Source() {
            @Override public com.termux.app.assistant.usage.ContextUsage context(long chatId) { return engine.contextUsage(chatId); }
            @NonNull @Override public com.termux.app.assistant.usage.UsageTotals spent(long chatId) { return engine.usage().ofChat(chatId); }
        }, AssistantPageController::askService, main::post, this::onMeter);
        chatView.setListener(this);
        chatView.setEachFrame(popup::follow);
        chatView.composer().setListener(this);
        chatsView.setListener(this);
        chatsView.setVisibility(View.GONE);
    }

    void applyPalette(@NonNull AssistantUi.Palette p) {
        palette = p;
        chatView.applyPalette(p);
        chatsView.applyPalette(p);
    }

    // ---------------------------------------------------------------------- lifecycle

    void onShown() {
        if (shown) return;
        shown = true;
        arrives = true;
        stopFaceTail();
        away.end();
        AssistantStatus.shared().setOnPage(true);
        AssistantInbox.shared().addListener(inbox);
        engine.addListener(engineListener);
        // Watched while away for a held question: taken again, so the state is told afresh and
        // a download that ended meanwhile is noted against the last state the page drew.
        status.removeObserver(this);
        status.addObserver(this);
        updateFace();
        stage.onShown();
        AssistantShells.shared().setSharedChanged(this::scheduleRender);
        // Settings may have changed what was said of the folder; one the chat has only now is looked at below.
        projectAsk.look();
        conversation.attach();
        // They may have been switched off, or installed, meanwhile.
        conversation.setNext(agentSettings.picked());
        lookForAgents();
        accounts.setObserver(this::onAccounts);
        agentModels.setObserver(this::onAgentModels);
        StartedAgent answers = conversation.snapshot().agent;
        if (answers != null) accounts.look(answers.kind);
        render();
        // What was counted while nobody looked was not read.
        meter.stale(conversation.openChatId());
        offers.onShown();
        missedOffer.onShown();
        sumUpOnceAllowed();
    }

    @NonNull
    private SettingsRegistry registry() {
        SettingsRegistry r = deviceRegistry;
        if (r == null) {
            r = AssistantEngine.deviceRegistry(context.getApplicationContext());
            deviceRegistry = r;
        }
        return r;
    }

    void onHidden() {
        if (!shown) return;
        shown = false;
        AssistantStatus.shared().setOnPage(false);
        AssistantInbox.shared().removeListener(inbox);
        AssistantInbox.shared().setOnPage(0L);
        stage.onHidden();
        // Who comes back finds the whole Dock.
        chatView.setReading(false);
        AssistantShells.shared().setSharedChanged(null);
        offers.onHidden();
        accounts.setObserver(null);
        agentModels.setObserver(null);
        engine.removeListener(engineListener);
        screen.setDictating(false);
        updateFace();
        if (conversation.isGeneratingHere()) startFaceTail();
        if (conversation.isGenerating()) away.start();
        engine.releaseSettingsLookup();
        AssistantCards.shared().clear();
        // A question held for a model on its way (downloading, loading) is sent when it is ready,
        // shown or not; otherwise the page stops watching the model.
        if (!watchesModelAway(conversation.awaitingModel(), snapshot)) status.removeObserver(this);
        if (dictation.isActive()) dictation.cancel();
        popup.dismiss();
        missedOffer.onHidden();
        appIcons.clear();
        conversation.detach();
    }

    /** The page is gone from the wall: no frame, no idle timer, no listener survives. */
    void releaseFace() {
        status.removeObserver(this);
        stopFaceTail();
        away.end();
        attachments.release();
        bot.release();
    }

    @NonNull BotDirector botForTest() {
        return bot;
    }

    @NonNull MoodEngine moodEngineForTest() {
        return moodEngine;
    }

    /** The window regained focus: a permission dialog this page raised may have been answered. */
    void onWindowFocusGained() {
        sumUpOnceAllowed();
        if (!micRequestPending) return;
        micRequestPending = false;
        composerNotice = null;
        if (dictation.hasPermission()) onMic();
        else showMicNotice();
    }

    private SharedPreferences prefs() {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------------------ loading

    @Override
    public void onRecent(@NonNull List<AssistantChat> latest) {
        recent = latest;
    }

    @NonNull
    private String says(@NonNull Conversation.Work work) {
        return context.getString(work == Conversation.Work.ASKS ? R.string.assistant_chat_asks : R.string.assistant_chat_works);
    }

    @NonNull
    private String whenLabel(long updatedMs, long now) {
        TimeZone zone = TimeZone.getDefault();
        switch (AssistantChatGroups.groupOf(updatedMs, now, zone)) {
            case TODAY: return context.getString(R.string.assistant_group_today);
            case YESTERDAY: return context.getString(R.string.assistant_group_yesterday);
            case WEEK: return new SimpleDateFormat("EEEE", Locale.getDefault()).format(new Date(updatedMs));
            default: return new SimpleDateFormat(sameYear(updatedMs, now) ? "d MMM" : "d MMM yyyy", Locale.getDefault()).format(new Date(updatedMs));
        }
    }

    /** The days' names as of {@link #namedOn}: a chat asks for each of its questions, at every word of an answer. */
    private final java.util.Map<Long, String> dayNames = new java.util.HashMap<>();
    private long namedOn = -1L;

    @NonNull
    private String dayName(long ms, long now) {
        long today = dayOf(now);
        if (today != namedOn) dayNames.clear();
        namedOn = today;
        return dayNames.computeIfAbsent(dayOf(ms), day -> whenLabel(ms, now));
    }

    private static long dayOf(long ms) {
        return Math.floorDiv(ms + TimeZone.getDefault().getOffset(ms), 86_400_000L);
    }

    private static boolean sameYear(long a, long b) {
        java.util.Calendar one = java.util.Calendar.getInstance(), two = java.util.Calendar.getInstance();
        one.setTimeInMillis(a);
        two.setTimeInMillis(b);
        return one.get(java.util.Calendar.YEAR) == two.get(java.util.Calendar.YEAR);
    }

    // ------------------------------------------------------------------------ render

    private void scheduleRender() {
        if (renderScheduled) return;
        renderScheduled = true;
        page.postOnAnimation(renderRunnable);
    }

    /** The ended answers whose work stays open, and the cards the user opened or folded; not saved, so a chat opens with each folded. */
    private final java.util.Set<Long> unfolded = new java.util.HashSet<>();
    private final java.util.Map<String, Boolean> opened = new java.util.HashMap<>();
    /** The answer that was being written at the last render, 0 for none, and the chat that was open then. */
    private long written, writtenIn;
    /** The page just came: what it asks stood there already. */
    private boolean arrives;
    /** The questions that were felt, or stood there already: going from one chat to another and back is no news. */
    private final java.util.Set<String> ticked = new java.util.HashSet<>();
    /** The chat whose rows are shown. */
    private long rowsOf;
    /** The thread is not to go to its end: rows come under one that was tapped. */
    private boolean staysPut;

    private void render() {
        Conversation.Snapshot snap = conversation.snapshot();
        tellInbox();
        // How it ended is being read: drawn now, the answer would lose its last words and stand as stopped for a moment.
        if (snap.ending) return;
        AssistantRows.Context rc = new AssistantRows.Context();
        rc.generatingId = snap.generatingId;
        rc.liveText = snap.liveText;
        rc.liveThinking = snap.liveThinking;
        rc.sending = snap.pending;
        rc.queued = snap.queued;
        rc.steered = snap.steered;
        AssistantCards cards = AssistantCards.shared();
        cards.adopt(snap.messages);
        if (cards.anyApplied()) cards.refreshAll(registry());
        rc.cards = cards.all();
        AssistantModelStatus.Snapshot model = snapshot;
        rc.offerE2b = snap.agent == null && model != null && model.gemmaE2b.state.kind != AssistantModelStatus.Kind.NOT_DOWNLOADED
            && model.gemmaE2b.state.kind != AssistantModelStatus.Kind.DOWNLOADING
            && !AssistantModelStatus.sameModel(model.defaultModel.modelId, AssistantModelStatus.MODEL_E2B);
        // The terminal first: it has its place among the rows.
        stage.render(snap.chatId, snap.generatingHere ? snap.generatingId : 0L, snap.job);
        rc.job = snap.job;
        rc.missed = snap.missed;
        rc.waits = snap.waits;
        rc.waitsTitle = snap.waitsTitle;
        rc.terminalTakes = stage.takes();
        rc.terminalShows = stage.canShow(snap.generatingId);
        rc.terminalAt = stage.at();
        rc.terminalOpens = AssistantShells.shared().shellOf(snap.chatId) != null;
        rc.stillThere = (pane, name) -> AssistantShells.shared().stillThere(snap.chatId, pane, name);
        rc.modelName = snap.agent != null ? snap.agent.kind.title : model == null ? "" : modelName(model.defaultModel.modelId, false);
        rc.work = snap.work;
        long now = System.currentTimeMillis();
        rc.day = ms -> dayName(ms, now);
        rc.today = dayName(now, now);
        boolean follow = !staysPut && (forceFollow || chatView.followsEnd());
        // What they read further up while it wrote does not fold away under their eyes.
        if (written != 0L && writtenIn == snap.chatId && written != snap.generatingId && !follow && !staysPut) unfolded.add(written);
        // The last count of an answer can come before its end is stored.
        if (written != 0L && writtenIn == snap.chatId && written != snap.generatingId) meter.stale(snap.chatId);
        written = snap.generatingId;
        writtenIn = snap.chatId;
        rc.unfolded = unfolded;
        rc.opened = opened;
        answerNotice = answerNotice(snap, rc.offerE2b);
        rc.thoughts = chatView.openThoughts();
        rowsLeaveOut = rc.saidInField = saidInField();
        List<AssistantRows.Row> rows = AssistantRows.build(snap.messages, snap.cutIndex, rc);
        boolean goes = forceFollow;
        forceFollow = false;
        if (snap.chatId != rowsOf) {
            // A new chat has no number (below 0) until its first question is kept: that is the same chat still.
            if (rowsOf > 0L && snap.chatId > 0L) chatView.startOver();
            rowsOf = snap.chatId;
        }
        chatView.submit(rows);
        stage.onDrawn();
        chatView.showEmpty(rows.isEmpty());
        screen.setThreadEmpty(rows.isEmpty());
        updateScreen();
        if (follow) chatView.followEnd(goes);
        else chatView.updateJump();
        // An agent that waits for a place can be stopped before it has one.
        chatView.composer().setGenerating(snap.generatingHere || snap.agent != null && snap.waits != null);
        if (!snap.beginning) chatView.composer().setSending(false);
        chatView.composer().setWork(answerWork(snap));
        meter.show(snap.chatId, model == null ? null : model.defaultModel.modelId);
        renderShares();
        renderExtras(snap);
        // An agent asks about its project's files itself.
        projectAsk.folder(snap.agent == null ? snap.folder : null);
        AssistantJob.Step asked = snap.generatingHere && snap.job != null && snap.job.asks() ? snap.job.last() : null;
        chatView.composer().setQuestion(asked == null ? null
            : new AssistantAskView.Question(snap.generatingId, snap.job.steps.size(), asked, rc.modelName,
                snap.agent == null ? null : StartedAgent.title(snap.agent.kind, snap.agent.name)));
        if (asked != null) {
            chatView.setAsked(snap.generatingId);
            String question = snap.generatingId + "." + snap.job.steps.size();
            // Felt once, by who has the page before them.
            if (ticked.add(question) && shown && !arrives && page.hasWindowFocus()) page.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
        }
        arrives = false;
        makeRoomToAnswer(snap);
        updateChip();
        updateNotice();
        updateFace(snap);
        // An answer the store still calls streaming that nobody is writing: read it as the store has it.
        if (!renderScheduled) conversation.rereadStale(snap);
    }

    /** A command waits for the user's word: with nothing being typed the keyboard goes, which would cover the buttons. */
    private void makeRoomToAnswer(@NonNull Conversation.Snapshot snap) {
        boolean asks = snap.generatingHere && snap.job != null && snap.job.asks();
        if (asks && !askedBefore && screen.fieldFocused() && chatView.composer().text().isEmpty()) {
            hideKeyboard();
            // Also one that was up before the field was tapped.
            host.lowerKeyboard();
        }
        askedBefore = asks;
    }

    // --------------------------------------------------------------------- notifications

    /** The empty chat offers to sum up what came, while a model can and an online one was not told no. */
    private void offerSummary() {
        AssistantMissed.Picked fresh = missedOffer.fresh();
        AssistantModelStatus.Kind kind = snapshot == null ? AssistantModelStatus.Kind.NONE : snapshot.defaultModel.state.kind;
        boolean online = kind == AssistantModelStatus.Kind.REMOTE_READY;
        boolean answers = conversation.snapshot().agent != null ? false : online ? !Boolean.FALSE.equals(notifications.sends()) : kind == AssistantModelStatus.Kind.READY
            || kind == AssistantModelStatus.Kind.LOADING || kind == AssistantModelStatus.Kind.DOWNLOADED;
        chatView.setMissed(fresh == null || !answers ? "" : notifications.saysCount(fresh.count),
            fresh == null || !answers ? "" : context.getString(R.string.assistant_missed_since,
                android.text.format.DateFormat.getTimeFormat(context).format(new java.util.Date(fresh.oldestMs))));
    }

    @Override
    public void onSumUp() {
        forceFollow = true;
        conversation.send(context.getString(R.string.assistant_missed_question));
    }

    @Override
    public void onReads(boolean on) {
        // Moved with two fingers by who hears the page, the rows would be gone for the next touch.
        if (dock != null) dock.fold(on && !touchExplored());
    }

    private boolean touchExplored() {
        android.view.accessibility.AccessibilityManager spoken =
            (android.view.accessibility.AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
        return spoken != null && spoken.isTouchExplorationEnabled();
    }

    @Override
    public void onQuestions(@NonNull View at) {
        String title = context.getString(R.string.assistant_questions);
        AssistantCardList list = new AssistantCardList(context, palette).title(title);
        for (java.util.Map.Entry<String, String> each : chatView.questions().entrySet()) {
            list.words(each.getValue(), () -> {
                popup.dismiss();
                chatView.goTo(each.getKey());
            });
        }
        popup.show(list.view, AssistantPopupCard.Anchor.of(at), QUESTIONS_DP, title, palette, null);
    }
    private static final float QUESTIONS_DP = 300f;

    private void sendNotifications(long messageId, boolean sends) {
        notifications.setSends(sends);
        offerSummary();
        retry(messageId);
    }

    @Override
    public void allowNotifications(long messageId, @NonNull AssistantMissed.Kind missing) {
        allowsFor = messageId;
        boolean access = missing == AssistantMissed.Kind.NO_ACCESS;
        try {
            open(access ? LauncherNotificationAccess.detailSettingsIntent(context)
                : SettingsActivity.createFragmentIntent(context, TaiRemotePreferencesFragment.class, R.string.tai_remote_screen_title));
        } catch (RuntimeException e) {
            // Android 9 and 10 know only the list of every app.
            if (access) open(LauncherNotificationAccess.listSettingsIntent());
        }
    }

    private void open(@NonNull Intent intent) {
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    /** Back from allowing it, the summary that asked for it is written. */
    private void sumUpOnceAllowed() {
        AssistantMessage waits = allowsFor == 0L ? null : conversation.snapshot().find(allowsFor);
        AssistantMissed missed = waits == null ? null : waits.missed();
        if (missed == null) return;
        boolean allowed = missed.kind == AssistantMissed.Kind.NO_ACCESS ? notifications.access()
            : missed.kind == AssistantMissed.Kind.KEPT && Boolean.TRUE.equals(notifications.sends());
        if (!allowed) return;
        allowsFor = 0L;
        retry(waits.id);
    }

    @Override
    public void openNotification(@NonNull AssistantMissed.App app) {
        io.execute(() -> {
            if (LauncherCtlNotificationListener.openNotification(app.key)) return;
            // It is gone from the shade: its app, then.
            Intent launch = context.getPackageManager().getLaunchIntentForPackage(app.packageName);
            if (launch != null) main.post(() -> {
                try {
                    open(launch);
                } catch (RuntimeException ignored) {
                }
            });
        });
    }

    @Override
    public void showIcon(@NonNull android.widget.ImageView view, @NonNull String packageName) {
        appIcons.show(view, packageName);
    }

    // ----------------------------------------------------------------- the user's terminals

    /** The chat terminals are shared with; the one to come has none yet. */
    private long sharingChat() {
        long id = conversation.openChatId();
        return id > 0 ? id : AssistantShells.NEW_CHAT;
    }

    private void renderShares() {
        chatView.composer().setShares(takesFiles(), AssistantShells.shared().sharedWith(sharingChat()));
    }

    @Override
    public void onAdd(@NonNull View at) {
        attachCard.show(context, onField(at), palette);
    }

    private void renderExtras(@NonNull Conversation.Snapshot snap) {
        String own = ownFolder(snap), folder = snap.folder != null ? snap.folder : own;
        // An agent keeps its folder once it has begun.
        chatView.composer().setExtras(snap.sandbox, folder.isEmpty() ? "" : AssistantFolderCard.shown(folder, home),
            snap.agent == null || snap.chatId <= 0L, attached);
    }

    /** Where the chat works with no folder of the user's; "" until a new chat's number is known. */
    @NonNull
    private String ownFolder(@NonNull Conversation.Snapshot snap) {
        return snap.ownId > 0L ? AssistantAgent.folder(home, snap.ownId).getPath() : "";
    }

    @Override
    public void onFolder(@NonNull View at) {
        if (conversation.isGeneratingHere()) onFolderRefused();
        else folderCard.show(context, onField(at), palette);
    }

    /** The search in an open card, while it is typed into; null else. */
    @Nullable
    android.widget.EditText cardField() {
        android.widget.EditText its = folderCard.typing();
        return its != null ? its : modelMenu.typing();
    }

    /** What the folder card asks of the page. */
    private final class Folders implements AssistantFolderCard.Host {
        @Nullable @Override public String folder() { return conversation.snapshot().folder; }
        @NonNull @Override public String ownFolder() { return AssistantPageController.this.ownFolder(conversation.snapshot()); }
        @NonNull @Override public List<String> usedFolders() { return engine.folders(); }
        @NonNull @Override public List<OpenTerminal> terminals() { return AssistantShells.shared().toShare(sharingChat()); }
        @Override public void setFolder(@Nullable String path) { conversation.setFolder(path); }
        @Override public void searches(boolean focused) { typingFocusChanged(focused); }
        @Override public boolean onKeyboard(float rawX, float rawY) { return host.onKeyboard(rawX, rawY); }
        @Override public void away(@NonNull Runnable work, @NonNull Runnable then) { AssistantPageController.this.away(work, then); }
    }

    private void attach(@NonNull List<java.io.File> more) {
        if (more.isEmpty()) return;
        List<java.io.File> all = new ArrayList<>(attached);
        all.addAll(more);
        attached = all;
        renderExtras(conversation.snapshot());
    }

    /** Copies of {@code files} go to the field, as many as one message takes. */
    private void take(@NonNull List<android.net.Uri> files) {
        int room = Math.max(0, AssistantAttachments.MOST - attached.size());
        if (files.size() > room) onlySoMany();
        if (room > 0 && !files.isEmpty()) attachments.take(files.subList(0, Math.min(room, files.size())), new Picked());
    }

    /** What another app shared begins a new chat, unsent: in its field, after what was written there already. */
    void share(@NonNull AssistantEntry.Shared shared) {
        if (screen.chatsOpen()) closeChats();
        leaveChat();
        conversation.newChat();
        String written = chatView.composer().text().trim();
        if (!shared.text.isEmpty()) chatView.composer().setText(written.isEmpty() ? shared.text : written + "\n" + shared.text);
        take(shared.files);
    }

    private void onlySoMany() {
        AppNotice.show(context, context.getString(R.string.assistant_files_most, AssistantAttachments.MOST));
    }

    private final class Picked implements AssistantAttachments.Listener {
        @Override public void onPicked(@NonNull List<java.io.File> files) {
            attach(files);
        }

        @Override public void onTaken(@NonNull java.io.File file, boolean read) {
            int at = attached.indexOf(file);
            if (read || at < 0) return;
            onFileOff(at);
            AppNotice.show(context, context.getString(R.string.assistant_files_failed));
        }
    }

    @Override
    public void onFileOff(int index) {
        if (index >= attached.size()) return;
        List<java.io.File> left = new ArrayList<>(attached);
        left.remove(index);
        attached = left;
        renderExtras(conversation.snapshot());
    }

    @Override
    public void onSandboxOff() {
        conversation.setSandbox(false);
    }

    /** What the user showed the chat is not in the sandbox: they get it back. */
    private void enterSandbox() {
        for (OpenTerminal each : AssistantShells.shared().sharedWith(sharingChat())) {
            engine.takenBack(sharingChat(), AssistantShells.shared().unshare(sharingChat(), each.shell));
        }
        renderShares();
        conversation.setSandbox(true);
    }

    @Override
    public void onFolderRefused() {
        AppNotice.show(context, context.getString(conversation.isGeneratingHere() ? R.string.assistant_chat_busy : R.string.assistant_folder_refused));
    }

    @Override
    public void showPicture(@NonNull android.widget.ImageView view, @NonNull String path) {
        attachments.show(view, path);
    }

    @Nullable
    private static androidx.activity.ComponentActivity activityOf(@NonNull Context context) {
        for (Context c = context; c instanceof android.content.ContextWrapper; c = ((android.content.ContextWrapper) c).getBaseContext()) {
            if (c instanceof androidx.activity.ComponentActivity) return (androidx.activity.ComponentActivity) c;
        }
        return null;
    }

    /** {@code work} off the main thread, then {@code then} on it. */
    private void away(@NonNull Runnable work, @NonNull Runnable then) {
        askService(() -> {
            work.run();
            main.post(then);
        });
    }

    @NonNull
    private String modelInUse() {
        return snapshot == null ? "" : modelName(snapshot.defaultModel.modelId, false);
    }

    /** Whether who answers can open files: a coding agent, or a model with tools. */
    private boolean takesFiles() {
        return conversation.snapshot().agent != null || engine.worksInTerminals();
    }

    /** What the Attach card asks of the page. */
    private final class Attaches implements AssistantAttachCard.Host {
        @NonNull @Override public AssistantAttachCard.Answers answers() {
            return conversation.snapshot().agent != null ? AssistantAttachCard.Answers.CODING_AGENT
                : engine.worksInTerminals() ? AssistantAttachCard.Answers.ASSISTANT : AssistantAttachCard.Answers.PLAIN_MODEL;
        }
        @Override public void chooseModel(@NonNull AssistantPopupCard.Anchor at) {
            popup.dismiss();
            openModelMenu(at);
        }
        @Override public void addTerminal(@NonNull AssistantPopupCard.Anchor at) { shareTerminal(at); }
        @Override public void addFile() {
            if (attached.size() >= AssistantAttachments.MOST) onlySoMany();
            else if (!attachments.pick()) AppNotice.show(context, context.getString(R.string.assistant_files_failed));
        }
        @Override public boolean isAnswering() { return conversation.isGeneratingHere(); }
        @Nullable @Override public AssistantAttachCard.Box sandbox() {
            AssistantSandbox sandbox = new AssistantSandbox(context);
            boolean in = conversation.snapshot().sandbox;
            if (!in && !sandbox.isOn()) return null;
            // Switched off, all there is to do is take the chat out.
            if (!sandbox.isOn()) return AssistantAttachCard.Box.IN;
            return sandbox.isBeingSetUp() ? in ? AssistantAttachCard.Box.IN_COMING : AssistantAttachCard.Box.OUT_COMING
                : sandbox.isReady() ? in ? AssistantAttachCard.Box.IN : AssistantAttachCard.Box.OUT
                : in ? AssistantAttachCard.Box.IN_MISSING : AssistantAttachCard.Box.OUT_MISSING;
        }
        @Override public void setSandbox(boolean in) {
            if (in) enterSandbox();
            else conversation.setSandbox(false);
        }
        @Override public void setUpSandbox() {
            if (!conversation.snapshot().sandbox) enterSandbox();
            AssistantSandbox sandbox = new AssistantSandbox(context);
            com.termux.app.install.InstallRun run = com.termux.app.install.InstallRun.get(context);
            if (!sandbox.isBeingSetUp()) run.start(sandbox.job());
            context.startActivity(com.termux.app.install.InstallScreen.intent(context));
        }
    }

    /** What the cards at a message ask of the page. */
    private final class Chats implements AssistantChatActions.Host {
        @Override public long openChat() { return conversation.openChatId(); }
        @Override public boolean isAgents() { return conversation.snapshot().agent != null; }
        @Override public boolean isHeldWithAgent() {
            StartedAgent agent = conversation.snapshot().agent;
            return agent != null && agent.usersOwn();
        }
        @NonNull @Override public AssistantUi.Palette palette() { return palette; }
        @Override public void copy(@NonNull String text) { AssistantPageController.this.copy(text); }
        @Override public void share(@NonNull String text) { AssistantPageController.this.share(text); }
        @Override public void retry(long messageId) { AssistantPageController.this.retry(messageId); }
        @Override public void askAbout(@NonNull String words) { AssistantPageController.this.askAbout(words); }
        @Override public void toggleThoughts(long messageId) { AssistantPageController.this.toggleThoughts(messageId); }
        @Override public void open(long chatId) { AssistantPageController.this.openChat(chatId); }
        @Override public void openNew() {
            Conversation.Snapshot now = conversation.snapshot();
            leaveChat();
            conversation.newChat();
            conversation.setFolder(now.folder);
            conversation.setSandbox(now.sandbox);
        }
        @Override public void ask(@NonNull AssistantEngine.GoneBack question) {
            backToField(question.question);
            attach(question.images);
        }
        @Override public void away(@NonNull Runnable work, @NonNull Runnable then) { AssistantPageController.this.away(work, then); }
    }

    @Override
    public void onHeld(@NonNull View at, long messageId, @NonNull String text) {
        chatActions.onMessage(at, messageId, text);
    }

    @Override
    public void onAnswer(@NonNull AssistantThreadAdapter.Held held) {
        chatActions.onAnswer(held);
    }

    @Override
    public void askAbout(@NonNull String words) {
        chatView.composer().quote(AssistantChatActions.quoted(words));
    }

    @Override
    public void toggleThoughts(long messageId) {
        staysPut = true;
        chatView.toggleThoughts(messageId, opened, this::render);
        staysPut = false;
    }

    /** The answer being written has no row for them before its first word: they come at the chat's end, which is where they are read. */
    @Override
    public void onThoughts() {
        long id = conversation.snapshot().generatingId;
        if (id != 0L) toggleThoughts(id);
    }

    private void shareTerminal(@NonNull AssistantPopupCard.Anchor at) {
        AssistantModelStatus.Snapshot model = snapshot;
        sharePicker.show(AssistantShells.shared().toShare(sharingChat()),
            model == null ? "" : modelName(model.defaultModel.modelId, false), context, at, palette, terminal -> {
                AssistantShells.shared().share(sharingChat(), terminal);
                renderShares();
            });
    }

    @Override
    public void onUnshare(int index) {
        List<OpenTerminal> shared = AssistantShells.shared().sharedWith(sharingChat());
        if (index < shared.size()) engine.takenBack(sharingChat(), AssistantShells.shared().unshare(sharingChat(), shared.get(index).shell));
        renderShares();
    }

    /** What the empty field says of the answer being written: the step of its checklist, that it asks, or how it begins. */
    @Nullable
    private AssistantComposer.Work answerWork(@NonNull Conversation.Snapshot snap) {
        if (snap.generatingId == 0L) return null;
        AssistantJob.Step step = snap.job == null ? null : snap.job.plan();
        String plan = step == null || step.command.trim().isEmpty() ? null : step.command.trim();
        String[] at = plan == null ? new String[0] : AssistantPlanView.at(plan);
        boolean asks = snap.job != null && snap.job.asks();
        // The field asks for their own words then.
        if (asks && snap.job.last().kind == AssistantJob.Kind.CHOICE) return new AssistantComposer.Work("", "", plan, false, 0L);
        return new AssistantComposer.Work(at.length == 0 ? "" : context.getString(R.string.assistant_work_step, at[0], at[1]),
            asks ? context.getString(R.string.assistant_work_asks) : plan != null ? AssistantPlanView.name(plan) : answerStatus(snap),
            plan, !snap.liveThinking.trim().isEmpty(), asks ? 0L : snap.startedMs);
    }

    /** What an answer is at until it has a word or a step: its model loads, or it waits or thinks. */
    @NonNull
    private String answerStatus(@NonNull Conversation.Snapshot snap) {
        AssistantModelStatus.Snapshot model = snapshot;
        AssistantModelStatus.Kind kind = model == null ? AssistantModelStatus.Kind.NONE : model.defaultModel.state.kind;
        AssistantModelPresenter.Stage stage = AssistantModelPresenter.stage(snap.generatingHere,
            snap.liveEmpty(), kind, snap.phase);
        switch (AssistantModelPresenter.stage(stage, snap.job)) {
            case LOADING_MODEL: return context.getString(R.string.assistant_status_loading, model == null ? "" : modelName(model.defaultModel.modelId, false));
            case WAITING: return context.getString(R.string.assistant_status_waiting);
            case THINKING: return context.getString(R.string.assistant_status_thinking);
            // Its words, its steps and the field say the rest.
            default: return "";
        }
    }

    // ---------------------------------------------------------------------------- face

    /** The bot, the on-device line and the screen follow the model and the request that runs. */
    private void updateFace() {
        updateFace(conversation.snapshot());
    }

    private void updateFace(@NonNull Conversation.Snapshot snap) {
        AssistantModelStatus.Snapshot model = snapshot;
        AssistantModelStatus.Kind kind = model == null ? null : model.defaultModel.state.kind;
        // An agent brings its own model, which is online; it can say nothing before the user is signed in.
        if (snap.agent != null) kind = isSignedOut(snap.agent.kind) ? AssistantModelStatus.Kind.NONE : AssistantModelStatus.Kind.REMOTE_READY;
        trackBot(kind, snap);
        boolean onPhone = kind == AssistantModelStatus.Kind.READY || kind == AssistantModelStatus.Kind.LOADING
            || kind == AssistantModelStatus.Kind.DOWNLOADED;
        chatView.setOnDevice(onPhone);
        updateScreen();
    }

    // ------------------------------------------------------------------------------ bot

    /**
     * Whether the bot sleeps for the default model's state: awake while the model can answer (on the
     * phone or online) or is loading, asleep otherwise. No state known yet keeps it as it was.
     */
    static boolean botAsleep(@Nullable AssistantModelStatus.Kind kind) {
        return kind != null && kind != AssistantModelStatus.Kind.READY && kind != AssistantModelStatus.Kind.LOADING
            && kind != AssistantModelStatus.Kind.REMOTE_READY;
    }

    /**
     * Whether the page keeps watching the model while away: only for a held question whose model
     * is on its way by itself (downloading, not paused, or loading). Any other model waits for the
     * user, who comes back to the page; watching it would keep the status poll running for nothing.
     */
    static boolean watchesModelAway(boolean awaitingModel, @Nullable AssistantModelStatus.Snapshot snapshot) {
        if (!awaitingModel || snapshot == null) return false;
        AssistantModelStatus.State state = snapshot.defaultModel.state;
        return state.kind == AssistantModelStatus.Kind.DOWNLOADING && !state.paused
            || state.kind == AssistantModelStatus.Kind.LOADING;
    }

    /** The bot follows the model (asleep without one), the field's focus and the request that runs. */
    void trackBot(@Nullable AssistantModelStatus.Kind kind, @NonNull Conversation.Snapshot snap) {
        bot.setAsleep(botAsleep(kind));
        bot.setFieldFocused(screen.fieldFocused());
        long id = snap.generatingId;
        bot.setWorking(id != 0L && (snap.job == null || !snap.job.asks()));
        if (id == 0L) {
            if (botRequestId != 0L) botRequestGone();
            frown(answerNotice != null && answerNotice.error);
            return;
        }
        frowns = false;
        if (id != botRequestId) {
            botRequestId = id;
            botLiveLength = 0;
        }
        if (!snap.contains(id)) return;
        String live = snap.liveText;
        int length = live == null ? 0 : live.length();
        botEndLook = snap.moodless ? AssistantLook.after(snap.job) : null;
        // A model that says its mood says it at the end: until then the face shows what it is doing too.
        bot.setLook(AssistantLook.during(snap.job, length));
        if (snap.job != null && snap.job.asks()) {
            // It asked the user something: no glances about, it waits with its eyes on them.
            bot.setWaiting(false);
            return;
        }
        botText(length);
    }

    /** For as long as the field says that the answer failed. */
    private void frown(boolean is) {
        if (is) bot.setLook(BotDirector.Bearing.CONCERN);
        else if (frowns) bot.setLook(null);
        frowns = is;
    }

    private boolean frowns;

    /** Visible text of the running answer is {@code length} long: the first word ends the waiting, growth flaps the mouth. */
    void botText(int length) {
        if (length <= 0) {
            bot.setWaiting(true);
            return;
        }
        bot.setWaiting(false);
        if (length > botLiveLength) bot.onSpeechText(faceClock.nowMs());
        botLiveLength = length;
    }

    /** The request left the engine: stopped by the person (no event), or read from the store how it ended. */
    private void botRequestGone() {
        final long id = botRequestId;
        botRequestId = 0L;
        botLiveLength = 0;
        bot.setWaiting(false);
        if (!conversation.wasStopped(id) && conversation.readEnd(id, this::botRequestEnded)) return;
        bot.endSpeech();
        endLook(null);
    }

    /** The answer is over: {@code how} for a moment, and then the mood. */
    private void endLook(@Nullable BotDirector.Bearing how) {
        // Another answer is being written by now: the face is with that one.
        if (botRequestId != 0L) return;
        botEndLook = null;
        if (frowns) return;
        if (how == null) bot.setLook(null);
        else bot.showLook(how);
    }

    /** How the request ended, as the store has it: done (and a no-match card), error, or stopped elsewhere. */
    void botRequestEnded(long messageId, @Nullable String state, boolean noMatchCard) {
        // Shown for a moment, it leaves no trace: the next answer starts from an even face.
        boolean moodless = botEndLook != null;
        BotDirector.Bearing look = null;
        if (conversation.wasStopped(messageId)) {
            bot.endSpeech();
        } else if (AssistantMessage.STATE_COMPLETE.equals(state)) {
            if (!moodless && moodDoneId != messageId) moodEvent(AppMoodEvents.ANSWER_DONE);
            bot.onAnswerEnd();
            look = noMatchCard ? BotDirector.Bearing.CONCERN : botEndLook;
        } else if (AssistantMessage.STATE_ERROR.equals(state)) {
            conversation.noteFailed(messageId);
            if (moodless) look = BotDirector.Bearing.CONCERN;
            else moodEvent(AppMoodEvents.ERROR);
            bot.endSpeech();
        } else {
            if (AssistantMessage.STATE_STOPPED.equals(state)) conversation.noteFailed(messageId);
            bot.endSpeech();
        }
        endLook(look);
    }

    /** The user applied a setting, or took one back. */
    private void settingLook(boolean worked) {
        if (botRequestId == 0L) bot.showLook(worked ? BotDirector.Bearing.GLAD : BotDirector.Bearing.CONCERN);
    }

    /** One app event into the chemistry: advance to now first, so the elapsed time is not lost. */
    private void moodEvent(int event) {
        bot.advanceEngine();
        AppMoodEvents.apply(moodEngine, event);
        bot.onMoodChanged();
    }

    /** The answer's tag: its impulses, then the Answer done event. Never after stop or error. */
    public void onMoodTag(long changedChat, long messageId, @NonNull MoodTag tag) {
        // The face is the open chat's.
        if (changedChat != conversation.openChatId()) return;
        if (conversation.wasStopped(messageId) || conversation.hasFailed(messageId) || tag.isEmpty()) return;
        bot.advanceEngine();
        MoodRecipes.expand(tag, moodDeltas);
        for (int c = 0; c < moodDeltas.length; c++) {
            if (moodDeltas[c] != 0f) moodEngine.impulse(c, moodDeltas[c], 0f, MoodEngine.NO_SOURCE);
        }
        AppMoodEvents.apply(moodEngine, AppMoodEvents.ANSWER_DONE);
        bot.onMoodChanged();
        moodDoneId = messageId;
    }

    /** The screen from {@link AssistantScreen}; the empty chat follows it, only on a change. */
    private void updateScreen() {
        AssistantScreen.State next = screen.state();
        if (next != appliedScreen) {
            appliedScreen = next;
            faceViews.setScreen(next);
        }
    }

    /** What the controller hears of the engine: the mood tag always, and (page away) each change that ticks the bot. */
    private final AssistantEngine.Listener engineListener = new AssistantEngine.Listener() {
        @Override public void onMessageChanged(long chatId, long messageId) { if (faceTail) main.post(AssistantPageController.this::faceTick); }
        @Override public void onChatsChanged() { if (faceTail) main.post(AssistantPageController.this::faceTick); }
        @Override public void onMoodTag(long chatId, long messageId, @NonNull MoodTag tag) {
            AssistantPageController.this.onMoodTag(chatId, messageId, tag);
        }
        @Override public void onUsageChanged(long chatId, long messageId) { if (shown) meter.stale(chatId); }
    };

    /** With the page away, a running request keeps the bot's mood (its answer's tag) current until it ends. */
    private void startFaceTail() {
        if (faceTail) return;
        faceTail = true;
        engine.addListener(engineListener);
    }

    private void stopFaceTail() {
        if (!faceTail) return;
        faceTail = false;
        engine.removeListener(engineListener);
    }

    private void faceTick() {
        if (!faceTail) return;
        updateFace();
        if (!conversation.isGeneratingHere()) stopFaceTail();
    }

    // ------------------------------------------------------------- the conversation's changes

    @Override
    public void onChanged(@NonNull Conversation.Change change) {
        withdrawUndo();
        switch (change) {
            case STREAMED:
                scheduleRender();
                break;
            case LISTS:
                if (screen.chatsOpen()) loadChats();
                break;
            default:
                render();
                break;
        }
    }

    /** The delete was undone, or no longer can be (another delete, the page left): its notice goes. */
    private void withdrawUndo() {
        Runnable undo = undoDelete;
        if (undo == null || conversation.isDeleted(deletedId)) return;
        undoDelete = null;
        main.removeCallbacks(commitDelete);
        AppNotice.withdraw(context, undo);
    }

    private void commitDelete() {
        conversation.commitDelete();
    }

    @Override
    public void onChatList(@NonNull Conversation.ChatList list) {
        // A list asked for before its page was left, or before the other one opened, comes too late.
        if (!screen.chatsOpen() || list.history != screen.historyOpen()) return;
        if (list.history && list.query.isEmpty() && list.items.isEmpty()) {
            closeHistory();
            return;
        }
        Map<Long, CharSequence> previews = new HashMap<>();
        for (Map.Entry<Long, Conversation.Preview> e : list.previews.entrySet()) {
            Conversation.Preview p = e.getValue();
            previews.put(e.getKey(), p.match
                ? AssistantChatsView.highlight(p.text, list.query, palette.primary) : p.text);
        }
        Map<Long, String> states = new HashMap<>();
        for (Map.Entry<Long, Conversation.Preview> e : list.previews.entrySet()) {
            if (e.getValue().waits) states.put(e.getKey(), context.getString(R.string.assistant_chat_waits));
        }
        for (Map.Entry<Long, Conversation.Work> e : conversation.work().entrySet()) states.put(e.getKey(), says(e.getValue()));
        chatsView.bind(new AssistantChatsView.Data(AssistantChatGroups.under(waiting(list, previews), list.items), previews, states,
            list.anyChats, list.query, list.history), conversation.openChatId());
    }

    // ------------------------------------------------------------------------- what waits for the user

    private final AssistantInbox.Listener inbox = this::onInbox;

    private void onInbox() {
        if (shown && screen.chatsOpen()) loadChats();
    }

    /** Which chat the user looks at: under the Chats list it is none. */
    private void tellInbox() {
        AssistantInbox.shared().setOnPage(shown && !screen.chatsOpen() ? Math.max(0L, conversation.openChatId()) : 0L);
    }

    /** The rows over the newest chats; none in a search and over the older ones. */
    @NonNull
    private List<AssistantInboxRow.Shown> waiting(@NonNull Conversation.ChatList list, @NonNull Map<Long, CharSequence> previews) {
        List<AssistantInboxRow.Shown> waiting = new ArrayList<>();
        if (list.history || !list.query.isEmpty()) return waiting;
        for (AssistantInbox.Row row : AssistantInbox.shared().rows(list.ends)) {
            AssistantChat chat = list.chats.get(row.chatId);
            // One that was deleted, or is not on the list yet: the list is read again when it is.
            if (row.pane == null && (chat == null || conversation.isDeleted(row.chatId))) continue;
            waiting.add(new AssistantInboxRow.Shown(row, chat == null ? "" : chat.title, previews.get(row.chatId),
                row.chatId > 0L && row.chatId == conversation.openChatId()));
        }
        return waiting;
    }

    @Override
    @NonNull
    public AssistantInboxRow.Actions inbox() {
        return inboxActions;
    }

    private final AssistantInboxRow.Actions inboxActions = new AssistantInboxRow.Actions() {
        @Override public void open(@NonNull AssistantInbox.Row row) {
            if (row.pane == null) showChat(row.chatId);
            else if (!AssistantInbox.shared().goTo(row.pane)) loadChats();
        }

        @Override public void answer(@NonNull AssistantStatus.Asked asked, boolean run) {
            AssistantStatus.shared().answer(asked.messageId, asked.step, run ? AssistantApprovals.Answer.RUN : AssistantApprovals.Answer.REFUSE);
        }

        @Override public void remove(@NonNull AssistantInbox.Row row) {
            Runnable undo = AssistantInbox.shared().remove(row);
            AppNotice.undoable(context, context.getString(R.string.assistant_inbox_removed), context.getString(R.string.home_item_removed_undo_hint),
                undo, AppNoticeHostView.HOLD_UNDO_MS, R.drawable.ic_rl_check);
        }

        @Override public void putOff(@NonNull AssistantInbox.Row row, @NonNull AssistantInboxRow at) {
            String title = context.getString(R.string.assistant_inbox_later);
            // Now: while the card is open the row may come to show another chat.
            String chat = at.title();
            AssistantCardList times = new AssistantCardList(context, palette).title(title);
            for (AssistantInboxLater when : AssistantInboxLater.from(System.currentTimeMillis(), TimeZone.getDefault())) {
                times.row(when.icon, context.getString(when.name), android.text.format.DateFormat.getTimeFormat(context).format(new Date(when.atMs)), 0, () -> {
                    popup.dismiss();
                    AssistantInbox.shared().later(row, when.atMs);
                });
            }
            // Its row in its day, which is held to select it, is not there meanwhile.
            if (row.pane == null) times.row(R.drawable.ic_symbol_delete, context.getString(R.string.assistant_inbox_delete), null, 0, () -> {
                popup.dismiss();
                onDelete(java.util.Collections.singletonList(row.chatId), chat);
            });
            popup.show(times.view, AssistantPopupCard.Anchor.of(at), LATER_DP, title, palette, null);
        }
    };
    private static final float LATER_DP = 260f;

    @Override
    public void onSent(@NonNull String text, @NonNull List<java.io.File> images, boolean accepted) {
        if (accepted) {
            moodEvent(AppMoodEvents.SEND);
            bot.onSend();
        } else {
            backToField(text);
            attach(images);
        }
        render();
    }

    /**
     * The composer's text when a question comes back refused: the question, and below it anything
     * typed since it was sent (a refusal can arrive after the user started the next one).
     */
    @NonNull
    static String refusedBack(@NonNull String refused, @NonNull String typed) {
        if (typed.trim().isEmpty() || typed.equals(refused)) return refused;
        return refused + "\n" + typed;
    }

    // ------------------------------------------------------------------------- sending

    @Override
    public void onSend(@NonNull String text) {
        if (!attached.isEmpty() && !takesFiles()) {
            // The model was changed since, or another app shared them: it would answer as if there were none.
            AppNotice.show(context, context.getString(R.string.assistant_add_file_blind, modelInUse()));
            return;
        }
        if (attachments.takes(attached)) {
            // Without it the question would be another one.
            AppNotice.show(context, context.getString(R.string.assistant_files_coming));
            return;
        }
        chatView.composer().clearText();
        forceFollow = true;
        // The answer has the page.
        if (host.keyboardUp()) {
            hideKeyboard();
            host.lowerKeyboard();
        }
        List<java.io.File> with = attached;
        attached = java.util.Collections.emptyList();
        renderExtras(conversation.snapshot());
        conversation.send(text, with);
        // The field is empty already, and a new chat takes a moment: the microphone would flash there.
        chatView.composer().setSending(conversation.snapshot().beginning);
    }

    @Override
    public void onStop() {
        // What waits to go into the answer would be asked at once: it goes back to where it was typed.
        List<String> texts = new ArrayList<>();
        for (AssistantEngine.Sent each : conversation.takeAllBack()) {
            texts.add(each.text);
            attach(each.images);
        }
        backToField(String.join("\n", texts));
        conversation.stop();
        bot.endSpeech();
        updateFace();
    }

    @Override
    public void takeBack(@NonNull String text) {
        AssistantEngine.Sent back = conversation.takeBack(text);
        if (back == null) return;
        backToField(back.text);
        attach(back.images);
    }

    private void backToField(@NonNull String text) {
        AssistantComposer composer = chatView.composer();
        if (!text.isEmpty()) composer.setText(refusedBack(text, composer.text()));
    }

    @Override
    public void stopChat(long chatId) {
        if (chatId == conversation.openChatId()) onStop();
        else conversation.stop(chatId);
    }

    /** The person stopped this answer: no impulse, and a tag that still arrives for it is dropped. */
    void noteStopped(long messageId) {
        conversation.noteStopped(messageId);
    }

    @Override
    public void retry(long messageId) {
        // The same answer again: if it fails once more, that is news.
        if (closedFailure == messageId) closedFailure = 0L;
        AssistantMessage m = conversation.snapshot().find(messageId);
        AssistantRows.ErrorKind kind = m != null && AssistantMessage.STATE_ERROR.equals(m.state)
            ? AssistantRows.errorKind(m.errorCode) : null;
        conversation.forgetEnd(messageId);
        bot.endSpeech();
        boolean needsModel = kind == AssistantRows.ErrorKind.MODEL_STOPPED || kind == AssistantRows.ErrorKind.NOT_LOADED
            || kind == AssistantRows.ErrorKind.MEMORY;
        if (needsModel) {
            status.load(result -> {
                if (!result.ok && isMemory(result)) failures.put(defaultModelId(), AssistantModelPresenter.Failure.NO_MEMORY);
                conversation.retry(messageId);
                render();
            });
        } else {
            conversation.retry(messageId);
        }
        chatView.readAgain();
    }

    /** What can be done about the newest answer, over the field: it failed, or it asks about the notifications. */
    @Nullable
    private AssistantNoticeView.Content answerNotice;
    /** The answer it is about; the one whose failure the user closed; and the one the thread left out for it. */
    private long answerNoticeId, closedFailure, rowsLeaveOut;
    /** The failed answer after which its agent was asked whether the user is signed in. */
    private long lookedAfter;

    /** The answer the field speaks for now; 0 while something of the page's own goes before it. */
    private long saidInField() {
        return answerNotice == null || composerNotice != null || accountNotice() != null || modelNotice() != null ? 0L : answerNoticeId;
    }

    @Nullable
    private AssistantNoticeView.Content answerNotice(@NonNull Conversation.Snapshot snap, boolean offerE2b) {
        AssistantMessage last = snap.messages.isEmpty() || !snap.pending.isEmpty() ? null : snap.messages.get(snap.messages.size() - 1);
        if (last == null || last.isUser() || last.id == snap.generatingId || last.id == closedFailure) return null;
        answerNoticeId = last.id;
        AssistantMissed missed = last.missed();
        if (missed != null && missed.kind == AssistantMissed.Kind.ASKS) {
            return new AssistantNoticeView.Content(last.text, context.getString(R.string.assistant_missed_ask_note), -1, false,
                context.getString(R.string.assistant_missed_keep), () -> sendNotifications(last.id, false),
                context.getString(R.string.assistant_missed_send), () -> sendNotifications(last.id, true), false);
        }
        if (!AssistantMessage.STATE_ERROR.equals(last.state)) return null;
        AssistantRows.ErrorKind kind = AssistantRows.errorKind(last.errorCode);
        boolean e2b = kind == AssistantRows.ErrorKind.MEMORY && offerE2b;
        boolean choose = AssistantRows.errorAction(kind) == AssistantRows.ErrorAction.CHOOSE_MODEL;
        CodingAgent agent = kind == AssistantRows.ErrorKind.AGENT && snap.agent != null ? snap.agent.kind : null;
        if (agent != null && lookedAfter != last.id) {
            lookedAfter = last.id;
            accounts.look(agent);
        }
        // Why it failed is in its own words; with one that says nothing of its sign-in, that may be missing.
        boolean signs = agent != null && agent.asksSignedIn() == null;
        return new AssistantNoticeView.Content(context.getString(AssistantRows.errorTitle(kind)), errorBody(kind, last, offerE2b), -1, true,
            e2b ? context.getString(R.string.assistant_use_e2b) : signs ? context.getString(R.string.assistant_agent_sign_in) : null,
            e2b ? () -> useE2b(last.id) : signs ? () -> accounts.begin(agent) : null,
            context.getString(choose ? R.string.assistant_choose_model : R.string.assistant_try_again),
            choose ? this::openModelMenu : () -> retry(last.id), false).closes(() -> {
                closedFailure = last.id;
                render();
            });
    }

    @NonNull
    private String errorBody(@NonNull AssistantRows.ErrorKind kind, @NonNull AssistantMessage failed, boolean offerE2b) {
        if (kind == AssistantRows.ErrorKind.SAID || kind == AssistantRows.ErrorKind.AGENT) return AssistantMessage.serverWords(failed.errorCode == null ? "" : failed.errorCode);
        long now = System.currentTimeMillis();
        long liftsAt = kind == AssistantRows.ErrorKind.FREE_LIMIT && failed.errorCode != null ? AssistantMessage.freeLimitLiftsAt(failed.errorCode) : 0L;
        // A time today, else a date: a limit that lifts tomorrow does not read as later today.
        if (liftsAt > now) {
            return context.getString(R.string.assistant_error_free_limit_body_at, android.text.format.DateUtils.formatSameDayTime(liftsAt, now,
                java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT));
        }
        int body = AssistantRows.errorBody(kind, offerE2b);
        return body == 0 ? "" : context.getString(body);
    }

    private void useE2b(long messageId) {
        status.setDefaultAssistantModel(AssistantModelStatus.MODEL_E2B, r -> {
            failures.remove(AssistantModelStatus.MODEL_E4B);
            status.load(l -> conversation.retry(messageId));
        });
    }

    @Override
    public void applyCard(long messageId) {
        AssistantCards cards = AssistantCards.shared();
        boolean proposed = cards.get(messageId) != null;
        if (cards.apply(messageId, registry(),
            LauncherSettings.applier())) {
            settingLook(true);
            render();
        } else if (proposed) {
            settingLook(false);
        }
    }

    @Override
    public void undoCard(long messageId) {
        boolean back = AssistantCards.shared().undo(messageId, registry(),
            LauncherSettings.applier());
        if (!back) settingLook(false);
        render();
    }

    @Override
    public void declineCard(long messageId) {
        if (AssistantCards.shared().decline(messageId)) {
            render();
        }
    }

    @Override
    public void onAnswer(long messageId, int step, @NonNull AssistantApprovals.Answer answer) {
        // Also from the middle of a long command: what it leads to stands at the end.
        forceFollow |= AssistantStatus.shared().answer(messageId, step, answer);
    }

    @Override
    public void onChoice(long messageId, int step, @NonNull String choice) {
        forceFollow |= AssistantStatus.shared().choose(messageId, step, choice);
    }

    @Override
    public void goToWorkspace(int pane) {
        TerminalSession shell = AssistantShells.shared().paneShell(conversation.snapshot().chatId, pane);
        if (shell != null) AssistantShells.shared().openInWorkspace(shell);
    }

    /** The chat's terminal opens in a Workspace; the page lets go of it. */
    @Override
    public void openTerminal() {
        TerminalSession shell = AssistantShells.shared().shellOf(conversation.snapshot().chatId);
        if (shell == null) return;
        stage.letGo();
        AssistantShells.shared().openInWorkspace(shell);
        render();
    }

    @Override
    public void swapEarlier(long messageId, int step) {
        AssistantEngine.getInstance(context).swapEarlier(conversation.snapshot().chatId, messageId, step, (outcome, file) -> {
            if (outcome == com.termux.app.assistant.agent.tools.EarlierFiles.Outcome.BACK) return;
            AppNotice.show(context, context.getString(outcome == com.termux.app.assistant.agent.tools.EarlierFiles.Outcome.FAILED
                ? R.string.assistant_work_not_put_back : R.string.assistant_work_changed_since, file.getName()));
        });
    }

    @Nullable
    @Override
    public java.io.File fileNamed(@NonNull String said, @NonNull java.util.Collection<String> made) {
        java.io.File file = AssistantFiles.named(said, made, conversation::leads);
        return file != null && AssistantFiles.opens(context, file) ? file : null;
    }

    @Override
    public void openFile(@NonNull java.io.File file) {
        AssistantFiles.open(context, file);
    }

    @Override
    public void openFolderOf(@NonNull java.io.File file) {
        java.io.File folder = file.getParentFile();
        if (folder == null || !folder.isDirectory()) AppNotice.show(context, context.getString(R.string.assistant_file_gone, file.getName()));
        else AssistantShells.shared().goTo(folder);
    }

    @Override
    public void unfold(@NonNull AssistantRows.Row row, boolean unfold) {
        opened.put(row.key, unfold);
        staysPut = true;
        chatView.keepInPlace(row.key, this::render);
        staysPut = false;
    }

    @Override
    public void showTerminal() {
        stage.show();
    }

    @Override
    public void openSettingsSearch(@NonNull String query) {
        SettingsActivity.openSearch(context, query);
    }

    @NonNull
    private String defaultModelId() {
        AssistantModelStatus.Snapshot snap = snapshot;
        return snap == null ? AssistantModelStatus.MODEL_E2B : snap.defaultModel.modelId;
    }

    private static boolean isMemory(@NonNull AssistantModelStatus.ActionResult r) {
        String text = (r.code + " " + r.message).toLowerCase(Locale.ROOT);
        return text.contains("memory");
    }

    // -------------------------------------------------------------------- answer actions

    @Override
    public void typeInTerminal(@NonNull String command) {
        AssistantShells.shared().typeAtPrompt(command, () -> copy(command));
    }

    @Override
    public void copy(@NonNull String text) {
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        clipboard.setPrimaryClip(ClipData.newPlainText("", text));
        // Android 13 and later show their own confirmation.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            AppNotice.confirm(context, R.drawable.ic_rl_copy, context.getString(R.string.assistant_copied));
        }
    }

    private void share(@NonNull String text) {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        Intent chooser = Intent.createChooser(send, null);
        if (!(context instanceof Activity)) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(chooser);
        } catch (RuntimeException ignored) {
        }
    }

    // ------------------------------------------------------------------------- chats

    /** What the Dock's buttons and its model do on this page; false for an action that is not the page's. */
    boolean dockAction(@NonNull String tool) {
        switch (tool) {
            case LauncherToolRegistry.TOOL_ASSISTANT_CHATS:
                if (screen.chatsOpen()) closeChats();
                else onceStill(() -> chatsCard.show(context, onDock(LauncherToolRegistry.TOOL_ASSISTANT_CHATS), palette));
                return true;
            case LauncherToolRegistry.TOOL_ASSISTANT_NEW_CHAT:
                onNewChat();
                return true;
            case LauncherToolRegistry.TOOL_ASSISTANT_SHARE_TERMINAL:
                onceStill(() -> attachCard.show(context, onDock(LauncherToolRegistry.TOOL_ASSISTANT_SHARE_TERMINAL), palette));
                return true;
            case LauncherToolRegistry.TOOL_ASSISTANT_MODEL:
                onceStill(this::openModelMenu);
                return true;
            default:
                return false;
        }
    }

    /** What the Chats card asks of the page. */
    private final class NewestChats implements AssistantChatsCard.Host {
        @Override public long openChat() { return conversation.openChatId(); }
        @Override public boolean isNew() { return chatView.isEmptyShown(); }
        @NonNull @Override public List<AssistantChat> recent() { return recent; }
        @Override public boolean isDeleted(long chatId) { return conversation.isDeleted(chatId); }
        @Nullable @Override public AssistantChat chat(long id) { return AssistantChatStore.getInstance(context.getApplicationContext()).chat(id); }
        @NonNull @Override public String says(@NonNull AssistantChat chat) {
            Conversation.Work does = conversation.work().get(chat.id);
            if (does != null) return AssistantPageController.this.says(does);
            long now = System.currentTimeMillis();
            return dayOf(chat.updatedMs) == dayOf(now) ? android.text.format.DateFormat.getTimeFormat(context).format(new Date(chat.updatedMs))
                : whenLabel(chat.updatedMs, now);
        }
        @Override public void open(long chatId) { showChat(chatId); }
        @Override public void goTo(@NonNull AssistantInbox.Pane pane) { AssistantInbox.shared().goTo(pane); }
        @Override public void openAll() { openChats(); }
        @Override public void openNew() { onNewChat(); }
        @Override public void away(@NonNull Runnable work, @NonNull Runnable then) { AssistantPageController.this.away(work, then); }
    }

    /** Between two looks at the field, ms, and the most looks a card waits: longer than the page's way in. */
    private static final long STILL_MS = 32L;
    private static final int STILL_LOOKS = 45;

    /** The card about to open; null for none. */
    @Nullable private Runnable opening;

    /**
     * Runs {@code open}, which opens a card over the field, once two looks find the page and the field each in one place on
     * screen: the page may be on its way in, while its field stands on the Dock already, or the keyboard on its way out. Never
     * for a page the user has left meanwhile.
     */
    private void onceStill(@NonNull Runnable open) {
        AssistantPopupCard.Anchor field = AssistantPopupCard.Anchor.of(chatView.composer()), whole = AssistantPopupCard.Anchor.of(page);
        android.graphics.Rect was = new android.graphics.Rect(), now = new android.graphics.Rect();
        android.graphics.Rect pageWas = new android.graphics.Rect(), pageNow = new android.graphics.Rect();
        int[] left = {STILL_LOOKS};
        if (opening != null) page.removeCallbacks(opening);
        opening = new Runnable() {
            @Override public void run() {
                // Beside the screen it waits for the page's way in to begin.
                int wide = page.getRootView().getWidth();
                boolean stands = field.inWindow(now) && now.left >= 0 && now.right <= wide
                    && whole.inWindow(pageNow) && pageNow.left >= 0 && pageNow.right <= wide;
                if (stands && now.equals(was) && pageNow.equals(pageWas)) {
                    opening = null;
                    open.run();
                } else if (left[0]-- > 0) {
                    was.set(now);
                    pageWas.set(pageNow);
                    page.postDelayed(this, STILL_MS);
                } else {
                    opening = null;
                }
            }
        };
        opening.run();
    }

    /**
     * Where the Dock has {@code tool}, or the field where it does not; a card stands over the field either way. A keyboard
     * takes the Dock's tools away: the card goes up with the field then, and stays on the side it opened at.
     */
    @NonNull
    private AssistantPopupCard.Anchor onDock(@NonNull String tool) {
        AssistantPopupCard.Anchor field = AssistantPopupCard.Anchor.of(chatView.composer());
        return new AssistantPopupCard.Anchor() {
            private final android.graphics.Rect over = new android.graphics.Rect(), last = new android.graphics.Rect();

            @Override public boolean inWindow(@NonNull android.graphics.Rect out) {
                boolean stands = field.inWindow(over);
                if (dock == null || !dock.inWindow(tool, out)) {
                    out.set(over);
                    // Of a Dock at the page's side, the end of the field that is nearest to it.
                    if (stands && !last.isEmpty()) {
                        out.left = Math.max(over.left, Math.min(last.left, over.right));
                        out.right = Math.max(out.left, Math.min(last.right, over.right));
                    }
                    return stands;
                }
                last.set(out);
                // Beside a side Dock the field is on the page.
                if (stands && over.bottom <= out.top && over.left < out.right && over.right > out.left) out.top = over.top;
                return true;
            }

            @Override public boolean moves() { return true; }
        };
    }

    /** At {@code button} in the text field, and over all of that: the card keeps its distance from the field's edge. */
    @NonNull
    private AssistantPopupCard.Anchor onField(@NonNull View button) {
        AssistantPopupCard.Anchor on = AssistantPopupCard.Anchor.of(button), field = AssistantPopupCard.Anchor.of(chatView.composer());
        return new AssistantPopupCard.Anchor() {
            private final android.graphics.Rect over = new android.graphics.Rect(), last = new android.graphics.Rect();

            @Override public boolean inWindow(@NonNull android.graphics.Rect out) {
                if (on.inWindow(out)) last.set(out);
                if (last.isEmpty() || !field.inWindow(over)) return false;
                // The button may be on the Dock only, once the keyboard has gone.
                out.set(last.left, over.top, last.right, over.bottom);
                return true;
            }

            @Override public boolean moves() { return true; }
        };
    }

    /** A new chat; from one that is still empty, the field to write in it. */
    @Override
    public void onNewChat() {
        boolean fresh = chatView.isEmptyShown() && !screen.chatsOpen();
        if (screen.chatsOpen()) closeChats();
        leaveChat();
        if (fresh) {
            chatView.composer().field().requestFocus();
            return;
        }
        conversation.newChat();
    }

    @Override
    public void onOpen(long id) {
        if (screen.chatsOpen()) closeChats();
        openChat(id);
    }

    @Override
    public void openChat(long id) {
        leaveChat();
        forceFollow = true;
        conversation.open(id);
    }

    /** The chat Back goes to from the agent's it led to; 0 for none. */
    private long backTo;

    @Override
    public void openAgent(long id) {
        long from = conversation.openChatId();
        openChat(id);
        backTo = Math.max(0L, from);
    }

    /** Goes to this chat, unless it is the one that is open; the Chats list is out of its way. */
    void showChat(long id) {
        if (screen.chatsOpen()) closeChats();
        if (conversation.openChatId() != id) openChat(id);
    }

    /** The face is the open chat's: what it did or showed there stays behind. */
    private void leaveChat() {
        backTo = 0L;
        bot.endSpeech();
        bot.setLook(null);
        frowns = false;
    }

    boolean chatsOpen() { return screen.chatsOpen(); }

    @Override
    public void openChats() {
        if (screen.chatsOpen()) return;
        screen.setChatsOpen(true);
        tellInbox();
        // The Chats list takes the screen: the composer lets go of focus and the keyboard, and the
        // list's own search raises it again if it is tapped.
        if (chatView.composer().field().hasFocus()) {
            hideKeyboard();
            host.lowerKeyboard();
        }
        chatsView.startOver();
        loadChats();
        int width = Math.max(page.getWidth(), 1);
        chatsView.setVisibility(View.VISIBLE);
        chatsView.setTranslationX(-width);
        chatsView.setAlpha(0f);
        chatView.face().setCovered(true, CHATS_SLIDE_MS);
        // The chat moves out as far as the list moves in, on the same curve: the two headers stand
        // side by side and only one title is ever over the other's place.
        chatView.animate().translationX(width).setDuration(CHATS_SLIDE_MS)
            .setInterpolator(new DecelerateInterpolator()).start();
        chatsView.animate().translationX(0f).alpha(1f).setDuration(CHATS_SLIDE_MS)
            .setInterpolator(new DecelerateInterpolator()).withEndAction(() -> {
                if (!screen.chatsOpen()) return;
                chatView.setVisibility(View.INVISIBLE);
                bot.setActive(false);
            }).start();
    }

    private void closeChats() {
        if (!screen.chatsOpen()) return;
        screen.setChatsOpen(false);
        tellInbox();
        chatView.setVisibility(View.VISIBLE);
        chatView.face().setCovered(false, CHATS_SLIDE_MS);
        bot.setActive(page.isShown());
        int width = Math.max(page.getWidth(), 1);
        chatView.animate().translationX(0f).setDuration(CHATS_SLIDE_MS)
            .setInterpolator(new DecelerateInterpolator()).start();
        chatsView.animate().translationX(-width).alpha(0f).setDuration(CHATS_SLIDE_MS)
            .setInterpolator(new DecelerateInterpolator()).withEndAction(() -> {
                if (!screen.chatsOpen()) chatsView.setVisibility(View.GONE);
            }).start();
    }

    /** The Chats list's slide over the chat, and the chat's out from under it, ms. */
    static final long CHATS_SLIDE_MS = 220L;

    /** The list's own way back: a step as the phone's Back takes one. */
    @Override
    public void onBack() {
        handleBack();
    }

    /** The older chats, in the place of the newest. */
    @Override
    public void onHistory() {
        showHistory(true);
    }

    private void closeHistory() {
        showHistory(false);
    }

    private void showHistory(boolean history) {
        screen.setHistoryOpen(history);
        // What was typed was looked for on the page that is left.
        chatsView.resetSearch();
        loadChats();
    }

    @Override
    public void onQuery(@NonNull String query) {
        loadChats();
    }

    @Override
    public void onSearchFocused(boolean focused) {
        if (!focused) searchHadKeys = false;
        typingFocusChanged(focused);
    }

    /**
     * Back's work on the page, one step per press ({@link AssistantScreen#nextBack}): the Chats
     * list closes first (before it the selected chats are let go and the History page is left), then the composer's focus drops and the keyboard goes down. False with
     * neither to do, and Back then does nothing more (#434); a focus left over with the
     * keyboard already down is dropped on the way, so the page is Idle when it comes back.
     */
    boolean handleBack() {
        screen.setKeyboardUp(host.keyboardUp());
        screen.setSelecting(chatsView.isSelecting());
        switch (screen.nextBack()) {
            case STOP_SELECTING:
                chatsView.stopSelecting();
                return true;
            case CLOSE_HISTORY:
                closeHistory();
                return true;
            case CLOSE_CHATS:
                closeChats();
                return true;
            case LOWER_KEYBOARD:
                hideKeyboard();
                host.lowerKeyboard();
                return true;
            default:
                if (screen.fieldFocused()) hideKeyboard();
                // The page may have been built anew since, as for another theme: an agent's chat knows who started it.
                StartedAgent agent = conversation.snapshot().agent;
                long to = backTo != 0L || agent == null ? backTo : agent.parent;
                if (to <= 0L) return false;
                openChat(to);
                return true;
        }
    }

    private void loadChats() {
        conversation.loadChats(chatsView.query(), screen.historyOpen());
    }

    @Override
    public void onDelete(@NonNull List<Long> ids, @NonNull String title) {
        int count = ids.size();
        AssistantDeleteDialog.ask(context, count == 1 ? context.getString(R.string.assistant_delete_title)
                : context.getResources().getQuantityString(R.plurals.assistant_delete_chats_title, count, count),
            count == 1 ? context.getString(R.string.assistant_delete_body, title) : context.getString(R.string.assistant_delete_chats_body),
            ids, false, () -> screen.chatsOpen() || screen.historyOpen(), files -> deferDelete(ids, files));
    }

    /** The chats leave the list at once and are removed from storage once their notice, and Undo with it, is over. */
    private void deferDelete(@NonNull List<Long> ids, boolean files) {
        chatsView.stopSelecting();
        conversation.delete(ids, files);
        long id = ids.get(0);
        deletedId = id;
        undoDelete = () -> conversation.undoDelete(id);
        AppNotice.undoable(context, ids.size() == 1 ? context.getString(R.string.assistant_chat_deleted)
                : context.getResources().getQuantityString(R.plurals.assistant_chats_deleted, ids.size(), ids.size()),
            context.getString(R.string.home_item_removed_undo_hint), undoDelete, AppNoticeHostView.HOLD_UNDO_MS, R.drawable.ic_rl_delete);
        main.removeCallbacks(commitDelete);
        main.postDelayed(commitDelete, UNDO_MS);
    }

    // -------------------------------------------------------------------------- model

    @Override
    public void onModelStatus(@NonNull AssistantModelStatus.Snapshot next) {
        if (!shown) {
            // Only a held question listens for the model now: no drawing, and the last state the
            // page drew stays its previous, so its return notes a download that ended meanwhile.
            conversation.setModelReady(AssistantModelPresenter.canAnswer(next));
            if (!watchesModelAway(conversation.awaitingModel(), next)) status.removeObserver(this);
            return;
        }
        AssistantModelStatus.Snapshot previous = snapshot;
        snapshot = next;
        if (previous != null) {
            noteDownloadEnd(previous.gemmaE2b, next.gemmaE2b);
            noteDownloadEnd(previous.gemmaE4b, next.gemmaE4b);
        }
        for (AssistantModelStatus.Entry e : new AssistantModelStatus.Entry[] {next.gemmaE2b, next.gemmaE4b}) {
            if (e.state.kind == AssistantModelStatus.Kind.READY) failures.remove(e.modelId);
        }
        modelMenu.onModels(next);
        updateChip();
        updateNotice();
        offerSummary();
        Conversation.Snapshot snap = conversation.snapshot();
        chatView.composer().setWork(answerWork(snap));
        updateFace(snap);
        conversation.setModelReady(AssistantModelPresenter.canAnswer(next));
    }

    /** A download that stopped without the person cancelling it failed. */
    private void noteDownloadEnd(@NonNull AssistantModelStatus.Entry before, @NonNull AssistantModelStatus.Entry after) {
        if (before.state.kind == AssistantModelStatus.Kind.DOWNLOADING
            && after.state.kind == AssistantModelStatus.Kind.NOT_DOWNLOADED) {
            if (!userCancelled.remove(after.modelId)) {
                failures.put(after.modelId, AssistantModelPresenter.Failure.DOWNLOAD_FAILED);
            }
        }
    }

    /** The model's name and how far on it is: in the Dock, and in the field while it stands there alone. */
    private void updateChip() {
        StartedAgent agent = conversation.snapshot().agent;
        if (agent != null) {
            PageDock.Model its = isSignedOut(agent.kind) ? PageDock.Model.IDLE : PageDock.Model.READY;
            String answers = agent.model == null ? agent.kind.title : agentModels.nameOf(agent.kind, agent.model);
            String level = levelName(agent.effort);
            chatView.composer().setModel(answers, level, its, com.termux.app.page.ModelMark.NO_RING);
            if (dock != null) dock.setModel(answers, level, its, com.termux.app.page.ModelMark.NO_RING);
            return;
        }
        AssistantModelStatus.Snapshot snap = snapshot;
        AssistantModelPresenter.Chip chip = snap == null ? AssistantModelPresenter.Chip.NO_MODEL : AssistantModelPresenter.chip(snap);
        PageDock.Model state = chip == AssistantModelPresenter.Chip.READY ? PageDock.Model.READY
            : chip == AssistantModelPresenter.Chip.LOADING ? PageDock.Model.BUSY
            : chip == AssistantModelPresenter.Chip.NOT_LOADED ? PageDock.Model.IDLE : PageDock.Model.NONE;
        String name = snap == null ? "" : modelName(snap.defaultModel.modelId, true);
        String level = snap != null && AssistantModelPresenter.isRemote(snap.defaultModel.modelId) ? levelName(thinking()) : "";
        // The ring is that of a chat that has begun and goes to its model whole; the card has the numbers of any.
        AssistantChatMeter.Reading reading = meter.reading();
        int percent = reading == null || reading.context.onlyWhatFits || conversation.openChatId() <= 0L ? com.termux.app.page.ModelMark.NO_RING : reading.context.percent();
        chatView.composer().setModel(name, level, state, percent);
        if (dock != null) dock.setModel(name, level, state, percent);
    }

    /** How hard a model is told to think, in words; its own choice goes without saying. */
    @NonNull
    private String levelName(@Nullable String level) {
        return level == null ? "" : AssistantModelMenu.levelName(context, level);
    }

    @NonNull
    private String modelName(@NonNull String modelId, boolean shortForm) {
        return AssistantModelPresenter.nameOf(context, modelId, shortForm);
    }

    private void updateNotice() {
        AssistantNoticeView.Content account = composerNotice == null ? accountNotice() : null;
        AssistantNoticeView.Content model = account != null ? account : composerNotice == null ? modelNotice() : null;
        chatView.composer().setNotice(composerNotice != null ? composerNotice : model != null ? model
            : answerNotice != null ? answerNotice : projectAsk.content());
        // The thread says what the field no longer does, and the other way round.
        if (saidInField() != rowsLeaveOut) render();
    }

    /** The way to sign in with the agent that answers here, and how far that is; null when nothing is missing. */
    @Nullable
    private AssistantNoticeView.Content accountNotice() {
        StartedAgent answers = conversation.snapshot().agent;
        if (answers == null) return null;
        CodingAgent agent = answers.kind;
        AgentAccounts.SignIn now = accounts.signIn(agent);
        if (now == null) {
            return !isSignedOut(agent) ? null
                : new AssistantNoticeView.Content(context.getString(R.string.assistant_agent_signed_out, agent.title), "", -1, false, null, null,
                    context.getString(R.string.assistant_agent_sign_in), () -> accounts.begin(agent), true);
        }
        String cancel = context.getString(R.string.assistant_cancel);
        switch (now.step) {
            case STARTS:
                return new AssistantNoticeView.Content(context.getString(R.string.assistant_agent_sign_in_starts), "", -1, false, null, null,
                    cancel, accounts::cancel, false);
            case IN_BROWSER:
                return new AssistantNoticeView.Content(context.getString(R.string.assistant_agent_sign_in_browser, agent.account()),
                    now.takesCode ? context.getString(R.string.assistant_agent_sign_in_code) : "", -1, false, cancel, accounts::cancel,
                    context.getString(now.takesCode ? R.string.assistant_agent_paste_code : R.string.assistant_agent_open_again),
                    now.takesCode ? this::pasteCode : accounts::browseAgain, false);
            default:
                return new AssistantNoticeView.Content(context.getString(R.string.assistant_agent_sign_in_failed), now.why, -1, true, null, null,
                    context.getString(R.string.assistant_try_again), () -> accounts.begin(agent), false).closes(accounts::cancel);
        }
    }

    private boolean isSignedOut(@NonNull CodingAgent agent) {
        return Boolean.FALSE.equals(accounts.signedIn(agent));
    }

    private void onAccounts() {
        render();
        modelMenu.onAgents(agentsNow());
    }

    private void onAgentModels() {
        updateChip();
        modelMenu.onAgents(agentsNow());
    }

    /** The code of the sign-in page, as the user copied it. */
    private void pasteCode() {
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData copied = clipboard == null ? null : clipboard.getPrimaryClip();
        String code = copied == null || copied.getItemCount() == 0 ? null : com.termux.app.assistant.link.SignInScreen.code(copied.getItemAt(0).getText());
        if (code == null) AppNotice.show(context, context.getString(R.string.assistant_agent_no_code));
        else accounts.giveCode(code);
    }

    @Nullable
    private AssistantNoticeView.Content modelNotice() {
        AssistantModelStatus.Snapshot snap = snapshot;
        // An agent brings its own model.
        if (snap == null || conversation.snapshot().agent != null) return null;
        AssistantModelStatus.Entry def = snap.defaultModel;
        AssistantModelPresenter.Failure failure = failures.get(def.modelId);
        if (failure == null) failure = AssistantModelPresenter.Failure.NONE;
        String name = modelName(def.modelId, false);
        Runnable choose = this::openModelMenu;
        Runnable tryAgain = () -> {
            failures.remove(def.modelId);
            if (def.state.kind == AssistantModelStatus.Kind.DOWNLOADED) status.load(r -> render());
            else status.download(def.modelId, r -> render());
            updateNotice();
        };
        AssistantModelStatus.Kind kind = def.state.kind;
        if (failure == AssistantModelPresenter.Failure.NO_MEMORY && kind != AssistantModelStatus.Kind.READY) {
            boolean e2bReady = snap.gemmaE2b.state.kind == AssistantModelStatus.Kind.DOWNLOADED
                && !AssistantModelStatus.sameModel(def.modelId, AssistantModelStatus.MODEL_E2B);
            return new AssistantNoticeView.Content(
                context.getString(R.string.assistant_error_memory_named, name),
                context.getString(e2bReady ? R.string.assistant_error_memory_body
                    : R.string.assistant_error_memory_body_plain), -1, true,
                e2bReady ? context.getString(R.string.assistant_use_e2b) : null,
                e2bReady ? () -> {
                    failures.remove(def.modelId);
                    status.setDefaultAssistantModel(AssistantModelStatus.MODEL_E2B, r -> status.load(l -> render()));
                } : null,
                context.getString(R.string.assistant_try_again), tryAgain, false);
        }
        if ((kind == AssistantModelStatus.Kind.NONE || kind == AssistantModelStatus.Kind.NOT_DOWNLOADED)
            && failure == AssistantModelPresenter.Failure.DOWNLOAD_FAILED) {
            return new AssistantNoticeView.Content(context.getString(R.string.assistant_notice_failed_title),
                context.getString(R.string.assistant_notice_failed_body), -1, true,
                context.getString(R.string.assistant_choose_model), choose,
                context.getString(R.string.assistant_try_again), tryAgain, false);
        }
        if ((kind == AssistantModelStatus.Kind.NONE || kind == AssistantModelStatus.Kind.NOT_DOWNLOADED)
            && failure == AssistantModelPresenter.Failure.NO_SPACE) {
            return new AssistantNoticeView.Content(context.getString(R.string.assistant_notice_space_title, name),
                context.getString(R.string.assistant_notice_space_body), -1, true,
                context.getString(R.string.assistant_free_up_space), this::freeUpSpace,
                context.getString(R.string.assistant_try_again), tryAgain, false);
        }
        switch (kind) {
            case REMOTE_NOT_SET_UP:
                return new AssistantNoticeView.Content(context.getString(R.string.assistant_notice_remote_title),
                    context.getString(R.string.assistant_notice_remote_body), -1, false,
                    context.getString(R.string.assistant_choose_model), choose, null, null, false);
            case NONE:
            case NOT_DOWNLOADED:
                return new AssistantNoticeView.Content(context.getString(R.string.assistant_notice_no_model_title),
                    context.getString(R.string.assistant_notice_no_model_body), -1, false,
                    context.getString(R.string.assistant_choose_model), choose,
                    context.getString(R.string.assistant_download), this::downloadE2b, true);
            case DOWNLOADING: {
                int percent = def.state.percent;
                return new AssistantNoticeView.Content(context.getString(R.string.assistant_notice_downloading_title, name),
                    percent >= 0 ? context.getString(R.string.assistant_notice_percent, percent) : "", Math.max(percent, 0), false,
                    null, null, context.getString(R.string.assistant_cancel), () -> cancelDownload(def.modelId), false);
            }
            default:
                return null;
        }
    }

    private void downloadE2b() {
        status.setDefaultAssistantModel(AssistantModelStatus.MODEL_E2B,
            r -> status.download(AssistantModelStatus.MODEL_E2B, result -> {
                if (!result.ok) noteFailure(AssistantModelStatus.MODEL_E2B, result);
                render();
            }));
    }

    private void noteFailure(@NonNull String modelId, @NonNull AssistantModelStatus.ActionResult result) {
        String text = (result.code + " " + result.message).toLowerCase(Locale.ROOT);
        failures.put(modelId, text.contains("space") || text.contains("storage") ? AssistantModelPresenter.Failure.NO_SPACE
            : text.contains("memory") ? AssistantModelPresenter.Failure.NO_MEMORY
            : AssistantModelPresenter.Failure.DOWNLOAD_FAILED);
        failuresChanged();
    }

    private void failuresChanged() {
        if (snapshot != null) modelMenu.onModels(snapshot);
    }

    // ------------------------------------------------------------------- model menu

    @Override
    public void onModel(@NonNull View at) {
        openModelMenu(onField(at));
    }

    /** How full the chat is, or what it cost, is read. */
    private void onMeter() {
        updateChip();
        modelMenu.onChat(conversation.snapshot().agent == null ? meter.reading() : null);
    }

    /** Which agents are installed is looked up beside the page, and the open list shows what came of it. */
    private void lookForAgents() {
        if (!agentSettings.isOn()) {
            agentsHere = java.util.Collections.emptyList();
            return;
        }
        List<CodingAgent> found = new ArrayList<>();
        away(() -> found.addAll(OtherAgentSettings.present()), () -> {
            agentsHere = found;
            AgentPick picked = agentSettings.picked();
            conversation.setNext(picked != null && found.contains(picked.kind) ? picked : null);
            for (CodingAgent each : found) if (accounts.signedIn(each) == null) accounts.look(each);
            // Each starts a program for it: only for who looks at the list.
            if (modelMenu.isShowing()) for (CodingAgent each : found) if (!isSignedOut(each)) agentModels.look(each);
            modelMenu.onAgents(agentsNow());
        });
    }

    @NonNull
    private AssistantModelMenu.Agents agentsNow() {
        StartedAgent now = conversation.snapshot().agent;
        Map<CodingAgent, List<com.termux.app.assistant.link.AgentModel>> models = new java.util.EnumMap<>(CodingAgent.class);
        for (CodingAgent each : agentsHere) {
            List<com.termux.app.assistant.link.AgentModel> its = agentModels.of(each);
            if (its != null) models.put(each, its);
        }
        return new AssistantModelMenu.Agents(agentsHere, now == null ? null : now.pick(), accounts.signedOut(), models);
    }

    @Override
    public void chooseAgent(@NonNull AgentPick pick) {
        if (pick.model != null) uses(UsedModels.of(pick.kind, pick.model));
        answersWith(pick);
    }

    /** {@code next} is chosen: with the one it takes the place of, it is at the head of the list from now on. */
    private void uses(@NonNull String next) {
        StartedAgent now = conversation.snapshot().agent;
        String model = snapshot == null ? "" : snapshot.defaultModel.modelId;
        if (now != null) {
            if (now.model != null) usedModels.use(UsedModels.of(now.kind, now.model));
        } else if (AssistantModelPresenter.isRemote(model)) {
            usedModels.use(UsedModels.online(model.substring(TaiFunctionModels.REMOTE_PREFIX.length())));
        } else if (!model.isEmpty() && AssistantModelPresenter.selectable(snapshot.defaultModel.state)) {
            usedModels.use(UsedModels.local(model));
        }
        usedModels.use(next);
    }

    @NonNull
    @Override
    public List<String> used() {
        return usedModels.all();
    }

    @Nullable
    @Override
    public String thinking() {
        return new AssistantAgentSettings(context.getApplicationContext()).thinking();
    }

    @Override
    public void setThinking(@Nullable String level) {
        StartedAgent now = conversation.snapshot().agent;
        if (now != null) {
            AgentPick next = new AgentPick(now.kind, now.model, level), later = agentSettings.picked();
            // An older chat with another model than new ones have: the level is that chat's alone.
            boolean its = conversation.snapshot().chatId > 0L && (later == null || later.kind != now.kind || !java.util.Objects.equals(later.model, now.model));
            if (its) conversation.setAgentPick(next);
            else answersWith(next);
            modelMenu.onAgents(agentsNow());
        } else {
            SettingsRegistry.Change change = registry().set(SettingDeclarations.ASSISTANT_THINKING.id,
                level == null ? TERMUX_APP.ASSISTANT_DEFAULT : level).change();
            if (change != null) LauncherSettings.applier().apply(change);
        }
        updateChip();
    }

    @Override
    public void searches(boolean focused) {
        typingFocusChanged(focused);
    }

    @Override
    public boolean onKeyboard(float rawX, float rawY) {
        return host.onKeyboard(rawX, rawY);
    }

    /**
     * Chats are held with {@code pick} from now on, or with the Assistant for null. A chat stays whose it is: it goes on with
     * another model of its agent, and is left for a new one where another is to answer.
     */
    private void answersWith(@Nullable AgentPick pick) {
        Conversation.Snapshot now = conversation.snapshot();
        agentSettings.setPicked(pick);
        conversation.setNext(pick);
        if (pick != null) {
            accounts.look(pick.kind);
            conversation.setAgentPick(pick);
        }
        boolean leaves = now.chatId > 0L && (now.agent == null ? pick != null : pick == null || now.agent.kind != pick.kind);
        if (leaves) {
            leaveChat();
            conversation.newChat();
            conversation.setFolder(now.folder);
        }
        offerSummary();
    }

    private void openModelMenu() {
        openModelMenu(onDock(LauncherToolRegistry.TOOL_ASSISTANT_MODEL));
    }

    private void openModelMenu(@NonNull AssistantPopupCard.Anchor at) {
        Conversation.Snapshot chat = conversation.snapshot();
        if (chat.agent != null && !chat.agent.usersOwn()) {
            agentCard(chat, chat.agent, at);
            return;
        }
        AssistantModelStatus.Snapshot snap = snapshot;
        if (snap == null || modelMenu.isShowing()) return;
        Context app = context.getApplicationContext();
        TaiRemoteSettings settings = new TaiRemoteSettings(app);
        String address = settings.baseUrl();
        if (!address.equals(onlineModelsOf)) onlineModels = null;
        AssistantCardList about = chat.agent == null ? null : onAgent(new AssistantCardList(context, palette), chat, chat.agent);
        modelMenu.show(context, at, snap, online(settings), agentsNow(), about == null || about.view.getChildCount() == 0 ? null : about.view,
            chat.agent == null ? meter.reading() : null, palette);
        lookForAgents();
        if (!settings.isConfigured()) return;
        askService(() -> {
            TaiRemoteSettings asked = new TaiRemoteSettings(app);
            List<String> ids = TaiRemoteProvider.clientFor(app, asked.connection()).listModels().ids;
            if (!ids.isEmpty()) modelMenu.name(online(asked, ids));
            main.post(() -> {
                TaiRemoteSettings now = new TaiRemoteSettings(app);
                if (!address.equals(now.baseUrl())) return;
                // A service that cannot be reached now has not lost its models.
                if (!ids.isEmpty() || onlineModels == null) onlineModels = ids;
                onlineModelsOf = address;
                modelMenu.onOnline(online(now));
            });
        });
    }

    /** Who answers in an agent's chat, where, and where else the conversation can go on. */
    private void agentCard(@NonNull Conversation.Snapshot chat, @NonNull StartedAgent agent, @NonNull AssistantPopupCard.Anchor at) {
        String title = StartedAgent.title(agent.kind, agent.name);
        AssistantCardList list = onAgent(new AssistantCardList(context, palette).title(title), chat, agent);
        if (chat.startedIn != null) {
            list.row(R.drawable.ic_assistant_back, chat.startedIn.isEmpty() ? context.getString(R.string.assistant_chat_title_new) : chat.startedIn,
                context.getString(R.string.assistant_agent_from), 0, () -> {
                    popup.dismiss();
                    openChat(agent.parent);
                });
        }
        popup.show(list.view, at, LATER_DP, title, palette, null);
    }

    /** Where {@code agent} works, and the ways to its conversation in a terminal and to a sign-in. */
    @NonNull
    private AssistantCardList onAgent(@NonNull AssistantCardList list, @NonNull Conversation.Snapshot chat, @NonNull StartedAgent agent) {
        // One that says whether it is signed in has that over the field when it is not.
        if (agent.kind.asksSignedIn() == null) {
            list.row(R.drawable.ic_ms_open_in_new, context.getString(R.string.assistant_agent_sign_in),
                context.getString(R.string.assistant_agent_account, agent.kind.account()), 0, () -> {
                    popup.dismiss();
                    accounts.begin(agent.kind);
                });
        }
        if (chat.chatId <= 0L) return list;
        if (chat.folder != null) {
            list.note(AssistantFolderCard.shown(chat.folder, home));
        }
        // Before its first word its conversation has no name to go on by.
        boolean ends = agent.session != null && !chat.generatingHere;
        list.row(R.drawable.ic_ms_terminal, context.getString(R.string.assistant_agent_terminal),
            context.getString(ends ? R.string.assistant_agent_terminal_note : R.string.assistant_agent_terminal_later), 0, !ends ? null : () -> {
                popup.dismiss();
                OtherAgents agents = engine.others();
                boolean[] opened = new boolean[1];
                away(() -> opened[0] = agents != null && agents.openInTerminal(agent), () -> {
                    if (!opened[0]) AppNotice.show(context, context.getString(R.string.assistant_agent_terminal_failed));
                });
            });
        return list;
    }

    /** Beside {@link #io}: a service may take its time, and the chats are kept there. */
    private static void askService(@NonNull Runnable request) {
        Thread thread = new Thread(request, "assistant-service");
        thread.setDaemon(true);
        thread.start();
    }

    @NonNull
    private AssistantModelMenu.Online online(@NonNull TaiRemoteSettings settings) {
        return online(settings, onlineModels);
    }

    @NonNull
    private static AssistantModelMenu.Online online(@NonNull TaiRemoteSettings settings, @Nullable List<String> all) {
        return new AssistantModelMenu.Online(settings.isConfigured(), settings.modelId(), settings.usedModels(), all);
    }

    @Override
    public void chooseOnline(@NonNull String id) {
        uses(UsedModels.online(id));
        answersWith(null);
        Context app = context.getApplicationContext();
        new TaiRemoteSettings(app).setModelId(id);
        status.setDefaultAssistantModel(TaiFunctionModels.REMOTE_PREFIX + id, r -> render());
        askService(() -> {
            TaiRemoteSettings now = new TaiRemoteSettings(app);
            if (now.probedImages() == null) TaiRemoteProvider.learnImages(app, now.connection());
        });
    }

    @Override
    public void openService() {
        open(SettingsActivity.createFragmentIntent(context, TaiRemotePreferencesFragment.class, R.string.tai_remote_screen_title));
    }

    @Override
    public void openAiSettings() {
        open(SettingsActivity.createFragmentIntent(context, TaiPreferencesFragment.class, R.string.trmx_settings_group_ai));
    }

    @NonNull
    @Override
    public Map<String, AssistantModelPresenter.Failure> failures() {
        return failures;
    }

    @Override
    public void choose(@NonNull String modelId) {
        uses(UsedModels.local(modelId));
        answersWith(null);
        status.setDefaultAssistantModel(modelId, r -> {
            failures.remove(modelId);
            status.load(l -> {
                if (!l.ok && isMemory(l)) failures.put(modelId, AssistantModelPresenter.Failure.NO_MEMORY);
                failuresChanged();
                render();
            });
        });
    }

    @Override
    public void download(@NonNull String modelId) {
        failures.remove(modelId);
        status.download(modelId, r -> {
            if (!r.ok) noteFailure(modelId, r);
            render();
        });
    }

    @Override
    public void cancelDownload(@NonNull String modelId) {
        userCancelled.add(modelId);
        status.cancelDownload(modelId, null);
    }

    @Override
    public void loadAgain(@NonNull String modelId) {
        failures.remove(modelId);
        status.load(l -> {
            if (!l.ok && isMemory(l)) failures.put(modelId, AssistantModelPresenter.Failure.NO_MEMORY);
            failuresChanged();
            render();
        });
    }

    @Override
    public void freeUpSpace() {
        Intent intent = new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS);
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
        } catch (RuntimeException ignored) {
        }
    }

    // -------------------------------------------------------------------------- dictation

    @Override
    public void onFieldFocused(boolean focused) {
        // It writes in the chat, so the list over that one goes.
        if (focused && screen.chatsOpen()) closeChats();
        screen.setFieldFocused(focused);
        updateFace();
        typingFocusChanged(focused);
    }

    /** The field was tapped while it already held focus: the launcher's keyboard comes back if it was lowered. */
    @Override
    public void onFieldTapped() {
        if (screen.fieldFocused()) typingFocusChanged(true);
    }

    /**
     * One of the page's fields took or lost focus: the launcher's keyboard comes up for it and
     * takes the keys, or the claim is recomputed without it. The phone's keyboard never opens here.
     */
    private void typingFocusChanged(boolean focused) {
        host.fieldFocusChanged(focused);
    }

    @Nullable
    private Activity activity() {
        Context c = context;
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    @Override
    public void onMic() {
        if (dictation.isActive()) return;
        composerNotice = null;
        // Dictating before it starts: listening drops the field's focus, and the page must not pass through Idle on the way.
        screen.setDictating(true);
        AssistantDictation.Start result = dictation.start(new AssistantDictation.Callback() {
            @Override public void onListening() {
                chatView.composer().setListening(true);
                hideKeyboard();
            }

            @Override public void onLevel(float level) {
                chatView.composer().setLevel(level);
            }

            @Override public void onText(@NonNull String heard) {
                chatView.composer().setListeningText(heard);
            }

            @Override public void onFinished(@NonNull String text, boolean cancelled, boolean failed, @Nullable String why) {
                chatView.composer().setListening(false);
                screen.setDictating(false);
                updateFace();
                if (cancelled) return;
                // What stopped it, as the keyboard's dictation says it; what was heard before is still used.
                if (why != null) AppNotice.show(context, R.drawable.ic_rl_mic, context.getString(R.string.voice_input_stopped, why), true);
                if (text.isEmpty()) {
                    if (!failed) AppNotice.show(context, R.drawable.ic_rl_mic, context.getString(R.string.assistant_didnt_catch), false);
                    return;
                }
                chatView.composer().insertDictation(text);
            }
        });
        screen.setDictating(result == AssistantDictation.Start.STARTED);
        updateFace();
        if (result == AssistantDictation.Start.NO_PERMISSION) showMicNotice();
        else if (result == AssistantDictation.Start.NO_SPEECH_MODEL) showSpeechNotice();
        else if (result == AssistantDictation.Start.FAILED) {
            AppNotice.show(context, R.drawable.ic_rl_mic, context.getString(R.string.voice_input_mic_unavailable), true);
        }
        updateNotice();
    }

    private void showMicNotice() {
        Activity activity = activity();
        boolean asked = prefs().getBoolean(KEY_MIC_ASKED, false);
        boolean rationale = activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity,
            Manifest.permission.RECORD_AUDIO);
        Runnable notNow = () -> {
            composerNotice = null;
            updateNotice();
        };
        if (!asked || rationale) {
            com.termux.ai.TaiRemoteSpeech.Service online = com.termux.ai.TaiRemoteSpeech.picked(context);
            composerNotice = new AssistantNoticeView.Content(context.getString(R.string.assistant_mic_title),
                online == null ? context.getString(R.string.assistant_mic_body)
                    : context.getString(R.string.assistant_mic_body_online, online.name), -1, false, null, null,
                context.getString(R.string.assistant_mic_allow), () -> {
                    prefs().edit().putBoolean(KEY_MIC_ASKED, true).apply();
                    Activity a = activity();
                    if (a == null) return;
                    micRequestPending = true;
                    ActivityCompat.requestPermissions(a, new String[] {Manifest.permission.RECORD_AUDIO}, REQUEST_MIC);
                }, false).closes(notNow);
        } else {
            composerNotice = new AssistantNoticeView.Content(context.getString(R.string.assistant_mic_off_title),
                context.getString(R.string.assistant_mic_off_body), -1, false, null, null,
                context.getString(R.string.assistant_open_settings), () -> {
                    Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.getPackageName(), null));
                    if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        context.startActivity(intent);
                    } catch (RuntimeException ignored) {
                    }
                }, false).closes(notNow);
        }
    }

    /** No speech model on the phone: the question Dictation asks everywhere, on the page's notice. */
    private void showSpeechNotice() {
        FirstUse.Need need = FirstUse.need(context, TaiFunction.VOICE_TYPING);
        Runnable close = () -> {
            composerNotice = null;
            updateNotice();
        };
        if (need.stand == FirstUse.Stand.COMING) {
            AppNotice.show(context, R.drawable.ic_rl_mic,
                FirstUse.coming(context, TaiFunction.VOICE_TYPING, need), false);
            return;
        }
        Activity over = activity();
        if (over != null && FirstUse.asksLanguages(need)) {
            com.termux.app.fragments.settings.termux.TaiSpeechLanguagesSheet.askToDictate(over,
                context.getString(R.string.flow_ai_none), () -> {});
            return;
        }
        boolean never = need.stand == FirstUse.Stand.NEVER;
        composerNotice = new AssistantNoticeView.Content(context.getString(never
                ? R.string.first_use_dictation_never : R.string.first_use_dictation_title),
            never ? "" : FirstUse.dictationBody(context, need), -1, false, null, null,
            never ? null : context.getString(R.string.assistant_download), never ? null : () -> {
                close.run();
                FirstUse.download(context, TaiFunction.VOICE_TYPING);
            }, true).closes(close);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
        View field = chatView.composer().field();
        if (imm != null) imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
        dropFieldFocus(field);
    }

    /**
     * Takes the focus off the field and parks it on the page, so the window cannot hand it straight
     * back to the first focusable view (the field itself). The typed text stays.
     */
    private void dropFieldFocus(@NonNull View field) {
        field.clearFocus();
        if (!field.hasFocus() || !(page instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) page;
        int before = group.getDescendantFocusability();
        group.setFocusableInTouchMode(true);
        // The page holds focus only to keep it off the field: it draws no focus highlight.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) group.setDefaultFocusHighlightEnabled(false);
        group.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        group.requestFocus();
        group.setDescendantFocusability(before);
    }

    @Nullable AssistantScreen.Screen screenForTest() {
        return appliedScreen == null ? null : appliedScreen.screen;
    }

    /** Puts the page on its Conversation screen without a chat behind it. */
    void conversationShownForTest() {
        screen.setThreadEmpty(false);
        updateScreen();
    }

    boolean watchesKeyboard() {
        return screen.watchesKeyboard() || chatsView.isSearchTyping();
    }

    /** The keyboard was seen up for the chats' search. */
    private boolean searchHadKeys;

    /**
     * The page was laid out or its keyboard ride moved: the launcher's keyboard going down on a path
     * that never asked the page (its own key, another Back consumer) ends the typing, the focus
     * drops and Idle shows again. Never before the keyboard was seen up with the field focused, so
     * a layout between the focus and the keyboard's rise leaves the field alone.
     */
    void keyboardMayHaveChanged() {
        boolean up = host.keyboardUp();
        if (screen.onKeyboard(up)) dropFieldFocus(chatView.composer().field());
        if (!chatsView.isSearchTyping()) searchHadKeys = false;
        else if (up) searchHadKeys = true;
        else if (searchHadKeys) dropFieldFocus(chatsView.search());
    }

    @Override
    public void onCancelDictation() {
        screen.setDictating(false);
        updateFace();
        dictation.cancel();
    }

    @Override
    public void onDoneDictation() {
        screen.setDictating(false);
        updateFace();
        dictation.stop(true);
    }
}
