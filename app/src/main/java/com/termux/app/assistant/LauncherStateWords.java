package com.termux.app.assistant;

import android.content.Context;
import android.text.format.DateUtils;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import com.termux.R;
import com.termux.app.state.SavedStates;

/** How a saved state of the launcher is named: its own name, or the chat that changed things since. */
public final class LauncherStateWords {
    private LauncherStateWords() {
    }

    /** The title of {@code chat}, as its list of chats shows it. */
    @NonNull
    static String chat(@NonNull Context context, long chat) {
        AssistantChat held = AssistantChatStore.getInstance(context).chat(chat);
        return held == null ? context.getString(R.string.launcher_state_deleted_chat)
            : held.title.isEmpty() ? context.getString(R.string.assistant_chat_title_new) : held.title;
    }

    @WorkerThread
    @NonNull
    public static String name(@NonNull Context context, @NonNull SavedStates.State state) {
        return state.chat == 0L ? state.name : context.getString(R.string.launcher_state_before_chat, chat(context, state.chat));
    }

    /** The name for what is there when one goes back to {@code named}. Back from that again it is the same name: there and back leaves one state, not a row of them. */
    @NonNull
    public static String beforeBack(@NonNull Context context, @NonNull String named) {
        boolean already = named.startsWith(context.getString(R.string.launcher_state_before_back, ""));
        return already ? named : context.getString(R.string.launcher_state_before_back, named);
    }

    /** When it was saved, or that chat last changed something. */
    @NonNull
    public static String when(@NonNull Context context, @NonNull SavedStates.State state) {
        return DateUtils.formatDateTime(context, state.atMs, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_MONTH);
    }
}
