package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Which chats stand on the Chats card. */
@RunWith(RobolectricTestRunner.class)
public class AssistantChatsCardTest {
    private final ConversationFakes.Runner runner = new ConversationFakes.Runner();
    private final AssistantInbox inbox = new AssistantInbox(() -> runner, () -> 5L);
    private final List<AssistantChat> recent = new ArrayList<>();
    private long open = 3, deleted = -9;

    private final AssistantChatsCard card = new AssistantChatsCard(null, new AssistantChatsCard.Host() {
        @Override public long openChat() { return open; }
        @Override public boolean isNew() { return false; }
        @NonNull @Override public List<AssistantChat> recent() { return recent; }
        @Override public boolean isDeleted(long chatId) { return chatId == deleted; }
        @Nullable @Override public AssistantChat chat(long id) { return null; }
        @NonNull @Override public String says(@NonNull AssistantChat chat) { return ""; }
        @Override public void open(long chatId) { }
        @Override public void goTo(@NonNull AssistantInbox.Pane pane) { }
        @Override public void openAll() { }
        @Override public void openNew() { }
        @Override public void away(@NonNull Runnable work, @NonNull Runnable then) { }
    });

    private void asks(long chat) {
        runner.answering(chat, chat * 10);
        runner.job = AssistantJob.NONE.with("make", AssistantJob.State.ASKING, null, 0, false);
        inbox.onMessageChanged(chat, chat * 10);
    }

    private String waits() {
        StringBuilder out = new StringBuilder();
        for (AssistantInbox.Row row : card.waits(inbox.rows(Collections.emptyList()))) out.append(row.chatId).append(' ');
        return out.toString();
    }

    private String newest() {
        StringBuilder out = new StringBuilder();
        for (AssistantChat chat : card.newest(card.waits(inbox.rows(Collections.emptyList())))) out.append(chat.id).append(' ');
        return out.toString();
    }

    @Test
    public void whatWaitsStandsOverTheNewestAndEachOnce() {
        for (long id = 9; id > 0; id--) recent.add(new AssistantChat(id, "chat " + id, id, id));
        assertEquals("five, without the one that is open", "9 8 7 6 5 ", newest());
        asks(7);
        assertEquals("7 ", waits());
        assertEquals("9 8 6 5 ", newest());
        open = 7;
        assertEquals("the user looks at its question", "", waits());
        assertEquals("9 8 6 5 4 ", newest());
        open = 3;
        deleted = 7;
        assertEquals("", waits());
        assertEquals("one whose delete can still be undone is not there", "9 8 6 5 4 ", newest());
    }
}
