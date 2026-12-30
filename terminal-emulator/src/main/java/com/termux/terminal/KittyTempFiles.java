package com.termux.terminal;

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

    /** Delete {@code file}: gone from its path when this returns. False when it could not be. */
    static boolean delete(File file) {
        File done = new File(file.getPath() + "." + COUNT.incrementAndGet() + ".done");
        if (!file.renameTo(done)) return file.delete();
        deleter.execute(done::delete);
        return true;
    }

    /** {@link #delete(File)} for the Fast core, whose library deletes files itself (ghostty_jni.c). */
    @SuppressWarnings("unused")
    static boolean delete(byte[] path) {
        return delete(new File(new String(path, StandardCharsets.UTF_8)));
    }
}
