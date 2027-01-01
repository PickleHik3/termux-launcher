package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

@RunWith(RobolectricTestRunner.class)
public class AssistantChatGroupsTest {

    private static final TimeZone ZONE = TimeZone.getTimeZone("UTC");

    private static long at(int year, int month, int day, int hour, int minute) {
        Calendar c = Calendar.getInstance(ZONE);
        c.clear();
        c.set(year, month - 1, day, hour, minute, 0);
        return c.getTimeInMillis();
    }

    /** Thursday 5 November 2026, 12:00. */
    private static final long NOW = at(2026, 11, 5, 12, 0);

    private static AssistantChat chat(long id, long updated) {
        return new AssistantChat(id, "c" + id, updated, updated);
    }

    @Test
    public void groupsFollowTheCalendarDayNotTheHourCount() {
        assertEquals(AssistantChatGroups.Day.TODAY, AssistantChatGroups.dayOf(at(2026, 11, 5, 0, 0), NOW, ZONE));
        assertEquals(AssistantChatGroups.Day.YESTERDAY, AssistantChatGroups.dayOf(at(2026, 11, 4, 23, 59), NOW, ZONE));
        assertEquals(AssistantChatGroups.Day.YESTERDAY, AssistantChatGroups.dayOf(at(2026, 11, 4, 0, 0), NOW, ZONE));
        assertEquals(AssistantChatGroups.Day.WEEK, AssistantChatGroups.dayOf(at(2026, 11, 3, 23, 59), NOW, ZONE));
        assertEquals(AssistantChatGroups.Day.WEEK, AssistantChatGroups.dayOf(at(2026, 10, 30, 8, 0), NOW, ZONE));
        assertEquals(AssistantChatGroups.Day.EARLIER, AssistantChatGroups.dayOf(at(2026, 10, 29, 23, 59), NOW, ZONE));
        assertEquals(AssistantChatGroups.Day.EARLIER, AssistantChatGroups.dayOf(at(2025, 12, 1, 8, 0), NOW, ZONE));
    }

    @Test
    public void aShortNightStillCountsAsYesterday() {
        long justAfterMidnight = at(2026, 11, 5, 0, 5);
        assertEquals(AssistantChatGroups.Day.YESTERDAY,
            AssistantChatGroups.dayOf(at(2026, 11, 4, 23, 50), justAfterMidnight, ZONE));
    }

    /** The chats of the list by their ids, and "-" for a line. */
    private static String said(List<AssistantChatGroups.Item> items) {
        StringBuilder out = new StringBuilder();
        for (AssistantChatGroups.Item each : items) {
            if (each.isLine()) out.append("- ");
            else if (each.older > 0) out.append(each.older).append(" older ");
            else if (each.waits != null) out.append(each.waits.row.needs ? "asks" : "ended").append(each.waits.row.chatId).append(' ');
            else out.append(each.does != null ? "works" : "").append(each.chat.id).append(' ');
        }
        return out.toString().trim();
    }

    @Test
    public void whatAsksWorksAndEndedStandsOverALineAndNoChatTwice() {
        ConversationFakes.Runner runner = new ConversationFakes.Runner();
        runner.answering(4, 40);
        runner.job = AssistantJob.NONE.with("make", AssistantJob.State.ASKING, null, 0, false);
        AssistantInbox inbox = new AssistantInbox(ConversationFakes.answers(runner), () -> NOW);
        inbox.panesChanged();
        List<AssistantInboxRow.Shown> waiting = new ArrayList<>();
        for (AssistantInbox.Row row : inbox.rows(java.util.Arrays.asList(new AssistantChatStore.End(3, AssistantMessage.STATE_COMPLETE, NOW, 0))))
            waiting.add(new AssistantInboxRow.Shown(row, "c", null));
        List<AssistantChat> chats = java.util.Arrays.asList(chat(1, NOW), chat(2, NOW - 1), chat(3, NOW - 2), chat(4, NOW - 3), chat(5, NOW - 4));
        java.util.Map<Long, AssistantChat> byId = new java.util.HashMap<>();
        for (AssistantChat each : chats) byId.put(each.id, each);
        java.util.Map<Long, String> does = new java.util.LinkedHashMap<>();
        does.put(5L, "Runs the tests");
        does.put(4L, "Waits");
        does.put(77L, "one that is not read yet");
        assertEquals("asks4 works5 ended3 - 1 2 6 older", said(AssistantChatGroups.list(waiting, does, byId, chats, 6)));
    }

    @Test
    public void withNothingGoingOnThereIsNoLine() {
        List<AssistantChat> chats = java.util.Arrays.asList(chat(1, NOW), chat(2, NOW - 1));
        java.util.Map<Long, AssistantChat> none = java.util.Collections.emptyMap();
        assertEquals("1 2", said(AssistantChatGroups.list(new ArrayList<>(), java.util.Collections.emptyMap(), none, chats, 0)));
        assertEquals("", said(AssistantChatGroups.list(new ArrayList<>(), java.util.Collections.emptyMap(), none, new ArrayList<>(), 0)));
    }

    @Test
    public void timeLabelsFollowTheirDay() {
        assertEquals("18:42", AssistantChatGroups.timeLabel(at(2026, 11, 5, 18, 42), NOW, ZONE, Locale.ENGLISH, true, "Yesterday"));
        assertEquals("Yesterday", AssistantChatGroups.timeLabel(at(2026, 11, 4, 21, 3), NOW, ZONE, Locale.ENGLISH, true, "Yesterday"));
        assertEquals("Mon", AssistantChatGroups.timeLabel(at(2026, 11, 2, 9, 0), NOW, ZONE, Locale.ENGLISH, true, "Yesterday"));
        assertEquals("28 Oct", AssistantChatGroups.timeLabel(at(2026, 10, 28, 9, 0), NOW, ZONE, Locale.ENGLISH, true, "Yesterday"));
        assertEquals("3 Dec 2025", AssistantChatGroups.timeLabel(at(2025, 12, 3, 9, 0), NOW, ZONE, Locale.ENGLISH, true, "Yesterday"));
    }
}
