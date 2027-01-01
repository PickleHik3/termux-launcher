package com.termux.app.assistant;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.ai.ModelSize;
import com.termux.ai.TaiRemoteClient;
import com.termux.ai.TaiRemotePresets;
import com.termux.ai.TaiRemoteProvider;
import com.termux.ai.TaiRemoteSettings;
import com.termux.ai.TaiTierPolicy;
import com.termux.app.assistant.link.CodingAgent;
import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.controlbar.dock.edit.DockAssistantItem;
import com.termux.app.notice.AppNotice;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Takes a new user from the first look at the Assistant to the first answer (ADR 0105): the card that asks who answers, the
 * things to try, and the offer of its button on the Dock. How far they are is kept ({@link AssistantFirstStart}).
 */
final class AssistantFirstSteps implements AssistantFirstCard.Host {
    /** What it needs of the page. */
    interface Page {
        @NonNull AssistantUi.Palette palette();

        /** {@code agent} answers from now on, or once it is installed. */
        void answers(@NonNull CodingAgent agent, boolean here);

        /** {@code model} of the service that was just set up answers from now on. */
        void answersOnline(@NonNull String model);

        /** The phone's own model answers, once it is there. */
        void answersOnPhone();

        void openModels();

        /** Into the field, and not sent. */
        void write(@NonNull String words);

        void open(@NonNull Intent intent);

        void redraw();
    }

    /** How things stand on the page. */
    static final class Stands {
        /** The open chat has nothing in it. */
        boolean empty;
        /** Who answers can, as far as is known. */
        boolean ready;
        /** An agent is to answer, and is being installed or waits for a sign-in. */
        boolean agentComes;
        /** Who answers can work in files and terminals. */
        boolean works;
        /** The last thing in the chat is an answer that ended well. */
        boolean answered;
    }

    private final Context context;
    private final AssistantChatView view;
    private final Page page;
    private final Executor beside, main;
    @NonNull private AssistantFirstStart start;
    @Nullable private AssistantFirstCard card;
    @Nullable private AssistantTryCard tries;
    @NonNull private AssistantUi.Palette palette;
    @NonNull private List<CodingAgent> here = Collections.emptyList(), store = Collections.emptyList();
    /** What the phone's own model is said to be; null where the phone runs none. */
    @Nullable private String phone;
    private boolean phoneHere;

    /** {@code beside}: off the main thread, for what may take its time. */
    AssistantFirstSteps(@NonNull Context context, @NonNull AssistantChatView view, @NonNull Page page, @NonNull Executor beside, @NonNull Executor main) {
        this.context = context;
        this.view = view;
        this.page = page;
        this.beside = beside;
        this.main = main;
        palette = page.palette();
        start = AssistantFirstStart.of(context);
    }

    /** The page comes in front: until then the launcher's own setup may still settle who answers. */
    void look() {
        start = AssistantFirstStart.begun(context);
        phone = isOver() || !TaiTierPolicy.Env.forDevice(context).localModelsSupported() ? null
            : context.getString(R.string.assistant_first_phone_size, AssistantModelPresenter.nameOf(context, AssistantModelStatus.MODEL_E2B, false),
                ModelSize.text(ModelSize.catalog(context).bytesOf(AssistantModelStatus.MODEL_E2B)));
    }

    boolean isOver() {
        return start.step() == AssistantFirstStart.Step.DONE;
    }

    /** Whether the user is asked who answers, which needs to know who is there. */
    boolean asksWho() {
        return start.step() == AssistantFirstStart.Step.WHO;
    }

    void applyPalette(@NonNull AssistantUi.Palette p) {
        palette = p;
        // The one that asks is dressed with the field it stands in.
        if (tries != null) tries.applyPalette(p);
    }

    void setAgents(@NonNull List<CodingAgent> here, @NonNull List<CodingAgent> store) {
        this.here = here;
        this.store = store;
        offer();
    }

    void setPhoneHere(boolean is) {
        phoneHere = is;
        offer();
    }

    private void offer() {
        if (card != null) card.setOffer(new AssistantFirstCard.Offer(here, store, phone, phoneHere));
    }

    void show(@NonNull Stands now) {
        if (start.step() == AssistantFirstStart.Step.TRY && now.answered) {
            start.to(DockAssistantItem.isOn(DockLayoutStore.shared(context).current()) ? AssistantFirstStart.Step.DONE : AssistantFirstStart.Step.DOCK);
        }
        AssistantFirstStart.Step step = start.step();
        boolean asks = step == AssistantFirstStart.Step.WHO && now.empty;
        boolean shows = step == AssistantFirstStart.Step.TRY && now.empty && now.ready;
        if (asks && card == null) {
            card = new AssistantFirstCard(context, palette, this);
            offer();
        } else if (!asks) {
            card = null;
        }
        view.composer().setFirst(card);
        if (shows && (tries == null || tries.jobs != now.works)) tries = new AssistantTryCard(context, palette, now.works, page::write);
        else if (!shows) tries = null;
        view.setTries(tries);
        view.setAsksWho(asks || step == AssistantFirstStart.Step.TRY && now.empty && now.agentComes);
    }

