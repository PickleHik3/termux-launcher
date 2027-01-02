package com.termux.app.assistant;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * The files the user sent with a chat's questions: a copy of each in the chat's own folder, under its own name,
 * where the chat's commands reach it. A copy goes with its chat; one that was changed since is what was made
 * there, and stays as that does. Which files are copies is kept outside the user's home.
 */
@WorkerThread
final class AttachedCopies {
    private static final String LOG_TAG = "AttachedCopies";
    private static final String FOLDER = "attached";
    /** The longest name of a file here, in bytes: a file system takes 255, and a number may come to it. */
    private static final int NAME_BYTES = 200;

    private final java.util.function.LongFunction<File> chats;
    private final File notes;

    /** {@code chats}: the own folder of a chat; {@code notes}: the app's folder for what is kept of the copies. */
    AttachedCopies(@NonNull java.util.function.LongFunction<File> chats, @NonNull File notes) {
        this.chats = chats;
        this.notes = notes;
    }

    /** {@code name} as a file here can have it. */
    @NonNull
    static String nameOf(@NonNull String name) {
        String plain = name.replaceAll("[\\p{Cntrl}/]", "_").trim();
        if (plain.isEmpty() || plain.equals(".") || plain.equals("..")) return "file";
        if (plain.getBytes(StandardCharsets.UTF_8).length <= NAME_BYTES) return plain;
        String end = endOf(plain);
        int left = plain.length() - end.length();
        while (left > 0 && (plain.substring(0, left) + end).getBytes(StandardCharsets.UTF_8).length > NAME_BYTES) {
            left = plain.offsetByCodePoints(left, -1);
        }
        return left == 0 ? "file" : plain.substring(0, left) + end;
    }

    /** Its ending with the point, or "" where it has none that tells a kind. */
    @NonNull
    private static String endOf(@NonNull String name) {
        int point = name.lastIndexOf('.');
        return point <= 0 || name.length() - point > 12 ? "" : name.substring(point);
    }

    /** A copy of {@code source} for the chat; {@code source} itself where it is one of the chat's. */
    @NonNull
    synchronized File copy(long chatId, @NonNull File source) throws IOException {
        File folder = folder(chatId);
        if (folder.equals(source.getParentFile()) && source.isFile()) return source;
        if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory()) throw new IOException("Cannot make " + folder);
        String name = nameOf(source.getName()), end = endOf(name), start = name.substring(0, name.length() - end.length());
        File copy = new File(folder, name);
        for (int i = 2; Files.exists(copy.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS); i++) copy = new File(folder, start + " (" + i + ")" + end);
        try (InputStream in = new FileInputStream(source); OutputStream out = new FileOutputStream(copy)) {
            byte[] buffer = new byte[64 * 1024];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            copy.delete();
            throw e;
        }
        note(chatId, copy);
        return copy;
    }

    @NonNull
    private File folder(long chatId) {
        return new File(chats.apply(chatId), FOLDER);
    }

    @NonNull
    private File notesOf(long chatId) {
        return new File(notes, String.valueOf(chatId));
    }

    /** A copy nobody could make a note of is one of the user's files: it is never removed for them. */
    private void note(long chatId, File copy) {
        if (!notes.isDirectory() && !notes.mkdirs() && !notes.isDirectory()) return;
        try (OutputStream out = new FileOutputStream(notesOf(chatId), true)) {
            out.write((stateOf(copy) + " " + copy.getName() + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            Log.w(LOG_TAG, "Copy not noted: " + e.getMessage());
        }
    }

    /** How long it is and when it was written: another of either is another file. */
    private static String stateOf(File file) {
        return file.length() + " " + file.lastModified();
    }

    /** The chat's copies by name, each with what {@link #stateOf} said of it. */
    private Map<String, String> noted(long chatId) {
        File kept = notesOf(chatId);
        if (!kept.isFile()) return Collections.emptyMap();
        Map<String, String> out = new HashMap<>();
        try {
            for (String line : new String(Files.readAllBytes(kept.toPath()), StandardCharsets.UTF_8).split("\n")) {
                String[] parts = line.split(" ", 3);
                if (parts.length == 3) out.put(parts[2], parts[0] + " " + parts[1]);
            }
        } catch (IOException e) {
            Log.w(LOG_TAG, "Notes not read: " + e.getMessage());
        }
        return out;
    }

    /** The chat's copies that are still as they were made. */
    @NonNull
    synchronized java.util.Set<File> unchanged(long chatId) {
        java.util.Set<File> out = new java.util.HashSet<>();
        for (Map.Entry<String, String> each : noted(chatId).entrySet()) {
            File copy = new File(folder(chatId), each.getKey());
            if (copy.isFile() && !Files.isSymbolicLink(copy.toPath()) && stateOf(copy).equals(each.getValue())) out.add(copy);
        }
        return out;
    }

    /** The chat is deleted: its copies go, and what was changed or made among them stays. */
    synchronized void chatDeleted(long chatId) {
        //noinspection ResultOfMethodCallIgnored
        for (File each : unchanged(chatId)) each.delete();
        // Only an empty one goes.
        //noinspection ResultOfMethodCallIgnored
        folder(chatId).delete();
        //noinspection ResultOfMethodCallIgnored
        notesOf(chatId).delete();
    }
}
