package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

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
    /** The separate Linux folder this chat's commands run in, and its paths lead into; null for Termux itself. */
    @Nullable public final Sandbox sandbox;
    /** The user's home, for {@code ~}. */
    @NonNull public final File home;
    /** True once the user stopped the answer: a long tool ends early. */
    @NonNull public final BooleanSupplier cancelled;
    /** What a running tool prints, as it comes; shown, never sent to the model. */
    @NonNull public final Consumer<String> progress;
    /** Whether something the running tool started waits for the user's word: that is no time of its own. */
    @NonNull public volatile BooleanSupplier asks = () -> false;
    /** Whether a line of a settings file says of the launcher what it is set to already. */
    @NonNull public volatile Predicate<String> settled = line -> false;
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
        this.sandbox = null;
    }

    private ToolContext(ToolContext from, File workDir, File imageDir, Sandbox sandbox, BooleanSupplier cancelled) {
        this.sandbox = sandbox;
        this.chatId = from.chatId;
        this.answerId = from.answerId;
        this.workDir = workDir;
        this.ownDir = from.ownDir;
        this.outputDir = from.outputDir;
        this.home = from.home;
        this.cancelled = cancelled;
        this.progress = from.progress;
        this.activated = from.activated;
        this.asks = from.asks;
        this.settled = from.settled;
        this.imageDir = imageDir;
    }

    /** The same, keeping the pictures a tool shows the model in {@code folder}. */
    @NonNull
    public ToolContext keepingImagesIn(@Nullable File folder) {
        return new ToolContext(this, workDir, folder, sandbox, cancelled);
    }

    /** The same, working in a folder of the user's: paths and commands start there, and it is not the chat's own. */
    @NonNull
    public ToolContext startingIn(@NonNull File folder) {
        return new ToolContext(this, folder, imageDir, sandbox, cancelled);
    }

    /** The same, stopped also once {@code gone}: nobody waits for the tool any more. */
    @NonNull
    public ToolContext unless(@NonNull BooleanSupplier gone) {
        BooleanSupplier stopped = cancelled;
        return new ToolContext(this, workDir, imageDir, sandbox, () -> stopped.getAsBoolean() || gone.getAsBoolean());
    }

    /** The same, with its commands and paths in {@code sandbox}. */
    @NonNull
    public ToolContext within(@NonNull Sandbox sandbox) {
        return new ToolContext(this, workDir, imageDir, sandbox, cancelled);
    }

    /** Why no file tool gets at {@code path} now, in words for the model; null when one does, and for no path. */
    @Nullable
    public String problemAt(@NonNull String path) {
        return sandbox == null || path.isEmpty() ? null : sandbox.problemAt(resolve(path));
    }

    /** Whether all in {@code folder}, as {@link #resolve} gave it, holds the user's project though it is the chat's own else. */
    public boolean holdsProject(@NonNull File folder) {
        return sandbox != null && sandbox.holdsProject(folder);
    }

    /** Whether there is something at {@code file}, as {@link #resolve} gave it, for a command. */
    public boolean exists(@NonNull File file) {
        return file.exists() || sandbox != null && sandbox.isDevice(file);
    }

    /** {@code file}, found below a folder {@link #resolve} gave: in a sandbox a link among them leads where it leads in there. */
    @NonNull
    public File linked(@NonNull File file) {
        return sandbox == null || !Files.isSymbolicLink(file.toPath()) ? file : resolve(sandbox.nameOf(file));
    }

    /** Whether a file tool may only read {@code path}. */
    public boolean isReadOnly(@NonNull String path) {
        return sandbox != null && sandbox.isReadOnly(resolve(path));
    }

    /** The file a tool's {@code path} names: {@code ~} is home, a relative path starts at {@link #workDir}. */
    @NonNull
    public File resolve(@NonNull String path) {
        String p = path.trim();
        if (sandbox != null) return sandbox.file(p, workDir);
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

    /** The path of {@code file}, as {@link #resolve} gave it, for the model: in a sandbox, the one its commands know. */
    @NonNull
    public String nameOf(@NonNull File file) {
        return sandbox == null ? file.getPath() : sandbox.nameOf(file);
    }

    /** Whether {@code file} lies in the chat's own folder (or is it), or in the sandbox, which is there to be used up. */
    public boolean inOwnDir(@NonNull File file) {
        if (sandbox != null && sandbox.holds(file)) return true;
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
