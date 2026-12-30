package com.termux.app.assistant.extensions;

import android.content.Context;
import android.util.Log;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.AssistantChat;
import com.termux.app.assistant.AssistantBash;
import com.termux.app.assistant.AssistantChatStore;
import com.termux.app.assistant.AssistantMessage;
import com.termux.app.assistant.agent.knowledge.AgentCommand;
import com.termux.app.assistant.agent.knowledge.AgentKnowledge;
import com.termux.shared.termux.TermuxConstants;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static com.termux.app.assistant.extensions.PiMessages.object;

/**
 * The Assistant's extensions (ADR 0081): which were found and which the user enabled, the host that runs
 * them, and what they keep, show and offer. Every method that reads or asks is for a background thread;
 * {@link #stopped}, {@link #chatDeleted} and {@link #allChatsDeleted} may be called from any.
 */
@Keep
public final class AssistantExtensions {
    private static final String LOG_TAG = "AssistantExtensions";
    /** How long a hook may take, not counting the user. */
    static final long HOOK_MS = 10_000;
    private static final long OPEN_MS = 60_000;
    /** A host that did nothing for this long is ended. */
    public static final long IDLE_MS = 5 * 60_000;
    /** How many questions in a row extensions may ask on their own. */
    private static final int OWN_TURNS_MOST = 20;
    private static final int DIAGNOSTICS_KEPT = 100;
    private static final int DIAGNOSTIC_CHARS = 2000;
    /** The most of one thing kept or asked for an extension: it is read again in the home screen's process. */
    static final int KEPT_CHARS = 256 * 1024;
    /** How many messages may wait to be told or asked, and tools, commands and providers be declared. */
    private static final int QUEUED_MOST = 100;
    /** Events of pi's that are never sent here: an extension that listens to one is told so. */
    private static final List<String> NEVER_SENT = java.util.Arrays.asList("agent_before_settle", "context_with_system",
        "before_provider_headers", "after_provider_response", "provider_stream_event", "thinking_level_select", "user_bash",
        "resources_discover", "session_before_switch", "session_before_fork", "session_before_tree", "session_tree", "project_trust",
        "cache_warming_decision", "session_info_changed", "session_compact_failed", "mcp_servers_change");

    /** What the engine does for extensions. */
    public interface App {
        @NonNull File folder(long chatId);

        /** Asks the chat a question; false while one is being answered. */
        boolean send(long chatId, @NonNull String text);

        void stop(long chatId);

        void chatsChanged();
    }

    /** Starts the host. */
    public interface Hosts {
        @NonNull ExtensionHost start(@NonNull ExtensionHost.Listener listener, @NonNull BooleanSupplier cancelled) throws IOException;
    }

    /** A command of an extension. */
    @Keep
    public static final class Command {
        /** Without the slash. */
        @NonNull public final String name;
        @NonNull public final String description;
        /** The extension's file. */
        @NonNull public final String source;
        @NonNull private final Body body;

        private interface Body {
            void run(@NonNull String args, @NonNull BooleanSupplier cancelled) throws IOException;
        }

        private Command(String name, String description, String source, Body body) {
            this.name = name;
            this.description = description;
            this.source = source;
            this.body = body;
        }

        /** Runs it in the chat it was listed for. Off the main thread; it may wait for the user. */
        public void run(@NonNull String args, @NonNull BooleanSupplier cancelled) throws IOException {
            body.run(args, cancelled);
        }
    }

    /** Something that went wrong or is not supported. */
    public static final class Diagnostic {
        /** 0 for none. */
        public final long chatId;
        /** The extension's file, or empty. */
        @NonNull public final String path;
        @NonNull public final String message;

        private Diagnostic(long chatId, String path, String message) {
            this.chatId = chatId;
            this.path = path;
            this.message = message;
        }
    }

    /** What an input came to: the text to ask, or nothing to ask at all. */
    public static final class Input {
        public final boolean handled;
        @NonNull public final String text;
        /** The extensions were hashed and the chat's runner loaded for it: its answer need not again. */
        public final boolean loaded;

