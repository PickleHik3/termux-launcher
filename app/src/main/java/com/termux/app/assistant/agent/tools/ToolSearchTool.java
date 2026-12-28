package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.agent.ToolResult;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

/** Finds the tools that are not sent with every request and brings them into this chat. */
public final class ToolSearchTool implements AgentTool {
    private static final int MOST = 5;

    @NonNull private final ToolRegistry registry;

    public ToolSearchTool(@NonNull ToolRegistry registry) {
        this.registry = registry;
    }

    @NonNull @Override public String name() {
        return "tool_search";
    }

    @NonNull @Override public String description() {
        return "Find more tools than the ones listed, by what you want to do. Those it finds can be called from the next step on.";
    }

    @NonNull @Override public JSONObject parameters() throws JSONException {
        return new Schema().string("query", "A few words on what the tool should do", true).build();
    }

    @NonNull @Override public String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
        return name() + " " + args.optString("query");
    }

    @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
        return Risk.READ;
    }

    @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) {
        List<AgentTool> found = registry.search(Schema.need(args, "query"), MOST);
        if (found.isEmpty()) return ToolResult.ok("No other tool does that. Use the ones you have.");
        StringBuilder out = new StringBuilder("You can call these now:\n");
        for (AgentTool tool : found) {
            context.activated.add(tool.name());
            out.append("- ").append(tool.name()).append(": ").append(tool.description()).append('\n');
        }
        return ToolResult.ok(out.toString());
    }
}
