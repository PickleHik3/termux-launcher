package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.FeatureRequest;
import com.termux.app.assistant.ChatTransport;
import com.termux.app.assistant.ContextFitter;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * One answer of an agent: the model is asked, the tools it calls are run and their results sent
 * back, until it answers with words alone. It knows no tool by name and no view; it blocks the
 * thread it is run on, and tells a {@link Listener} what happens as it happens.
 */
public final class AgentLoop {
    /** How an answer ended. */
    public enum End {
        /** The model answered. */
        ANSWERED,
        /** The user stopped it. */
        STOPPED,
        /** A request failed; {@link Outcome#error} is the event that said so, or null when it threw. */
        FAILED,
        /** It used all its steps and was still working: the user may let it go on. */
        OUT_OF_STEPS
    }

    public static final class Outcome {
        @NonNull public final End end;
        @Nullable public final FeatureRequest.Event error;
        /** Tools were run. */
        public final boolean worked;
        /** The prompt tokens the server counted for the last request, or 0 when it said none. */
        public final int promptTokens;

        Outcome(@NonNull End end, @Nullable FeatureRequest.Event error, boolean worked, int promptTokens) {
            this.end = end;
            this.error = error;
            this.worked = worked;
            this.promptTokens = promptTokens;
        }
    }

    /** The user's word on one call. Asked only when the mode asks for that risk; it may block. */
    public interface Gate {
        boolean allows(@NonNull AgentTool tool, @NonNull JSONObject args, @NonNull Risk risk);
    }

    /** What happens while an answer is made. Called on the loop's thread or the transport's. */
    public interface Listener {
        default void onWaiting(boolean loading) {
        }

        /** Words of the answer, as they come. */
        default void onText(@NonNull String delta) {
        }

        default void onReasoning(@NonNull String delta) {
        }

        /** A step's words are whole and its calls begin; what {@link #onText} gave so far belongs to it. */
        default void onStep(@NonNull String said) {
        }

        default void onCall(@NonNull String callId, @NonNull AgentTool tool, @NonNull JSONObject args, @NonNull Risk risk) {
        }

        default void onResult(@NonNull String callId, @NonNull ToolResult result) {
        }
    }

    /** What one answer is made with. */
    public static final class Request {
        @NonNull public final String model;
        @NonNull public final String system;
        /** The served model's window. */
        public final int windowTokens;
        public final int maxSteps;
        @NonNull public final ApprovalMode mode;

        public Request(@NonNull String model, @NonNull String system, int windowTokens, int maxSteps, @NonNull ApprovalMode mode) {
            this.model = model;
            this.system = system;
            this.windowTokens = windowTokens;
            this.maxSteps = maxSteps;
            this.mode = mode;
        }
    }

    static final String STOPPED = "Stopped by the user.";
    static final String DENIED = "The user did not allow this. Do not try it another way; say what you wanted to do and why.";
    /** The same call this many times running is not run again. */
    static final int SAME_CALL_MOST = 3;

    @NonNull private final ChatTransport transport;
    @NonNull private final ToolRegistry tools;

    public AgentLoop(@NonNull ChatTransport transport, @NonNull ToolRegistry tools) {
        this.transport = transport;
        this.tools = tools;
    }

