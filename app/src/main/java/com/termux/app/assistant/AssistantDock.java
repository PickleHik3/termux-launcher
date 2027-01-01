package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.ai.TaiFeaturePlans;
import com.termux.ai.TaiFunction;
import com.termux.app.assistant.cursor.CursorSign;
import com.termux.app.controlbar.ControlBar;
import com.termux.app.controlbar.DockAssistant;
import com.termux.app.controlbar.DockAssistantSign;
import com.termux.app.page.PlaceLine;

import java.util.function.Predicate;

/**
 * The Assistant in the Dock, wherever the user is but on its page: the widget of those who keep one, and a line over the
 * rows with what it does, how that ended, or what it asks ({@link AssistantDockLine}), which the bar shows where the widget
 * has no room to say that itself. A side Dock has no room for a line: there the widget's tap opens the question in a card
 * beside it. Main thread.
 */
public final class AssistantDock implements ControlBar.AssistantDoor {

    public interface Host {
        /** The widget shows {@code now}. */
        void show(@NonNull DockAssistant now);

        /** The Chats button says that {@code waiting} wait for the user's answer. */
        void waiting(int waiting);

        /** The page is what the user looks at. */
        boolean isPageInFront();

        /** Goes to the page; the view it is, or null while there is none. */
        @Nullable AssistantPageView openPage();

        /** The page's view, off the wall, until {@link #takeBack}; {@code wanted} runs when the wall needs it sooner. Null for no page. */
        @Nullable AssistantPageView lend(@NonNull Runnable wanted);

        void takeBack();

        /** The room over the keyboard, or the screen's edge, for all the Dock may be, px. */
        int roomPx();

        boolean keyboardUp();

        /** What the user looks at, as they call. */
        @NonNull AssistantSeen sees();

        /** The chat opened in the Dock, or is away. */
        void chatChanged(boolean open);
    }

    private static final float WIDTH_DP = 400f;
    private static final java.util.concurrent.Executor IO = java.util.concurrent.Executors.newSingleThreadExecutor(r -> AssistantEngine.daemon(r, "assistant-dock"));

    private final Host host;
    private final AssistantStatus statuses;
    private final AssistantAnswers answers = AssistantAnswers.shared();
    private final AssistantStatus.Listener listener = new AssistantStatus.Listener() {
        @Override public void onStatus(@NonNull DockAssistant now) {
            status = now;
            shown = now.state;
            asksOn();
            tell();
            sayLine();
        }

        @Override public void onDoing() {
            asksOn();
            tell();
            sayLine();
        }
    };
    @NonNull private DockAssistant status = DockAssistant.REST;
    @NonNull private DockAssistant.State shown = DockAssistant.State.REST;
    private final AssistantDockFacts facts;
    /** The question on the widget, and since when: taps meant for the one before do nothing yet. */
    @Nullable private DockAssistant.Ask asks;
    private long asksSince;
    private final AssistantInbox.Listener inbox;
    private final AssistantPopupCard card;
    private final Context context;
    @Nullable private AssistantAnswers.Asked open;
    private final PlaceLine place;
    private final AssistantDockLine line;
    /** The chat, while it is open in the Dock. */
    private final AssistantDockChat chat;
    /** A Dock along the bottom holds the line. */
    private boolean stands;

    /** {@code bar}: the view the widget's Dock stands in; {@code place}: its room over the rows. */
    public AssistantDock(@NonNull View bar, @NonNull PlaceLine place, @NonNull Host host) {
        this.host = host;
        this.place = place;
        statuses = AssistantStatus.shared();
        inbox = () -> host.waiting(AssistantInbox.shared().needs());
        card = AssistantPopupCard.onDock(bar);
        context = bar.getContext();
        facts = new AssistantDockFacts(new AssistantDockFacts.Chats() {
            @NonNull @Override public String asked(long id) { return AssistantChatStore.getInstance(context).lastAsked(id); }

            @NonNull @Override public String broke(long id) { return AssistantChatStore.getInstance(context).lastError(id); }

            @Override public long next() { return AssistantChatStore.getInstance(context).nextChatId(); }
        }, IO, bar::post, this::tell);
        line = new AssistantDockLine(context, new AssistantAskView.Answers() {
            @Override public void answer(long message, int step, @NonNull AssistantApprovals.Answer answer) {
                answers.answer(message, step, answer);
            }

            @Override public void choose(long message, int step, @NonNull String choice) {
                answers.choose(message, step, choice);
            }
        }, new AssistantDockLine.Host() {
            @Override public void onStop() { statuses.stop(statuses.asked() != null); }

            @Override public void onLine() { look(statuses.chat()); }
        });
        chat = new AssistantDockChat(context, place, new AssistantDockChat.Host() {
            @Override @Nullable public AssistantPageView lend(@NonNull Runnable wanted) { return host.lend(wanted); }

            @Override public void takeBack() { host.takeBack(); }

            @Override public int roomPx() { return host.roomPx(); }

            @Override public boolean typing() { return host.keyboardUp(); }

            @Override public void goToPage() { host.openPage(); }

            @Override public void changed(boolean open) {
                sayLine();
                host.chatChanged(open);
            }
        });
    }

