package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.io.File;
import java.io.IOException;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** What a tool is given for one answer: where the chat works, whether it was stopped, where progress goes. */
public final class ToolContext {
    /** Which chat this is, and which answer of it, for a tool that keeps something with them. */
    public final long chatId;
    public final long answerId;
    /** Where relative paths start, and every command: the chat's own folder, or the folder of the user's it was given. */
    @NonNull public final File workDir;
    /**
     * The chat's own folder: what lies there is the chat's to change and delete unasked. Nothing else is,
     * a folder it merely works in neither.
     */
    @NonNull public final File ownDir;
    /** Where a tool keeps the whole of what it returns cut, for the model to read a part of; null for nowhere. */
    @Nullable public final File outputDir;
    /** Where the chat's pictures are kept ({@link AgentImage#copy}); null for nowhere. */
    @Nullable public final File imageDir;
    /** The user's home, for {@code ~}. */
    @NonNull public final File home;
    /** True once the user stopped the answer: a long tool ends early. */
    @NonNull public final BooleanSupplier cancelled;
    /** What a running tool prints, as it comes; shown, never sent to the model. */
    @NonNull public final Consumer<String> progress;
    /** Whether something the running tool started waits for the user's word: that is no time of its own. */
    @NonNull public volatile BooleanSupplier asks = () -> false;
    /** Names of the deferred tools this chat has brought in. The caller keeps it for the chat. */
    @NonNull public final Set<String> activated;

    @VisibleForTesting
    public ToolContext(long chatId, long answerId, @NonNull File workDir, @NonNull File home, @NonNull BooleanSupplier cancelled,
                       @NonNull Consumer<String> progress, @NonNull Set<String> activated) {
        this(chatId, answerId, workDir, null, home, cancelled, progress, activated);
    }

    public ToolContext(long chatId, long answerId, @NonNull File workDir, @Nullable File outputDir, @NonNull File home,
                       @NonNull BooleanSupplier cancelled, @NonNull Consumer<String> progress, @NonNull Set<String> activated) {
        this.outputDir = outputDir;
        this.chatId = chatId;
        this.answerId = answerId;
        this.workDir = workDir;
        this.ownDir = workDir;
        this.home = home;
        this.cancelled = cancelled;
        this.progress = progress;
        this.activated = activated;
        this.imageDir = null;
    }

    private ToolContext(ToolContext from, File workDir, File imageDir) {
        this.chatId = from.chatId;
        this.answerId = from.answerId;
        this.workDir = workDir;
        this.ownDir = from.ownDir;
        this.outputDir = from.outputDir;
        this.home = from.home;
        this.cancelled = from.cancelled;
        this.progress = from.progress;
        this.activated = from.activated;
        this.asks = from.asks;
        this.imageDir = imageDir;
    }

    /** The same, keeping the pictures a tool shows the model in {@code folder}. */
    @NonNull
    public ToolContext keepingImagesIn(@Nullable File folder) {
        return new ToolContext(this, workDir, folder);
    }

    /** The same, working in a folder of the user's: paths and commands start there, and it is not the chat's own. */
    @NonNull
    public ToolContext startingIn(@NonNull File folder) {
        return new ToolContext(this, folder, imageDir);
    }

    /** The file a tool's {@code path} names: {@code ~} is home, a relative path starts at {@link #workDir}. */
    @NonNull
    public File resolve(@NonNull String path) {
        String p = path.trim();
        File file;
        if (p.equals("~")) file = home;
        else if (p.startsWith("~/")) file = new File(home, p.substring(2));
        else if (p.startsWith("/")) file = new File(p);
        else file = new File(workDir, p);
        try {
            return file.getCanonicalFile();
        } catch (IOException e) {
            return file.getAbsoluteFile();
        }
    }

    /** Whether {@code file} lies in the chat's own folder (or is it). */
    public boolean inOwnDir(@NonNull File file) {
        String root;
        String path;
        try {
            root = ownDir.getCanonicalPath();
            path = file.getCanonicalPath();
        } catch (IOException e) {
            return false;
        }
        return path.equals(root) || path.startsWith(root + File.separator);
    }
}
