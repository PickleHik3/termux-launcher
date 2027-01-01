package com.termux.app.assistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationChannelGroup;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.app.NotificationCompat;

import com.termux.R;
import com.termux.app.terminal.ShellNotifications;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.LongFunction;

/**
 * What the phone's notifications say of the Assistant while the user is in another app (ADR 0085): one alert
 * for each question, and one quiet line while it works, which then says how it ended. With the launcher in
 * front there are none. The agents in panes have the terminal's own. Main thread; the shade is told on
 * {@code away}.
 */
final class AssistantNotices implements AssistantInbox.Listener {

    /** The notifications themselves. Off the main thread. */
    interface Shade {
        /** {@code quiet}: it makes no sound, as the user was told of it before or sees it over the app. */
        void ask(long chatId, @NonNull String title, @NonNull AssistantJob.Step what, boolean quiet);

        void takeBackAsk(long chatId);

        /** {@code title}: the chat's when it is one, else "". */
        void work(int chats, long chatId, @NonNull String title);

        void ended(int chats, long chatId, @NonNull String title, boolean failed);

        void takeBackWork();

        /** Those of a process that is gone. */
        void clear();
    }

    /** Work that ends sooner needs no line. */
    static final long WORK_MS = 5_000L;
    /** A stopped answer is no longer written a moment before it is told how it ended. */
    private static final long END_MS = 1_000L;

    private final AssistantInbox inbox;
    private final Shade shade;
    private final Executor away;
    /** A chat's title, asked on {@link #away}; null when it is gone. */
    private final LongFunction<String> titles;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable work = () -> showWork(true);
    /** The questions the shade has, by chat. */
    private final Map<Long, String> asked = new HashMap<>();
    /**
     * The questions the user was told of, until they are answered: the launcher is their Home, and each time
     * they leave it the same question is put in the shade again.
     */
    private final java.util.Set<String> alerted = new java.util.HashSet<>();
    /** What the quiet line says; "" for none. */
    private String line = "";
    private boolean waits;

    AssistantNotices(@NonNull AssistantInbox inbox, @NonNull Shade shade, @NonNull Executor away, @NonNull LongFunction<String> titles) {
        this.inbox = inbox;
        this.shade = shade;
        this.away = away;
        this.titles = titles;
        away.execute(shade::clear);
    }

    @Override
    public void onInbox() {
        List<AssistantInbox.Row> asks = new ArrayList<>();
        java.util.Set<String> open = new java.util.HashSet<>();
        for (AssistantInbox.Row row : inbox.rows(java.util.Collections.emptyList())) {
            if (row.asked == null) continue;
            open.add(row.key() + " " + row.what());
            if (!inbox.isInFront()) asks.add(row);
        }
        // One put off for later alerts again when it is back.
        alerted.retainAll(open);
        List<Long> still = new ArrayList<>();
        for (AssistantInbox.Row row : asks) {
            still.add(row.chatId);
            if (row.what().equals(asked.put(row.chatId, row.what()))) continue;
            AssistantJob.Step what = java.util.Objects.requireNonNull(row.asked).what;
            // One that stands over the app it is about needs no second alert there; but the user may go where it cannot stand.
            boolean quiet = !alerted.add(row.key() + " " + row.what()) || AssistantPhone.shows(row.chatId);
            titled(row.chatId, title -> shade.ask(row.chatId, title, what, quiet));
        }
        for (long chat : new ArrayList<>(asked.keySet())) {
            if (still.contains(chat)) continue;
            asked.remove(chat);
            away.execute(() -> shade.takeBackAsk(chat));
        }
        showWork(false);
    }

    /** {@code due}: what is so now has been for long enough. */
    private void showWork(boolean due) {
        List<Long> works = inbox.isInFront() ? java.util.Collections.emptyList() : inbox.working();
        List<AssistantChatStore.End> ended = inbox.isInFront() ? java.util.Collections.emptyList() : inbox.endedAway();
        if (works.isEmpty()) {
            main.removeCallbacks(work);
            waits = false;
        }
        String next;
        Runnable show;
        if (!works.isEmpty()) {
            if (line.isEmpty() && !due) {
                if (!waits) main.postDelayed(work, WORK_MS);
                waits = true;
                return;
            }
            waits = false;
            next = "works " + works;
            long chat = works.get(0);
            show = () -> titled(chat, title -> shade.work(works.size(), chat, title));
        } else if (!line.isEmpty() && !ended.isEmpty()) {
            AssistantChatStore.End last = ended.get(ended.size() - 1);
            next = "ended " + ended.size() + " " + last.chatId + " " + last.endedMs;
            show = () -> titled(last.chatId, title -> shade.ended(ended.size(), last.chatId, title, AssistantMessage.STATE_ERROR.equals(last.state)));
        } else {
            if (!line.isEmpty() && !due && !inbox.isInFront()) {
                main.postDelayed(work, END_MS);
                return;
            }
            next = "";
            show = () -> away.execute(shade::takeBackWork);
        }
        if (next.equals(line)) return;
        line = next;
        show.run();
    }

    private void titled(long chatId, @NonNull java.util.function.Consumer<String> then) {
        away.execute(() -> {
            String title = titles.apply(chatId);
            // Deleted meanwhile: there is nothing to come back to.
            if (title != null) then.accept(title);
        });
    }

    /** Android's shade. */
    static final class Phone implements Shade {
        // Literal, and the same in every edition: never derived from the package.
        static final String CHANNEL_ASKS = "assistant_asks", CHANNEL_WORK = "assistant_work";
        private static final String GROUP = "assistant", TAG_ASK = "assistant/ask/", TAG_WORK = "assistant/work", TAG_GROUP = "assistant/group/";
        private static final int ID = 24_113;

