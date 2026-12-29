package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.termux.ai.FeatureRequest;
import com.termux.ai.TaiRemoteClient;
import com.termux.app.assistant.ChatTransport;
import com.termux.app.assistant.ContextFitter;

import com.termux.app.assistant.usage.ContextUsage;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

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
        /** A request failed: the transport's events said why. */
        FAILED,
        /** An extension's tool said the answer ends with its result. */
        ENDED_BY_TOOL,
        /** It used all its steps and was still working: the user may let it go on. */
        OUT_OF_STEPS,
        /** The service cut the answer off at the most its model may write: its words are kept, and are not all of it. */
        CUT_OFF,
        /** The model said nothing and called nothing. */
        EMPTY
    }

    public static final class Outcome {
        @NonNull public final End end;
        /** Tools were run. */
        public final boolean worked;

        Outcome(@NonNull End end, boolean worked) {
            this.end = end;
            this.worked = worked;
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

        /** The chat has outgrown the model's window: its older part is being written down. */
        default void onSummingUp() {
        }
    }

    /** What one answer is made with. */
    public static final class Request {
        /** Asked before each request: the user may choose another one while a call waits for their word. */
        @NonNull public final Supplier<String> model;
        @NonNull public final String system;
        /** The served model's window. */
        public final int windowTokens;
        public final int maxSteps;
        @NonNull public final ApprovalMode mode;
        @NonNull public final AgentCompaction.Settings compaction;
        /** What the user set for the model, as the body carries it ({@code temperature}); empty for what the service does by itself. */
        @NonNull public final Map<String, Object> options;

        public Request(@NonNull Supplier<String> model, @NonNull String system, int windowTokens, int maxSteps, @NonNull ApprovalMode mode,
                       @NonNull AgentCompaction.Settings compaction, @NonNull Map<String, Object> options) {
            this.compaction = compaction;
            this.options = options;
            this.model = model;
            this.system = system;
            this.windowTokens = windowTokens;
            this.maxSteps = maxSteps;
            this.mode = mode;
        }
    }

    static final String STOPPED = "Stopped by the user.";
    static final String DENIED = "The user did not allow this. Do not try it another way; say what you wanted to do and why.";
    static final String NEVER = "Not run, and it never will be from here, however it is written or asked for: it can erase the phone "
        + "or leave it unable to start. Do not try another way. If the user wants it, write the command in the chat for them to run "
        + "themselves, and warn them plainly of what they would lose.";
    static final String CUT_OFF = "Not run: your reply was cut off at the most you may write at once, so this call may not be whole. "
        + "Call again with less, for example a long file in several parts.";
    /** How often in a row a reply with calls may be cut off before the answer ends there. */
    private static final int CUTS_MOST = 3;
    /** How often a request that failed in passing is sent again, as pi does it. */
    static final int RETRIES_MOST = 3;

    @NonNull private final ChatTransport transport;
    /** For a request whose reply is no part of the answer: the summary of a chat grown too long. */
    @NonNull private final ChatTransport aside;
    @NonNull private final ToolRegistry tools;
    /** How deep a tool may call a tool that calls a tool. */
    private static final int NESTED_MOST = 5;

    /** The wait before the first of them, doubled for each after it. */
    @VisibleForTesting long retryMs = 2000;

    public AgentLoop(@NonNull ChatTransport transport, @NonNull ChatTransport aside, @NonNull ToolRegistry tools) {
        this.transport = transport;
        this.aside = aside;
        this.tools = tools;
    }

    /**
     * Answers the newest question of {@code transcript}, which must end with it. The transcript
     * gains the answer and all that led to it, and holds its rule whenever this returns, so the
     * caller may save it after every {@link Listener} call and at the end.
     */
    @VisibleForTesting
    @NonNull
    public Outcome run(@NonNull Request request, @NonNull AgentTranscript transcript, @NonNull ToolContext context,
                       @NonNull Gate gate, @NonNull Listener listener) {
        return run(request, transcript, context, gate, listener, AgentHooks.NONE);
    }

    /** As {@link #run}, with {@code hooks} listening and changing. */
    @NonNull
    public Outcome run(@NonNull Request request, @NonNull AgentTranscript transcript, @NonNull ToolContext context,
                       @NonNull Gate gate, @NonNull Listener listener, @NonNull AgentHooks hooks) {
        int[] depth = new int[1];
        int[] nestedCalls = new int[1];
        hooks.nested((name, args) -> {
            if (depth[0] >= NESTED_MOST) return ToolResult.error("Tools are calling each other too deeply.");
            if (context.cancelled.getAsBoolean()) return ToolResult.error(STOPPED);
            StreamReply.Call inner = new StreamReply.Call();
            inner.id = "nested_" + ++nestedCalls[0];
            inner.name = name;
            inner.arguments.append(args);
            depth[0]++;
            try {
                ToolResult result = call(inner, hooks.tools(tools), request.mode, context, gate, listener, hooks);
                listener.onResult(inner.id, result);
                return result;
            } finally {
                depth[0]--;
            }
        });
        boolean worked = false;
        boolean recovered = false;
        int retries = 0;
        int cuts = 0;
        for (int step = 1; ; step++) {
            if (context.cancelled.getAsBoolean()) return new Outcome(End.STOPPED, worked);
            // Past its steps it is asked once more with no tools, so the work ends in words on where it stands.
            boolean last = step > request.maxSteps;
            for (JSONObject message : hooks.injected()) transcript.addInjected(message);
            ToolRegistry offered = hooks.tools(tools);
            sumUpIfDue(request, offered, transcript, context, listener, hooks);
            if (context.cancelled.getAsBoolean()) return new Outcome(End.STOPPED, worked);
            StreamReply reply = new StreamReply();
            String model = request.model.get();
            AtomicBoolean failed = new AtomicBoolean();
            AtomicBoolean tooLong = new AtomicBoolean();
            AtomicBoolean passing = new AtomicBoolean();
            AtomicBoolean unreached = new AtomicBoolean();
            ChatTransport.Call call;
            boolean[] whole = new boolean[1];
            try {
                hooks.turnStart(step);
                call = transport.start(body(request, offered, model, transcript, context, last, whole, hooks).toString(), event -> {
                    switch (event.type) {
                        case WAITING:
                        case LOADING:
                            listener.onWaiting(event.type == FeatureRequest.Event.Type.LOADING);
                            return;
                        case ERROR:
                            failed.set(true);
                            tooLong.set(isTooLong(event));
                            // A call the service could not read often comes out right the next time.
                            passing.set(!mark(event, TaiRemoteClient.PASSING).isEmpty() || !mark(event, TaiRemoteClient.FAILED_GENERATION).isEmpty());
                            unreached.set("remote_unreachable".equals(event.errorCode));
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
                        hooks.text(event.text);
                    }
                });
                call.await();
            } catch (Exception e) {
                if (context.cancelled.getAsBoolean()) {
                    keepWords(transcript, reply);
                    return new Outcome(End.STOPPED, worked);
                }
                return new Outcome(End.FAILED, worked);
            }
            // With nothing done yet, a phone that is offline hears so at once.
            boolean again = passing.get() || worked && unreached.get()
                || !failed.get() && reply.calls().isEmpty() && isLeakedCall(reply.text);
            if (again && retries < RETRIES_MOST) {
                if (!pause(retryMs << retries++, context)) return new Outcome(End.STOPPED, worked);
                step--;
                continue;
            }
            if (failed.get()) {
                // The window was guessed too large: the chat is summed up to half of what was sent, and sent once more.
                if (tooLong.get() && !recovered && request.compaction.enabled && reply.text.length() == 0
                    && sumUp(request, transcript, context, listener, hooks, Math.max(2000, transcript.tokens() / 4))) {
                    recovered = true;
                    step--;
                    continue;
                }
                return new Outcome(End.FAILED, worked);
            }
            retries = 0;
            String said = reply.text.toString();
            int measured = whole[0] && reply.usage != null ? reply.usage.total() : 0;
            List<StreamReply.Call> calls = reply.calls();
            if (calls.isEmpty() || last) {
                if (!said.trim().isEmpty()) {
                    transcript.addAssistant(said, java.util.Collections.emptyList(), reply.thought(model), measured);
                    hooks.message(transcript.last());
                }
                hooks.turnEnd(step);
                if (last) return new Outcome(End.OUT_OF_STEPS, worked);
                return new Outcome(reply.cutOff ? End.CUT_OFF : said.trim().isEmpty() ? End.EMPTY : End.ANSWERED, worked);
            }
            for (int i = 0; i < calls.size(); i++) if (calls.get(i).id.isEmpty()) calls.get(i).id = "call_" + step + "_" + i;
            transcript.addAssistant(said, calls, reply.thought(model), measured);
            hooks.message(transcript.last());
            listener.onStep(said);
            cuts = reply.cutOff ? cuts + 1 : 0;
            if (reply.cutOff) {
                for (StreamReply.Call made : calls) transcript.addResult(made.id, CUT_OFF);
                hooks.turnEnd(step);
                if (cuts >= CUTS_MOST) return new Outcome(End.CUT_OFF, worked);
                continue;
            }
            boolean stopped = false;
            for (StreamReply.Call made : calls) {
                ToolResult result;
                if (stopped || context.cancelled.getAsBoolean()) {
                    stopped = true;
                    result = ToolResult.error(STOPPED);
                } else {
                    result = call(made, hooks.tools(tools), request.mode, context, gate, listener, hooks);
                    worked = true;
                    stopped = context.cancelled.getAsBoolean();
                }
                transcript.addResult(made.id, result.text);
                hooks.message(transcript.last());
                listener.onResult(made.id, result);
            }
            hooks.turnEnd(step);
            if (stopped) return new Outcome(End.STOPPED, worked);
            List<String> ids = new java.util.ArrayList<>(calls.size());
            for (StreamReply.Call made : calls) ids.add(made.id);
            if (hooks.endsAfter(ids)) return new Outcome(End.ENDED_BY_TOOL, worked);
        }
    }

    @NonNull
    private ToolResult call(StreamReply.Call made, ToolRegistry tools, ApprovalMode mode, ToolContext context, Gate gate,
                            Listener listener, AgentHooks hooks) {
        JSONObject args = null;
        String unread = null;
        try {
            String written = made.arguments.toString().trim();
            args = written.isEmpty() ? new JSONObject() : new JSONObject(written);
        } catch (JSONException e) {
            unread = "The arguments were not valid JSON (" + e.getMessage() + "). Call it again.";
        }
        hooks.callStarted(made.id, made.name, args == null ? new JSONObject() : args);
        ToolResult result;
        AgentTool tool = tools.find(made.name);
        if (tool == null || !ToolRegistry.offered(tool, context.activated)) {
            result = ToolResult.error("There is no tool named " + made.name + ". You have: "
                + String.join(", ", tools.offeredNames(context.activated)) + ".");
        } else if (args == null) {
            result = ToolResult.error(unread);
        } else {
            result = judged(made.id, tool, args, mode, context, gate, listener, hooks);
        }
        hooks.callEnded(made.id, made.name, result);
        return result;
    }

    /** The hook first; then what it left is refused, judged and asked about like any call; then it runs. */
    @NonNull
    private ToolResult judged(String id, AgentTool tool, JSONObject written, ApprovalMode mode, ToolContext context, Gate gate,
                              Listener listener, AgentHooks hooks) {
        AgentHooks.Verdict verdict;
        try {
            // A copy: what the model wrote stays in the chat as it wrote it.
            verdict = hooks.beforeCall(id, tool, new JSONObject(written.toString()));
        } catch (JSONException | RuntimeException e) {
            verdict = AgentHooks.Verdict.block("Not run: a check before it failed (" + e.getMessage() + ").");
        }
        if (context.cancelled.getAsBoolean()) return ToolResult.error(STOPPED);
        if (verdict.blocked != null) return ToolResult.error(verdict.blocked);
        JSONObject args = verdict.args;
        String refusal = tool.refusal(args, context);
        if (refusal != null) return ToolResult.error(refusal);
        Risk risk;
        try {
            risk = tool.risk(args, context);
        } catch (RuntimeException e) {
            // What cannot be judged is asked about in every mode but Full.
            risk = Risk.DESTRUCTIVE;
        }
        // Before the card: no yes of the user's lets it run.
        if (risk == Risk.NEVER) return ToolResult.error(NEVER);
        listener.onCall(id, tool, args, risk);
        if (mode.asks(risk) && !gate.allows(tool, args, risk)) {
            return ToolResult.error(context.cancelled.getAsBoolean() ? STOPPED : DENIED);
        }
        ToolResult result;
        try {
            result = tool.run(args, context);
        } catch (Exception | OutOfMemoryError e) {
            String message = e.getMessage();
            result = ToolResult.error(message == null || message.isEmpty() ? e.getClass().getSimpleName() : message);
        }
        result = hooks.afterCall(id, tool, args, result);
        return result.text.length() <= ToolOutput.MOST_CHARS ? result
            : result.withText(ToolOutput.headAndTail(result.text, ToolOutput.MOST_CHARS));
    }

    /** A mark the client left on an error, or empty. */
    @NonNull
    private static String mark(@NonNull FeatureRequest.Event error, @NonNull String name) {
        JSONObject tai = error.openAi == null ? null : error.openAi.optJSONObject("tai");
        return tai == null ? "" : tai.optString(name, "");
    }

    /** Waits, and says whether the answer is still wanted. */
    private static boolean pause(long ms, @NonNull ToolContext context) {
        long end = System.nanoTime() + ms * 1_000_000;
        while (!context.cancelled.getAsBoolean()) {
            long left = (end - System.nanoTime()) / 1_000_000;
            if (left <= 0) return true;
            try {
                Thread.sleep(Math.min(100, left));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    /** Whether a reply's text is a call in the model's own markup, which some services pass on as words. */
    private static boolean isLeakedCall(@NonNull CharSequence said) {
        String text = said.toString();
        return text.contains("<|call|>") || text.contains("<|channel|>") || text.contains("to=functions.");
    }

    /** Whether a service refused a request for being longer than its model takes. Services word it in many ways. */
    static boolean isTooLong(@NonNull FeatureRequest.Event error) {
        String said = ((error.errorCode == null ? "" : error.errorCode) + " " + (error.errorMessage == null ? "" : error.errorMessage)
            + " " + (error.openAi == null ? "" : error.openAi.toString())).toLowerCase(java.util.Locale.ROOT);
        return said.contains("context_length") || said.contains("context length") || said.contains("context window")
            || said.contains("maximum context") || said.contains("prompt is too long") || said.contains("too many tokens")
            || said.contains("input is too long") || said.contains("reduce the length") || said.contains("exceeds the model");
    }

    private static int length(AgentTranscript transcript, String system, ToolRegistry tools, java.util.Set<String> activated) {
        String schemas;
        try {
            schemas = tools.schemas(activated).toString();
        } catch (JSONException e) {
            schemas = "";
        }
        return transcript.length(ContextFitter.estimateTokens(system) + ContextFitter.estimateTokens(schemas));
    }

    /** How much of a window of {@code windowTokens} the chat takes as it stands. */
    @NonNull
    public static ContextUsage contextOf(@NonNull AgentTranscript transcript, @NonNull String system, @NonNull ToolRegistry tools,
                                         @NonNull java.util.Set<String> activated, int windowTokens, @NonNull AgentCompaction.Settings compaction) {
        return new ContextUsage(length(transcript, system, tools, activated), windowTokens,
            compaction.enabled ? compaction.threshold(windowTokens) : 0, transcript.measured());
    }

    /** When the chat has outgrown the window, or the length the user set, its older part is summed up. */
    private void sumUpIfDue(Request request, ToolRegistry tools, AgentTranscript transcript, ToolContext context, Listener listener,
                            AgentHooks hooks) {
        int length = length(transcript, request.system, tools, context.activated);
        if (!hooks.sumUpNow() && !AgentCompaction.due(length, request.windowTokens, request.compaction)) return;
        sumUp(request, transcript, context, listener, hooks,
            request.compaction.keep(request.compaction.threshold(request.windowTokens)));
    }

    /**
     * Has the model write down all of the chat but its newest {@code keepTokens}, and puts that in
     * its place. False when there was nothing to sum up or the summary failed: nothing changed then,
     * and the request leaves the oldest out instead.
     */
    private boolean sumUp(Request request, AgentTranscript transcript, ToolContext context, Listener listener, AgentHooks hooks,
                          int keepTokens) {
        String older = transcript.olderPart(keepTokens);
        if (older == null) return false;
        AgentHooks.Summary own = hooks.beforeSumUp(older, transcript.tokens());
        if (own != null) {
            if (own.text == null || own.text.trim().isEmpty()) return false;
            transcript.sumUp(own.text.trim(), keepTokens);
            hooks.summedUp(own.text.trim(), true);
            return true;
        }
        listener.onSummingUp();
        StringBuilder summary = new StringBuilder();
        AtomicBoolean failed = new AtomicBoolean();
        try {
            JSONObject body = new JSONObject().put("model", request.model.get()).put("stream", true).put("messages", new JSONArray()
                .put(new JSONObject().put("role", "system").put("content", AgentCompaction.SYSTEM))
                .put(new JSONObject().put("role", "user").put("content",
                    // The writer's own window is the same: a part too long for it keeps its start and its end.
                    ToolOutput.headAndTail(older, Math.max(4000, request.windowTokens * 2)))));
            aside.start(body.toString(), event -> {
                if (context.cancelled.getAsBoolean()) throw new java.io.IOException("stopped");
                if (event.type == FeatureRequest.Event.Type.ERROR) failed.set(true);
                else if (event.type == FeatureRequest.Event.Type.TEXT) summary.append(event.text);
            }).await();
        } catch (Exception e) {
            return false;
        }
        if (failed.get() || summary.toString().trim().isEmpty() || context.cancelled.getAsBoolean()) return false;
        transcript.sumUp(summary.toString().trim(), keepTokens);
        hooks.summedUp(summary.toString().trim(), false);
        return true;
    }

    /** Stopped while it wrote: what it had said stays in the chat, its unfinished calls do not. */
    private static void keepWords(AgentTranscript transcript, StreamReply reply) {
        String said = reply.text.toString();
        if (!said.trim().isEmpty()) transcript.addAssistant(said, java.util.Collections.emptyList(), null);
    }

    @NonNull
    private JSONObject body(Request request, ToolRegistry tools, String model, AgentTranscript transcript, ToolContext context,
                            boolean last, boolean[] whole, AgentHooks hooks) throws JSONException {
        JSONArray schemas = last ? new JSONArray() : tools.schemas(context.activated);
        String system = last ? request.system + "\n\nYou have used all the steps of this answer. Call nothing more: "
            + "say in a few sentences what is done and what is left." : request.system;
        int fixed = ContextFitter.estimateTokens(system) + ContextFitter.estimateTokens(schemas.toString());
        AgentTranscript.Fit fit = transcript.fit(request.windowTokens, fixed, model);
        whole[0] = fit.whole;
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content",
            fit.turnsLeftOut ? system + "\n\n(The start of this chat no longer fits and was left out.)" : system));
        JSONArray chat = hooks.context(fit.messages);
        // What an extension changed is no longer what the service will count.
        whole[0] &= chat == fit.messages;
        for (int i = 0; i < chat.length(); i++) messages.put(chat.get(i));
        JSONObject body = new JSONObject().put("model", model).put("messages", messages).put("stream", true)
            .put("stream_options", new JSONObject().put("include_usage", true));
        if (schemas.length() > 0) body.put("tools", schemas);
        for (Map.Entry<String, Object> option : request.options.entrySet()) body.put(option.getKey(), option.getValue());
        JSONObject sent = hooks.payload(body);
        // What may be in the chat was decided by the model it goes to.
        return sent == body ? body : sent.put("model", model).put("stream", true);
    }
}
