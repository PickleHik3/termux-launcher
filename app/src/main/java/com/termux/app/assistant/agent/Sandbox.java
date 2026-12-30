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

/**
 * The separate Linux folder a chat works in, as its programs see it (ADR 0088): its own {@code /}, and in it a few
 * folders of the phone's under the path they have outside. {@link #file} says which file a path in there is, links
 * followed as those programs follow them, so that a tool of the Assistant's reads what a command there would read.
 */
public final class Sandbox {
    private static final int LINKS_MOST = 40;
    /** The home in there. */
    public static final String HOME = "/root";

    @NonNull public final File root;
    /** What is the same inside and outside. */
    @NonNull public final List<File> shared;
    /** What a tool may read under its path outside, and no command there sees: the skills and the guide. */
    @NonNull private final List<File> readable;
    private final Supplier<String> problem;

    public Sandbox(@NonNull File root, @NonNull List<File> shared, @NonNull List<File> readable, @NonNull Supplier<String> problem) {
        this.root = root;
        this.shared = Collections.unmodifiableList(new ArrayList<>(shared));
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
            Path here = outside("/" + String.join("/", at)).toPath();
            if (!Files.isSymbolicLink(here)) continue;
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
        for (File each : shared) if (under(each, file) || under(file, new File(root, each.getPath()))) return false;
        return under(root, file);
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
