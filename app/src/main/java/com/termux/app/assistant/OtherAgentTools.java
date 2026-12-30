package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.agent.ToolResult;
import com.termux.app.assistant.link.CodingAgent;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.List;

/** The Assistant's tools for giving work to coding agents: {@link OtherAgents} for a model. Offered while the user has them on. */
final class OtherAgentTools {
    private static final long WAIT_MOST_S = 600L;
    private static final int LINE_MOST = 200;

    private OtherAgentTools() {
    }

    static void addTo(@NonNull ToolRegistry tools, @NonNull OtherAgents agents) {
        tools.add(new Start(agents)).add(new Status(agents)).add(new Send(agents)).add(new Stop(agents));
    }

    /** One of them: its step in the chat leads to the agent's. */
    abstract static class Tool implements AgentTool {
        final OtherAgents agents;
        private final String name;

        Tool(@NonNull OtherAgents agents, @NonNull String name) {
            this.agents = agents;
            this.name = name;
        }

        @NonNull @Override public String name() {
            return name;
        }

        @Override public boolean switchedOn() {
            return agents.on() && !agents.installed().isEmpty();
        }

        @NonNull @Override public String consent() {
            return "agents";
        }

        @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
            return Risk.READ;
        }

        /** Who it is, and under it {@code more}. */
        @NonNull
        final String line(@NonNull JSONObject args, @NonNull ToolContext context, @NonNull String more) {
            String called = args.optString("name");
            StartedAgent its = agents.called(context.chatId, called);
            CodingAgent kind = its != null ? its.kind : CodingAgent.of(args.optString("agent"));
            String said = more.trim();
            if (said.length() > LINE_MOST) said = said.substring(0, LINE_MOST) + "…";
            return (kind == null ? called : StartedAgent.title(kind, called)) + (said.isEmpty() ? "" : "\n" + said);
        }

        @NonNull
        final StartedAgent its(@NonNull JSONObject args, @NonNull ToolContext context) throws OtherAgents.Refused {
            StartedAgent its = agents.called(context.chatId, args.optString("name"));
            if (its != null) return its;
            List<StartedAgent> all = agents.of(context.chatId);
            StringBuilder names = new StringBuilder();
            for (StartedAgent each : all) names.append(names.length() == 0 ? "" : ", ").append(each.name);
            throw new OtherAgents.Refused("You have no agent called " + args.optString("name") + (all.isEmpty() ? "" : ", only " + names));
        }

