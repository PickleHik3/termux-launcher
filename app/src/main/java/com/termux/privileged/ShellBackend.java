package com.termux.privileged;

import android.content.Context;
import android.util.Log;

import java.io.FileNotFoundException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.io.IOException;

/**
 * Shell-based backend for privileged operations
 * 
 * This implementation uses shell/rish commands as a fallback when Shizuku
 * is not available. It provides basic privileged operations through shell
 * command execution.
 */
public class ShellBackend implements PrivilegedBackend {
    private static final String TAG = "ShellBackend";
    private static final long COMMAND_TIMEOUT_SECONDS = 30;
    /** The child is already gone or reaped by the time a pump is awaited, so this is a backstop. */
    private static final long PUMP_DRAIN_TIMEOUT_MS = 2_000L;
    
    private Context context;
    private boolean isAvailable = false;
    private boolean hasPermission = false;
    private RootMethod rootMethod = RootMethod.NONE;
    /** One su shell for every root command; created on first use, stops itself when idle. */
    private RootShellSession rootSession;
    
    /** {@code allowRish} false is the Root choice: su only. */
    public CompletableFuture<Boolean> initialize(Context context, boolean allowRish) {
        this.context = context.getApplicationContext();
        return CompletableFuture.supplyAsync(() -> {
            try {
                Log.i(TAG, "Initializing shell backend...");
                
                // Check if su is available
                String suCheck = executeRootCommand(RootMethod.SU, List.of("echo", "test"));
                if (isCommandSuccessful(suCheck)) {
                    hasPermission = true;
                    rootMethod = RootMethod.SU;
                    Log.i(TAG, "Root access available via su");
                } else {
                    // Try rish as alternative, unless the choice is root only
                    String rishCheck = allowRish ? executeRootCommand(RootMethod.RISH, List.of("echo", "test")) : null;
                    if (allowRish && isCommandSuccessful(rishCheck)) {
                        hasPermission = true;
                        rootMethod = RootMethod.RISH;
                        Log.i(TAG, "Root access available via rish");
                    } else {
                        Log.w(TAG, "Neither su nor rish available");
                        hasPermission = false;
                        rootMethod = RootMethod.NONE;
                    }
                }
                
                isAvailable = true;
                return hasPermission;
                
            } catch (Exception e) {
                Log.e(TAG, "Failed to initialize shell backend", e);
                isAvailable = false;
                hasPermission = false;
                return false;
            }
        }, PrivilegedExecutors.commands());
    }
    
    @Override
    public boolean isAvailable() {
        return isAvailable;
    }
    
    @Override
    public Type getType() {
        return Type.SHELL;
    }
    
    @Override
    public boolean hasPermission() {
        return hasPermission;
    }
    
    /** True when this backend runs commands through su. */
    public boolean isRoot() {
        return rootMethod == RootMethod.SU && hasPermission;
    }

    @Override
    public CompletableFuture<String> executeCommand(String command) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                if (command == null || command.trim().isEmpty()) {
                    return "Invalid command";
                }
                