        private Input(boolean handled, String text, boolean loaded) {
            this.handled = handled;
            this.text = text;
            this.loaded = loaded;
        }
    }

    private final AssistantChatStore chats;
    private final ExtensionStore store;
    private final ExtensionFiles files;
    private final Hosts hosts;
    private final App app;
    private final long idleMs;
    private final ExtensionUi ui = new ExtensionUi();
    private final Map<Long, ExtensionSession> sessions = new ConcurrentHashMap<>();
    private final List<Diagnostic> diagnostics = new ArrayList<>();
    private final Map<String, String> loadErrors = new ConcurrentHashMap<>();
    /** The command names put in the knowledge's registry, to take out before the next chat's are put there. */
    private final Set<String> registeredCommands = new HashSet<>();
    /** Where {@link #registeredCommands} stand; null before the first. */
    @Nullable private AgentKnowledge registeredIn;
    private final Map<String, JSONObject> providers = Collections.synchronizedMap(new LinkedHashMap<>());
    private final ScheduledExecutorService own = Executors.newSingleThreadScheduledExecutor(run -> {
        Thread thread = new Thread(run, "assistant-extensions");
        thread.setDaemon(true);
        return thread;
    });
    private final Object hostLock = new Object();
    @Nullable private ExtensionHost host;
    /** Which start the newest host was: the end of an older one says nothing of this one's dialogs. */
    private final AtomicInteger starts = new AtomicInteger();
    private final AtomicInteger working = new AtomicInteger();
    @Nullable private ExtensionInstall install;
    @Nullable private ExtensionPackages packages;
    private volatile long usedMs;
    /** Looks for an idle host, only while there is one. Guarded by {@link #hostLock}. */
    @Nullable private ScheduledFuture<?> idle;

    public AssistantExtensions(@NonNull AssistantChatStore chats, @NonNull File home, @NonNull ExtensionStore store,
                               @NonNull Hosts hosts, @NonNull App app, long idleMs) {
        this.chats = chats;
        this.files = new ExtensionFiles(home);
        this.store = store;
        this.hosts = hosts;
        this.app = app;
        this.idleMs = idleMs;
    }

    /** The phone's: in Termux, with what installs node, pi and packages. Reads nothing until asked. */
    @NonNull
    public static AssistantExtensions forApp(@NonNull Context context, @NonNull AssistantChatStore chats, @NonNull App app) {
        Context application = context.getApplicationContext();
        File home = new File(TermuxConstants.TERMUX_HOME_DIR_PATH);
        AssistantBash bash = new AssistantBash(application);
        AssistantExtensions out = new AssistantExtensions(chats, home, ExtensionStore.of(application),
            new NodeExtensionHosts(bash, home, () -> application.getAssets().open("assistant/extension-host/host.mjs")), app, IDLE_MS);
        out.install = new ExtensionInstall(bash, home);
        out.packages = new ExtensionPackages(home, out);
        return out;
    }

    /** Node and pi: their state, and the install, run only when the user asks. Null outside the app. */
    @Nullable
    public ExtensionInstall install() {
        return install;
    }

    /** pi packages in the Assistant's folder. Null outside the app. */
    @Nullable
    public ExtensionPackages packages() {
        return packages;
    }

    @NonNull
    public ExtensionUi ui() {
        return ui;
    }

    // ---- which extensions there are ----

    /** Everything found, and whether it is on. A changed one is switched off here. Off the main thread. */
    @NonNull
    public List<ExtensionInfo> list() {
        verified();
        Map<String, String> enabled = store.enabled();
        Map<String, String> changed = store.changed();
        List<ExtensionInfo> out = new ArrayList<>();
        for (ExtensionInfo info : files.find()) {
            String path = info.path.getPath();
            String error = loadErrors.get(path);
            for (File entry : info.entries) if (error == null) error = loadErrors.get(entry.getPath());
            out.add(info.with(enabled.containsKey(path), changed.containsKey(path), error != null ? error : info.error));
        }
        return out;
    }

