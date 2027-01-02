package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.ApprovalMode;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.agent.ToolResult;
import com.termux.app.assistant.link.AgentCall;
import com.termux.app.assistant.link.AgentHost;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * What a coding agent does in a chat of its own, judged, asked about and shown as if the Assistant did it: each of its
 * steps is a call of the Assistant's tool that does the same. The agent runs it, not the tool.
 */
final class AgentChatHost implements AgentHost {
    static final String STOPPED = "The user stopped this.";
    static final String DENIED = "The user did not allow this. Do not try it another way; say what you wanted to do and why.";
    static final String NEVER = "Not run, and it never will be from here, however it is written or asked for: it can erase the phone "
        + "or leave it unable to start, or is the way into that. Do not try another way.";
    private static final int LINE_MOST = 600;

    /** The chat it says it in. */
    interface Chat {
        void session(@NonNull String id);

        void says(@NonNull String words);

        void thinks(@NonNull String words);

        /** What was sent to it meanwhile, kept with the answer by now. */
        @NonNull List<String> heard();

        /** As {@link AgentHost#given}. */
        void given(@NonNull List<String> texts);

        /** As {@link AgentHost#taken}. */
        void taken(@NonNull String text);

        /** As {@link AgentHost#returned}. */
        void returned(@NonNull List<String> texts);
    }

    private final Chat chat;
    private final ToolRegistry tools;
    private final ToolContext context;
    private final Supplier<ApprovalMode> mode;
    private final AssistantAgentTurn turn;
    /** Begun and not shown yet: it will be asked about, and the newest step is the one that asks. */
    private final Map<String, AgentCall> begun = new HashMap<>();
    private final Set<String> refused = new HashSet<>();

    AgentChatHost(@NonNull Chat chat, @NonNull ToolRegistry tools, @NonNull ToolContext context, @NonNull Supplier<ApprovalMode> mode,
                  @NonNull AssistantAgentTurn turn) {
        this.chat = chat;
        this.tools = tools;
        this.context = context;
        this.mode = mode;
        this.turn = turn;
    }

    @Override
    public void session(@NonNull String id) {
        chat.session(id);
    }

    @Override
    public void says(@NonNull String words) {
        chat.says(words);
    }

    @Override
    public void thinks(@NonNull String words) {
        chat.thinks(words);
    }

    @NonNull
    @Override
    public List<String> heard() {
        return chat.heard();
    }

    @Override
    public void given(@NonNull List<String> texts) {
        chat.given(texts);
    }

    @Override
    public void taken(@NonNull String text) {
        chat.taken(text);
    }

    @Override
    public void returned(@NonNull List<String> texts) {
        chat.returned(texts);
    }

    @Override
    public void begins(@NonNull String id, @NonNull AgentCall call) {
        turn.onStep("");
        AgentTool tool = tool(call);
        Risk risk = risk(tool, call);
        if (tool.refusal(call.args, context) != null || mode.get().asks(risk)) begun.put(id, call);
        else turn.began(id, tool, call.args, risk);
    }

    @Nullable
    @Override
    public String refuses(@NonNull String id, @NonNull AgentCall call) {
        // After a Stop the program has a moment to end, and does nothing more in it.
        if (context.cancelled.getAsBoolean()) {
            begun.remove(id);
            refused.add(id);
            return STOPPED;
        }
        AgentTool tool = tool(call);
        String refusal = tool.refusal(call.args, context);
        Risk risk = refusal == null ? risk(tool, call) : Risk.NEVER;
        if (risk == Risk.NEVER) {
            begun.remove(id);
            refused.add(id);
            return refusal != null ? refusal : NEVER;
        }
        boolean asks = mode.get().asks(risk);
        boolean shown = begun.remove(id) == null;
        if (!asks) {
            if (!shown) turn.began(id, tool, call.args, risk);
            turn.goes(id, tool, call.args);
            return null;
        }
        // What it said it would do and what it asks for may differ: the user sees what is asked for.
        if (turn.asked(id, tool, call.args, risk)) {
            turn.goes(id, tool, call.args);
            return null;
        }
        refused.add(id);
        return context.cancelled.getAsBoolean() ? STOPPED : DENIED;
    }

    @Override
    public void ends(@NonNull String id, @NonNull String printed, @Nullable Integer exit, boolean failed) {
        if (refused.remove(id)) return;
        AgentCall call = begun.remove(id);
        // It did it without asking.
        if (call != null) turn.began(id, tool(call), call.args, risk(tool(call), call));
        ToolResult result = failed ? ToolResult.error(printed) : ToolResult.ok(printed);
        turn.onResult(id, exit == null ? result : result.exited(exit));
    }

    /** What cannot be judged is asked about in every mode, as in the Assistant's own loop. */
    @NonNull
    private Risk risk(AgentTool tool, AgentCall call) {
        try {
            return tool.risk(call.args, context);
        } catch (RuntimeException e) {
            return Risk.DESTRUCTIVE;
        }
    }

    @NonNull
    private AgentTool tool(AgentCall call) {
        AgentTool tool = call.tool.isEmpty() ? null : tools.find(call.tool);
        return tool == null ? new Other(call) : tool;
    }

    /** What the Assistant has no tool for: a tool the user gave the agent, or one of its own. */
    static final class Other implements AgentTool {
        private final AgentCall call;

        Other(@NonNull AgentCall call) {
            this.call = call;
        }

        @NonNull @Override public String name() {
            return "other";
        }

        @NonNull @Override public String description() {
            return "";
        }

        @NonNull @Override public JSONObject parameters() {
            return new JSONObject();
        }

        /** Nobody knows what it does, unless it only looks. */
        @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
            return call.looks ? Risk.READ : Risk.OVERWRITE;
        }

        @NonNull @Override public String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
            return call.line.length() <= LINE_MOST ? call.line : call.line.substring(0, LINE_MOST) + "…";
        }

        /** A yes "always" is for this one tool. */
        @NonNull @Override public String consent() {
            int name = call.line.indexOf(": ");
            return "extension:agent:" + (name < 0 ? call.line : call.line.substring(0, name));
        }

        @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) {
            throw new UnsupportedOperationException("The agent runs it");
        }
    }
}
