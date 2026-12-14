package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Which notifications the quick reply offers, and in what order, pure. Only the ones with a reply
 * action; a group's summary never (its children carry the messages); one card per conversation,
 * its newest notification; newest first, ties by key so the order is stable between readings.
 * Stepping to the next or previous conversation stops at the ends.
 */
public final class QuickReplyPicks {

    /** How many message lines a card shows, the newest last. */
    public static final int MAX_LINES = 4;

    /** One notification as the quick reply reads it. Every text may be null. */
    public static final class Conversation {
        @NonNull public final String key;
        @NonNull public final String packageName;
        /** Who wrote the newest message (the notification's title when no style names them). */
        @Nullable public final CharSequence sender;
        /** The conversation's own title (a group's name), when it has one apart from the sender. */
        @Nullable public final CharSequence title;
        /** The last few message lines, oldest first, at most {@link #MAX_LINES}. */
        @NonNull public final List<CharSequence> lines;
        public final long postTime;
        /** Whether it carries an action that takes a typed reply. */
        public final boolean replyable;
        /** Whether it is a group's summary. */
        public final boolean groupSummary;
        /** The conversation it belongs to (shortcut id, else title, else key). */
        @NonNull public final String conversation;

        public Conversation(@Nullable String key, @Nullable String packageName,
                            @Nullable CharSequence sender, @Nullable CharSequence title,
                            @Nullable List<CharSequence> lines, long postTime, boolean replyable,
                            boolean groupSummary, @Nullable String conversation) {
            this.key = key == null ? "" : key;
            this.packageName = packageName == null ? "" : packageName;
            this.sender = sender;
            this.title = title;
            this.lines = lastLines(lines);
            this.postTime = postTime;
            this.replyable = replyable;
            this.groupSummary = groupSummary;
            String c = conversation == null || conversation.isEmpty() ? this.key : conversation;
            this.conversation = this.packageName + "|" + c;
        }
    }

    private QuickReplyPicks() {
    }

    /** The cards to offer from {@code all} (any order, nulls allowed), newest first. */
    @NonNull
    public static List<Conversation> order(@Nullable List<Conversation> all) {
        if (all == null || all.isEmpty()) return Collections.emptyList();
        List<Conversation> picks = new ArrayList<>();
        for (Conversation c : all) {
            if (c != null && c.replyable && !c.groupSummary && !c.key.isEmpty()) picks.add(c);
        }
        Collections.sort(picks, (a, b) -> {
            if (a.postTime != b.postTime) return a.postTime > b.postTime ? -1 : 1;
            return a.key.compareTo(b.key);
        });
        Set<String> seen = new HashSet<>();
        List<Conversation> out = new ArrayList<>(picks.size());
        for (Conversation c : picks) if (seen.add(c.conversation)) out.add(c);
        return out;
    }

    /**
     * The cards a slide up on the dock offers: {@link #order} of {@code all}, kept to the apps whose
     * icons show a notification ({@code dotted}), the app the slide began on ({@code start}, when it
     * is one of them) first. Empty means the slide is not the quick reply's and is not claimed.
     */
    @NonNull
    public static List<Conversation> forDock(@Nullable List<Conversation> all,
                                             @Nullable Set<String> dotted, @Nullable String start) {
        if (dotted == null || dotted.isEmpty()) return Collections.emptyList();
        List<Conversation> first = new ArrayList<>();
        List<Conversation> rest = new ArrayList<>();
        for (Conversation c : order(all)) {
            if (!dotted.contains(c.packageName)) continue;
            if (c.packageName.equals(start)) first.add(c); else rest.add(c);
        }
        first.addAll(rest);
        return first;
    }

    /** Whether {@code picks} lead with the conversation of {@code start}, the app the slide began on. */
    public static boolean leadsWith(@Nullable List<Conversation> picks, @Nullable String start) {
        return picks != null && !picks.isEmpty() && picks.get(0).packageName.equals(start);
    }

    /** The index {@code step} along from {@code index} among {@code count} cards; the same index at an end. */
    public static int step(int index, int step, int count) {
        if (count <= 0) return -1;
        int next = index + step;
        if (next < 0 || next >= count) return Math.max(0, Math.min(count - 1, index));
        return next;
    }

    /** Where the card at {@code key} now sits in {@code picks}; 0 when it is gone. */
    public static int indexOf(@NonNull List<Conversation> picks, @Nullable String key) {
        if (key != null) for (int i = 0; i < picks.size(); i++) if (key.equals(picks.get(i).key)) return i;
        return 0;
    }

    @NonNull
    private static List<CharSequence> lastLines(@Nullable List<CharSequence> lines) {
        if (lines == null || lines.isEmpty()) return Collections.emptyList();
        List<CharSequence> kept = new ArrayList<>();
        for (CharSequence line : lines) if (line != null && line.length() > 0) kept.add(line);
        int from = Math.max(0, kept.size() - MAX_LINES);
        return Collections.unmodifiableList(new ArrayList<>(kept.subList(from, kept.size())));
    }
}
