package com.termux.app.assistant;

import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.AgentAnswers;
import com.termux.ai.TaiRemoteSettings;
import com.termux.app.assistant.agent.AgentCompaction;
import com.termux.app.assistant.agent.AgentPrompt;
import com.termux.app.assistant.agent.ApprovalMode;
import com.termux.app.assistant.agent.AgentWindow;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.agent.knowledge.AgentKnowledge;
import com.termux.app.assistant.agent.knowledge.AgentMemory;
import com.termux.app.assistant.agent.knowledge.ProjectTrust;
import com.termux.app.assistant.agent.tools.PlanTool;
import com.termux.app.assistant.agent.tools.RememberTool;
import com.termux.app.assistant.agent.tools.AskTool;
import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.app.assistant.agent.tools.EditTool;
import com.termux.app.assistant.agent.tools.FindTool;
import com.termux.app.assistant.agent.tools.GrepTool;
import com.termux.app.assistant.agent.tools.LsTool;
import com.termux.app.assistant.agent.tools.ReadTool;
import com.termux.app.assistant.agent.tools.ScreenCommands;
import com.termux.app.assistant.agent.tools.SavedOutput;
import com.termux.app.assistant.agent.tools.ToolSearchTool;
import com.termux.app.assistant.agent.tools.WriteTool;
import com.termux.app.assistant.phone.PhoneSettings;
import com.termux.app.settings.LauncherSettings;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * What an agent's answers are made with on this phone (ADR 0078): the tools, where each chat works,
 * the prompt and the mode. The engine asks it for each answer, so a changed setting holds from the
 * next question on.
 */
final class AssistantAgent {
    /**
     * No answer is meant to reach this: a job takes the steps it takes. It is a fuse for a model that
     * goes round and round on the user's own key while nobody looks; past it the answer says where it
     * stands, and the user's next message goes on from there.
     */
    static final int MAX_STEPS = 400;

    @NonNull final ToolRegistry tools;
    /** What the long outputs of all chats take at most, and how long one is kept. */
    private static final long OUTPUTS_MOST_BYTES = 100L * 1024 * 1024;
    private static final long OUTPUTS_KEPT_MS = TimeUnit.DAYS.toMillis(7);

    @NonNull final File home;
    @NonNull private final Supplier<ApprovalMode> mode;
    /** The user's own opening of the prompt; null or blank for the app's. */
    @NonNull private final Supplier<String> ownPrompt;
    /** What the app knows of the place, for a chat's folder and the served model. */
    @NonNull private final PlaceSource place;
    @NonNull private final Function<String, Integer> window;
    /** How a long chat is summed up; pi's own until the user says otherwise. */
    @NonNull private Supplier<AgentCompaction.Settings> compaction = () -> AgentCompaction.Settings.DEFAULT;
    /** What the user set for the model, as a request carries it. */
    @NonNull private Supplier<Map<String, Object>> options = java.util.Collections::emptyMap;
    @NonNull private BooleanSupplier moods = () -> true;
    /** Whether the served model takes images now. */
    @NonNull private BooleanSupplier sees = () -> false;
    /** The deferred tools each chat has brought in; gone with the process, found again in a step. */
    private final Map<Long, Set<String>> activated = new ConcurrentHashMap<>();
    /** What the prompt says besides the place, told whether the chat is in the sandbox: where the guide lies and how the launcher is driven. Null for nothing. */
    @Nullable private Function<Boolean, String> docs;
    /** Done before each answer, off the main thread: what the tools count on being there. */
    @Nullable private Runnable prepare;
    /** Skills, instructions, templates and memory; null for an agent with none of them. */
    @Nullable private AgentKnowledge knowledge;
    @Nullable private AssistantSandbox sandbox;
    @Nullable private ToolRegistry sandboxTools;
    /** Where each chat's memory is kept as its first answer had it. */
    @Nullable private AssistantChatStore chats;

    interface PlaceSource {
        @NonNull AgentPrompt.Place place(@NonNull File chatFolder, @Nullable String model);
    }