        private final Context app;
        private boolean channels;
        private final java.util.Set<Long> asks = new java.util.HashSet<>();

        Phone(@NonNull Context app) {
            this.app = app;
        }

        @Nullable
        private NotificationManager manager() {
            return app.getSystemService(NotificationManager.class);
        }

        @Override
        public void ask(long chatId, @NonNull String title, @NonNull AssistantJob.Step what, boolean quiet) {
            String says = AssistantInboxRow.asks(app, what).toString();
            asks.add(chatId);
            int icon = R.drawable.ic_assistant_asks;
            post(TAG_ASK + chatId, icon, builder(CHANNEL_ASKS, icon, chatId, title, says, R.string.assistant_notice_asks)
                .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_MESSAGE).setSilent(quiet).build());
        }

        @Override
        public void takeBackAsk(long chatId) {
            cancel(TAG_ASK + chatId);
            asks.remove(chatId);
            if (asks.isEmpty()) cancel(TAG_GROUP + CHANNEL_ASKS);
        }

        @Override
        public void work(int chats, long chatId, @NonNull String title) {
            boolean one = chats == 1;
            int icon = R.drawable.ic_rl_assistant;
            post(TAG_WORK, icon, builder(CHANNEL_WORK, icon, one ? chatId : AssistantEntry.CHATS, one ? title : app.getString(R.string.assistant_title),
                one ? app.getString(R.string.assistant_chat_works) : app.getResources().getQuantityString(R.plurals.assistant_notice_works, chats, chats),
                R.string.assistant_chat_works)
                .setPriority(NotificationCompat.PRIORITY_LOW).setOngoing(true).setAutoCancel(false).setSilent(true).build());
        }

        @Override
        public void ended(int chats, long chatId, @NonNull String title, boolean failed) {
            boolean one = chats == 1;
            int state = failed ? R.string.assistant_inbox_failed : R.string.assistant_group_finished;
            int icon = failed ? R.drawable.ic_assistant_failed : R.drawable.ic_assistant_done;
            post(TAG_WORK, icon, builder(CHANNEL_WORK, icon, one ? chatId : AssistantEntry.CHATS, one ? title : app.getString(R.string.assistant_title),
                one ? app.getString(state) : app.getResources().getQuantityString(R.plurals.assistant_notice_ended, chats, chats),
                R.string.assistant_group_finished)
                .setPriority(NotificationCompat.PRIORITY_LOW).setSilent(true).build());
        }

        @Override
        public void takeBackWork() {
            cancel(TAG_WORK);
            cancel(TAG_GROUP + CHANNEL_WORK);
        }

        @Override
        public void clear() {
            NotificationManager manager = manager();
            if (manager == null) return;
            try {
                for (android.service.notification.StatusBarNotification each : manager.getActiveNotifications()) {
                    if (each.getId() == ID && each.getTag() != null) manager.cancel(each.getTag(), ID);
                }
            } catch (RuntimeException ignored) {
                // They go with a swipe then.
            }
        }

        /** {@code locked}: all that a locked screen shows of it, where the phone hides what is private. */
        @NonNull
        private NotificationCompat.Builder builder(String channel, int icon, long chatId, String title, String says, int locked) {
            Intent open = AssistantEntry.chat(app, chatId);
            String name = title.isEmpty() ? app.getString(R.string.assistant_chat_title_new) : title;
            return new NotificationCompat.Builder(app, channel)
                .setSmallIcon(icon)
                .setContentTitle(name)
                .setContentText(says)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(says))
                .setAutoCancel(true)
                .setGroup(channel)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(new NotificationCompat.Builder(app, channel).setSmallIcon(icon)
                    .setContentTitle(app.getString(R.string.assistant_title)).setContentText(app.getString(locked)).build())
                .setContentIntent(PendingIntent.getActivity(app, (int) chatId ^ ID, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }

        /** {@code icon}: the Assistant's sign as it is then; Android shows it in one colour, and its shape says the state. */
        private void post(String tag, int icon, Notification notification) {
            NotificationManager manager = manager();
            if (manager == null || !ShellNotifications.canPost(app)) return;
            if (!channels) {
                manager.createNotificationChannelGroup(new NotificationChannelGroup(GROUP, app.getString(R.string.assistant_title)));
                channel(manager, CHANNEL_ASKS, R.string.assistant_notice_channel_asks, NotificationManager.IMPORTANCE_HIGH);
                channel(manager, CHANNEL_WORK, R.string.assistant_notice_channel_work, NotificationManager.IMPORTANCE_LOW);
                channels = true;
            }
            manager.notify(tag, ID, notification);
            // Without a group Android puts it under one of its own with the terminal's, where a tap opens the
            // launcher and no chat.
            String group = NotificationCompat.getGroup(notification);
            manager.notify(TAG_GROUP + group, ID, builder(group, icon, AssistantEntry.CHATS, app.getString(R.string.assistant_title), "", R.string.assistant_title)
                .setGroupSummary(true).setSilent(true).build());
        }

        private void channel(NotificationManager manager, String id, int name, int importance) {
            NotificationChannel channel = new NotificationChannel(id, app.getString(name), importance);
            channel.setGroup(GROUP);
            manager.createNotificationChannel(channel);
        }

        private void cancel(String tag) {
            NotificationManager manager = manager();
            if (manager != null) manager.cancel(tag, ID);
        }
    }

    @VisibleForTesting
    String line() {
        return line;
    }
}
