package com.termux.app.controlbar;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.Person;

import com.termux.app.launcher.notifications.NotificationCardSurface;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads a live notification as the quick reply shows it ({@link QuickReplyPicks.Conversation}).
 * Every field may be missing, and a notification that cannot be read is left out, never thrown
 * over: MessagingStyle when it is there (the last few messages and who wrote the newest), else the
 * InboxStyle lines, else the big text or the text.
 */
public final class QuickReplyReader {

    private QuickReplyReader() {
    }

    /** {@code active} read, nulls and unreadable ones left out. */
    @NonNull
    public static List<QuickReplyPicks.Conversation> read(@Nullable StatusBarNotification[] active) {
        List<QuickReplyPicks.Conversation> out = new ArrayList<>();
        if (active == null) return out;
        for (StatusBarNotification sbn : active) {
            QuickReplyPicks.Conversation c = read(sbn);
            if (c != null) out.add(c);
        }
        return out;
    }

    /** {@code sbn} read; null when it is missing or cannot be read. */
    @Nullable
    public static QuickReplyPicks.Conversation read(@Nullable StatusBarNotification sbn) {
        if (sbn == null) return null;
        try {
            Notification n = sbn.getNotification();
            if (n == null) return null;
            Bundle extras = n.extras;
            CharSequence title = text(extras, Notification.EXTRA_TITLE);
            CharSequence conversationTitle = text(extras, Notification.EXTRA_CONVERSATION_TITLE);
            CharSequence sender = null;
            List<CharSequence> lines = new ArrayList<>();
            NotificationCompat.MessagingStyle style = null;
            try {
                style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n);
            } catch (Throwable ignored) {
                // A malformed style reads as none.
            }
            if (style != null) {
                CharSequence styleTitle = style.getConversationTitle();
                if (!TextUtils.isEmpty(styleTitle)) conversationTitle = styleTitle;
                boolean group = style.isGroupConversation();
                List<NotificationCompat.MessagingStyle.Message> messages = style.getMessages();
                if (messages != null) {
                    for (NotificationCompat.MessagingStyle.Message m : messages) {
                        if (m == null || TextUtils.isEmpty(m.getText())) continue;
                        Person person = m.getPerson();
                        CharSequence name = person == null ? null : person.getName();
                        if (!TextUtils.isEmpty(name)) sender = name;
                        lines.add(group && !TextUtils.isEmpty(name)
                            ? TextUtils.concat(name, ": ", m.getText()) : m.getText());
                    }
                }
            }
            if (lines.isEmpty()) {
                CharSequence[] inbox = extras == null ? null
                    : extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
                if (inbox != null) {
                    for (CharSequence line : inbox) if (!TextUtils.isEmpty(line)) lines.add(line);
                }
            }
            if (lines.isEmpty()) {
                CharSequence body = text(extras, Notification.EXTRA_BIG_TEXT);
                if (body == null) body = text(extras, Notification.EXTRA_TEXT);
                if (body != null) lines.add(body);
            }
            if (sender == null) sender = title;
            if (conversationTitle != null && sender != null
                    && TextUtils.equals(conversationTitle.toString(), sender.toString())) {
                conversationTitle = null;
            }
            String shortcut = n.getShortcutId();
            String conversation = !TextUtils.isEmpty(shortcut) ? shortcut
                : conversationTitle != null ? conversationTitle.toString()
                : title != null ? title.toString() : sbn.getKey();
            boolean summary = (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0;
            return new QuickReplyPicks.Conversation(sbn.getKey(), sbn.getPackageName(), sender,
                conversationTitle, lines, sbn.getPostTime(),
                NotificationCardSurface.replyAction(n) != null, summary, conversation);
        } catch (Throwable t) {
            return null;
        }
    }

    @Nullable
    private static CharSequence text(@Nullable Bundle extras, @NonNull String key) {
        if (extras == null) return null;
        CharSequence value = extras.getCharSequence(key);
        return TextUtils.isEmpty(value) ? null : value;
    }
}
