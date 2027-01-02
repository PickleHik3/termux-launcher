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
import android.view.inputmethod.InputMethodManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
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
import com.termux.app.assistant.link.CodingAgent;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.termux.TaiPreferencesFragment;
import com.termux.app.fragments.settings.termux.TaiRemotePreferencesFragment;
import com.termux.app.launcher.notifications.LauncherNotificationAccess;
import com.termux.launcherctl.LauncherCtlNotificationListener;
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
 * sent and held, the Chats card) and passes the person's actions to it, and it runs the model
 * chip, notice and sheet, and dictation. It listens only while the page is on
 * screen; an answer that kept going meanwhile is read again (its live text included) when the
 * page returns.
 */
final class AssistantPageController implements Conversation.Observer, AssistantModelStatus.Observer,
    AssistantChatView.Listener, AssistantComposer.Listener, AssistantThreadAdapter.Actions,
    AssistantModelMenu.Host, AssistantModelMenu.Installs {

    static final String PREFS = com.termux.ai.AgentAnswers.PREFS;
    /** The microphone's permission was asked for before. */
    private static final String KEY_MIC_ASKED = "mic_asked";
    private static final int REQUEST_MIC = 0x4153;
    /** How long a delete can be undone: as long as its notice holds, and it may first wait for another to end. */
    private static final long UNDO_MS = AppNoticeHostView.HOLD_UNDO_MS + AppNoticeHostView.HOLD_LONG_MS;

    private final Context context;
    /** What Back has to know, and its next step. */
    private final AssistantScreen screen = new AssistantScreen();
    /** The launcher's settings registry, fetched once per page: render, Apply and Undo reuse it. */
    @Nullable private SettingsRegistry deviceRegistry;
    private final View page;
    private final PageHost host;
    /** What the page has of the Dock; null where it stands without one. */
    @Nullable private final PageDock dock;
    private final Page self;
    private final AssistantChatView chatView;
    private final AssistantEngine engine;
    private final Conversation conversation;
    private final AssistantModelStatus status;
    private final AssistantDictation dictation;
    private final AssistantContextWindow window;
    private final AssistantOffersController offers;
    private final AssistantTerminalStage stage;
    /** One card stands over the page at a time, and the chats under it at the most. */
    private final AssistantPopupCard popup, chatsPopup;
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
    /** The user went to give notification access for the dots: the card that says they show nothing may be out of date. */
    private boolean allowsDots;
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
    /** Those the store has and the user has not. */
    @NonNull private List<CodingAgent> agentsInStore = java.util.Collections.emptyList();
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
                            @NonNull Shade shade, @NonNull AssistantUi.Palette palette) {
        this(context, page, host, self, chatView, shade, palette, null);
    }

    /** {@code conversation} null builds the page's own, over the app's engine and chat store. */
    AssistantPageController(@NonNull Context context, @NonNull View page, @NonNull PageHost host,
                            @NonNull Page self, @NonNull AssistantChatView chatView,
                            @NonNull Shade shade, @NonNull AssistantUi.Palette palette,
                            @Nullable Conversation conversation) {
        this.context = context;
        this.page = page;
        this.host = host;
        dock = host.dock();
        this.self = self;
        this.chatView = chatView;
        this.shade = shade;
        this.palette = palette;
        Context app = context.getApplicationContext();
        engine = AssistantEngine.getInstance(app);
        status = AssistantModelStatus.getInstance(app);
        dictation = new AssistantDictation(app);
        window = new AssistantContextWindow(app);
        this.conversation = conversation != null ? conversation
            : new Conversation(AssistantChatStore.getInstance(app), engine, AssistantAnswers.shared(), Conversation.memoryIn(prefs()),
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
        stage = new AssistantTerminalStage(terminal, AssistantShells.shared(), this::scheduleRender);
        chatView.setTerminal(terminal);
        terminal.setActions(this::openTerminal, stage::dismiss);
        AssistantPopupCard.Under under = new AssistantPopupCard.Under() {
            @NonNull @Override public AssistantGlass.Body body() { return shade.cardBody(); }
            @Override public void onCard() { AssistantPageController.this.onCard(); }
            @Override public void cardLies(@Nullable android.graphics.RectF at, float cornerPx) { shade.setCardLies(at, cornerPx); }
        };
        chatsPopup = new AssistantPopupCard(page, under);
        popup = new AssistantPopupCard(page, chatsPopup.over(under));
        sharePicker = new AssistantSharePicker(popup);
        modelMenu = new AssistantModelMenu(popup, this, this);
        notifications = new AssistantMissedSource(app);
        missedOffer = new AssistantMissedOffer(notifications, io, this::offerSummary);
        appIcons = new AssistantAppIcons(AssistantUi.dp(context, AssistantThreadAdapter.APP_ICON_DP), io);
        home = new java.io.File(com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH);
        attachments = new AssistantAttachments(context, AssistantUi.dp(context, AssistantAttachments.Strip.SIDE_DP), io);
        attachments.listen(activityOf(context), this::take);
        attachCard = new AssistantAttachCard(popup, new Attaches());
        folderCard = new AssistantFolderCard(popup, home, new Folders());
        chatsCard = new AssistantChatsCard(chatsPopup, new EveryChat());
        chatActions = new AssistantChatActions(context, popup, engine, new Chats());
        projectAsk = new AssistantProjectAsk(context, engine::knowledge, home, AssistantPageController.this::away, this::updateNotice);
        meter = new AssistantChatMeter(new AssistantChatMeter.Source() {
            @Override public com.termux.app.assistant.usage.ContextUsage context(long chatId) { return engine.contextUsage(chatId); }
            @NonNull @Override public com.termux.app.assistant.usage.UsageTotals spent(long chatId) { return engine.usage().ofChat(chatId); }
        }, AssistantPageController::askService, main::post, this::onMeter);
        firstSteps = new AssistantFirstSteps(context, chatView, new FirstPage(), AssistantPageController::askService, main::post);
        chatView.setListener(this);
        chatView.setEachFrame(() -> {
            chatsPopup.follow();
            popup.follow();
        });
        chatView.composer().setListener(this);
    }

    void applyPalette(@NonNull AssistantUi.Palette p) {
        palette = p;
        chatView.applyPalette(p);
        firstSteps.applyPalette(p);
    }

    // ---------------------------------------------------------------------- lifecycle

    void onShown() {
        if (shown) return;
        shown = true;
        arrives = true;
        // Called over another place it shows the field alone: how a chat ended is not seen by that.
        AssistantStatus.shared().setOnPage(!calls);
        AssistantInbox.shared().addListener(inbox);
        engine.addListener(engineListener);
        // Watched while away for a held question: taken again, so the state is told afresh and
        // a download that ended meanwhile is noted against the last state the page drew.
        status.removeObserver(this);
        status.addObserver(this);
        stage.onShown();
        AssistantShells.shared().setSharedChanged(this::scheduleRender);
        // Settings may have changed what was said of the folder; one the chat has only now is looked at below.
        projectAsk.look();
        conversation.attach();
        chatsCard.prepare();
        // They may have been switched off, or installed, meanwhile.
        conversation.setNext(agentSettings.picked());
        firstSteps.look();
        lookForAgents();
        accounts.setObserver(this::onAccounts);
        agentModels.setObserver(this::onAgentModels);
        com.termux.app.install.InstallRun.get(context).addListener(installs);
        CodingAgent coming = agentSettings.coming();
        installing = coming != null && AgentInstalls.runs(context, coming) ? coming : null;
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
        // Called on the page, by a Dock with no room for the field, and left with nothing asked.
        if (inDock == null) endCall();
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
        com.termux.app.install.InstallRun.get(context).removeListener(installs);
        agentModels.setObserver(null);
        engine.removeListener(engineListener);
        page.removeCallbacks(steps);
        screen.setDictating(false);
        engine.releaseSettingsLookup();
        // A question held for a model on its way (downloading, loading) is sent when it is ready,
        // shown or not; otherwise the page stops watching the model.
        if (!watchesModelAway(conversation.awaitingModel(), snapshot)) status.removeObserver(this);
        if (dictation.isActive()) dictation.cancel();
        popup.dismiss();
        chatsCard.close();
        missedOffer.onHidden();
        appIcons.clear();
        conversation.detach();
    }

    /** The page is gone from the wall: no listener survives. */
    void release() {
        status.removeObserver(this);
        attachments.release();
    }

    /** The window regained focus: a permission dialog this page raised may have been answered. */
    void onWindowFocusGained() {
        sumUpOnceAllowed();
        if (allowsDots) {
            allowsDots = false;
            render();
        }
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

    @NonNull
    private String says(@NonNull Conversation.Work work) {
        return context.getString(work == Conversation.Work.ASKS ? R.string.assistant_chat_asks : R.string.assistant_chat_works);
    }

    /** What a chat whose question was put off says. */
    @NonNull
    private String waitsUntil(long untilMs) {
        String time = android.text.format.DateFormat.getTimeFormat(context).format(new Date(untilMs));
        boolean today = AssistantChatGroups.daysAgo(untilMs, System.currentTimeMillis(), TimeZone.getDefault()) == 0;
        return context.getString(today ? R.string.assistant_inbox_until : R.string.assistant_inbox_until_tomorrow, time);
    }

    @NonNull
    private String whenLabel(long updatedMs, long now) {
        TimeZone zone = TimeZone.getDefault();
        switch (AssistantChatGroups.dayOf(updatedMs, now, zone)) {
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

    /** The cards of work the user opened or folded; not saved, so a chat opens with each folded. */
    private final java.util.Map<String, Boolean> opened = new java.util.HashMap<>();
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
        meter.writes(snap.chatId, snap.generatingId);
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
        AssistantAnswers.Asked asked = snap.asked;
        boolean askedBefore = chatView.composer().isAsking();
        chatView.composer().setQuestion(asked == null ? null
            : new AssistantAskView.Question(asked.messageId, asked.step, asked.what, rc.modelName, asked.agent));
        if (asked != null) {
            chatView.setAsked(asked.messageId);
            String question = asked.messageId + "." + asked.step;
            // Felt once, by who has the page before them.
            if (ticked.add(question) && shown && !arrives && page.hasWindowFocus()) page.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
        }
        arrives = false;
        if (asked != null && !askedBefore) makeRoomToAnswer();
        stepFirst(snap, rows.isEmpty());
        updateChip();
        updateNotice();
        tellOnDevice(snap);
        // An answer the store still calls streaming that nobody is writing: read it as the store has it.
        if (!renderScheduled) conversation.rereadStale(snap);
    }

    /** A command waits for the user's word: with nothing being typed the keyboard goes, which would cover the buttons. */
    private void makeRoomToAnswer() {
        if (!screen.fieldFocused() || !chatView.composer().text().isEmpty()) return;
        hideKeyboard();
        // Also one that was up before the field was tapped.
        host.lowerKeyboard();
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
        if (missing == AssistantMissed.Kind.NO_ACCESS) {
            openNotificationAccess();
            return;
        }
        open(SettingsActivity.createFragmentIntent(context, TaiRemotePreferencesFragment.class, R.string.tai_remote_screen_title));
    }

    @Override
    public void allowDots() {
        allowsDots = true;
        openNotificationAccess();
    }

    private void openNotificationAccess() {
        // Android 9 and 10 know only the list of every app.
        for (Intent intent : new Intent[] {LauncherNotificationAccess.detailSettingsIntent(context),
                LauncherNotificationAccess.listSettingsIntent()}) {
            try {
                open(intent);
                return;
            } catch (RuntimeException ignored) {
                // The next one, then the notice.
            }
        }
        AppNotice.show(context, R.string.termux_app_launcher_notification_access_unavailable);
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
        long chat = sharingChat();
        List<OpenTerminal> shared = AssistantShells.shared().sharedWith(chat), others = new ArrayList<>();
        Set<TerminalSession> asked = calls || chat <= 0L ? null : seenIn.get(AssistantShells.NEW_CHAT);
        // The chat has its number from its first question on, and what was shown goes with it.
        if (asked != null) for (OpenTerminal each : shared) {
            if (!asked.contains(each.shell)) continue;
            seenIn.remove(AssistantShells.NEW_CHAT);
            seenIn.put(chat, asked);
            break;
        }
        Set<TerminalSession> seen = seenIn.get(chat);
        for (OpenTerminal each : shared) if (seen == null || !seen.contains(each.shell)) others.add(each);
        boolean offered = takesFiles();
        chatView.composer().setShares(offered, others);
        chatView.composer().setScreen(offered && (others.size() < shared.size() || screenPicture != null && attached.contains(screenPicture)));
    }

    // ------------------------------------------------------------------------------- open in a place's Dock

    /** Who has the chat open in a Dock; null on the page. */
    @Nullable private AssistantPageView.InDock inDock;
    /** It was called for a question about the screen, and nothing was sent yet; and the chat that was open before. */
    private boolean calls;
    private long calledFrom;
    /** The terminals each called chat sees, which stand as one in its row. */
    private final Map<Long, Set<TerminalSession>> seenIn = new HashMap<>();
    /** The picture of what was no terminal on that screen, among {@link #attached}. */
    @Nullable private java.io.File screenPicture;
    @Nullable private AssistantSeen sees;

    /** {@code calls}: for a question, not to look at a chat. */
    void setInDock(@Nullable AssistantPageView.InDock dock, boolean calls) {
        popup.dismiss();
        chatsCard.close();
        inDock = dock;
        this.calls = calls;
        AssistantPopupCard.Shelf shelf = dock == null ? null : new AssistantPopupCard.Pile(chatView::setCard);
        popup.setShelf(shelf);
        chatsPopup.setShelf(shelf);
        if (shown) AssistantStatus.shared().setOnPage(!calls);
    }

    /** A new chat for a question about {@code seen}: it reads those terminals, and the chat before comes back when nothing is asked. */
    void beginCall(@NonNull AssistantSeen seen) {
        // Also from a Dock with no room for the field: then it is called on the page.
        calls = true;
        conversation.restore();
        calledFrom = conversation.openChatId();
        if (calledFrom > 0L) {
            leaveChat();
            conversation.newChat();
        }
        sees = seen;
        Set<TerminalSession> shells = new HashSet<>();
        // Its own terminal is all there is in the sandbox.
        if (takesFiles() && !conversation.snapshot().sandbox) for (OpenTerminal each : seen.terminals) {
            // One they shared themselves stays when the screen is taken back.
            if (isShared(each)) continue;
            AssistantShells.shared().share(AssistantShells.NEW_CHAT, each);
            shells.add(each.shell);
        }
        seenIn.put(AssistantShells.NEW_CHAT, shells);
        renderShares();
    }

    private static boolean isShared(@NonNull OpenTerminal terminal) {
        for (OpenTerminal each : AssistantShells.shared().sharedWith(AssistantShells.NEW_CHAT)) if (each.shell == terminal.shell) return true;
        return false;
    }

    /** The picture of what is no terminal on that screen; false when nobody asks about it any more. */
    boolean callSees(@NonNull AssistantSeen seen, @NonNull java.io.File picture) {
        // A model that reads words alone has no use for it.
        if (!calls || seen != sees || !takesFiles() || !engine.seesPictures(conversation.snapshot().agent != null)
            || attached.size() >= AssistantAttachments.MOST) return false;
        screenPicture = picture;
        attach(java.util.Collections.singletonList(picture));
        renderShares();
        return true;
    }

    /** They look at a chat now, sent or opened. */
    private void endsCalling() {
        if (!calls) return;
        calls = false;
        sees = null;
        if (shown) AssistantStatus.shared().setOnPage(true);
        if (inDock != null) inDock.looks();
    }

    /** The user goes on in the chat to come, on the page. */
    void keepCall() {
        endsCalling();
    }

    /** Put away with nothing asked: what it was shown goes back, and the chat before stands on the page. */
    void endCall() {
        if (!calls) return;
        takeScreenBack();
        calls = false;
        sees = null;
        if (calledFrom > 0L && conversation.openChatId() <= 0L) conversation.open(calledFrom);
    }

    private void takeScreenBack() {
        long chat = sharingChat();
        Set<TerminalSession> seen = seenIn.remove(chat);
        if (seen != null) for (TerminalSession shell : seen) engine.takenBack(chat, AssistantShells.shared().unshare(chat, shell));
        java.io.File picture = screenPicture;
        screenPicture = null;
        if (picture != null && attached.contains(picture)) {
            List<java.io.File> left = new ArrayList<>(attached);
            left.remove(picture);
            attached = left;
            AssistantSight.drop(picture);
            renderExtras(conversation.snapshot());
        }
        if (sees != null) sees.forget();
        renderShares();
    }

    @Override
    public void onScreenOff() {
        takeScreenBack();
    }

    @Override
    public void onOpenPage() {
        if (inDock != null) inDock.openPage();
    }

    void leaveField() {
        if (screen.fieldFocused()) hideKeyboard();
    }

    @Override
    public void onChats(@NonNull View at) {
        if (chatView.isReviewing()) {
            chatView.closeChanges();
            return;
        }
        openChats(onField(at));
    }

    @Override
    public void onAdd(@NonNull View at) {
        chatView.composer().setAttaching(true);
        chatsCard.close();
        attachCard.show(context, onField(chatView.composer().capsule()), palette);
    }

    private void renderExtras(@NonNull Conversation.Snapshot snap) {
        AssistantStatus.shared().setNextFolder(snap.chatId <= 0L ? snap.folder : null);
        String own = ownFolder(snap), folder = snap.folder != null ? snap.folder : own;
        // An agent keeps its folder once it has begun.
        chatView.composer().setExtras(snap.sandbox, folder.isEmpty() ? "" : AssistantFolderCard.shown(folder, home),
            snap.agent == null || snap.chatId <= 0L, listed());
    }

    /** The files a chip each stands for: the screen's picture has the screen's own. */
    @NonNull
    private List<java.io.File> listed() {
        if (screenPicture == null || !attached.contains(screenPicture)) return attached;
        List<java.io.File> files = new ArrayList<>(attached);
        files.remove(screenPicture);
        return files;
    }

    /** Where the chat works with no folder of the user's; "" until a new chat's number is known. */
    @NonNull
    private String ownFolder(@NonNull Conversation.Snapshot snap) {
        return snap.ownId > 0L ? AssistantChatStore.getInstance(context).folder(home, snap.ownId).getPath() : "";
    }

    @Override
    public void onFolder(@NonNull View at) {
        if (conversation.isGeneratingHere()) onFolderRefused();
        else openFolders(onField(at));
    }

    /** From the Dock's widget: the folder of the chat to come. */
    void openFolder() {
        onceStill(() -> onFolder(chatView.composer().folderPill()));
    }

    /** The search in an open card, while it is typed into; null else. */
    @Nullable
    android.widget.EditText cardField() {
        android.widget.EditText its = folderCard.typing() != null ? folderCard.typing() : chatsCard.typing();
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
        chatsCard.close();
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
        List<java.io.File> files = listed();
        if (index >= files.size()) return;
        List<java.io.File> left = new ArrayList<>(attached);
        left.remove(files.get(index));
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

    @Override
    public void showPicture(@NonNull android.widget.ImageView view, @NonNull String path, int leastPx) {
        attachments.show(view, path, leastPx);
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
        // The question has the foot, or the field asks for their own words then.
        if (snap.asked != null) return new AssistantComposer.Work("", "", false, plan, 0L, "");
        String count = at.length == 0 ? "" : context.getString(R.string.assistant_work_step, at[0], at[1]);
        String named = plan == null ? "" : AssistantPlanView.name(plan), status = named.isEmpty() ? answerStatus(snap) : named;
        // As the Dock says it: what the user said no to is not done.
        AssistantJob.Step last = snap.job == null || snap.refused ? null : snap.job.last();
        String prints = last == null || last.state != AssistantJob.State.RUNNING ? "" : lastLine(last.output);
        return status.isEmpty() ? new AssistantComposer.Work(count, AssistantDock.does(context, last), last != null && last.isCommand(), plan, snap.startedMs, prints)
            : new AssistantComposer.Work(count, status, false, plan, snap.startedMs, prints);
    }

    @VisibleForTesting
    @NonNull
    static String lastLine(@NonNull String printed) {
        String said = printed.trim();
        // A meter goes back over its own line.
        return said.substring(Math.max(said.lastIndexOf('\n'), said.lastIndexOf('\r')) + 1).trim();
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
            // Its words and its steps say the rest.
            default: return "";
        }
    }

    // ---------------------------------------------------------------------------- the empty page

    /** The empty chat says that the model runs on the phone. */
    private void tellOnDevice(@NonNull Conversation.Snapshot snap) {
        AssistantModelStatus.Snapshot model = snapshot;
        // An agent brings its own model, which is online.
        AssistantModelStatus.Kind kind = model == null || snap.agent != null ? null : model.defaultModel.state.kind;
        chatView.setOnDevice(kind == AssistantModelStatus.Kind.READY || kind == AssistantModelStatus.Kind.LOADING
            || kind == AssistantModelStatus.Kind.DOWNLOADED);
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

    /** What the controller hears of the engine itself: what an answer used. */
    private static final long STEPS_MS = 500L;
    /** When the rows of the Chats card are read again. */
    private long stepsAt;
    private final Runnable steps = this::readSteps;

    private void readSteps() {
        chatsCard.load();
    }

    private final AssistantEngine.Listener engineListener = new AssistantEngine.Listener() {
        @Override public void onMessageChanged(long chatId, long messageId) {
            // The Chats card says of each what it does now.
            long now = android.os.SystemClock.uptimeMillis();
            if (!chatsCard.isOpen() || stepsAt > now) return;
            stepsAt = now + STEPS_MS;
            page.postDelayed(steps, STEPS_MS);
        }
        @Override public void onChatsChanged() { }
        @Override public void onUsageChanged(long chatId, long messageId) { if (shown) meter.stale(chatId); }
    };

    // ------------------------------------------------------------- the conversation's changes

    @Override
    public void onChanged(@NonNull Conversation.Change change) {
        withdrawUndo();
        switch (change) {
            case STREAMED:
                scheduleRender();
                break;
            case LISTS:
                chatsCard.load();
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
        Map<Long, CharSequence> says = new HashMap<>();
        boolean whole = !list.history && list.query.isEmpty();
        for (Map.Entry<Long, Conversation.Preview> e : list.previews.entrySet()) {
            Conversation.Preview p = e.getValue();
            if (p.waits) says.put(e.getKey(), context.getString(R.string.assistant_chat_waits));
            else if (p.match) says.put(e.getKey(), AssistantChatsView.highlight(p.text, list.query, palette.primary));
        }
        Map<Long, String> does = new java.util.LinkedHashMap<>();
        for (AssistantAnswers.Running each : AssistantAnswers.shared().running()) {
            if (each.asked != null) says.put(each.chatId, each.asked.laterMs > 0L ? waitsUntil(each.asked.laterMs) : says(Conversation.Work.ASKS));
            else if (whole) does.put(each.chatId, AssistantDock.does(context, each));
            else says.put(each.chatId, says(Conversation.Work.WORKS));
        }
        chatsCard.bind(new AssistantChatsView.Data(AssistantChatGroups.list(waiting(list), does, list.chats, list.found, list.older), says,
            list.anyChats, list.query, list.history), conversation.openChatId());
    }

    // ------------------------------------------------------------------------- what waits for the user

    private final AssistantInbox.Listener inbox = this::onInbox;

    private void onInbox() {
        if (shown) chatsCard.load();
    }

    /** Which chat the user looks at: under the Chats card it is none. */
    private void tellInbox() {
        AssistantInbox.shared().setOnPage(shown && !chatsCard.isOpen() ? Math.max(0L, conversation.openChatId()) : 0L);
    }

    /** The rows over the newest chats; none in a search and over the older ones. */
    @NonNull
    private List<AssistantInboxRow.Shown> waiting(@NonNull Conversation.ChatList list) {
        List<AssistantInboxRow.Shown> waiting = new ArrayList<>();
        if (list.history || !list.query.isEmpty()) return waiting;
        for (AssistantInbox.Row row : AssistantInbox.shared().rows(list.ends)) {
            AssistantChat chat = list.chats.get(row.chatId);
            // One that was deleted, or is not on the list yet: the list is read again when it is.
            if (row.pane == null && (chat == null || conversation.isDeleted(row.chatId))) continue;
            Conversation.Preview last = list.previews.get(row.chatId);
            waiting.add(new AssistantInboxRow.Shown(row, chat == null ? "" : chat.title, last == null ? null : last.text));
        }
        return waiting;
    }

    private final AssistantInboxRow.Actions inboxActions = new AssistantInboxRow.Actions() {
        @Override public void open(@NonNull AssistantInbox.Row row) {
            if (row.pane == null) showChat(row.chatId);
            else if (AssistantInbox.shared().goTo(row.pane)) chatsCard.close();
            else chatsCard.load();
        }

        @Override public void answer(@NonNull AssistantAnswers.Asked asked, boolean run) {
            AssistantAnswers.shared().answer(asked.messageId, asked.step, run ? AssistantApprovals.Answer.RUN : AssistantApprovals.Answer.REFUSE);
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
        if (!accepted) {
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
        if (waitsForAgent()) {
            AppNotice.show(context, context.getString(R.string.assistant_first_still_installing, agentSettings.coming().title));
            return;
        }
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
        chatView.closeChanges();
        forceFollow = true;
        // The answer has the page.
        if (host.keyboardUp()) {
            hideKeyboard();
            host.lowerKeyboard();
        }
        List<java.io.File> with = attached;
        attached = java.util.Collections.emptyList();
        screenPicture = null;
        renderExtras(conversation.snapshot());
        conversation.send(text, with);
        endsCalling();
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

    @Override
    public void retry(long messageId) {
        // The same answer again: if it fails once more, that is news.
        if (closedFailure == messageId) closedFailure = 0L;
        AssistantMessage m = conversation.snapshot().find(messageId);
        AssistantRows.ErrorKind kind = m != null && AssistantMessage.STATE_ERROR.equals(m.state)
            ? AssistantRows.errorKind(m.errorCode) : null;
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
            e2b ? () -> useE2b(last.id) : signs ? () -> signIn(agent) : null,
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
        long chat = conversation.snapshot().chatId;
        AssistantChanges changes = AssistantChanges.of(context);
        AssistantChanges.work(() -> {
            try {
                // The page is told of the card that has what was changed.
                changes.by(chat, messageId, () -> AssistantCards.shared().apply(messageId, registry(), LauncherSettings.applier()));
            } catch (Exception e) {
                android.util.Log.w("AssistantPage", "Not applied: " + e);
                main.post(() -> AppNotice.show(context, context.getString(R.string.launcher_state_not_now)));
            }
        });
    }

    @Override
    public void undoCard(long messageId) {
        SettingsCard card = AssistantCards.shared().get(messageId);
        if (card != null && card.recorded) {
            AssistantChanges.of(context).undo(conversation.snapshot().chatId, messageId, this::wentBack);
            return;
        }
        // One that was applied before the launcher was saved for each change.
        AssistantCards.shared().undo(messageId, registry(), LauncherSettings.applier());
        render();
    }

    @Override
    public void undoChat(long messageId) {
        long chat = conversation.snapshot().chatId;
        AssistantChanges.of(context).backAll(chat, messageId, LauncherStateWords.beforeBack(context, LauncherStateWords.chat(context, chat)), this::wentBack);
    }

    private void wentBack(@NonNull com.termux.app.state.LauncherStates.Back back) {
        String says = AssistantChanges.failed(context, back);
        if (says != null) AppNotice.show(context, says);
        render();
    }

    @Override
    public void declineCard(long messageId) {
        if (AssistantCards.shared().decline(messageId)) render();
    }

    @Override
    public void onAnswer(long messageId, int step, @NonNull AssistantApprovals.Answer answer) {
        // Also from the middle of a long command: what it leads to stands at the end.
        forceFollow |= AssistantAnswers.shared().answer(messageId, step, answer);
    }

    @Override
    public void onChoice(long messageId, int step, @NonNull String choice) {
        forceFollow |= AssistantAnswers.shared().choose(messageId, step, choice);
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
        turnRound(messageId, java.util.Collections.singletonList(step).iterator());
    }

    /** Each of {@code steps} gives its file back, or changes it again, one after the other: a later one stands on those before it. */
    private void turnRound(long messageId, @NonNull java.util.Iterator<Integer> steps) {
        if (!steps.hasNext()) return;
        AssistantEngine.getInstance(context).swapEarlier(conversation.snapshot().chatId, messageId, steps.next(), (outcome, file) -> {
            if (outcome != com.termux.app.assistant.agent.tools.EarlierFiles.Outcome.FAILED) turnRound(messageId, steps);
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

    @Nullable
    @Override
    public java.io.File pictureNamed(@NonNull String said, @NonNull java.util.Collection<String> made) {
        return AssistantFiles.named(said, made, conversation::leads);
    }

    @Override
    public void openFile(@NonNull java.io.File file) {
        AssistantFiles.open(context, file);
    }

    private final AssistantChangesView.Listener changed = new AssistantChangesView.Listener() {
        @Override public void swap(long messageId, @NonNull AssistantJob.Change change) { turnRound(messageId, change.turns().iterator()); }
        @Override public void open(@NonNull java.io.File file) { openFile(file); }
        @Override public void held(@NonNull View at, @NonNull java.io.File file) { onFile(at, file); }
    };

    @Override
    public void showChanges(long messageId, @NonNull String path) {
        chatView.showChanges(messageId, path, changed);
    }

    @Override
    public void onReviews(boolean on) {
        screen.setReviewing(on);
        chatView.composer().setReviewing(on);
    }

    @Override
    public void onFile(@NonNull View at, @NonNull java.io.File file) {
        chatActions.onFile(at, file.getName(), AssistantFiles.opens(context, file) ? () -> openFile(file) : null, () -> openFolderOf(file));
    }

    private void openFolderOf(@NonNull java.io.File file) {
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
                if (chatsCard.isOpen()) chatsCard.close();
                else onceStill(() -> openChats(onDock(LauncherToolRegistry.TOOL_ASSISTANT_CHATS)));
                return true;
            case LauncherToolRegistry.TOOL_ASSISTANT_NEW_CHAT:
                onNewChat();
                return true;
            case LauncherToolRegistry.TOOL_ASSISTANT_SHARE_TERMINAL:
                onceStill(() -> {
                    chatsCard.close();
                    attachCard.show(context, onDock(LauncherToolRegistry.TOOL_ASSISTANT_SHARE_TERMINAL), palette);
                });
                return true;
            case LauncherToolRegistry.TOOL_ASSISTANT_MODEL:
                onceStill(this::openModelMenu);
                return true;
            default:
                return false;
        }
    }

    /** What the Chats card asks of the page. */
    private final class EveryChat implements AssistantChatsCard.Host {
        @Override public void load(@NonNull String query, boolean history) { conversation.loadChats(query, history); }
        @Override public void onChatsCard(boolean open) {
            // What stands over the chats is about one of them.
            if (!open) popup.dismiss();
            tellInbox();
        }
        @Override public void open(long chatId) { openChat(chatId); }
        @Override public void openNew() { onNewChat(); }
        @Override public void delete(@NonNull List<Long> chatIds, @NonNull String title) { onDelete(chatIds, title); }
        @NonNull @Override public AssistantInboxRow.Actions inbox() { return inboxActions; }
        @Override public void searches(boolean focused) { typingFocusChanged(focused); }
        @Override public boolean lowerKeyboard() { return host.lowerKeyboard(); }
        @Override public boolean onKeyboard(float rawX, float rawY) { return host.onKeyboard(rawX, rawY); }
    }

    /** What darkens the page under its cards, and says what those are made of on it. */
    interface Shade {
        void setShaded(boolean shaded);

        @NonNull AssistantGlass.Body cardBody();

        /** See {@link AssistantPopupCard.Under#cardLies}. */
        void setCardLies(@Nullable android.graphics.RectF at, float cornerPx);
    }

    @NonNull private final Shade shade;

    /** A card came or went: the page darkens under it, and what stands at its foot makes room. */
    private void onCard() {
        boolean chats = chatsPopup.isShowing(), any = chats || popup.isShowing();
        shade.setShaded(any);
        chatView.composer().setUnderCard(any, chats && chatView.composer().standsFree());
        if (!any) chatView.composer().setAttaching(false);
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
        AssistantPopupCard.Anchor field = AssistantPopupCard.Anchor.of(chatView.composer().foot()), whole = AssistantPopupCard.Anchor.of(page);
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
        AssistantPopupCard.Anchor field = AssistantPopupCard.Anchor.of(chatView.composer().foot());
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
        AssistantPopupCard.Anchor on = AssistantPopupCard.Anchor.of(button), field = AssistantPopupCard.Anchor.of(chatView.composer().foot());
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
    private void onNewChat() {
        boolean fresh = chatView.isEmptyShown();
        chatsCard.close();
        leaveChat();
        if (fresh) {
            chatView.composer().field().requestFocus();
            return;
        }
        conversation.newChat();
    }

    @Override
    public void openChat(long id) {
        if (calls) {
            takeScreenBack();
            endsCalling();
        }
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

    /** Goes to this chat, unless it is the one that is open; the Chats card is out of its way. */
    void showChat(long id) {
        chatsCard.close();
        if (conversation.openChatId() != id) openChat(id);
    }

    private void leaveChat() {
        chatView.closeChanges();
        backTo = 0L;
    }

    @androidx.annotation.VisibleForTesting
    boolean chatsOpen() { return chatsCard.isOpen(); }

    @Override
    public void openChats() {
        onceStill(() -> openChats(onDock(LauncherToolRegistry.TOOL_ASSISTANT_CHATS)));
    }

    private void openChats(@NonNull AssistantPopupCard.Anchor at) {
        // Also one over the chats, which are there again then.
        popup.dismiss();
        if (chatsCard.isOpen()) return;
        // The field lets go of the keyboard, and the card's own search raises it again if it is tapped.
        if (chatView.composer().field().hasFocus()) {
            hideKeyboard();
            host.lowerKeyboard();
        }
        boolean covers = chatView.composer().standsFree();
        chatsCard.open(context, covers ? overFoot() : at, covers, palette);
    }

    /** The whole row the field stands in, wherever a keyboard moves that. */
    @NonNull
    private AssistantPopupCard.Anchor overFoot() {
        AssistantPopupCard.Anchor foot = AssistantPopupCard.Anchor.of(chatView.composer().foot());
        return new AssistantPopupCard.Anchor() {
            @Override public boolean inWindow(@NonNull android.graphics.Rect out) { return foot.inWindow(out); }

            @Override public boolean moves() { return true; }
        };
    }

    /** Back's work where the page has asked a new user for a key. */
    boolean stepsBack() {
        return firstSteps.back();
    }

    /**
     * Back's work on the page, one step per press ({@link AssistantScreen#nextBack}): the composer's focus drops and the
     * keyboard goes down. False with nothing to do, and Back then does nothing more (#434); a focus left over with the
     * keyboard already down is dropped on the way. A card that is open has Back before the page has.
     */
    boolean handleBack() {
        if (popup.back() || chatsPopup.back() || firstSteps.back()) return true;
        screen.setKeyboardUp(host.keyboardUp());
        switch (screen.nextBack()) {
            case LOWER_KEYBOARD:
                hideKeyboard();
                host.lowerKeyboard();
                return true;
            case TO_CHAT:
                chatView.closeChanges();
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

    private void onDelete(@NonNull List<Long> ids, @NonNull String title) {
        int count = ids.size();
        AssistantDeleteDialog.ask(context, count == 1 ? context.getString(R.string.assistant_delete_title)
                : context.getResources().getQuantityString(R.plurals.assistant_delete_chats_title, count, count),
            count == 1 ? context.getString(R.string.assistant_delete_body, title) : context.getString(R.string.assistant_delete_chats_body),
            ids, false, chatsCard::isOpen, files -> deferDelete(ids, files));
    }

    /** The chats leave the list at once and are removed from storage once their notice, and Undo with it, is over. */
    private void deferDelete(@NonNull List<Long> ids, boolean files) {
        chatsCard.stopSelecting();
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
        stepFirst(conversation.snapshot(), chatView.isEmpty());
        updateChip();
        updateNotice();
        offerSummary();
        Conversation.Snapshot snap = conversation.snapshot();
        chatView.composer().setWork(answerWork(snap));
        tellOnDevice(snap);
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
        if (waitsForAgent()) {
            String name = agentSettings.coming().title;
            chatView.composer().setModel(name, "", PageDock.Model.BUSY, com.termux.app.page.ModelMark.NO_RING);
            if (dock != null) dock.setModel(name, "", PageDock.Model.BUSY, com.termux.app.page.ModelMark.NO_RING);
            return;
        }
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
            : answerNotice != null ? answerNotice : projectAsk.content() != null ? projectAsk.content() : conversation.snapshot().generatingId == 0L ? firstSteps.dockOffer() : null);
        // The thread says what the field no longer does, and the other way round.
        if (saidInField() != rowsLeaveOut) render();
    }

    /** The way to sign in with the agent that answers here, and how far that is; null when nothing is missing. */
    @Nullable
    private AssistantNoticeView.Content accountNotice() {
        AssistantNoticeView.Content comes = installNotice();
        if (comes != null) return comes;
        StartedAgent answers = conversation.snapshot().agent;
        if (answers == null) return null;
        CodingAgent agent = answers.kind;
        AgentAccounts.SignIn now = accounts.signIn(agent);
        String cancel = context.getString(R.string.assistant_cancel);
        if (now == null) {
            if (!isSignedOut(agent)) return null;
            boolean again = firstSteps.canAskAgain() && chatView.isEmpty();
            // Claude Code asks for the account itself: the launcher gives it a terminal to do that in.
            return agent == CodingAgent.CLAUDE ? new AssistantNoticeView.Content(context.getString(R.string.assistant_agent_sign_in_terminal, agent.title),
                    context.getString(R.string.assistant_agent_sign_in_terminal_note), -1, false, again ? cancel : null, again ? this::callOff : null,
                    context.getString(R.string.flow_review_open_terminal), () -> openForSignIn(agent), true)
                : new AssistantNoticeView.Content(context.getString(R.string.assistant_agent_signed_out, agent.title), "", -1, false, null, null,
                    context.getString(R.string.assistant_agent_sign_in), () -> signIn(agent), true);
        }
        Runnable cancels = () -> {
            accounts.cancel();
            callOff();
        };
        switch (now.step) {
            case STARTS:
                return new AssistantNoticeView.Content(context.getString(R.string.assistant_agent_sign_in_starts), "", -1, false, null, null,
                    cancel, cancels, false);
            case IN_BROWSER:
                return new AssistantNoticeView.Content(context.getString(R.string.assistant_agent_sign_in_browser, agent.account()),
                    now.takesCode ? context.getString(R.string.assistant_agent_sign_in_code) : "", -1, false, cancel, cancels,
                    context.getString(now.takesCode ? R.string.assistant_agent_paste_code : R.string.assistant_agent_open_again),
                    now.takesCode ? this::pasteCode : accounts::browseAgain, false);
            default:
                return new AssistantNoticeView.Content(context.getString(R.string.assistant_agent_sign_in_failed), now.why, -1, true, null, null,
                    context.getString(R.string.assistant_try_again), () -> signIn(agent), false).closes(accounts::cancel);
        }
    }

    /** How far the install of the agent that is to answer is, or that it failed; null when none is to come. */
    @Nullable
    private AssistantNoticeView.Content installNotice() {
        CodingAgent agent = agentSettings.coming();
        if (agent == null) return null;
        if (!AgentInstalls.runs(context, agent)) {
            return new AssistantNoticeView.Content(context.getString(R.string.assistant_first_not_installed, agent.title), "", -1, true, null, null,
                context.getString(R.string.assistant_try_again), () -> install(agent), false).closes(() -> stopInstall(agent));
        }
        int percent = AgentInstalls.percent(context, agent);
        return new AssistantNoticeView.Content(context.getString(R.string.assistant_first_installing, agent.title), AgentInstalls.size(agent),
            percent < 0 ? AssistantNoticeView.Content.UNKNOWN : percent, false, null, null, context.getString(R.string.assistant_stop), () -> stopInstall(agent), false);
    }

    @Override
    public void install(@NonNull CodingAgent agent) {
        AgentInstalls.start(context, agent);
        render();
        modelMenu.onAgents(agentsNow());
    }

    @Override
    public void stopInstall(@NonNull CodingAgent agent) {
        AgentInstalls.stop(context, agent);
        if (conversation.snapshot().agent == null) callOff();
        render();
        modelMenu.onAgents(agentsNow());
    }

    /** The agent that was being installed when this was last looked at. */
    @Nullable private CodingAgent installing;
    private final com.termux.app.install.InstallRun.Listener installs = this::onInstall;

    private void onInstall() {
        CodingAgent coming = agentSettings.coming(), now = coming != null && AgentInstalls.runs(context, coming) ? coming : null;
        if (now == installing) {
            if (now != null) updateNotice();
            return;
        }
        CodingAgent was = installing;
        installing = now;
        AgentPick picked = agentSettings.picked();
        // It was waited for here, so its sign-in comes at once. Anywhere else a browser would open over what the user does.
        if (was != null && picked != null && picked.kind == was) signsIn = was;
        lookForAgents();
        render();
    }

    /** It was just installed, and is to ask for the user's account as soon as it says that it has none. */
    @Nullable private CodingAgent signsIn;

    private void signInOnce() {
        CodingAgent agent = signsIn;
        StartedAgent answers = conversation.snapshot().agent;
        if (agent == null || answers == null || answers.kind != agent) return;
        // OpenCode and pi never say it: they work with many services, and OpenCode answers without an account too.
        if (agent.asksSignedIn() == null) signsIn = null;
        if (accounts.signedIn(agent) == null) return;
        signsIn = null;
        if (agent != CodingAgent.CLAUDE && isSignedOut(agent) && isSeen()) signIn(agent);
    }

    private void signIn(@NonNull CodingAgent agent) {
        accounts.begin(agent, this::isSeen);
    }

    private boolean isSeen() {
        return shown && page.hasWindowFocus();
    }

    /** {@code agent} starts in a terminal of its own, where it asks for the account itself. */
    private void openForSignIn(@NonNull CodingAgent agent) {
        long chat = conversation.snapshot().ownId;
        boolean[] opened = new boolean[1];
        // Under the agent's own name the chat itself is opened later.
        away(() -> opened[0] = OtherAgents.openTerminal(chat, agent.program + "-sign-in", agent.program, home.getPath()), () -> {
            if (!opened[0]) AppNotice.show(context, context.getString(R.string.assistant_agent_terminal_failed));
        });
    }

    /** A new chat has nobody to go to until the agent the user picked is installed. */
    private boolean waitsForAgent() {
        return installing != null && lacksAgent();
    }

    /** As {@link #waitsForAgent}, and also once its install has failed. */
    private boolean lacksAgent() {
        Conversation.Snapshot snap = conversation.snapshot();
        return agentSettings.coming() != null && snap.agent == null && snap.chatId <= 0L && (snapshot == null || !AssistantModelPresenter.canAnswer(snapshot));
    }

    // ------------------------------------------------------------------------- the first start

    @NonNull private final AssistantFirstSteps firstSteps;

    /** What a new user is shown now. */
    private void stepFirst(@NonNull Conversation.Snapshot snap, boolean empty) {
        if (firstSteps.isOver()) return;
        AssistantFirstSteps.Stands now = new AssistantFirstSteps.Stands();
        AssistantMessage last = snap.messages.isEmpty() ? null : snap.messages.get(snap.messages.size() - 1);
        boolean signs = snap.agent != null && (isSignedOut(snap.agent.kind) || accounts.signIn(snap.agent.kind) != null);
        now.empty = empty;
        now.agentComes = lacksAgent() || signs;
        now.ready = !now.agentComes && (snap.agent != null || snapshot != null && AssistantModelPresenter.canAnswer(snapshot));
        now.works = takesFiles();
        now.answered = last != null && !last.isUser() && last.id != snap.generatingId && AssistantMessage.STATE_COMPLETE.equals(last.state);
        firstSteps.setPhoneHere(snapshot != null && AssistantModelPresenter.selectable(snapshot.gemmaE2b.state));
        firstSteps.show(now);
    }

    /** What a new user picked does not come after all. They are asked again, unless somebody else can answer. */
    private void callOff() {
        if (!firstSteps.canAskAgain() || !chatView.isEmpty()) return;
        answersWith(null);
        if (snapshot == null || !AssistantModelPresenter.canAnswer(snapshot)) firstSteps.again();
        render();
    }

    private final class FirstPage implements AssistantFirstSteps.Page {
        @NonNull @Override public AssistantUi.Palette palette() { return palette; }
        @Override public void answers(@NonNull CodingAgent agent, boolean here) {
            if (!here) {
                install(agent);
                return;
            }
            signsIn = agent;
            chooseAgent(new AgentPick(agent, null, null));
            signInOnce();
        }
        @Override public void answersOnline(@NonNull String model) { chooseOnline(model); }
        @Override public void answersOnPhone() {
            AssistantModelStatus.State its = snapshot == null ? null : snapshot.gemmaE2b.state;
            if (its != null && AssistantModelPresenter.selectable(its)) choose(AssistantModelStatus.MODEL_E2B);
            else if (its != null && its.kind == AssistantModelStatus.Kind.DOWNLOADING) status.setDefaultAssistantModel(AssistantModelStatus.MODEL_E2B, r -> render());
            else downloadE2b();
        }
        @Override public void openModels() { openModelMenu(); }
        @Override public void write(@NonNull String words) { chatView.composer().setText(words); }
        @Override public void open(@NonNull Intent intent) {
            try {
                AssistantPageController.this.open(intent);
            } catch (RuntimeException noBrowser) {
                // The page is a convenience.
            }
        }
        @Override public void redraw() { render(); }
    }

    private boolean isSignedOut(@NonNull CodingAgent agent) {
        return Boolean.FALSE.equals(accounts.signedIn(agent));
    }

    private void onAccounts() {
        signInOnce();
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
                    null, null, context.getString(R.string.assistant_cancel), () -> {
                        cancelDownload(def.modelId);
                        if (conversation.snapshot().agent == null) callOff();
                    }, false);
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
        if (!agentSettings.mayOffer()) {
            agentsHere = agentsInStore = java.util.Collections.emptyList();
            firstSteps.setAgents(agentsHere, agentsInStore);
            return;
        }
        List<CodingAgent> found = new ArrayList<>(), offered = new ArrayList<>();
        away(() -> {
            found.addAll(OtherAgentSettings.present());
            offered.addAll(AgentInstalls.offered(context));
        }, () -> {
            agentsHere = found;
            agentsInStore = offered;
            CodingAgent coming = agentSettings.coming();
            // Its install ended without this: the launcher was closed over it, or it was done in a terminal.
            if (coming != null && found.contains(coming) && !AgentInstalls.runs(context, coming)) agentSettings.arrives(coming);
            firstSteps.setAgents(agentsHere, agentsInStore);
            AgentPick picked = agentSettings.picked();
            conversation.setNext(picked != null && found.contains(picked.kind) ? picked : null);
            // Each starts a program for it: nothing of who only could use one, and the models only for who looks at the list.
            if (agentSettings.isOn() || firstSteps.asksWho()) for (CodingAgent each : found) if (accounts.signedIn(each) == null) accounts.look(each);
            if (agentSettings.isOn() && modelMenu.isShowing()) for (CodingAgent each : found) if (!isSignedOut(each)) agentModels.look(each);
            signInOnce();
            modelMenu.onAgents(agentsNow());
        });
    }

    @NonNull
    private AssistantModelMenu.Agents agentsNow() {
        StartedAgent now = conversation.snapshot().agent;
        Map<CodingAgent, List<com.termux.app.assistant.link.AgentModel>> models = new java.util.EnumMap<>(CodingAgent.class);
        if (agentSettings.isOn()) for (CodingAgent each : agentsHere) {
            List<com.termux.app.assistant.link.AgentModel> its = agentModels.of(each);
            if (its != null) models.put(each, its);
        }
        return new AssistantModelMenu.Agents(agentsHere, now == null ? null : now.pick(), accounts.signedOut(), models).andStore(agentsInStore, installing);
    }

    @Override
    public void chooseAgent(@NonNull AgentPick pick) {
        if (pick.model != null) uses(UsedModels.of(pick.kind, pick.model));
        agentSettings.setOn(true);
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

    private void openFolders(@NonNull AssistantPopupCard.Anchor at) {
        chatsCard.close();
        folderCard.show(context, at, palette);
    }

    private void openModelMenu() {
        openModelMenu(onDock(LauncherToolRegistry.TOOL_ASSISTANT_MODEL));
    }

    private void openModelMenu(@NonNull AssistantPopupCard.Anchor at) {
        Conversation.Snapshot chat = conversation.snapshot();
        if (chat.agent != null && !chat.agent.usersOwn()) {
            chatsCard.close();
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
        chatsCard.close();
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
                    signIn(agent.kind);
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
        if (focused) chatsCard.close();
        screen.setFieldFocused(focused);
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
        if (chatView.composer().asksWho()) return;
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

    /** The page is in a chat, with none behind it. */
    void conversationShownForTest() {
        screen.setThreadEmpty(false);
    }

    boolean watchesKeyboard() {
        return screen.watchesKeyboard() || chatsCard.typing() != null;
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
        android.widget.EditText search = chatsCard.typing();
        if (search == null || !up && searchHadKeys) {
            searchHadKeys = false;
            if (search != null) search.clearFocus();
        } else if (up) {
            searchHadKeys = true;
        }
    }

    @Override
    public void onCancelDictation() {
        screen.setDictating(false);
        dictation.cancel();
    }

    @Override
    public void onDoneDictation() {
        screen.setDictating(false);
        dictation.stop(true);
    }
}
