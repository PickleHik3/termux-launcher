package com.termux.app.assistant;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.tools.BashRisk;
import com.termux.app.terminal.WorkspaceRestore;

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * The second look at what a chat has launcherctl do (ADR 0086). The first reads the command the model wrote,
 * before it runs; what a script or a variable held it could not see. launcherctl then says what it was really
 * given, and what goes beyond what the user let that command do is asked about in the chat. A seat belt, as the
 * first is: a program that speaks to the launcher by itself is not held.
 */
public final class LauncherctlCheck {
    static final String NEVER = "Not run: it can erase the phone or leave it unable to start. Tell the person the command instead";
    static final String REFUSED = "The person said no. Do not try it another way; ask them what they want";
    static final String TOO_LATE = "Not run: the person had not said yes when the command that asks for it ended";
    static final String NOBODY = "Not run: it needs the person's yes, and no answer of yours is running to ask them in. "
        + "Run it yourself, in your next answer";

    private LauncherctlCheck() {
    }

    /** Why {@code caller} may not have launcherctl do what {@code words} say; null when it may. Off the main thread: it may wait for the user. */
    @Nullable
    public static String refusal(@NonNull Context app, @NonNull String caller, @NonNull List<String> words, @Nullable String cwd,
                                 @NonNull BooleanSupplier gone) {
        AssistantShells shells = AssistantShells.shared();
        if (caller.isEmpty() || shells.isPlaced(caller)) return null;
        long owner = shells.ownerOf(caller);
        long chatId = owner != 0L ? owner : AssistantBash.chatOf(caller);
        if (chatId <= 0L) return null;
        String line = line(words);
        AssistantAgentTurn answer = AssistantAgentTurn.live(chatId);
        if (answer != null) return answer.refuses(line, cwd, gone);
        Risk risk = BashRisk.of(line, false);
        return risk == Risk.NEVER ? NEVER : new AssistantAgentSettings(app).mode().asks(risk) ? NOBODY : null;
    }

    /** The command as it would be typed. */
    @NonNull
    static String line(@NonNull List<String> words) {
        StringBuilder line = new StringBuilder("launcherctl");
        for (String word : words) line.append(' ').append(WorkspaceRestore.quoted(word));
        return line.toString();
    }
}