    // ------------------------------------------------------------------------------- open in the Dock

    /** Calls the Assistant over what is in front, which it then sees: its field is the Dock. Called again it goes. */
    public void call() {
        // From a key, with a chat before them: they want to write in that.
        if (chat.isCalled()) chat.close();
        else call(AssistantPageView::write);
    }

    /** {@code first}: what is done there as it comes. */
    private void call(@NonNull java.util.function.Consumer<AssistantPageView> first) {
        if (chat.isOpen()) {
            if (chat.page() != null) first.accept(chat.page());
            return;
        }
        if (host.isPageInFront()) {
            AssistantPageView page = host.openPage();
            if (page != null) first.accept(page);
            return;
        }
        AssistantSeen seen = host.sees();
        if (stands && chat.call(seen, first)) return;
        // A Dock beside the place has no room for a field: the page has.
        AssistantPageView page = host.openPage();
        if (page == null) {
            seen.forget();
            return;
        }
        page.beginCall(seen);
        seen.whenPictured(picture -> {
            if (!page.callSees(seen, picture)) seen.forget();
        });
        first.accept(page);
    }

    /** Opens {@code id} in the Dock, or where that has no room for it, on its page. */
    private void look(long id) {
        if (stands && !host.isPageInFront() && chat.lookIn(id)) return;
        AssistantPageView page = host.openPage();
        if (page != null && id > 0L) page.showChat(id);
    }

    public boolean isChatOpen() {
        return chat.isOpen();
    }

    /** The page's view while it is open here: the keys go to its field. */
    @Nullable
    public AssistantPageView page() {
        return chat.page();
    }

    /** The place in front changes: what was asked about it is put away with it. */
    public void closeChat() {
        chat.close();
    }

    public boolean onBack() {
        return chat.onBack();
    }

    /** Every touch of the window that no popup took. */
    public void watch(@NonNull android.view.MotionEvent ev) {
        chat.watch(ev);
    }

    public void start() {
        place.setSeat(new PlaceLine.Seat() {
            @Override public void wear(int ink, int accent) {
                line.wear(ink, accent);
                chat.wear(ink, accent);
            }

            @Override public void stands(boolean inDock) {
                stands = inDock;
                if (inDock) close();
                else chat.close();
                tell();
                sayLine();
            }
        });
        statuses.setListener(listener);
        AssistantInbox.shared().addListener(inbox);
        inbox.onInbox();
    }

    public void stop() {
        close();
        chat.close();
        place.setLine(null, false);
        statuses.dropListener(listener);
        AssistantInbox.shared().removeListener(inbox);
    }

    /** The question on the card may be answered on the page, stopped, or gone with its chat. */
    private void asksOn() {
        AssistantAnswers.Asked asks = statuses.asked();
        if (open != null && (asks == null || !asks.is(open.messageId, open.step))) close();
    }

    /** Tells the widget all it may say; how much of that it shows is its size's to say. */
    private void tell() {
        AssistantStatus.Doing doing = statuses.doing();
        AssistantAnswers.Asked asked = statuses.asked();
        // Beside the place the question comes in its card, and one put off there is only marked.
        boolean asking = asked != null && (stands || !status.waits);
        facts.show(asking || shown == DockAssistant.State.REST ? statuses.chat() : doing.chatId, shown);
        DockAssistant next = status.next(nextFolder(), model());
        if (shown == DockAssistant.State.WORKS) {
            boolean planned = planned(doing), runs = doing.step != null && doing.step.isCommand();
            next = next.at(does(context, doing), !planned && runs, planned && runs ? does(context, doing.step) : "", count(context, doing));
        } else if (shown == DockAssistant.State.DONE) {
            next = next.at(doing.ended, false, "", "");
        } else if (shown == DockAssistant.State.FAILED) {
            next = next.at(facts.broke().isEmpty() ? "" : context.getString(AssistantRows.errorTitle(AssistantRows.errorKind(facts.broke()))), false, "", "");
        }
        // The words and the minutes of another chat do not stand under this one's question.
        boolean its = !asking || asked.chatId == doing.chatId;
        next = next.of(facts.asked(), its ? doing.said : "", its ? doing.sinceMs : 0L);
        DockAssistant.Ask ask = asking ? AssistantAskView.forWidget(context, question(asked), stands) : null;
        if (ask != null && (asks == null || asks.message != ask.message || asks.step != ask.step)) asksSince = android.os.SystemClock.uptimeMillis();
        asks = ask;
        host.show(next.asking(ask));
    }

