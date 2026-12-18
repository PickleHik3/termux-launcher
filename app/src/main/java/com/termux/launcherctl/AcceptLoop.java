package com.termux.launcherctl;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** The LauncherCtl API's accept loop: takes connections off one listening socket. */
final class AcceptLoop {

    /** Why {@link #run} returned. */
    enum End {
        /** The server stopped, or the socket was closed on purpose. */
        STOPPED,
        /** Accepting kept failing on a socket that still reads as open: it was given up and closed. */
        GAVE_UP,
    }

    interface Sleeper {
        void sleep(long ms) throws InterruptedException;
    }

    interface Log {
        void error(String message);
    }

    /** Failures in a row after which the socket is taken for dead. */
    static final int GIVE_UP_AFTER = 5;
    /** The wait after the first failure; it doubles after each one, so 50, 100, 200 and 400 ms. */
    static final long FIRST_WAIT_MS = 50L;

    private AcceptLoop() {
    }

    /**
     * Accepts until {@code serving} turns false or the socket is closed. A failed accept waits
     * before the next try, twice as long each time, and {@link #GIVE_UP_AFTER} failures in a row
     * close the socket and end the loop with {@link End#GAVE_UP}, so the caller can listen again
     * on a fresh one. A socket whose descriptor died under it fails every accept at once while
     * {@link ServerSocket#isClosed()} still reads false: retrying it without a wait held a core at
     * 100% and flooded the log for as long as the app lived.
     */
    static End run(@NonNull ServerSocket socket, @NonNull BooleanSupplier serving,
                   @NonNull Consumer<Socket> accepted, @NonNull Sleeper sleeper, @NonNull Log log) {
        int failures = 0;
        long waitMs = FIRST_WAIT_MS;
        while (serving.getAsBoolean() && !socket.isClosed()) {
            Socket client;
            try {
                client = socket.accept();
            } catch (IOException e) {
                if (!serving.getAsBoolean() || socket.isClosed()) break;
                failures++;
                if (failures == 1) log.error("Accept failed: " + e.getMessage());
                if (failures >= GIVE_UP_AFTER) {
                    log.error("Accept failed " + failures + " times in a row; giving this socket up");
                    closeQuietly(socket);
                    return End.GAVE_UP;
                }
                try {
                    sleeper.sleep(waitMs);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
                waitMs *= 2;
                continue;
            }
            failures = 0;
            waitMs = FIRST_WAIT_MS;
            accepted.accept(client);
        }
        return End.STOPPED;
    }

    private static void closeQuietly(@NonNull ServerSocket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }
}