    /** Enables what {@link #list} gave, as its files are now: the user's word, never a model's. */
    public void enable(@NonNull File path) throws IOException {
        for (ExtensionInfo info : files.find()) {
            if (!info.path.equals(path)) continue;
            store.enable(path.getPath(), files.hash(info));
            forgetErrors(path.getPath());
            return;
        }
        throw new IOException("There is no extension at " + path);
    }

    public void disable(@NonNull File path) {
        store.disable(path.getPath());
        forgetCommands();
        forgetErrors(path.getPath());
        // With the process goes whatever its code left running.
        closeHost();
    }

    /** Whether any is enabled. Nothing else is looked at while none is. */
    public boolean active() {
        return !store.enabled().isEmpty();
    }

    /** The enabled ones whose files are what they were; the others are switched off. */
    private Map<ExtensionInfo, String> verified() {
        Map<String, String> enabled = store.enabled();
        Map<ExtensionInfo, String> out = new LinkedHashMap<>();
        if (enabled.isEmpty()) return out;
        Set<String> found = new HashSet<>();
        for (ExtensionInfo info : files.find()) {
            String path = info.path.getPath();
            String was = enabled.get(path);
            if (was == null) continue;
            found.add(path);
            String is;
            try {
                is = files.hash(info);
            } catch (IOException e) {
                diagnostic(0, path, "Switched off, its files could not be read: " + e.getMessage());
                is = "";
            }
            if (is.equals(was)) out.put(info, was);
            else switchOff(path);
        }
        for (String path : enabled.keySet()) if (!found.contains(path)) switchOff(path);
        return out;
    }

    /** What was said of its code as it was: of the file or folder, and of each file in it. */
    private void forgetErrors(String path) {
        loadErrors.keySet().removeIf(at -> at.equals(path) || at.startsWith(path + "/"));
    }

    private void switchOff(String path) {
        store.changed(path);
        forgetErrors(path);
        forgetCommands();
        closeHost();
        diagnostic(0, path, "Switched off: its files changed since it was enabled.");
    }

    // ---- the host and the chats in it ----

    private ExtensionHost host(BooleanSupplier cancelled) throws IOException {
        synchronized (hostLock) {
            if (host != null && host.alive()) return host;
            // What an earlier host asked, nobody waits for any more.
            ui.cancelAll();
            int start = starts.incrementAndGet();
            ExtensionHost[] made = new ExtensionHost[1];
            made[0] = hosts.start(new ExtensionHost.Listener() {
                @Override
                public void onMessage(@NonNull JSONObject message) {
                    received(message);
                }

                @Override
                public void onClosed(@NonNull String why) {
                    if (start == starts.get()) ui.cancelAll();
                    Log.i(LOG_TAG, why);
                }
            }, cancelled);
            host = made[0];
            ui.answering(made[0]::send);
            usedMs = System.currentTimeMillis();
            long look = Math.max(20, idleMs / 5);
            if (idle != null) idle.cancel(false);
            idle = own.scheduleWithFixedDelay(this::endIfIdle, look, look, TimeUnit.MILLISECONDS);
            return host;
        }
    }

    private void closeHost() {
        ExtensionHost old;
        synchronized (hostLock) {
            old = host;
            host = null;
            if (idle != null) idle.cancel(false);
            idle = null;
        }
        ui.cancelAll();
        if (old != null) old.close();
    }

    private void endIfIdle() {
        if (host != null && working.get() == 0 && ui.dialogs().isEmpty() && System.currentTimeMillis() - usedMs >= idleMs) closeHost();
    }

    private ExtensionSession session(long chatId) {
        return sessions.computeIfAbsent(chatId, ExtensionSession::new);
    }

    /**
     * Makes sure the chat has its runner: in a live host, with the code enabled now, reading the chat as
     * stored. False when nothing is enabled. An open one is left as it is while its host lives.
     */
    boolean open(ExtensionSession session, BooleanSupplier cancelled) throws IOException {
        synchronized (session) {
            if (session.host != null && session.host.alive()) return true;
            return load(session, cancelled);
        }
    }

