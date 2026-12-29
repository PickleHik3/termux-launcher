package com.termux.app.assistant.extensions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentHooks;
import com.termux.app.assistant.agent.AgentImage;
import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.agent.ToolResult;
import com.termux.app.assistant.usage.ContextUsage;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static com.termux.app.assistant.extensions.PiMessages.object;
import static com.termux.app.assistant.extensions.PiMessages.put;

/**
 * The extensions of one agent answer: what they listen to is told them, what they change is taken, and
 * their tools join the chat's. Used on the loop's thread. An event nobody listens to costs nothing.
 */
public final class ExtensionAnswer implements AgentHooks {
    /** How often the words being written are told, to those who listen. */
    private static final long WORDS_MS = 250;

    /** What the answer is made with, for what extensions may ask about. */
    public static final class About {
        @NonNull final ToolRegistry builtins;
        @NonNull final Set<String> activated;
        @NonNull final Supplier<String> model;
        final int window;
        @NonNull final Supplier<ContextUsage> usage;
        @NonNull final BooleanSupplier takesImages;

        /**
         * {@code activated}: the chat's own set of deferred tools brought in. {@code takesImages}: whether the
         * model answering now can see one; asked for each.
         */
        public About(@NonNull ToolRegistry builtins, @NonNull Set<String> activated, @NonNull Supplier<String> model, int window,
                     @NonNull Supplier<ContextUsage> usage, @NonNull BooleanSupplier takesImages) {
            this.takesImages = takesImages;
            this.builtins = builtins;
            this.activated = activated;
            this.model = model;
            this.window = window;
            this.usage = usage;
        }
    }

    private final AssistantExtensions extensions;
    private final ExtensionSession session;
    private final About about;
    private final long messageId;
    private final BooleanSupplier cancelled;
    /** The question is not in the runner's session yet: it is added as the answer starts. */
    private final boolean unseen;
    /** The user asked for the summary being made, and what it is to mind; null for one that came due. */
    @Nullable private String instructions;
    private final Map<JSONObject, String> callOf = new IdentityHashMap<>();
    private final Map<String, JSONObject> detailsOf = new HashMap<>();
    private final Set<String> terminates = new HashSet<>();
    private final Map<String, String> names = new HashMap<>();
    private final StringBuilder words = new StringBuilder();
    private int told;
    private long toldMs;
    private int turn;
    private boolean started;
    private String system = "";
    @Nullable private BiFunction<String, JSONObject, ToolResult> nested;
    /** The view last made, and what it was made from. */
    @Nullable private ToolRegistry view;
    @Nullable private Object viewOf;

    ExtensionAnswer(@NonNull AssistantExtensions extensions, @NonNull ExtensionSession session, @NonNull About about, long messageId,
                    boolean unseen, @NonNull BooleanSupplier cancelled) {
        this.unseen = unseen;
        this.extensions = extensions;
        this.session = session;
        this.about = about;
        this.messageId = messageId;
        this.cancelled = cancelled;
        session.answerId = messageId;
    }

    /** These are the hooks of a summary the user asked for. */
    @NonNull
    public ExtensionAnswer byUser(@NonNull String instructions) {
        this.instructions = instructions;
        return this;
    }

    /** The prompt and what goes with the question: {@code before_agent_start}, then {@code agent_start}. */
    @NonNull
    public String start(@NonNull String prompt, @NonNull String system) {
        String model = about.model.get();
        if (session.model != null && !session.model.equals(model)) {
            note("model_select", "model", model(model), "previousModel", model(session.model), "source", "set");
        }
        session.model = model;
        this.system = system;
        if (unseen && session.host != null) {
            session.host.note("append", object("chat", session.chatId, "entries", new JSONArray().put(object("type", "message",
                "message", object("role", "user", "content", prompt, "timestamp", System.currentTimeMillis())))));
        }
        extensions.pending(session);
        String made = system;
        if (session.listens("before_agent_start")) {
            JSONObject result = ask("before_agent_start", 30_000, "prompt", prompt, "systemPrompt", system);
            if (result != null) {
                made = result.optString("systemPrompt", system);
                JSONArray messages = result.optJSONArray("messages");
                for (int i = 0; messages != null && i < messages.length(); i++) {
                    JSONObject message = messages.optJSONObject(i);
                    if (message == null) continue;
                    JSONObject added = injected(message.optString("customType"), PiMessages.words(message.opt("content")),
                        message.optBoolean("display"), message.opt("details"));
                    if (extensions.fits(session.chatId, "A message of an extension's", added.toString())) {
                        extensions.queue(session, session.injected, added);
                    }
                }
            }
        }
        StringBuilder rules = new StringBuilder();
        for (int i = 0; i < session.tools.length(); i++) {
            JSONArray guidelines = session.tools.optJSONObject(i).optJSONArray("guidelines");
            for (int g = 0; guidelines != null && g < guidelines.length(); g++) rules.append("\n- ").append(guidelines.optString(g));
        }
        if (rules.length() > 0) made = made + "\n\n<extension_tool_rules>" + rules + "\n</extension_tool_rules>";
        this.system = made;
        note("agent_start");
        started = true;
        return made;
    }

