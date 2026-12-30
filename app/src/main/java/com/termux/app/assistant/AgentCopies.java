package com.termux.app.assistant;

import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The copies of Git projects in one chat's own folder ({@link OtherAgents}), for when the user deletes that folder's
 * files: the project keeps a note of each copy, and its branch, which cannot be deleted while that note is there.
 */
final class AgentCopies {
    private static final String NOTE = "gitdir: ", HEAD = "ref: refs/heads/";
    private static final long GIT_MS = 30_000L;

    private static final class Copy {
        final File folder, git;
        @Nullable final String branch;

        Copy(File folder, File git, @Nullable String branch) {
            this.folder = folder;
            this.git = git;
            this.branch = branch;
        }
    }

    private final List<Copy> copies = new ArrayList<>();

    /** The ones in {@code chat}, the folder of a chat's files, which is called as the chat's number. */
    @WorkerThread
    AgentCopies(@NonNull File chat) {
        File[] inside = chat.listFiles();
        if (inside == null) return;
        for (File each : inside) {
            String note = line(new File(each, ".git"));
            if (note == null || !note.startsWith(NOTE)) continue;
            // PROJECT/.git/worktrees/NAME
            File its = new File(note.substring(NOTE.length())), all = its.getParentFile();
            if (all == null || !all.getName().equals("worktrees")) continue;
            File git = all.getParentFile();
            // A project in this folder goes with it.
            if (git == null || !git.isDirectory() || git.toPath().normalize().startsWith(chat.toPath())) continue;
            String head = line(new File(its, "HEAD"));
            String branch = head == null || !head.startsWith(HEAD) ? null : head.substring(HEAD.length());
            boolean made = branch != null && branch.startsWith(OtherAgents.BRANCHES) && branch.endsWith("-" + chat.getName());
            copies.add(new Copy(each, git, made ? branch : null));
        }
    }

    /** Once the files are gone: has each project forget its copy, and the branch made for it when that has no commits of its own. */
    @WorkerThread
    void forget(@NonNull OtherAgents.Git runner) {
        long until = SystemClock.uptimeMillis() + GIT_MS;
        for (Copy each : copies) {
            if (each.folder.exists()) continue;
            try {
                run(runner, each, until, "worktree", "remove", "--force", each.folder.getPath());
                if (each.branch != null) run(runner, each, until, "branch", "-d", each.branch);
            } catch (IOException ignored) {
                // Without git they stay noted.
            }
        }
    }

    /**
     * An agent can write the file that names the project, so nothing of that project's own is run: no hook, and no program that
     * would fetch what is missing in it.
     */
    private static void run(OtherAgents.Git runner, Copy copy, long until, String... words) throws IOException {
        List<String> all = new ArrayList<>(Arrays.asList("--no-lazy-fetch", "-c", "core.hooksPath=/dev/null", "-c", "core.fsmonitor=false"));
        all.addAll(Arrays.asList(words));
        runner.run(copy.git, all, () -> SystemClock.uptimeMillis() > until);
    }

    /** The project that {@code folder}, or one around it, is a copy of; null when it is none. */
    @Nullable
    @WorkerThread
    static File projectOf(@NonNull File folder) {
        for (File at = folder; at != null; at = at.getParentFile()) {
            String note = line(new File(at, ".git"));
            int its = note == null || !note.startsWith(NOTE) ? -1 : note.lastIndexOf("/.git/worktrees/");
            if (its > NOTE.length()) return new File(note.substring(NOTE.length(), its));
        }
        return null;
    }

    @Nullable
    private static String line(File file) {
        if (!file.isFile()) return null;
        try (BufferedReader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            return reader.readLine();
        } catch (IOException e) {
            return null;
        }
    }
}
