package com.termux.app;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * The prefix's two copies of tl-repath (repath/tl-repath.c): the tool itself, and the one standing
 * in for dpkg-deb. They live in the prefix, which an app update does not touch, so each update has
 * to bring them along or a fix to the tool never reaches an existing install.
 */
final class RepathTool {

    interface Bundled { @NonNull byte[] read() throws IOException; }

    private static final String TOOL = "libexec/tl-repath/tl-repath";
    private static final String STAMP = "libexec/tl-repath/from-app";
    private static final String DPKG_DEB = "bin/dpkg-deb";
    private static final String STOCK_DPKG_DEB = DPKG_DEB + ".distrib";

    private RepathTool() {}

    /** Puts the tool in a bootstrap not in use yet, and returns it. */
    @NonNull
    static File place(@NonNull File staging, @NonNull byte[] tool) throws IOException {
        File target = new File(staging, TOOL);
        Files.createDirectories(target.getParentFile().toPath());
        replace(target, tool);
        return target;
    }

    /**
     * Stands the tool in for {@code staging}'s dpkg-deb. The diversion, on the path the prefix will
     * have, keeps an upgrade of dpkg from writing its own back over it.
     */
    static void divert(@NonNull File staging, @NonNull String prefixPath, @NonNull byte[] tool, @NonNull String stamp) throws IOException {
        Files.move(new File(staging, DPKG_DEB).toPath(), new File(staging, STOCK_DPKG_DEB).toPath());
        replace(new File(staging, DPKG_DEB), tool);
        String diverted = prefixPath + "/" + DPKG_DEB;
        try (FileOutputStream out = new FileOutputStream(new File(staging, "var/lib/dpkg/diversions"), true)) {
            out.write((diverted + "\n" + prefixPath + "/" + STOCK_DPKG_DEB + "\n:\n").getBytes(StandardCharsets.UTF_8));
        }
        writeStamp(staging, stamp);
    }

    /**
     * Brings an installed prefix's copies up to this app's, once per {@code stamp}. A prefix whose
     * dpkg-deb was never diverted is left alone: overwriting it would lose the real one.
     *
     * @return whether they were replaced
     */
    static boolean refresh(@NonNull File prefix, @NonNull String stamp, @NonNull Bundled bundled) throws IOException {
        if (!new File(prefix, STOCK_DPKG_DEB).isFile() || stamp.equals(readStamp(prefix))) return false;
        byte[] tool = bundled.read();
        place(prefix, tool);
        replace(new File(prefix, DPKG_DEB), tool);
        writeStamp(prefix, stamp);
        return true;
    }

    /** By rename: an install running now keeps the file it started with, and none sees half of one. */
    private static void replace(@NonNull File target, @NonNull byte[] content) throws IOException {
        File next = new File(target.getPath() + ".tl-new");
        Files.write(next.toPath(), content);
        if (!next.setExecutable(true, true)) throw new IOException("chmod " + next);
        Files.move(next.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static String readStamp(@NonNull File prefix) {
        try {
            return new String(Files.readAllBytes(new File(prefix, STAMP).toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private static void writeStamp(@NonNull File prefix, @NonNull String stamp) throws IOException {
        Files.write(new File(prefix, STAMP).toPath(), stamp.getBytes(StandardCharsets.UTF_8));
    }
}
