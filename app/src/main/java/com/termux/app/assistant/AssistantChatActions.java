package com.termux.app.assistant;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.termux.R;
import com.termux.app.notice.AppNotice;
import com.termux.app.ShareFileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

/**
 * What can be done from a message of the chat: held, one of the user's own is gone back to or copied; an
 * answer's share button also writes the chat out or goes on from there in a new one. The chat they were
 * asked in stays as it is.
 */
final class AssistantChatActions {
    private static final float WIDTH_DP = 260f;

    interface Host {
        long openChat();

        @NonNull AssistantUi.Palette palette();

        void copy(@NonNull String text);

        void share(@NonNull String text);

        /** A coding agent answers in it, whose conversation there is no way back in. */
        boolean isAgents();
        /** One the user holds with an agent: a copy would go on with the Assistant, and to its model's service. */
        boolean isHeldWithAgent();

        /** The new chat {@code chatId} opens. */
        void open(long chatId);

        /** A chat that its first question makes opens, in the same folder as this one. */
        void openNew();

        /** What was asked there stands in the field again. */
        void ask(@NonNull AssistantEngine.GoneBack question);

        /** Runs {@code work} off the main thread, then {@code then} on it. */
        void away(@NonNull Runnable work, @NonNull Runnable then);
    }

    private static final long KEPT_MS = 24L * 60 * 60 * 1000;

    @NonNull private final Context context;
    @NonNull private final AssistantPopupCard card;
    @NonNull private final AssistantEngine engine;
    @NonNull private final Host host;

    AssistantChatActions(@NonNull Context context, @NonNull AssistantPopupCard card, @NonNull AssistantEngine engine, @NonNull Host host) {
        this.context = context;
        this.card = card;
        this.engine = engine;
        this.host = host;
    }

    /** The user holds a message of their own; one with no {@code messageId} is part of an answer, which there is no way back to. */
    void onMessage(@NonNull View at, long messageId, @NonNull String text) {
        AssistantCardList list = new AssistantCardList(context, host.palette());
        if (messageId > 0L && !host.isAgents()) list.row(R.drawable.ic_rl_undo, context.getString(R.string.assistant_go_back), null, 0, () -> goBack(messageId));
        list.row(R.drawable.ic_assistant_copy, context.getString(R.string.assistant_copy), null, 0, () -> {
            card.dismiss();
            host.copy(text);
        });
        card.show(list.view, AssistantPopupCard.Anchor.of(at), WIDTH_DP, context.getString(R.string.assistant_message_actions), host.palette(), null);
    }

    void onShare(@NonNull View at, long messageId, @NonNull String text) {
        AssistantCardList list = new AssistantCardList(context, host.palette());
        list.row(R.drawable.ic_assistant_share, context.getString(R.string.assistant_share_answer), null, 0, () -> {
            card.dismiss();
            host.share(text);
        });
        list.row(R.drawable.ic_ms_description, context.getString(R.string.assistant_export), null, 0, this::export);
        if (!host.isHeldWithAgent()) list.row(R.drawable.ic_assistant_fork, context.getString(R.string.assistant_fork), null, 0, () -> fork(messageId));
        card.show(list.view, AssistantPopupCard.Anchor.of(at), WIDTH_DP, context.getString(R.string.assistant_share), host.palette(), null);
    }

    private void goBack(long messageId) {
        card.dismiss();
        long chat = host.openChat();
        AssistantEngine.GoneBack[] gone = new AssistantEngine.GoneBack[1];
        host.away(() -> gone[0] = engine.goBack(chat, messageId), () -> {
            if (chat != host.openChat()) return;
            if (gone[0] == null) {
                AppNotice.show(context, context.getString(R.string.assistant_chat_busy));
                return;
            }
            if (gone[0].chatId > 0L) host.open(gone[0].chatId);
            else host.openNew();
            host.ask(gone[0]);
            AppNotice.show(context, context.getString(R.string.assistant_gone_back));
        });
    }

    private void fork(long messageId) {
        card.dismiss();
        long chat = host.openChat();
        long[] made = {-1L};
        host.away(() -> made[0] = engine.fork(chat, messageId), () -> {
            if (chat != host.openChat()) return;
            if (made[0] < 0L) {
                AppNotice.show(context, context.getString(R.string.assistant_chat_busy));
                return;
            }
            host.open(made[0]);
            AppNotice.show(context, context.getString(R.string.assistant_forked));
        });
    }

    private void export() {
        card.dismiss();
        long chat = host.openChat();
        String fallback = context.getString(R.string.assistant_chat_title_new);
        Context app = context.getApplicationContext();
        File[] written = new File[1];
        host.away(() -> {
            String words = engine.export(chat, AssistantChatExport.Format.MARKDOWN);
            if (words == null) return;
            // Its title is its first line.
            String first = words.split("\n", 2)[0].replaceFirst("^#+\\s*", "");
            try {
                written[0] = write(new File(app.getCacheDir(), "chats"), fileName(first, fallback), words);
            } catch (IOException e) {
                written[0] = null;
            }
        }, () -> {
            if (written[0] == null || !send(written[0])) AppNotice.show(context, context.getString(R.string.assistant_not_exported));
        });
    }

    /** Files of a day ago go: what they were shared to may read them long after its sheet closed, not that long. */
    @NonNull
    private static File write(@NonNull File folder, @NonNull String name, @NonNull String words) throws IOException {
        File[] old = folder.listFiles();
        //noinspection ResultOfMethodCallIgnored
        if (old != null) for (File each : old) if (each.lastModified() < System.currentTimeMillis() - KEPT_MS) each.delete();
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Cannot make " + folder);
        File file = new File(folder, name);
        try (Writer out = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            out.write(words);
        }
        return file;
    }

    /** A name every file system takes: {@code title} without what one refuses, and short. */
    @VisibleForTesting
    @NonNull
    static String fileName(@NonNull String title, @NonNull String fallback) {
        String name = title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", " ").replaceAll("\\s+", " ").trim();
        while (name.startsWith(".")) name = name.substring(1).trim();
        if (name.codePointCount(0, name.length()) > 60) name = name.substring(0, name.offsetByCodePoints(0, 60)).trim();
        return (name.isEmpty() ? fallback : name) + ".md";
    }

    private boolean send(@NonNull File file) {
        try {
            Uri uri = androidx.core.content.FileProvider.getUriForFile(context, ShareFileProvider.AUTHORITY, file);
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/markdown").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newRawUri("", uri));
            Intent chooser = Intent.createChooser(send, null);
            if (!(context instanceof Activity)) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(chooser);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
