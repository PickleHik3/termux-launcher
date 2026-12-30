package com.termux.terminal;

import androidx.annotation.Nullable;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Deletes the picture files programs hand to the terminal (kitty graphics, {@code t=t}), away from
 * the thread that reads them, which is the one that draws.
 *
 * <p>Deleting a file that was just written can wait for the storage to finish with it: with other
 * programs writing, up to 0.7 s on the test phone, for one picture. A rename never took over 0.3 ms
 * there. So the file loses its name at once, as the protocol promises and as a program that writes
 * its next picture to the same path needs, and its data goes on a thread of its own.
 */
final class KittyTempFiles {

    private static final AtomicLong COUNT = new AtomicLong();

    /** Where the data is deleted; a test in this package swaps in one it steps by hand. */
    static volatile Executor deleter = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "TermuxKittyFileDeleter");
        thread.setDaemon(true);
        return thread;
    });

    private KittyTempFiles() {}

    /**
     * Take {@code file} off its path. Returns where it is now, for {@link #deleteLater}, or null when
     * it stays: a folder a program names by mistake is left alone, as deleting it would leave it.
     */
    @Nullable
    static File take(File file) {
        if (!file.isFile()) return null;
        File taken = new File(file.getPath() + "." + COUNT.incrementAndGet() + ".done");
        return file.renameTo(taken) ? taken : null;
    }

    static void deleteLater(File taken) {
        deleter.execute(taken::delete);
    }

    /** Delete {@code file}: gone from its path when this returns. False when it could not be. */
    static boolean delete(File file) {
        File taken = take(file);
        if (taken == null) return file.delete();
        deleteLater(taken);
        return true;
    }

    /**
     * {@link #delete(File)} for the Fast core, whose library deletes files itself (ghostty_jni.c).
     * False leaves the file to the library, which then deletes it as it always did.
     */
    @SuppressWarnings("unused")
    static boolean delete(byte[] path) {
        File taken = take(new File(new String(path, StandardCharsets.UTF_8)));
        if (taken == null) return false;
        deleteLater(taken);
        return true;
    }
}