    static JSONObject injected(String type, String content, boolean display, @Nullable Object details) {
        return object("role", "user", "content", content, "_tai_custom", object("type", type, "display", display, "details", details));
    }

    /** The answer ended, however it did. */
    public void end(boolean aborted) {
        if (started) {
            note("agent_end", "messages", new JSONArray());
            note("agent_settled", "aborted", aborted);
        }
        session.answerId = 0;
        // What the answer ended before it could take goes with the next one, unless the user stopped it.
        for (JSONObject left; (left = session.injected.poll()) != null; ) {
            if (aborted) continue;
            JSONObject custom = left.optJSONObject("_tai_custom");
            extensions.keep(session.chatId, messageId, object("kind", "pending", "message", object(
                "customType", custom == null ? "" : custom.optString("type"), "content", left.optString("content"),
                "display", custom != null && custom.optBoolean("display"), "details", custom == null ? null : custom.opt("details")))
                .toString());
        }
        extensions.ended(session, aborted);
    }

    @Override
    public void nested(@NonNull BiFunction<String, JSONObject, ToolResult> run) {
        nested = run;
    }

    @NonNull
    @Override
    public ToolRegistry tools(@NonNull ToolRegistry fixed) {
        Set<String> chosen = session.chosen;
        Object of = java.util.Arrays.asList(session.tools, chosen);
        if (view != null && of.equals(viewOf)) return view;
        List<AgentTool> own = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (int i = 0; i < session.tools.length(); i++) {
            JSONObject tool = session.tools.optJSONObject(i);
            String name = tool.optString("name");
            if (fixed.find(name) != null) {
                // pi lets an extension replace a built-in; here that would go round its risk check.
                extensions.diagnostic(session.chatId, tool.optString("path"),
                    "The tool " + name + " was left out: an extension may not replace a tool of the Assistant's.");
                continue;
            }
            if (!name.matches("[A-Za-z0-9_-]{1,64}")) {
                extensions.diagnostic(session.chatId, tool.optString("path"), "The tool name " + name + " cannot be sent to a model.");
                continue;
            }
            if ("hidden".equals(tool.optString("exposure"))) continue;
            if (chosen == null ? tool.optBoolean("defaultActive", true) : chosen.contains(name)) {
                if (names.add(name)) own.add(new ExtensionTool(tool, session.code, this::run));
            }
        }
        if (chosen != null) {
            for (AgentTool tool : fixed.all()) if (tool.deferred() && chosen.contains(tool.name())) about.activated.add(tool.name());
        }
        view = fixed.view(own, name -> chosen == null || chosen.contains(name));
        viewOf = of;
        return view;
    }

    @NonNull
    @Override
    public List<JSONObject> injected() {
        List<JSONObject> out = new ArrayList<>();
        for (JSONObject message; (message = session.injected.poll()) != null; ) out.add(message);
        return out;
    }

