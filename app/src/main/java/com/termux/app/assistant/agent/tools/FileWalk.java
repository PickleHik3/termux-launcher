package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/**
 * The walk of a folder that the searching tools share: names in order; what {@code .gitignore} leaves
 * out is left out, {@code .git} too; a link to a folder is seen and never entered, so no walk goes
 * round; and it is bounded and stops with the answer. What is named to search is searched, ignored or not.
 */
final class FileWalk {
    /** The most files and folders one walk looks at. */
    static final int ENTRIES_MOST = 100_000;
    private static final long IGNORE_MOST_BYTES = 256 * 1024;

    /** What the walk finds, each before what is in it. */
    interface Visitor {
        /** {@code below}: its path under the searched folder. False ends the walk. */
        boolean visit(@NonNull File file, @NonNull String below, boolean folder);
    }

    /** One line of a {@code .gitignore}. */
    private static final class Rule {
        final String base;
        final Pattern pattern;
        final boolean anchored;
        final boolean back;
        final boolean foldersOnly;

        Rule(String base, Pattern pattern, boolean anchored, boolean back, boolean foldersOnly) {
            this.base = base;
            this.pattern = pattern;
            this.anchored = anchored;
            this.back = back;
            this.foldersOnly = foldersOnly;
        }
    }

    private final BooleanSupplier cancelled;
    private final Visitor visitor;
    /** The rules that hold where the walk is, the outermost first: the last that matches decides. */
    private final List<Rule> rules = new ArrayList<>();
    private int entries;
    private boolean ended;
    private boolean cut;

    private FileWalk(BooleanSupplier cancelled, Visitor visitor) {
        this.cancelled = cancelled;
        this.visitor = visitor;
    }

    /**
     * Walks what is below the folder {@code root}. False when the walk was cut short, by Stop or because
     * there was too much.
     */
    static boolean walk(@NonNull File root, @NonNull BooleanSupplier cancelled, @NonNull Visitor visitor) {
        FileWalk walk = new FileWalk(cancelled, visitor);
        walk.above(root);
        walk.folder(root, "");
        return !walk.cut;
    }

    /** The rules of the folders between the repository's top and {@code root}; none outside a repository. */
    private void above(File root) {
        List<File> up = new ArrayList<>();
        for (File folder = root; folder != null; folder = folder.getParentFile()) {
            if (new File(folder, ".git").exists()) {
                for (int i = up.size() - 1; i >= 0; i--) read(up.get(i));
                return;
            }
            File parent = folder.getParentFile();
            if (parent != null) up.add(parent);
        }
    }

    private void read(File folder) {
        File file = new File(folder, ".gitignore");
        // As git, which does not follow a link here.
        if (!file.isFile() || java.nio.file.Files.isSymbolicLink(file.toPath()) || file.length() > IGNORE_MOST_BYTES) return;
        try (Lines lines = new Lines(file, 4096)) {
            for (String line; (line = lines.next()) != null; ) {
                Rule rule = rule(folder.getPath(), line);
                if (rule != null) rules.add(rule);
            }
        } catch (IOException ignored) {
            // Unread, it leaves nothing out.
        }
    }

    @Nullable
    private static Rule rule(String base, String line) {
        String said = line.replaceAll("(?<!\\\\)[ \\t]+$", "");
        if (said.isEmpty() || said.startsWith("#")) return null;
        boolean back = said.startsWith("!");
        if (back) said = said.substring(1);
        boolean foldersOnly = said.endsWith("/");
        if (foldersOnly) said = said.substring(0, said.length() - 1);
        boolean anchored = said.indexOf('/') >= 0;
        if (said.startsWith("/")) said = said.substring(1);
        return said.isEmpty() ? null : new Rule(base, Glob.of(said, false), anchored, back, foldersOnly);
    }

    private boolean ignored(File file, boolean folder) {
        String path = file.getPath();
        for (int i = rules.size() - 1; i >= 0; i--) {
            Rule rule = rules.get(i);
            if (rule.foldersOnly && !folder) continue;
            String said = rule.anchored ? path.substring(rule.base.endsWith("/") ? rule.base.length() : rule.base.length() + 1)
                : file.getName();
            if (rule.pattern.matcher(said).matches()) return !rule.back;
        }
        return false;
    }

    private void folder(File folder, String below) {
        File[] children = folder.listFiles();
        if (children == null) return;
        Arrays.sort(children);
        int before = rules.size();
        read(folder);
        for (File child : children) {
            if (cancelled.getAsBoolean() || ++entries > ENTRIES_MOST) cut = ended = true;
            if (ended) break;
            boolean isFolder = child.isDirectory();
            if (isFolder && child.getName().equals(".git")) continue;
            if (ignored(child, isFolder)) continue;
            String path = below.isEmpty() ? child.getName() : below + "/" + child.getName();
            if (!visitor.visit(child, path, isFolder)) {
                ended = true;
                break;
            }
            if (isFolder && !linked(child)) folder(child, path);
        }
        while (rules.size() > before) rules.remove(rules.size() - 1);
    }

    private static boolean linked(File folder) {
        try {
            return !folder.getCanonicalPath().equals(folder.getAbsolutePath());
        } catch (IOException e) {
            return true;
        }
    }
}