    AssistantAgent(@NonNull ToolRegistry tools, @NonNull File home,
                   @NonNull Supplier<ApprovalMode> mode, @NonNull Supplier<String> ownPrompt, @NonNull PlaceSource place,
                   @NonNull Function<String, Integer> window) {
        this.tools = tools;
        this.home = home;
        this.mode = mode;
        this.ownPrompt = ownPrompt;
        this.place = place;
        this.window = window;
    }

    /** The agent of this phone: the plain tools, in Termux. */
    @NonNull
    static AssistantAgent forApp(@NonNull Context app, @NonNull Supplier<SettingsRegistry> registry,
                                 @NonNull AssistantCards cards, @Nullable AssistantTerminal terminal) {
        BooleanSupplier sees = new TaiRemoteSettings(app)::understandsImages;
        ToolRegistry tools = new ToolRegistry().add(new ReadTool(sees)).add(new BashTool(new AssistantBash(app), terminal == null ? null : terminal.screen()))
            .add(new EditTool()).add(new WriteTool()).add(new GrepTool()).add(new LsTool()).add(new FindTool())
            .add(new AssistantLauncherTool(registry, LauncherSettings::applier, cards));
        File home = new File(TermuxConstants.TERMUX_HOME_DIR_PATH);
        AssistantChatStore chats = AssistantChatStore.getInstance(app);
        AgentKnowledge knowledge = new AgentKnowledge(home, new ProjectTrust(chats), new AgentMemory(home, chats::memoryOn));
        tools.add(new RememberTool(knowledge.memory()));
        tools.add(new PlanTool());
        tools.add(new AskTool(context -> {
            AssistantAgentTurn turn = AssistantAgentTurn.live(context.chatId);
            return turn == null ? null : turn.choice();
        }));
        // What runs beside a chat's commands or on the phone would reach around the sandbox.
        ToolRegistry inSandbox = tools.view(java.util.Collections.emptyList(), name -> true);
        inSandbox.add(new ToolSearchTool(inSandbox));
        tools.add(new ToolSearchTool(tools));
        if (terminal != null) AssistantTerminalTools.addTo(tools, terminal);
        PhoneSettings phone = new PhoneSettings(app);
        ScreenCommands.allowedBy(phone::isOn);
        tools.add(AssistantPhone.getInstance(app).control.tool(app, sees));
        tools.add(AssistantWeb.getInstance(app).tool(sees));
        File guide = AssistantGuideFiles.folder(home);
        String appName = AgentAnswers.appName(app);
        String system = "Android " + Build.VERSION.RELEASE + ", " + (Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "");
        AssistantAgentSettings settings = new AssistantAgentSettings(app);
        Function<String, Integer> known = windows(app);
        return new AssistantAgent(tools, home,
            settings::mode, settings::instructions,
            (folder, model) -> new AgentPrompt.Place(appName, system, new File(AssistantBash.shell()).getName(),
                TermuxConstants.TERMUX_PREFIX_DIR_PATH, TermuxConstants.TERMUX_HOME_DIR_PATH, folder.getPath(),
                new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date()), model),
            model -> settings.window() > 0 ? Integer.valueOf(settings.window()) : known.apply(model))
            .asking(settings::compaction, settings::options).feeling(settings::moods).seeing(sees).knowing(knowledge, chats)
            .sandboxed(new AssistantSandbox(app), inSandbox)
            .with(boxed -> docs(guide, boxed), () -> AssistantGuideFiles.keep(app));
    }

    /** The windows of the models the app knows, read from its list when the first answer needs one. */
    @NonNull
    private static Function<String, Integer> windows(@NonNull Context app) {
        AgentWindow[] read = new AgentWindow[1];
        return model -> {
            synchronized (read) {
                if (read[0] == null) {
                    String json = "";
                    try (java.io.InputStream in = app.getAssets().open("assistant/model-windows.json")) {
                        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                        byte[] buffer = new byte[16 * 1024];
                        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                        json = new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
                    } catch (java.io.IOException e) {
                        // Without the list every model is one the app does not know.
                    }
                    read[0] = AgentWindow.parse(json);
                }
                return read[0].of(model);
            }
        };
    }

    /** What the prompt says of the launcher itself; as pi tells where its own documentation lies. */
    @NonNull
    static String docs(@NonNull File guide, boolean sandbox) {
        return "<launcher>\n"
            + "The launcher's user guide, one file a topic (read it when the user asks about the launcher itself or how to do "
            + "something in it, and before you drive it): " + guide.getPath() + "\n"
            + "- Its settings: the launcher tool. Search first, then set.\n"
            + (sandbox ? "" : "- Apps, more terminals of your own by name (a server, a build beside other work), notifications, the clipboard "
            + "and the rest: the launcherctl command in bash (launcherctl --help).\n")
            + "- When you tell the user how to do something, name keys, buttons and menus as the guide does.\n"
            + "</launcher>";
    }

    /** {@code docs}: what the prompt says of the guide. {@code prepare}: run before each answer. */
    @NonNull
    AssistantAgent with(@Nullable Function<Boolean, String> docs, @Nullable Runnable prepare) {
        this.docs = docs;
        this.prepare = prepare;
        return this;
    }

    /** {@code tools}: what a chat in the sandbox has. */
    @NonNull
    AssistantAgent sandboxed(@NonNull AssistantSandbox sandbox, @NonNull ToolRegistry tools) {
        this.sandbox = sandbox;
        this.sandboxTools = tools;
        return this;
    }

    /** Whether the chat's commands run in the sandbox. Reads the disk. */
    boolean inSandbox(long chatId) {
        return sandbox != null && chats != null && chats.inSandbox(chatId);
    }

    /** The tools of a chat, in the sandbox or not. */
    @NonNull
    ToolRegistry tools(boolean inSandbox) {
        return inSandbox && sandboxTools != null ? sandboxTools : tools;
    }

    /** {@code context}, of the chat, in the sandbox. */
    @NonNull
    ToolContext intoSandbox(@NonNull ToolContext context, @Nullable File project) {
        AssistantSandbox sandbox = this.sandbox;
        return sandbox == null ? context : context.within(sandbox.forChat(context.ownDir, context.outputDir, project));
    }

    /** {@code compaction}: how a long chat is summed up. {@code options}: what a request carries of the user's. */
    @NonNull
    AssistantAgent asking(@NonNull Supplier<AgentCompaction.Settings> compaction, @NonNull Supplier<Map<String, Object>> options) {
        this.compaction = compaction;
        this.options = options;
        return this;
    }

    /** {@code chats}: where each chat keeps the memory it started with. */
    @NonNull
    AssistantAgent knowing(@NonNull AgentKnowledge knowledge, @NonNull AssistantChatStore chats) {
        this.knowledge = knowledge;
        this.chats = chats;
        return this;
    }

    @Nullable
    AgentKnowledge knowledge() {
        return knowledge;
    }

    /** {@code moods}: whether the face wears the model's mood. */
    @NonNull
    AssistantAgent feeling(@NonNull BooleanSupplier moods) {
        this.moods = moods;
        return this;
    }

    /** {@code sees}: whether the served model takes images. */
    @NonNull
    AssistantAgent seeing(@NonNull BooleanSupplier sees) {
        this.sees = sees;
        return this;
    }

    boolean takesImages() {
        return sees.getAsBoolean();
    }

    /** What asks an online model for its mood; null when the user wants none. */
    @Nullable
    String moods() {
        return moods.getAsBoolean() ? AgentAnswers.MOODS : null;
    }

    @NonNull
    AgentCompaction.Settings compaction() {
        return compaction.get();
    }

    @NonNull
    Map<String, Object> options() {
        return options.get();
    }

    /** Two chats may begin at once, and it writes files. */
    synchronized void prepare() {
        Runnable run = prepare;
        if (run != null) run.run();
    }


    @NonNull
    ApprovalMode mode() {
        return mode.get();
    }

    int window(@NonNull String modelId) {
        return window.apply(modelId);
    }

    /** Where the chats' own folders are, in home. */
    static final String CHATS = ".assistant/chats";

    /** The chat's own folder, under the Assistant's hidden one in home; made by the first tool that needs it. */
    @NonNull
    File folder(long chatId) {
        return folder(home, chatId);
    }

    @NonNull
    static File folder(@NonNull File home, long chatId) {
        return new File(home, CHATS + "/" + chatId);
    }

    /** The file {@code path} names to the tools of the chat, which works in {@code project} or, for null, in its own folder. */
    @NonNull
    File leads(long chatId, @Nullable String project, boolean boxed, @NonNull String path) {
        ToolContext context = new ToolContext(chatId, 0L, folder(chatId), outputs(chatId), home, () -> false, piece -> { }, java.util.Collections.emptySet());
        if (project != null) context = context.startingIn(new File(project));
        if (boxed) context = intoSandbox(context, project == null ? null : new File(project));
        return context.resolve(path);
    }

    /** Where the whole of an output too long for the model is kept. The app's own to clear, unlike {@link #folder}. */
    @NonNull
    File outputs(long chatId) {
        return new File(home, ".assistant/output/" + chatId);
    }

    /**
     * Lets the oldest of those outputs go, unless the user keeps everything ({@link AssistantChatStore#keepDays}).
     * {@code working}: the chats at work, by id, which keep theirs. Off the main thread.
     */
    void trimOutputs(@NonNull Predicate<Long> working, long nowMs) {
        if (chats == null || chats.keepDays() == 0) return;
        SavedOutput.trim(new File(home, ".assistant/output"), OUTPUTS_MOST_BYTES, nowMs - OUTPUTS_KEPT_MS, name -> {
            try {
                return working.test(Long.parseLong(name));
            } catch (NumberFormatException e) {
                return false;
            }
        });
    }

    @NonNull
    Set<String> activated(long chatId) {
        return activated.computeIfAbsent(chatId, id -> ConcurrentHashMap.newKeySet());
    }

    /** The folder the chat works in, whose project's skills, instructions and templates it is given. */
    @NonNull
    File workingFolder(long chatId) {
        String project = chats == null ? null : chats.folder(chatId);
        return project == null ? folder(chatId) : new File(project);
    }

    /** A chat's first answer begins: the memory as it is now is the chat's for good. */
    void keepMemory(long chatId) {
        AgentKnowledge knowledge = this.knowledge;
        if (knowledge != null && chats != null && knowledge.memory().on() && chats.chatMemory(chatId) == null) {
            chats.keepChatMemory(chatId, knowledge.memory().prompt());
        }
    }

    /** What the model is to be given for a command the user typed; null for an ordinary question. */
    @Nullable
    String expand(long chatId, @NonNull String text) {
        return knowledge == null ? null : knowledge.expand(text, workingFolder(chatId));
    }

    /**
     * Reads the disk: never on the main thread. An answer asks once, so all its requests have the same prompt.
     * {@code project}: the folder of the user's the chat works in, or null for its own.
     */
    @NonNull
    String system(long chatId, @Nullable String model, @Nullable String more, @Nullable String project) {
        Function<Boolean, String> docs = this.docs;
        boolean boxed = inSandbox(chatId);
        List<String> parts = new ArrayList<>();
        if (docs != null) parts.add(docs.apply(boxed));
        if (project != null) {
            parts.add("<project>\nThe folder this chat works in is the user's own project: what is in it is theirs. What you make "
                + "for yourself and is no part of it goes in " + folder(chatId) + ".\n</project>");
        }
        File works = project != null ? new File(project) : folder(chatId);
        AgentKnowledge knowledge = this.knowledge;
        if (knowledge != null) {
            if (knowledge.memory().on()) {
                String kept = chats == null ? null : chats.chatMemory(chatId);
                parts.add(kept != null ? kept : knowledge.memory().prompt());
            }
            parts.add(knowledge.prompt(works));
        }
        parts.add(more);
        parts.removeIf(part -> part == null || part.isEmpty());
        AgentPrompt.Place where = place.place(works, model);
        return AgentPrompt.build(ownPrompt.get(), boxed ? where.inSandbox() : where,
            parts.isEmpty() ? null : String.join("\n\n", parts));
    }

    void chatDeleted(long chatId) {
        activated.remove(chatId);
        // Only when nothing was made in it: what it holds is the user's.
        //noinspection ResultOfMethodCallIgnored
        folder(chatId).delete();
        SavedOutput.clear(outputs(chatId));
    }
}
