package com.termux.app.assistant.extensions;

import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.app.install.InstallScript;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Runs an install the way the app installs packages ({@link InstallScript}): line by line, with a Stop. */
final class ExtensionScripts {
    private static final int LINES_SAID = 6;

    private ExtensionScripts() {
    }

    @NonNull
    static String quoted(@NonNull String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    /** Throws with the last lines it printed when it did not succeed. */
    static void run(@NonNull BashTool.Starter starter, @NonNull String bash, @NonNull File directory, @NonNull String command,
                    @NonNull Consumer<String> progress, @NonNull BooleanSupplier cancelled) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Cannot make " + directory);
        Process process = starter.start(InstallScript.of(bash, new File(directory, "install.pid").getPath(), command), directory);
        process.getOutputStream().close();
        ArrayDeque<String> last = new ArrayDeque<>();
        Thread reader = new Thread(() -> {
            try (BufferedReader lines = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                for (String line; (line = lines.readLine()) != null; ) {
                    synchronized (last) {
                        last.add(line);
                        if (last.size() > LINES_SAID) last.remove();
                    }
                    progress.accept(line);
                }
            } catch (IOException ignored) {
                // Ended: its code says how.
            }
        }, "assistant-extensions-install");
        reader.setDaemon(true);
        reader.start();
        try {
            while (!process.waitFor(100, TimeUnit.MILLISECONDS)) {
                if (cancelled.getAsBoolean()) {
                    starter.end(process);
                    throw new IOException("Stopped.");
                }
            }
            reader.join(2000);
        } catch (InterruptedException e) {
            starter.end(process);
            Thread.currentThread().interrupt();
            throw new IOException("Stopped.");
        }
        if (process.exitValue() != 0) {
            synchronized (last) {
                throw new IOException("It failed (exit " + process.exitValue() + "):\n" + String.join("\n", last));
            }
        }
    }
}
