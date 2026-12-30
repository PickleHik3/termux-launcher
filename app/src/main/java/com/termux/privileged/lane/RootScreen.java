package com.termux.privileged.lane;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.privileged.phone.ScreenMain;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Keeps one {@link ScreenMain} running through {@code su} while it is asked things, and starts it again when it is gone. */
final class RootScreen {
    /** A picture of the largest screen is far below it. */
    private static final int MOST_BYTES = 32 * 1024 * 1024;

    @NonNull private final Context context;
    @Nullable private Process process;
    @Nullable private DataInputStream answers;

    RootScreen(@NonNull Context context) {
        this.context = context;
    }

    @NonNull
    synchronized byte[] ask(@NonNull String request) throws IOException {
        if (request.indexOf('\n') >= 0) throw new IOException("a request is one line");
        try {
            Process running = process;
            if (running == null || !running.isAlive()) running = start();
            running.getOutputStream().write((request + "\n").getBytes(StandardCharsets.UTF_8));
            running.getOutputStream().flush();
            int length = java.util.Objects.requireNonNull(answers).readInt();
            if (length < 0 || length > MOST_BYTES) throw new IOException("root answered something else");
            byte[] answer = new byte[length];
            answers.readFully(answer);
            return answer;
        } catch (IOException e) {
            close();
            throw new IOException("root did not start it: " + e.getMessage(), e);
        }
    }

    @NonNull
    private Process start() throws IOException {
        ProcessBuilder builder = new ProcessBuilder(RootLaneCommands.programArgv(context.getApplicationInfo().sourceDir, ScreenMain.class.getName()));
        // The rest stays: app_process finds Android's own classes by it.
        builder.environment().put("PATH", RootLaneCommands.SU_PATH);
        builder.redirectError(new java.io.File("/dev/null"));
        Process started = builder.start();
        process = started;
        answers = new DataInputStream(new java.io.BufferedInputStream(started.getInputStream()));
        return started;
    }

    synchronized void close() {
        Process running = process;
        process = null;
        answers = null;
        if (running != null) running.destroy();
    }
}
