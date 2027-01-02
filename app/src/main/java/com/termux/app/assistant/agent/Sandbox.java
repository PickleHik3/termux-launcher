package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * The separate Linux folder a chat works in, as its programs see it (ADR 0103): its own {@code /}, and in it a few
 * folders of the phone's under the path they have outside. {@link #file} says which file a path in there is, links
 * followed as those programs follow them, so that a tool of the Assistant's reads what a command there would read.
 */
public final class Sandbox {
    private static final int LINKS_MOST = 40;
    /** The home in there. */
    public static final String HOME = "/root";
    /** Of {@code /dev}, which is the phone's, what is nobody's or stays in there. */
    private static final Pattern NOBODYS = Pattern.compile("/dev/(null|zero|full|tty|u?random|std(in|out|err)|fd/.*|shm|shm/.*)");

    @NonNull public final File root;
    /** What is the same inside and outside. */
    @NonNull public final List<File> shared;
    /** The user's folder among them. */
    @Nullable private final File project;
    /** What a tool may read under its path outside, and no command there sees: the skills and the guide. */
    @NonNull private final List<File> readable;
    private final Supplier<String> problem;

    /** {@code own}: the chat's own folders, shared with it as {@code project}, the user's, is. */
    public Sandbox(@NonNull File root, @NonNull List<File> own, @Nullable File project, @NonNull List<File> readable, @NonNull Supplier<String> problem) {
        this.root = root;
        List<File> shared = new ArrayList<>(own);
        if (project != null) shared.add(project);
        this.shared = Collections.unmodifiableList(shared);
        this.project = project;
        this.readable = Collections.unmodifiableList(new ArrayList<>(readable));
        this.problem = problem;
    }

    /** Why nothing runs there now, in words for the model; null when it does. Asked before each command. */
    @Nullable
    public String problem() {
        return problem.get();
    }

    /** The file {@code path} is in there; one starting at {@code from} for a relative path. It need not exist. */
    @NonNull
    File file(@NonNull String path, @NonNull File from) {
        String start = path.equals("~") || path.startsWith("~/") ? HOME + path.substring(1) : path.startsWith("/") ? path : from.getPath() + "/" + path;
        Deque<String> rest = steps(start);
        List<String> at = new ArrayList<>();
        int links = 0;
        while (!rest.isEmpty()) {
            String step = rest.removeFirst();
            if (step.equals("..")) {
                if (!at.isEmpty()) at.remove(at.size() - 1);
                continue;
            }
            at.add(step);
            File there = outside("/" + String.join("/", at));
            Path here = there.toPath();
            // The user's own link to a skill of theirs leads where they made it lead.
            if (!Files.isSymbolicLink(here) || isReadOnly(there)) continue;
            String to;
            try {
                to = Files.readSymbolicLink(here).toString();
            } catch (IOException e) {
                return nowhere();
            }
            if (++links > LINKS_MOST) return nowhere();
            at.remove(at.size() - 1);
            if (to.startsWith("/")) at.clear();
            Deque<String> on = steps(to);
            while (!on.isEmpty()) rest.addFirst(on.removeLast());
        }
        return outside("/" + String.join("/", at));
    }

    /** A link that cannot be followed here must not be followed outside: a file that is not there. */
    private File nowhere() {
        return new File(root, "proc/no-such-file");
    }

    private static Deque<String> steps(String path) {
        Deque<String> out = new ArrayDeque<>(Arrays.asList(path.split("/")));
        out.removeIf(step -> step.isEmpty() || step.equals("."));
        return out;
    }

    /** Where {@code path}, a whole one without links, lies on the phone. */
    @NonNull
    private File outside(@NonNull String path) {
        File same = new File(path);
        for (File each : shared) if (under(each, same)) return same;
        for (File each : readable) if (under(each, same)) return same;
        // proot keeps a hard link as a link to where it lies outside.
        return under(root, same) ? same : new File(root, path);
    }

    /** What a command in there calls {@code file}, as {@link #file} gave it. */
    @NonNull
    String nameOf(@NonNull File file) {
        for (File each : shared) if (under(each, file)) return file.getPath();
        if (!under(root, file)) return file.getPath();
        String path = file.getPath().substring(root.getPath().length());
        return path.isEmpty() ? "/" : path;
    }

    /**
     * Whether {@code file}, as {@link #file} gave it, is one of the folder itself and not of the phone's. One that a
     * shared folder lies in, as {@code /} is, is not: deleting it deletes that too.
     */
    boolean holds(@NonNull File file) {
        for (File each : shared) if (under(each, file) || leadsTo(file, each)) return false;
        return under(root, file) && !isDevice(file);
    }

    /** Whether the user's folder lies in {@code file}, as {@link #file} gave it: what is done to all in it is done to that. */
    boolean holdsProject(@NonNull File file) {
        return project != null && leadsTo(file, project);
    }

    private boolean leadsTo(File file, File shared) {
        return under(file, shared) || under(file, new File(root, shared.getPath()));
    }

    /** Whether {@code file}, as {@link #file} gave it, is one of the phone's devices or programs, such as another terminal. */
    boolean isDevice(@NonNull File file) {
        String path = nameOf(file);
        return (under(new File(root, "dev"), file) || under(new File(root, "proc"), file)) && !NOBODYS.matcher(path).matches();
    }

    /** {@link #problem} for a file tool: a file saved in there meanwhile is lost with the next set-up. Null for what is shared. */
    @Nullable
    String problemAt(@NonNull File file) {
        return under(root, file) ? problem() : null;
    }

    /** Whether {@code file}, as {@link #file} gave it, is there for reading alone. */
    boolean isReadOnly(@NonNull File file) {
        for (File each : shared) if (under(each, file)) return false;
        for (File each : readable) if (under(each, file)) return true;
        return false;
    }

    private static boolean under(File folder, File file) {
        String top = folder.getPath(), path = file.getPath();
        return path.equals(top) || path.startsWith(top.endsWith("/") ? top : top + "/");
    }
}