    /**
     * As {@link #open}, and looks at the files and the stored chat again: at the start of what the user asked.
     * A fault of any kind is one more way the extensions could not be asked.
     */
    private boolean load(ExtensionSession session, BooleanSupplier cancelled) throws IOException {
        synchronized (session) {
            try {
                return loaded(session, cancelled);
            } catch (RuntimeException e) {
                session.host = null;
                throw new IOException(e.toString(), e);
            }
        }
    }

    private boolean loaded(ExtensionSession session, BooleanSupplier cancelled) throws IOException {
        synchronized (session) {
            Map<ExtensionInfo, String> enabled = verified();
            if (enabled.isEmpty()) {
                if (session.host != null) closeHost();
                session.host = null;
                return false;
            }
            JSONArray paths = new JSONArray();
            String mcp = null;
            StringBuilder code = new StringBuilder();
            for (Map.Entry<ExtensionInfo, String> entry : enabled.entrySet()) {
                code.append(entry.getValue());
                if (entry.getKey().kind == ExtensionInfo.Kind.MCP) mcp = entry.getKey().path.getPath();
                for (File file : entry.getKey().entries) paths.put(file.getPath());
            }
            String mark = Integer.toHexString(code.toString().hashCode());
            ExtensionHost host = host(cancelled);
            AssistantChat chat = chats.chat(session.chatId);
            String title = chat == null ? "" : chat.title;
            File folder = app.folder(session.chatId);
            // A command starts where the chat works.
            //noinspection ResultOfMethodCallIgnored
            folder.mkdirs();
            JSONObject params = object("chat", session.chatId, "cwd", folder.getPath(),
                "header", PiSession.header(session.chatId, folder, chat == null ? 0 : chat.createdMs),
                "entries", PiSession.entries(before(session, chats.messages(session.chatId)), chats.agentSteps(session.chatId),
                    chats.extensionEntries(session.chatId), title));
            if (session.host == host && host.alive() && session.code.equals(mark)) {
                request(session, "sync", params, new ExtensionHost.Waiting().limit(OPEN_MS).until(cancelled));
                return true;
            }
            PiMessages.put(params, "paths", paths);
            PiMessages.put(params, "mcp", mcp);
            PiMessages.put(params, "state", object("sessionName", title, "activeTools", new JSONArray(), "idle", true));
            // A choice of tools is the choice of the code that made it.
            if (!session.code.equals(mark)) session.chosen = null;
            session.host = host;
            session.code = mark;
            session.tools = new JSONArray();
            session.commands = new JSONArray();
            session.events = Collections.emptySet();
            try {
                JSONObject result = request(session, "open", params, new ExtensionHost.Waiting().limit(OPEN_MS).until(cancelled)
                    .pausedWhile(() -> ui.waits(session.chatId)));
                JSONArray errors = result.optJSONArray("errors");
                for (Map.Entry<ExtensionInfo, String> entry : enabled.entrySet()) {
                    loadErrors.remove(entry.getKey().path.getPath());
                    for (File file : entry.getKey().entries) loadErrors.remove(file.getPath());
                }
                for (int i = 0; errors != null && i < errors.length(); i++) {
                    JSONObject error = errors.optJSONObject(i);
                    if (error == null) continue;
                    loadErrors.put(error.optString("path"), error.optString("error"));
                    diagnostic(session.chatId, error.optString("path"), error.optString("error"));
                }
            } catch (IOException e) {
                session.host = null;
                throw e;
            }
            return true;
        }
    }

    @NonNull
    JSONObject request(ExtensionSession session, String method, JSONObject params, ExtensionHost.Waiting waiting) throws IOException {
        ExtensionHost host = session.host;
        if (host == null) throw new IOException("No extensions are open for this chat.");
        working.incrementAndGet();
        try {
            return host.request(method, params, waiting);
        } catch (RuntimeException e) {
            throw new IOException(e.toString(), e);
        } finally {
            working.decrementAndGet();
            usedMs = System.currentTimeMillis();
        }
    }

    /** One event the app waits for. {@code state}: what changed of what extensions read without waiting, or null. */
    @NonNull
    JSONObject event(ExtensionSession session, JSONObject event, @Nullable JSONObject state, long ms, BooleanSupplier cancelled)
        throws IOException {
        return request(session, "event", object("chat", session.chatId, "event", event, "state", state), new ExtensionHost.Waiting().limit(ms)
            .until(cancelled).pausedWhile(() -> ui.waits(session.chatId)));
    }

