package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The checklist of a longer job. The model sends the whole list with each call, so the newest call is all
 * there is to know: nothing is kept beside the chat, and a chat that is forked, gone back in or put
 * together again has the plan it had there. The names are Codex's, which many models have seen; what
 * others call them is read too.
 */
public final class PlanTool implements AgentTool {
    public static final String NAME = "update_plan";
    /** Stands before a step on the page, by {@link State}, and a tab after it. */
    public static final String MARKS = "○●✓–";
    static final int STEPS_MOST = 50;
    private static final int STEP_CHARS = 200;
    private static final String WRONG = "Nothing was changed: plan is the whole list, 1 to " + STEPS_MOST
        + " steps, each {\"step\": \"what is done\", \"status\": \"pending\", \"in_progress\" or \"completed\"}.";

    private enum State { PENDING, IN_PROGRESS, COMPLETED, CANCELLED }

    private static final class Step {
        final String text;
        final State state;

        Step(String text, State state) {
            this.text = text;
            this.state = state;
        }

        boolean open() {
            return state == State.PENDING || state == State.IN_PROGRESS;
        }
    }

    @NonNull @Override public String name() {
        return NAME;
    }

    @NonNull @Override public String description() {
        return "Keep a checklist for a job of several parts that takes many calls; not for what a few calls do. The user "
            + "sees it, and it stays when the chat is summed up. Send the whole list each time. Have one step in_progress, "
            + "mark a step completed once it is really done, and change the list when the work changes. Call it together "
            + "with the next step's first call.";
    }

    @NonNull @Override public JSONObject parameters() throws JSONException {
        JSONObject step = new Schema().string("step", "What is done, in a few words", true)
            .property("status", new JSONObject().put("type", "string").put("enum",
                new JSONArray().put("pending").put("in_progress").put("completed")), true).build();
        return new Schema().property("plan", new JSONObject().put("type", "array").put("items", step), true).build();
    }

    @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
        return Risk.READ;
    }

    /** It holds nothing, so what is called with it need not wait. */
    @Override public boolean parallelSafe() {
        return true;
    }

    @Nullable @Override public String refusal(@NonNull JSONObject args, @NonNull ToolContext context) {
        List<Step> plan = read(args);
        return plan.isEmpty() || plan.size() > STEPS_MOST ? WRONG : null;
    }

    @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) {
        return ToolResult.ok("Plan updated.");
    }

    /** Where it stands, "2/5 Write the tests", and under it every step after its mark and a tab. */
    @NonNull @Override public String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
        List<Step> plan = read(args);
        int at = -1;
        for (int i = 0; i < plan.size() && at < 0; i++) if (plan.get(i).state == State.IN_PROGRESS) at = i;
        for (int i = 0; i < plan.size() && at < 0; i++) if (plan.get(i).open()) at = i;
        StringBuilder out = new StringBuilder();
        out.append(at < 0 ? plan.size() : at + 1).append('/').append(plan.size()).append(' ')
            .append(at < 0 ? String.valueOf(mark(State.COMPLETED)) : plan.get(at).text);
        for (Step step : plan) out.append('\n').append(mark(step.state)).append('\t').append(step.text);
        return out.toString();
    }

    private static char mark(State state) {
        return MARKS.charAt(state.ordinal());
    }

    /** The plan while something of it is left to do. */
    @Nullable @Override public String standing(@NonNull String arguments) {
        List<Step> plan;
        try {
            plan = read(new JSONObject(arguments));
        } catch (JSONException e) {
            return null;
        }
        if (plan.isEmpty() || plan.size() > STEPS_MOST) return null;
        boolean open = false;
        StringBuilder out = new StringBuilder("[Your plan, as you last sent it with " + NAME + "]");
        for (Step step : plan) {
            open |= step.open();
            out.append("\n- ").append(step.state.name().toLowerCase(Locale.ROOT)).append(": ").append(step.text);
        }
        return open ? out.toString() : "";
    }

    /** The steps as models really send them; empty when there are none to be read. */
    @NonNull
    private static List<Step> read(@NonNull JSONObject args) {
        List<Step> out = new ArrayList<>();
        Object sent = first(args, "plan", "todos", "steps", "items", "tasks");
        JSONArray list = sent instanceof JSONArray ? (JSONArray) sent : null;
        if (sent instanceof String) {
            // The list written as text, as some models do with whatever is no plain value.
            try {
                list = new JSONArray((String) sent);
            } catch (JSONException e) {
                return out;
            }
        }
        for (int i = 0; list != null && i < list.length(); i++) {
            Object each = list.opt(i);
            JSONObject step = each instanceof JSONObject ? (JSONObject) each : null;
            Object said = step == null ? each : first(step, "step", "content", "text", "title", "subject", "task", "description");
            if (!(said instanceof String)) continue;
            String text = ((String) said).trim().replaceAll("\\s+", " ");
            if (text.isEmpty()) continue;
            if (text.length() > STEP_CHARS) text = text.substring(0, STEP_CHARS - 1) + "…";
            out.add(new Step(text, step == null ? State.PENDING : state(first(step, "status", "state", "done", "completed"))));
        }
        return out;
    }

    @Nullable
    private static Object first(JSONObject in, String... names) {
        for (String name : names) if (in.has(name) && !in.isNull(name)) return in.opt(name);
        return null;
    }

    /** A status nobody knows is not done. */
    @NonNull
    private static State state(@Nullable Object status) {
        switch (String.valueOf(status).trim().toLowerCase(Locale.ROOT).replaceAll("[\\s-]+", "_")) {
            case "completed":
            case "complete":
            case "done":
            case "finished":
            case "true":
                return State.COMPLETED;
            case "in_progress":
            case "active":
            case "current":
            case "doing":
            case "started":
                return State.IN_PROGRESS;
            case "cancelled":
            case "canceled":
            case "skipped":
            case "deleted":
                return State.CANCELLED;
            default:
                return State.PENDING;
        }
    }
}