    /** Where a question asked now works; "" until that is known. */
    @NonNull
    private String nextFolder() {
        java.io.File home = new java.io.File(com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH);
        String path = statuses.nextFolder();
        if (path == null) path = facts.next() > 0L ? AssistantAgent.folder(home, facts.next()).getPath() : "";
        return path.isEmpty() ? "" : AssistantFolderCard.shown(path, home);
    }

    @NonNull
    private String model() {
        String id = TaiFeaturePlans.modelOf(context, TaiFunction.ASSISTANT);
        return id == null ? context.getString(R.string.assistant_chip_no_model) : AssistantModelPresenter.nameOf(context, id, true);
    }

    @Override
    public void large(boolean stands) {
        facts.want(stands);
    }

    /** The launcher is before the user again: another model may have been chosen. */
    public void refresh() {
        tell();
    }

    /** Gives the line its words, or takes it away: at rest the Dock is as the user left it. */
    private void sayLine() {
        // What the line says stands in the chat itself.
        if (chat.isOpen()) return;
        AssistantAnswers.Asked asks = statuses.asked();
        if (shown == DockAssistant.State.REST && asks == null || !stands) {
            place.setLine(null, false);
            return;
        }
        if (asks != null) {
            line.ask(question(asks));
        } else {
            AssistantStatus.Doing doing = statuses.doing();
            boolean typed = !planned(doing) && doing.step != null && doing.step.isCommand();
            line.say(shown, words(doing), typed, count(context, doing));
        }
        place.setLine(line, false);
    }

    @NonNull
    private String words(@NonNull AssistantStatus.Doing doing) {
        if (shown == DockAssistant.State.FAILED) return context.getString(R.string.dock_assistant_failed);
        if (shown == DockAssistant.State.DONE) return doing.ended.isEmpty() ? context.getString(R.string.dock_assistant_done) : doing.ended;
        return does(context, doing);
    }

    private static boolean planned(@NonNull AssistantStatus.Doing doing) {
        return doing.plan != null && !AssistantPlanView.name(doing.plan).isEmpty();
    }

    /** How far it is with its checklist, "4 of 5"; "" with none. */
    @NonNull
    private static String count(@NonNull Context context, @NonNull AssistantStatus.Doing doing) {
        String[] at = doing.plan == null ? new String[0] : AssistantPlanView.at(doing.plan);
        return at.length == 0 ? "" : context.getString(R.string.assistant_work_step, at[0], at[1]);
    }

    @NonNull
    private static String does(@NonNull Context context, @NonNull AssistantStatus.Doing doing) {
        return planned(doing) ? AssistantPlanView.name(doing.plan)
            : doing.begins ? context.getString(R.string.assistant_status_thinking) : does(context, doing.step);
    }

    /** What the chat does, as its row on the Chats card says it: "4 of 5, Run the tests". */
    @NonNull
    static String does(@NonNull Context context, @NonNull Conversation.Runner runner, long chat) {
        Conversation.Live live = runner.live(chat);
        if (live == null) return context.getString(R.string.dock_assistant_works);
        AssistantStatus.Doing doing = AssistantStatus.does(chat, live);
        String count = count(context, doing), does = does(context, doing);
        return count.isEmpty() ? does : count + ", " + does;
    }

    /** What {@code step} does, in one line, as the Dock and the page's foot say it; null for none yet. */
    @NonNull
    static String does(@NonNull Context context, @Nullable AssistantJob.Step step) {
        if (step == null || step.kind == AssistantJob.Kind.PLAN) return context.getString(R.string.dock_assistant_works);
        // Of the Workspace it sets up, the name: the panes are seen.
        String does = step.builds() && step.workspace != null ? step.workspace : TerminalStep.command(step.command);
        does = does.trim().split("\n", 2)[0];
        return does.isEmpty() ? context.getString(R.string.dock_assistant_works) : does;
    }

    @Override
    @NonNull
    public DockAssistantSign sign() {
        return new CursorSign();
    }

    @Override
    @NonNull
    public android.graphics.Typeface serif() {
        return AssistantUi.serifFace(context);
    }