    // ---- what the engine asks ----

    /**
     * What becomes of a question as it is sent: a {@code /name} of an extension's is run, as pi runs it, and
     * anything else is told to the {@code input} event. Failing, the question goes as typed.
     * {@code knowledge}: the registry of commands, where the user's template of a name wins; null for none.
     * {@code questionId}: the stored question, which the session does not hold yet; 0 for one steered in.
     * {@code midAnswer}: it was steered into an answer, whose open runner is asked as it is.
     */
    @NonNull
    public Input input(long chatId, @NonNull String text, @Nullable AgentKnowledge knowledge, @NonNull File folder,
                       long questionId, boolean midAnswer, @NonNull BooleanSupplier cancelled) {
        Input as = new Input(false, text, false);
        if (!active()) return as;
        ExtensionSession session = session(chatId);
        boolean sent = session.sent.remove(text);
        if (!sent) session.ownTurns.set(0);
        session.before = questionId;
        try {
            if (!(midAnswer ? open(session, cancelled) : load(session, cancelled))) return as;
            as = new Input(false, text, true);
            // pi runs no command for what an extension sends.
            if (!sent && ran(session, text, knowledge, folder, cancelled)) return new Input(true, text, true);
            if (!session.listens("input")) return as;
            JSONObject result = event(session, object("type", "input", "text", text, "source", sent ? "extension" : "interactive",
                    "streamingBehavior", midAnswer ? "steer" : null), object("idle", !midAnswer), HOOK_MS, cancelled);
            String action = result.optString("action");
            if ("handled".equals(action)) return new Input(true, text, true);
            if (!"transform".equals(action)) return as;
            String made = result.optString("text", text);
            return fits(chatId, "The rewritten question", made) ? new Input(false, made, true) : as;
        } catch (IOException e) {
            diagnostic(chatId, "", "input: " + e.getMessage());
            return as;
        } finally {
            session.before = 0;
        }
    }

    /** Runs {@code text} if it is a command of an enabled extension; false when it is none, or the user's template is. */
    private boolean ran(ExtensionSession session, String text, @Nullable AgentKnowledge knowledge, File folder,
                        BooleanSupplier cancelled) {
        if (!text.startsWith("/")) return false;
        int end = 1;
        while (end < text.length() && !Character.isWhitespace(text.charAt(end))) end++;
        String name = text.substring(1, end);
        JSONObject command = null;
        Map<String, AgentCommand> offered = new HashMap<>();
        JSONArray commands = session.commands;
        for (int i = 0; i < commands.length(); i++) {
            JSONObject each = commands.optJSONObject(i);
            // Words are left as they are: the command is run, not expanded.
            offered.put(each.optString("name"), new AgentCommand(each.optString("name"), each.optString("description"),
                each.optString("path"), null, args -> null));
            if (command == null && name.equals(each.optString("name"))) command = each;
        }
        AgentCommand meant = knowledge == null ? null : register(knowledge, offered, name, folder);
        if (command == null) return false;
        if (meant != null && meant != offered.get(name)) {
            diagnostic(session.chatId, command.optString("path"),
                "The command /" + name + " of an extension was not run: your template of that name comes first.");
            return false;
        }
        try {
            run(session, name, text.substring(end).trim(), cancelled);
        } catch (IOException e) {
            diagnostic(session.chatId, command.optString("path"), "/" + name + ": " + e.getMessage());
        }
        return true;
    }

    /** The registry forgets them: one of an extension that is off would hide a template of the same name. */
    private synchronized void forgetCommands() {
        AgentKnowledge held = registeredIn;
        if (held != null) for (String old : registeredCommands) held.remove(old);
        registeredCommands.clear();
    }

