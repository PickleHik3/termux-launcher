package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** When the Chats card opens, and what Back does in it. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantChatsCardTest {
    private final List<String> heard = new ArrayList<>();
    private Activity activity;
    private FrameLayout page;
    private boolean keyboard;
    private AssistantChatsCard card;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        page = new FrameLayout(activity);
        activity.setContentView(page);
        settle();
        card = new AssistantChatsCard(new AssistantPopupCard(page, null), new AssistantChatsCard.Host() {
            @Override public void load(@NonNull String query, boolean history) { heard.add(history ? "older" : "load" + (query.isEmpty() ? "" : " " + query)); }
            @Override public void onChatsCard(boolean open) { heard.add(open ? "came" : "went"); }
            @Override public void open(long chatId) { heard.add("open " + chatId); }
            @Override public void openNew() { heard.add("new"); }
            @Override public void delete(@NonNull List<Long> chatIds, @NonNull String title) { }
            @NonNull @Override public AssistantInboxRow.Actions inbox() { return new AssistantInboxRow.Actions() {
                @Override public void open(@NonNull AssistantInbox.Row row) { }
                @Override public void answer(@NonNull AssistantAnswers.Asked asked, boolean run) { }
                @Override public void remove(@NonNull AssistantInbox.Row row) { }
                @Override public void putOff(@NonNull AssistantInbox.Row row, @NonNull AssistantInboxRow at) { }
            }; }
            @Override public void searches(boolean focused) { }
            @Override public boolean lowerKeyboard() {
                boolean was = keyboard;
                keyboard = false;
                return was;
            }
            @Override public boolean onKeyboard(float rawX, float rawY) { return false; }
        });
    }

    private static void settle() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
    }

    private static AssistantChatsView.Data chats(boolean history, long... ids) {
        List<AssistantChat> all = new ArrayList<>();
        for (long id : ids) all.add(new AssistantChat(id, "Chat " + id, id, id));
        return new AssistantChatsView.Data(AssistantChatGroups.list(new ArrayList<>(), Collections.emptyMap(), Collections.emptyMap(), all, history ? 0 : 3),
            Collections.emptyMap(), true, "", history);
    }

    private void open() {
        card.open(activity, AssistantPopupCard.Anchor.of(page), false, AssistantUi.Palette.read(new View(activity)));
        settle();
    }

    @Test public void theFirstTimeItWaitsForItsChatsAndThenItOpensWithTheLast() {
        card.prepare();
        open();
        assertTrue("it is on its way", card.isOpen());
        assertFalse("and there is nothing to go back in", card.back());
        card.bind(chats(false, 9, 8), -1);
        settle();
        card.close();
        settle();
        assertFalse(card.isOpen());
        open();
        // With no list from anywhere since: what is there is that of before.
        card.onHistory();
        assertTrue(card.back());
        assertEquals(Arrays.asList("load", "came", "load", "went", "came", "load", "older", "load"), heard);
    }

    @Test public void aListOfThePageThatWasLeftComesTooLate() {
        open();
        card.bind(chats(false, 9), -1);
        settle();
        card.onHistory();
        heard.clear();
        card.bind(chats(false, 9, 8), -1);
        assertTrue("it is still that of the older ones", card.back());
        card.onHistory();
        heard.clear();
        // The last of the older ones was deleted.
        card.bind(chats(true), -1);
        assertEquals("the newest again", Collections.singletonList("load"), heard);
        assertFalse(card.back());
    }

    @Test public void aClosedCardIsToldOfOnceAndAChatIsOpenedFromIt() {
        open();
        card.close();
        assertEquals("before its chats were there", Arrays.asList("came", "load", "went"), heard);
        open();
        card.bind(chats(false, 9), -1);
        settle();
        heard.clear();
        card.onOpen(9);
        settle();
        assertEquals("open 9", heard.get(heard.size() - 1).startsWith("open") ? heard.get(heard.size() - 1) : heard.get(0));
        assertEquals(1, Collections.frequency(heard, "went"));
    }
}