        @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) {
            try {
                return does(args, context);
            } catch (OtherAgents.Refused e) {
                return ToolResult.error(e.why());
            }
        }

        @NonNull abstract ToolResult does(@NonNull JSONObject args, @NonNull ToolContext context) throws OtherAgents.Refused;
    }

    private static final class Start extends Tool {
        Start(OtherAgents agents) {
            super(agents, "agent_start");
        }

        @NonNull @Override public String description() {
            return "Give a part of the work to a coding agent that is installed on the phone (" + String.join(", ", agents.installed()) + "). It works in the "
                + "background, with its own model and account, while you go on; you are told when it is done. Use it for work that stands on its own and "
                + "takes many steps, or when the user asks for one of them by name; do small things yourself. It has not seen this chat: put all it needs into task. "
                + "The user is asked about its steps as about yours.";
        }

        @NonNull @Override public JSONObject parameters() throws JSONException {
            JSONObject properties = new JSONObject()
                .put("agent", new JSONObject().put("type", "string").put("enum", new JSONArray(agents.installed())))
                .put("name", text("A short name to call it by, such as tests"))
                .put("task", text("What to do, what it needs to know, and what to tell you at the end"))
                .put("folder", text("The path of the project or folder it works in; without it, this chat's own folder"))
                .put("model", text("Only when the user named one, as that agent calls it"))
                .put("own_copy", new JSONObject().put("type", "boolean").put("description", "Work in a worktree of the Git project in folder, on a branch of its own. "
                    + "Set it when you start several there; a second one gets it anyway"));
            return object(properties, "agent", "name", "task");
        }

        @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
            return Risk.CHANGE;
        }

        @NonNull @Override public String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
            return line(args, context, args.optString("task"));
        }

        @NonNull @Override ToolResult does(@NonNull JSONObject args, @NonNull ToolContext context) throws OtherAgents.Refused {
            String folder = args.optString("folder");
            File in = folder.trim().isEmpty() ? context.workDir : context.resolve(folder);
            StartedAgent its = agents.start(context.chatId, args.optString("name"), args.optString("agent"), text(args, "model"), args.optString("task"), in,
                args.optBoolean("own_copy"), context.cancelled);
            String branch = agents.branch(its);
            return ToolResult.ok(its.name + " has its task, and begins as soon as there is a place for it: only so many work at once. It works in " + agents.folder(its) + (branch == null ? "" : ", a worktree of the project on the branch "
                + branch + ": what it makes there is not in the project until it is merged. "
                + "Where you name the project to it, it is told that copy, which has only what Git keeps")
                + ". You are told when it is done; agent_status can wait for it.").about(its.chatId);
        }
    }

    private static final class Status extends Tool {
        Status(OtherAgents agents) {
            super(agents, "agent_status");
        }

        @NonNull @Override public String description() {
            return "How an agent you started stands, and all of what it said last once it is done. With wait it waits for that; without a name, how all of them stand.";
        }

        @NonNull @Override public JSONObject parameters() throws JSONException {
            return object(new JSONObject().put("name", text("Which one"))
                .put("wait", new JSONObject().put("type", "integer").put("description", "Seconds to wait for it to end, " + WAIT_MOST_S + " at most")));
        }

        @NonNull @Override public String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
            if (!args.optString("name").isEmpty()) return line(args, context, "");
            StringBuilder out = new StringBuilder();
            for (StartedAgent each : agents.of(context.chatId)) out.append(out.length() == 0 ? "" : ", ").append(StartedAgent.title(each.kind, each.name));
            return out.length() == 0 ? name() : out.toString();
        }

        @NonNull @Override ToolResult does(@NonNull JSONObject args, @NonNull ToolContext context) throws OtherAgents.Refused {
            if (args.optString("name").isEmpty()) {
                StringBuilder out = new StringBuilder();
                for (StartedAgent each : agents.of(context.chatId)) out.append(each.name).append(" (").append(each.kind.title).append("): ")
                    .append(brief(agents.stands(each))).append('\n');
                return ToolResult.ok(out.length() == 0 ? "You have started no agent in this chat." : out.toString());
            }
            StartedAgent its = its(args, context);
            OtherAgents.Stands stands = agents.await(its, Math.min(WAIT_MOST_S, Math.max(0L, args.optLong("wait"))) * 1000L, context.cancelled);
            return ToolResult.ok(its.name + ": " + brief(stands) + (stands.words.isEmpty() ? "" : "\n\n" + stands.words)).about(its.chatId);
        }
    }

    private static final class Send extends Tool {
        Send(OtherAgents agents) {
            super(agents, "agent_send");
        }

        @NonNull @Override public String description() {
            return "Tell an agent you started something more. One that works hears it after the step it is at; one that is done or was stopped goes on with it, and knows all it did.";
        }

        @NonNull @Override public JSONObject parameters() throws JSONException {
            return object(new JSONObject().put("name", text("Which one")).put("text", text("What to tell it"))
                .put("now", new JSONObject().put("type", "boolean").put("description", "Stop what it is doing first")), "name", "text");
        }

        @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
            return Risk.CHANGE;
        }

        @NonNull @Override public String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
            return line(args, context, args.optString("text"));
        }

        @NonNull @Override ToolResult does(@NonNull JSONObject args, @NonNull ToolContext context) throws OtherAgents.Refused {
            StartedAgent its = its(args, context);
            agents.send(its, args.optString("text"), args.optBoolean("now"));
            return ToolResult.ok(its.name + " has it.").about(its.chatId);
        }
    }

    private static final class Stop extends Tool {
        Stop(OtherAgents agents) {
            super(agents, "agent_stop");
        }

        @NonNull @Override public String description() {
            return "Stop an agent you started. What it did stays, and agent_send lets it go on.";
        }

        @NonNull @Override public JSONObject parameters() throws JSONException {
            return object(new JSONObject().put("name", text("Which one")), "name");
        }

        @NonNull @Override public String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
            return line(args, context, "");
        }

        @NonNull @Override ToolResult does(@NonNull JSONObject args, @NonNull ToolContext context) throws OtherAgents.Refused {
            StartedAgent its = its(args, context);
            agents.stop(its);
            return ToolResult.ok(its.name + " is stopped.").about(its.chatId);
        }
    }

    /** One line on how it stands. */
    @NonNull
    static String brief(@NonNull OtherAgents.Stands stands) {
        String step = stands.step.split("\n", 2)[0];
        String at = step.isEmpty() ? "" : ": " + (step.length() > LINE_MOST ? step.substring(0, LINE_MOST) + "…" : step);
        switch (stands.state) {
            case RUNNING: return "at work" + at;
            case ASKS: return "waits for the user's yes" + at;
            case WAITING: return "waits for another agent to finish: only so many work at once";
            case DONE: return "done";
            case FAILED: return "failed";
            default: return "stopped";
        }
    }

    @Nullable
    private static String text(@NonNull JSONObject args, @NonNull String name) {
        return args.optString(name).trim().isEmpty() ? null : args.optString(name).trim();
    }

    @NonNull
    private static JSONObject text(@NonNull String description) throws JSONException {
        return new JSONObject().put("type", "string").put("description", description);
    }

    @NonNull
    private static JSONObject object(@NonNull JSONObject properties, @NonNull String... required) throws JSONException {
        return new JSONObject().put("type", "object").put("properties", properties).put("required", new JSONArray(java.util.Arrays.asList(required)));
    }
}