    /** Has the registry hold the chat's commands, and says which command {@code name} means there. */
    @Nullable
    private synchronized AgentCommand register(AgentKnowledge knowledge, Map<String, AgentCommand> offered, String name, File folder) {
        forgetCommands();
        registeredIn = knowledge;
        for (AgentCommand command : offered.values()) knowledge.add(command);
        registeredCommands.addAll(offered.keySet());
        return knowledge.find(name, folder);
    }

    private void run(ExtensionSession session, String name, String args, BooleanSupplier cancelled) throws IOException {
        request(session, "command", object("chat", session.chatId, "name", name, "args", args,
                "state", object("idle", session.answerId == 0)),
            new ExtensionHost.Waiting().until(cancelled).pausedWhile(() -> ui.waits(session.chatId)));
    }

    /** A question was dealt with and no answer comes: what was to follow one is asked now, unless the user stopped it. */
    public void handled(long chatId, boolean stopped) {
        ExtensionSession session = sessions.get(chatId);
        // In line behind what the handler itself asked, which found the chat busy and waits here.
        if (session != null) own.execute(() -> follow(session, stopped));
    }

    /**
     * The hooks of one answer; null when nothing is enabled or the host cannot be run. In the second
     * case the answer's calls are not run unchecked: it gets hooks that refuse every one.
     * {@code loaded}: {@link #input} has just hashed and loaded for this answer's question.
     */
    @Nullable
    public ExtensionAnswer answer(long chatId, long messageId, @NonNull ExtensionAnswer.About about, boolean loaded,
                                  @NonNull BooleanSupplier cancelled) {
        if (!active()) return null;
        ExtensionSession session = session(chatId);
        boolean unseen = false;
        try {
            ExtensionHost heard = loaded ? session.host : null;
            if (!(loaded ? open(session, cancelled) : load(session, cancelled))) return null;
            // The runner that heard the question was loaded without it; a new one reads it from the store.
            unseen = heard != null && heard == session.host;
        } catch (IOException e) {
            diagnostic(chatId, "", "The extensions could not be started: " + e.getMessage());
            session.host = null;
        }
        return new ExtensionAnswer(this, session, about, messageId, unseen, cancelled);
    }

    private static List<AssistantMessage> before(ExtensionSession session, List<AssistantMessage> messages) {
        long before = session.before;
        if (before == 0) return messages;
        List<AssistantMessage> out = new ArrayList<>(messages);
        out.removeIf(message -> message.id >= before);
        return out;
    }

    /** What waited for the next answer goes with this one. */
    void pending(ExtensionSession session) {
        for (AssistantChatStore.ExtensionEntry row : chats.extensionEntries(session.chatId)) {
            try {
                JSONObject json = new JSONObject(row.json);
                if (!"pending".equals(json.optString("kind"))) continue;
                JSONObject message = json.getJSONObject("message");
                // Past the most that may wait, it stays for the answer after.
                if (session.injected.size() >= QUEUED_MOST) continue;
                session.injected.add(ExtensionAnswer.injected(message.optString("customType"), message.optString("content"),
                    message.optBoolean("display"), message.opt("details")));
                chats.deleteExtensionEntry(row.id);
            } catch (JSONException e) {
                chats.deleteExtensionEntry(row.id);
            }
        }
    }

    /** An answer ended: what was to follow it is asked. */
    void ended(ExtensionSession session, boolean aborted) {
        follow(session, aborted);
    }

    private void follow(ExtensionSession session, boolean aborted) {
        if (aborted) session.followUps.clear();
        String next = session.followUps.poll();
        // After the engine has let the answer go.
        if (next != null) own.schedule(() -> ask(session, next), 50, TimeUnit.MILLISECONDS);
    }

    /** Puts {@code each} in line, unless the line is full. */
    <T> void queue(ExtensionSession session, java.util.Queue<T> line, T each) {
        if (line.size() < QUEUED_MOST) line.add(each);
        else diagnostic(session.chatId, "", "Extensions queued more than " + QUEUED_MOST + " messages; the rest were left out.");
    }

    /** Whether {@code text} is small enough to be kept; if not, that is said. */
    boolean fits(long chatId, String what, String text) {
        if (text.length() <= KEPT_CHARS) return true;
        diagnostic(chatId, "", what + " was too large and was refused (over " + KEPT_CHARS / 1024 + " KB).");
        return false;
    }

