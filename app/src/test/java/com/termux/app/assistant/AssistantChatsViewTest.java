package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.termux.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantChatsViewTest {

    private final List<String> heard = new ArrayList<>();
    private AssistantChatsView view;
    private int height = 2000;

    @Before public void setUp() {
        Context context = new ContextThemeWrapper(ApplicationProvider.getApplicationContext(),
            com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        view = new AssistantChatsView(context, AssistantUi.Palette.read(new View(context)), new AssistantChatsView.Listener() {
            @Override public void onBack() { }
            @Override public void onNewChat() { }
            @Override public void onOpen(long chatId) { heard.add("open " + chatId); }
            @Override public void onDelete(@NonNull List<Long> chatIds, @NonNull String title) { heard.add("delete " + chatIds + " " + title); }
            @Override public void onHistory() { heard.add("history"); }
            @Override public void onQuery(@NonNull String query) { }
            @Override public void onSearchFocused(boolean focused) { }
            @Override public void onResized() { }
            @Override @NonNull public AssistantInboxRow.Actions inbox() { return new AssistantInboxRow.Actions() {
                @Override public void open(@NonNull AssistantInbox.Row row) { heard.add("go to " + row.key()); }
                @Override public void answer(@NonNull AssistantAnswers.Asked asked, boolean run) { heard.add((run ? "run " : "refuse ") + asked.messageId); }
                @Override public void remove(@NonNull AssistantInbox.Row row) { heard.add("remove " + row.key()); }
                @Override public void putOff(@NonNull AssistantInbox.Row row, @NonNull AssistantInboxRow at) { heard.add("later " + row.key()); }
            }; }
        });
    }

    private void show(boolean history, String query, int older, long... chats) {
        List<AssistantChat> all = new ArrayList<>();
        for (long id : chats) all.add(new AssistantChat(id, "Chat " + id, id, id));
        view.bind(new AssistantChatsView.Data(AssistantChatGroups.list(new ArrayList<>(), Collections.emptyMap(), Collections.emptyMap(), all, older),
            Collections.emptyMap(), true, query, history), -1L);
        settle();
    }

    private void settle() {
        view.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 1080, height);
    }

    private View seen(View in, String words) {
        if (in.getVisibility() != View.VISIBLE) return null;
        if (in instanceof TextView && words.contentEquals(((TextView) in).getText()) || words.contentEquals(String.valueOf(in.getContentDescription()))) return in;
        for (int i = 0; in instanceof ViewGroup && i < ((ViewGroup) in).getChildCount(); i++) {
            View found = seen(((ViewGroup) in).getChildAt(i), words);
            if (found != null) return found;
        }
        return null;
    }

    private void press(String words, boolean longer) {
        View on = seen(view, words);
        while (!on.isClickable()) on = (View) on.getParent();
        // A finger does nothing on what is not enabled; performClick would.
        if (!on.isEnabled()) return;
        if (longer) on.performLongClick();
        else on.performClick();
        settle();
    }

    private String said(int id) {
        return view.getContext().getString(id);
    }

    @Test public void aLongPressSelectsTapsAddAndTheTrashCanAsksForAllOfThem() {
        show(false, "", 4, 9, 8, 7);
        press("Chat 8", true);
        press("Chat 7", false);
        assertTrue("a tap selects now and opens nothing", heard.isEmpty());
        assertTrue(seen(view, view.getResources().getQuantityString(R.plurals.assistant_chats_selected, 2, 2)) != null);
        press(said(R.string.assistant_history), false);
        assertTrue("nor does the way to the older ones lead away", heard.isEmpty());
        press(said(R.string.assistant_delete), false);
        assertEquals(Arrays.asList("delete [8, 7] Chat 8"), heard);
    }

    private void waits(AssistantJob.Step what) {
        ConversationFakes.Runner runner = new ConversationFakes.Runner();
        runner.answering(9, 90);
        runner.job = AssistantJob.NONE.with(what.command, AssistantJob.State.ASKING, null, 0, false);
        AssistantInbox inbox = new AssistantInbox(ConversationFakes.answers(runner), () -> 5L);
        inbox.panesChanged();
        List<AssistantInboxRow.Shown> waiting = new ArrayList<>();
        for (AssistantInbox.Row row : inbox.rows(Arrays.asList(new AssistantChatStore.End(8, AssistantMessage.STATE_ERROR, 4, 0)))) {
            waiting.add(new AssistantInboxRow.Shown(row, "Chat " + row.chatId, null));
        }
        List<AssistantChat> chats = new ArrayList<>();
        for (long id : new long[] {9, 8, 7}) chats.add(new AssistantChat(id, "Chat " + id, id, id));
        view.bind(new AssistantChatsView.Data(AssistantChatGroups.list(waiting, Collections.emptyMap(), Collections.emptyMap(), chats, 0),
            Collections.emptyMap(), true, "", false), -1L);
        settle();
    }

    @Test public void aShortQuestionIsAnsweredInItsRowOnceItCanHaveBeenRead() {
        waits(AssistantJob.NONE.with("make", AssistantJob.State.ASKING, null, 0, false).last());
        press(said(R.string.assistant_job_run), false);
        assertTrue("too soon for a yes to this one", heard.isEmpty());
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(1));
        press(said(R.string.assistant_job_run), false);
        press("Chat 9", false);
        press("Chat 8", true);
        assertEquals(Arrays.asList("run 90", "go to chat 9", "later chat 8"), heard);
    }

    @Test public void whileChatsAreSelectedWhatWaitsDoesNothing() {
        waits(AssistantJob.NONE.with("make", AssistantJob.State.ASKING, null, 0, false).last());
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(1));
        press("Chat 7", true);
        press("Chat 9", false);
        press(said(R.string.assistant_job_run), false);
        assertTrue(heard.toString(), heard.isEmpty());
    }

    @Test public void theLastChatLetGoEndsTheSelecting() {
        show(false, "", 0, 9, 8);
        press("Chat 9", true);
        press("Chat 9", false);
        assertFalse(view.isSelecting());
        press("Chat 9", false);
        assertEquals(Arrays.asList("open 9"), heard);
    }

    @Test public void aSearchAddsToWhatIsSelected() {
        show(false, "", 0, 9, 8);
        press("Chat 9", true);
        show(false, "3", 0, 3);
        press("Chat 3", false);
        show(false, "", 0, 9, 8);
        press(said(R.string.assistant_delete), false);
        assertEquals(Arrays.asList("delete [9, 3] Chat 9"), heard);
    }

    @Test public void historysTrashCanAsksForAllItListsAndIsNotThereForASearch() {
        show(false, "", 2, 9);
        press(said(R.string.assistant_history), false);
        show(true, "", 0, 3, 2);
        press(said(R.string.assistant_history_clear), false);
        assertEquals(Arrays.asList("history", "delete [3, 2] Chat 3"), heard);
        show(true, "3", 0, 3);
        assertTrue(seen(view, said(R.string.assistant_history_clear)) == null);
    }

    @Test public void undoAtTheEndOfTheListShowsTheHistoryRowItBringsBack() {
        height = 400;
        long[] chats = new long[15];
        for (int i = 0; i < 15; i++) chats[i] = 30 - i;
        show(false, "", 0, chats);
        show(false, "", 2, chats);
        assertTrue("a list at its top stays there", seen(view, said(R.string.assistant_history)) == null);
        show(false, "", 0, chats);
        list(view).scrollToPosition(14);
        settle();
        show(false, "", 2, chats);
        assertTrue(seen(view, said(R.string.assistant_history)) != null);
    }

    /** Seen on a phone: a card closed over the list, and the keyboard rose for a search nobody had touched. */
    @Test public void focusWithNowhereToGoStaysWithTheList() {
        show(false, "", 0, 9);
        assertTrue(view.requestFocus());
        assertFalse(view.search().hasFocus());
        assertTrue(view.search().requestFocus());
    }

    private static RecyclerView list(View in) {
        if (in instanceof RecyclerView) return (RecyclerView) in;
        for (int i = 0; in instanceof ViewGroup && i < ((ViewGroup) in).getChildCount(); i++) {
            RecyclerView found = list(((ViewGroup) in).getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }
}