    @Override
    public void tapped(@NonNull DockAssistant.Tap tap, @NonNull DockAssistant now, @NonNull Predicate<Rect> at, boolean beside) {
        switch (tap) {
            case TALK: call(AssistantPageView::talk); break;
            case FIELD: call(AssistantPageView::write); break;
            case CHATS: call(page -> page.showChat(AssistantEntry.CHATS)); break;
            case FOLDER: call(AssistantPageView::openFolder); break;
            case MODEL: call(page -> page.dockAction(com.termux.launcherctl.LauncherToolRegistry.TOOL_ASSISTANT_MODEL)); break;
            case STOP: statuses.stop(now.ask != null); break;
            case REFUSE: answer(now, AssistantApprovals.Answer.REFUSE); break;
            case RUN: answer(now, AssistantApprovals.Answer.RUN); break;
            case ALWAYS: answer(now, AssistantApprovals.Answer.ALLOW_CHAT); break;
            case JOB: look(statuses.doing().chatId); break;
            default: tapped(at, beside); break;
        }
    }

    /** The user's word on the question the widget showed as they tapped; none on one that came under the finger. */
    private void answer(@NonNull DockAssistant now, @NonNull AssistantApprovals.Answer answer) {
        if (now.ask == null || android.os.SystemClock.uptimeMillis() - asksSince < AssistantAskView.READ_MS) return;
        answers.answer(now.ask.message, now.ask.step, answer);
    }

    private void tapped(@NonNull Predicate<Rect> at, boolean beside) {
        AssistantAnswers.Asked asks = statuses.asked();
        // On the page the question stands over the text field already, and over the Dock's own rows in every other place.
        if (asks != null && !stands && !host.isPageInFront()) ask(asks, at::test, beside);
        else if (chat.isOpen()) chat.close();
        // With something to say to them it says that; at rest, or at work on its own, it is there for a question.
        else if (asks != null || shown == DockAssistant.State.DONE || shown == DockAssistant.State.FAILED || host.isPageInFront()) look(statuses.chat());
        else call();
    }

    @NonNull
    private AssistantAskView.Question question(@NonNull AssistantAnswers.Asked asks) {
        // What a page or an app shows goes to whom the agent's own program works with.
        return new AssistantAskView.Question(asks.messageId, asks.step, asks.what, asks.agent != null ? asks.agent
            : AssistantModelPresenter.nameOf(context, TaiFeaturePlans.modelOf(context, TaiFunction.ASSISTANT), false), asks.agent);
    }

    private void ask(@NonNull AssistantAnswers.Asked asks, @NonNull AssistantPopupCard.Anchor at, boolean beside) {
        AssistantAskView view = new AssistantAskView(context, new AssistantAskView.Answers() {
            @Override public void answer(long message, int step, @NonNull AssistantApprovals.Answer answer) {
                close();
                answers.answer(message, step, answer);
            }

            @Override public void choose(long message, int step, @NonNull String choice) {
                close();
                answers.choose(message, step, choice);
            }
        });
        AssistantUi.Palette palette = AssistantUi.Palette.read(view);
        view.setPalette(palette);
        view.ask(question(asks));
        view.setVisibility(View.VISIBLE);
        card.dismiss();
        open = asks;
        int turned = context.getResources().getConfiguration().orientation;
        statuses.setCardOpen(true, false);
        card.show(new AssistantPopupCard.Card(new Fitted(context, view), at, WIDTH_DP, context.getString(R.string.dock_assistant_asks), palette).beside(beside).gone(() -> {
            // Closed with no answer: it waits on. Closed because the phone was turned it was not put off.
            if (open != asks) return;
            open = null;
            statuses.setCardOpen(false, turned == context.getResources().getConfiguration().orientation);
        }));
    }

    /** Down because it was answered, or there is nothing left to answer. */
    private void close() {
        open = null;
        card.dismiss();
        statuses.setCardOpen(false, false);
    }

    /** The question in the room there is: a long command scrolls, and the buttons stay in view. */
    private static final class Fitted extends FrameLayout {
        private final AssistantAskView view;

        Fitted(@NonNull Context context, @NonNull AssistantAskView view) {
            super(context);
            this.view = view;
            addView(view, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            if (view.takeAll()) view.forceLayout();
            int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            super.onMeasure(widthSpec, free);
            if (MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED) return;
            int over = getMeasuredHeight() - MeasureSpec.getSize(heightSpec);
            if (over <= 0 || !view.giveUp(over)) return;
            view.forceLayout();
            super.onMeasure(widthSpec, free);
        }
    }
}
