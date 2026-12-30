package com.termux.app.assistant;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;

import com.termux.shared.termux.TermuxConstants;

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

    /** The chat to open there, a long, or {@link #CHATS}; without it the page stays on its own. */
    public static final String EXTRA_CHAT = TermuxConstants.TERMUX_PACKAGE_NAME + ".app.assistant_chat";

    /** The Chats list, whose first rows are what waits. */
    public static final long CHATS = -1L;

    private AssistantEntry() {}

    /** Opens chat {@code chatId} on the Assistant page, from anywhere. */
    @NonNull
    static Intent chat(@NonNull Context app, long chatId) {
        // By name: the launcher's activity is not imported here, and the class keeps its name in every edition.
        return new Intent().setClassName(app, "com.termux.app.TermuxActivity").setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .setAction(ACTION_OPEN_ASSISTANT).putExtra(EXTRA_CHAT, chatId);
    }
}
