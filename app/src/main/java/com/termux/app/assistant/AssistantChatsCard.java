package com.termux.app.assistant;

import android.content.Context;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

import java.util.List;

/**
 * The card with every chat ({@link AssistantChatsView}). On a page whose field stands free it takes the place of that, from
 * the search at the thumb up; over a Dock it stands on the field. It comes up with its chats in it, so it does not grow as
 * they are read. Main thread.
 */
final class AssistantChatsCard implements AssistantChatsView.Listener {
    private static final float WIDTH_DP = 480f, MOST_DP = 560f;

    interface Host {
        /** Reads the chats for {@link #bind}; {@code history}: the older ones. */
        void load(@NonNull String query, boolean history);

        /** The card came, or it went; the chat under it is looked at again then. */
        void onChatsCard(boolean open);

        void open(long chatId);

        void openNew();

        void delete(@NonNull List<Long> chatIds, @NonNull String title);

        @NonNull AssistantInboxRow.Actions inbox();

        /** The search took or lost the focus: the launcher's keyboard follows. */
        void searches(boolean focused);

        /** The launcher's keyboard goes down; false when it is. */
        boolean lowerKeyboard();

        boolean onKeyboard(float rawX, float rawY);
    }

    @NonNull private final AssistantPopupCard card;
    @NonNull private final Host host;
    /** Null while the card is not there. */
    @Nullable private AssistantChatsView view;
    /** It was asked for, and opens once its chats are read; null when it was not. */
    @Nullable private Opening opening;
    private boolean history;
    /** The chats as they were last read, which it opens with while they are read again. */
    @Nullable private AssistantChatsView.Data last;
    private long openChat;

    private static final class Opening {
        final Context context;
        final AssistantPopupCard.Anchor at;
        final boolean covers;
        final AssistantUi.Palette palette;

        Opening(@NonNull Context context, @NonNull AssistantPopupCard.Anchor at, boolean covers, @NonNull AssistantUi.Palette palette) {
            this.context = context;
            this.at = at;
            this.covers = covers;
            this.palette = palette;
        }
    }

    AssistantChatsCard(@NonNull AssistantPopupCard card, @NonNull Host host) {
        this.card = card;
        this.host = host;
    }

    /** {@code covers}: it takes the place of what it opens at. */
    void open(@NonNull Context c, @NonNull AssistantPopupCard.Anchor at, boolean covers, @NonNull AssistantUi.Palette p) {
        if (isOpen()) return;
        history = false;
        opening = new Opening(c, at, covers, p);
        host.onChatsCard(true);
        if (last != null) bind(last, openChat);
        load();
    }

    /** Reads the chats before they are asked for. */
    void prepare() {
        if (!isOpen()) host.load("", false);
    }

    /** Whether it is there, or on its way. */
    boolean isOpen() {
        return view != null || opening != null;
    }

    void close() {
        if (opening != null) {
            opening = null;
            host.onChatsCard(false);
        }
        card.dismiss();
    }

    /** The search while it is typed into; null else. */
    @Nullable
    EditText typing() {
        return view != null && view.search().hasFocus() ? view.search() : null;
    }

    /** What is in it may have changed. */
    void load() {
        if (isOpen()) host.load(view == null ? "" : view.query(), history);
    }

    /** The chats that were asked for. A list asked for before the other page took its place comes too late. */
    void bind(@NonNull AssistantChatsView.Data data, long openChat) {
        this.openChat = openChat;
        if (!data.history && data.query.isEmpty()) last = data;
        if (!isOpen() || data.history != history) return;
        if (data.history && data.query.isEmpty() && data.items.isEmpty()) {
            turn(false);
            return;
        }
        Opening first = opening;
        if (first == null) {
            view.bind(data, openChat);
            return;
        }
        opening = null;
        AssistantChatsView made = new AssistantChatsView(first.context, first.palette, this);
        view = made;
        made.bind(data, openChat);
        AssistantPopupCard.Card next = new AssistantPopupCard.Card(made, first.at, WIDTH_DP, first.context.getString(R.string.assistant_chats_title), first.palette)
            .types(host::onKeyboard).back(this::back).gone(() -> {
                if (view != made) return;
                view = null;
                host.onChatsCard(false);
            });
        card.show(first.covers ? next.covers(MOST_DP) : next);
    }

    void stopSelecting() {
        if (view != null) view.stopSelecting();
    }

    /** A step back in the card; false when there is none, and Back closes it. */
    boolean back() {
        if (view == null) return false;
        if (typing() != null && host.lowerKeyboard()) return true;
        if (view.isSelecting()) {
            view.stopSelecting();
        } else if (history) {
            turn(false);
        } else {
            return false;
        }
        return true;
    }

    /** The older chats in the place of the newest, or these again. */
    private void turn(boolean toHistory) {
        history = toHistory;
        // What was typed was looked for on the page that is left.
        if (view != null) view.resetSearch();
        load();
    }

    @Override public void onBack() { if (!back()) close(); }

    @Override public void onHistory() { turn(true); }

    @Override public void onQuery(@NonNull String query) { load(); }

    @Override public void onResized() { card.refit(); }

    @Override public void onSearchFocused(boolean focused) { host.searches(focused); }

    @Override public void onDelete(@NonNull List<Long> chatIds, @NonNull String title) { host.delete(chatIds, title); }

    @NonNull @Override public AssistantInboxRow.Actions inbox() { return host.inbox(); }

    @Override
    public void onOpen(long chatId) {
        close();
        host.open(chatId);
    }

    @Override
    public void onNewChat() {
        close();
        host.openNew();
    }
}
