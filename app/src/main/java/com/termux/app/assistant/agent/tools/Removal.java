package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * What a plain {@code rm} takes, for the question whether it may run. Counted only where the line can be read with no
 * shell: that one command, with paths as they stand and {@code *} or {@code ?} in their last part. Of anything else,
 * of what cannot all be looked into, and of more than {@link #MOST} it says nothing rather than too little.
 */
public final class Removal {
    private static final int MOST = 5_000;
    private static final long MOST_MS = 300L;

    public final int files;
    public final long bytes;

    private Removal(int files, long bytes) {
        this.files = files;
        this.bytes = bytes;
    }

    /** {@code folder}: where a path that is no file's own leads, null for one that cannot be told. */
    @Nullable
    public static Removal of(@NonNull String line, @NonNull Function<String, File> folder) {
        List<String> words = words(line);
        if (words == null || words.size() < 2 || !"rm".equals(words.get(0))) return null;
        boolean deep = false, options = true;
        List<File> named = new ArrayList<>();
        for (String word : words.subList(1, words.size())) {
            if (options && word.equals("--")) options = false;
            else if (options && word.startsWith("-") && word.length() > 1) {
                if (word.startsWith("--") ? word.equals("--recursive") : word.matches("-\\w*[rR]\\w*")) deep = true;
            } else if (!find(word, folder, named)) return null;
        }
        Count count = new Count();
        for (File file : named) if (!count.add(file, deep)) return null;
        return count.files == 0 ? null : new Removal(count.files, count.bytes);
    }

    /** What {@code path} names, a sign in its last part looked up; false where that is not to be told. */
    private static boolean find(@NonNull String path, @NonNull Function<String, File> folder, @NonNull List<File> out) {
        String whole = path;
        while (whole.length() > 1 && whole.endsWith("/")) whole = whole.substring(0, whole.length() - 1);
        int cut = whole.lastIndexOf('/');
        String name = whole.substring(cut + 1), above = cut < 0 ? "." : cut == 0 ? "/" : whole.substring(0, cut);
        if (name.isEmpty() || name.startsWith("~") || name.equals(".") || name.equals("..") || above.matches(".*[*?].*")) return false;
        File in = folder.apply(above);
        if (in == null) return false;
        if (!name.matches(".*[*?].*")) {
            out.add(new File(in, name));
            return true;
        }
        String[] there = in.list();
        if (there == null) return false;
        Pattern sign = Pattern.compile(Pattern.quote(name).replace("*", "\\E.*\\Q").replace("?", "\\E.\\Q"), Pattern.DOTALL);
        for (String each : there) if ((!each.startsWith(".") || name.startsWith(".")) && sign.matcher(each).matches()) out.add(new File(in, each));
        return true;
    }

    private static final class Count {
        private final Set<File> had = new HashSet<>();
        private final long until = System.nanoTime() + MOST_MS * 1_000_000L;
        private int files;
        private long bytes;

        boolean add(@NonNull File file, boolean deep) {
            BasicFileAttributes is;
            try {
                // A link goes, not what it leads to.
                is = Files.readAttributes(file.toPath(), BasicFileAttributes.class, java.nio.file.LinkOption.NOFOLLOW_LINKS);
            } catch (java.nio.file.NoSuchFileException e) {
                return true;
            } catch (IOException | RuntimeException e) {
                return false;
            }
            if (!had.add(file.toPath().normalize().toFile())) return true;
            if (had.size() > MOST || System.nanoTime() > until) return false;
            if (!is.isDirectory()) {
                files++;
                bytes += is.isRegularFile() ? is.size() : 0L;
                return true;
            }
            // It stays, and rm says so.
            if (!deep) return true;
            File[] in = file.listFiles();
            if (in == null) return false;
            for (File each : in) if (!add(each, true)) return false;
            return true;
        }
    }

    /** The words of a line that is one command and nothing for the shell to work out but {@code *} and {@code ?}; else null. */
    @Nullable
    private static List<String> words(@NonNull String line) {
        List<String> words = new ArrayList<>();
        StringBuilder word = null;
        char in = 0;
        String text = line.trim();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (in != 0) {
                if (c == in) in = 0;
                // Between quotes a sign is a letter, which here cannot be told apart later.
                else if (in == '"' && "$`\\".indexOf(c) >= 0 || c == '*' || c == '?') return null;
                else word.append(c);
            } else if (c == '\'' || c == '"') {
                in = c;
                if (word == null) word = new StringBuilder();
            } else if (c == ' ' || c == '\t') {
                if (word != null) words.add(word.toString());
                word = null;
            } else if (";|&<>$`\\(){}[]#!\n\r=".indexOf(c) >= 0) {
                return null;
            } else {
                if (word == null) word = new StringBuilder();
                word.append(c);
            }
        }
        if (in != 0) return null;
        if (word != null) words.add(word.toString());
        return words;
    }
}
