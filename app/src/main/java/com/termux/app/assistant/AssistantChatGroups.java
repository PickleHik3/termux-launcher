package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * What the Chats card lists, in its order, and what a chat's row says of its day. Today is since midnight, the week the six
 * days before that. Pure and given its clock, so the boundaries are tested.
 */
public final class AssistantChatGroups {

    enum Day { TODAY, YESTERDAY, WEEK, EARLIER }

    /** As many of the newest chats stand in the card; the older ones are on its History page. */
    static final int NEWEST = 15;

    /** A row of the card: one that waits for the user, a chat, the way to the older chats, or the line between two groups. */
    static final class Item {
        /** A question, or one that ended while the user looked elsewhere. */
        @Nullable final AssistantInboxRow.Shown waits;
        @Nullable final AssistantChat chat;
        /** What the chat does now; null for one at rest. */
        @Nullable final String does;
        /** How many chats the History page holds, for the row that leads there; 0 for any other. */
        final int older;

        private Item(@Nullable AssistantInboxRow.Shown waits, @Nullable AssistantChat chat, @Nullable String does, int older) {
            this.waits = waits;
            this.chat = chat;
            this.does = does;
            this.older = older;
        }

        boolean isLine() {
            return waits == null && chat == null && older == 0;
        }
    }

    private AssistantChatGroups() {
    }

    /**
     * What asks, what works and what ended, over a line the other {@code chats}, the newest first, and the way to the
     * {@code older} ones. A chat stands there once.
     *
     * @param does what those at work do, by chat, the one that began first first; {@code byId} knows them
     */
    @NonNull
    static List<Item> list(@NonNull List<AssistantInboxRow.Shown> waiting, @NonNull Map<Long, String> does, @NonNull Map<Long, AssistantChat> byId,
                           @NonNull List<AssistantChat> chats, int older) {
        List<Item> out = new ArrayList<>(), ended = new ArrayList<>();
        Set<Long> there = new HashSet<>();
        for (AssistantInboxRow.Shown each : waiting) {
            (each.row.needs ? out : ended).add(new Item(each, null, null, 0));
            there.add(each.row.chatId);
        }
        for (Map.Entry<Long, String> each : does.entrySet()) {
            AssistantChat chat = byId.get(each.getKey());
            if (chat != null && there.add(chat.id)) out.add(new Item(null, chat, each.getValue(), 0));
        }
        out.addAll(ended);
        boolean over = !out.isEmpty();
        for (AssistantChat chat : chats) {
            if (there.contains(chat.id)) continue;
            if (over) out.add(new Item(null, null, null, 0));
            over = false;
            out.add(new Item(null, chat, null, 0));
        }
        if (older > 0) out.add(new Item(null, null, null, older));
        return out;
    }

    /** Whole days from {@code thenMs}'s date to {@code nowMs}'s, in {@code zone}. */
    static int daysAgo(long thenMs, long nowMs, @NonNull TimeZone zone) {
        Calendar then = Calendar.getInstance(zone);
        then.setTimeInMillis(thenMs);
        Calendar now = Calendar.getInstance(zone);
        now.setTimeInMillis(nowMs);
        then.set(Calendar.HOUR_OF_DAY, 12);
        now.set(Calendar.HOUR_OF_DAY, 12);
        then.set(Calendar.MINUTE, 0);
        now.set(Calendar.MINUTE, 0);
        then.set(Calendar.SECOND, 0);
        now.set(Calendar.SECOND, 0);
        then.set(Calendar.MILLISECOND, 0);
        now.set(Calendar.MILLISECOND, 0);
        return (int) Math.round((now.getTimeInMillis() - then.getTimeInMillis()) / 86_400_000d);
    }

    @NonNull
    static Day dayOf(long updatedMs, long nowMs, @NonNull TimeZone zone) {
        int days = daysAgo(updatedMs, nowMs, zone);
        if (days <= 0) return Day.TODAY;
        if (days == 1) return Day.YESTERDAY;
        if (days <= 6) return Day.WEEK;
        return Day.EARLIER;
    }

    /** The time today, "Yesterday" as {@code yesterday} says it, the weekday in the week, and the date before (with the year when not this one). */
    @NonNull
    static String timeLabel(long updatedMs, long nowMs, @NonNull TimeZone zone, @NonNull Locale locale, boolean is24Hour, @NonNull String yesterday) {
        Day day = dayOf(updatedMs, nowMs, zone);
        String pattern;
        if (day == Day.YESTERDAY) return yesterday;
        if (day == Day.TODAY) pattern = is24Hour ? "HH:mm" : "h:mm a";
        else if (day == Day.WEEK) pattern = "EEE";
        else {
            Calendar then = Calendar.getInstance(zone);
            then.setTimeInMillis(updatedMs);
            Calendar now = Calendar.getInstance(zone);
            now.setTimeInMillis(nowMs);
            pattern = then.get(Calendar.YEAR) == now.get(Calendar.YEAR) ? "d MMM" : "d MMM yyyy";
        }
        SimpleDateFormat format = new SimpleDateFormat(pattern, locale);
        format.setTimeZone(zone);
        return format.format(new Date(updatedMs));
    }
}
