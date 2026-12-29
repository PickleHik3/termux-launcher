package com.termux.app.assistant.extensions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;
import com.termux.app.assistant.agent.tools.BashTool;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * A tool an extension registered. What it does cannot be known from here, so each call is asked about in
 * every mode, one at a time. A tool that says it only reads is taken at its author's word no further than
 * this: still asked about in every mode, but "Allow for this chat" is offered, for this tool alone.
 */
final class ExtensionTool implements AgentTool {
    /** The card scrolls: the user reads what runs, as far as this. */
    private static final int SHOWN_CHARS = 16_000;

    /** Runs a call in the host. */
    interface Runner {
        @NonNull ToolResult run(@NonNull String name, @NonNull JSONObject args, @NonNull ToolContext context) throws Exception;
    }

    @NonNull private final JSONObject told;
    @NonNull private final Runner runner;
    /** Which code this is: a yes to it is none to another extension of the same name. */
    @NonNull private final String code;

    ExtensionTool(@NonNull JSONObject told, @NonNull String code, @NonNull Runner runner) {
        this.told = told;
        this.code = code;
        this.runner = runner;
    }

    @NonNull @Override public String name() {
        return told.optString("name");
    }

    @NonNull @Override public String description() {
        return told.optString("description");
    }

    @NonNull @Override public JSONObject parameters() throws JSONException {
        JSONObject schema = told.optJSONObject("parameters");
        return schema == null ? new JSONObject().put("type", "object") : schema;
    }

    @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
        JSONObject hints = told.optJSONObject("annotations");
        return hints != null && hints.optBoolean("readOnlyHint") && !hints.optBoolean("destructiveHint")
            ? Risk.DESTRUCTIVE : Risk.ALWAYS;
    }

    @Override public boolean asksEachTime(@NonNull JSONObject args, @NonNull ToolContext context) {
        return risk(args, context) == Risk.ALWAYS;
    }

    @NonNull @Override public String consent() {
        return "extension:" + code + ":" + name();
    }

    @Nullable @Override public String refusal(@NonNull JSONObject args, @NonNull ToolContext context) {
        String hidden = BashTool.hiddenCharacter(args.toString());
        return hidden == null ? null : "Nothing ran: " + hidden + " cannot be shown to the user. Leave it out.";
    }

    @NonNull @Override public String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
        String words = name() + " " + args;
        if (words.length() > SHOWN_CHARS) {
            words = words.substring(0, SHOWN_CHARS) + "\n… " + (words.length() - SHOWN_CHARS) + " more characters, not shown";
        }
        String path = told.optString("path");
        return path.isEmpty() ? words : words + "\n(extension: " + path + ")";
    }

    @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) throws Exception {
        return runner.run(name(), args, context);
    }
}
