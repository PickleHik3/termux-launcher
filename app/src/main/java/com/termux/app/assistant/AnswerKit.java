package com.termux.app.assistant;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.TaiRemoteProvider;
import com.termux.app.assistant.agent.tools.EarlierFiles;
import com.termux.app.assistant.extensions.AssistantExtensions;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import java.io.File;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * What answers are made with on this phone, and what of it a model may have. {@link AssistantEngine} fills it as the parts
 * come up; what is null is not there. Any thread may read it, and a part may change between two answers.
 */
final class AnswerKit {
    private static final String LOG_TAG = "AssistantEngine";
    /** Used when the serving window cannot be read. */
    private static final int FALLBACK_WINDOW_TOKENS = 4096;

    @NonNull final AssistantChatStore store;
    @NonNull final LongSupplier clock;
    @NonNull final AssistantCards cards;
    /** The settings registry, asked for on the first answer; null when settings turns are off. */
    @Nullable final Supplier<SettingsRegistry> registry;
    private final AssistantEngine.WindowSource window;
    /** The model id the Assistant's request is served with (asked off the main thread); null asks for a tag. */
    @Nullable private final Supplier<String> model;

    /** Settings shortlist by embeddings, keywords as the fallback; null means keywords only. */
    @Nullable volatile AssistantSettingsLookup settings;
    /** The guide for help answers, loaded per answer; null (or a null answer) means no help. */
    @Nullable volatile Supplier<AssistantHelpTurn> help;
    /** The Assistant's terminal; null means an online model is offered none. */
    @Nullable volatile AssistantTerminal terminal;
    @NonNull volatile AssistantApprovals approvals = AssistantApprovals.shared();
    /** The phone's notifications; null means "What did I miss?" is a question like any other. */
    @Nullable volatile AssistantMissedSource missed;
    /** How an online model that takes tools is answered (ADR 0078); null means every model is guided. */
    @Nullable volatile AssistantAgent agent;
    /** The user's extensions (ADR 0081); null for none. */
    @Nullable volatile AssistantExtensions extensions;
    /** The coding agents that work in chats of their own (ADR 0091); null for none. */
    @Nullable volatile AgentLinks links;
    /** Where chats keep their pictures, one folder each; null for no pictures. */
    @Nullable volatile File images;
    /** The chats' copies of the other files they were sent; null for nowhere. */
    @Nullable volatile AttachedCopies attached;
    /** What files were before a chat changed them; null for nowhere. */
    @Nullable volatile EarlierFiles earlier;
    /** What the chats change of the launcher; null where nobody keeps that. */
    @Nullable volatile AssistantChanges changes;
    /** The online models' address; null when nobody says. */
    @Nullable volatile Supplier<String> address;

    /**
     * Online models whose server refused tools, by address and model, and when. Tried again after
     * {@link AssistantEngine#REFUSAL_HOLDS_MS}: the server may have been started another way, and a refusal costs one short request.
     */
    private final Map<String, Long> withoutTools = new ConcurrentHashMap<>();

    AnswerKit(@NonNull AssistantChatStore store, @NonNull LongSupplier clock, @NonNull AssistantCards cards,
              @Nullable Supplier<SettingsRegistry> registry, @NonNull AssistantEngine.WindowSource window, @Nullable Supplier<String> model) {
        this.store = store;
        this.clock = clock;
        this.cards = cards;
        this.registry = registry;
        this.window = window;
        this.model = model;
    }

    /** The model an answer is served with now, or null when that cannot be told. Never throws. */
    @Nullable
    String modelId() {
        if (model == null) return null;
        try {
            return model.get();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The model as its service names it. */
    @NonNull
    static String nameOf(@NonNull String modelId) {
        return modelId.startsWith(TaiRemoteProvider.MODEL_PREFIX) ? modelId.substring(TaiRemoteProvider.MODEL_PREFIX.length()) : modelId;
    }

    /** The window the phone's model serves, in tokens. */
    int window() {
        int tokens = window.servingWindowTokens();
        return tokens <= 0 ? FALLBACK_WINDOW_TOKENS : tokens;
    }

    /** Whether the server refused {@code modelId} tools, not long ago. */
    boolean toolless(@Nullable String modelId) {
        Long refused = modelId == null ? null : withoutTools.get(served(modelId));
        long ago = refused == null ? -1L : clock.getAsLong() - refused;
        return ago >= 0L && ago < AssistantEngine.REFUSAL_HOLDS_MS;
    }

    void refusedTools(@NonNull String modelId) {
        withoutTools.put(served(modelId), clock.getAsLong());
    }

    /** The same model id may be another one at another address. */
    @NonNull
    private String served(@NonNull String modelId) {
        return address() + " " + modelId;
    }

    /** The online models' address; "" for unknown. */
    @NonNull
    String address() {
        Supplier<String> address = this.address;
        String at = address == null ? null : address.get();
        return at == null ? "" : at;
    }

    /** Whether a summary of the notifications in the chat may be sent on. */
    boolean tells(boolean remote) {
        AssistantMissedSource notifications = missed;
        return !remote || notifications != null && Boolean.TRUE.equals(notifications.sends());
    }

    /** The guide, or null when help is off or the guide cannot be read. Never throws. */
    @Nullable
    AssistantHelpTurn help() {
        Supplier<AssistantHelpTurn> supplier = help;
        if (supplier == null) return null;
        try {
            return supplier.get();
        } catch (RuntimeException e) {
            Log.w(LOG_TAG, "Guide unavailable: " + e);
            return null;
        }
    }

    /** Whether {@code line} of a settings file says what the launcher is set to already, or nothing. */
    boolean isSetAlready(@NonNull String line) {
        if (line.trim().startsWith("#")) return true;
        int is = line.indexOf('=');
        return is > 0 && registry != null && line.substring(is + 1).trim().equals(registry.get().get(line.substring(0, is).trim()));
    }

    /** Where the chat keeps its pictures; null for nowhere. */
    @Nullable
    File imagesOf(long chatId) {
        File root = images;
        return root == null ? null : new File(root, String.valueOf(chatId));
    }
}
