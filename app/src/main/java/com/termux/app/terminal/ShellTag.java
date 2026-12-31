package com.termux.app.terminal;

import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.TermuxService;
import com.termux.terminal.TerminalSession;

/** The short "[n] name" a notice calls a shell by, with its title on a line of its own. */
final class ShellTag {

    private ShellTag() { }

    /** {@code name}: what the user or the launcher calls it, null for the shell's own; null when the service does not hold it. */
    @Nullable
    static String of(@NonNull TermuxService service, @NonNull TerminalSession session, @Nullable String name) {
        int index = service.getIndexOfSession(session);
        if (index < 0) return null;
        StringBuilder tag = new StringBuilder("[" + (index + 1) + "]");
        if (TextUtils.isEmpty(name)) name = session.mSessionName;
        if (!TextUtils.isEmpty(name)) tag.append(" ").append(name);
        String title = session.getTitle();
        // Space to "[${NR}] or newline after session name:
        if (!TextUtils.isEmpty(title)) tag.append(TextUtils.isEmpty(name) ? " " : "\n").append(title);
        return tag.toString();
    }
}
