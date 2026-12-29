package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;
import com.termux.app.assistant.agent.knowledge.AgentMemory;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Adds, changes or removes one fact of the {@link AgentMemory}. Every call is asked about, in every
 * mode: what it keeps is in the prompt of every later chat.
 */
public final class RememberTool implements AgentTool {
    private static final String ADD = "add", REPLACE = "replace", REMOVE = "remove";

    @NonNull private final AgentMemory memory;

    public RememberTool(@NonNull AgentMemory memory) {
        this.memory = memory;
    }

    @NonNull @Override public String name() {
        return "remember";
    }

    @NonNull @Override public String description() {
        return "Keep a short fact about the user for later chats, or change or remove one. Use it when the user says to "
            + "remember or forget something; you may also suggest something lasting and useful. The user is asked before "
            + "anything is saved. Never keep secrets, passwords, tokens or what stood in notifications.";
    }

    @NonNull @Override public JSONObject parameters() throws JSONException {
        return new Schema()
            .property("action", new JSONObject().put("type", "string").put("enum", new JSONArray().put(ADD).put(REPLACE).put(REMOVE)), true)
            .string("text", "The fact, one line, for add and replace", false)
            .string("old", "The fact to change or remove, or a part that only it holds", false).build();
    }

    @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
        return Risk.ALWAYS;
    }

    @Override public boolean asksEachTime(@NonNull JSONObject args, @NonNull ToolContext context) {
        return true;
    }

    @NonNull @Override public String consent() {
        return "memory";
    }

    /** The whole of what is saved, and of what goes. */
    @NonNull @Override public String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
        StringBuilder out = new StringBuilder(name());
        String action = args.optString("action");
        if (!ADD.equals(action)) {
            String old = args.optString("old");
            try {
                old = memory.find(old);
            } catch (IllegalArgumentException e) {
                // refusal() has said so already.
            }
            out.append("\n- ").append(old);
        }
        if (!REMOVE.equals(action)) out.append("\n+ ").append(args.optString("text").trim());
        return out.toString();
    }

    @Nullable @Override public String refusal(@NonNull JSONObject args, @NonNull ToolContext context) {
        if (!memory.on()) return "Memory is switched off: nothing was kept.";
        String action = args.optString("action");
        if (!action.equals(ADD) && !action.equals(REPLACE) && !action.equals(REMOVE)) return "action is add, replace or remove.";
        try {
            if (!action.equals(ADD)) memory.find(args.optString("old"));
        } catch (IllegalArgumentException e) {
            return "Nothing was changed: " + e.getMessage();
        }
        if (action.equals(REMOVE)) return null;
        String text = args.optString("text");
        String wrong = AgentMemory.refusal(text);
        if (wrong == null) wrong = BashTool.hiddenCharacter(text.trim()) == null ? null : "It holds a character the user cannot see.";
        return wrong == null ? null : "Nothing was kept: " + wrong;
    }

    @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) throws Exception {
        String action = args.optString("action");
        switch (action) {
            case ADD:
                memory.add(Schema.need(args, "text"));
                return ToolResult.ok("Kept for later chats.");
            case REPLACE:
                memory.replace(Schema.need(args, "old"), Schema.need(args, "text"));
                return ToolResult.ok("Changed.");
            case REMOVE:
                memory.remove(Schema.need(args, "old"));
                return ToolResult.ok("Removed.");
            default:
                return ToolResult.error("action is add, replace or remove.");
        }
    }
}
