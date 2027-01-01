package com.termux.app.assistant;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Finds the user's folders by name. They are gone through once, those nearest to home first, and what was seen so far can be asked for at any time. */
final class FolderFinder {
    /** No more are gone through: of a phone's whole storage that is seconds of work, and what is that deep is seldom meant. */
    private static final int MOST = 20_000;

    @NonNull private final File home;
    @NonNull private final List<File> seen = new ArrayList<>();

    FolderFinder(@NonNull File home) {
        this.home = home;
    }

    /** Goes through the folders while {@code goesOn}. Off the main thread, once. */
    void walk(@NonNull BooleanSupplier goesOn) {
        ArrayDeque<File> next = new ArrayDeque<>();
        // A link may lead back to where it is.
        Set<Object> been = new HashSet<>();
        next.add(home);
        isNew(home, been);
        while (!next.isEmpty() && goesOn.getAsBoolean()) {
            for (File each : foldersIn(next.remove())) {
                if (!isNew(each, been)) continue;
                synchronized (seen) {
                    if (seen.size() >= MOST) return;
                    seen.add(each);
                }
                // What a package manager put there is nobody's project.
                if (!each.getName().equals("node_modules")) next.add(each);
            }
        }
    }

    private static boolean isNew(@NonNull File folder, @NonNull Set<Object> been) {
        try {
            Object key = Files.readAttributes(folder.toPath(), BasicFileAttributes.class).fileKey();
            return key == null || been.add(key);
        } catch (IOException e) {
            return false;
        }
    }

    /** At most {@code most} of those seen: whose name begins with {@code words}, then whose name has them; with a / in it, whose path has them. */
    @NonNull
    List<File> find(@NonNull String words, int most) {
        List<File> same = new ArrayList<>(), begin = new ArrayList<>(), have = new ArrayList<>();
        boolean path = words.indexOf('/') >= 0;
        synchronized (seen) {
            for (File each : seen) {
                int at = indexOf(path ? AssistantFolderCard.shown(each.getPath(), home) : each.getName(), words);
                if (at < 0) continue;
                (each.getName().equalsIgnoreCase(words) ? same : at == 0 ? begin : have).add(each);
            }
        }
        same.addAll(begin);
        same.addAll(have);
        return same.size() <= most ? same : new ArrayList<>(same.subList(0, most));
    }

    /** Where {@code text} has {@code words}, in capitals or not; -1 for nowhere. */
    static int indexOf(@NonNull String text, @NonNull String words) {
        for (int i = 0; i + words.length() <= text.length(); i++) if (text.regionMatches(true, i, words, 0, words.length())) return i;
        return -1;
    }

    /** The folders in {@code folder} that are not hidden, by name. */
    @NonNull
    static List<File> foldersIn(@NonNull File folder) {
        File[] all = folder.listFiles(each -> !each.isHidden() && each.isDirectory());
        if (all == null) return new ArrayList<>();
        Arrays.sort(all, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        return new ArrayList<>(Arrays.asList(all));
    }
}
