package com.termux.app.assistant;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.TermuxConstants;

import java.util.ArrayList;
import java.util.List;

/**
 * The Assistant's way in from outside the launcher's own views: an intent the activity answers
 * by opening the AI page ({@link com.termux.app.wall.AiPagePlace#open}).
 */
public final class AssistantEntry {

    /**
     * Intent action for the launcher activity: open the Assistant page, adding it first when the
     * wall has none. Sent to the launcher with an explicit component, so no manifest filter.
     */
    public static final String ACTION_OPEN_ASSISTANT =
        TermuxConstants.TERMUX_PACKAGE_NAME + ".app.open_assistant";

    /**
     * Intent action for the launcher activity: call the Assistant over the place in front, which it then sees
     * ({@link AssistantDock#call}). Android's assistant gesture ends here ({@link AssistantCallActivity}).
     */
    public static final String ACTION_CALL_ASSISTANT =
        TermuxConstants.TERMUX_PACKAGE_NAME + ".app.call_assistant";

    /** The chat to open there, a long, or {@link #CHATS}; without it the page stays on its own. */
    public static final String EXTRA_CHAT = TermuxConstants.TERMUX_PACKAGE_NAME + ".app.assistant_chat";

    /** The Chats list, whose first rows are what waits. */
    public static final long CHATS = -1L;

    /** What another app shared, which begins a new chat: its words are here, its files are the intent's clip. */
    private static final String EXTRA_SHARED = TermuxConstants.TERMUX_PACKAGE_NAME + ".app.assistant_shared";

    private AssistantEntry() {}

    /** Opens the Assistant page, from anywhere. */
    @NonNull
    static Intent open(@NonNull Context app) {
        // By name: the launcher's activity is not imported here, and the class keeps its name in every edition.
        return new Intent().setClassName(app, "com.termux.app.TermuxActivity").setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .setAction(ACTION_OPEN_ASSISTANT);
    }

    /** Opens chat {@code chatId} on the Assistant page, from anywhere. */
    @NonNull
    static Intent chat(@NonNull Context app, long chatId) {
        return open(app).putExtra(EXTRA_CHAT, chatId);
    }

    /** Opens a new chat with what another app shared in its field. The right to read {@code files} goes with it. */
    @NonNull
    static Intent share(@NonNull Context app, @NonNull String text, @NonNull List<Uri> files) {
        Intent share = open(app).putExtra(EXTRA_SHARED, text);
        if (files.isEmpty()) return share;
        ClipData clip = ClipData.newRawUri("", files.get(0));
        for (Uri each : files.subList(1, files.size())) clip.addItem(new ClipData.Item(each));
        share.setClipData(clip);
        return share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }

    /** What was shared. */
    public static final class Shared {
        @NonNull final String text;
        @NonNull final List<Uri> files;

        Shared(@NonNull String text, @NonNull List<Uri> files) {
            this.text = text;
            this.files = files;
        }
    }

    /** Takes what {@code intent} shares out of it, so it is there once; null for none. */
    @Nullable
    public static Shared takeShared(@NonNull Intent intent) {
        String text = intent.getStringExtra(EXTRA_SHARED);
        if (text == null) return null;
        List<Uri> files = new ArrayList<>();
        ClipData clip = intent.getClipData();
        for (int i = 0; clip != null && i < clip.getItemCount(); i++) {
            Uri uri = clip.getItemAt(i).getUri();
            if (uri != null) files.add(uri);
        }
        intent.removeExtra(EXTRA_SHARED);
        intent.setClipData(null);
        return new Shared(text, files);
    }

    /** Calls the Assistant over the launcher's place in front, from anywhere. */
    @NonNull
    static Intent call(@NonNull Context app) {
        return open(app).setAction(ACTION_CALL_ASSISTANT);
    }
}
