package com.termux.app.assistant;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The card at the Dock's Chats button: what waits for the user's answer, the newest chats, the way to all of them, and a new one. */
final class AssistantChatsCard {
    private static final float WIDTH_DP = 304f;
    /** As many chats have a row, and more only when they wait for an answer: the way to a new one stays in view under them. */
    static final int MOST = 5;

    interface Host {
        /** The chat the page shows; 0 or below for a new one. */
        long openChat();

        /** Nothing was asked in the open chat yet: it is the new one. */
        boolean isNew();

        /** The newest chats, the newest first. */
        @NonNull List<AssistantChat> recent();

        boolean isDeleted(long chatId);

        /** Off the main thread. */
        @Nullable AssistantChat chat(long id);

        /** What the end of the chat's row says: when it was last written in, or what it does. */
        @NonNull String says(@NonNull AssistantChat chat);

        void open(long chatId);

        void goTo(@NonNull AssistantInbox.Pane pane);

        void openAll();

        void openNew();

        /** Runs {@code work} off the main thread, then {@code then} on it. */
        void away(@NonNull Runnable work, @NonNull Runnable then);
    }

    @NonNull private final AssistantPopupCard card;
    @NonNull private final Host host;

    AssistantChatsCard(@NonNull AssistantPopupCard card, @NonNull Host host) {
        this.card = card;
        this.host = host;
    }

    void show(@NonNull Context c, @NonNull AssistantPopupCard.Anchor at, @NonNull AssistantUi.Palette p) {
        List<AssistantInbox.Row> waits = waits(AssistantInbox.shared().rows(Collections.emptyList()));
        Map<Long, AssistantChat> chats = new HashMap<>();
        for (AssistantChat chat : host.recent()) chats.put(chat.id, chat);
        Set<Long> unknown = new HashSet<>();
        for (AssistantInbox.Row row : waits) if (row.pane == null && !chats.containsKey(row.chatId)) unknown.add(row.chatId);
        if (unknown.isEmpty()) {
            show(c, at, p, waits, chats);
            return;
        }
        Map<Long, AssistantChat> found = new HashMap<>();
        host.away(() -> {
            for (long id : unknown) {
                AssistantChat chat = host.chat(id);
                if (chat != null) found.put(id, chat);
            }
        }, () -> {
            chats.putAll(found);
            show(c, at, p, waits, chats);
        });
    }

    /** Those of {@code rows} the Dock's button counts: what asks, but for the chat the user looks at. */
    @VisibleForTesting
    @NonNull
    List<AssistantInbox.Row> waits(@NonNull List<AssistantInbox.Row> rows) {
        List<AssistantInbox.Row> out = new ArrayList<>();
        for (AssistantInbox.Row row : rows) {
            if (row.needs && (row.pane != null || row.chatId != host.openChat() && !host.isDeleted(row.chatId))) out.add(row);
        }
        return out;
    }

    /** The newest that have a row under {@code waits}: neither one of those, nor the one that is open. */
    @VisibleForTesting
    @NonNull
    List<AssistantChat> newest(@NonNull List<AssistantInbox.Row> waits) {
        Set<Long> above = new HashSet<>();
        for (AssistantInbox.Row row : waits) above.add(row.chatId);
        List<AssistantChat> out = new ArrayList<>();
        for (AssistantChat chat : host.recent()) {
            if (waits.size() + out.size() >= MOST) break;
            if (chat.id != host.openChat() && !above.contains(chat.id) && !host.isDeleted(chat.id)) out.add(chat);
        }
        return out;
    }

    private void show(@NonNull Context c, @NonNull AssistantPopupCard.Anchor at, @NonNull AssistantUi.Palette p,
                      @NonNull List<AssistantInbox.Row> waits, @NonNull Map<Long, AssistantChat> chats) {
        AssistantCardList list = new AssistantCardList(c, p);
        String asks = c.getString(R.string.assistant_chat_asks);
        for (AssistantInbox.Row row : waits) {
            AssistantChat chat = chats.get(row.chatId);
            list.chat(AssistantInboxRow.name(c, new AssistantInboxRow.Shown(row, chat == null ? "" : chat.title, null, false)), asks, "", gone(() -> {
                if (row.pane == null) host.open(row.chatId);
                else host.goTo(row.pane);
            }));
        }
        for (AssistantChat chat : newest(waits)) {
            list.chat(chat.title.isEmpty() ? c.getString(R.string.assistant_chat_title_new) : chat.title, null, host.says(chat), gone(() -> host.open(chat.id)));
        }
        list.row(0, c.getString(R.string.assistant_all_chats), null, R.drawable.ic_assistant_arrow_end, gone(host::openAll));
        if (!host.isNew()) list.rule().row(R.drawable.ic_assistant_add, c.getString(R.string.assistant_new_chat), null, 0, gone(host::openNew));
        card.show(list.view, at, WIDTH_DP, c.getString(R.string.assistant_chats_title), p, null);
    }

    @NonNull
    private Runnable gone(@NonNull Runnable then) {
        return () -> {
            card.dismiss();
            then.run();
        };
    }
}