    @NonNull
    @Override
    public Verdict beforeCall(@NonNull String callId, @NonNull AgentTool tool, @NonNull JSONObject args) {
        // A host that died is started again before the call: without its hooks nothing runs.
        String unasked = "Not run: the extensions that check calls could not be asked";
        try {
            // Turned off meanwhile: there is nothing to ask.
            if (!extensions.open(session, cancelled)) return Verdict.run(args);
        } catch (IOException e) {
            return Verdict.block(unasked + " (" + e.getMessage() + ").");
        }
        JSONObject input = args;
        if (session.listens("tool_call")) {
            JSONObject result;
            try {
                result = extensions.event(session, object("type", "tool_call", "toolName", tool.name(), "toolCallId", callId, "input", args),
                    state(), AssistantExtensions.HOOK_MS, cancelled);
            } catch (IOException e) {
                return Verdict.block(unasked + " (" + e.getMessage() + ").");
            }
            if (result.optBoolean("block")) {
                if (result.optBoolean("terminate")) terminates.add(callId);
                String reason = result.optString("reason");
                return Verdict.block(reason.isEmpty() ? "An extension blocked this call." : reason);
            }
            input = result.optJSONObject("input");
            if (input == null) return Verdict.block(unasked + " (no arguments came back).");
        }
        callOf.put(input, callId);
        return Verdict.run(input);
    }

    /** A call of an extension's tool, in the host. */
    @NonNull
    private ToolResult run(@NonNull String name, @NonNull JSONObject args, @NonNull ToolContext context) throws Exception {
        String callId = callOf.get(args);
        String[] shown = {""};
        ExtensionHost.Waiting waiting = new ExtensionHost.Waiting().until(context.cancelled)
            .updates(update -> {
                String now = PiMessages.words(update.opt("content"));
                // An update replaces what was said before; what a step shows only grows.
                context.progress.accept(now.startsWith(shown[0]) ? now.substring(shown[0].length()) : "\n" + now);
                shown[0] = now;
                note("tool_execution_update", "toolCallId", callId, "toolName", name, "args", args,
                    "partialResult", object("content", update.opt("content")));
            })
            .answering(this::asked);
        JSONObject result = extensions.request(session, "execute",
            object("chat", session.chatId, "name", name, "args", args, "callId", callId, "state", state()), waiting);
        JSONArray content = result.optJSONArray("content");
        AgentImage picture = picture(content, context.imageDir);
        String text = PiMessages.words(content != null ? content : result.opt("content"));
        boolean error = result.optBoolean("isError");
        if (result.optBoolean("terminate")) terminates.add(callId);
        detailsOf.put(callId, object("details", result.opt("details"), "isError", error));
        ToolResult out = error ? ToolResult.error(text) : ToolResult.ok(text);
        return picture == null ? out : out.withImage(picture);
    }