                List<String> args = List.of("sh", "-c", command);
                if (hasPermission && rootMethod != RootMethod.NONE) {
                    return executeRootCommand(rootMethod, args);
                }
                return executeDirectCommand(args);
                
            } catch (Exception e) {
                Log.e(TAG, "Failed to execute command: " + maskSensitive(command), e);
                return "Error: " + e.getMessage();
            }
        }, PrivilegedExecutors.commands());
    }

    @Override
    public void cleanup() {
        synchronized (this) {
            if (rootSession != null) {
                rootSession.close();
                rootSession = null;
            }
        }
        Log.i(TAG, "Shell backend cleaned up");
    }
    
    private String executeDirectCommand(List<String> command) {
        String logCommand = String.join(" ", command);
        return runProcess(command, logCommand);
    }

    private String executeRootCommand(RootMethod method, List<String> command) {
        if (method == RootMethod.NONE) {
            return "Error: No root method available";
        }
        String shellCommand = buildShellCommand(command);
        if (method == RootMethod.SU) {
            return runInRootSession(shellCommand);
        }
        List<String> fullCommand = new ArrayList<>();
        if (method == RootMethod.SU) {
            fullCommand.add("su");
        } else {
            fullCommand.add("rish");
        }
        fullCommand.add("-c");
        fullCommand.add(shellCommand);
        String logCommand = (method == RootMethod.SU ? "su -c " : "rish -c ") + shellCommand;
        return runProcess(fullCommand, logCommand);
    }

    private synchronized RootShellSession rootSession() {
        if (rootSession == null) {
            rootSession = RootShellSession.createDefault();
        }
        return rootSession;
    }

    private String runInRootSession(String shellCommand) {
        String logCommand = "su: " + shellCommand;
        RootShellSession.Result r =
            rootSession().run(shellCommand, TimeUnit.SECONDS.toMillis(COMMAND_TIMEOUT_SECONDS));
        if (r.failure == null) {
            if (r.exitCode == 0) {
                return r.stdout;
            }
            Log.w(TAG, "Command failed (" + r.exitCode + "): " + maskSensitive(logCommand));
            String errorMsg = r.stderr.length() > 0 ? r.stderr : "Exit code: " + r.exitCode;
            return "Error (" + r.exitCode + "): " + errorMsg;
        }
        if (r.failure == RootShellSession.Failure.TIMEOUT) {
            Log.w(TAG, "Command timed out: " + maskSensitive(logCommand));
            return "Error: Command timed out";
        }
        Log.e(TAG, "Failed to execute shell command: " + maskSensitive(logCommand)
            + " (" + r.failure + ")");
        return "Error: " + r.reason;
    }

    private String runProcess(List<String> command, String logCommand) {
        try {
            Process process = new ProcessBuilder(command).start();

            // Both pipes are drained on their own threads BEFORE anything waits on the process.
            // Reading them afterwards deadlocks as soon as the child writes more than the pipe
            // buffer holds: the child blocks on a full pipe while the parent waits for the child.
            ProcessOutputPump stdout = ProcessOutputPump.start(
                "privileged-stdout", process.getInputStream());
            ProcessOutputPump stderr = ProcessOutputPump.start(
                "privileged-stderr", process.getErrorStream());

            boolean finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                // Forcibly killing the child closes its pipes, which is what lets the pumps finish.
                process.destroyForcibly();
                stdout.await(PUMP_DRAIN_TIMEOUT_MS);
                stderr.await(PUMP_DRAIN_TIMEOUT_MS);
                Log.w(TAG, "Command timed out: " + maskSensitive(logCommand));
                return "Error: Command timed out";
            }

            String output = stdout.await(PUMP_DRAIN_TIMEOUT_MS);
            String errorOutput = stderr.await(PUMP_DRAIN_TIMEOUT_MS);

            int exitCode = process.exitValue();
            if (exitCode != 0) {
                Log.w(TAG, "Command failed (" + exitCode + "): " + maskSensitive(logCommand));
                String errorMsg = errorOutput.length() > 0 ? errorOutput : "Exit code: " + exitCode;
                return "Error (" + exitCode + "): " + errorMsg;
            }

            return output;

        } catch (IOException e) {
            if (isExpectedMissingRish(command, e)) {
                Log.w(TAG, "rish not found; skipping rish root path");
            } else {
                Log.e(TAG, "Failed to execute shell command: " + maskSensitive(logCommand), e);
            }
            return "Error: " + e.getMessage();
        } catch (Exception e) {
            Log.e(TAG, "Failed to execute shell command: " + maskSensitive(logCommand), e);
            return "Error: " + e.getMessage();
        }
    }

    private String buildShellCommand(List<String> args) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < args.size(); i++) {
            if (i > 0) {
                builder.append(" ");
            }
            builder.append(shellEscape(args.get(i)));
        }
        return builder.toString();
    }

    private String shellEscape(String arg) {
        if (arg == null) {
            return "''";
        }
        return "'" + arg.replace("'", "'\"'\"'") + "'";
    }

    private boolean isCommandSuccessful(String output) {
        return output != null && !output.startsWith("Error");
    }

    private boolean isExpectedMissingRish(List<String> command, IOException exception) {
        if (command == null || command.isEmpty() || !"rish".equals(command.get(0))) {
            return false;
        }
        if (exception instanceof FileNotFoundException) {
            return true;
        }
        String message = exception.getMessage();
        if (message == null) {
            return false;
        }
        String lower = message.toLowerCase();
        return lower.contains("cannot run program \"rish\"")
            || lower.contains("no such file")
            || lower.contains("error=2");
    }

    /**
     * Mask sensitive values in command logging
     */
    private String maskSensitive(String command) {
        return PrivilegedBackend.maskSensitiveCommand(command);
    }

    private enum RootMethod {
        SU,
        RISH,
        NONE
    }
}
