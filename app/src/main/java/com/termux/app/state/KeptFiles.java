package com.termux.app.state;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** What files held, each content once and by its hash, for as long as a state asks for it. */
final class KeptFiles {
    private static final long MOST_BYTES = 64L * 1024 * 1024;
    /** One that no state asks for may belong to a state that is being written. */
    private static final long LOOSE_MS = 24L * 60 * 60 * 1000;

    @NonNull private final File folder;
    /** The hash a file had, by its path, time and length: a font is not read again for every step of an agent. */
    @NonNull private final Map<String, String> known = new HashMap<>();

    KeptFiles(@NonNull File folder) {
        this.folder = folder;
    }

    /** Keeps what {@code file} holds and gives its name here; null where there is no file, or none that can be kept. */
    @Nullable
    synchronized String keep(@NonNull File file) {
        long length = file.length();
        if (!file.isFile() || length > MOST_BYTES) return null;
        String as = file.getPath() + ":" + file.lastModified() + ":" + length;
        String hash = known.get(as);
        // One used again is not loose, however old.
        if (hash != null && at(hash).setLastModified(System.currentTimeMillis())) return hash;
        File staged = new File(folder, "." + UUID.randomUUID());
        try {
            Files.createDirectories(folder.toPath());
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new DigestInputStream(new FileInputStream(file), digest); OutputStream out = new FileOutputStream(staged)) {
                copy(in, out);
            }
            StringBuilder name = new StringBuilder();
            for (byte each : digest.digest()) name.append(String.format(java.util.Locale.ROOT, "%02x", each & 0xff));
            hash = name.toString();
            File at = at(hash);
            if (at.isFile()) staged.delete();
            else if (!staged.renameTo(at)) throw new IOException("It could not be kept");
            at.setLastModified(System.currentTimeMillis());
            // A file written again within the same millisecond would be taken for the one before it.
            if (System.currentTimeMillis() - file.lastModified() > 2000) known.put(as, hash);
            return hash;
        } catch (IOException | NoSuchAlgorithmException e) {
            staged.delete();
            return null;
        }
    }

    @NonNull
    File at(@NonNull String hash) {
        if (!hash.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("No name of a kept file: " + hash);
        return new File(folder, hash);
    }

    @NonNull
    String text(@NonNull String hash) throws IOException {
        return new String(Files.readAllBytes(at(hash).toPath()), StandardCharsets.UTF_8);
    }

    /** Puts it into {@code file}, whole or not at all. Where that is a link, into the file it leads to. */
    void putBack(@NonNull String hash, @NonNull File file) throws IOException {
        File target = Files.isSymbolicLink(file.toPath()) ? file.getCanonicalFile() : file;
        File parent = target.getParentFile();
        if (parent != null) Files.createDirectories(parent.toPath());
        File staged = new File(parent, "." + target.getName() + "." + UUID.randomUUID());
        try {
            try (InputStream in = new FileInputStream(at(hash)); OutputStream out = new FileOutputStream(staged)) {
                copy(in, out);
            }
            if (!staged.renameTo(target)) throw new IOException("It could not be written");
        } finally {
            staged.delete();
        }
    }

    /** They are about to be used, and stay for now whoever still names them. */
    synchronized void hold(@NonNull Collection<String> names) {
        for (String each : names) at(each).setLastModified(System.currentTimeMillis());
    }

    /** Forgets what none of {@code used} names. */
    synchronized void prune(@NonNull Collection<String> used) {
        File[] held = folder.listFiles();
        long now = System.currentTimeMillis();
        for (int i = 0; held != null && i < held.length; i++) {
            if (!used.contains(held[i].getName()) && now - held[i].lastModified() > LOOSE_MS) held[i].delete();
        }
    }

    private static void copy(@NonNull InputStream in, @NonNull OutputStream out) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        for (int read; (read = in.read(buffer)) >= 0; ) out.write(buffer, 0, read);
    }
}
