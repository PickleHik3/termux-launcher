package com.termux.app.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentPrompt;
import com.termux.app.assistant.agent.ApprovalMode;
import com.termux.app.assistant.agent.AgentWindow;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.app.assistant.agent.tools.EditTool;
import com.termux.app.assistant.agent.tools.GrepTool;
import com.termux.app.assistant.agent.tools.LsTool;
import com.termux.app.assistant.agent.tools.ReadTool;
import com.termux.app.assistant.agent.tools.ToolSearchTool;
import com.termux.app.assistant.agent.tools.WriteTool;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * What an agent's answers are made with on this phone (ADR 0077): the tools, where each chat works,
 * the prompt and the mode. The engine asks it for each answer, so a changed setting holds from the
 * next question on.
 */
final class AssistantAgent {
    /** The most steps of one answer before it says where it stands. */
    static final int MAX_STEPS = 60;

    @NonNull final ToolRegistry tools;
    @NonNull final File home;
    /** Whether agent answers are on at all. */
    @NonNull private final BooleanSupplier enabled;
    @NonNull private final Supplier<ApprovalMode> mode;
    /** The user's own opening of the prompt; null or blank for the app's. */
    @NonNull private final Supplier<String> ownPrompt;
    /** What the app knows of the place, for a chat's folder and the served model. */
    @NonNull private final PlaceSource place;
    @NonNull private final Function<String, Integer> window;
    /** The deferred tools each chat has brought in; gone with the process, found again in a step. */
    private final Map<Long, Set<String>> activated = new ConcurrentHashMap<>();

    interface PlaceSource {
        @NonNull AgentPrompt.Place place(@NonNull File chatFolder, @Nullable String model);
    }

    AssistantAgent(@NonNull ToolRegistry tools, @NonNull File home, @NonNull BooleanSupplier enabled,
                   @NonNull Supplier<ApprovalMode> mode, @NonNull Supplier<String> ownPrompt, @NonNull PlaceSource place,
                   @NonNull Function<String, Integer> window) {
        this.tools = tools;
        this.home = home;
        this.enabled = enabled;
        this.mode = mode;
        this.ownPrompt = ownPrompt;
        this.place = place;
        this.window = window;
    }

    /** The preference that turns agent answers on, in the page's preferences, while they are being built. */
    static final String KEY_ENABLED = "agent";

    /** The agent of this phone: the plain tools, in Termux. */
    @NonNull
    static AssistantAgent forApp(@NonNull Context app) {
        ToolRegistry tools = new ToolRegistry().add(new ReadTool()).add(new BashTool(new AssistantBash(app)))
            .add(new EditTool()).add(new WriteTool()).add(new GrepTool()).add(new LsTool());
        tools.add(new ToolSearchTool(tools));
        SharedPreferences prefs = app.getSharedPreferences(AssistantPageController.PREFS, Context.MODE_PRIVATE);
        String appName = String.valueOf(app.getApplicationInfo().loadLabel(app.getPackageManager()));
        String system = "Android " + Build.VERSION.RELEASE + ", " + (Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "");
        return new AssistantAgent(tools, new File(TermuxConstants.TERMUX_HOME_DIR_PATH),
            () -> prefs.getBoolean(KEY_ENABLED, false), () -> ApprovalMode.AUTO, () -> null,
            (folder, model) -> new AgentPrompt.Place(appName, system, new File(AssistantBash.shell()).getName(),
                TermuxConstants.TERMUX_PREFIX_DIR_PATH, TermuxConstants.TERMUX_HOME_DIR_PATH, folder.getPath(),
                new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date()), model),
            AgentWindow::of);
    }

    boolean enabled() {
        return enabled.getAsBoolean();
    }

    @NonNull
    ApprovalMode mode() {
        return mode.get();
    }

    int window(@NonNull String modelId) {
        return window.apply(modelId);
    }

    /** The chat's own folder, under the Assistant's hidden one in home; made by the first tool that needs it. */
    @NonNull
    File folder(long chatId) {
        return new File(home, ".assistant/chats/" + chatId);
    }

    @NonNull
    Set<String> activated(long chatId) {
        return activated.computeIfAbsent(chatId, id -> ConcurrentHashMap.newKeySet());
    }

    @NonNull
    String system(long chatId, @Nullable String model, @Nullable String more) {
        return AgentPrompt.build(ownPrompt.get(), place.place(folder(chatId), model), more);
    }

    void chatDeleted(long chatId) {
        activated.remove(chatId);
        // Only when nothing was made in it: what it holds is the user's.
        //noinspection ResultOfMethodCallIgnored
        folder(chatId).delete();
    }
}
