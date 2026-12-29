package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.ToolContext;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The files whose text changes every later chat: skills, instructions, templates, memory, what
 * extensions load from, the user's prices. A page or a file the model has read could talk it into
 * planting something there, so every change to one is asked about, each time and in every mode, with
 * what is saved on the card. Reading them asks nothing. The chats' database, which holds which
 * folders the user trusts, is not changed by a tool at all ({@link #sealed}).
 */
final class LastingFiles {
    /** Where the decisions on project trust are kept: {@code AssistantChatStore.DB_NAME}. */
    static final String DATABASE = "assistant_chats.db";
    /** Folders and files looked at in one folder that is deleted, moved or unpacked into. */
    private static final int MOST_ENTRIES = 3000;
    private static final int DEEP = 4;
    /** Under {@code .assistant}: what a later chat is given. */
    private static final String[] OF_ASSISTANT = {"skills", "prompts", "extensions", "extension-host", "extension-packages", "mcp.json",
        "memory", "memory.md", "prices.json"};
    private static final String[] INSTRUCTIONS = {"AGENTS.md", "AGENTS.override.md", "CLAUDE.md"};
    private static final String[] NAMES = {"agents.md", "agents.override.md", "claude.md", "skill.md"};
    /** The names in words, for a path that only running a command would tell. */
    private static final Pattern MENTIONED = Pattern.compile("(AGENTS(\\.override)?|CLAUDE|SKILL)\\.md\\b|\\.agents(?![\\w-])"
        + "|\\.assistant(?![\\w.-])(?!/(chats|output|guide)\\b)|(?<![\\w.-])\\.pi(?![\\w.-])|assistant_chats", Pattern.CASE_INSENSITIVE);

    @NonNull private final File home;
    @NonNull private final File workDir;
    /** Where the links among them lead: writing there changes them too. */
    private List<String> targets;

    LastingFiles(@NonNull File home, @NonNull File workDir) {
        this.home = home;
        this.workDir = workDir;
    }

    /** Whether a change to {@code path}, as a tool was given it, is a change to one of them. */
    static boolean changes(@NonNull String path, @NonNull ToolContext context) {
        File file = context.resolve(path);
        return named(path.trim()) || new LastingFiles(context.home, context.workDir).is(file);
    }

    /** Whether {@code path}, by its words alone, is one of them or the folder that holds a kind of them. */
    static boolean named(@NonNull String path) {
        List<String> steps = new ArrayList<>();
        for (String step : path.toLowerCase(Locale.ROOT).split("/")) {
            if (step.equals("..") && !steps.isEmpty() && !steps.get(steps.size() - 1).equals("..")) steps.remove(steps.size() - 1);
            else if (!step.isEmpty() && !step.equals(".")) steps.add(step);
        }
        if (steps.isEmpty()) return false;
        String last = steps.get(steps.size() - 1);
        if (last.startsWith(DATABASE)) return true;
        for (String name : NAMES) if (last.equals(name)) return true;
        for (int i = 0; i < steps.size(); i++) {
            String step = steps.get(i), next = i + 1 < steps.size() ? steps.get(i + 1) : null;
            if (step.equals(".pi")) return true;
            if (step.equals(".agents") && (next == null || next.equals("skills"))) return true;
            if (!step.equals(".assistant") || next == null) continue;
            for (String each : OF_ASSISTANT) {
                if (next.equals(each) && (!each.contains(".") || i + 2 == steps.size())) return true;
            }
        }
        return false;
    }

    /** Whether {@code text}, a command or a program, names one anywhere. */
    static boolean mentioned(@NonNull String text) {
        return MENTIONED.matcher(text).find();
    }

    /** Whether {@code path} holds which folders are trusted, which only the app's own pages change. */
    static boolean sealed(@NonNull String path) {
        String last = path.substring(path.lastIndexOf('/') + 1);
        return last.startsWith(DATABASE);
    }

    /** Whether {@code file}, a canonical one, is one of them, also as the far end of a link. */
    boolean is(@NonNull File file) {
        String path = file.getPath();
        if (named(path)) return true;
        for (String target : targets()) if (path.equals(target) || path.startsWith(target + File.separator)) return true;
        return false;
    }

    /**
     * Whether one of them lies in {@code folder}, a canonical one, so that deleting, moving or unpacking
     * over it changes them. {@code names}: only a file with such a name counts; null for any.
     */
    boolean holds(@NonNull File folder, @Nullable Pattern names) {
        // Packages bring instructions of their own, which nothing loads from there.
        if (!folder.isDirectory() || folder.getName().equals("node_modules")) return false;
        String under = folder.getPath().endsWith(File.separator) ? folder.getPath() : folder.getPath() + File.separator;
        // The user's own first: a large folder is not looked through to its end.
        for (String root : roots()) {
            File file = new File(root);
            if (root.startsWith(under) && file.exists() && (names == null || has(file, names, new int[]{MOST_ENTRIES}, 0))) return true;
        }
        return has(folder, names, new int[]{MOST_ENTRIES}, 0);
    }

    private boolean has(File file, @Nullable Pattern names, int[] left, int deep) {
        String name = file.getName();
        if (names != null && names.matcher(name).matches() && (named(file.getPath()) || isUnderTarget(file))) return true;
        File[] children = deep >= DEEP ? null : file.listFiles();
        if (children == null) return false;
        for (File child : children) {
            if (left[0]-- <= 0) return false;
            if (child.getName().equals("node_modules") || child.getName().equals(".git")) continue;
            if (names == null && named(child.getPath())) return true;
            if (has(child, names, left, deep + 1)) return true;
        }
        return false;
    }

    private boolean isUnderTarget(File file) {
        String path = file.getPath();
        for (String target : targets()) if (path.equals(target) || path.startsWith(target + File.separator)) return true;
        return false;
    }

    private List<String> roots() {
        List<String> roots = new ArrayList<>();
        File assistant = new File(home, ".assistant");
        for (String each : OF_ASSISTANT) roots.add(new File(assistant, each).getPath());
        for (String each : INSTRUCTIONS) roots.add(new File(assistant, each).getPath());
        roots.add(new File(home, ".agents").getPath());
        roots.add(new File(home, ".pi").getPath());
        roots.addAll(targets());
        return roots;
    }

    private List<String> targets() {
        if (targets != null) return targets;
        List<String> found = new ArrayList<>();
        File assistant = new File(home, ".assistant");
        int[] left = {MOST_ENTRIES};
        for (String each : OF_ASSISTANT) follow(new File(assistant, each), found, left, 0);
        for (String each : INSTRUCTIONS) follow(new File(assistant, each), found, left, 0);
        follow(new File(home, ".agents/skills"), found, left, 0);
        follow(new File(home, ".pi/agent/extensions"), found, left, 0);
        follow(new File(home, ".pi/agent/settings.json"), found, left, 0);
        follow(new File(home, ".pi/agent/AGENTS.md"), found, left, 0);
        follow(new File(workDir, ".agents/skills"), found, left, 0);
        follow(new File(workDir, "AGENTS.md"), found, left, 0);
        targets = found;
        return found;
    }

    /** Adds where {@code file} and the links under it lead. */
    private static void follow(File file, List<String> into, int[] left, int deep) {
        if (left[0]-- <= 0 || !file.exists()) return;
        try {
            String there = file.getCanonicalPath();
            File parent = file.getParentFile();
            boolean linked = parent == null || !there.equals(new File(parent.getCanonicalFile(), file.getName()).getPath());
            if (linked) into.add(there);
        } catch (IOException e) {
            return;
        }
        File[] children = deep >= DEEP ? null : file.listFiles();
        if (children != null) for (File child : children) follow(child, into, left, deep + 1);
    }
}