    /** Back's work on the card: from the key to who answers. */
    boolean back() {
        return card != null && card.back();
    }

    // ------------------------------------------------------------------------------- who answers

    @Override
    public void onAgent(@NonNull CodingAgent agent, boolean here) {
        start.to(AssistantFirstStart.Step.TRY);
        page.answers(agent, here);
        page.redraw();
    }

    @Override
    public void onPhone() {
        start.to(AssistantFirstStart.Step.TRY);
        page.answersOnPhone();
        page.redraw();
    }

    @Override
    public void onNotNow() {
        start.to(AssistantFirstStart.Step.TRY);
        page.redraw();
    }

    /** What was picked is called off before anyone answered: the user is asked again. */
    void again() {
        if (start.step() != AssistantFirstStart.Step.TRY) return;
        start.to(AssistantFirstStart.Step.WHO);
    }

    boolean canAskAgain() {
        return start.step() == AssistantFirstStart.Step.TRY;
    }

    @Override
    public void onKeyPage(@NonNull TaiRemotePresets.Preset service) {
        page.open(new Intent(Intent.ACTION_VIEW, Uri.parse(service.keyPageUrl)));
    }

    @Override
    public void onPasteKey(@NonNull TaiRemotePresets.Preset service) {
        String key = copied();
        AssistantFirstCard its = card;
        if (its == null) return;
        if (key.isEmpty()) {
            its.setKey(false, context.getString(R.string.assistant_first_no_key));
            return;
        }
        its.setKey(true, "");
        int turn = its.turn();
        Context app = context.getApplicationContext();
        beside.execute(() -> {
            TaiRemoteSettings settings = new TaiRemoteSettings(app);
            boolean kept = settings.use(service, key);
            TaiRemoteSettings.Connection connection = settings.connection();
            TaiRemoteClient.TestResult result = kept ? TaiRemoteProvider.clientFor(app, connection).testConnection(connection.modelId) : null;
            TaiRemoteClient.Failure failure = result == null || result.ok ? null : result.failure();
            boolean refused = !kept || failure == TaiRemoteClient.Failure.BAD_KEY || failure == TaiRemoteClient.Failure.OFFLINE;
            // It is asked for again, and what did not work must not answer meanwhile.
            if (refused && connection.equals(new TaiRemoteSettings(app).connection())) settings.clearAll();
            main.execute(() -> {
                if (turn != its.turn() || card != its) return;
                if (refused) {
                    its.setKey(false, context.getString(!kept ? R.string.tai_remote_api_key_save_failed : failure == TaiRemoteClient.Failure.OFFLINE
                        ? R.string.tai_remote_test_offline : R.string.tai_remote_test_bad_key, service.displayName));
                    return;
                }
                start.to(AssistantFirstStart.Step.TRY);
                page.answersOnline(connection.modelId);
                page.redraw();
                // The key is good, and the model it starts with is not there any more.
                if (failure == TaiRemoteClient.Failure.OTHER) page.openModels();
            });
        });
    }

    @NonNull
    private String copied() {
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = clipboard == null ? null : clipboard.getPrimaryClip();
        CharSequence text = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).getText();
        // A key has no spaces: more than one word is something else that was copied.
        String key = text == null ? "" : text.toString().trim();
        return key.matches("\\S+") ? key : "";
    }

    // ------------------------------------------------------------------------------- the Dock

    /** The offer of its button on the Dock, after the first answer; null for none. */
    @Nullable
    AssistantNoticeView.Content dockOffer() {
        if (start.step() != AssistantFirstStart.Step.DOCK) return null;
        return new AssistantNoticeView.Content(context.getString(R.string.assistant_first_dock), context.getString(R.string.assistant_first_dock_note), -1, false,
            context.getString(R.string.assistant_not_now), this::end, context.getString(R.string.dock_editor_add), () -> {
                DockLayoutStore docks = DockLayoutStore.shared(context);
                docks.update((DockLayoutStore.Rewrite) DockAssistantItem::with);
                end();
                if (!DockAssistantItem.isOn(docks.current())) AppNotice.show(context, context.getString(R.string.assistant_first_dock_full));
            }, false);
    }

    private void end() {
        start.to(AssistantFirstStart.Step.DONE);
        page.redraw();
    }
}
