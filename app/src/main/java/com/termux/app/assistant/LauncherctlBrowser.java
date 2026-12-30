package com.termux.app.assistant;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.assistant.agent.AgentImage;
import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.ToolResult;
import com.termux.app.assistant.web.WebSettings;
import com.termux.launcherctl.TerminalsByName.Answer;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.function.BooleanSupplier;

/**
 * The Assistant's browser for a coding agent, by {@code launcherctl browser} (ADR 0094): the same tool with all its rules,
 * on the page of the chat the agent answers in, and the questions stand in that chat.
 */
final class LauncherctlBrowser {
    static final String NO_CHAT = "The launcher's browser is for an agent while it answers in a chat on the launcher's Assistant page. Elsewhere use terminal-browser";
    static final String OFF = "The user has not switched this on: Settings, AI, Experimental, Web browser";

    /**
     * What an agent is told as it starts, while the browser is switched on. The skill alone did not do it: terminal-browser
     * installs one of its own, and pi went by that one.
     */
    private static final String TELLS = "You answer in a chat on the Assistant page of Termux Launcher, on the user's Android phone. For anything on a "
        + "web page in a browser (open, look, click, type, take a picture, show it to the user) use `launcherctl browser`, and not terminal-browser or "
        + "another browser: the user sees each step in this chat and is asked where it matters. Begin with `launcherctl browser open ADDRESS`; "
        + "`launcherctl browser --help` has the rest.";

    private LauncherctlBrowser() {
    }

    /** What an agent is to know of the browser before it is asked anything; null while that is switched off. */
    @Nullable
    static String tells(@NonNull Context app) {
        return new WebSettings(app).isOn() ? TELLS : null;
    }

    /**
     * Has the browser do {@code args}, as the Assistant's tool takes them, for {@code caller}. It may wait for the user.
     * Whose page it is says {@code chat} among them, {@link AssistantBash#proof}, and no name.
     */
    @NonNull
    @WorkerThread
    static Answer does(@NonNull Context app, @NonNull String caller, @NonNull JSONObject args, @NonNull BooleanSupplier gone) throws JSONException {
        AssistantShells.Behind behind = AssistantShells.shared().behind(caller);
        if (behind == null) return NamedTerminals.refused("not_ready", LauncherctlCheck.NOT_NOW);
        Object proof = args.remove("chat");
        // Every picture is taken as one the agent can look at: it reads the file with a tool of its own.
        return does(behind.usersOwn || !(proof instanceof String) ? 0L : AssistantBash.provenBy((String) proof), AssistantWeb.getInstance(app).tool(() -> true), args, gone);
    }

    @NonNull
    static Answer does(long chatId, @NonNull AgentTool browser, @NonNull JSONObject args, @NonNull BooleanSupplier gone) throws JSONException {
        AssistantAgentTurn answer = chatId <= 0L ? null : AssistantAgentTurn.live(chatId);
        if (answer == null) return NamedTerminals.refused("no_chat", NO_CHAT);
        if (!browser.switchedOn()) return NamedTerminals.refused("switched_off", OFF);
        if (args.opt("args") instanceof String) {
            try {
                args.put("args", new JSONObject(args.optString("args")));
            } catch (JSONException e) {
                return NamedTerminals.refused("bad_request", "What the action takes is a JSON object, such as {\"count\": 2}");
            }
        }
        ToolResult result = answer.browses(browser, args, gone);
        StringBuilder text = new StringBuilder(result.text);
        JSONObject fields = new JSONObject().put("ok", !result.error).put("text", result.text);
        for (AgentImage image : result.images) {
            text.append("\nPicture: ").append(image.path);
            fields.put("picture", image.path);
        }
        if (result.error) fields.put("error", "not_done").put("message", result.text).put("_statusCode", 409);
        return new Answer(result.error ? 1 : 0, text.toString(), "", fields);
    }
}