    private void ask(ExtensionSession session, String text) {
        if (session.ownTurns.get() >= OWN_TURNS_MOST) {
            diagnostic(session.chatId, "", "Extensions asked " + OWN_TURNS_MOST + " questions in a row; no more until the user asks one.");
            return;
        }
        session.ownTurns.incrementAndGet();
        session.sent.add(text);
        if (!app.send(session.chatId, text)) queue(session, session.followUps, text);
    }

    /** The user pressed Stop. */
    public void stopped(long chatId) {
        own.execute(() -> {
            ExtensionSession session = sessions.get(chatId);
            if (session != null) {
                session.followUps.clear();
                session.injected.clear();
            }
            ui.cancel(chatId, false);
        });
    }

    public void chatDeleted(long chatId) {
        own.execute(() -> {
            ui.cancel(chatId, true);
            ExtensionSession session = sessions.remove(chatId);
            ExtensionHost open = session == null ? null : session.host;
            if (open != null) open.note("close", object("chat", chatId, "reason", "quit"));
        });
    }

    public void allChatsDeleted() {
        own.execute(() -> {
            sessions.clear();
            closeHost();
        });
    }

    // ---- commands ----

    /** The commands the enabled extensions offer in the chat. Off the main thread; it starts the host. */
    @NonNull
    public List<Command> commands(long chatId) throws IOException {
        List<Command> out = new ArrayList<>();
        if (!active()) return out;
        ExtensionSession session = session(chatId);
        if (!load(session, () -> false)) return out;
        JSONArray commands = session.commands;
        for (int i = 0; i < commands.length(); i++) {
            JSONObject command = commands.optJSONObject(i);
            String name = command.optString("name");
            out.add(new Command(name, command.optString("description"), command.optString("path"), (args, cancelled) -> {
                if (!load(session, cancelled)) throw new IOException("No extension is enabled.");
                AssistantExtensions.this.run(session, name, args, cancelled);
            }));
        }
        return out;
    }

    // ---- what the host says unasked (its reading thread: nothing slow here) ----

    private void received(JSONObject message) {
        long chatId = message.optLong("chat");
        switch (message.optString("type")) {
            case "ui":
            case "ui_cancel":
                ui.receive(message);
                return;
            case "diagnostic":
                diagnostic(chatId, message.optString("path"), message.optString("message"));
                return;
            case "registry": {
                ExtensionSession session = sessions.get(chatId);
                if (session != null) registered(session, message);
                return;
            }
            case "action": {
                ExtensionSession session = sessions.get(chatId);
                if (session != null) act(session, message);
                return;
            }
            default:
        }
    }

    private void registered(ExtensionSession session, JSONObject message) {
        JSONArray tools = message.optJSONArray("tools");
        JSONArray commands = message.optJSONArray("commands");
        JSONArray events = message.optJSONArray("events");
        Set<String> names = new HashSet<>();
        for (int i = 0; events != null && i < events.length(); i++) {
            String event = events.optString(i);
            if (NEVER_SENT.contains(event) && !session.events.contains(event)) {
                diagnostic(session.chatId, "", "An extension listens to " + event + ", which is never sent here.");
            }
            names.add(event);
        }
        session.events = names;
        session.commands = objects(commands);
        session.tools = objects(tools);
    }

    /** The objects of {@code said}: anything else in it is no tool and no command. */
    private static JSONArray objects(@Nullable JSONArray said) {
        JSONArray out = new JSONArray();
        for (int i = 0; said != null && i < said.length() && out.length() < QUEUED_MOST * 2; i++) {
            JSONObject each = said.optJSONObject(i);
            if (each != null) out.put(each);
        }
        return out;
    }