    /**
     * Answers the newest question of {@code transcript}, which must end with it. The transcript
     * gains the answer and all that led to it, and holds its rule whenever this returns, so the
     * caller may save it after every {@link Listener} call and at the end.
     */
    @NonNull
    public Outcome run(@NonNull Request request, @NonNull AgentTranscript transcript, @NonNull ToolContext context,
                       @NonNull Gate gate, @NonNull Listener listener) {
        boolean worked = false;
        int promptTokens = 0;
        String lastCall = null;
        int sameCalls = 0;
        for (int step = 1; ; step++) {
            if (context.cancelled.getAsBoolean()) return new Outcome(End.STOPPED, null, worked, promptTokens);
            // Past its steps it is asked once more with no tools, so the work ends in words on where it stands.
            boolean last = step > request.maxSteps;
            StreamReply reply = new StreamReply();
            AtomicReference<FeatureRequest.Event> failed = new AtomicReference<>();
            int[] usage = {0};
            ChatTransport.Call call;
            try {
                call = transport.start(body(request, transcript, context, last).toString(), event -> {
                    if (event.usage != null) usage[0] = Math.max(usage[0], event.usage.optInt("prompt_tokens", 0));
                    switch (event.type) {
                        case WAITING:
                        case LOADING:
                            listener.onWaiting(event.type == FeatureRequest.Event.Type.LOADING);
                            return;
                        case ERROR:
                            failed.set(event);
                            return;
                        case DONE:
                            return;
                        default:
                            break;
                    }
                    if (context.cancelled.getAsBoolean()) throw new java.io.IOException("stopped");
                    reply.add(event.openAi);
                    if (!event.reasoning.isEmpty()) listener.onReasoning(event.reasoning);
                    if (!event.text.isEmpty()) {
                        reply.text.append(event.text);
                        listener.onText(event.text);
                    }
                });
                call.await();
            } catch (Exception e) {
                if (context.cancelled.getAsBoolean()) {
                    keepWords(transcript, reply);
                    return new Outcome(End.STOPPED, null, worked, promptTokens);
                }
                return new Outcome(End.FAILED, failed.get(), worked, promptTokens);
            }
            if (usage[0] > 0) promptTokens = usage[0];
            if (failed.get() != null) return new Outcome(End.FAILED, failed.get(), worked, promptTokens);
            String said = reply.text.toString();
            List<StreamReply.Call> calls = reply.calls();
            if (calls.isEmpty() || last) {
                transcript.addAssistant(said, java.util.Collections.emptyList());
                if (last) return new Outcome(End.OUT_OF_STEPS, null, worked, promptTokens);
                // Neither words nor calls is no answer: the caller says so.
                return new Outcome(said.trim().isEmpty() ? End.FAILED : End.ANSWERED, null, worked, promptTokens);
            }
            for (int i = 0; i < calls.size(); i++) if (calls.get(i).id.isEmpty()) calls.get(i).id = "call_" + step + "_" + i;
            transcript.addAssistant(said, calls);
            listener.onStep(said);
            boolean stopped = false;
            for (StreamReply.Call made : calls) {
                String signature = made.name + " " + made.arguments;
                sameCalls = signature.equals(lastCall) ? sameCalls + 1 : 1;
                lastCall = signature;
                ToolResult result;
                if (stopped || context.cancelled.getAsBoolean()) {
                    stopped = true;
                    result = ToolResult.error(STOPPED);
                } else if (sameCalls > SAME_CALL_MOST) {
                    result = ToolResult.error("You made this same call " + SAME_CALL_MOST
                        + " times running. It is not run again: try another way, or tell the user where you are stuck.");
                } else {
                    result = call(made, request.mode, context, gate, listener);
                    worked = true;
                    stopped = context.cancelled.getAsBoolean();
                }
                transcript.addResult(made.id, result.text);
                listener.onResult(made.id, result);
            }
            if (stopped) return new Outcome(End.STOPPED, null, worked, promptTokens);
        }
    }

    @NonNull
    private ToolResult call(StreamReply.Call made, ApprovalMode mode, ToolContext context, Gate gate, Listener listener) {
        AgentTool tool = tools.find(made.name);
        if (tool == null || !ToolRegistry.offered(tool, context.activated)) {
            return ToolResult.error("There is no tool named " + made.name + ". You have: "
                + String.join(", ", tools.offeredNames(context.activated)) + ".");
        }
        JSONObject args;
        try {
            String written = made.arguments.toString().trim();
            args = written.isEmpty() ? new JSONObject() : new JSONObject(written);
        } catch (JSONException e) {
            return ToolResult.error("The arguments were not valid JSON (" + e.getMessage() + "). Call it again.");
        }
        Risk risk;
        try {
            risk = tool.risk(args, context);
        } catch (RuntimeException e) {
            // What cannot be judged is asked about in every mode but Full.
            risk = Risk.DESTRUCTIVE;
        }
        listener.onCall(made.id, tool, args, risk);
        if (mode.asks(risk) && !gate.allows(tool, args, risk)) {
            return ToolResult.error(context.cancelled.getAsBoolean() ? STOPPED : DENIED);
        }
        try {
            ToolResult result = tool.run(args, context);
            return result.text.length() <= ToolOutput.MOST_CHARS ? result
                : result.error ? ToolResult.error(ToolOutput.headAndTail(result.text, ToolOutput.MOST_CHARS))
                : ToolResult.ok(ToolOutput.headAndTail(result.text, ToolOutput.MOST_CHARS));
        } catch (Exception e) {
            String message = e.getMessage();
            return ToolResult.error(message == null || message.isEmpty() ? e.getClass().getSimpleName() : message);
        }
    }

    /** Stopped while it wrote: what it had said stays in the chat, its unfinished calls do not. */
    private static void keepWords(AgentTranscript transcript, StreamReply reply) {
        String said = reply.text.toString();
        if (!said.trim().isEmpty()) transcript.addAssistant(said, java.util.Collections.emptyList());
    }

    @NonNull
    private JSONObject body(Request request, AgentTranscript transcript, ToolContext context, boolean last) throws JSONException {
        JSONArray schemas = last ? new JSONArray() : tools.schemas(context.activated);
        String system = last ? request.system + "\n\nYou have used all the steps of this answer. Call nothing more: "
            + "say in a few sentences what is done and what is left." : request.system;
        int fixed = ContextFitter.estimateTokens(system) + ContextFitter.estimateTokens(schemas.toString());
        AgentTranscript.Fit fit = transcript.fit(request.windowTokens, fixed);
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content",
            fit.turnsLeftOut ? system + "\n\n(The start of this chat no longer fits and was left out.)" : system));
        for (int i = 0; i < fit.messages.length(); i++) messages.put(fit.messages.get(i));
        JSONObject body = new JSONObject().put("model", request.model).put("messages", messages).put("stream", true);
        if (schemas.length() > 0) body.put("tools", schemas);
        return body;
    }
}
