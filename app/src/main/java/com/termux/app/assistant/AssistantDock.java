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
import com.termux.app.assistant.face.DockFace;
import com.termux.app.controlbar.ControlBar;
import com.termux.app.controlbar.DockAssistant;
import com.termux.app.controlbar.DockAssistantFace;

import java.util.function.Predicate;

/**
 * The Dock's Assistant widget and what a tap on it does: it opens the page, or, while a step waits for the
 * user's word, the page's own question ({@link AssistantAskView}) in a card at the widget. Main thread.
 */
public final class AssistantDock implements ControlBar.AssistantDoor {

    public interface Host {
        /** The widget shows {@code now}. */
        void show(@NonNull DockAssistant now);

        /** The Chats button says that {@code waiting} wait for the user's answer. */
        void waiting(int waiting);

        boolean isPageInFront();

        /** Goes to the page; the view it is, or null while there is none. */
        @Nullable AssistantPageView openPage();
    }

    private static final float WIDTH_DP = 400f;

    private final Host host;
    private final AssistantStatus status;
    private final AssistantStatus.Listener listener = this::onStatus;
    private final AssistantInbox.Listener inbox;
    private final AssistantPopupCard card;
    private final Context context;
    @Nullable private AssistantStatus.Asked open;

    /** {@code bar}: the view the widget's Dock stands in. */
    public AssistantDock(@NonNull View bar, @NonNull Host host) {
        this.host = host;
        status = AssistantStatus.shared();
        inbox = () -> host.waiting(AssistantInbox.shared().needs());
        card = new AssistantPopupCard(bar, true);
        context = bar.getContext();
    }

    public void start() {
        status.setListener(listener);
        AssistantInbox.shared().addListener(inbox);
        inbox.onInbox();
    }

    public void stop() {
        close();
        status.dropListener(listener);
        AssistantInbox.shared().removeListener(inbox);
    }

    private void onStatus(@NonNull DockAssistant now) {
        host.show(now);
        AssistantStatus.Asked asks = status.asked();
        // Answered on the page, stopped, or gone with its chat.
        if (open != null && (asks == null || !asks.is(open.messageId, open.step))) close();
    }

    @Override
    @NonNull
    public DockAssistantFace face(float density) {
        return new DockFace(density);
    }

    @Override
    public void tapped(@NonNull Predicate<Rect> at, boolean beside) {
        AssistantStatus.Asked asks = status.asked();
        // On the page the question stands over the text field already.
        if (asks != null && !host.isPageInFront()) {
            ask(asks, at::test, beside);
            return;
        }
        long chat = status.chat();
        AssistantPageView page = host.openPage();
        if (page != null && chat > 0L) page.showChat(chat);
    }

    private void ask(@NonNull AssistantStatus.Asked asks, @NonNull AssistantPopupCard.Anchor at, boolean beside) {
        AssistantAskView view = new AssistantAskView(context, new AssistantAskView.Answers() {
            @Override public void answer(long message, int step, @NonNull AssistantApprovals.Answer answer) {
                close();
                status.answer(message, step, answer);
            }

            @Override public void choose(long message, int step, @NonNull String choice) {
                close();
                status.choose(message, step, choice);
            }
        });
        AssistantUi.Palette palette = AssistantUi.Palette.read(view);
        view.setPalette(palette);
        // What a page or an app shows goes to whom the agent's own program works with.
        view.ask(new AssistantAskView.Question(asks.messageId, asks.step, asks.what, asks.agent != null ? asks.agent
            : AssistantModelPresenter.nameOf(context, TaiFeaturePlans.modelOf(context, TaiFunction.ASSISTANT), false), asks.agent));
        view.setVisibility(View.VISIBLE);
        card.dismiss();
        open = asks;
        int turned = context.getResources().getConfiguration().orientation;
        status.setCardOpen(true, false);
        card.show(new Fitted(context, view), at, beside, WIDTH_DP, context.getString(R.string.dock_assistant_asks), palette, () -> {
            // Closed with no answer: it waits on. Closed because the phone was turned it was not put off.
            if (open != asks) return;
            open = null;
            status.setCardOpen(false, turned == context.getResources().getConfiguration().orientation);
        });
    }

    /** Down because it was answered, or there is nothing left to answer. */
    private void close() {
        open = null;
        card.dismiss();
        status.setCardOpen(false, false);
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