    private void act(ExtensionSession session, JSONObject action) {
        boolean answering = session.answerId != 0;
        switch (action.optString("action")) {
            case "append_entry":
                JSONObject entry = action.optJSONObject("entry");
                if (entry != null) keep(session.chatId, anchor(session), object("kind", "entry", "entry", entry).toString());
                return;
            case "send_message": {
                JSONObject message = action.optJSONObject("message");
                if (message == null) return;
                JSONObject injected = ExtensionAnswer.injected(message.optString("customType"), message.optString("content"),
                    message.optBoolean("display"), message.opt("details"));
                if (!fits(session.chatId, "A message of an extension's", injected.toString())) return;
                if (answering && !"nextTurn".equals(action.optString("deliverAs"))) {
                    queue(session, session.injected, injected);
                } else if (!answering && action.optBoolean("triggerTurn")) {
                    // The engine answers questions only: it is asked as one.
                    String text = message.optString("content");
                    own.execute(() -> ask(session, text));
                } else {
                    keep(session.chatId, anchor(session), object("kind", "pending", "message", message).toString());
                }
                return;
            }
            case "send_user_message": {
                String text = action.optString("text");
                if (text.trim().isEmpty() || !fits(session.chatId, "A question of an extension's", text)) return;
                if (!answering) own.execute(() -> ask(session, text));
                else if ("followUp".equals(action.optString("deliverAs"))) queue(session, session.followUps, text);
                else queue(session, session.injected, ExtensionAnswer.injected("", text, true, null));
                return;
            }
            case "set_session_name":
                chats.renameChat(session.chatId, action.optString("name"));
                app.chatsChanged();
                return;
            case "set_active_tools": {
                JSONArray names = action.optJSONArray("names");
                Set<String> chosen = new HashSet<>();
                for (int i = 0; names != null && i < names.length(); i++) chosen.add(names.optString(i));
                session.chosen = chosen;
                return;
            }
            case "abort":
                own.execute(() -> app.stop(session.chatId));
                return;
            case "compact":
                session.compact.set(true);
                return;
            case "register_provider":
                JSONObject config = action.optJSONObject("config");
                String name = action.optString("name");
                if (providers.size() >= QUEUED_MOST && !providers.containsKey(name)) return;
                if (config != null && !fits(session.chatId, "A declared provider", config.toString())) return;
                providers.put(name, config == null ? new JSONObject() : config);
                diagnostic(session.chatId, "", "The provider " + name + " was declared; the Assistant does not use it.");
                return;
            case "unregister_provider":
                providers.remove(action.optString("name"));
                return;
            default:
        }
    }

    private long anchor(ExtensionSession session) {
        if (session.answerId != 0) return session.answerId;
        List<AssistantMessage> messages = before(session, chats.messages(session.chatId));
        return messages.isEmpty() ? 0 : messages.get(messages.size() - 1).id;
    }

    void keep(long chatId, long messageId, String json) {
        if (fits(chatId, "What an extension kept", json)) chats.appendExtensionEntry(chatId, messageId, json);
    }

    @Nullable
    String title(long chatId) {
        AssistantChat chat = chats.chat(chatId);
        return chat == null ? null : chat.title;
    }

    /** Providers extensions declared, by name, without keys or headers. Kept as data; no request uses them. */
    @NonNull
    public Map<String, JSONObject> declaredProviders() {
        synchronized (providers) {
            return new HashMap<>(providers);
        }
    }

    void diagnostic(long chatId, @NonNull String path, @NonNull String message) {
        path = path.length() > DIAGNOSTIC_CHARS ? path.substring(0, DIAGNOSTIC_CHARS) + " …" : path;
        message = message.length() > DIAGNOSTIC_CHARS ? message.substring(0, DIAGNOSTIC_CHARS) + " …" : message;
        synchronized (diagnostics) {
            for (Diagnostic each : diagnostics) if (each.chatId == chatId && each.path.equals(path) && each.message.equals(message)) return;
            diagnostics.add(new Diagnostic(chatId, path, message));
            if (diagnostics.size() > DIAGNOSTICS_KEPT) diagnostics.remove(0);
        }
    }

    /** The newest, oldest first. */
    @NonNull
    public List<Diagnostic> diagnostics() {
        synchronized (diagnostics) {
            return new ArrayList<>(diagnostics);
        }
    }

    /** Ends the host and the idle watch. */
    public void close() {
        closeHost();
        own.shutdown();
    }
}