    /**
     * The first picture of a result that a model which takes images can be shown, kept as {@code read} keeps one,
     * and named in {@code content} where it stood; any other is named as not passed on. Null for none.
     */
    @Nullable
    private AgentImage picture(@Nullable JSONArray content, @Nullable File folder) {
        if (content == null || folder == null || !about.takesImages.getAsBoolean()) return null;
        for (int i = 0; i < content.length(); i++) {
            JSONObject block = content.optJSONObject(i);
            if (block == null || !"image".equals(block.optString("type")) || block.optString("data").isEmpty()) continue;
            try {
                if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory()) return null;
                File sent = File.createTempFile("sent", null, folder);
                try {
                    java.nio.file.Files.write(sent.toPath(), Base64.getDecoder().decode(block.optString("data")));
                    AgentImage image = AgentImage.copy(sent, folder);
                    content.put(i, object("type", "text", "text", "[image " + image.mime + "]"));
                    return image;
                } finally {
                    //noinspection ResultOfMethodCallIgnored
                    sent.delete();
                }
            } catch (IOException | JSONException | RuntimeException | OutOfMemoryError e) {
                extensions.diagnostic(session.chatId, "", "A picture a tool returned could not be read: " + e.getMessage());
            }
        }
        return null;
    }

    /** What the host asks of the app while a tool of it runs. */
    private JSONObject asked(JSONObject message) {
        JSONObject params = message.optJSONObject("params");
        if (!"execute_tool".equals(message.optString("method")) || params == null || nested == null) {
            throw new IllegalStateException("Nothing can be asked here.");
        }
        JSONObject args = params.optJSONObject("args");
        ToolResult result = nested.apply(params.optString("name"), args == null ? new JSONObject() : args);
        return object("content", PiMessages.text(result.text), "isError", result.error);
    }

    @NonNull
    @Override
    public ToolResult afterCall(@NonNull String callId, @NonNull AgentTool tool, @NonNull JSONObject args, @NonNull ToolResult result) {
        ToolResult out = result;
        JSONObject kept = detailsOf.get(callId);
        if (session.listens("tool_result")) {
            JSONObject changed = ask("tool_result", AssistantExtensions.HOOK_MS, "toolName", tool.name(), "toolCallId", callId,
                "input", args, "content", PiMessages.text(result.text), "details", kept == null ? null : kept.opt("details"),
                "isError", result.error);
            if (changed != null) {
                boolean error = changed.has("isError") ? changed.optBoolean("isError") : result.error;
                String text = changed.has("content") ? PiMessages.words(changed.opt("content")) : result.text;
                if (error != result.error) {
                    out = error ? ToolResult.error(text) : ToolResult.ok(text);
                    for (AgentImage image : result.images) out = out.withImage(image);
                } else if (!text.equals(result.text)) out = result.withText(text);
                if (changed.has("details")) {
                    detailsOf.put(callId, object("details", changed.opt("details"), "isError", error));
                }
            }
        }
        return out;
    }

    @Override
    public void callStarted(@NonNull String callId, @NonNull String name, @NonNull JSONObject args) {
        names.put(callId, name);
        note("tool_execution_start", "toolCallId", callId, "toolName", name, "args", args);
    }

    @Override
    public void callEnded(@NonNull String callId, @NonNull String name, @NonNull ToolResult result) {
        JSONObject kept = detailsOf.get(callId);
        if (kept != null) {
            String row = PiSession.details(callId, kept.opt("details"), result.error);
            if (row.length() <= AssistantExtensions.KEPT_CHARS) extensions.keep(session.chatId, messageId, row);
            else extensions.diagnostic(session.chatId, "", "The details of " + name + " are too large to keep.");
        }
        note("tool_execution_end", "toolCallId", callId, "toolName", name, "isError", result.error,
            "result", object("content", PiMessages.text(result.text), "details", kept == null ? null : kept.opt("details")));
    }

    @Override
    public void turnStart(int step) {
        turn = step - 1;
        words.setLength(0);
        told = 0;
        toldMs = 0;
        note("turn_start", "turnIndex", turn, "timestamp", System.currentTimeMillis());
    }

    @Override
    public void turnEnd(int step) {
        note("turn_end", "turnIndex", step - 1, "message", assistant(words.toString()), "toolResults", new JSONArray());
    }

    @Override
    public void text(@NonNull String delta) {
        boolean updates = session.listens("message_update");
        if (!updates && !session.listens("message_start")) return;
        boolean first = words.length() == 0;
        words.append(delta);
        if (first) note("message_start", "message", assistant(""));
        if (!updates) return;
        long now = System.nanoTime() / 1_000_000;
        if (now - toldMs < WORDS_MS) return;
        toldMs = now;
        String said = words.toString();
        note("message_update", "message", assistant(said),
            "assistantMessageEvent", object("type", "text_delta", "contentIndex", 0, "delta", said.substring(told)));
        told = said.length();
    }

    private JSONObject assistant(String text) {
        return PiMessages.toPi(object("role", "assistant", "content", text), new HashMap<>(), about.model.get());
    }

    @Override
    public void message(@NonNull JSONObject message) {
        String callId = message.optString("tool_call_id");
        JSONObject written = PiMessages.toPi(message, names, about.model.get());
        JSONObject kept = detailsOf.get(callId);
        if (kept != null) put(written, "details", kept.opt("details"));
        // The session the host reads keeps up with the chat.
        ExtensionHost host = session.host;
        if (host != null) {
            host.note("append", object("chat", session.chatId,
                "entries", new JSONArray().put(object("type", "message", "message", written))));
        }
        note("message_end", "message", written);
    }

    @NonNull
    @Override
    public JSONArray context(@NonNull JSONArray messages) {
        if (!session.listens("context")) return messages;
        String model = about.model.get();
        JSONArray sent = PiMessages.toPi(messages, model);
        JSONObject result = ask("context", AssistantExtensions.HOOK_MS, "messages", sent);
        JSONArray returned = result == null ? null : result.optJSONArray("messages");
        if (returned == null || PiMessages.same(returned, sent)) return messages;
        return PiMessages.toChat(returned, messages, model);
    }

    @NonNull
    @Override
    public JSONObject payload(@NonNull JSONObject body) {
        if (!session.listens("before_provider_request")) return body;
        // The pictures' bytes stay here: a line of the protocol holds a few megabytes, and no handler reads them.
        List<String> pictures = new ArrayList<>();
        JSONObject light = PiMessages.withoutPictures(body, pictures);
        JSONObject result = ask("before_provider_request", AssistantExtensions.HOOK_MS, "payload", light);
        JSONObject changed = result == null ? null : result.optJSONObject("payload");
        return changed == null || PiMessages.same(changed, light) ? body : PiMessages.withPictures(changed, pictures);
    }

    @Override
    public boolean sumUpNow() {
        return session.compact.getAndSet(false);
    }

    @Nullable
    @Override
    public Summary beforeSumUp(@NonNull String older, int tokens) {
        if (!session.listens("session_before_compact")) return null;
        JSONArray toSum = new JSONArray().put(object("role", "user", "content", older, "timestamp", 0));
        JSONObject result = ask("session_before_compact", 120_000, "reason", compactReason(), "willRetry", false, "branchEntries", new JSONArray(),
            "customInstructions", instructions == null || instructions.isEmpty() ? null : instructions,
            "preparation", object("firstKeptEntryId", "", "tokensBefore", tokens, "messagesToSummarize", toSum,
                "turnPrefixMessages", new JSONArray(), "isSplitTurn", false));
        if (result == null) return null;
        if (result.optBoolean("cancel")) return Summary.cancel();
        JSONObject own = result.optJSONObject("compaction");
        return own == null || own.optString("summary").isEmpty()
            || !extensions.fits(session.chatId, "A summary of an extension's", own.optString("summary")) ? null : Summary.of(own.optString("summary"));
    }

    @Override
    public void summedUp(@NonNull String summary, boolean own) {
        note("session_compact", "reason", compactReason(), "willRetry", false, "fromExtension", own,
            "compactionEntry", object("type", "compaction", "summary", summary));
    }

    private String compactReason() {
        return instructions == null ? "threshold" : "manual";
    }

    @Override
    public boolean endsAfter(@NonNull List<String> callIds) {
        return !callIds.isEmpty() && terminates.containsAll(callIds);
    }

    /** What pi's extensions read without waiting: it goes with every request. */
    @NonNull
    JSONObject state() {
        ToolRegistry tools = tools(about.builtins);
        Set<String> active = new LinkedHashSet<>(tools.offeredNames(about.activated));
        JSONObject state = object("model", model(about.model.get()), "activeTools", new JSONArray(active), "idle", false,
            "systemPrompt", system, "builtinTools", builtins());
        ContextUsage usage = about.usage.get();
        if (usage != null) {
            put(state, "contextUsage", object("tokens", usage.usedTokens, "contextWindow", usage.windowTokens, "percent", usage.percent()));
        }
        put(state, "sessionName", extensions.title(session.chatId));
        return state;
    }

    private JSONArray builtins() {
        JSONArray out = new JSONArray();
        for (AgentTool tool : about.builtins.all()) {
            try {
                out.put(object("name", tool.name(), "description", tool.description(), "parameters", tool.parameters()));
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
        }
        return out;
    }

    private JSONObject model(String id) {
        return object("id", id, "name", id, "provider", "launcher", "api", "openai-completions", "baseUrl", "", "reasoning", false,
            "input", new JSONArray().put("text"), "contextWindow", about.window, "maxTokens", 0,
            "cost", object("input", 0, "output", 0, "cacheRead", 0, "cacheWrite", 0));
    }

    /** A hook asked and waited for; null when it failed, which the diagnostics then say. */
    @Nullable
    private JSONObject ask(String type, long ms, Object... fields) {
        if (!session.listens(type) && !type.equals("before_agent_start")) return null;
        try {
            return extensions.event(session, put(object(fields), "type", type), state(), ms, cancelled);
        } catch (IOException e) {
            if (!cancelled.getAsBoolean()) extensions.diagnostic(session.chatId, "", type + ": " + e.getMessage());
            return null;
        }
    }

    /** An event nobody waits for, told only to those who listen. */
    private void note(String type, Object... fields) {
        ExtensionHost host = session.host;
        if (host == null || !session.listens(type)) return;
        JSONObject params = object("chat", session.chatId, "event", put(object(fields), "type", type));
        if (type.equals("turn_start") || type.equals("agent_start")) put(params, "state", state());
        host.note("event", params);
    }
}
