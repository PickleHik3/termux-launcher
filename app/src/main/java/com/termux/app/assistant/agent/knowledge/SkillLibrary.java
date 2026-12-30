package com.termux.app.assistant.agent.knowledge;

import androidx.annotation.NonNull;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Finds the {@code SKILL.md} folders, by pi's rules: a folder that holds one is a skill and is not
 * looked into further, the first of a name wins, and one without a description is not loaded. A scan is
 * kept until a folder or file of it changes. Reads the disk: never on the main thread.
 */
final class SkillLibrary {
    static final int MOST_SKILLS = 100;
    /** A skill's file is read by the model; a larger one is no skill but a mistake. */
    static final long MOST_FILE_BYTES = 256 * 1024;
    /** How much of one is read for its name and description. */
    private static final int HEAD_CHARS = 32 * 1024;
    private static final int DEEP = 4;
    /** Folders and files looked at under one root, so a link into a large tree ends. */
    private static final int MOST_ENTRIES = 2000;
    private static final Pattern NAME = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

    /**
     * A file's time moves in steps, some milliseconds on Linux and a whole second as Android before 14 tells it: a second
     * change within one leaves it as the first did.
     */
    private static final long TIME_STEP_MS = 1_100;

    /** What a root held, and the times of all it was found by. */
    private static final class Scan {
        final Map<String, Long> seen = new LinkedHashMap<>();
        /** Something had only just changed when it was looked at, so its time cannot tell of a change right after. */
        boolean unsettled;
        final List<Skill> skills = new ArrayList<>();
        final List<String> diagnostics = new ArrayList<>();

        void saw(File file) {
            seen.put(file.getPath(), stamp(file));
            unsettled |= Math.abs(System.currentTimeMillis() - file.lastModified()) < TIME_STEP_MS;
        }

        boolean current() {
            if (unsettled) return false;
            for (Map.Entry<String, Long> each : seen.entrySet()) {
                if (stamp(new File(each.getKey())) != each.getValue()) return false;
            }
            return true;
        }
    }

    private final Map<String, Scan> scans = new ConcurrentHashMap<>();
    private final TextFiles files;

    SkillLibrary(@NonNull TextFiles files) {
        this.files = files;
    }

    /**
     * The skills under {@code roots}, in their order, added to {@code into} by name: what is there
     * already wins. {@code diagnostics} gains what could not be loaded and why.
     */
    void load(@NonNull File root, boolean ofProject, @NonNull Map<String, Skill> into, @NonNull Set<String> loaded,
              @NonNull List<String> diagnostics) {
        String key = root.getPath() + '\n' + ofProject;
        Scan scan = scans.get(key);
        if (scan == null || !scan.current()) {
            scan = new Scan();
            scan(root, ofProject, 0, scan, new HashSet<>(), new int[]{MOST_ENTRIES});
            if (scans.size() > 100) scans.clear();
            scans.put(key, scan);
        }
        diagnostics.addAll(scan.diagnostics);
        for (Skill skill : scan.skills) {
            // The same file by another way, as through a link, is one skill.
            if (!loaded.add(TextFiles.canonical(new File(skill.path)))) continue;
            Skill first = into.get(skill.name);
            if (first != null) diagnostics.add(skill.path + ": not loaded, " + first.path + " is already named " + skill.name);
            else if (into.size() >= MOST_SKILLS) diagnostics.add(skill.path + ": not loaded, there are " + MOST_SKILLS + " skills already");
            else into.put(skill.name, skill);
        }
    }

    private static long stamp(File file) {
        return file.exists() ? file.lastModified() * 31 + (file.isDirectory() ? 0 : file.length()) : -1;
    }

    private void scan(File dir, boolean ofProject, int deep, Scan scan, Set<String> visited, int[] left) {
        scan.saw(dir);
        // A link may lead back to where it was come from.
        if (!dir.isDirectory() || !visited.add(TextFiles.canonical(dir))) return;
        File skill = new File(dir, "SKILL.md");
        if (skill.isFile()) {
            read(skill, ofProject, scan);
            return;
        }
        String[] names = dir.list();
        if (names == null || deep >= DEEP) return;
        Arrays.sort(names);
        for (String name : names) {
            if (name.startsWith(".") || name.equals("node_modules") || left[0]-- <= 0) continue;
            File child = new File(dir, name);
            if (child.isDirectory()) scan(child, ofProject, deep + 1, scan, visited, left);
        }
    }

    private void read(File file, boolean ofProject, Scan scan) {
        String path = file.getPath();
        scan.saw(file);
        if (file.length() > MOST_FILE_BYTES) {
            scan.diagnostics.add(path + ": not loaded, it is larger than " + MOST_FILE_BYTES / 1024 + " KB");
            return;
        }
        TextFiles.Text text = files.read(file, HEAD_CHARS);
        if (text == null) {
            scan.diagnostics.add(path + ": cannot be read");
            return;
        }
        Frontmatter front;
        try {
            front = Frontmatter.parse(text.text);
        } catch (IllegalArgumentException e) {
            scan.diagnostics.add(path + ": not loaded. " + e.getMessage());
            return;
        }
        String description = front.values.getOrDefault("description", "").trim();
        String name = front.values.getOrDefault("name", "").trim();
        if (name.isEmpty()) name = file.getParentFile().getName();
        if (description.isEmpty()) {
            scan.diagnostics.add(path + ": not loaded, it has no description");
            return;
        }
        if (name.length() > 64 || !NAME.matcher(name).matches()) scan.diagnostics.add(path + ": the name " + name + " is not of the usual form");
        if (description.length() > 1024) {
            scan.diagnostics.add(path + ": the description is longer than 1024 characters and was cut");
            description = description.substring(0, 1024);
        }
        if (name.length() > 64) name = name.substring(0, 64);
        scan.skills.add(new Skill(name, description, path, !"true".equals(front.values.get("disable-model-invocation")), ofProject));
    }
}
